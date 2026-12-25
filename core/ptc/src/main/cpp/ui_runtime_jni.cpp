#include <jni.h>
#include <chrono>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>

extern "C" {
#include "quickjs.h"
}

namespace {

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

std::string ui_json_escape(const std::string& input) {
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

std::string ui_format_exception(JSContext* ctx) {
    JSValue exc = JS_GetException(ctx);
    const char* msg = JS_ToCString(ctx, exc);
    std::string message = msg ? msg : "UI JavaScript error";
    if (msg) JS_FreeCString(ctx, msg);
    JS_FreeValue(ctx, exc);
    return message;
}

std::string ui_error_envelope(const std::string& err, bool timedOut, long long durationMs) {
    return "{\"ok\":false,\"timedOut\":" + std::string(timedOut ? "true" : "false") +
           ",\"durationMs\":" + std::to_string(durationMs) +
           ",\"error\":\"" + ui_json_escape(err) + "\"}";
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

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_mygenshin_core_ptc_QuickJsUiNative_nativeCreateSession(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring jScript,
    jlong initTimeoutMs,
    jlong memoryLimitBytes,
    jlong stackLimitBytes
) {
    auto startTime = std::chrono::steady_clock::now();
    const char* scriptChars = env->GetStringUTFChars(jScript, nullptr);
    std::string userScript(scriptChars ? scriptChars : "");
    if (scriptChars) env->ReleaseStringUTFChars(jScript, scriptChars);

    auto* session = new (std::nothrow) UiJsSession();
    if (!session) {
        return env->NewStringUTF(ui_error_envelope("Failed to allocate UI session", false, 0).c_str());
    }

    session->rt = JS_NewRuntime();
    if (!session->rt) {
        delete session;
        return env->NewStringUTF(ui_error_envelope("Failed to allocate UI QuickJS runtime", false, 0).c_str());
    }

    size_t memCap = memoryLimitBytes > 0 ? static_cast<size_t>(memoryLimitBytes) : static_cast<size_t>(6 * 1024 * 1024);
    size_t stackCap = stackLimitBytes > 0 ? static_cast<size_t>(stackLimitBytes) : static_cast<size_t>(256 * 1024);
    JS_SetMemoryLimit(session->rt, memCap);
    JS_SetMaxStackSize(session->rt, stackCap);
    JS_SetInterruptHandler(session->rt, ui_interrupt_handler, session);

    session->ctx = JS_NewContext(session->rt);
    if (!session->ctx) {
        delete session;
        return env->NewStringUTF(ui_error_envelope("Failed to allocate UI QuickJS context", false, 0).c_str());
    }

    long long timeout = initTimeoutMs > 0 ? static_cast<long long>(initTimeoutMs) : 120LL;
    session->timedOut = false;
    session->deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(timeout);

    // 1. Evaluate pure zero-privilege bootstrap
    JSValue bootVal = JS_Eval(
        session->ctx,
        kUiPureBootstrap,
        std::strlen(kUiPureBootstrap),
        "<ui-bootstrap>",
        JS_EVAL_TYPE_GLOBAL
    );
    if (JS_IsException(bootVal)) {
        std::string err = ui_format_exception(session->ctx);
        JS_FreeValue(session->ctx, bootVal);
        delete session;
        auto dur = std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now() - startTime
        ).count();
        return env->NewStringUTF(ui_error_envelope("UI bootstrap error: " + err, false, dur).c_str());
    }
    JS_FreeValue(session->ctx, bootVal);

    // 2. Evaluate surface logic script (defines compute(state) and/or __ui_handlers)
    JSValue evalVal = JS_Eval(
        session->ctx,
        userScript.c_str(),
        userScript.size(),
        "<ui-logic>",
        JS_EVAL_TYPE_GLOBAL
    );
    auto dur = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - startTime
    ).count();

    if (JS_IsException(evalVal)) {
        bool timedOut = session->timedOut;
        std::string err = timedOut ? "UI 脚本初始化超时" : ui_format_exception(session->ctx);
        JS_FreeValue(session->ctx, evalVal);
        delete session;
        return env->NewStringUTF(ui_error_envelope(err, timedOut, dur).c_str());
    }
    JS_FreeValue(session->ctx, evalVal);

    auto handle = reinterpret_cast<jlong>(session);
    std::string ok = "{\"ok\":true,\"handle\":" + std::to_string(handle) +
                     ",\"durationMs\":" + std::to_string(dur) + "}";
    return env->NewStringUTF(ok.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_mygenshin_core_ptc_QuickJsUiNative_nativeCallFunction(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jstring jFnName,
    jstring jStateJson,
    jstring jPayloadJson,
    jlong timeoutMs
) {
    auto startTime = std::chrono::steady_clock::now();
    if (handle == 0) {
        return env->NewStringUTF(ui_error_envelope("Invalid UI session handle", false, 0).c_str());
    }
    auto* session = reinterpret_cast<UiJsSession*>(handle);

    const char* fnChars = env->GetStringUTFChars(jFnName, nullptr);
    const char* stateChars = env->GetStringUTFChars(jStateJson, nullptr);
    const char* payloadChars = env->GetStringUTFChars(jPayloadJson, nullptr);
    std::string fnName(fnChars ? fnChars : "compute");
    std::string stateJson(stateChars ? stateChars : "{}");
    std::string payloadJson(payloadChars ? payloadChars : "{}");
    if (fnChars) env->ReleaseStringUTFChars(jFnName, fnChars);
    if (stateChars) env->ReleaseStringUTFChars(jStateJson, stateChars);
    if (payloadChars) env->ReleaseStringUTFChars(jPayloadJson, payloadChars);

    std::lock_guard<std::mutex> lock(session->mutex);
    if (!session->ctx || !session->rt) {
        return env->NewStringUTF(ui_error_envelope("UI session already destroyed", false, 0).c_str());
    }

    long long timeout = timeoutMs > 0 ? static_cast<long long>(timeoutMs) : 60LL;
    session->timedOut = false;
    session->deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(timeout);

    JSContext* ctx = session->ctx;
    JSValue globalObj = JS_GetGlobalObject(ctx);

    // Look up function in __ui_handlers[fnName] first, then globalThis[fnName]
    JSValue fnVal = JS_UNDEFINED;
    JSValue handlersObj = JS_GetPropertyStr(ctx, globalObj, "__ui_handlers");
    if (JS_IsObject(handlersObj)) {
        fnVal = JS_GetPropertyStr(ctx, handlersObj, fnName.c_str());
    }
    JS_FreeValue(ctx, handlersObj);
    if (!JS_IsFunction(ctx, fnVal)) {
        JS_FreeValue(ctx, fnVal);
        fnVal = JS_GetPropertyStr(ctx, globalObj, fnName.c_str());
    }

    if (!JS_IsFunction(ctx, fnVal)) {
        JS_FreeValue(ctx, fnVal);
        JS_FreeValue(ctx, globalObj);
        auto dur = std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now() - startTime
        ).count();
        return env->NewStringUTF(ui_error_envelope("UI 函数不存在: " + fnName, false, dur).c_str());
    }

    JSValue stateArg = JS_ParseJSON(ctx, stateJson.c_str(), stateJson.size(), "<state>");
    if (JS_IsException(stateArg)) {
        std::string err = ui_format_exception(ctx);
        JS_FreeValue(ctx, stateArg);
        JS_FreeValue(ctx, fnVal);
        JS_FreeValue(ctx, globalObj);
        auto dur = std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now() - startTime
        ).count();
        return env->NewStringUTF(ui_error_envelope("State JSON parse error: " + err, false, dur).c_str());
    }

    JSValue payloadArg = JS_ParseJSON(ctx, payloadJson.c_str(), payloadJson.size(), "<payload>");
    if (JS_IsException(payloadArg)) {
        JS_FreeValue(ctx, payloadArg);
        JSValue ignored = JS_GetException(ctx);
        JS_FreeValue(ctx, ignored);
        payloadArg = JS_NewObject(ctx);
    }

    JSValue argv[2] = { stateArg, payloadArg };
    JSValue resVal = JS_Call(ctx, fnVal, JS_UNDEFINED, 2, argv);

    JS_FreeValue(ctx, stateArg);
    JS_FreeValue(ctx, payloadArg);
    JS_FreeValue(ctx, fnVal);
    JS_FreeValue(ctx, globalObj);

    auto dur = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - startTime
    ).count();

