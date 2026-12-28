package com.yoorme.squadsignup.ui.members

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import com.yoorme.squadsignup.ui.components.ProfileTags
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yoorme.squadsignup.core.AdminUser
import com.yoorme.squadsignup.core.ApiException
import com.yoorme.squadsignup.core.MemberProfile
import com.yoorme.squadsignup.core.matchingMembers
import com.yoorme.squadsignup.core.Repo
import com.yoorme.squadsignup.core.TimeFmt
import com.yoorme.squadsignup.ui.components.ConfirmDialog
import com.yoorme.squadsignup.ui.components.ContentState
import com.yoorme.squadsignup.ui.components.ContentStateTransition
import com.yoorme.squadsignup.ui.components.EmptyBox
import com.yoorme.squadsignup.ui.components.ErrorBox
import com.yoorme.squadsignup.ui.components.LoadingBox
import com.yoorme.squadsignup.ui.components.SearchField
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

// 中文昵称按拼音排序（Collator 对 zh 即拼音序，API 全版本可用）
private val NAME_COLLATOR = Collator.getInstance(Locale.CHINA)

@Composable
fun MembersScreen(repo: Repo, bottomClearance: Dp, openMember: (String) -> Unit) {
    var members by remember { mutableStateOf<List<MemberProfile>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun load() {
        scope.launch {
            try {
                // 按昵称排序（Collator 对中文即拼音序）
                members = repo.members().sortedWith { a, b -> NAME_COLLATOR.compare(a.nickname, b.nickname) }
                error = null
            } catch (e: Exception) {
                error = e.message
            }
        }
    }
    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize()) {
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "搜索昵称、职责、能力或擅长干员",
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        val source = members
        // 仅在成员列表或查询变化时重新过滤（拼音转换较重，避免其它状态变化引起重复计算）
        val filtered = remember(source, query) {
            source?.matchingMembers(query)
        }
        ContentStateTransition(
            state = when {
                error != null -> ContentState.ERROR
                source == null -> ContentState.LOADING
                filtered.isNullOrEmpty() -> ContentState.EMPTY
                else -> ContentState.CONTENT
            },
            modifier = Modifier.fillMaxSize(),
        ) { state ->
            when (state) {
                ContentState.ERROR -> ErrorBox(error ?: "", retry = { load() })
                ContentState.LOADING -> LoadingBox()
                ContentState.EMPTY -> EmptyBox(if (query.isBlank()) "暂无队员" else "未找到匹配的队员")
                ContentState.CONTENT -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val list = filtered.orEmpty()
                    val columns = if (maxWidth >= 620.dp && list.size > 1) 2 else 1
                    val size = (list.size + columns - 1) / columns
                    Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // 宽屏按列从上到下阅读，每一列独立滚动，卡片按实际标签数量决定高度。
                        repeat(columns) { index ->
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(top = 8.dp, bottom = bottomClearance + 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(list.drop(index * size).take(size), key = { it.id }) { member ->
                                    MemberCard(member, Modifier.fillMaxWidth().animateItem()) { openMember(member.id) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MemberCard(member: MemberProfile, modifier: Modifier, open: () -> Unit) {
    Card(onClick = open, modifier = modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(member.username, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            val role = if (member.role == "ADMIN") "管理员" else "队员"
            Text("$role · ${TimeFmt.full(member.createdAt).take(10)} 加入",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MemberAttribute("职责", member.duties.map { it.name })
            MemberAttribute("能力", member.abilities.map { it.name })
            MemberAttribute("擅长干员", member.operators.map { it.name })
        }
    }
}

@Composable
private fun MemberAttribute(label: String, values: List<String>) {
    val tags = values.filter { it.isNotBlank() && it != "无" }
    if (tags.isEmpty()) return
    val style = MaterialTheme.typography.labelMedium
    val labelWidth = with(LocalDensity.current) { style.fontSize.toDp() * 4.5f }
    // 两列使用相同的行高和上下内边距，换行时标题仍对准第一行。
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.width(labelWidth).padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = style)
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tags.forEach { tag ->
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(tag, Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = style)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberDetailScreen(
    repo: Repo,
    memberId: String,
    isAdmin: Boolean,
    onBack: () -> Unit,
) {
    var member by remember { mutableStateOf<MemberProfile?>(null) }
    var adminInfo by remember { mutableStateOf<AdminUser?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var resetOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun load() {
        scope.launch {
            try {
                member = repo.member(memberId)
                adminInfo = if (isAdmin) repo.adminUsers().find { it.id == memberId } else null
                error = null
            } catch (e: Exception) {
                error = e.message
            }
        }
    }
    LaunchedEffect(memberId, isAdmin) { load() }

    fun act(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                load()
            } catch (e: ApiException) {
                message = e.message
            } catch (e: Exception) {
                message = "网络错误"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("队员信息") },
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
        when {
            error != null -> ErrorBox(error ?: "", Modifier.padding(padding), retry = { load() })
            member == null -> LoadingBox(Modifier.padding(padding))
            else -> {
                val m = member!!
                Column(
                    Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                ) {
                    Text(m.nickname, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        m.username,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${if (m.role == "ADMIN") "管理员" else "队员"} · 加入于 ${TimeFmt.full(m.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))

                    TagSection("职责", m.duties.map { it.name })
                    TagSection("能力", m.abilities.map { it.name })
                    TagSection("擅长干员", m.operators.map { it.name })

                    if (isAdmin) {
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "管理员操作",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                act { repo.patchUser(m.id, if (m.role == "ADMIN") "MEMBER" else "ADMIN", null) }
                            }) { Text(if (m.role == "ADMIN") "设为队员" else "设为管理员") }
                            if (adminInfo != null) {
                                OutlinedButton(onClick = {
                                    act { repo.patchUser(m.id, null, !(adminInfo?.disabled ?: false)) }
                                }) { Text(if (adminInfo?.disabled == true) "启用" else "禁用") }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { resetOpen = true }) { Text("重置密码") }
                            OutlinedButton(onClick = { deleteOpen = true }) {
                                Text("删除账号", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        message?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    if (resetOpen) {
        var pwd by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { resetOpen = false },
            title = { Text("重置「${member?.nickname ?: ""}」的密码") },
            text = {
                OutlinedTextField(
                    value = pwd,
                    onValueChange = { pwd = it },
                    label = { Text("新密码（至少 6 位）") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pwd.length >= 6) {
                        resetOpen = false
                        act { repo.resetPassword(memberId, pwd) }
                    }
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { resetOpen = false }) { Text("取消") } },
        )
    }

    if (deleteOpen) {
        ConfirmDialog(
            title = "删除账号",
            message = "确定删除「${member?.nickname ?: ""}」吗？其报名记录将被清除，发布的公告/赛事/邀请码将转交给当前管理员。",
            confirmText = "删除",
            danger = true,
            onDismiss = { deleteOpen = false },
            onConfirm = {
                deleteOpen = false
                scope.launch {
                    try {
                        repo.deleteUser(memberId)
                        onBack()
                    } catch (e: ApiException) {
                        message = e.message
                    } catch (e: Exception) {
                        message = "网络错误"
                    }
                }
            },
        )
    }
}

@Composable
private fun TagSection(title: String, values: List<String>) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            ProfileTags(values)
        }
    }
}
