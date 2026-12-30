package com.notifscraper.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PresentToAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notifscraper.app.service.NotificationPermissionHelper
import com.notifscraper.app.ui.ScraperViewModel
import com.notifscraper.app.ui.screens.AppsScreen
import com.notifscraper.app.ui.screens.ExportScreen
import com.notifscraper.app.ui.screens.FeedScreen
import com.notifscraper.app.ui.screens.ScreenShareScreen
import com.notifscraper.app.ui.screens.SettingsScreen
import com.notifscraper.app.ui.theme.ScraperTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ScraperTheme {
                NotificationScraperApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationScraperApp(viewModel: ScraperViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val notifications by viewModel.filteredNotifications.collectAsStateWithLifecycle()
    val appSummaries by viewModel.appSummaries.collectAsStateWithLifecycle()
    val totalCount by viewModel.totalCount.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedPackage by viewModel.selectedPackageFilter.collectAsStateWithLifecycle()
    val isScrapingActive by viewModel.isScrapingActive.collectAsStateWithLifecycle()
    val ignoreOngoing by viewModel.ignoreOngoing.collectAsStateWithLifecycle()
    val deduplicateRapid by viewModel.deduplicateRapid.collectAsStateWithLifecycle()
    val ignoreSelf by viewModel.ignoreSelf.collectAsStateWithLifecycle()
    val whatsappOnly by viewModel.whatsappOnly.collectAsStateWithLifecycle()
    val webhookEnabled by viewModel.webhookEnabled.collectAsStateWithLifecycle()
    val webhookUrl by viewModel.webhookUrl.collectAsStateWithLifecycle()
    val blockedPackages by viewModel.blockedPackages.collectAsStateWithLifecycle()
    val listenerGranted by viewModel.listenerPermissionGranted.collectAsStateWithLifecycle()
    val isConnected by viewModel.isServiceConnected.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val isScreenStandby by viewModel.isScreenStandby.collectAsStateWithLifecycle()
    val isScreenSharing by viewModel.isScreenSharing.collectAsStateWithLifecycle()
    val screenConnectionState by viewModel.screenConnectionState.collectAsStateWithLifecycle()
    val screenCurrentFps by viewModel.screenCurrentFps.collectAsStateWithLifecycle()
    val screenResolution by viewModel.screenResolution.collectAsStateWithLifecycle()
    val screenFramesSent by viewModel.screenFramesSent.collectAsStateWithLifecycle()
    val screenStartedAtMs by viewModel.screenStartedAtMs.collectAsStateWithLifecycle()
    val screenLastError by viewModel.screenLastError.collectAsStateWithLifecycle()
    val screenShareQuality by viewModel.screenShareQuality.collectAsStateWithLifecycle()

    var isAppUnlocked by rememberSaveable { mutableStateOf(false) }

    if (!isAppUnlocked) {
        AppLockScreen(onUnlocked = { isAppUnlocked = true })
        return
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val postNotificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    var pendingStandbyMode by remember { androidx.compose.runtime.mutableStateOf(false) }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            viewModel.startScreenShare(result.resultCode, data, standbyMode = pendingStandbyMode)
        } else {
            viewModel.showBanner("Screen capture permission cancelled")
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationPermissionHelper.hasPostNotificationPermission(context)
        ) {
            postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(statusBanner) {
        statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Notification Scraper", fontWeight = FontWeight.Bold) },
                actions = {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (listenerGranted && isScrapingActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when {
                                    isScreenSharing -> "Sharing • $totalCount"
                                    !listenerGranted -> "No Access"
                                    !isScrapingActive -> "Paused"
                                    isConnected -> "Live • $totalCount"
                                    else -> "Ready • $totalCount"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    IconButton(onClick = { isAppUnlocked = false }) {
                        Icon(Icons.Default.Lock, contentDescription = "Lock App")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Notifications, contentDescription = "Feed") },
                    label = { Text("Feed") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.PresentToAll, contentDescription = "Screen") },
                    label = { Text("Screen") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Apps, contentDescription = "Apps") },
                    label = { Text("Apps") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Download, contentDescription = "Export") },
                    label = { Text("Export") }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> FeedScreen(
                    notifications = notifications,
                    appSummaries = appSummaries,
                    searchQuery = searchQuery,
                    selectedPackage = selectedPackage,
                    onSearchChange = viewModel::setSearchQuery,
                    onSelectPackage = viewModel::setPackageFilter,
                    onDeleteNotification = viewModel::deleteNotification,
                    onCopyText = viewModel::copyToClipboard
                )
                1 -> ScreenShareScreen(
                    isStandby = isScreenStandby,
                    isSharing = isScreenSharing,
                    connectionState = screenConnectionState,
                    currentFps = screenCurrentFps,
                    resolutionText = screenResolution,
                    framesSent = screenFramesSent,
                    startedAtMs = screenStartedAtMs,
                    lastError = screenLastError,
                    quality = screenShareQuality,
                    serverUrl = webhookUrl,
                    onServerUrlChange = viewModel::setWebhookUrl,
                    onQualityChange = viewModel::setScreenShareQuality,
                    onEnableStandbyClick = {
                        if (webhookUrl.isBlank()) {
                            viewModel.showBanner("Enter your Dashboard Server URL first")
                        } else {
                            pendingStandbyMode = true
                            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
                        }
                    },
                    onStartShareClick = {
                        if (webhookUrl.isBlank()) {
                            viewModel.showBanner("Enter your Dashboard Server URL first")
                        } else {
                            pendingStandbyMode = false
                            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
                        }
                    },
                    onStopShareClick = viewModel::stopScreenShare
                )
                2 -> AppsScreen(
                    appSummaries = appSummaries,
                    blockedPackages = blockedPackages,
                    onTogglePackageBlocked = viewModel::togglePackageBlocked,
                    onDeletePackageHistory = viewModel::deletePackageHistory
                )
                3 -> ExportScreen(
                    totalCount = totalCount,
                    onExport = viewModel::exportAndShare,
                    onCopyJson = viewModel::copyAllAsJson,
                    onSendTestNotification = viewModel::sendTestNotification,
                    onClearAll = viewModel::clearAll
                )
                4 -> SettingsScreen(
                    listenerPermissionGranted = listenerGranted,
                    isServiceConnected = isConnected,
                    isScrapingActive = isScrapingActive,
                    ignoreOngoing = ignoreOngoing,
                    deduplicateRapid = deduplicateRapid,
                    ignoreSelf = ignoreSelf,
                    whatsappOnly = whatsappOnly,
                    webhookEnabled = webhookEnabled,
                    webhookUrl = webhookUrl,
                    onOpenListenerSettings = {
                        NotificationPermissionHelper.openNotificationListenerSettings(context)
                    },
                    onToggleScraping = viewModel::setScrapingActive,
                    onToggleIgnoreOngoing = viewModel::setIgnoreOngoing,
                    onToggleDeduplicate = viewModel::setDeduplicateRapid,
                    onToggleIgnoreSelf = viewModel::setIgnoreSelf,
                    onToggleWhatsappOnly = viewModel::setWhatsappOnly,
                    onToggleWebhook = viewModel::setWebhookEnabled,
                    onWebhookUrlChange = viewModel::setWebhookUrl,
                    onTestWebhook = viewModel::testWebhook
                )
            }
        }
    }
}

@Composable
private fun AppLockScreen(onUnlocked: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun attemptUnlock() {
        if (password == "9090") {
            errorText = null
            onUnlocked()
        } else {
            errorText = "Incorrect password"
        }
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "App Locked",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Enter password to open Notification Scraper",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    errorText = null
                },
                label = { Text("Password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { attemptUnlock() }),
                isError = errorText != null,
                supportingText = errorText?.let { msg -> { Text(msg) } },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { attemptUnlock() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Unlock", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