    if (JS_IsException(resVal)) {
        bool timedOut = session->timedOut;
        std::string err = timedOut ? "UI 计算超时（已触发 60ms 安全中断）" : ui_format_exception(ctx);
        JS_FreeValue(ctx, resVal);
        return env->NewStringUTF(ui_error_envelope(err, timedOut, dur).c_str());
    }

    std::string outJson = "null";
    if (!JS_IsUndefined(resVal) && !JS_IsNull(resVal)) {
        JSValue strVal = JS_JSONStringify(ctx, resVal, JS_UNDEFINED, JS_UNDEFINED);
        if (!JS_IsException(strVal) && !JS_IsUndefined(strVal)) {
            const char* raw = JS_ToCString(ctx, strVal);
            if (raw) {
                outJson = raw;
                JS_FreeCString(ctx, raw);
            }
        } else if (JS_HasException(ctx)) {
            JSValue ignored = JS_GetException(ctx);
            JS_FreeValue(ctx, ignored);
        }
        JS_FreeValue(ctx, strVal);
    }
    JS_FreeValue(ctx, resVal);

    // Run lightweight GC if heap pressure rises
    JS_RunGC(session->rt);

    std::string envelope = "{\"ok\":true,\"durationMs\":" + std::to_string(dur) +
                           ",\"value\":" + outJson + "}";
    return env->NewStringUTF(envelope.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_mygenshin_core_ptc_QuickJsUiNative_nativeDestroySession(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle
) {
    if (handle == 0) return;
    auto* session = reinterpret_cast<UiJsSession*>(handle);
    {
        std::lock_guard<std::mutex> lock(session->mutex);
        if (session->ctx) {
            JS_FreeContext(session->ctx);
            session->ctx = nullptr;
        }
        if (session->rt) {
            JS_FreeRuntime(session->rt);
            session->rt = nullptr;
        }
    }
    delete session;
}
