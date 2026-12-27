package com.yoorme.squadsignup.ui.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.yoorme.squadsignup.ui.components.StatusLabel
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import com.yoorme.squadsignup.ui.components.ListTabs
import com.yoorme.squadsignup.ui.components.FeedList
import com.yoorme.squadsignup.ui.components.OfflineBanner
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.FilterChip
import java.time.YearMonth
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yoorme.squadsignup.core.ApiException
import com.yoorme.squadsignup.core.EventDetail
import com.yoorme.squadsignup.core.EventSummary
import com.yoorme.squadsignup.core.Repo
import com.yoorme.squadsignup.core.SquadMember
import com.yoorme.squadsignup.core.TimeFmt
import com.yoorme.squadsignup.ui.components.ConfirmDialog
import com.yoorme.squadsignup.ui.components.ErrorBox
import com.yoorme.squadsignup.ui.components.LoadingBox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// ============ 赛事卡片 ============

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EventCard(event: EventSummary, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val upcoming = event.status == "UPCOMING"
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
        elevation = CardDefaults.elevatedCardElevation(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(TimeFmt.full(event.eventTime), style = MaterialTheme.typography.labelLarge)
                if (!upcoming) StatusLabel("已结束")
                else if (!event.isRead) StatusLabel("未读", highlighted = true)
                event.myRegistration?.let {
                    StatusLabel(if (it.isSubstitute) "替补中" else "已报名", highlighted = true)
                }
            }
            val title = event.opponent?.takeIf { it.isNotBlank() }?.let {
                listOfNotNull(event.name?.name ?: event.customName, "对阵 $it").joinToString(" · ")
            } ?: event.title
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val left = deadlineSeconds(event.eventTime, upcoming)
            Text(
                listOfNotNull(event.nature.name, event.map?.name, event.format,
                    TimeFmt.weekday(event.eventTime), left?.let(::deadlineText),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            RegistrationProgress(event.totalRegistered, event.requiredCount, event.totalSubstitutes)
            if (event.squads.isNotEmpty()) {
                Text(
                    "分队　" + event.squads.joinToString("　") { "${it.registeredCount}/${it.capacity}" },
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

// 进度条固定为 20 人，赛事需求和实际人数仍按接口原值展示。
private const val BAR_CAPACITY = 20

internal class RegistrationBar(count: Int, substitutes: Int) {
    val registered = count.coerceIn(0, BAR_CAPACITY)
    val reserves = substitutes.coerceIn(0, BAR_CAPACITY - registered)
    val empty = BAR_CAPACITY - registered - reserves
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RegistrationProgress(count: Int, required: Int, substitutes: Int) {
    val colors = MaterialTheme.colorScheme
    val reserveColor = colors.primary.copy(alpha = 0.46f).compositeOver(colors.surfaceContainerLow)
    val bar = RegistrationBar(count, substitutes)
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RegistrationLabel("报名 $count/$required", colors.primary)
            if (substitutes > 0) RegistrationLabel("替补 $substitutes", reserveColor)
        }
        Row(Modifier.fillMaxWidth().height(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (bar.registered > 0) {
                Spacer(Modifier.weight(bar.registered.toFloat()).height(6.dp).background(colors.primary, CircleShape))
            }
            if (bar.reserves > 0) {
                Spacer(Modifier.weight(bar.reserves.toFloat()).height(6.dp).background(reserveColor, CircleShape))
            }
            if (bar.empty > 0) {
                Spacer(Modifier.weight(bar.empty.toFloat()).height(6.dp)
                    .background(colors.surfaceContainerHighest, CircleShape))
            }
        }
    }
}

@Composable
private fun RegistrationLabel(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Spacer(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

// ============ 赛事列表 ============

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(
    repo: Repo,
    dual: Boolean,
    onRefresh: () -> Unit,
    isAdmin: Boolean,
    openEvent: (String) -> Unit,
    createEvent: () -> Unit,
    refreshToken: Int,
    bottomClearance: Dp,
) {
    // 记住所在筛选页：从详情返回后不跳回“即将进行”
    var selectedTab by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val tab = if (dual && selectedTab == 3) 2 else selectedTab
    var offlineList by remember(tab) { mutableStateOf(false) }
    val status = when (tab) { 0 -> "UPCOMING"; 1 -> "ARCHIVED"; else -> "ALL" }

    Scaffold(
        // 外层 MainTabs 的 Scaffold 已处理状态栏内边距，这里置 0 避免顶部双重留白
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            if (isAdmin && tab == 0 && !offlineList) {
                ExtendedFloatingActionButton(
                    modifier = Modifier.padding(bottom = bottomClearance),
                    onClick = createEvent,
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("创建比赛") },
                )
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (dual) {
                ListTabs(tab, "即将进行", "已结束", "全部") { selectedTab = it }
            } else {
                ListTabs(tab, "即将进行", "已结束", "全部", "日历") { selectedTab = it }
            }
            EventsFeed(
                repo = repo, status = status, calendar = tab == 3,
                showUpcomingFilter = !dual,
                openEvent = openEvent,
                refreshToken = refreshToken, onRefresh = onRefresh,
                bottom = bottomClearance + if (isAdmin && tab == 0) 88.dp else 16.dp,
                onOffline = { offlineList = it },
            )
        }
    }
}

// 手机日历与双栏右侧使用同一个月视图。仅整月和即将进行的完整数据可按个人过滤。
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun EventsFeed(
    repo: Repo,
    status: String,
    calendar: Boolean,
    openEvent: (String) -> Unit,
    refreshToken: Int,
    onRefresh: () -> Unit,
    bottom: Dp,
    showUpcomingFilter: Boolean = false,
    onOffline: (Boolean) -> Unit = {},
) {
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now(squadZone).toString()) }
    var day by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var mine by rememberSaveable { mutableStateOf(false) }
    val canFilter = calendar || (showUpcomingFilter && status == "UPCOMING")
    val personal = canFilter && mine
    val month = YearMonth.parse(monthText)
    FeedList<EventSummary>(
        query = if (calendar) "month:$month" else status,
        refreshToken = refreshToken, top = 0.dp, bottom = bottom,
        empty = when {
            personal -> "暂无已报名赛事"
            status == "ARCHIVED" -> "暂无历史比赛"
            status == "UPCOMING" -> "暂无即将进行的比赛"
            else -> "暂无赛事"
        },
        load = { repo.eventPage(status, it, if (calendar) monthText else null) },
        onOffline = onOffline,
        id = { it.id },
        filter = { (!personal || it.myRegistration != null) &&
            (!calendar || day == 0 || it.date()?.dayOfMonth == day) },
        header = { events ->
            Column {
                if (canFilter) FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = mine, onClick = { mine = !mine }, label = { Text("我的赛程") },
                    )
                    if (calendar) IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, "刷新赛程")
                    }
                }
                if (calendar) CalendarHeader(
                    month, day, events.filter { !mine || it.myRegistration != null },
                    onMonth = { monthText = it.toString(); day = 0 }, onDay = { day = it },
                )
            }
        },
    ) { event -> EventCard(event, { openEvent(event.id) }) }
}

