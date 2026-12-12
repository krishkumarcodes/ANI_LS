package com.example.data.api

import com.example.data.model.AnimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.random.Random

class TerminalApiException(
    val code: Int,
    val terminalMessage: String,
    val retryAfterSec: Int? = null
) : IOException(terminalMessage)

enum class RequestPriority {
    USER,
    BACKGROUND
}

/**
 * Per-provider token-bucket & spacing scheduler.
 * Reserves quota headroom exclusively for USER requests so BACKGROUND prefetches/categories
 * never starve search or detail navigation, and lets USER preempt sleeping background slots.
 */
private class ProviderRateLimiter(
    private val minSpacingMs: Long,
    private val maxPerMinute: Int,
    private val reservedForUser: Int = 6
) {
    private val mutex = Mutex()
    private var nextSlotMs = 0L
    private val windowTimestamps = ArrayDeque<Long>()

    @Volatile
    private var cooldownUntilMs: Long = 0L

    fun markRateLimited(durationMs: Long) {
        val target = System.currentTimeMillis() + durationMs.coerceIn(1_000L, 45_000L)
        if (target > cooldownUntilMs) {
            cooldownUntilMs = target
        }
    }

    fun remainingCooldownMsSync(): Long = (cooldownUntilMs - System.currentTimeMillis()).coerceAtLeast(0L)

    fun clearCooldown() {
        cooldownUntilMs = 0L
    }

    suspend fun acquire(priority: RequestPriority) {
        val effectiveCap = if (priority == RequestPriority.BACKGROUND) {
            (maxPerMinute - reservedForUser).coerceAtLeast(1)
        } else {
            maxPerMinute
        }
        val effectiveSpacing = if (priority == RequestPriority.BACKGROUND) {
            maxOf(minSpacingMs * 2L, 400L)
        } else {
            minSpacingMs
        }

        while (true) {
            val waitMs = mutex.withLock {
                val now = System.currentTimeMillis()
                while (windowTimestamps.isNotEmpty() && now - windowTimestamps.first() >= 60_000L) {
                    windowTimestamps.removeFirst()
                }
                val windowWait = if (windowTimestamps.size >= effectiveCap) {
                    (60_000L - (now - windowTimestamps.first()) + 40L).coerceAtLeast(50L)
                } else 0L

                val slotWait = (nextSlotMs - now).coerceAtLeast(0L)
                val totalWait = maxOf(windowWait, slotWait)

                if (totalWait <= 0L) {
                    nextSlotMs = now + effectiveSpacing
                    windowTimestamps.addLast(now)
                    0L
                } else {
                    // Yield slightly longer in BACKGROUND so USER wakes first
                    if (priority == RequestPriority.BACKGROUND) totalWait + 45L else totalWait
                }
            }
            if (waitMs <= 0L) return
            delay(waitMs)
        }
    }

    suspend fun currentUsage(): Pair<Int, Int> = mutex.withLock {
        val now = System.currentTimeMillis()
        while (windowTimestamps.isNotEmpty() && now - windowTimestamps.first() >= 60_000L) {
            windowTimestamps.removeFirst()
        }
        windowTimestamps.size to maxPerMinute
    }

    suspend fun reset() = mutex.withLock {
        nextSlotMs = 0L
        cooldownUntilMs = 0L
        windowTimestamps.clear()
    }
}

/** Counts real bytes read even when Transfer-Encoding: chunked omits Content-Length (-1). */
private class CountingResponseBody(
    private val delegate: ResponseBody,
    private val onBytesRead: (Int) -> Unit
) : ResponseBody() {
    private var bufferedSource: BufferedSource? = null

    override fun contentType(): MediaType? = delegate.contentType()
    override fun contentLength(): Long = delegate.contentLength()

    override fun source(): BufferedSource {
        if (bufferedSource == null) {
            val counting = object : ForwardingSource(delegate.source()) {
                override fun read(sink: Buffer, byteCount: Long): Long {
                    val bytes = super.read(sink, byteCount)
                    if (bytes > 0L) {
                        onBytesRead(bytes.toInt())
                    }
                    return bytes
                }
            }
            bufferedSource = counting.buffer()
        }
        return bufferedSource!!
    }

    override fun close() {
        delegate.close()
    }
}

