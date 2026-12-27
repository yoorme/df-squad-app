package com.yoorme.squadsignup.ui.events

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yoorme.squadsignup.core.PollDetail
import com.yoorme.squadsignup.core.PollSlot
import com.yoorme.squadsignup.ui.components.ConfirmDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate

private const val SLOT_LIMIT = 60
private const val DAY_MS = 86_400_000L

// 年月日三个输入框合成真实存在的日期；不完整或不存在的日期返回 null。
internal fun pollDate(year: String, month: String, day: String): LocalDate? {
    if (year.length != 4 || !year.all { it in '0'..'9' }) return null
    if (month.isEmpty() || month.length > 2 || !month.all { it in '0'..'9' }) return null
    if (day.isEmpty() || day.length > 2 || !day.all { it in '0'..'9' }) return null
    if (year == "0000") return null
    return runCatching { LocalDate.of(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()
}

// 小时、分钟两个输入框合成 HH:mm；无效返回 null。
internal fun pollTime(hour: String, minute: String): String? {
    if (hour.isEmpty() || hour.length > 2 || !hour.all { it in '0'..'9' }) return null
    if (minute.isEmpty() || minute.length > 2 || !minute.all { it in '0'..'9' }) return null
    val h = hour.toInt()
    val m = minute.toInt()
    if (h !in 0..23 || m !in 0..59) return null
    return h.toString().padStart(2, '0') + ":" + m.toString().padStart(2, '0')
}

internal fun isPastPollDate(date: LocalDate, today: LocalDate = LocalDate.now(squadZone)): Boolean =
    date.isBefore(today)

// 当前日期之后最近的周六（今天就是周六时取 7 天后）。
internal fun nextSaturday(today: LocalDate): LocalDate {
    val delta = (6 - today.dayOfWeek.value + 7) % 7
    return today.plusDays(if (delta == 0) 7L else delta.toLong())
}

private val slotsSaver = listSaver<List<PollSlot>, String>(
    save = { slots -> slots.map { it.date + it.time.orEmpty() } },
    restore = { keys -> keys.map { PollSlot(it.take(10), it.drop(10).ifEmpty { null }) } },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimePollEditor(
    submit: suspend (String, List<PollSlot>) -> PollDetail,
    onBack: () -> Unit,
    onCreated: (PollDetail) -> Unit,
    initial: PollDetail? = null,
) {
    val editing = initial != null
    val today = LocalDate.now(squadZone)
    val initialSlots = remember(initial?.id) {
        initial?.options?.map { PollSlot(it.date, it.time) }.orEmpty()
    }
    val initialTitle = initial?.title.orEmpty()
    // 新建时默认预填下一个周六；编辑时从最后候选日期的次日开始（落在过去则回到下一个周六）。
    val defaultDate = remember(initial?.id) {
        val last = initialSlots.mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.maxOrNull()
        val next = last?.let { runCatching { it.plusDays(1) }.getOrNull() }?.takeIf { !it.isBefore(today) }
        next ?: nextSaturday(today)
    }
    val firstTimed = remember(initial?.id) { initial?.options?.firstOrNull { it.time != null }?.time }
    var title by rememberSaveable { mutableStateOf(initialTitle) }
    var year by rememberSaveable { mutableStateOf(defaultDate.year.toString()) }
    var month by rememberSaveable { mutableStateOf(defaultDate.monthValue.toString()) }
    var day by rememberSaveable { mutableStateOf(defaultDate.dayOfMonth.toString()) }
    var timed by rememberSaveable { mutableStateOf(firstTimed != null) }
    var hour by rememberSaveable { mutableStateOf(firstTimed?.substringBefore(":")?.padStart(2, '0') ?: "20") }
    var minute by rememberSaveable { mutableStateOf(firstTimed?.substringAfter(":", "00")?.padStart(2, '0') ?: "00") }
    var slots by rememberSaveable(stateSaver = slotsSaver) { mutableStateOf(initialSlots) }
    var lastDate by rememberSaveable { mutableStateOf(initialSlots.maxOfOrNull { it.date }.orEmpty()) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    fun setDateFields(value: LocalDate?) {
        year = value?.year?.toString().orEmpty()
        month = value?.monthValue?.toString().orEmpty()
        day = value?.dayOfMonth?.toString().orEmpty()
    }

    fun changed(): Boolean = title != initialTitle || slots != initialSlots

    fun back() {
        if (saving) return
        if (changed()) discard = true else onBack()
    }

    fun add() {
        val nowToday = LocalDate.now(squadZone)
        val dayDate = pollDate(year, month, day)
        val clock = if (timed) pollTime(hour, minute) else null
        val slot = dayDate?.let { PollSlot(it.toString(), clock) }
        val complete = year.length == 4 && month.isNotBlank() && day.isNotBlank()
        warning = when {
            year.isBlank() && month.isBlank() && day.isBlank() -> "日期必填，请填写年月日"
            !complete -> "请填写完整的年月日"
            dayDate == null -> "请填写有效的年月日"
            isPastPollDate(dayDate, nowToday) -> "不能选择今天之前的日期"
            timed && clock == null -> "请输入有效的时、分（时 0-23，分 0-59）"
            slot == null -> "请填写有效的年月日"
            slot in slots -> "该时间已添加"
            slots.size >= SLOT_LIMIT -> "最多可添加 $SLOT_LIMIT 个时间"
            else -> {
                slots = (slots + slot).sortedWith(compareBy({ it.date }, { it.time }))
                lastDate = slot.date
                // 添加后预填日期自动向后一天。
                setDateFields(runCatching { dayDate.plusDays(1) }.getOrNull())
                if (clock != null) {
                    hour = clock.substring(0, 2)
                    minute = clock.substring(3, 5)
                }
                focus.clearFocus()
                null
            }
        }
    }

    fun publish() {
        if (saving) return
        warning = when {
            title.trim().length > 80 -> "标题不能超过 80 个字"
            slots.isEmpty() -> "请至少添加一个时间"
            else -> null
        }
        if (warning != null) return
        saving = true
        focus.clearFocus()
        scope.launch {
            try {
                // 标题选填，留空由服务端按候选日期范围自动命名。
                onCreated(submit(title.trim(), slots))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                warning = when {
                    e is IOException && editing -> "未收到保存结果，请刷新后确认是否已保存"
                    e is IOException -> "未收到提交结果，请先刷新列表确认是否已发起"
                    else -> e.message ?: if (editing) "保存失败，请重试" else "发起失败，请重试"
                }
            } finally {
                saving = false
            }
        }
    }

    BackHandler { back() }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = { PollTopBar(if (editing) "编辑时间统计" else "发起时间统计", ::back) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    warning?.let { Text(it, Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall) }
                    Button(onClick = ::publish, enabled = !saving,
                        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                        Text(
                            when {
                                saving -> if (editing) "保存中…" else "正在发起…"
                                editing -> "保存修改"
                                else -> "发起时间统计"
                            }
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it; warning = null }, singleLine = true,
                    label = { Text("标题") }, placeholder = { Text("例如，周末训练哪些时间有空？") },
                    enabled = !saving, modifier = Modifier.fillMaxWidth(),
                    isError = title.trim().length > 80,
                    supportingText = { Text("${title.trim().length}/80 · 选填，留空将按候选日期自动命名") },
                )
                Text("候选时刻", style = MaterialTheme.typography.titleMedium)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = year, onValueChange = { year = it.filter(Char::isDigit).take(4); warning = null },
                        singleLine = true, label = { Text("年") }, placeholder = { Text("YYYY") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        enabled = !saving, modifier = Modifier.weight(1.4f),
                    )
                    OutlinedTextField(
                        value = month, onValueChange = { month = it.filter(Char::isDigit).take(2); warning = null },
                        singleLine = true, label = { Text("月") }, placeholder = { Text("MM") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        enabled = !saving, modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = day, onValueChange = { day = it.filter(Char::isDigit).take(2); warning = null },
                        singleLine = true, label = { Text("日") }, placeholder = { Text("DD") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        enabled = !saving, modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { focus.clearFocus(); calendar = true }, enabled = !saving) {
                        Icon(Icons.Default.DateRange, "打开日历")
                    }
                }
                Text("仅可选择今天及以后（北京时间），也可点日历选择；添加后自动预填下一天",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    Modifier.fillMaxWidth().toggleable(timed, enabled = !saving, role = Role.Switch) {
                        timed = it
                        warning = null
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("指定具体时间", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = timed, onCheckedChange = null, enabled = !saving)
                }
                if (timed) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = hour, onValueChange = { hour = it.filter(Char::isDigit).take(2); warning = null },
                            singleLine = true, label = { Text("时") }, placeholder = { Text("HH") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                            enabled = !saving, modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = minute, onValueChange = { minute = it.filter(Char::isDigit).take(2); warning = null },
                            singleLine = true, label = { Text("分") }, placeholder = { Text("MM") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                            enabled = !saving, modifier = Modifier.weight(1f),
                        )
                    }
                }
                OutlinedButton(onClick = ::add, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, null)
                    Text("添加时间")
                }
                Text("已添加 ${slots.size}/$SLOT_LIMIT", style = MaterialTheme.typography.titleMedium)
                slots.forEach { slot ->
                    val label = pollSlotLabel(slot.date, slot.time)
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { slots = slots - slot; warning = null }, enabled = !saving) {
                                Icon(Icons.Default.Close, "移除 $label")
                            }
                        }
                    }
                }
            }
        }
    }
    if (calendar) {
        // Material 日期值为 UTC 零点；只取日历日，避免用手机时区换算导致跨日。
        val nowToday = LocalDate.now(squadZone)
        val selected = pollDate(year, month, day)?.takeIf { !it.isBefore(nowToday) }
            ?: runCatching { LocalDate.parse(lastDate) }.getOrNull()?.takeIf { !it.isBefore(nowToday) }
        val month0 = selected ?: nowToday
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = selected?.toEpochDay()?.times(DAY_MS),
            initialDisplayedMonthMillis = month0.toEpochDay() * DAY_MS,
            yearRange = nowToday.year..9999,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    utcTimeMillis / DAY_MS >= nowToday.toEpochDay()
            },
        )
        DatePickerDialog(
            onDismissRequest = { calendar = false },
            confirmButton = {
                TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                    picker.selectedDateMillis?.let {
                        val picked = LocalDate.ofEpochDay(it / DAY_MS)
                        setDateFields(picked)
                        lastDate = picked.toString()
                    }
                    calendar = false
                    warning = null
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { calendar = false }) { Text("取消") } },
        ) { DatePicker(state = picker, showModeToggle = false) }
    }
    if (discard) ConfirmDialog(
        title = if (editing) "放弃修改" else "放弃发起",
        message = if (editing) "返回后未保存的修改将丢失。" else "返回后将清空本题内容。",
        confirmText = "放弃",
        onDismiss = { discard = false }, onConfirm = onBack,
    )
}
