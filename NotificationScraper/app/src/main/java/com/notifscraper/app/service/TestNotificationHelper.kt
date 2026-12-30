package com.notifscraper.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.notifscraper.app.R

object TestNotificationHelper {
    private const val CHANNEL_ID = "scraper_test_channel"
    private var counter = 1

    fun sendTestNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Scraper Test Notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Sample notifications to verify Notification Scraper capture"
            }
            manager.createNotificationChannel(channel)
        }

        val index = counter++
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Test Alert #$index")
            .setContentText("Sample scraped notification payload at ${System.currentTimeMillis() / 1000}")
            .setSubText("Test SubText")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Sample scraped notification payload #$index with extended bigText content to verify full extra extraction.")
            )
            .setAutoCancel(true)
            .build()

        manager.notify(1000 + index, notification)
    }
}
