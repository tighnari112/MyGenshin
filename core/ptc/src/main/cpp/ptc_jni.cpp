#include <jni.h>
#include <algorithm>
#include <chrono>
#include <cstring>
#include <string>

extern "C" {
#include "quickjs.h"
}

namespace {

struct PtcRuntimeState {
    JNIEnv* env = nullptr;
    jobject callback = nullptr;
    jmethodID callToolMethod = nullptr;
    jmethodID onLogMethod = nullptr;
    std::chrono::steady_clock::time_point deadline;
    std::chrono::steady_clock::time_point wallDeadline;
    bool timedOut = false;
    int logCount = 0;
    static constexpr int kMaxLogs = 64;
};

int ptc_interrupt_handler(JSContext* /*ctx*/, void* opaque) {
    auto* state = static_cast<PtcRuntimeState*>(opaque);
    if (!state) return 0;
    auto now = std::chrono::steady_clock::now();
    if (now >= state->deadline || now >= state->wallDeadline) {
        state->timedOut = true;
        return 1;
    }
    return 0;
}

std::string json_escape(const std::string& input) {
    std::string out;
    out.reserve(input.size() + 16);
    for (unsigned char c : input) {
        switch (c) {
            case '\"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
        }
    }
    return out;
}

std::string format_js_exception(JSContext* ctx) {
    JSValue exc = JS_GetException(ctx);
    std::string message;
    const char* msg = JS_ToCString(ctx, exc);
    if (msg) {
        message = msg;
        JS_FreeCString(ctx, msg);
    } else {
        message = "JavaScript error";
    }
    if (JS_IsObject(exc)) {
        JSValue stackVal = JS_GetPropertyStr(ctx, exc, "stack");
        if (!JS_IsUndefined(stackVal) && !JS_IsNull(stackVal)) {
            const char* stackStr = JS_ToCString(ctx, stackVal);
            if (stackStr && std::strlen(stackStr) > 0) {
                message += "\n";
                message += stackStr;
            }
            if (stackStr) JS_FreeCString(ctx, stackStr);
        }
        JS_FreeValue(ctx, stackVal);
    }
    JS_FreeValue(ctx, exc);
    return message;
}

std::string serialize_js_value(JSContext* ctx, JSValueConst val) {
    if (JS_IsUndefined(val)) {
        return "null";
    }
    JSValue jsonVal = JS_JSONStringify(ctx, val, JS_UNDEFINED, JS_UNDEFINED);
    if (!JS_IsException(jsonVal) && !JS_IsUndefined(jsonVal)) {
        const char* str = JS_ToCString(ctx, jsonVal);
        std::string res = str ? str : "null";
        if (str) JS_FreeCString(ctx, str);
        JS_FreeValue(ctx, jsonVal);
        return res;
    }
    JS_FreeValue(ctx, jsonVal);
    // Clear any stringify exception and fall back to string coercion
    if (JS_HasException(ctx)) {
        JSValue ignored = JS_GetException(ctx);
        JS_FreeValue(ctx, ignored);
    }
    const char* fallback = JS_ToCString(ctx, val);
    std::string quoted = "\"" + json_escape(fallback ? fallback : "") + "\"";
    if (fallback) JS_FreeCString(ctx, fallback);
    return quoted;
}

JSValue js_host_call(JSContext* ctx, JSValueConst /*this_val*/, int argc, JSValueConst* argv) {
    auto* state = static_cast<PtcRuntimeState*>(JS_GetRuntimeOpaque(JS_GetRuntime(ctx)));
    if (!state || !state->env || !state->callback || !state->callToolMethod) {
        return JS_ThrowInternalError(ctx, "PTC host callback unavailable");
    }
    auto nowBefore = std::chrono::steady_clock::now();
    if (state->timedOut || nowBefore >= state->deadline || nowBefore >= state->wallDeadline) {
        state->timedOut = true;
        return JS_ThrowInternalError(ctx, "Script execution timed out");
    }
    if (argc < 1) {
        return JS_ThrowTypeError(ctx, "__gs_host_call requires toolName");
    }

    const char* nameC = JS_ToCString(ctx, argv[0]);
    if (!nameC) return JS_EXCEPTION;
    std::string toolName(nameC);
    JS_FreeCString(ctx, nameC);

    std::string argsJson = "{}";
    if (argc >= 2 && !JS_IsUndefined(argv[1]) && !JS_IsNull(argv[1])) {
        const char* argsC = JS_ToCString(ctx, argv[1]);
        if (!argsC) return JS_EXCEPTION;
        argsJson = argsC;
        JS_FreeCString(ctx, argsC);
    }

    JNIEnv* env = state->env;
    jstring jName = env->NewStringUTF(toolName.c_str());
    jstring jArgs = env->NewStringUTF(argsJson.c_str());
    auto hostStart = std::chrono::steady_clock::now();
    auto jResult = static_cast<jstring>(
        env->CallObjectMethod(state->callback, state->callToolMethod, jName, jArgs)
    );
    auto hostEnd = std::chrono::steady_clock::now();
    // Do not charge host I/O wait time against the JS CPU-only deadline (bounded separately by wallDeadline)
    state->deadline += (hostEnd - hostStart);
    env->DeleteLocalRef(jName);
    env->DeleteLocalRef(jArgs);

    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        if (jResult) env->DeleteLocalRef(jResult);
        return JS_ThrowInternalError(ctx, "Host tool call threw an exception");
    }

