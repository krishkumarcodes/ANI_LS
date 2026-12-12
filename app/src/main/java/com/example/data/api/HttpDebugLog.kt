package com.example.data.api

import com.example.data.model.AnimeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

enum class MockFailMode(val label: String) {
    OFF("OFF"),
    RATE_LIMIT_429("FORCE 429"),
    SERVER_500("FORCE 500"),
    MALFORMED_JSON("MALFORMED JSON")
}

data class HttpLogEntry(
    val id: Long,
    val timestampMs: Long,
    val provider: String,
    val endpoint: String,
    val status: Int,
    val durationMs: Long,
    val bytes: Int,
    val cacheHit: Boolean,
    val retries: Int = 0,
    val note: String? = null
)

data class ProviderFailureStats(
    val requests: Int = 0,
    val cacheHits: Int = 0,
    val failures: Int = 0,
    val retries: Int = 0,
    val bytes: Long = 0L
)

object HttpDebugLog {
    private const val MAX_ENTRIES = 120
    private val seq = AtomicLong(0L)

    private val _entries = MutableStateFlow<List<HttpLogEntry>>(emptyList())
    val entries: StateFlow<List<HttpLogEntry>> = _entries.asStateFlow()

    private val _sessionBytesUsed = MutableStateFlow(0L)
    val sessionBytesUsed: StateFlow<Long> = _sessionBytesUsed.asStateFlow()

    private val _statsByProvider = MutableStateFlow<Map<String, ProviderFailureStats>>(emptyMap())
    val statsByProvider: StateFlow<Map<String, ProviderFailureStats>> = _statsByProvider.asStateFlow()

    private val _errors = MutableStateFlow<List<String>>(emptyList())
    val errors: StateFlow<List<String>> = _errors.asStateFlow()

    private val _mockFailMode = MutableStateFlow(MockFailMode.OFF)
    val mockFailMode: StateFlow<MockFailMode> = _mockFailMode.asStateFlow()

    fun setMockFailMode(mode: MockFailMode) {
        _mockFailMode.value = mode
    }

    fun recordRequest(
        provider: String,
        endpoint: String,
        status: Int,
        durationMs: Long,
        bytes: Int,
        cacheHit: Boolean,
        retries: Int = 0,
        note: String? = null
    ) {
        val entry = HttpLogEntry(
            id = seq.incrementAndGet(),
            timestampMs = System.currentTimeMillis(),
            provider = provider,
            endpoint = endpoint.take(64),
            status = status,
            durationMs = durationMs,
            bytes = bytes,
            cacheHit = cacheHit,
            retries = retries,
            note = note
        )
        synchronized(this) {
            val updated = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
            _entries.value = updated

            if (!cacheHit && bytes > 0) {
                _sessionBytesUsed.value += bytes
            }

            val curMap = _statsByProvider.value.toMutableMap()
            val cur = curMap[provider] ?: ProviderFailureStats()
            val isFailure = !cacheHit && (status == 0 || status >= 400)
            curMap[provider] = cur.copy(
                requests = cur.requests + 1,
                cacheHits = cur.cacheHits + if (cacheHit) 1 else 0,
                failures = cur.failures + if (isFailure) 1 else 0,
                retries = cur.retries + retries,
                bytes = cur.bytes + if (cacheHit) 0 else bytes
            )
            _statsByProvider.value = curMap
        }
    }

    fun recordImageBytes(bytes: Int) {
        if (bytes > 0) {
            synchronized(this) {
                _sessionBytesUsed.value += bytes
            }
        }
    }

    fun recordError(message: String) {
        synchronized(this) {
            val clean = message.take(160)
            _errors.value = (listOf(clean) + _errors.value).take(50)
        }
    }

    fun recordCacheHit(source: AnimeSource, label: String, bytes: Int = 0) {
        recordRequest(
            provider = source.shortCode,
            endpoint = label,
            status = 200,
            durationMs = 1L,
            bytes = bytes,
            cacheHit = true
        )
    }

    fun clear() {
        synchronized(this) {
            _entries.value = emptyList()
            _statsByProvider.value = emptyMap()
            _errors.value = emptyList()
        }
    }
}
