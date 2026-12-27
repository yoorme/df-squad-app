package com.yoorme.squadsignup.ui.events

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yoorme.squadsignup.core.EventSummary
import com.yoorme.squadsignup.core.TimeFmt
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal val squadZone: ZoneId = ZoneId.of("Asia/Shanghai")
internal fun EventSummary.date() = TimeFmt.parse(eventTime)?.atZone(squadZone)?.toLocalDate()

internal fun deadlineText(seconds: Long): String {
    if (seconds <= 0) return "报名已截止"
    val days = seconds / 86400
    val hours = seconds / 3600 % 24
    val minutes = seconds / 60 % 60
    return "距报名截止 " + when {
        days > 0 -> "$days 天 $hours 小时"
        hours > 0 -> "$hours 小时 $minutes 分"
        minutes > 0 -> "$minutes 分钟"
        else -> "$seconds 秒"
    }
}

@Composable
internal fun deadlineSeconds(iso: String, upcoming: Boolean): Long? {
    val end = remember(iso) { TimeFmt.parse(iso) } ?: return null
    if (!upcoming) return null
    val left by produceState(end.epochSecond - Instant.now().epochSecond, iso) {
        while (true) {
            value = end.epochSecond - Instant.now().epochSecond
            if (value <= 0) break
            delay(if (value <= 60) 1000L else minOf(30000L, (value - 60) * 1000))
        }
    }
    return left
}

@Composable
internal fun CalendarHeader(
    month: YearMonth,
    selected: Int,
    events: List<EventSummary>,
    onMonth: (YearMonth) -> Unit,
    onDay: (Int) -> Unit,
) {
    val today = LocalDate.now(squadZone)
    val counts = remember(events) { events.mapNotNull { it.date()?.dayOfMonth }.groupingBy { it }.eachCount() }
    val offset = month.atDay(1).dayOfWeek.value - 1
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column(Modifier.padding(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onMonth(month.minusMonths(1)) }, enabled = month > YearMonth.of(1000, 1)) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "上月")
                }
                TextButton(onClick = { onDay(0) }) {
                    Text("${month.year} 年 ${month.monthValue} 月")
                }
                IconButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < YearMonth.of(9999, 12)) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "下月")
                }
            }
            Row {
                "一二三四五六日".forEach {
                    Box(Modifier.weight(1f).height(28.dp), contentAlignment = Alignment.Center) {
                        Text(it.toString(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
            repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
                Row {
                    repeat(7) { col ->
                        val day = week * 7 + col + 1 - offset
                        if (day !in 1..month.lengthOfMonth()) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val active = day == selected
                            val hasMatch = day in counts
                            val ink = if (active) colors.onPrimary else colors.onSurface
                            val current = month.atDay(day)
                            Box(
                                Modifier.weight(1f).height(42.dp).clip(CircleShape)
                                    .background(if (active) colors.primary else colors.surfaceContainerLow)
                                    .then(if (current == today) Modifier.border(1.dp, colors.primary, CircleShape) else Modifier)
                                    .semantics { contentDescription = "$current" + if (hasMatch) " 有赛事" else "" }
                                    .selectable(active) { onDay(if (active) 0 else day) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(day.toString(), color = ink, style = MaterialTheme.typography.bodyMedium)
                                if (hasMatch) Spacer(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                                    .size(5.dp).background(if (active) ink else colors.primary, CircleShape))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                val period = if (selected == 0) "${month.monthValue} 月" else "${month.monthValue} 月 $selected 日"
                val count = if (selected == 0) events.size else counts[selected] ?: 0
                Text("$period · $count 场", Modifier.weight(1f).padding(start = 8.dp),
                    style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                if (selected != 0) TextButton(onClick = { onDay(0) }) { Text("查看整月") }
                if (month != YearMonth.from(today)) {
                    TextButton(onClick = { onMonth(YearMonth.from(today)) }) { Text("本月") }
                }
            }
        }
    }
}
