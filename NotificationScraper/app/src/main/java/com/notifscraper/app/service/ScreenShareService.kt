package com.notifscraper.app.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.notifscraper.app.MainActivity
import com.notifscraper.app.R
import com.notifscraper.app.data.remote.WebhookForwarder
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject

class ScreenShareService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var webSocket: WebSocket? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentServerUrl: String = ""
    private var resumeStreamOnReconnect: Boolean = false
    private var reconnectScheduled: Boolean = false

    private val wsClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var isStopping = false

    @Volatile
    private var isWsOpen = false

    @Volatile
    private var isCapturing = false

    private var standbyMode = false
    private var captureWidth = 720
    private var captureHeight = 1280
    private var densityDpi = 320
    private var jpegQuality = 70
    private var targetFps = 12
    private var lastFrameSentAt = 0L
    private var fpsWindowStart = 0L
    private var fpsCounter = 0

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            if (!isStopping) {
                _lastError.value = "Android system stopped screen capture (select 'Entire screen' & disable battery optimization)"
                stopScreenSharing("System stopped screen capture")
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopScreenSharing("Stopped by user")
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val serverUrl = intent.getStringExtra(EXTRA_SERVER_URL).orEmpty()
                val quality = intent.getStringExtra(EXTRA_QUALITY) ?: "MEDIUM"
                val standby = intent.getBooleanExtra(EXTRA_STANDBY_MODE, false)

                if (resultCode != Activity.RESULT_OK || resultData == null || serverUrl.isBlank()) {
                    _lastError.value = "Missing screen capture permission or server URL"
                    stopSelf()
                    return START_NOT_STICKY
                }

                standbyMode = standby
                startForegroundWithNotification(
                    if (standby) "Remote screen standby" else "Sharing your screen",
                    if (standby) "Ready for website • Tap Stop to disable" else "Live on dashboard • Tap Stop to end"
                )
                initializeProjectionAndConnect(resultCode, resultData, serverUrl, quality, standby)
            }
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(title: String, body: String): Notification {
        ensureNotificationChannel()

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenShareService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun startForegroundWithNotification(title: String, body: String) {
        val notification = buildNotification(title, body)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, body: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(title, body))
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Live Screen Sharing",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows while your screen is being shared or in remote standby"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun initializeProjectionAndConnect(
        resultCode: Int,
        resultData: Intent,
        serverUrl: String,
        quality: String,
        standby: Boolean
    ) {
        isStopping = false
        currentServerUrl = serverUrl
        resumeStreamOnReconnect = !standby
        reconnectScheduled = false
        _lastError.value = null
        _framesSent.value = 0L
        _currentFps.value = 0
        _connectionState.value = "Connecting..."

        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NotificationScraper::ScreenShareWakeLock")
                .apply { acquire(6 * 60 * 60 * 1000L) }
        } catch (_: Throwable) {}

        val (maxEdge, q, fps) = when (quality.uppercase()) {
            "LOW" -> Triple(640, 55, 8)
            "HIGH" -> Triple(1280, 80, 15)
            else -> Triple(960, 70, 12)
        }
        jpegQuality = q
        targetFps = fps

        val metrics = resources.displayMetrics
        densityDpi = metrics.densityDpi
        val srcW = metrics.widthPixels.coerceAtLeast(720)
        val srcH = metrics.heightPixels.coerceAtLeast(1280)
        val scale = maxEdge.toFloat() / max(srcW, srcH).toFloat()
        val finalScale = if (scale < 1f) scale else 1f
        captureWidth = ((srcW * finalScale).roundToInt() / 2) * 2
        captureHeight = ((srcH * finalScale).roundToInt() / 2) * 2
        _resolutionText.value = "${captureWidth}×${captureHeight}"

        val projectionManager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = projectionManager.getMediaProjection(resultCode, resultData)
        if (projection == null) {
            _lastError.value = "Unable to obtain MediaProjection"
            stopScreenSharing("MediaProjection null")
            return
        }
        mediaProjection = projection

        val thread = HandlerThread("ScreenCaptureThread").apply { start() }
        captureThread = thread
        val handler = Handler(thread.looper)
        captureHandler = handler

        projection.registerCallback(projectionCallback, handler)

        connectWebSocket(serverUrl, standby)
    }

    private fun beginCapture() {
        val projection = mediaProjection ?: return
        val handler = captureHandler ?: return
        if (isCapturing) return

        val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        val minIntervalMs = 1000L / targetFps
        fpsWindowStart = System.currentTimeMillis()
        fpsCounter = 0

        reader.setOnImageAvailableListener({ r ->
            if (isStopping || !isCapturing) return@setOnImageAvailableListener
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                val ws = webSocket
                if (!isWsOpen || ws == null) return@setOnImageAvailableListener
                if (now - lastFrameSentAt < minIntervalMs) return@setOnImageAvailableListener
                if (ws.queueSize() > MAX_WS_QUEUE_BYTES) return@setOnImageAvailableListener

                val planes = image.planes
                if (planes.isEmpty()) return@setOnImageAvailableListener
                val plane = planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * captureWidth
                val bitmapWidth = captureWidth + rowPadding / pixelStride

                val rawBitmap = Bitmap.createBitmap(
                    bitmapWidth,
                    captureHeight,
                    Bitmap.Config.ARGB_8888
                )
                rawBitmap.copyPixelsFromBuffer(buffer)

                val croppedBitmap = if (bitmapWidth != captureWidth) {
                    Bitmap.createBitmap(rawBitmap, 0, 0, captureWidth, captureHeight).also {
                        rawBitmap.recycle()
                    }
                } else {
                    rawBitmap
                }

                val out = ByteArrayOutputStream()
                croppedBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
                croppedBitmap.recycle()

                val jpegBytes = out.toByteArray()
                if (ws.send(jpegBytes.toByteString())) {
                    lastFrameSentAt = now
                    _framesSent.value += 1
                    fpsCounter += 1
                    if (now - fpsWindowStart >= 1000L) {
                        val measured = ((fpsCounter * 1000f) / (now - fpsWindowStart)).roundToInt()
                        _currentFps.value = measured
                        fpsCounter = 0
                        fpsWindowStart = now
                    }
                }
            } catch (_: Throwable) {
                // Ignore transient frame conversion issues
            } finally {
                image.close()
            }
        }, handler)

        virtualDisplay = projection.createVirtualDisplay(
            "NotificationScraperScreenShare",
            captureWidth,
            captureHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )

        isCapturing = true
        resumeStreamOnReconnect = true
        _isSharing.value = true
        _startedAtMs.value = System.currentTimeMillis()
        _connectionState.value = "Live"
        updateNotification("Sharing your screen", "Live on dashboard • Tap Stop to end")

        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        webSocket?.send(
            JSONObject().apply {
                put("type", "meta")
                put("width", captureWidth)
                put("height", captureHeight)
                put("fps", targetFps)
                put("name", deviceName)
            }.toString()
        )
    }

    private fun pauseCapture() {
        isCapturing = false
        try {
            virtualDisplay?.release()
        } catch (_: Throwable) {}
        virtualDisplay = null

        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Throwable) {}
        imageReader = null

        _isSharing.value = false
        _currentFps.value = 0
        _startedAtMs.value = 0L
        if (!isStopping) {
            _isStandby.value = true
            _connectionState.value = "Standby (Ready for Web)"
            updateNotification("Remote screen standby", "Ready for website • Tap Stop to disable")
        }
    }

    private fun connectWebSocket(serverUrl: String, standby: Boolean) {
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val mode = if (standby) "standby" else "stream"
        val wsUrl = WebhookForwarder.resolveScreenShareWsUrl(serverUrl, deviceName, mode)
        if (wsUrl.isBlank()) {
            _lastError.value = "Invalid Server URL"
            stopScreenSharing("Invalid Server URL")
            return
        }

        val request = Request.Builder().url(wsUrl).build()
        webSocket = wsClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isWsOpen = true
                reconnectScheduled = false
                _isStandby.value = true
                _lastError.value = null
                val meta = JSONObject().apply {
                    put("type", "meta")
                    put("width", captureWidth)
                    put("height", captureHeight)
                    put("fps", targetFps)
                    put("name", deviceName)
                }
                webSocket.send(meta.toString())

                if (standby && !resumeStreamOnReconnect) {
                    _isSharing.value = false
                    _connectionState.value = "Standby (Ready for Web)"
                } else {
                    captureHandler?.post { beginCapture() }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val obj = JSONObject(text)
                    when (obj.optString("type")) {
                        "start_stream" -> {
                            resumeStreamOnReconnect = true
                            captureHandler?.post { beginCapture() }
                        }
                        "pause_stream" -> {
                            resumeStreamOnReconnect = false
                            captureHandler?.post { pauseCapture() }
                        }
                        "stop_share" -> stopScreenSharing("Stopped from web dashboard")
                    }
                } catch (_: Throwable) {}
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {}

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                isWsOpen = false
                if (!isStopping) {
                    scheduleReconnect("Server closed connection, reconnecting...")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isWsOpen = false
                if (!isStopping) {
                    scheduleReconnect("Connection lost (${t.message ?: "network"}), reconnecting...")
                }
            }
        })
    }

    private fun scheduleReconnect(reason: String) {
        if (isStopping || reconnectScheduled) return
        reconnectScheduled = true
        captureHandler?.post {
            if (isCapturing) {
                pauseCapture()
            }
            _connectionState.value = "Reconnecting..."
            _lastError.value = reason
        }
        captureHandler?.postDelayed({
            reconnectScheduled = false
            if (!isStopping && currentServerUrl.isNotBlank()) {
                connectWebSocket(currentServerUrl, standby = !resumeStreamOnReconnect)
            }
        }, 3000L)
    }

    private fun stopScreenSharing(reason: String) {
        if (isStopping) return
        isStopping = true
        isWsOpen = false
        pauseCapture()

        try {
            webSocket?.send(JSONObject().put("type", "stop").toString())
            webSocket?.close(1000, reason)
        } catch (_: Throwable) {}
        webSocket = null

        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Throwable) {}
        mediaProjection = null

        try {
            captureThread?.quitSafely()
        } catch (_: Throwable) {}
        captureThread = null
        captureHandler = null

        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Throwable) {}
        wakeLock = null

        _isStandby.value = false
        _isSharing.value = false
        _currentFps.value = 0
        _startedAtMs.value = 0L
        _connectionState.value = "Idle"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        stopScreenSharing("Service destroyed")
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "screen_share_channel"
        private const val NOTIFICATION_ID = 2042
        private const val MAX_WS_QUEUE_BYTES = 512 * 1024L

        const val ACTION_START = "com.notifscraper.app.action.START_SCREEN_SHARE"
        const val ACTION_STOP = "com.notifscraper.app.action.STOP_SCREEN_SHARE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_SERVER_URL = "extra_server_url"
        const val EXTRA_QUALITY = "extra_quality"
        const val EXTRA_STANDBY_MODE = "extra_standby_mode"

        private val _isStandby = MutableStateFlow(false)
        val isStandby: StateFlow<Boolean> = _isStandby.asStateFlow()

        private val _isSharing = MutableStateFlow(false)
        val isSharing: StateFlow<Boolean> = _isSharing.asStateFlow()

        private val _connectionState = MutableStateFlow("Idle")
        val connectionState: StateFlow<String> = _connectionState.asStateFlow()

        private val _currentFps = MutableStateFlow(0)
        val currentFps: StateFlow<Int> = _currentFps.asStateFlow()

        private val _resolutionText = MutableStateFlow("")
        val resolutionText: StateFlow<String> = _resolutionText.asStateFlow()

        private val _framesSent = MutableStateFlow(0L)
        val framesSent: StateFlow<Long> = _framesSent.asStateFlow()

        private val _startedAtMs = MutableStateFlow(0L)
        val startedAtMs: StateFlow<Long> = _startedAtMs.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        fun start(
            context: Context,
            resultCode: Int,
            data: Intent,
            serverUrl: String,
            quality: String,
            standbyMode: Boolean = false
        ) {
            val intent = Intent(context, ScreenShareService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_SERVER_URL, serverUrl)
                putExtra(EXTRA_QUALITY, quality)
                putExtra(EXTRA_STANDBY_MODE, standbyMode)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenShareService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
