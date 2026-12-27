package com.yoorme.squadsignup.ui.events

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yoorme.squadsignup.core.AddSubstitutesResult
import com.yoorme.squadsignup.core.ApiException
import com.yoorme.squadsignup.core.AuthRequiredException
import com.yoorme.squadsignup.core.EventDetail
import com.yoorme.squadsignup.core.MemberProfile
import com.yoorme.squadsignup.core.SquadMember
import com.yoorme.squadsignup.core.TimeFmt
import com.yoorme.squadsignup.core.matchingMembers
import com.yoorme.squadsignup.ui.components.ErrorBox
import com.yoorme.squadsignup.ui.components.LoadingBox
import com.yoorme.squadsignup.ui.components.SearchField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant

internal fun EventDetail.unregistered(members: List<MemberProfile>): List<MemberProfile> {
    val registered = buildSet {
        squads.forEach { squad -> squad.members.forEach { add(it.userId) } }
        substitutes.forEach { add(it.userId) }
    }
    return members.filterNot { it.id in registered }
}

// 全选与取消全选都仅作用于当前搜索结果。
internal fun Set<String>.toggleMembers(ids: Set<String>): Set<String> =
    if (containsAll(ids)) this - ids else this + ids

private fun tagSummary(duties: List<String>, abilities: List<String>): String =
    (duties + abilities).filter { it != "无" }.joinToString(" · ")

