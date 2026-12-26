package com.mygenshin.core.genui.protocol

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * RFC 6901 JSON Pointer resolver and immutable upsert/patch engine for A2UI Data Models.
 *
 * Supports:
 * - Absolute paths starting with `/` (resolved from root scope)
 * - Empty path `""` (root object itself)
 * - Relative paths without leading `/` resolved against a collection template scope
 *   (e.g., `name` inside `/items/2` resolves to `/items/2/name`).
 */
object JsonPointer {

    const val MAX_POINTER_DEPTH = 16

    fun isValidPointer(path: String): Boolean {
        if (path.isEmpty() || path == "/") return true
        return path.startsWith("/") && parseSegments(path).size <= MAX_POINTER_DEPTH
    }

    fun resolvePath(path: String, scopePrefix: String = ""): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return scopePrefix
        if (trimmed.startsWith("/")) return trimmed
        val cleanScope = scopePrefix.trimEnd('/')
        return if (cleanScope.isEmpty()) "/$trimmed" else "$cleanScope/$trimmed"
    }

    fun parseSegments(pointer: String): List<String> {
        if (pointer.isEmpty() || pointer == "/") return emptyList()
        val stripped = if (pointer.startsWith("/")) pointer.substring(1) else pointer
        if (stripped.isEmpty()) return emptyList()
        return stripped.split('/').map { unescapeSegment(it) }
    }

    fun escapeSegment(segment: String): String =
        segment.replace("~", "~0").replace("/", "~1")

    fun unescapeSegment(segment: String): String =
        segment.replace("~1", "/").replace("~0", "~")

    fun get(root: JsonElement, pointer: String, scopePrefix: String = ""): JsonElement? {
        val fullPath = resolvePath(pointer, scopePrefix)
        val segments = parseSegments(fullPath)
        if (segments.size > MAX_POINTER_DEPTH) return null
        var current: JsonElement = root
        for (segment in segments) {
            current = when (current) {
                is JsonObject -> current[segment] ?: return null
                is JsonArray -> {
                    val idx = segment.toIntOrNull() ?: return null
                    if (idx < 0 || idx >= current.size) return null
                    current[idx]
                }
                else -> return null
            }
        }
        return current
    }

    /**
     * Immutably upserts [value] at [pointer], auto-creating intermediate JSON objects per A2UI v0.9
     * `updateDataModel` semantics. Returns the updated root [JsonObject], or null if root replacement
     * is non-object or an invalid array index is encountered.
     */
    fun upsert(root: JsonObject, pointer: String, value: JsonElement): JsonObject? {
        val trimmed = pointer.trim()
        if (trimmed.isEmpty() || trimmed == "/") {
            return value as? JsonObject
        }
        val segments = parseSegments(trimmed)
        if (segments.isEmpty()) return value as? JsonObject
        if (segments.size > MAX_POINTER_DEPTH) return null
        val updated = upsertRecursive(root, segments, 0, value)
        return updated as? JsonObject
    }

    private fun upsertRecursive(
        current: JsonElement?,
        segments: List<String>,
        depth: Int,
        value: JsonElement,
    ): JsonElement? {
        if (depth >= segments.size) return value
        val key = segments[depth]

        return when (current) {
            is JsonArray -> {
                val idx = key.toIntOrNull()
                if (idx != null && idx >= 0 && idx < current.size) {
                    val nextChild = upsertRecursive(current[idx], segments, depth + 1, value) ?: return null
                    buildJsonArray {
                        current.forEachIndexed { i, el ->
                            add(if (i == idx) nextChild else el)
                        }
                    }
                } else {
                    // Reject invalid array index writes instead of corrupting the array into an object
                    null
                }
            }
            is JsonObject -> {
                val nextChild = upsertRecursive(current[key], segments, depth + 1, value) ?: return null
                buildJsonObject {
                    current.forEach { (k, v) -> if (k != key) put(k, v) }
                    put(key, nextChild)
                }
            }
            else -> {
                val nextChild = upsertRecursive(null, segments, depth + 1, value) ?: return null
                buildJsonObject { put(key, nextChild) }
            }
        }
    }

    fun remove(root: JsonObject, pointer: String): JsonObject {
        val segments = parseSegments(pointer)
        if (segments.isEmpty()) return root
        return (removeRecursive(root, segments, 0) as? JsonObject) ?: root
    }

    private fun removeRecursive(
        current: JsonElement,
        segments: List<String>,
        depth: Int,
    ): JsonElement {
        val key = segments[depth]
        val isLast = depth == segments.lastIndex
        return when (current) {
            is JsonObject -> {
                if (!current.containsKey(key)) return current
                buildJsonObject {
                    current.forEach { (k, v) ->
                        if (k != key) {
                            put(k, v)
                        } else if (!isLast) {
                            put(k, removeRecursive(v, segments, depth + 1))
                        }
                    }
                }
            }
            is JsonArray -> {
                val idx = key.toIntOrNull() ?: return current
                if (idx !in current.indices) return current
                buildJsonArray {
                    current.forEachIndexed { i, el ->
                        if (i != idx) {
                            add(el)
                        } else if (!isLast) {
                            add(removeRecursive(el, segments, depth + 1))
                        }
                    }
                }
            }
            else -> current
        }
    }

    fun utf8ByteSize(element: JsonElement): Int =
        element.toString().toByteArray(Charsets.UTF_8).size
}
