#include "jni_support.h"
#include <algorithm>
#include <cstring>
#include <memory>
#include <mutex>

namespace {
using namespace ptc;

/**
 * Isolated zero-privilege QuickJS-NG session for L2 Generative UI reactive computation.
 *
 * Security boundaries:
 * - Completely separate JSRuntime per surface session (never shares state with PTC Runtime)
 * - ZERO host callbacks (__gs_host_call, fs, os, net are NOT registered)
 * - Strict memory cap (default 6 MB), stack cap (default 256 KB), and hard interrupt timeout (60 ms tick / 120 ms init)
 * - Serialized via per-session mutex; intended to run on a dedicated single-thread worker actor.
 */
struct UiJsSession {
    JSRuntime* rt = nullptr;
    JSContext* ctx = nullptr;
    std::mutex mutex;
    std::chrono::steady_clock::time_point deadline;
    bool timedOut = false;
    unsigned calls = 0;

    ~UiJsSession() {
        if (ctx) {
            JS_FreeContext(ctx);
            ctx = nullptr;
        }
        if (rt) {
            JS_FreeRuntime(rt);
            rt = nullptr;
        }
    }
};

int ui_interrupt_handler(JSContext* /*ctx*/, void* opaque) {
    auto* session = static_cast<UiJsSession*>(opaque);
    if (!session) return 0;
    if (std::chrono::steady_clock::now() >= session->deadline) {
        session->timedOut = true;
        return 1;
    }
    return 0;
}

std::string ui_error_envelope(const std::string& err, bool timedOut, long long durationMs) {
    return "{\"ok\":false,\"timedOut\":" + std::string(timedOut ? "true" : "false") +
           ",\"durationMs\":" + std::to_string(durationMs) +
           ",\"error\":\"" + json_escape(err) + "\"}";
}

constexpr const char* kUiPureBootstrap = R"JS(
  globalThis.__ui_helpers = Object.freeze({
    clamp: (v, lo, hi) => Math.min(Math.max(Number(v) || 0, Number(lo)), Number(hi)),
    round: (v, d = 0) => {
      const f = Math.pow(10, Math.min(Math.max(Number(d) || 0, 0), 4));
      return Math.round((Number(v) || 0) * f) / f;
    },
  });
  globalThis.clamp = globalThis.__ui_helpers.clamp;
  globalThis.round = globalThis.__ui_helpers.round;
  globalThis.__ui_handlers = Object.create(null);
)JS";

long long elapsed(Clock::time_point start) {
    return std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now() - start).count();
}

Clock::time_point deadline(Clock::time_point start, jlong ms) {
    return start + std::chrono::milliseconds(std::min<jlong>(ms, INT64_MAX / 4000000));
}

