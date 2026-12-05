package com.connor.agentinbox.data

import android.net.Uri
import com.connor.agentinbox.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, val body: String) : Exception(rawText(code, body)) {
    companion object {
        fun rawText(code: Int, body: String): String {
            val s = try { JSONObject(body).optString("error", "").ifBlank { JSONObject(body).optString("detail", "") } } catch (_: Exception) { "" }
            return when { s.isNotEmpty() -> "HTTP $code: $s"; body.isNotBlank() -> "HTTP $code: " + body.take(300); else -> "HTTP $code" }
        }
    }
}

class InboxApi(
    private val key: String = BuildConfig.AGENT_INBOX_KEY,
    private val baseUrl: String = BuildConfig.AGENT_INBOX_BASE_URL,
    private val dictationToken: String = BuildConfig.DICTATION_TOKEN,
    private val dictationUrl: String = BuildConfig.DICTATION_URL,
) {
    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    fun list(status: String? = null, q: String? = null): List<InboxItem> {
        val b = StringBuilder("items?")
        if (!status.isNullOrBlank()) b.append("status=").append(Uri.encode(status)).append("&")
        if (!q.isNullOrBlank()) b.append("q=").append(Uri.encode(q))
        return InboxItem.parseList(call(b.toString()))
    }
    fun get(id: String): InboxItem = InboxItem.parseDetail(call("items/" + Uri.encode(id)))
    fun reply(id: String, text: String, comments: List<DraftComment> = emptyList()) { call("items/" + Uri.encode(id) + "/reply", replyPayload(text, comments)) }
    fun edit(id: String, body: String) { call("items/" + Uri.encode(id) + "/edit", editPayload(body)) }
    fun action(id: String, action: String) { call("items/" + Uri.encode(id) + "/" + action, JSONObject()) }
    fun archiveAllActioned() { call("archive-actioned", JSONObject()) }
    // Push registration (modules/agent_inbox_api.py /push/register,
    // the common pattern): the server POSTs a JSON item payload to
    // this endpoint when an item is filed or revised, and
    // push/PushService.kt turns it into a notification that opens
    // that item. Registration is idempotent; the server upserts by
    // device_id.
    fun registerPush(deviceId: String, endpoint: String) { call("push/register", JSONObject().put("device_id", deviceId).put("endpoint", endpoint)) }
    fun unregisterPush(deviceId: String) { call("push/unregister", JSONObject().put("device_id", deviceId)) }
    fun transcribe(file: File): String {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("file", file.name, file.asRequestBody("audio/ogg".toMediaType())).build()
        val req = Request.Builder().url(dictationUrl).header("x-dictation-token", dictationToken).post(body).build()
        client.newCall(req).execute().use { resp -> val text = resp.body?.string().orEmpty(); if (!resp.isSuccessful) throw ApiException(resp.code, text); return JSONObject(text).optString("text", "") }
    }
    private fun call(path: String, body: JSONObject? = null): String {
        // Real API auth (agent_inbox_api.agent_inbox_auth): any one of
        // x-api-key (master serverKey, this app's key), x-agent-inbox-token,
        // or x-extra-auth-header unlocks every route.
        val req = Request.Builder().url(baseUrl + path).header("x-api-key", key).header("x-agent-inbox-token", key).header("x-extra-auth-header", BuildConfig.EXTRA_AUTH_TOKEN).apply { if (body != null) post(body.toString().toRequestBody(jsonType)) else get() }.build()
        // GETs retry once on a transient connect failure: a stale pooled
        // connection to a keep-alive server can surface as 'Failed to
        // connect' on the first reuse (seen in e2e against the local
        // double, 2026-12-01). POSTs are never retried blindly.
        var lastIo: java.io.IOException? = null
        for (attempt in 0..1) {
            try { client.newCall(req).execute().use { resp -> val text = resp.body?.string().orEmpty(); if (!resp.isSuccessful) throw ApiException(resp.code, text); return text } } catch (e: ApiException) { throw e } catch (e: java.io.IOException) { lastIo = e; if (body != null) throw e; try { Thread.sleep(300) } catch (_: InterruptedException) { } }
        }
        throw lastIo ?: java.io.IOException("request failed")
    }
}
