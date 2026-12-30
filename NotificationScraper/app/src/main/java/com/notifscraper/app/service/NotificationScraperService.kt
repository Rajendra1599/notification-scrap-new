package com.notifscraper.app.service

import android.app.Notification
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.notifscraper.app.ScraperApplication
import com.notifscraper.app.data.local.ScrapedNotificationEntity
import com.notifscraper.app.data.remote.WebhookForwarder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class NotificationScraperService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i(TAG, "NotificationScraperService connected")
        _isConnected.value = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.i(TAG, "NotificationScraperService disconnected")
        _isConnected.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val app = applicationContext as? ScraperApplication ?: return
        val prefs = app.preferences
        val dao = app.database.scrapedNotificationDao()

        if (!prefs.isScrapingActive) return

        val pkgName = sbn.packageName ?: return
        if (prefs.ignoreSelf && pkgName == applicationContext.packageName) return
        if (prefs.whatsappOnly) {
            val isWhatsApp = pkgName == "com.whatsapp" || pkgName == "com.whatsapp.w4b"
            val isSelf = pkgName == applicationContext.packageName
            if (!isWhatsApp && !isSelf) return
        }
        if (pkgName in prefs.blockedPackages) return
        if (prefs.ignoreOngoing && sbn.isOngoing) return

        val notification = sbn.notification ?: return
        // Skip Android group summary notifications (prevents WhatsApp/messaging apps from firing twice)
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val extras = notification.extras ?: Bundle()

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_TITLE_BIG)
            ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT) ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()
        val summaryText = extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.trim()

        val titleStr = title.toString().trim()
        val textStr = text.toString().trim()

        if (titleStr.isBlank() && textStr.isBlank() && bigText.isNullOrBlank()) {
            return
        }

        val appName = resolveAppName(pkgName)
        val channelId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notification.channelId
        } else {
            null
        }
        val postTime = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis()
        val extrasJson = extractExtrasAsJson(extras)

        val entity = ScrapedNotificationEntity(
            notificationKey = sbn.key ?: "${pkgName}_${sbn.id}_$postTime",
            sbnId = sbn.id,
            packageName = pkgName,
            appName = appName,
            title = titleStr.ifBlank { "(No Title)" },
            text = textStr,
            bigText = bigText?.takeIf { it.isNotBlank() && it != textStr },
            subText = subText?.takeIf { it.isNotBlank() },
            summaryText = summaryText?.takeIf { it.isNotBlank() },
            category = notification.category,
            channelId = channelId,
            groupKey = sbn.groupKey,
            isOngoing = sbn.isOngoing,
            isClearable = sbn.isClearable,
            postTime = postTime,
            extrasJson = extrasJson
        )

        serviceScope.launch {
            if (prefs.deduplicateRapidUpdates) {
                val latest = dao.getLatestForPackage(pkgName)
                if (latest != null &&
                    latest.title == entity.title &&
                    latest.text == entity.text &&
                    kotlin.math.abs(entity.postTime - latest.postTime) < 5000L
                ) {
                    return@launch
                }
            }

            dao.insert(entity)

            if (prefs.webhookEnabled && prefs.webhookUrl.isNotBlank()) {
                WebhookForwarder.sendNotification(prefs.webhookUrl, entity)
                    .onFailure { err ->
                        Log.w(TAG, "Webhook forward failed: ${err.message}")
                    }
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        val key = sbn?.key ?: return
        val app = applicationContext as? ScraperApplication ?: return
        val dao = app.database.scrapedNotificationDao()
        val removedAt = System.currentTimeMillis()
        serviceScope.launch {
            dao.markRemoved(key, removedAt)
        }
    }

    private fun resolveAppName(packageName: String): String {
        return try {
            val pm = applicationContext.packageManager
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            packageName
        }
    }

    @Suppress("DEPRECATION")
    private fun extractExtrasAsJson(extras: Bundle): String {
        val json = JSONObject()
        for (key in extras.keySet()) {
            try {
                val value = extras.get(key)
                when (value) {
                    null -> json.put(key, JSONObject.NULL)
                    is String, is Boolean, is Int, is Long, is Double, is Float -> json.put(key, value)
                    is CharSequence -> json.put(key, value.toString())
                    is Array<*> -> {
                        val arr = JSONArray()
                        value.forEach { arr.put(it?.toString() ?: JSONObject.NULL) }
                        json.put(key, arr)
                    }
                    is ArrayList<*> -> {
                        val arr = JSONArray()
                        value.forEach { arr.put(it?.toString() ?: JSONObject.NULL) }
                        json.put(key, arr)
                    }
                    else -> json.put(key, value.javaClass.simpleName)
                }
            } catch (_: Exception) {
                json.put(key, "<unreadable>")
            }
        }
        return json.toString(2)
    }

    companion object {
        private const val TAG = "NotifScraperService"
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