object NetworkClient {
    const val USER_AGENT = "ANI_LS/1.0.6 (Android)"
    val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val connectionPool = ConnectionPool(12, 5, TimeUnit.MINUTES)

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(connectionPool)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .callTimeout(11, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false) // Handled explicitly with jittered backoff
        .build()

    // Dedicated image OkHttp client capping concurrent decodes/fetches (6 max) + accurate stream byte counting
    val imageOkHttp: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(connectionPool)
        .dispatcher(Dispatcher().apply {
            maxRequests = 8
            maxRequestsPerHost = 4
        })
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
            val req = chain.request().newBuilder()
                .header("User-Agent", USER_AGENT)
                .build()
            val res = chain.proceed(req)
            val body = res.body
            if (body != null) {
                res.newBuilder()
                    .body(CountingResponseBody(body) { readBytes ->
                        HttpDebugLog.recordImageBytes(readBytes)
                    })
                    .build()
            } else res
        }
        .build()

    private val pingHttp: OkHttpClient = okHttp.newBuilder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .writeTimeout(2500, TimeUnit.MILLISECONDS)
        .callTimeout(3000, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val limiters = mapOf(
        AnimeSource.ANILIST to ProviderRateLimiter(minSpacingMs = 240L, maxPerMinute = 28, reservedForUser = 8),
        AnimeSource.JIKAN to ProviderRateLimiter(minSpacingMs = 380L, maxPerMinute = 56, reservedForUser = 10),
        AnimeSource.KITSU to ProviderRateLimiter(minSpacingMs = 180L, maxPerMinute = 220, reservedForUser = 20),
        AnimeSource.SHIKIMORI to ProviderRateLimiter(minSpacingMs = 220L, maxPerMinute = 80, reservedForUser = 12)
    )

    suspend fun getQuotaUsage(source: AnimeSource): Pair<Int, Int> {
        return limiters[source]?.currentUsage() ?: (0 to 60)
    }

    fun remainingRateLimitCooldownMs(source: AnimeSource): Long =
        limiters[source]?.remainingCooldownMsSync() ?: 0L

    fun isRateLimited(source: AnimeSource): Boolean = remainingRateLimitCooldownMs(source) > 0L

    fun clearRateLimitCooldown(source: AnimeSource? = null) {
        if (source == null) {
            limiters.values.forEach { it.clearCooldown() }
        } else {
            limiters[source]?.clearCooldown()
        }
    }

    private val inFlight = ConcurrentHashMap<String, Deferred<String>>()

    suspend fun resetAllQueuesAndLimiters() {
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        limiters.values.forEach { it.reset() }
    }

    suspend fun getString(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxRetries: Int = 1,
        fastPing: Boolean = false,
        bypassDedupe: Boolean = false,
        source: AnimeSource? = null,
        providerTag: String? = null,
        endpointLabel: String = url.substringAfter("://").substringAfter('/'),
        priority: RequestPriority = RequestPriority.USER,
        failFastOn429: Boolean = false
    ): String {
        val dedupeKey = if (fastPing || bypassDedupe) null else "GET:$url"
        return executeDeduped(dedupeKey) {
            val request = Request.Builder()
                .url(url)
                .apply {
                    header("User-Agent", USER_AGENT)
                    headers.forEach { (k, v) -> header(k, v) }
                }
                .get()
                .build()
            val resolvedSrc = source ?: inferSource(url)
            executeWithRetry(
                request = request,
                maxRetries = if (fastPing) 0 else maxRetries.coerceIn(0, 2),
                client = if (fastPing) pingHttp else okHttp,
                source = resolvedSrc,
                providerTag = providerTag ?: resolvedSrc.shortCode,
                endpointLabel = endpointLabel,
                priority = priority,
                fastPing = fastPing,
                failFastOn429 = failFastOn429
            )
        }
    }

    suspend fun postJson(
        url: String,
        bodyJson: String,
        headers: Map<String, String> = emptyMap(),
        maxRetries: Int = 1,
        fastPing: Boolean = false,
        bypassDedupe: Boolean = false,
        source: AnimeSource? = AnimeSource.ANILIST,
        providerTag: String? = null,
        endpointLabel: String = "graphql",
        priority: RequestPriority = RequestPriority.USER,
        failFastOn429: Boolean = false
    ): String {
        val dedupeKey = if (fastPing || bypassDedupe) null else "POST:$url:${bodyJson.hashCode()}:${bodyJson.length}"
        return executeDeduped(dedupeKey) {
            val request = Request.Builder()
                .url(url)
                .apply {
                    header("User-Agent", USER_AGENT)
                    header("Content-Type", "application/json")
                    header("Accept", "application/json")
                    headers.forEach { (k, v) -> header(k, v) }
                }
                .post(bodyJson.toRequestBody(jsonMediaType))
                .build()
            val resolvedSrc = source ?: inferSource(url)
            executeWithRetry(
                request = request,
                maxRetries = if (fastPing) 0 else maxRetries.coerceIn(0, 2),
                client = if (fastPing) pingHttp else okHttp,
                source = resolvedSrc,
                providerTag = providerTag ?: resolvedSrc.shortCode,
                endpointLabel = endpointLabel,
                priority = priority,
                fastPing = fastPing,
                failFastOn429 = failFastOn429
            )
        }
    }

    suspend fun postMultipartImage(
        url: String,
        imageBytes: ByteArray,
        mimeType: String = "image/jpeg",
        providerTag: String = "TM",
        endpointLabel: String = "search:screenshot"
    ): String {
        val mediaType = mimeType.toMediaType()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "image",
                "screenshot.jpg",
                imageBytes.toRequestBody(mediaType)
            )
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .post(body)
            .build()
        val start = System.currentTimeMillis()
        val res = awaitCall(okHttp, request)
        val duration = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        val totalBytes = res.body.toByteArray().size + imageBytes.size
        HttpDebugLog.recordRequest(
            provider = providerTag,
            endpoint = endpointLabel,
            status = res.code,
            durationMs = duration,
            bytes = totalBytes,
            cacheHit = false,
            note = if (res.code in 200..299) null else "HTTP ${res.code}"
        )
        if (res.code == 402 || res.code == 429) {
            throw TerminalApiException(res.code, "ERR ${res.code} // TRACE.MOE QUOTA OR RATE LIMIT EXCEEDED")
        }
        if (res.code !in 200..299) {
            throw TerminalApiException(res.code, "ERR ${res.code} // TRACE.MOE HTTP FAILURE")
        }
        NetworkMonitor.markLikelyOnlineFromSocketSuccess()
        return res.body
    }

    /** Self-test helper: tests loading a real poster image and returns (httpCode, ms, bytes, errorNote). */
    suspend fun testImageFetch(url: String): Quad<Int, Long, Int, String?> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            imageOkHttp.newCall(req).execute().use { res ->
                val rawBytes = res.body?.bytes() ?: ByteArray(0)
                val dur = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                val ok = res.code in 200..299 && rawBytes.size > 100
                Quad(
                    res.code,
                    dur,
                    rawBytes.size,
                    if (ok) null else "HTTP ${res.code} (${rawBytes.size}B)"
                )
            }
        } catch (e: Exception) {
            val dur = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            Quad(0, dur, 0, e.message?.take(64) ?: "IMAGE LOAD FAILED")
        }
    }

    data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private suspend fun executeDeduped(key: String?, block: suspend () -> String): String {
        if (key == null) return block()
        while (true) {
            val existing = inFlight[key]
            if (existing != null && !existing.isCompleted) {
                return existing.await()
            }
            val created = CompletableDeferred<String>()
            val raced = inFlight.putIfAbsent(key, created)
            if (raced == null) {
                try {
                    val result = block()
                    created.complete(result)
                    return result
                } catch (t: Throwable) {
                    created.completeExceptionally(t)
                    throw t
                } finally {
                    inFlight.remove(key, created)
                }
            }
        }
    }

    private suspend fun executeWithRetry(
        request: Request,
        maxRetries: Int,
        client: OkHttpClient,
        source: AnimeSource,
        providerTag: String,
        endpointLabel: String,
        priority: RequestPriority,
        fastPing: Boolean,
        failFastOn429: Boolean = false
    ): String {
        // NOTE: Do NOT fail-closed on NetworkMonitor.status.value.isOnline!
        // Emulators, VPNs, Private DNS, and cold callbacks can report isOnline=false even when real sockets work.
        // We always attempt the socket first and let real UnknownHostException / IOException report offline.

        when (HttpDebugLog.mockFailMode.value) {
            MockFailMode.RATE_LIMIT_429 -> if (!fastPing) {
                if (providerTag == source.shortCode) {
                    limiters[source]?.markRateLimited(2_000L)
                }
                HttpDebugLog.recordRequest(providerTag, endpointLabel, 429, 2L, 0, cacheHit = false, note = "MOCK_FAIL 429")
                throw TerminalApiException(429, "ERR 429 // MOCK RATE LIMIT", retryAfterSec = 2)
            }
            MockFailMode.SERVER_500 -> if (!fastPing) {
                HttpDebugLog.recordRequest(providerTag, endpointLabel, 500, 2L, 0, cacheHit = false, note = "MOCK_FAIL 500")
                throw TerminalApiException(500, "ERR 500 // MOCK UPSTREAM FAILURE")
            }
            MockFailMode.MALFORMED_JSON -> if (!fastPing) {
                HttpDebugLog.recordRequest(providerTag, endpointLabel, 200, 2L, 12, cacheHit = false, note = "MOCK MALFORMED")
                return "{broken_json"
            }
            MockFailMode.OFF -> {}
        }

        val backoffBaseMs = longArrayOf(450L, 1200L, 2600L)
        var attempt = 0
        val startAllMs = System.currentTimeMillis()
        while (true) {
            try {
                if (!fastPing && providerTag == source.shortCode) {
                    limiters[source]?.acquire(priority)
                }
                val (code, retryAfterHeader, body) = awaitCall(client, request)
                val duration = (System.currentTimeMillis() - startAllMs).coerceAtLeast(1L)
                val byteLen = body.toByteArray().size
                if (code in 200..299) {
                    if (providerTag == source.shortCode) {
                        limiters[source]?.clearCooldown()
                    }
                    NetworkMonitor.markLikelyOnlineFromSocketSuccess()
                    HttpDebugLog.recordRequest(
                        provider = providerTag,
                        endpoint = endpointLabel,
                        status = code,
                        durationMs = duration,
                        bytes = byteLen,
                        cacheHit = false,
                        retries = attempt
                    )
                    return body
                }
                if (code == 429) {
                    val rawRetry = retryAfterHeader?.toIntOrNull()
                    val cooldownSec = (rawRetry ?: 15).coerceIn(5, 45)
                    if (providerTag == source.shortCode) {
                        limiters[source]?.markRateLimited(cooldownSec * 1000L)
                    }
                    if (!failFastOn429 && attempt < maxRetries) {
                        val waitMs = ((rawRetry ?: 2).coerceIn(1, 5)) * 1000L
                        attempt++
                        delay(waitMs)
                        continue
                    }
                    HttpDebugLog.recordRequest(providerTag, endpointLabel, 429, duration, byteLen, false, attempt, "RATE LIMITED (${cooldownSec}s)")
                    throw TerminalApiException(
                        code = 429,
                        terminalMessage = "ERR 429 // RATE LIMITED // RETRY IN ${cooldownSec}s",
                        retryAfterSec = cooldownSec
                    )
                }
                if ((code == 502 || code == 503 || code == 504 || code == 500) && attempt < maxRetries) {
                    attempt++
                    delay(jitteredBackoff(backoffBaseMs, attempt - 1))
                    continue
                }
                HttpDebugLog.recordRequest(providerTag, endpointLabel, code, duration, byteLen, false, attempt, "HTTP $code")
                throw TerminalApiException(
                    code = code,
                    terminalMessage = "ERR $code // UPSTREAM HTTP FAILURE"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: TerminalApiException) {
                throw e
            } catch (_: UnknownHostException) {
                HttpDebugLog.recordRequest(providerTag, endpointLabel, 0, System.currentTimeMillis() - startAllMs, 0, false, attempt, "DNS/OFFLINE")
                throw TerminalApiException(0, "ERR NET // DNS OR OFFLINE")
            } catch (_: SocketTimeoutException) {
                if (attempt < maxRetries) {
                    attempt++
                    delay(jitteredBackoff(backoffBaseMs, attempt - 1))
                    continue
                }
                HttpDebugLog.recordRequest(providerTag, endpointLabel, 408, System.currentTimeMillis() - startAllMs, 0, false, attempt, "TIMEOUT")
                throw TerminalApiException(408, "ERR 408 // CONNECTION TIMEOUT")
            } catch (e: java.io.InterruptedIOException) {
                if (attempt < maxRetries) {
                    attempt++
                    delay(jitteredBackoff(backoffBaseMs, attempt - 1))
                    continue
                }
                HttpDebugLog.recordRequest(providerTag, endpointLabel, 408, System.currentTimeMillis() - startAllMs, 0, false, attempt, "TIMEOUT")
                throw TerminalApiException(408, "ERR 408 // REQUEST TIMEOUT")
            } catch (e: IOException) {
                if (e.message?.contains("Canceled", ignoreCase = true) == true) {
                    throw CancellationException("HTTP call canceled", e)
                }
                if (attempt < maxRetries) {
                    attempt++
                    delay(jitteredBackoff(backoffBaseMs, attempt - 1))
                    continue
                }
                val msg = e.message?.take(48) ?: "IO FAILURE"
                HttpDebugLog.recordRequest(providerTag, endpointLabel, 0, System.currentTimeMillis() - startAllMs, 0, false, attempt, msg)
                throw TerminalApiException(0, "ERR NET // $msg")
            }
        }
    }

    private fun jitteredBackoff(table: LongArray, idx: Int): Long {
        val base = table[idx.coerceIn(0, table.lastIndex)]
        val jitter = Random.nextLong(0L, 280L)
        return base + jitter
    }

    private fun inferSource(url: String): AnimeSource = when {
        url.contains("anilist.co", ignoreCase = true) -> AnimeSource.ANILIST
        url.contains("jikan.moe", ignoreCase = true) -> AnimeSource.JIKAN
        url.contains("shikimori", ignoreCase = true) -> AnimeSource.SHIKIMORI
        else -> AnimeSource.KITSU
    }

    private data class RawHttpResult(
        val code: Int,
        val retryAfter: String?,
        val body: String
    )

    private suspend fun awaitCall(client: OkHttpClient, request: Request): RawHttpResult =
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { cont ->
                val call = client.newCall(request)
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            response.use { res ->
                                val bodyStr = res.body?.string().orEmpty()
                                val retryAfter = res.header("Retry-After")
                                if (cont.isActive) {
                                    cont.resume(RawHttpResult(res.code, retryAfter, bodyStr))
                                }
                            }
                        } catch (e: IOException) {
                            if (cont.isActive) cont.resumeWithException(e)
                        }
                    }
                })
            }
        }
}