    if (!jResult) {
        return JS_NewString(ctx, "null");
    }
    const char* resUtf = env->GetStringUTFChars(jResult, nullptr);
    JSValue jsRes = JS_NewString(ctx, resUtf ? resUtf : "null");
    if (resUtf) env->ReleaseStringUTFChars(jResult, resUtf);
    env->DeleteLocalRef(jResult);
    return jsRes;
}

JSValue js_host_log(JSContext* ctx, JSValueConst /*this_val*/, int argc, JSValueConst* argv) {
    auto* state = static_cast<PtcRuntimeState*>(JS_GetRuntimeOpaque(JS_GetRuntime(ctx)));
    if (!state || !state->env || !state->callback || !state->onLogMethod) {
        return JS_UNDEFINED;
    }
    if (state->logCount >= PtcRuntimeState::kMaxLogs) {
        return JS_UNDEFINED;
    }
    state->logCount++;

    std::string line;
    if (argc >= 1 && !JS_IsUndefined(argv[0])) {
        const char* textC = JS_ToCString(ctx, argv[0]);
        if (textC) {
            line = textC;
            JS_FreeCString(ctx, textC);
        }
    }
    if (line.size() > 1000) {
        line.resize(1000);
        line += "...";
    }
    JNIEnv* env = state->env;
    jstring jLine = env->NewStringUTF(line.c_str());
    env->CallVoidMethod(state->callback, state->onLogMethod, jLine);
    env->DeleteLocalRef(jLine);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    return JS_UNDEFINED;
}

