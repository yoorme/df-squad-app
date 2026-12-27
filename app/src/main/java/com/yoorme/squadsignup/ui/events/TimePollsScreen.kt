package com.yoorme.squadsignup.ui.events

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yoorme.squadsignup.core.*
import com.yoorme.squadsignup.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PollTopBar(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1) },
        navigationIcon = {
            IconButton(onClick = back) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = MaterialTheme.colorScheme.primary)
            }
        },
        actions = actions,
    )
}

// 候选时刻得票进度条：每行上限 20 人，全部实心填充，不含替补分段；超过 20 人时在下方追加下一行。
@Composable
internal fun PollProgress(participants: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val total = participants.coerceAtLeast(0)
    val bars = maxOf(1, (total + 19) / 20)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(bars) { index ->
            val filled = (total - index * 20).coerceIn(0, 20)
            Row(Modifier.fillMaxWidth().height(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (filled > 0) Spacer(
                    Modifier.weight(filled.toFloat()).height(6.dp).background(colors.primary, CircleShape),
                )
                if (filled < 20) Spacer(
                    Modifier.weight((20 - filled).toFloat()).height(6.dp)
                        .background(colors.surfaceContainerHighest, CircleShape),
                )
            }
        }
    }
}

@Composable
internal fun PollCard(poll: PollSummary, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val settled = poll.voted || poll.closedAt != null || poll.isArchived
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
        elevation = CardDefaults.elevatedCardElevation(),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = CircleShape,
                color = if (settled) colors.surfaceContainerHighest else colors.primaryContainer,
            ) {
                Icon(Icons.Default.Poll, contentDescription = null, modifier = Modifier.padding(8.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (poll.voted) StatusLabel("已投票", highlighted = true)
                    if (poll.isArchived) StatusLabel("已归档")
                    else if (poll.closedAt != null) StatusLabel("已结束")
                    Text(TimeFmt.full(poll.createdAt), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                }
                Text(poll.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${poll.creator} 发起 · ${poll.participantCount} 人参与 · ${poll.optionCount} 个时间",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                poll.options.forEach { option ->
                    Column(
                        Modifier.fillMaxWidth().padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                pollSlotLabel(option.date, option.time),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                "${option.votes} 人",
                                Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        PollProgress(option.votes)
                    }
                }
            }
        }
    }
}

private enum class PollConfirm { CLOSE, WITHDRAW, DISCARD }

