package com.mygenshin.core.network

/**
 * Thread-safe, access-order LRU cache with per-entry TTL, strict entry count cap,
 * and estimated byte budget.
 */
class BoundedLruTtlCache<K : Any, V : Any>(
    private val maxEntries: Int,
    private val maxBytes: Long = Long.MAX_VALUE,
    private val ttlMillis: Long = Long.MAX_VALUE,
    private val sizeEstimator: (V) -> Long = { 1L },
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    init {
        require(maxEntries > 0) { "maxEntries must be > 0" }
        require(maxBytes > 0L) { "maxBytes must be > 0" }
        require(ttlMillis > 0L) { "ttlMillis must be > 0" }
    }

    private data class Entry<V>(
        val value: V,
        val insertedAtMillis: Long,
        val weightBytes: Long,
    )

    private val lock = Any()
    private val map = LinkedHashMap<K, Entry<V>>(16, 0.75f, true)
    private var totalBytes: Long = 0L

    fun get(key: K): V? = synchronized(lock) {
        val now = clock()
        val entry = map[key] ?: return null
        if (isExpired(entry, now)) {
            map.remove(key)
            totalBytes = (totalBytes - entry.weightBytes).coerceAtLeast(0L)
            return null
        }
        entry.value
    }

    fun put(key: K, value: V) {
        val weight = sizeEstimator(value).coerceAtLeast(1L)
        if (weight > maxBytes) {
            // Single entry exceeds the whole cache byte budget; skip caching to avoid evicting everything.
            return
        }
        synchronized(lock) {
            val now = clock()
            purgeExpiredLocked(now)
            val prev = map.remove(key)
            if (prev != null) {
                totalBytes = (totalBytes - prev.weightBytes).coerceAtLeast(0L)
            }
            map[key] = Entry(value = value, insertedAtMillis = now, weightBytes = weight)
            totalBytes += weight
            evictToBoundsLocked()
        }
    }

    fun remove(key: K) = synchronized(lock) {
        val prev = map.remove(key)
        if (prev != null) {
            totalBytes = (totalBytes - prev.weightBytes).coerceAtLeast(0L)
        }
    }

    fun clear() = synchronized(lock) {
        map.clear()
        totalBytes = 0L
    }

    fun size(): Int = synchronized(lock) {
        purgeExpiredLocked(clock())
        map.size
    }

    fun currentBytes(): Long = synchronized(lock) {
        purgeExpiredLocked(clock())
        totalBytes
    }

    private fun isExpired(entry: Entry<V>, now: Long): Boolean =
        ttlMillis != Long.MAX_VALUE && (now - entry.insertedAtMillis) >= ttlMillis

    private fun purgeExpiredLocked(now: Long) {
        if (ttlMillis == Long.MAX_VALUE) return
        val it = map.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (isExpired(e.value, now)) {
                totalBytes = (totalBytes - e.value.weightBytes).coerceAtLeast(0L)
                it.remove()
            }
        }
    }

    private fun evictToBoundsLocked() {
        val it = map.entries.iterator()
        while (it.hasNext() && (map.size > maxEntries || totalBytes > maxBytes)) {
            val eldest = it.next()
            totalBytes = (totalBytes - eldest.value.weightBytes).coerceAtLeast(0L)
            it.remove()
        }
    }
}
