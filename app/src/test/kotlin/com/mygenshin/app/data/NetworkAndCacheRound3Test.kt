package com.mygenshin.app.data

import com.mygenshin.core.network.BoundedLruTtlCache
import com.mygenshin.core.network.NetworkClients
import com.mygenshin.core.network.NetworkErrorSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkAndCacheRound3Test {

    @Test
    fun `BoundedLruTtlCache enforces access-order LRU, entry limit, byte budget, and TTL`() {
        var now = 1_000L
        val cache = BoundedLruTtlCache<String, String>(
            maxEntries = 2,
            maxBytes = 100L,
            ttlMillis = 500L,
            sizeEstimator = { it.length.toLong() },
            clock = { now },
        )

        cache.put("a", "1234567890")
        cache.put("b", "1234567890")
        // Touch "a" so "b" becomes least recently used
        assertEquals("1234567890", cache.get("a"))
        cache.put("c", "1234567890")
        assertNotNull(cache.get("a"))
        assertNull(cache.get("b"))
        assertNotNull(cache.get("c"))
        assertEquals(2, cache.size())

        // Byte budget eviction: inserting 95 bytes evicts older entries
        cache.put("big", "x".repeat(95))
        assertEquals(1, cache.size())
        assertEquals("x".repeat(95), cache.get("big"))

        // Single entry exceeding total byte budget is skipped without clearing existing entries
        cache.put("too_big", "y".repeat(200))
        assertEquals("x".repeat(95), cache.get("big"))
        assertNull(cache.get("too_big"))

        // TTL expiration
        now += 600L
        assertNull(cache.get("big"))
        assertEquals(0, cache.size())
        assertEquals(0L, cache.currentBytes())
    }

    @Test
    fun `NetworkErrorSanitizer redacts bearer tokens, sk keys, and cookie fields`() {
        val raw = """
            {"error":"Unauthorized with Bearer eyJhbGciOiJIUzI1NiJ9.secret.sig",
             "key":"sk-proj-1234567890abcdef",
             "cookie_token_v2":"v2_super_secret_token",
             "stoken":"st_secret_999"}
        """.trimIndent()
        val sanitized = NetworkErrorSanitizer.sanitizeBodySnippet(raw, maxChars = 240)
        assertFalse(sanitized.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(sanitized.contains("1234567890abcdef"))
        assertFalse(sanitized.contains("v2_super_secret_token"))
        assertFalse(sanitized.contains("st_secret_999"))
        assertTrue(sanitized.contains("Bearer [REDACTED]"))
        assertTrue(sanitized.contains("sk-[REDACTED]"))
        assertTrue(sanitized.contains("[REDACTED]"))
    }

    @Test
    fun `NetworkClients derived clients share connection pool and keep distinct timeouts`() {
        val standard = NetworkClients.standardApi
        val snap = NetworkClients.snapMetadata
        val ai = NetworkClients.aiStream
        val coil = NetworkClients.coilImage

        assertSame(standard.connectionPool, snap.connectionPool)
        assertSame(standard.connectionPool, ai.connectionPool)
        assertSame(standard.connectionPool, coil.connectionPool)

        assertEquals(15_000, standard.connectTimeoutMillis)
        assertEquals(6_000, snap.connectTimeoutMillis)
        assertEquals(300_000, ai.readTimeoutMillis)
        assertEquals(12, coil.dispatcher.maxRequestsPerHost)
        assertTrue(standard.interceptors.isEmpty())
    }
}
