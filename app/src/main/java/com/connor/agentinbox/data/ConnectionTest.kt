package com.connor.agentinbox.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Settings "Test connection" probes: read-only authenticated requests
 * against the values as saved or typed, and a plain-text result for
 * the UI — the raw HTTP status and body, or the raw exception.
 */
object ConnectionTest {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** GET the inbox item list with the configured key headers — the
     *  same read the inbox list makes. */
    suspend fun inbox(baseUrl: String, apiKey: String): String {
        if (baseUrl.isBlank() || apiKey.isBlank()) {
            return "Failed: API base URL and API key are both needed."
        }
        return withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url("${baseUrl.trim().trimEnd('/')}/items")
                    .header("x-api-key", apiKey)
                    .header("x-agent-inbox-token", apiKey)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty().take(300)
                    val verdict = if (resp.isSuccessful) "OK" else "Failed"
                    "$verdict: HTTP ${resp.code} ${resp.message}\n$body".trimEnd()
                }
            } catch (e: Exception) {
                "Failed: ${e.javaClass.name}: ${e.message}"
            }
        }
    }
}
