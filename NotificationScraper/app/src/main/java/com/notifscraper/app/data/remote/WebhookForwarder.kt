package com.notifscraper.app.data.remote

import com.notifscraper.app.data.local.ScrapedNotificationEntity
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

object WebhookForwarder {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun normalizeBaseUrl(rawInput: String): String {
        val trimmed = rawInput.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
        return withScheme.removeSuffix("/api/notifications")
    }

    fun resolveNotificationsEndpoint(rawInput: String): String {
        val base = normalizeBaseUrl(rawInput)
        if (base.isEmpty()) return ""
        return "$base/api/notifications"
    }

    fun resolveHealthEndpoint(rawInput: String): String {
        val base = normalizeBaseUrl(rawInput)
        if (base.isEmpty()) return ""
        return "$base/api/health"
    }

    fun resolveScreenShareWsUrl(rawInput: String, deviceName: String, mode: String = "stream"): String {
        val base = normalizeBaseUrl(rawInput)
        if (base.isEmpty()) return ""
        val wsBase = when {
            base.startsWith("https://") -> "wss://" + base.removePrefix("https://")
            base.startsWith("http://") -> "ws://" + base.removePrefix("http://")
            else -> "ws://$base"
        }
        val encodedName = java.net.URLEncoder.encode(deviceName, "UTF-8")
        return "$wsBase/ws/screen?role=presenter&mode=$mode&name=$encodedName"
    }

    suspend fun sendNotification(rawUrl: String, entity: ScrapedNotificationEntity): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val endpoint = resolveNotificationsEndpoint(rawUrl)
                require(endpoint.isNotBlank()) { "Server URL is empty" }

                val payload = JSONObject().apply {
                    put("notificationKey", entity.notificationKey)
                    put("sbnId", entity.sbnId)
                    put("packageName", entity.packageName)
                    put("appName", entity.appName)
                    put("title", entity.title)
                    put("text", entity.text)
                    put("bigText", entity.bigText ?: JSONObject.NULL)
                    put("subText", entity.subText ?: JSONObject.NULL)
                    put("summaryText", entity.summaryText ?: JSONObject.NULL)
                    put("category", entity.category ?: JSONObject.NULL)
                    put("channelId", entity.channelId ?: JSONObject.NULL)
                    put("groupKey", entity.groupKey ?: JSONObject.NULL)
                    put("isOngoing", entity.isOngoing)
                    put("isClearable", entity.isClearable)
                    put("postTime", entity.postTime)
                    put("extras", runCatching { JSONObject(entity.extrasJson) }.getOrElse { entity.extrasJson })
                }

                val request = Request.Builder()
                    .url(endpoint)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("HTTP ${response.code}: ${response.message}")
                    }
                    response.code
                }
            }
        }

    suspend fun sendTestPing(rawUrl: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val healthUrl = resolveHealthEndpoint(rawUrl)
            require(healthUrl.isNotBlank()) { "Server URL is empty" }

            val healthReq = Request.Builder()
                .url(healthUrl)
                .get()
                .build()

            client.newCall(healthReq).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${response.message}")
                }
                response.code
            }
        }
    }
}
