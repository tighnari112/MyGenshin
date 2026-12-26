#include "jni_support.h"
#include <algorithm>
#include <memory>

namespace {
using namespace ptc;

struct PtcRuntimeState {
    JNIEnv* env;
    jobject callback;
    jmethodID callToolMethod;
    jmethodID onLogMethod;
    jmethodID interruptMethod;
    Clock::time_point deadline;
    Clock::time_point wallDeadline;
    bool timedOut = false;
    int logCount = 0;
    size_t logBytes = 0;

    bool interrupted() {
        auto now = Clock::now();
        if (timedOut || now >= deadline || now >= wallDeadline) return timedOut = true;
        bool stop = env->CallBooleanMethod(callback, interruptMethod);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            stop = true;
        }
        return timedOut = stop;
    }
};

int ptc_interrupt_handler(JSContext*, void* opaque) {
    return static_cast<PtcRuntimeState*>(opaque)->interrupted();
}

std::string build_error_envelope(const std::string& err, bool timedOut = false) {
    return "{\"ok\":false,\"timedOut\":" + std::string(timedOut ? "true" : "false") +
           ",\"error\":\"" + json_escape(err) + "\"}";
}

JSValue callbackError(JNIEnv* env, JSContext* ctx) {
    if (env->ExceptionCheck()) env->ExceptionClear();
    return JS_ThrowInternalError(ctx, "Host callback failed");
}

JSValue js_host_call(JSContext* ctx, JSValueConst, int argc, JSValueConst* argv) {
    auto* state = static_cast<PtcRuntimeState*>(JS_GetRuntimeOpaque(JS_GetRuntime(ctx)));
    if (!state || state->interrupted()) return JS_ThrowInternalError(ctx, "Script interrupted");
    if (argc < 1) return JS_ThrowTypeError(ctx, "__gs_host_call requires toolName");

    // Mirror PtcHost byte caps before allocating JVM strings. Keep embedded NULs intact.
    auto argument = [&](JSValueConst arg, size_t limit) -> jstring {
        size_t size = 0;
        const char* text = JS_ToCStringLen(ctx, &size, arg);
        if (!text) return nullptr;
        jstring result = nullptr;
        if (size <= limit) result = javaString(state->env, {text, size});
        else JS_ThrowRangeError(ctx, "Tool argument exceeds %zu bytes", limit);
        JS_FreeCString(ctx, text);
        return result;
    };
    auto* env = state->env;
    LocalRef name(env, argument(argv[0], 128));
    if (!name.ref) return env->ExceptionCheck() ? callbackError(env, ctx) : JS_EXCEPTION;
    LocalRef args(env, argc >= 2 && !JS_IsUndefined(argv[1]) && !JS_IsNull(argv[1])
        ? argument(argv[1], 64 * 1024) : javaString(env, "{}"));
    if (!args.ref) return env->ExceptionCheck() ? callbackError(env, ctx) : JS_EXCEPTION;
    if (state->interrupted()) return JS_ThrowInternalError(ctx, "Script interrupted");

    auto hostStart = Clock::now();
    auto result = static_cast<jstring>(
        env->CallObjectMethod(state->callback, state->callToolMethod, name.ref, args.ref));
    // Only host I/O pauses JS accounting. The shared wall deadline never moves.
    state->deadline += Clock::now() - hostStart;
    if (env->ExceptionCheck()) return callbackError(env, ctx);
    LocalRef resultRef(env, result);
    if (!result) return callbackError(env, ctx);
    if (state->interrupted()) return JS_ThrowInternalError(ctx, "Script interrupted");
    std::string response;
    if (!readString(env, result, response)) return callbackError(env, ctx);
    return JS_NewStringLen(ctx, response.data(), response.size());
}

JSValue js_host_log(JSContext* ctx, JSValueConst, int argc, JSValueConst* argv) {
    auto* state = static_cast<PtcRuntimeState*>(JS_GetRuntimeOpaque(JS_GetRuntime(ctx)));
    constexpr size_t kTotal = 16 * 1024;
    if (!state || state->logCount >= 64 || state->logBytes >= kTotal) return JS_UNDEFINED;
    ++state->logCount;
    std::string line;
    if (argc >= 1 && !JS_IsUndefined(argv[0])) {
        size_t size = 0;
        const char* text = JS_ToCStringLen(ctx, &size, argv[0]);
        if (!text) return JS_EXCEPTION;
        const size_t limit = std::min<size_t>(1000, kTotal - state->logBytes);
        if (size > limit && limit >= 3) {
            line = utf8Prefix({text, size}, limit - 3);
            line += "...";
        } else {
            line = utf8Prefix({text, size}, limit);
        }
        JS_FreeCString(ctx, text);
    }
    state->logBytes += line.size();
    auto* env = state->env;
    LocalRef message(env, javaString(env, line));
    if (!message.ref) return callbackError(env, ctx);
    env->CallVoidMethod(state->callback, state->onLogMethod, message.ref);
    if (env->ExceptionCheck()) return callbackError(env, ctx);
    return JS_UNDEFINED;
}

