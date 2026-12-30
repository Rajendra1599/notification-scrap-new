package com.notifscraper.app.data.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.notifscraper.app.data.local.ScrapedNotificationEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

object NotificationExporter {

    private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US)

    fun toJson(items: List<ScrapedNotificationEntity>): String {
        val array = JSONArray()
        for (item in items) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("notificationKey", item.notificationKey)
                put("sbnId", item.sbnId)
                put("packageName", item.packageName)
                put("appName", item.appName)
                put("title", item.title)
                put("text", item.text)
                put("bigText", item.bigText ?: JSONObject.NULL)
                put("subText", item.subText ?: JSONObject.NULL)
                put("summaryText", item.summaryText ?: JSONObject.NULL)
                put("category", item.category ?: JSONObject.NULL)
                put("channelId", item.channelId ?: JSONObject.NULL)
                put("groupKey", item.groupKey ?: JSONObject.NULL)
                put("isOngoing", item.isOngoing)
                put("isClearable", item.isClearable)
                put("postTime", item.postTime)
                put("postTimeIso", isoFormat.format(Date(item.postTime)))
                put("removedTime", item.removedTime ?: JSONObject.NULL)
                put("extras", runCatching { JSONObject(item.extrasJson) }.getOrElse { item.extrasJson })
            }
            array.put(obj)
        }
        return array.toString(2)
    }

    fun toCsv(items: List<ScrapedNotificationEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("id,postTime,postTimeIso,removedTime,packageName,appName,title,text,bigText,subText,category,channelId,isOngoing,isClearable")
        for (item in items) {
            sb.append(item.id).append(',')
            sb.append(item.postTime).append(',')
            sb.append(csvEscape(isoFormat.format(Date(item.postTime)))).append(',')
            sb.append(item.removedTime?.toString() ?: "").append(',')
            sb.append(csvEscape(item.packageName)).append(',')
            sb.append(csvEscape(item.appName)).append(',')
            sb.append(csvEscape(item.title)).append(',')
            sb.append(csvEscape(item.text)).append(',')
            sb.append(csvEscape(item.bigText ?: "")).append(',')
            sb.append(csvEscape(item.subText ?: "")).append(',')
            sb.append(csvEscape(item.category ?: "")).append(',')
            sb.append(csvEscape(item.channelId ?: "")).append(',')
            sb.append(item.isOngoing).append(',')
            sb.append(item.isClearable)
            sb.appendLine()
        }
        return sb.toString()
    }

    fun writeExportFile(context: Context, fileName: String, content: String): Uri {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, fileName)
        file.writeText(content, Charsets.UTF_8)
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    private fun csvEscape(value: String): String {
        val clean = value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        return "\"${clean.replace("\"", "\"\"")}\""
    }
}