@Composable
internal fun TimePollDetail(
    initial: PollDetail?,
    isAdmin: Boolean,
    load: suspend () -> Snapshot<PollDetail>,
    vote: suspend (List<String>) -> PollDetail,
    close: suspend () -> PollDetail,
    onBack: () -> Unit,
    archive: (suspend (Boolean) -> PollDetail)? = null,
    delete: (suspend () -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onDeleted: (() -> Unit)? = null,
    refreshToken: Int = 0,
) {
    var result by remember { mutableStateOf(initial?.let { Snapshot(it) }) }
    var failure by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<PollConfirm?>(null) }
    var confirmArchive by remember { mutableStateOf<Boolean?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val scope = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }
    val poll = result?.value
    val offline = result?.offlineSince
    val archived = poll?.isArchived == true
    val writable = poll != null && poll.closedAt == null && !archived && offline == null && failure == null
    val canManage = isAdmin && poll != null && archive != null && delete != null && offline == null
    val saved = poll?.options?.filter { it.selected }?.map { it.id }.orEmpty()
    val chosen = if (writable) draft ?: saved else saved
    val dirty = chosen.toSet() != saved.toSet()
    val busy = saving || refreshing

    fun back() {
        if (saving) return
        if (draft != null && (dirty || !writable)) confirm = PollConfirm.DISCARD else onBack()
    }

    fun refresh() {
        if (refreshing || saving) return
        refreshing = true
        scope.launch {
            try {
                val snapshot = load()
                result = snapshot
                failure = null
                // 管理员编辑后仅保留仍属于本题的草稿项。归档或结束时清除草稿。
                val fresh = snapshot.value
                val allowed = fresh.options.mapTo(mutableSetOf()) { it.id }
                draft = if (fresh.closedAt != null || fresh.isArchived) null else draft
                    ?.filter { it in allowed }
                    ?.takeUnless { it.toSet() == fresh.options.filter { option -> option.selected }.map { option -> option.id }.toSet() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = if (e is IOException) "网络不可用，暂无缓存" else e.message ?: "加载失败"
            } finally {
                refreshing = false
            }
        }
    }
    LaunchedEffect(refreshToken) { if (initial == null) refresh() }

    fun showMessage(message: String) {
        scope.launch {
            messages.currentSnackbarData?.dismiss()
            messages.showSnackbar(message)
        }
    }

    fun save(ids: List<String>?) {
        if (!writable || saving || refreshing) return
        saving = true
        scope.launch {
            val message = try {
                val updated = if (ids == null) close() else vote(ids)
                result = Snapshot(updated)
                draft = null
                when {
                    ids == null -> "投票已结束"
                    ids.isEmpty() -> "已撤票"
                    else -> "已保存，选择了 ${ids.size} 个时间"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ApiException && e.code in listOf(400, 403, 404, 409)) {
                    saving = false
                    refresh()
                }
                if (e is IOException) "未收到提交结果，请刷新后重试" else e.message ?: "提交失败，请重试"
            } finally {
                saving = false
            }
            messages.currentSnackbarData?.dismiss()
            messages.showSnackbar(message)
        }
    }

    fun toggleArchive(toArchive: Boolean) {
        val action = archive ?: return
        if (!isAdmin || busy || poll == null || offline != null) return
        saving = true
        scope.launch {
            val message = try {
                val updated = action(toArchive)
                result = Snapshot(updated)
                draft = null
                if (toArchive) "已归档" else "已恢复"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ApiException && e.code in listOf(403, 404, 409)) {
                    saving = false
                    refresh()
                }
                if (e is IOException) "未收到提交结果，请刷新后重试" else e.message ?: "操作失败，请重试"
            } finally {
                saving = false
            }
            messages.currentSnackbarData?.dismiss()
            messages.showSnackbar(message)
        }
    }

    fun remove() {
        val action = delete ?: return
        if (!isAdmin || saving || refreshing) return
        saving = true
        scope.launch {
            try {
                action()
                onDeleted?.invoke() ?: onBack()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saving = false
                if (e is ApiException && e.code in listOf(403, 404)) refresh()
                showMessage(if (e is IOException) "未收到删除结果，请刷新后重试" else e.message ?: "删除失败，请重试")
            }
        }
    }

    BackHandler { back() }
    Scaffold(
        topBar = {
            PollTopBar("时间统计", ::back) {
                IconButton(onClick = ::refresh, enabled = !busy) { Icon(Icons.Default.Refresh, "刷新") }
                if (isAdmin && writable) TextButton(enabled = !busy, onClick = { confirm = PollConfirm.CLOSE }) {
                    Text("结束投票")
                }
            }
        },
        snackbarHost = { SnackbarHost(messages) },
        bottomBar = {
            if (writable) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("已选 ${chosen.size} 项", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    if (saved.isNotEmpty()) TextButton(
                        onClick = { confirm = PollConfirm.WITHDRAW }, enabled = !busy,
                    ) { Text("撤票") }
                    if (saved.isEmpty() || chosen.isNotEmpty()) Button(
                        enabled = dirty && !busy,
                        onClick = { save(chosen) },
                    ) { Text(if (saved.isEmpty()) "提交投票" else "保存修改") }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when {
                failure != null -> ErrorBox(failure.orEmpty(), retry = ::refresh)
                poll == null -> LoadingBox()
                else -> LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (offline != null) item { OfflineBanner(offline, ::refresh) }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(poll.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("${poll.creator} 发起 · ${TimeFmt.full(poll.createdAt)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${poll.participantCount} 人参与 · ${poll.optionCount} 个时间 · 北京时间",
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            when {
                                archived -> StatusLabel("已归档")
                                poll.closedAt != null -> StatusLabel("已结束 · ${TimeFmt.full(poll.closedAt)}")
                                writable -> Text("可多选，提交后所有成员可查看名单。",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (canManage) {
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    onEdit?.let { edit ->
                                        TextButton(onClick = edit, enabled = !busy) { Text("编辑") }
                                    }
                                    TextButton(onClick = { confirmArchive = !archived }, enabled = !busy) {
                                        Text(if (archived) "恢复" else "归档")
                                    }
                                    TextButton(onClick = { confirmDelete = true }, enabled = !busy) {
                                        Text("删除", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                    items(poll.options, key = { it.id }) { option ->
                        PollChoice(option, option.id in chosen, writable, !busy) { checked ->
                            val next = if (checked) chosen + option.id else chosen - option.id
                            draft = if (next.toSet() == saved.toSet()) null else ArrayList(next)
                        }
                    }
                }
            }
            if (busy && poll != null) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    confirm?.let { action ->
        val dismiss = { confirm = null }
        when (action) {
            PollConfirm.CLOSE -> ConfirmDialog(
                "结束投票", if (dirty) "未保存的选择将丢失。结束后所有人只能查看结果，确定结束吗？"
                    else "结束后所有人只能查看结果，不能再投票或改票。确定结束吗？",
                confirmText = "结束", onDismiss = dismiss, onConfirm = { dismiss(); save(null) },
            )
            PollConfirm.WITHDRAW -> ConfirmDialog(
                "撤票", "确定撤回你在本题的全部投票吗？", confirmText = "确定撤票",
                onDismiss = dismiss, onConfirm = { dismiss(); save(emptyList()) },
            )
            PollConfirm.DISCARD -> ConfirmDialog(
                "放弃修改", "你的选择尚未提交，确定返回吗？", confirmText = "放弃",
                onDismiss = dismiss, onConfirm = onBack,
            )
        }
    }
    confirmArchive?.let { toArchive ->
        ConfirmDialog(
            title = if (toArchive) "归档时间统计" else "恢复时间统计",
            message = if (toArchive) "归档后普通队员将看不到该时间统计，且不能再投票。"
                else "恢复后时间统计重新对全员可见。",
            confirmText = if (toArchive) "归档" else "恢复",
            danger = toArchive,
            onDismiss = { confirmArchive = null },
            onConfirm = { confirmArchive = null; toggleArchive(toArchive) },
        )
    }
    if (confirmDelete) ConfirmDialog(
        title = "删除时间统计",
        message = "确定删除此时间统计吗？删除后无法恢复，所有选项和投票记录将一并删除。",
        confirmText = "删除", danger = true,
        onDismiss = { confirmDelete = false },
        onConfirm = { confirmDelete = false; remove() },
    )
}

// 编辑已有时间统计：先读取详情，再复用同一个编辑器；离线时不允许编辑。
@Composable
internal fun TimePollEditScreen(
    repo: Repo,
    pollId: String,
    onBack: () -> Unit,
    onSaved: (PollDetail) -> Unit,
) {
    var result by remember(pollId) { mutableStateOf<Snapshot<PollDetail>?>(null) }
    var failure by remember(pollId) { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun load() {
        if (loading) return
        loading = true
        failure = null
        scope.launch {
            try {
                result = repo.pollDetail(pollId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = if (e is IOException) "网络不可用，无法加载时间统计" else e.message ?: "加载失败"
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(pollId) { load() }
    val snapshot = result
    when {
        failure != null -> ErrorBox(failure.orEmpty(), retry = ::load)
        snapshot == null -> LoadingBox()
        snapshot.offlineSince != null -> ErrorBox("离线状态下无法编辑，请联网后重试", retry = ::load)
        else -> TimePollEditor(
            submit = { title, options ->
                repo.editPoll(
                    pollId,
                    title,
                    options,
                    PollEditExpected(snapshot.value.title, snapshot.value.options.map { it.id }),
                )
            },
            onBack = onBack,
            onCreated = onSaved,
            initial = snapshot.value,
        )
    }
}

private val pollDay = DateTimeFormatter.ofPattern("uuuu-MM-dd E", Locale.CHINA)

internal fun pollSlotLabel(date: String, time: String?): String =
    LocalDate.parse(date).format(pollDay) + "  " + (time ?: "仅日期")

@Composable
private fun PollChoice(
    option: PollOption, checked: Boolean, writable: Boolean, enabled: Boolean,
    onCheck: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val votes = option.voters.size
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (checked) colors.primaryContainer else colors.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.then(if (writable) Modifier.toggleable(
                checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheck,
            ) else Modifier).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (writable) Checkbox(checked, onCheckedChange = null, enabled = enabled)
                else if (checked) StatusLabel("已投票")
                Text(pollSlotLabel(option.date, option.time), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall)
                Text("$votes 人", style = MaterialTheme.typography.labelLarge)
            }
            PollProgress(votes)
            if (votes > 0) Text(option.voters.joinToString("、") { it.nickname }, style = MaterialTheme.typography.bodySmall)
        }
    }
}
