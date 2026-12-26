// Reuse QuickJS's length-aware codecs. cutils.h requires a C translation unit.
#include "cutils.h"

size_t ptc_encode_utf8(char *dst, size_t capacity, const uint16_t *src, size_t length) {
    return utf8_encode_buf16(dst, capacity, src, length);
}

size_t ptc_decode_utf8(uint16_t *dst, size_t capacity, const char *src, size_t length) {
    return utf8_decode_buf16(dst, capacity, src, length);
}