bool invoke(JSContext* ctx, const std::string& name, const std::string& state,
            const std::string& payload, std::string& json, std::string& error) {
    auto fail = [&](const char* stage) {
        error = std::string(stage) + ": " + exceptionMessage(ctx);
        return false;
    };
    Value global(ctx, JS_GetGlobalObject(ctx));
    if (JS_IsException(global.value)) return fail("Global lookup failed");
    Value handlers(ctx, JS_GetPropertyStr(ctx, global.value, "__ui_handlers"));
    if (JS_IsException(handlers.value)) return fail("Handler lookup failed");
    Value handler(ctx, JS_IsObject(handlers.value)
        ? JS_GetPropertyStr(ctx, handlers.value, name.c_str()) : JS_UNDEFINED);
    if (JS_IsException(handler.value)) return fail("Handler lookup failed");
    Value fn(ctx, JS_IsFunction(ctx, handler.value) ? JS_DupValue(ctx, handler.value)
        : JS_GetPropertyStr(ctx, global.value, name.c_str()));
    if (JS_IsException(fn.value)) return fail("Function lookup failed");
    if (!JS_IsFunction(ctx, fn.value)) {
        error = "UI 函数不存在: " + name;
        return false;
    }

    Value stateArg(ctx, JS_ParseJSON(ctx, state.c_str(), state.size(), "<state>"));
    if (JS_IsException(stateArg.value)) return fail("State JSON parse error");
    Value payloadArg(ctx, JS_ParseJSON(ctx, payload.c_str(), payload.size(), "<payload>"));
    if (JS_IsException(payloadArg.value)) return fail("Payload JSON parse error");
    JSValue argv[] = {stateArg.value, payloadArg.value};
    Value result(ctx, JS_Call(ctx, fn.value, JS_UNDEFINED, 2, argv));
    if (JS_IsException(result.value)) return fail("UI function failed");
    if (!stringify(ctx, result.value, json, error)) {
        error = "UI JSON serialization failed: " + error;
        return false;
    }
    return true;
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_mygenshin_core_ptc_QuickJsUiNative_nativeCreateSession(
    JNIEnv* env, jobject, jstring jScript, jlong initTimeoutMs,
    jlong memoryLimitBytes, jlong stackLimitBytes
) {
    const auto start = Clock::now();
    auto fail = [&](const std::string& error, bool timedOut = false) {
        return javaString(env, ui_error_envelope(error, timedOut, elapsed(start)));
    };
    std::string script;
    if (!readString(env, jScript, script)) return fail("Missing UI script");
    std::unique_ptr<UiJsSession> session(new (std::nothrow) UiJsSession());
    if (!session) return fail("Failed to allocate UI session");
    session->rt = JS_NewRuntime();
    if (!session->rt) return fail("Failed to allocate UI QuickJS runtime");
    JS_SetMemoryLimit(session->rt, memoryLimitBytes > 0 ? memoryLimitBytes : 6 * 1024 * 1024);
    JS_SetMaxStackSize(session->rt, stackLimitBytes > 0 ? stackLimitBytes : 256 * 1024);
    session->deadline = deadline(start, initTimeoutMs > 0 ? initTimeoutMs : 120);
    JS_SetInterruptHandler(session->rt, ui_interrupt_handler, session.get());
    JSContext* ctx = session->ctx = JS_NewContext(session->rt);
    if (!ctx) return fail("Failed to allocate UI QuickJS context");

    Value bootstrap(ctx, JS_Eval(ctx, kUiPureBootstrap, std::strlen(kUiPureBootstrap),
                                 "<ui-bootstrap>", JS_EVAL_TYPE_GLOBAL));
    if (JS_IsException(bootstrap.value)) return fail("UI bootstrap error: " + exceptionMessage(ctx), session->timedOut);
    Value eval(ctx, JS_Eval(ctx, script.c_str(), script.size(), "<ui-logic>", JS_EVAL_TYPE_GLOBAL));
    if (session->timedOut || Clock::now() >= session->deadline) {
        clearException(ctx);
        return fail("UI 脚本初始化超时", true);
    }
    if (JS_IsException(eval.value)) return fail(exceptionMessage(ctx));

    auto handle = reinterpret_cast<jlong>(session.get());
    auto result = javaString(env, "{\"ok\":true,\"handle\":" + std::to_string(handle) +
                                  ",\"durationMs\":" + std::to_string(elapsed(start)) + "}");
    if (result) session.release(); // ownership transfers only once the JVM can receive the handle
    return result;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_mygenshin_core_ptc_QuickJsUiNative_nativeCallFunction(
    JNIEnv* env, jobject, jlong handle, jstring jFnName, jstring jStateJson,
    jstring jPayloadJson, jlong timeoutMs
) {
    const auto start = Clock::now();
    auto fail = [&](const std::string& error, bool timedOut = false) {
        return javaString(env, ui_error_envelope(error, timedOut, elapsed(start)));
    };
    if (!handle) return fail("Invalid UI session handle");
    auto* session = reinterpret_cast<UiJsSession*>(handle);
    std::string name, state, payload;
    if (!readString(env, jFnName, name) || name.find('\0') != std::string::npos ||
        !readString(env, jStateJson, state) || !readString(env, jPayloadJson, payload)) {
        return fail("Invalid UI function input");
    }
    std::lock_guard<std::mutex> lock(session->mutex);
    if (!session->ctx || !session->rt) return fail("UI session already destroyed");
    session->timedOut = false;
    session->deadline = deadline(start, timeoutMs > 0 ? timeoutMs : 60);

    std::string json, error;
    bool ok = invoke(session->ctx, name, state, payload, json, error);
    clearException(session->ctx);
    // QuickJS already collects under allocation pressure. Periodically reclaim cycles when idle
    // objects have been released, including those from failed ticks.
    if (++session->calls % 32 == 0) JS_RunGC(session->rt);
    if (session->timedOut || Clock::now() >= session->deadline) return fail("UI 计算或序列化超时", true);
    if (!ok) return fail(error);
    return javaString(env, "{\"ok\":true,\"durationMs\":" + std::to_string(elapsed(start)) +
                           ",\"value\":" + json + "}");
}

extern "C" JNIEXPORT void JNICALL
Java_com_mygenshin_core_ptc_QuickJsUiNative_nativeDestroySession(JNIEnv*, jobject, jlong handle) {
    // All operations, including destruction, run on the same Kotlin worker thread.
    delete reinterpret_cast<UiJsSession*>(handle);
}
