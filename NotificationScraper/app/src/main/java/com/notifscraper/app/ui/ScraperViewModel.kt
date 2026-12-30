package com.notifscraper.app.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.notifscraper.app.ScraperApplication
import com.notifscraper.app.data.export.NotificationExporter
import com.notifscraper.app.data.local.AppCountSummary
import com.notifscraper.app.data.local.ScrapedNotificationEntity
import com.notifscraper.app.data.remote.WebhookForwarder
import com.notifscraper.app.service.NotificationPermissionHelper
import com.notifscraper.app.service.NotificationScraperService
import com.notifscraper.app.service.ScreenShareService
import com.notifscraper.app.service.TestNotificationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ScraperViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ScraperApplication
    private val dao = app.database.scrapedNotificationDao()
    private val prefs = app.preferences

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedPackageFilter = MutableStateFlow<String?>(null)
    val selectedPackageFilter: StateFlow<String?> = _selectedPackageFilter.asStateFlow()

    private val _isScrapingActive = MutableStateFlow(prefs.isScrapingActive)
    val isScrapingActive: StateFlow<Boolean> = _isScrapingActive.asStateFlow()

    private val _ignoreOngoing = MutableStateFlow(prefs.ignoreOngoing)
    val ignoreOngoing: StateFlow<Boolean> = _ignoreOngoing.asStateFlow()

    private val _deduplicateRapid = MutableStateFlow(prefs.deduplicateRapidUpdates)
    val deduplicateRapid: StateFlow<Boolean> = _deduplicateRapid.asStateFlow()

    private val _ignoreSelf = MutableStateFlow(prefs.ignoreSelf)
    val ignoreSelf: StateFlow<Boolean> = _ignoreSelf.asStateFlow()

    private val _whatsappOnly = MutableStateFlow(prefs.whatsappOnly)
    val whatsappOnly: StateFlow<Boolean> = _whatsappOnly.asStateFlow()

    private val _webhookEnabled = MutableStateFlow(prefs.webhookEnabled)
    val webhookEnabled: StateFlow<Boolean> = _webhookEnabled.asStateFlow()

    private val _webhookUrl = MutableStateFlow(prefs.webhookUrl)
    val webhookUrl: StateFlow<String> = _webhookUrl.asStateFlow()

    private val _blockedPackages = MutableStateFlow(prefs.blockedPackages)
    val blockedPackages: StateFlow<Set<String>> = _blockedPackages.asStateFlow()

    private val _screenShareQuality = MutableStateFlow(prefs.screenShareQuality)
    val screenShareQuality: StateFlow<String> = _screenShareQuality.asStateFlow()

    val isScreenStandby: StateFlow<Boolean> = ScreenShareService.isStandby
    val isScreenSharing: StateFlow<Boolean> = ScreenShareService.isSharing
    val screenConnectionState: StateFlow<String> = ScreenShareService.connectionState
    val screenCurrentFps: StateFlow<Int> = ScreenShareService.currentFps
    val screenResolution: StateFlow<String> = ScreenShareService.resolutionText
    val screenFramesSent: StateFlow<Long> = ScreenShareService.framesSent
    val screenStartedAtMs: StateFlow<Long> = ScreenShareService.startedAtMs
    val screenLastError: StateFlow<String?> = ScreenShareService.lastError

    private val _listenerPermissionGranted = MutableStateFlow(
        NotificationPermissionHelper.isNotificationListenerEnabled(app)
    )
    val listenerPermissionGranted: StateFlow<Boolean> = _listenerPermissionGranted.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    val isServiceConnected: StateFlow<Boolean> = NotificationScraperService.isConnected

    val totalCount: StateFlow<Int> = dao.observeTotalCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val appSummaries: StateFlow<List<AppCountSummary>> = dao.observeAppCounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredNotifications: StateFlow<List<ScrapedNotificationEntity>> = combine(
        dao.observeAll(),
        _searchQuery,
        _selectedPackageFilter
    ) { all, query, pkgFilter ->
        all.filter { item ->
            val matchesPkg = pkgFilter == null || item.packageName == pkgFilter
            val q = query.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.text.lowercase().contains(q) ||
                (item.bigText?.lowercase()?.contains(q) == true) ||
                item.appName.lowercase().contains(q) ||
                item.packageName.lowercase().contains(q)
            matchesPkg && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun refreshPermissions() {
        _listenerPermissionGranted.value =
            NotificationPermissionHelper.isNotificationListenerEnabled(app)
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setPackageFilter(packageName: String?) {
        _selectedPackageFilter.value =
            if (_selectedPackageFilter.value == packageName) null else packageName
    }

    fun setScrapingActive(active: Boolean) {
        prefs.isScrapingActive = active
        _isScrapingActive.value = active
    }

    fun setIgnoreOngoing(ignore: Boolean) {
        prefs.ignoreOngoing = ignore
        _ignoreOngoing.value = ignore
    }

    fun setDeduplicateRapid(dedup: Boolean) {
        prefs.deduplicateRapidUpdates = dedup
        _deduplicateRapid.value = dedup
    }

    fun setIgnoreSelf(ignore: Boolean) {
        prefs.ignoreSelf = ignore
        _ignoreSelf.value = ignore
    }

    fun setWhatsappOnly(only: Boolean) {
        prefs.whatsappOnly = only
        _whatsappOnly.value = only
    }

    fun setWebhookEnabled(enabled: Boolean) {
        prefs.webhookEnabled = enabled
        _webhookEnabled.value = enabled
    }

    fun setWebhookUrl(url: String) {
        prefs.webhookUrl = url
        _webhookUrl.value = url.trim()
    }

    fun togglePackageBlocked(packageName: String) {
        _blockedPackages.value = prefs.togglePackageBlocked(packageName)
    }

    fun deleteNotification(id: Long) {
        viewModelScope.launch { dao.deleteById(id) }
    }

    fun deletePackageHistory(packageName: String) {
        viewModelScope.launch { dao.deleteByPackage(packageName) }
    }

    fun clearAll() {
        viewModelScope.launch {
            dao.deleteAll()
            _statusBanner.value = "All scraped notifications cleared"
        }
    }

    fun sendTestNotification() {
        TestNotificationHelper.sendTestNotification(app)
        _statusBanner.value = "Test notification posted"
    }

    fun testWebhook() {
        val raw = _webhookUrl.value.trim()
        if (raw.isBlank()) {
            _statusBanner.value = "Enter your Server IP or Render URL first"
            return
        }
        val normalized = WebhookForwarder.normalizeBaseUrl(raw)
        prefs.webhookUrl = normalized
        _webhookUrl.value = normalized

        viewModelScope.launch {
            val result = WebhookForwarder.sendTestPing(normalized)
            _statusBanner.value = result.fold(
                onSuccess = { code ->
                    prefs.webhookEnabled = true
                    _webhookEnabled.value = true
                    "Connected to $normalized (HTTP $code) — Live sync enabled!"
                },
                onFailure = { err -> "Connection failed: ${err.message}" }
            )
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        _statusBanner.value = "$label copied to clipboard"
    }

    fun exportAndShare(format: ExportFormat) {
        viewModelScope.launch {
            val snapshot = dao.getAllSnapshot()
            if (snapshot.isEmpty()) {
                _statusBanner.value = "No notifications to export yet"
                return@launch
            }
            val timestamp = System.currentTimeMillis()
            val (fileName, mimeType, content) = when (format) {
                ExportFormat.JSON -> Triple(
                    "scraped_notifications_$timestamp.json",
                    "application/json",
                    NotificationExporter.toJson(snapshot)
                )
                ExportFormat.CSV -> Triple(
                    "scraped_notifications_$timestamp.csv",
                    "text/csv",
                    NotificationExporter.toCsv(snapshot)
                )
            }

            val uri = NotificationExporter.writeExportFile(app, fileName, content)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Scraped Notifications ($fileName)")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(shareIntent, "Export $format").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(chooser)
            _statusBanner.value = "Prepared ${snapshot.size} notifications as $fileName"
        }
    }

    fun copyAllAsJson() {
        viewModelScope.launch {
            val snapshot = dao.getAllSnapshot()
            if (snapshot.isEmpty()) {
                _statusBanner.value = "No notifications to copy"
                return@launch
            }
            val json = NotificationExporter.toJson(snapshot)
            copyToClipboard("Scraped Notifications JSON", json)
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun showBanner(message: String) {
        _statusBanner.value = message
    }

    fun setScreenShareQuality(quality: String) {
        prefs.screenShareQuality = quality
        _screenShareQuality.value = quality
    }

    fun startScreenShare(resultCode: Int, data: android.content.Intent, standbyMode: Boolean = false) {
        val url = WebhookForwarder.normalizeBaseUrl(_webhookUrl.value)
        if (url.isBlank()) {
            _statusBanner.value = "Please enter your Dashboard Server URL first"
            return
        }
        ScreenShareService.start(
            context = app,
            resultCode = resultCode,
            data = data,
            serverUrl = url,
            quality = _screenShareQuality.value,
            standbyMode = standbyMode
        )
        _statusBanner.value = if (standbyMode) {
            "Remote screen standby enabled — ready for website!"
        } else {
            "Starting live screen share..."
        }
    }

    fun stopScreenShare() {
        ScreenShareService.stop(app)
        _statusBanner.value = "Screen sharing stopped"
    }

    enum class ExportFormat { JSON, CSV }
}
