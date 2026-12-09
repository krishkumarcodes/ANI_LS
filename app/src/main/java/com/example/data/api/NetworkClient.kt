package com.example.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class TerminalApiException(
    val code: Int,
    val terminalMessage: String,
    val retryAfterSec: Int? = null
) : IOException(terminalMessage)

object NetworkClient {
    val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun getString(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxRetries: Int = 2
    ): String {
        val request = Request.Builder()
            .url(url)
            .apply {
                header("User-Agent", "ANI_LS/1.0 (Android)")
                headers.forEach { (k, v) -> header(k, v) }
            }
            .get()
            .build()
        return executeWithRetry(request, maxRetries)
    }

    suspend fun postJson(
        url: String,
        bodyJson: String,
        headers: Map<String, String> = emptyMap(),
        maxRetries: Int = 2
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
        return executeWithRetry(request, maxRetries)
    }

    private suspend fun executeWithRetry(request: Request, maxRetries: Int): String =
        withContext(Dispatchers.IO) {
            var attempt = 0
            while (true) {
                try {
                    okHttp.newCall(request).execute().use { response ->
                        val body = response.body?.string().orEmpty()
                        if (response.isSuccessful) {
                            return@withContext body
                        }
                        val code = response.code
                        if (code == 429) {
                            val retryAfter = response.header("Retry-After")?.toIntOrNull() ?: (attempt + 2)
                            if (attempt < maxRetries) {
                                attempt++
                                delay((retryAfter.coerceIn(1, 5)) * 1000L)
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
                            delay(600L * attempt)
                            continue
                        }
                        throw TerminalApiException(
                            code = code,
                            terminalMessage = "ERR $code // UPSTREAM HTTP FAILURE"
                        )
                    }
                } catch (e: TerminalApiException) {
                    throw e
                } catch (e: UnknownHostException) {
                    throw TerminalApiException(0, "ERR NET // OFFLINE // NO NETWORK")
                } catch (e: SocketTimeoutException) {
                    if (attempt < maxRetries) {
                        attempt++
                        delay(500L * attempt)
                        continue
                    }
                    throw TerminalApiException(408, "ERR 408 // CONNECTION TIMEOUT")
                } catch (e: IOException) {
                    if (e.message?.contains("Canceled", ignoreCase = true) == true) throw e
                    if (attempt < maxRetries) {
                        attempt++
                        delay(450L * attempt)
                        continue
                    }
                    throw TerminalApiException(0, "ERR NET // ${e.message?.take(42) ?: "IO FAILURE"}")
                }
            }
            @Suppress("UNREACHABLE_CODE")
            ""
        }
}
