package com.example.data.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TerminalApiException(
    val code: Int,
    val terminalMessage: String,
    val retryAfterSec: Int? = null
) : IOException(terminalMessage)

object NetworkClient {
    val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .writeTimeout(9, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val pingHttp: OkHttpClient = okHttp.newBuilder()
        .connectTimeout(3500, TimeUnit.MILLISECONDS)
        .readTimeout(3500, TimeUnit.MILLISECONDS)
        .writeTimeout(3500, TimeUnit.MILLISECONDS)
        .callTimeout(4500, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    suspend fun getString(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxRetries: Int = 1,
        fastPing: Boolean = false
    ): String {
        val request = Request.Builder()
            .url(url)
            .apply {
                header("User-Agent", "ANI_LS/1.0 (Android)")
                headers.forEach { (k, v) -> header(k, v) }
            }
            .get()
            .build()
        return executeWithRetry(request, if (fastPing) 0 else maxRetries, if (fastPing) pingHttp else okHttp)
    }

    suspend fun postJson(
        url: String,
        bodyJson: String,
        headers: Map<String, String> = emptyMap(),
        maxRetries: Int = 1,
        fastPing: Boolean = false
    ): String {
        val request = Request.Builder()
            .url(url)
            .apply {
                header("User-Agent", "ANI_LS/1.0 (Android)")
                header("Content-Type", "application/json")
                header("Accept", "application/json")
                headers.forEach { (k, v) -> header(k, v) }
            }
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()
        return executeWithRetry(request, if (fastPing) 0 else maxRetries, if (fastPing) pingHttp else okHttp)
    }

    private suspend fun executeWithRetry(
        request: Request,
        maxRetries: Int,
        client: OkHttpClient
    ): String {
        var attempt = 0
        while (true) {
            try {
                val (code, retryAfterHeader, body) = awaitCall(client, request)
                if (code in 200..299) {
                    return body
                }
                if (code == 429) {
                    val retryAfter = retryAfterHeader?.toIntOrNull() ?: (attempt + 2)
                    if (attempt < maxRetries) {
                        attempt++
                        delay((retryAfter.coerceIn(1, 4)) * 1000L)
                        continue
                    }
                    throw TerminalApiException(
                        code = 429,
                        terminalMessage = "ERR 429 // RATE LIMITED // RETRY IN ${retryAfter}s",
                        retryAfterSec = retryAfter
                    )
                }
                if (code in 500..599 && attempt < maxRetries) {
                    attempt++
                    delay(450L * attempt)
                    continue
                }
                throw TerminalApiException(
                    code = code,
                    terminalMessage = "ERR $code // UPSTREAM HTTP FAILURE"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: TerminalApiException) {
                throw e
            } catch (_: UnknownHostException) {
                throw TerminalApiException(0, "ERR NET // OFFLINE // NO NETWORK")
            } catch (_: SocketTimeoutException) {
                if (attempt < maxRetries) {
                    attempt++
                    delay(400L * attempt)
                    continue
                }
                throw TerminalApiException(408, "ERR 408 // CONNECTION TIMEOUT")
            } catch (e: IOException) {
                if (e.message?.contains("Canceled", ignoreCase = true) == true) {
                    throw CancellationException("HTTP call canceled", e)
                }
                if (attempt < maxRetries) {
                    attempt++
                    delay(350L * attempt)
                    continue
                }
                throw TerminalApiException(0, "ERR NET // ${e.message?.take(42) ?: "IO FAILURE"}")
            }
        }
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