// ============ 赛事详情（手机端带顶栏） ============

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetailScreen(
    repo: Repo,
    eventId: String,
    isAdmin: Boolean,
    myUserId: String,
    serverBase: String,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    onEdit: (String) -> Unit,
    onAssign: (String) -> Unit,
    onChanged: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("赛事", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
            )
        },
    ) { padding ->
        EventDetailContent(
            repo = repo,
            eventId = eventId,
            isAdmin = isAdmin,
            myUserId = myUserId,
            serverBase = serverBase,
            onBack = null,
            onDeleted = onDeleted,
            onEdit = onEdit,
            onAssign = onAssign,
            onChanged = onChanged,
            modifier = Modifier.padding(padding),
        )
    }
}

// ============ 赛事详情 ============

@Composable
fun EventDetailContent(
    repo: Repo,
    eventId: String,
    isAdmin: Boolean,
    myUserId: String,
    serverBase: String,
    onBack: (() -> Unit)?,
    onEdit: (String) -> Unit,
    onAssign: (String) -> Unit,
    onChanged: () -> Unit,
    modifier: Modifier = Modifier,
    bottomClearance: Dp = 0.dp,
    onDeleted: (() -> Unit)? = null,
) {
    var detail by remember(eventId) { mutableStateOf<EventDetail?>(null) }
    var offline by remember(eventId) { mutableStateOf<Long?>(null) }
    var error by remember(eventId) { mutableStateOf<String?>(null) }
    var adding by rememberSaveable(eventId) { mutableStateOf(false) }
    var loading by remember(eventId) { mutableStateOf(false) }
    var saving by remember(eventId) { mutableStateOf(false) }
    val busy = saving || loading
    var message by remember(eventId) { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmArchive by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()

    fun load() {
        if (loading) return
        loading = true
        scope.launch {
            try {
                val snapshot = repo.eventSnapshot(eventId)
                detail = snapshot.value
                offline = snapshot.offlineSince
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = (e as? ApiException)?.message ?: "名单刷新失败，请重试"
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(eventId) { load() }

    fun act(block: suspend () -> String?) {
        saving = true
        scope.launch {
            try {
                val msg = block()
                message = msg
                load()
                onChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                message = e.message
            } catch (e: Exception) {
                message = "网络错误"
            } finally {
                saving = false
            }
        }
    }

    val d = detail
    when {
        error != null -> ErrorBox(error ?: "", modifier, retry = { load() })
        d == null -> LoadingBox(modifier)
        else -> Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = bottomClearance)
                .padding(16.dp),
        ) {
            // 手机端独立打开时显示返回箭头（双栏模式下 onBack 为空，不显示）
            if (onBack != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            offline?.let { OfflineBanner(it, ::load) }
            val left = deadlineSeconds(d.eventTime, d.status == "UPCOMING")
            val canRegister = offline == null && d.status == "UPCOMING" && (left == null || left > 0)
            Text(d.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                listOfNotNull(d.map?.name, d.format, TimeFmt.weekday(d.eventTime),
                    left?.let(::deadlineText),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            RegistrationProgress(d.totalRegistered, d.requiredCount, d.totalSubstitutes)
            Spacer(Modifier.height(8.dp))
            if (d.opponent != null) {
                Spacer(Modifier.height(4.dp))
                Text("对手：${d.opponent}", style = MaterialTheme.typography.bodyMedium)
            }

            // ---- 我的报名状态 ----
            Spacer(Modifier.height(12.dp))
            val mine = d.myRegistration
            // 详情的 members 均带 userId，用它定位自己的报名记录 ID
            val myRegId = (d.squads.flatMap { it.members } + d.substitutes)
                .firstOrNull { it.userId == myUserId }?.registrationId
            if (mine != null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            if (mine.isSubstitute) "当前状态：替补" else "当前状态：已报名",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                if (myRegId != null) act { repo.cancelRegistration(d.id, myRegId); "已取消报名" }
                            },
                            enabled = !busy && canRegister && myRegId != null,
                        ) { Text("取消报名") }
                    }
                }
            }

            // ---- 分队 ----
            Spacer(Modifier.height(12.dp))
            for (squad in d.squads) {
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${squad.index} 队 · ${squad.nature.name}",
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${squad.members.size}/${squad.capacity}",
                                color = if (squad.members.size >= squad.capacity)
                                    MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (mine == null && canRegister && squad.members.size < squad.capacity) {
                            Button(
                                onClick = {
                                    act {
                                        val r = repo.registerEvent(d.id, squad.id, false)
                                        r.message ?: "报名成功"
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            ) { Text("加入 ${squad.index} 队") }
                        }
                        for (m in squad.members) {
                            MemberLine(m)
                        }
                        if (squad.members.isEmpty()) {
                            Text("暂无队员", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // ---- 替补 ----
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("替补", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(
                            "${d.substitutes.size}",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (mine == null && canRegister) {
                        Button(
                            onClick = {
                                act {
                                    val r = repo.registerEvent(d.id, null, true)
                                    r.message
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        ) { Text("加入替补") }
                    }
                    if (isAdmin && canRegister && left != null) {
                        OutlinedButton(
                            onClick = { adding = true },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        ) {
                            Icon(Icons.Default.Settings, null)
                            Text("管理替补池队员")
                        }
                    }
                    for (m in d.substitutes) MemberLine(m)
                    if (d.substitutes.isEmpty()) {
                        Text("暂无替补", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // ---- 管理员操作 ----
            if (isAdmin && offline == null) {
                Spacer(Modifier.height(16.dp))
                Text("管理员操作", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onAssign(d.id) }, enabled = !busy) { Text("分队调整") }
                    OutlinedButton(onClick = { onEdit(d.id) }, enabled = !busy) { Text("编辑") }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { confirmArchive = d.status == "UPCOMING" },
                        enabled = !busy,
                    ) { Text(if (d.status == "UPCOMING") "归档" else "恢复") }
                    OutlinedButton(onClick = { confirmDelete = true }, enabled = !busy) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (adding && isAdmin && d != null && offline == null) {
        SubstitutePicker(
            event = d,
            loadMembers = repo::substituteCandidates,
            submit = { repo.addSubstitutes(d.id, it) },
            remove = { repo.removeSubstitute(d.id, it) },
            onDismiss = { adding = false },
            onRefresh = {
                message = null
                load()
                onChanged()
            },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "删除比赛",
            message = "确定删除该比赛吗？所有报名记录将一并删除，不可恢复。",
            confirmText = "删除", danger = true,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                val id = d?.id ?: return@ConfirmDialog
                saving = true
                scope.launch {
                    try {
                        repo.deleteEvent(id)
                        onChanged()
                        onDeleted?.invoke() // 手机端返回列表；双栏端清空详情
                    } catch (e: ApiException) {
                        message = e.message
                    } catch (e: Exception) {
                        message = "网络错误"
                    } finally {
                        saving = false
                    }
                }
            },
        )
    }
    confirmArchive?.let { toArchive ->
        ConfirmDialog(
            title = if (toArchive) "归档比赛" else "恢复比赛",
            message = if (toArchive) "归档后比赛移入「已结束」列表，队员不能再报名。" else "恢复后比赛重新出现在「即将进行」列表。",
            onDismiss = { confirmArchive = null },
            onConfirm = {
                confirmArchive = null
                act {
                    repo.manageEvent(
                        com.yoorme.squadsignup.core.EventManageRequest(
                            id = d?.id ?: "",
                            status = if (toArchive) "ARCHIVED" else "UPCOMING",
                        )
                    )
                    null
                }
            },
        )
    }
}

@Composable
private fun MemberLine(m: SquadMember) {
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(m.nickname, fontWeight = FontWeight.Medium)
        val tags = m.duties.map { it.name } + m.abilities.map { it.name }
        if (tags.isNotEmpty()) {
            Text(
                "  ${tags.take(4).joinToString(" · ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
