package com.notifscraper.app.data.local

import android.content.Context
import android.content.SharedPreferences

class ScraperPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("scraper_prefs", Context.MODE_PRIVATE)

    var isScrapingActive: Boolean
        get() = prefs.getBoolean(KEY_SCRAPING_ACTIVE, true)
        set(value) = prefs.edit().putBoolean(KEY_SCRAPING_ACTIVE, value).apply()

    var ignoreOngoing: Boolean
        get() = prefs.getBoolean(KEY_IGNORE_ONGOING, true)
        set(value) = prefs.edit().putBoolean(KEY_IGNORE_ONGOING, value).apply()

    var deduplicateRapidUpdates: Boolean
        get() = prefs.getBoolean(KEY_DEDUPLICATE, true)
        set(value) = prefs.edit().putBoolean(KEY_DEDUPLICATE, value).apply()

    var ignoreSelf: Boolean
        get() = prefs.getBoolean(KEY_IGNORE_SELF, false)
        set(value) = prefs.edit().putBoolean(KEY_IGNORE_SELF, value).apply()

    var whatsappOnly: Boolean
        get() = prefs.getBoolean(KEY_WHATSAPP_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_WHATSAPP_ONLY, value).apply()

    var webhookEnabled: Boolean
        get() = prefs.getBoolean(KEY_WEBHOOK_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_WEBHOOK_ENABLED, value).apply()

    var webhookUrl: String
        get() = prefs.getString(KEY_WEBHOOK_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_WEBHOOK_URL, value.trim()).apply()

    var blockedPackages: Set<String>
        get() = prefs.getStringSet(KEY_BLOCKED_PACKAGES, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_BLOCKED_PACKAGES, value).apply()

    var screenShareQuality: String
        get() = prefs.getString(KEY_SCREEN_QUALITY, "MEDIUM") ?: "MEDIUM"
        set(value) = prefs.edit().putString(KEY_SCREEN_QUALITY, value).apply()

    fun togglePackageBlocked(packageName: String): Set<String> {
        val updated = blockedPackages.toMutableSet()
        if (!updated.add(packageName)) {
            updated.remove(packageName)
        }
        blockedPackages = updated
        return updated
    }

    companion object {
        private const val KEY_SCRAPING_ACTIVE = "scraping_active"
        private const val KEY_IGNORE_ONGOING = "ignore_ongoing"
        private const val KEY_DEDUPLICATE = "deduplicate"
        private const val KEY_IGNORE_SELF = "ignore_self"
        private const val KEY_WHATSAPP_ONLY = "whatsapp_only"
        private const val KEY_WEBHOOK_ENABLED = "webhook_enabled"
        private const val KEY_WEBHOOK_URL = "webhook_url"
        private const val KEY_BLOCKED_PACKAGES = "blocked_packages"
        private const val KEY_SCREEN_QUALITY = "screen_share_quality"
    }
}
