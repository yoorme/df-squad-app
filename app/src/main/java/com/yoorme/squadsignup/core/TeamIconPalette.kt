package com.yoorme.squadsignup.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import com.yoorme.squadsignup.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

internal enum class IconSync { IDLE, LOADING, READY, UNAVAILABLE }

internal class TeamIconPalette(
    private val context: Context,
    private val store: SessionStore,
    private val loadIcon: (SquadServer) -> Int? = ::fetchIconSeed,
) {
    private val lock = Mutex()
    private val status = MutableStateFlow(IconSync.IDLE)
    val sync = status.asStateFlow()

    suspend fun refresh() = lock.withLock {
        val settings = store.theme.first()
        if (settings.mode != ThemeMode.TEAM_ICON) return@withLock
        status.value = IconSync.LOADING
        try {
            // 首次离线也可从内置队徽取色；后续断网保留上一次成功的颜色。
            if (settings.teamSeed == null) {
                val local = withContext(Dispatchers.Default) {
                    val opts = BitmapFactory.Options().apply { inScaled = false; inSampleSize = 8 }
                    BitmapFactory.decodeResource(context.resources, R.mipmap.ic_mmr, opts)?.let(::extractSeed)
                }
                if (local != null) store.saveTeamSeed(settings.server, local)
            }
            val seed = withContext(Dispatchers.IO) { loadIcon(settings.server) }
            if (seed != null) store.saveTeamSeed(settings.server, seed)
            status.value = if (seed != null) IconSync.READY else IconSync.UNAVAILABLE
        } catch (e: CancellationException) {
            status.value = IconSync.IDLE
            throw e
        } catch (_: Exception) {
            status.value = IconSync.UNAVAILABLE
        }
    }
}

// 公开图标请求不附带登录凭据，并限制传输量及解码尺寸。
private const val MAX_BYTES = 512L * 1024
private val iconClient by lazy {
    OkHttpClient.Builder().callTimeout(6, TimeUnit.SECONDS).followRedirects(false).build()
}

private fun fetchIconSeed(server: SquadServer): Int? {
    val request = Request.Builder().url("${server.baseUrl}/favicon.ico").build()
    return iconClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return null
        val source = response.body?.source() ?: return null
        if (source.request(MAX_BYTES + 1)) return null
        decodeIconSeed(source.readByteArray())
    }
}

internal fun decodeIconSeed(bytes: ByteArray): Int? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..256 || bounds.outHeight !in 1..256) return null
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let(::extractSeed)
}

// 和网页相同，忽略透明像素，再用 Celebi 量化、Score 选出有代表性的主色。
private fun extractSeed(bitmap: Bitmap): Int? {
    val pixels = IntArray(bitmap.width * bitmap.height)
    try {
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    } finally {
        bitmap.recycle()
    }
    var n = 0
    for (pixel in pixels) {
        if ((pixel ushr 24) >= 128) pixels[n++] = pixel or 0xff000000.toInt()
    }
    if (n == 0) return null
    val colors = QuantizerCelebi.quantize(pixels.copyOf(n), 128)
    return Score.score(colors, desired = 1, fallbackColorArgb = null).firstOrNull()
}