std::string evaluate(JSContext* ctx, PtcRuntimeState& state,
                     const std::string& bootstrap, const std::string& script) {
    Value global(ctx, JS_GetGlobalObject(ctx));
    auto install = [&](const char* name, JSCFunction* fn, int argc) {
        JSValue function = JS_NewCFunction(ctx, fn, name, argc);
        return !JS_IsException(function) && JS_SetPropertyStr(ctx, global.value, name, function) >= 0;
    };
    if (JS_IsException(global.value) || !install("__gs_host_call", js_host_call, 2) ||
        !install("__gs_host_log", js_host_log, 1)) {
        return build_error_envelope("Host binding failed: " + exceptionMessage(ctx));
    }
    Value boot(ctx, JS_Eval(ctx, bootstrap.c_str(), bootstrap.size(), "<gs-bootstrap>", JS_EVAL_TYPE_GLOBAL));
    if (JS_IsException(boot.value)) return build_error_envelope("Bootstrap error: " + exceptionMessage(ctx));

    std::string wrapped = "(async () => {\n" + script + "\n})()";
    Value eval(ctx, JS_Eval(ctx, wrapped.c_str(), wrapped.size(), "<ptc-script>", JS_EVAL_TYPE_GLOBAL));
    if (JS_IsException(eval.value)) return build_error_envelope(exceptionMessage(ctx));

    JSContext* jobCtx = nullptr;
    while (!state.interrupted()) {
        int status = JS_ExecutePendingJob(JS_GetRuntime(ctx), &jobCtx);
        if (!status) break;
        if (status < 0) return build_error_envelope(exceptionMessage(jobCtx ? jobCtx : ctx));
    }
    if (state.timedOut) return build_error_envelope("脚本执行超时", true);

    auto status = JS_PromiseState(ctx, eval.value);
    if (status == JS_PROMISE_PENDING) return build_error_envelope("脚本包含未完成的异步 Promise");
    Value result(ctx, status == JS_PROMISE_FULFILLED || status == JS_PROMISE_REJECTED
        ? JS_PromiseResult(ctx, eval.value) : JS_DupValue(ctx, eval.value));
    if (status == JS_PROMISE_REJECTED) return build_error_envelope(describe(ctx, result.value));
    std::string json = "null", error;
    if (!JS_IsUndefined(result.value) && !stringify(ctx, result.value, json, error)) {
        return build_error_envelope("JSON serialization failed: " + error);
    }
    return "{\"ok\":true,\"value\":" + json + "}";
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_mygenshin_core_ptc_QuickJsNative_nativeEval(
    JNIEnv* env, jobject, jstring jBootstrapJs, jstring jUserScript, jlong timeoutMs,
    jlong wallRemainingNanos, jlong memoryLimitBytes, jobject hostCallback
) {
    const auto start = Clock::now();
    auto fail = [&](const char* reason) { return javaString(env, build_error_envelope(reason)); };
    if (!hostCallback || !jBootstrapJs || !jUserScript) return fail("Missing PTC input");
    if (wallRemainingNanos <= 0) return javaString(env, build_error_envelope("脚本执行超时", true));
    LocalRef cb(env, env->GetObjectClass(hostCallback));
    if (!cb.ref) return nullptr;
    auto method = [&](const char* name, const char* signature) {
        if (env->ExceptionCheck()) return static_cast<jmethodID>(nullptr);
        return env->GetMethodID(static_cast<jclass>(cb.ref), name, signature);
    };
    PtcRuntimeState state{env, hostCallback,
        method("callTool", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"),
        method("onLog", "(Ljava/lang/String;)V"), method("shouldInterrupt", "()Z")};
    if (!state.callToolMethod || !state.onLogMethod || !state.interruptMethod) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        return fail("JNI callback binding failed");
    }
    // Leave room for host pauses without overflowing steady_clock on extreme timeout inputs.
    constexpr jlong kMaxNanos = INT64_MAX / 4;
    auto cpuMs = std::min<jlong>(timeoutMs > 0 ? timeoutMs : 3000, kMaxNanos / 1000000);
    state.deadline = start + std::chrono::milliseconds(cpuMs);
    state.wallDeadline = start + std::chrono::nanoseconds(std::min(wallRemainingNanos, kMaxNanos));
    std::string bootstrap, script;
    if (!readString(env, jBootstrapJs, bootstrap) || !readString(env, jUserScript, script)) return nullptr;
    std::string envelope;
    {
        std::unique_ptr<JSRuntime, decltype(&JS_FreeRuntime)> rt(JS_NewRuntime(), JS_FreeRuntime);
        if (!rt) return fail("Failed to allocate QuickJS runtime");
        JS_SetMemoryLimit(rt.get(), memoryLimitBytes > 0 ? memoryLimitBytes : 32 * 1024 * 1024);
        JS_SetMaxStackSize(rt.get(), 512 * 1024);
        JS_SetRuntimeOpaque(rt.get(), &state);
        JS_SetInterruptHandler(rt.get(), ptc_interrupt_handler, &state);
        std::unique_ptr<JSContext, decltype(&JS_FreeContext)> ctx(JS_NewContext(rt.get()), JS_FreeContext);
        if (!ctx) return fail("Failed to allocate QuickJS context");
        envelope = evaluate(ctx.get(), state, bootstrap, script);
        clearException(ctx.get());
        state.interrupted();
    }
    if (state.timedOut || Clock::now() >= state.wallDeadline) {
        return javaString(env, build_error_envelope("脚本执行超时（已触发硬中断保护）", true));
    }
    return javaString(env, envelope);
}