std::string build_error_envelope(const std::string& err, bool timedOut) {
    return "{\"ok\":false,\"timedOut\":" + std::string(timedOut ? "true" : "false") +
           ",\"error\":\"" + json_escape(err) + "\"}";
}

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_mygenshin_core_ptc_QuickJsNative_nativeEval(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring jBootstrapJs,
    jstring jUserScript,
    jlong timeoutMs,
    jlong memoryLimitBytes,
    jobject hostCallback
) {
    const char* bootChars = env->GetStringUTFChars(jBootstrapJs, nullptr);
    const char* scriptChars = env->GetStringUTFChars(jUserScript, nullptr);
    std::string bootstrapJs(bootChars ? bootChars : "");
    std::string userScript(scriptChars ? scriptChars : "");
    if (bootChars) env->ReleaseStringUTFChars(jBootstrapJs, bootChars);
    if (scriptChars) env->ReleaseStringUTFChars(jUserScript, scriptChars);

    jclass cbClass = env->GetObjectClass(hostCallback);
    PtcRuntimeState state;
    state.env = env;
    state.callback = hostCallback;
    state.callToolMethod = env->GetMethodID(
        cbClass, "callTool", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"
    );
    state.onLogMethod = env->GetMethodID(cbClass, "onLog", "(Ljava/lang/String;)V");
    env->DeleteLocalRef(cbClass);

    if (!state.callToolMethod || !state.onLogMethod) {
        return env->NewStringUTF(build_error_envelope("JNI callback binding failed", false).c_str());
    }

    auto effectiveTimeout = timeoutMs > 0 ? timeoutMs : 3000;
    auto startNow = std::chrono::steady_clock::now();
    state.deadline = startNow + std::chrono::milliseconds(effectiveTimeout);
    state.wallDeadline = startNow + std::chrono::milliseconds(std::max<long long>(effectiveTimeout * 20, 60000));

    JSRuntime* rt = JS_NewRuntime();
    if (!rt) {
        return env->NewStringUTF(build_error_envelope("Failed to allocate QuickJS runtime", false).c_str());
    }

    size_t memLimit = memoryLimitBytes > 0
        ? static_cast<size_t>(memoryLimitBytes)
        : static_cast<size_t>(32 * 1024 * 1024);
    JS_SetMemoryLimit(rt, memLimit);
    JS_SetMaxStackSize(rt, 512 * 1024);
    JS_SetRuntimeOpaque(rt, &state);
    JS_SetInterruptHandler(rt, ptc_interrupt_handler, &state);

    JSContext* ctx = JS_NewContext(rt);
    if (!ctx) {
        JS_FreeRuntime(rt);
        return env->NewStringUTF(build_error_envelope("Failed to allocate QuickJS context", false).c_str());
    }

    // Install minimal host bridge functions only (no fs, no net, no os)
    JSValue globalObj = JS_GetGlobalObject(ctx);
    JS_SetPropertyStr(ctx, globalObj, "__gs_host_call", JS_NewCFunction(ctx, js_host_call, "__gs_host_call", 2));
    JS_SetPropertyStr(ctx, globalObj, "__gs_host_log", JS_NewCFunction(ctx, js_host_log, "__gs_host_log", 1));
    JS_FreeValue(ctx, globalObj);

    std::string envelope;

    // 1. Evaluate bootstrap SDK (gs.* + console.log)
    JSValue bootVal = JS_Eval(ctx, bootstrapJs.c_str(), bootstrapJs.size(), "<gs-bootstrap>", JS_EVAL_TYPE_GLOBAL);
    if (JS_IsException(bootVal)) {
        envelope = build_error_envelope("Bootstrap error: " + format_js_exception(ctx), state.timedOut);
        JS_FreeValue(ctx, bootVal);
        JS_FreeContext(ctx);
        JS_FreeRuntime(rt);
        return env->NewStringUTF(envelope.c_str());
    }
    JS_FreeValue(ctx, bootVal);

    // 2. Wrap user script in async IIFE so both `return ...` and `await gs.*` work seamlessly
    std::string wrapped = "(async () => {\n" + userScript + "\n})()";
    JSValue evalVal = JS_Eval(ctx, wrapped.c_str(), wrapped.size(), "<ptc-script>", JS_EVAL_TYPE_GLOBAL);

    if (JS_IsException(evalVal)) {
        std::string err = state.timedOut
            ? "脚本执行超时（已触发硬中断保护）"
            : format_js_exception(ctx);
        envelope = build_error_envelope(err, state.timedOut);
        JS_FreeValue(ctx, evalVal);
        JS_FreeContext(ctx);
        JS_FreeRuntime(rt);
        return env->NewStringUTF(envelope.c_str());
    }

    // 3. Drain microtask queue for Promises / async-await
    JSContext* jobCtx = nullptr;
    int jobErr = 0;
    while ((jobErr = JS_ExecutePendingJob(rt, &jobCtx)) > 0) {
        if (state.timedOut) break;
    }

    if (state.timedOut) {
        envelope = build_error_envelope("脚本执行超时（已触发硬中断保护）", true);
    } else if (jobErr < 0) {
        envelope = build_error_envelope(format_js_exception(jobCtx ? jobCtx : ctx), false);
    } else {
        JSPromiseStateEnum pState = JS_PromiseState(ctx, evalVal);
        if (pState == JS_PROMISE_FULFILLED) {
            JSValue res = JS_PromiseResult(ctx, evalVal);
            std::string jsonValue = serialize_js_value(ctx, res);
            JS_FreeValue(ctx, res);
            envelope = "{\"ok\":true,\"value\":" + jsonValue + "}";
        } else if (pState == JS_PROMISE_REJECTED) {
            JSValue reason = JS_PromiseResult(ctx, evalVal);
            const char* reasonStr = JS_ToCString(ctx, reason);
            std::string msg = reasonStr ? reasonStr : "Promise rejected";
            if (reasonStr) JS_FreeCString(ctx, reasonStr);
            JS_FreeValue(ctx, reason);
            envelope = build_error_envelope(msg, false);
        } else if (pState == JS_PROMISE_PENDING) {
            envelope = build_error_envelope("脚本包含未完成的异步 Promise", false);
        } else {
            std::string jsonValue = serialize_js_value(ctx, evalVal);
            envelope = "{\"ok\":true,\"value\":" + jsonValue + "}";
        }
    }

    JS_FreeValue(ctx, evalVal);
    JS_FreeContext(ctx);
    JS_FreeRuntime(rt);
    return env->NewStringUTF(envelope.c_str());
}
