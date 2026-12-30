package com.notifscraper.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class AppCountSummary(
    val packageName: String,
    val appName: String,
    val count: Int,
    val lastPostTime: Long
)

@Dao
interface ScrapedNotificationDao {
    @Query("SELECT * FROM scraped_notifications ORDER BY postTime DESC")
    fun observeAll(): Flow<List<ScrapedNotificationEntity>>

    @Query("SELECT * FROM scraped_notifications ORDER BY postTime DESC")
    suspend fun getAllSnapshot(): List<ScrapedNotificationEntity>

    @Query("SELECT COUNT(*) FROM scraped_notifications")
    fun observeTotalCount(): Flow<Int>

    @Query(
        """
        SELECT packageName, appName, COUNT(*) AS count, MAX(postTime) AS lastPostTime
        FROM scraped_notifications
        GROUP BY packageName, appName
        ORDER BY count DESC
        """
    )
    fun observeAppCounts(): Flow<List<AppCountSummary>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(notification: ScrapedNotificationEntity): Long

    @Query("UPDATE scraped_notifications SET removedTime = :removedTime WHERE notificationKey = :key AND removedTime IS NULL")
    suspend fun markRemoved(key: String, removedTime: Long)

    @Query("SELECT * FROM scraped_notifications WHERE packageName = :packageName ORDER BY postTime DESC LIMIT 1")
    suspend fun getLatestForPackage(packageName: String): ScrapedNotificationEntity?

    @Query("DELETE FROM scraped_notifications WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM scraped_notifications WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)

    @Query("DELETE FROM scraped_notifications")
    suspend fun deleteAll()
}
