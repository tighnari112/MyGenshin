package com.mygenshin.core.network

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttpClient factory for MyGenshin.
 *
 * All derived clients share the base [ConnectionPool] and platform TLS/DNS setup via
 * [OkHttpClient.newBuilder] while preserving isolated timeouts and dispatchers where needed.
 *
 * Security rule: NEVER attach account cookies or AI Authorization interceptors to the shared
 * base client — per-request headers stay scoped to each API client.
 */
object NetworkClients {

    private val sharedConnectionPool: ConnectionPool by lazy {
        ConnectionPool(
            maxIdleConnections = 16,
            keepAliveDuration = 5,
            timeUnit = TimeUnit.MINUTES,
        )
    }

    private val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Standard REST APIs (Yatta, Enka, BWIKI, Miyoushe community & account). */
    val standardApi: OkHttpClient by lazy {
        baseClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /** Fast-fail multi-mirror metadata client (Snap.Metadata). */
    val snapMetadata: OkHttpClient by lazy {
        baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /** Long-lived SSE streaming client for OpenAI-compatible AI providers. */
    val aiStream: OkHttpClient by lazy {
        baseClient.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /** Dedicated image-loading client with isolated concurrency dispatcher for Coil. */
    val coilImage: OkHttpClient by lazy {
        baseClient.newBuilder()
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = 32
                    maxRequestsPerHost = 12
                },
            )
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}