@Composable
internal fun SubstitutePicker(
    event: EventDetail,
    loadMembers: suspend () -> List<MemberProfile>,
    submit: suspend (List<String>) -> AddSubstitutesResult,
    remove: suspend (String) -> Unit,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val closed = (deadlineSeconds(event.eventTime, event.status == "UPCOMING") ?: 0L) <= 0
    var members by remember(event.id) { mutableStateOf<List<MemberProfile>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<String?>(null) }
    var removed by remember(event.id) { mutableStateOf(emptySet<String>()) }
    var confirmRemove by remember { mutableStateOf<SquadMember?>(null) }
    var query by rememberSaveable(event.id) { mutableStateOf("") }
    var picked by rememberSaveable(event.id) { mutableStateOf(emptySet<String>()) }
    var review by rememberSaveable(event.id) { mutableStateOf(false) }

    LaunchedEffect(event.id, attempt) {
        loadError = null
        try {
            members = loadMembers()
        } catch (e: CancellationException) {
            throw e
        } catch (_: AuthRequiredException) {
            onDismiss()
        } catch (e: ApiException) {
            if (e.code == 403) {
                Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
                onDismiss()
            } else loadError = e.message
        } catch (_: Exception) {
            loadError = "无法加载成员，请检查网络连接"
        }
    }

    val working = saving || removing != null
    val currentSubs = remember(event.substitutes, removed) {
        event.substitutes.filterNot { it.registrationId in removed }
    }
    val eligible = remember(members, event, currentSubs) {
        val registered = buildSet {
            event.squads.forEach { squad -> squad.members.forEach { add(it.userId) } }
            currentSubs.forEach { add(it.userId) }
        }
        members.orEmpty().filterNot { it.id in registered }
    }
    val selected = remember(eligible, picked) { eligible.filter { it.id in picked } }
    val matches = remember(eligible, query) { eligible.matchingMembers(query) }
    val visible = if (review) selected else matches
    val ids = remember(matches) { matches.mapTo(mutableSetOf()) { it.id } }
    val allPicked = ids.isNotEmpty() && picked.containsAll(ids)

    fun save() {
        if (closed || working || selected.isEmpty()) return
        if (TimeFmt.parse(event.eventTime)?.isAfter(Instant.now()) != true) {
            saveError = "报名已截止，无法增删替补"
            return
        }
        saving = true
        saveError = null
        scope.launch {
            try {
                val result = submit(selected.map { it.id })
                val skipped = if (result.skipped > 0) "，跳过 ${result.skipped} 名已报名或不可用的成员" else ""
                Toast.makeText(context, "已添加 ${result.added} 名替补$skipped", Toast.LENGTH_LONG).show()
                onDismiss()
                onRefresh()
            } catch (e: CancellationException) {
                throw e
            } catch (_: AuthRequiredException) {
                onDismiss()
            } catch (e: ApiException) {
                if (e.code == 403 || e.code == 404 || e.code == 409) {
                    Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
                    onDismiss()
                    if (e.code != 403) onRefresh()
                } else saveError = e.message
            } catch (_: Exception) {
                saveError = "未能确认添加结果，请重试或刷新名单。已报名的成员会自动跳过。"
            } finally {
                saving = false
            }
        }
    }

    fun removeConfirmed(sub: SquadMember) {
        if (closed || saving || removing != null) return
        val name = if (sub.nickname.isNotBlank()) sub.nickname else sub.username
        removing = sub.registrationId
        saveError = null
        scope.launch {
            try {
                remove(sub.registrationId)
                removed = removed + sub.registrationId
                picked = picked - sub.userId
                Toast.makeText(context, "已将 $name 移出替补池", Toast.LENGTH_LONG).show()
                onRefresh()
            } catch (e: CancellationException) {
                throw e
            } catch (_: AuthRequiredException) {
                onDismiss()
            } catch (e: ApiException) {
                if (e.code == 403) {
                    Toast.makeText(context, e.message, Toast.LENGTH_LONG).show()
                    onDismiss()
                } else {
                    saveError = e.message
                    if (e.code == 404 || e.code == 409) onRefresh()
                }
            } catch (_: Exception) {
                saveError = "未能确认移出结果，请重试或刷新名单。"
            } finally {
                removing = null
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!working) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val focus = LocalFocusManager.current
        val scroll = rememberLazyListState()
        Surface(
            modifier = Modifier.safeDrawingPadding().padding(8.dp).widthIn(max = 560.dp)
                .heightIn(max = 720.dp).fillMaxSize(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("管理替补池", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss, enabled = !working) {
                        Icon(Icons.Default.Close, contentDescription = "关闭")
                    }
                }
                when {
                    loadError != null -> ErrorBox(loadError.orEmpty(), Modifier.weight(1f), retry = { attempt++ })
                    members == null -> LoadingBox(Modifier.weight(1f))
                    else -> LazyColumn(modifier = Modifier.weight(1f), state = scroll) {
                        item(key = "event") {
                            Text(event.title, Modifier.padding(bottom = 10.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("当前替补 ${currentSubs.size} 人", Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelLarge)
                                if (currentSubs.isNotEmpty()) Text("移出即取消其本场报名",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (currentSubs.isEmpty()) item(key = "no-subs") {
                            Text("暂无替补", Modifier.padding(vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else items(currentSubs, key = { "sub:${it.registrationId}" }) { sub ->
                            SubstituteRow(sub, enabled = !working && !closed) { confirmRemove = sub }
                        }
                        item(key = "add") {
                            HorizontalDivider(Modifier.padding(vertical = 8.dp))
                            Text("添加成员", style = MaterialTheme.typography.titleSmall)
                            if (!review) {
                                SearchField(query, { if (!working) query = it }, "昵称、能力、职责或干员")
                            }
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val label = if (review) "已选成员" else if (query.isBlank()) "未报名" else "匹配"
                                Text("$label ${visible.size} 人", Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelLarge)
                                if (!review) {
                                    TextButton(
                                        enabled = !working && ids.isNotEmpty(),
                                        onClick = { picked = picked.toggleMembers(ids) },
                                    ) {
                                        Text(if (allPicked) "取消全选" else if (query.isBlank()) "全选" else "全选结果")
                                    }
                                }
                            }
                        }
                        if (visible.isEmpty()) item(key = "empty") {
                            Text(when {
                                review -> "尚未选择成员"
                                eligible.isEmpty() -> "所有可用成员都已报名"
                                else -> "没有匹配的成员"
                            }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(visible, key = { it.id }) { member ->
                            val checked = member.id in picked
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                    .toggleable(checked, enabled = !working, role = Role.Checkbox) {
                                        picked = picked.toggleMembers(setOf(member.id))
                                    }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Checkbox(checked, onCheckedChange = null, enabled = !working)
                                Column(Modifier.weight(1f)) {
                                    Text(member.username, fontWeight = FontWeight.Medium)
                                    val summary = tagSummary(
                                        member.duties.map { it.name },
                                        member.abilities.map { it.name } + member.operators.map { it.name },
                                    )
                                    if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                val error = if (closed) "报名已截止，无法增删替补" else saveError
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = !working && (review || selected.isNotEmpty()),
                        onClick = {
                            focus.clearFocus()
                            review = !review
                            scroll.requestScrollToItem(0)
                        },
                    ) { Text(if (review) "返回选择" else "已选 ${selected.size} 人") }
                    Button(
                        onClick = { focus.clearFocus(); save() },
                        enabled = !working && !closed && selected.isNotEmpty(),
                    ) {
                        Text(if (saving) "添加中…" else if (selected.isEmpty()) "加入替补池"
                            else "加入替补池（${selected.size}）")
                    }
                }
            }
        }
    }

    confirmRemove?.let { sub ->
        val name = if (sub.nickname.isNotBlank()) sub.nickname else sub.username
        AlertDialog(
            onDismissRequest = { if (removing == null) confirmRemove = null },
            title = { Text("移出替补池") },
            text = { Text("确定将 $name 移出替补池吗？将取消其本场报名，截止前可重新报名。") },
            confirmButton = {
                TextButton(enabled = removing == null, onClick = {
                    confirmRemove = null
                    removeConfirmed(sub)
                }) { Text("移出", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }, enabled = removing == null) { Text("取消") }
            },
        )
    }
}

@Composable
private fun SubstituteRow(sub: SquadMember, enabled: Boolean, onRemove: () -> Unit) {
    val name = if (sub.nickname.isNotBlank()) sub.nickname else sub.username
    val summary = tagSummary(sub.duties.map { it.name }, sub.abilities.map { it.name })
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                Text(name.take(1), style = MaterialTheme.typography.labelLarge)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.Medium)
            if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onRemove, enabled = enabled) {
            Icon(Icons.Default.Delete, contentDescription = "将 $name 移出替补池")
        }
    }
}
