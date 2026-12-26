#pragma once

#include <jni.h>
#include <chrono>
#include <string>
#include <string_view>
#include <vector>

extern "C" {
#include "quickjs.h"
size_t ptc_encode_utf8(char*, size_t, const uint16_t*, size_t);
size_t ptc_decode_utf8(uint16_t*, size_t, const char*, size_t);
}

namespace ptc {
using Clock = std::chrono::steady_clock;

// QuickJS uses standard UTF-8. JNI's Modified UTF-8 cannot directly represent NUL or
// supplementary code points in that format. Cross JNI as explicit-length UTF-16 instead.
inline bool readString(JNIEnv* env, jstring input, std::string& out) {
    if (!input) return false;
    const auto len = env->GetStringLength(input);
    out.resize(static_cast<size_t>(len) * 3 + 1);
    const auto* chars = env->GetStringChars(input, nullptr);
    if (!chars) return false; // propagate pending JVM allocation failure
    auto bytes = ptc_encode_utf8(out.data(), out.size(), chars, len);
    env->ReleaseStringChars(input, chars);
    out.resize(bytes);
    return true;
}

inline jstring javaString(JNIEnv* env, std::string_view input) {
    if (env->ExceptionCheck()) return nullptr;
    std::vector<jchar> chars(input.size() + 1);
    const auto len = ptc_decode_utf8(chars.data(), chars.size(), input.data(), input.size());
    return env->NewString(chars.data(), static_cast<jsize>(len));
}

inline std::string_view utf8Prefix(std::string_view input, size_t limit) {
    if (input.size() <= limit) return input;
    while (limit && (input[limit] & 0xc0) == 0x80) --limit;
    return input.substr(0, limit);
}

struct LocalRef {
    JNIEnv* env;
    jobject ref;
    LocalRef(JNIEnv* env, jobject ref) : env(env), ref(ref) {}
    LocalRef(const LocalRef&) = delete;
    ~LocalRef() { if (ref) env->DeleteLocalRef(ref); }
};

struct Value {
    JSContext* ctx;
    JSValue value;
    Value(JSContext* ctx, JSValue value) : ctx(ctx), value(value) {}
    Value(const Value&) = delete;
    ~Value() { JS_FreeValue(ctx, value); }
};

inline void clearException(JSContext* ctx) {
    if (JS_HasException(ctx)) JS_FreeValue(ctx, JS_GetException(ctx));
}

inline std::string describe(JSContext* ctx, JSValueConst val) {
    size_t size = 0;
    const char* text = JS_ToCStringLen(ctx, &size, val);
    if (!text) {
        clearException(ctx);
        return "JavaScript error";
    }
    std::string msg(utf8Prefix({text, size}, 4096));
    JS_FreeCString(ctx, text);
    return msg;
}

inline std::string exceptionMessage(JSContext* ctx) {
    Value exc(ctx, JS_GetException(ctx));
    return describe(ctx, exc.value);
}

inline bool stringify(JSContext* ctx, JSValueConst value, std::string& out, std::string& error) {
    Value json(ctx, JS_JSONStringify(ctx, value, JS_UNDEFINED, JS_UNDEFINED));
    if (JS_IsException(json.value) || JS_IsUndefined(json.value)) {
        error = JS_HasException(ctx) ? exceptionMessage(ctx) : "Value is not JSON serializable";
        return false;
    }
    size_t size = 0;
    const char* str = JS_ToCStringLen(ctx, &size, json.value);
    if (!str) {
        error = JS_HasException(ctx) ? exceptionMessage(ctx) : "JSON string conversion failed";
        return false;
    }
    constexpr size_t kMaxJsonBytes = 1024 * 1024;
    if (size <= kMaxJsonBytes) out.assign(str, size);
    else error = "JSON result exceeds 1 MiB";
    JS_FreeCString(ctx, str);
    return size <= kMaxJsonBytes;
}

inline std::string json_escape(const std::string& input) {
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
} // namespace ptc
