package com.yoorme.squadsignup.notify

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.yoorme.squadsignup.core.ApiClient
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File

// 推送回调可能来自独立进程。用 SQLite 主键原子抢占，同一事项仅第一个渠道展示。
internal object NoticeGate {
    private const val TTL = 48L * 60 * 60 * 1000

    fun key(extras: String?): String? = runCatching {
        val obj = ApiClient.json.parseToJsonElement(extras ?: return null).jsonObject
        val type = (obj["type"] as? JsonPrimitive)?.content ?: return null
        val field = when (type) {
            "NEW_EVENT", "EVENT_REMINDER" -> "eventId"
            "NEW_ANNOUNCEMENT" -> "announcementId"
            else -> return null
        }
        val id = (obj[field] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: return null
        "$type:$id"
    }.getOrNull()

    private fun path(context: Context) = File(context.noBackupFilesDir, "notifications.db")

    // 部分厂商仅回调“到达”。单独标记，避免回调先于 SDK 的展示询问时拦截推送本身。
    fun arrived(context: Context, key: String) {
        claim(context, "arrived:$key")
    }

    fun claim(context: Context, key: String, now: Long = System.currentTimeMillis(), polling: Boolean = false): Boolean {
        return try {
            SQLiteDatabase.openOrCreateDatabase(path(context), null).use { db ->
                db.execSQL("CREATE TABLE IF NOT EXISTS notices (id TEXT PRIMARY KEY, expires INTEGER NOT NULL)")
                db.delete("notices", "expires <= ?", arrayOf(now.toString()))
                if (polling && db.rawQuery("SELECT 1 FROM notices WHERE id=?", arrayOf("arrived:$key"))
                        .use { it.moveToFirst() }) return false
                val row = ContentValues().apply { put("id", key); put("expires", now + TTL) }
                db.insertWithOnConflict("notices", null, row, SQLiteDatabase.CONFLICT_IGNORE) != -1L
            }
        } catch (_: SQLiteException) {
            true // 去重记录不可写时仍允许提醒
        }
    }

    fun clear(context: Context) {
        if (path(context).exists()) runCatching {
            SQLiteDatabase.openOrCreateDatabase(path(context), null).use { it.delete("notices", null, null) }
        }
    }
}
