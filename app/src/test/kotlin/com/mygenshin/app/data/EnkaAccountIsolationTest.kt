package com.mygenshin.app.data

import com.mygenshin.core.model.EnkaProfile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnkaAccountIsolationTest {
    private val a = EnkaProfile("100000001", "A")
    private val b = EnkaProfile("100000002", "B")

    @Test
    fun explicitAndActiveUidNeverReadAnotherProfile() = runBlocking {
        val resolver = EnkaProfileResolver(a.uid, { uid -> b.takeIf { uid == b.uid } }, { error("Offline lookup") })
        assertNull(resolver.resolve().profile)
        assertEquals(b, resolver.resolve(b.uid).profile)
        assertNull(resolver.resolve("100000003").profile)
        assertNull(EnkaProfileResolver("", { b }, { b }).resolve().profile)
    }

    @Test
    fun refreshOnlyFallsBackToSameUidEvenForCorruptRowsAndResponses() = runBlocking {
        val resolver = EnkaProfileResolver(a.uid, { a }, { b }) { _, _ -> Result.success(b) }
        assertEquals(a, resolver.resolve(allowNetwork = true).profile)
        val corrupt = EnkaProfileResolver(a.uid, { b }, { b }) { _, _ -> Result.failure(Exception("offline")) }
        assertNull(corrupt.resolve(allowNetwork = true).profile)
    }

    @Test
    fun onlyImplicitLoggedOutReadsUseOfflineSource() = runBlocking {
        val resolver = EnkaProfileResolver(null, { null }, { b }) { _, _ -> error("Offline network request") }
        val fallback = resolver.resolve(allowNetwork = true)
        assertTrue(fallback.isOfflineFallback)
        assertEquals("offline_enka_showcase", fallback.source)
        assertEquals(b, fallback.profile)
        assertFalse(resolver.resolve(a.uid).isOfflineFallback)
        assertNull(resolver.resolve(a.uid).profile)
    }

    @Test
    fun accountSnapshotIsTakenAtBridgeCreation() = runBlocking {
        val fixture = ToolFixture()
        fixture.uid = a.uid
        val bridge = fixture.bridge("查询账号")
        fixture.uid = b.uid
        assertTrue(bridge.invoke("account.getActive", "{}").jsonResult.contains(a.uid))
        assertTrue(fixture.bridge("").invoke("account.getActive", "{}").jsonResult.contains(b.uid))
    }
}
