package com.yoorme.squadsignup.ui.events

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yoorme.squadsignup.core.ApiException
import com.yoorme.squadsignup.core.AssignMove
import com.yoorme.squadsignup.core.EventDetail
import com.yoorme.squadsignup.core.Repo
import com.yoorme.squadsignup.core.SquadMember
import com.yoorme.squadsignup.ui.components.ErrorBox
import com.yoorme.squadsignup.ui.components.LoadingBox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// 管理员分队调整：点击队员 → 选择目标分队/替补
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssignScreen(
    repo: Repo,
    eventId: String,
    isAdmin: Boolean,
    onDone: () -> Unit,
) {
    var detail by remember { mutableStateOf<EventDetail?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<SquadMember?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var adding by rememberSaveable(eventId) { mutableStateOf(false) }
    var fetching by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    val busy = fetching || moving
    val scope = rememberCoroutineScope()

    suspend fun refresh() {
        try {
            val snapshot = repo.eventSnapshot(eventId)
            detail = snapshot.value
            error = if (snapshot.offlineSince == null) null else "请联网后重试分队调整"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = (e as? ApiException)?.message ?: "名单刷新失败，请重试"
        }
    }

    fun load() {
        if (!isAdmin || fetching || moving) return
        fetching = true
        message = null
        scope.launch {
            try {
                refresh()
            } finally {
                fetching = false
            }
        }
    }
    LaunchedEffect(eventId, isAdmin) { load() }
    BackHandler { if (!moving) onDone() }

    // 选定目标立即提交。直到新名单加载完成前，不允许同时调队或添加替补。
    fun move(registrationId: String, targetSquadId: String?) {
        if (moving || fetching || adding) return
        moving = true
        message = null
        selected = null
        scope.launch {
            try {
                repo.assign(eventId, listOf(AssignMove(registrationId, targetSquadId)))
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                message = e.message
            } catch (e: Exception) {
                message = "网络错误"
            } finally {
                moving = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("分队调整") },
                navigationIcon = {
                    TextButton(onClick = onDone, enabled = !moving) { Text(if (moving) "保存中…" else "完成") }
                },
            )
        },
    ) { padding ->
        when {
            !isAdmin -> ErrorBox("需要管理员权限", Modifier.padding(padding))
            error != null -> ErrorBox(error ?: "", Modifier.padding(padding), retry = ::load)
            detail == null -> LoadingBox(Modifier.padding(padding))
            else -> {
                val d = detail!!
                val left = deadlineSeconds(d.eventTime, d.status == "UPCOMING")
                LazyColumn(
                    Modifier.padding(padding).fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(d.squads, key = { it.id }) { squad ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    "${squad.index} 队 · ${squad.nature.name}（${squad.members.size}/${squad.capacity}）",
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(6.dp))
                                squad.members.forEach { m ->
                                    TextButton(onClick = { selected = m }, enabled = !busy) {
                                        Text(m.nickname)
                                    }
                                }
                                if (squad.members.isEmpty()) {
                                    Text("空", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    item(key = "subs") {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text("替补（${d.substitutes.size}）", fontWeight = FontWeight.SemiBold)
                                if (left != null && left > 0) {
                                    Button(
                                        onClick = { adding = true },
                                        enabled = !busy && selected == null,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    ) { Text("管理替补池") }
                                }
                                d.substitutes.forEach { m ->
                                    TextButton(onClick = { selected = m }, enabled = !busy) {
                                        Text(m.nickname)
                                    }
                                }
                                if (d.substitutes.isEmpty()) {
                                    Text("空", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    message?.let {
                        item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                }

                if (adding && selected == null) {
                    SubstitutePicker(
                        event = d,
                        loadMembers = repo::substituteCandidates,
                        submit = { repo.addSubstitutes(d.id, it) },
                        remove = { repo.removeSubstitute(d.id, it) },
                        onDismiss = { adding = false },
                        onRefresh = ::load,
                    )
                }

                // 移动对话框
                selected?.let { member ->
                    AlertDialog(
                        onDismissRequest = { selected = null },
                        title = { Text("移动「${member.nickname}」") },
                        text = {
                            Column {
                                d.squads.forEach { squad ->
                                    val isCurrent = squad.members.any { it.registrationId == member.registrationId }
                                    val full = squad.members.size >= squad.capacity
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        TextButton(
                                            onClick = { move(member.registrationId, squad.id) },
                                            enabled = !isCurrent && (!full || isCurrent),
                                        ) {
                                            Text(
                                                "${squad.index} 队 · ${squad.nature.name}" +
                                                    if (isCurrent) "（当前）" else if (full) "（已满）" else "",
                                            )
                                        }
                                    }
                                }
                                if (!member.let { d.substitutes.any { s -> s.registrationId == it.registrationId } }) {
                                    TextButton(onClick = { move(member.registrationId, null) }) {
                                        Text("移入替补")
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { selected = null }) { Text("取消") }
                        },
                    )
                }
            }
        }
    }
}
