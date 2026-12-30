package com.notifscraper.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(
    listenerPermissionGranted: Boolean,
    isServiceConnected: Boolean,
    isScrapingActive: Boolean,
    ignoreOngoing: Boolean,
    deduplicateRapid: Boolean,
    ignoreSelf: Boolean,
    whatsappOnly: Boolean,
    webhookEnabled: Boolean,
    webhookUrl: String,
    onOpenListenerSettings: () -> Unit,
    onToggleScraping: (Boolean) -> Unit,
    onToggleIgnoreOngoing: (Boolean) -> Unit,
    onToggleDeduplicate: (Boolean) -> Unit,
    onToggleIgnoreSelf: (Boolean) -> Unit,
    onToggleWhatsappOnly: (Boolean) -> Unit,
    onToggleWebhook: (Boolean) -> Unit,
    onWebhookUrlChange: (String) -> Unit,
    onTestWebhook: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (listenerPermissionGranted) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                }
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = if (listenerPermissionGranted) {
                        "Notification Access: Granted"
                    } else {
                        "Notification Access: Required"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isServiceConnected) {
                        "Listener service is actively bound and scraping."
                    } else if (listenerPermissionGranted) {
                        "Permission granted. Android binds the listener service automatically."
                    } else {
                        "Grant Notification Access so the app can read notifications posted to the status bar."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onOpenListenerSettings) {
                    Text(if (listenerPermissionGranted) "Open Listener Settings" else "Grant Notification Access")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ToggleRow(
                    title = "Live Website Sync (IP / Render)",
                    subtitle = "Send scraped notifications live to your website",
                    checked = webhookEnabled,
                    onCheckedChange = onToggleWebhook
                )

                OutlinedTextField(
                    value = webhookUrl,
                    onValueChange = onWebhookUrlChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Server IP or Render URL") },
                    placeholder = { Text("http://192.168.1.10:3000 or https://your-app.onrender.com") },
                    singleLine = true
                )

                Button(
                    onClick = onTestWebhook,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Connect & Test Server")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Scraper Behavior",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                ToggleRow(
                    title = "Scraping Active",
                    subtitle = "Master switch to capture incoming notifications",
                    checked = isScrapingActive,
                    onCheckedChange = onToggleScraping
                )
                ToggleRow(
                    title = "WhatsApp Only Mode",
                    subtitle = "Only scrape WhatsApp & WhatsApp Business notifications",
                    checked = whatsappOnly,
                    onCheckedChange = onToggleWhatsappOnly
                )
                ToggleRow(
                    title = "Ignore Ongoing Notifications",
                    subtitle = "Skip persistent progress bars, media players, and foreground services",
                    checked = ignoreOngoing,
                    onCheckedChange = onToggleIgnoreOngoing
                )
                ToggleRow(
                    title = "Deduplicate Rapid Updates",
                    subtitle = "Ignore identical title/text from the same app within 2.5 seconds",
                    checked = deduplicateRapid,
                    onCheckedChange = onToggleDeduplicate
                )
                ToggleRow(
                    title = "Ignore Self Notifications",
                    subtitle = "Do not scrape test notifications posted by this app",
                    checked = ignoreSelf,
                    onCheckedChange = onToggleIgnoreSelf
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
