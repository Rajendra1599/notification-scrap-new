package com.notifscraper.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.PresentToAll
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun ScreenShareScreen(
    isStandby: Boolean,
    isSharing: Boolean,
    connectionState: String,
    currentFps: Int,
    resolutionText: String,
    framesSent: Long,
    startedAtMs: Long,
    lastError: String?,
    quality: String,
    serverUrl: String,
    onServerUrlChange: (String) -> Unit,
    onQualityChange: (String) -> Unit,
    onEnableStandbyClick: () -> Unit,
    onStartShareClick: () -> Unit,
    onStopShareClick: () -> Unit
) {
    var elapsedSec by remember { mutableLongStateOf(0L) }
    var draftUrl by remember(serverUrl) { mutableStateOf(serverUrl) }
    val context = LocalContext.current
    val isBatteryUnrestricted = remember(isStandby, isSharing) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } else {
            true
        }
    }

    LaunchedEffect(isSharing, startedAtMs) {
        if (isSharing && startedAtMs > 0L) {
            while (true) {
                elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            elapsedSec = 0L
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Google Meet-style Hero Presenting Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (isSharing) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isSharing) {
                        Color(0xFFEA4335).copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                    },
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isSharing) Icons.Default.Cast else Icons.Default.PresentToAll,
                            contentDescription = null,
                            tint = if (isSharing) Color(0xFFEA4335) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                if (isSharing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEA4335))
                        )
                        Text(
                            text = "You're presenting to everyone",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val mins = (elapsedSec / 60).toString().padStart(2, '0')
                    val secs = (elapsedSec % 60).toString().padStart(2, '0')
                    Text(
                        text = "$connectionState • $mins:$secs • $resolutionText • $currentFps FPS • $framesSent frames",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )

                    Button(
                        onClick = onStopShareClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFEA4335),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.StopScreenShare, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Stop presenting", fontWeight = FontWeight.SemiBold)
                    }
                } else if (isStandby) {
                    Text(
                        text = "Remote Standby Active",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$connectionState • Click 'Show Phone Screen' on your website anytime to view live without re-asking permission.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onStopShareClick,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.StopScreenShare, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Disable Remote Standby", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Text(
                        text = "Live Screen Sharing",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Grant permission once in Standby mode so your website can view your screen anytime, or start presenting immediately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            if (draftUrl.trim() != serverUrl) {
                                onServerUrlChange(draftUrl.trim())
                            }
                            onEnableStandbyClick()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PresentToAll, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Enable Remote Standby (Grant Once)", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            if (draftUrl.trim() != serverUrl) {
                                onServerUrlChange(draftUrl.trim())
                            }
                            onStartShareClick()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Cast, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Present Now (Immediate)", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (!lastError.isNullOrBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Text(
                    text = lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        // Dashboard Server URL
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Dashboard Server URL",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = draftUrl,
                    onValueChange = {
                        draftUrl = it
                        onServerUrlChange(it)
                    },
                    enabled = !isSharing,
                    singleLine = true,
                    placeholder = { Text("https://your-app.onrender.com or http://192.168.1.5:3000") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Stream Quality Selector
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Stream Quality",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "LOW" to "Data Saver",
                        "MEDIUM" to "Balanced",
                        "HIGH" to "HD"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = quality.equals(key, ignoreCase = true),
                            onClick = { if (!isSharing) onQualityChange(key) },
                            enabled = !isSharing,
                            label = { Text(label) }
                        )
                    }
                }
                Text(
                    text = when (quality.uppercase()) {
                        "LOW" -> "640p max • 8 FPS • Lowest bandwidth"
                        "HIGH" -> "1280p max • 15 FPS • Sharpest text"
                        else -> "960p max • 12 FPS • Recommended"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        if (!isBatteryUnrestricted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Keep Running Unlimited Time",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Allow unrestricted battery usage so Android doesn't kill Remote Standby in the background.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                data = Uri.parse("package:${context.packageName}")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Allow Unrestricted Battery")
                    }
                }
            }
        }
    }
}
