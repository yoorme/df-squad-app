package com.yoorme.squadsignup.core

import android.icu.text.Transliterator
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import java.text.Normalizer

/**
 * 轻量中文拼音搜索工具：
 * - 命中原文（含中文）直接返回
 * - 命中全拼（如 zhangsan）
 * - 命中首字母（如 zs）
 *
 * 使用 Android ICU 自带的 Han-Latin 转换，不额外引入第三方依赖。
 * 注意：android.icu.text.Transliterator 从 Android 10（API 29）才有；
 * 在 API 26–28 的机器上拼音转换不可用，匹配会自动退化为「原文包含」，
 * 不会崩溃（若需要覆盖老机型，可考虑引入 tinypinyin 之类的字表库）。
 */
object PinyinSearch {

    // Transliterator 非线程安全；当前只在主线程的成员搜索过滤中调用。
    // 懒加载：避免每次查询都 getInstance（首次调用时创建，之后复用）。
    private var hanLatin: Transliterator? = null
    private var hanLatinReady = false

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun transliterator(): Transliterator? {
        if (!hanLatinReady) {
            hanLatin = runCatching { Transliterator.getInstance("Han-Latin") }.getOrNull()
            hanLatinReady = true
        }
        return hanLatin
    }

    // 过滤时每次按键都会对所有成员调用 pinyin()：按原文缓存结果（LruCache 线程安全）
    private val pinyinCache = LruCache<String, String>(128)

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun icuTransliterate(text: String): String =
        transliterator()?.transliterate(text) ?: text

    private fun normalizeLatin(input: String): String {
        val lower = input.lowercase()
        val decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD)
        val builder = StringBuilder(decomposed.length)
        decomposed.forEach { ch ->
            if (ch.category != CharCategory.NON_SPACING_MARK) builder.append(ch)
        }
        return builder.toString()
    }

    fun pinyin(text: String): String {
        pinyinCache.get(text)?.let { return it }
        val result = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // API 29 以下没有 ICU Transliterator：跳过转换，只做拉丁字母归一化
            normalizeLatin(text)
        } else {
            normalizeLatin(icuTransliterate(text))
        }
        pinyinCache.put(text, result)
        return result
    }

    private fun compact(text: String): String = text.replace(" ", "")

    fun matches(query: String, target: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        if (target.contains(q, ignoreCase = true)) return true

        val py = pinyin(target)
        val qCompact = compact(q.lowercase())
        if (compact(py).contains(qCompact)) return true

        val initials = py.split(' ')
            .filter { it.isNotBlank() }
            .mapNotNull { it.firstOrNull()?.lowercaseChar() }
            .joinToString("")
        return initials.contains(qCompact)
    }
}
