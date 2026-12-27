package com.yoorme.squadsignup.core

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.File
import java.io.IOException
import java.security.MessageDigest

@Serializable
data class FeedPage<T>(val items: List<T>, val hasNext: Boolean = false)

data class Snapshot<T>(val value: T, val offlineSince: Long? = null)

// 新服务端返回分页对象；旧版本忽略 page 并返回完整数组。
internal inline fun <reified T> parsePage(data: JsonElement, page: Int): FeedPage<T> {
    if (data !is JsonArray) return ApiClient.json.decodeFromJsonElement(data)
    val start = (page - 1) * 20
    val items = data.drop(start).take(20).map { ApiClient.json.decodeFromJsonElement<T>(it) }
    return FeedPage(items, start + 20 < data.size)
}

// 只缓存成功的只读响应。文件名包含会话摘要，切换账号、令牌或角色后不能命中旧缓存。
internal class OfflineCache(context: Context) {
    private val root = File(context.cacheDir, "squad-read-v1")

    suspend inline fun <reified T> load(scope: String?, key: String, fetch: () -> T): Snapshot<T> {
        if (scope == null) return Snapshot(fetch())
        val started = generation
        val file = fileFor(scope, key)
        val data = try {
            fetch()
        } catch (e: IOException) {
            return withContext(Dispatchers.IO) {
                val saved = file.lastModified()
                if (System.currentTimeMillis() - saved !in 0L..MAX_AGE) throw e
                val value = runCatching { ApiClient.json.decodeFromString<T>(file.readText()) }.getOrNull()
                    ?: throw e
                Snapshot(value, saved)
            }
        } catch (e: ApiException) {
            withContext(Dispatchers.IO) { synchronized(lock) { if (generation == started) file.delete() } }
            throw e
        }
        withContext(Dispatchers.IO) {
            runCatching { write(file, ApiClient.json.encodeToString(data), started) }
        }
        return Snapshot(data)
    }

    private fun digest(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    // 列表文件以当前会话和列表类型的摘要分组，变更后可一次失效所有分页和筛选。
    private fun fileFor(scope: String, key: String): File {
        val kind = key.substringBefore(':')
        val prefix = when (kind) {
            "polls", "events", "announcements" -> digest("$scope:$kind") + "-"
            else -> ""
        }
        return File(root, prefix + digest("$scope:$key"))
    }

    private fun write(file: File, json: String, started: Long) = synchronized(lock) {
        // 退出或写操作前已发出的旧请求不能重新填回过期快照。
        if (started != generation) return@synchronized
        val bytes = json.toByteArray()
        if (bytes.size > 512 * 1024) {
            file.delete()
            return@synchronized
        }
        root.mkdirs()
        val atomic = AtomicFile(file)
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (e: IOException) {
            atomic.failWrite(output)
            throw e
        }
        root.listFiles()?.sortedByDescending { it.lastModified() }?.forEachIndexed { index, entry ->
            if (index >= 40 || System.currentTimeMillis() - entry.lastModified() > MAX_AGE) entry.delete()
        }
    }

    suspend fun invalidate(scope: String?, kind: String, id: String?) {
        if (scope == null) return
        withContext(Dispatchers.IO) {
            val prefix = digest("$scope:${kind}s") + "-"
            val detail = id?.let { fileFor(scope, "$kind:$it") }
            synchronized(lock) {
                generation++
                detail?.delete()
                root.listFiles()?.forEach { if (it.name.startsWith(prefix)) it.delete() }
            }
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            generation++
            root.listFiles()?.forEach { it.delete() }
        }
    }

    companion object {
        const val MAX_AGE = 48L * 60 * 60 * 1000
        val lock = Any()
        @Volatile private var generation = 0L
    }
}
