package com.notifscraper.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "scraped_notifications",
    indices = [
        Index(value = ["packageName"]),
        Index(value = ["postTime"]),
        Index(value = ["notificationKey"])
    ]
)
data class ScrapedNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val notificationKey: String,
    val sbnId: Int,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val bigText: String?,
    val subText: String?,
    val summaryText: String?,
    val category: String?,
    val channelId: String?,
    val groupKey: String?,
    val isOngoing: Boolean,
    val isClearable: Boolean,
    val postTime: Long,
    val removedTime: Long? = null,
    val extrasJson: String
)
