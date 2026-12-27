package com.yoorme.squadsignup.core

private val wordSeparator = Regex("[\\s　]+")

// 目录和替补选择器共用。各词可分别命中不同字段，保留原有的姓名拼音搜索。
internal fun List<MemberProfile>.matchingMembers(query: String): List<MemberProfile> {
    if (query.isBlank()) return this
    val words = query.trim().split(wordSeparator)
    return filter { member ->
        words.all { word ->
            member.nickname.contains(word, ignoreCase = true) ||
                member.username.contains(word, ignoreCase = true) ||
                member.duties.any { it.name.contains(word, ignoreCase = true) } ||
                member.abilities.any { it.name.contains(word, ignoreCase = true) } ||
                member.operators.any { it.name.contains(word, ignoreCase = true) } ||
                (word.any { it in 'a'..'z' || it in 'A'..'Z' } &&
                    (PinyinSearch.matches(word, member.nickname) || PinyinSearch.matches(word, member.username)))
        }
    }
}
