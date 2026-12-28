@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.yoorme.squadsignup.ui.announcements

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import com.yoorme.squadsignup.ui.components.StatusLabel
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.yoorme.squadsignup.ui.components.ListTabs
import com.yoorme.squadsignup.ui.components.FeedList
import com.yoorme.squadsignup.ui.components.OfflineBanner
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yoorme.squadsignup.SquadApp
import com.yoorme.squadsignup.core.AnnouncementDetail
import com.yoorme.squadsignup.core.AnnouncementSummary
import com.yoorme.squadsignup.core.ApiException
import com.yoorme.squadsignup.core.AuthRequiredException
import com.yoorme.squadsignup.core.FeedPage
import com.yoorme.squadsignup.core.ImagePreparer
import com.yoorme.squadsignup.core.ImageSaver
import com.yoorme.squadsignup.core.PollSummary
import com.yoorme.squadsignup.core.Repo
import com.yoorme.squadsignup.core.Snapshot
import com.yoorme.squadsignup.core.SquadServer
import com.yoorme.squadsignup.core.TimeFmt
import com.yoorme.squadsignup.ui.components.ConfirmDialog
import com.yoorme.squadsignup.ui.components.DelayedProgress
import com.yoorme.squadsignup.ui.components.contentEnter
import com.yoorme.squadsignup.ui.components.ErrorBox
import com.yoorme.squadsignup.ui.components.FullScreenImageViewer
import com.yoorme.squadsignup.ui.components.LabeledTextField
import com.yoorme.squadsignup.ui.components.LoadingBox
import com.yoorme.squadsignup.ui.components.MarkdownText
import com.yoorme.squadsignup.ui.components.extractImageUrls
import com.yoorme.squadsignup.ui.events.PollCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// ============ 公告列表 ============

@Composable
fun AnnouncementsScreen(
    repo: Repo,
    isAdmin: Boolean,
    openAnnouncement: (String) -> Unit,
    createAnnouncement: () -> Unit,
    openPoll: (String) -> Unit,
    createPoll: () -> Unit,
    refreshToken: Int,
    topClearance: Dp,
    bottomClearance: Dp,
) {
    var tab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var onlyPolls by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var pollTab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var offlineList by remember(tab) { mutableStateOf(false) }
    var pollsOffline by remember { mutableStateOf(false) }
    val status = if (tab == 1 && isAdmin) "archived" else "normal"
    val effectivePollTab = if (isAdmin) pollTab else pollTab.coerceAtMost(1)
    val announcementCanCreate = isAdmin && !onlyPolls && tab == 0 && !offlineList
    val pollCanCreate = isAdmin && !pollsOffline && (if (onlyPolls) effectivePollTab == 0 else tab == 0)
    val listBottom = bottomClearance + when {
        announcementCanCreate && pollCanCreate -> 156.dp
        announcementCanCreate || pollCanCreate -> 88.dp
        else -> 16.dp
    }

    Scaffold(
        // 外层已处理状态栏内边距，置 0 避免顶部双重留白
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            PublishActions(
                createAnnouncement = createAnnouncement.takeIf { announcementCanCreate },
                createPoll = createPoll.takeIf { pollCanCreate },
                modifier = Modifier.padding(bottom = bottomClearance),
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            FilterChip(
                modifier = Modifier.padding(
                    start = 16.dp, end = 16.dp, top = topClearance + 8.dp, bottom = 4.dp,
                ),
                selected = onlyPolls,
                onClick = { onlyPolls = !onlyPolls },
                label = { Text("仅显示时间统计") },
                leadingIcon = { Icon(Icons.Default.Poll, null, Modifier.size(18.dp)) },
            )
            if (onlyPolls) {
                if (isAdmin) {
                    ListTabs(pollTab, "进行中", "已结束", "已归档") { pollTab = it }
                } else {
                    ListTabs(pollTab.coerceAtMost(1), "进行中", "已结束") { pollTab = it }
                }
                FeedList<PollSummary>(
                    query = "announcement-polls:$effectivePollTab",
                    refreshToken = refreshToken,
                    top = 0.dp,
                    bottom = listBottom,
                    empty = when (effectivePollTab) {
                        2 -> "暂无已归档的时间统计"
                        1 -> "暂无已结束的时间统计"
                        else -> "暂无进行中的时间统计"
                    },
                    load = { page ->
                        when (effectivePollTab) {
                            2 -> repo.pollPage(false, page, archived = true)
                            1 -> repo.pollPage(true, page)
                            else -> repo.pollPage(false, page)
                        }
                    },
                    onOffline = { pollsOffline = it },
                    id = { it.id },
                ) { poll -> PollCard(poll) { openPoll(poll.id) } }
            } else {
                if (isAdmin) {
                    ListTabs(tab, "公告", "已归档") { tab = it }
                }
                CombinedAnnouncementsPolls(
                    loadAnnouncements = { page -> repo.announcementPage(status, page) },
                    loadPolls = { page -> repo.pollPage(false, page) },
                    status = status,
                    refreshToken = refreshToken,
                    openAnnouncement = openAnnouncement,
                    openPoll = openPoll,
                    top = 0.dp,
                    bottom = listBottom,
                    onAnnouncementsOffline = { offlineList = it },
                    onPollsOffline = { pollsOffline = it },
                )
            }
        }
    }
}

@Composable
internal fun PublishActions(
    createAnnouncement: (() -> Unit)?,
    createPoll: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (createAnnouncement == null && createPoll == null) return
    Column(modifier.width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (createAnnouncement != null) ExtendedFloatingActionButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = createAnnouncement,
            icon = { Icon(Icons.Default.Add, null) },
            text = { Text("发布公告") },
        )
        if (createPoll != null) ExtendedFloatingActionButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = createPoll,
            icon = { Icon(Icons.Default.Add, null) },
            text = { Text("发布时间统计") },
        )
    }
}

// 默认视图把公告与进行中的时间统计放在同一列表：公告在前，时间统计以同样的卡片接在下面。
@Composable
internal fun CombinedAnnouncementsPolls(
    loadAnnouncements: suspend (Int) -> Snapshot<FeedPage<AnnouncementSummary>>,
    loadPolls: suspend (Int) -> Snapshot<FeedPage<PollSummary>>,
    status: String,
    refreshToken: Int,
    openAnnouncement: (String) -> Unit,
    openPoll: (String) -> Unit,
    top: Dp,
    bottom: Dp,
    onAnnouncementsOffline: (Boolean) -> Unit,
    onPollsOffline: (Boolean) -> Unit,
) {
    var annPage by androidx.compose.runtime.saveable.rememberSaveable(status) { mutableIntStateOf(1) }
    var annRetry by remember { mutableIntStateOf(0) }
    var annResult by remember(status, annPage) { mutableStateOf<Snapshot<FeedPage<AnnouncementSummary>>?>(null) }
    var annFailure by remember(status, annPage) { mutableStateOf<String?>(null) }
    LaunchedEffect(status, annPage, refreshToken, annRetry) {
        annFailure = null
        try {
            val snapshot = loadAnnouncements(annPage)
            annResult = snapshot
            onAnnouncementsOffline(snapshot.offlineSince != null)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            onAnnouncementsOffline(true)
            annFailure = if (e is java.io.IOException) "网络不可用，当前页暂无缓存" else e.message ?: "加载失败"
        }
    }

    val showPolls = status != "archived"
    var pollPage by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(1) }
    var pollRetry by remember { mutableIntStateOf(0) }
    var pollResult by remember(showPolls, pollPage) { mutableStateOf<Snapshot<FeedPage<PollSummary>>?>(null) }
    var pollFailure by remember(showPolls, pollPage) { mutableStateOf<String?>(null) }
    LaunchedEffect(showPolls, pollPage, refreshToken, pollRetry) {
        if (!showPolls) return@LaunchedEffect
        pollFailure = null
        try {
            val snapshot = loadPolls(pollPage)
            pollResult = snapshot
            onPollsOffline(snapshot.offlineSince != null)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            onPollsOffline(true)
            pollFailure = if (e is java.io.IOException) "网络不可用，当前页暂无缓存" else e.message ?: "加载失败"
        }
    }

    val annSnap = annResult
    val pollSnap = pollResult
    val annPending = annSnap == null && annFailure == null
    val pollPending = showPolls && pollSnap == null && pollFailure == null
    val annItems = annSnap?.value?.items.orEmpty().takeIf { annFailure == null }.orEmpty()
    val pollItems = pollSnap?.value?.items.orEmpty().takeIf { pollFailure == null }.orEmpty()
    val bothEmpty = !annPending && !pollPending && annFailure == null && pollFailure == null &&
        annItems.isEmpty() && pollItems.isEmpty()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 16.dp, bottom = bottom),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val cachedAt = annSnap?.offlineSince ?: pollSnap?.offlineSince
            if (cachedAt != null) item(key = "offline") { OfflineBanner(cachedAt) { annRetry++; pollRetry++ } }
            if (annFailure != null) item(key = "ann-error") {
                InlineLoadError(annFailure.orEmpty()) { annRetry++ }
            }
            if (bothEmpty) item(key = "empty") {
                Box(Modifier.fillMaxWidth().contentEnter().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (status == "archived") "暂无已归档公告" else "暂无公告",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(annItems, key = { "ann:${it.id}" }) { item ->
                AnnouncementCard(item, { openAnnouncement(item.id) }, Modifier.animateItem())
            }
            if (annSnap?.value?.hasNext == true || annPage > 1) item(key = "ann-pager") {
                FeedPagerRow(annPage, annSnap?.value?.hasNext == true, { annPage-- }, { annPage++ })
            }
            if (pollFailure != null) item(key = "poll-error") {
                InlineLoadError(pollFailure.orEmpty()) { pollRetry++ }
            }
            items(pollItems, key = { "poll:${it.id}" }) { poll ->
                PollCard(poll, Modifier.animateItem()) { openPoll(poll.id) }
            }
            if (showPolls && (pollSnap?.value?.hasNext == true || pollPage > 1)) item(key = "poll-pager") {
                FeedPagerRow(pollPage, pollSnap?.value?.hasNext == true, { pollPage-- }, { pollPage++ })
            }
        }
        // 两个请求共用一条进度线，覆盖在列表上方，不占用列表行或推移已到达的卡片。
        if (annPending || pollPending) DelayedProgress(Modifier.fillMaxWidth())
    }
}

@Composable
private fun InlineLoadError(message: String, retry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = retry) { Text("重试") }
    }
}

@Composable
private fun FeedPagerRow(page: Int, hasNext: Boolean, onPrev: () -> Unit, onNext: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TextButton(onClick = onPrev, enabled = page > 1) { Text("上一页") }
        Text("第 $page 页", style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = onNext, enabled = hasNext) { Text("下一页") }
    }
}

@Composable
internal fun AnnouncementCard(a: AnnouncementSummary, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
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
                color = if (a.isRead) colors.surfaceContainerHighest else colors.primaryContainer,
            ) {
                Icon(if (a.isArchived) Icons.Default.Archive else Icons.Default.Campaign,
                    contentDescription = null, modifier = Modifier.padding(8.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!a.isRead) StatusLabel("未读", highlighted = true)
                    if (a.isArchived) StatusLabel("已归档")
                    Text(TimeFmt.full(a.createdAt), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                    if (a.updatedAt != a.createdAt) Text("已更新", style = MaterialTheme.typography.bodySmall)
                }
                Text(a.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${a.author.nickname.ifBlank { a.author.username }} · ${a.commentCount} 条留言",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

// ============ 公告详情 ============

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnouncementDetailScreen(
    repo: Repo,
    announcementId: String,
    isAdmin: Boolean,
    myUserId: String?,
    server: SquadServer,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
) {
    var offline by remember { mutableStateOf<Long?>(null) }
    var detail by remember { mutableStateOf<AnnouncementDetail?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var commentText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmArchive by remember { mutableStateOf<Boolean?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // ---- 图片：单击进全屏；全屏里的 ⬇ 存单张，「下载全部照片」存全部 ----
    var viewerUrl by remember { mutableStateOf<String?>(null) }
    var pendingSave by remember { mutableStateOf<List<String>>(emptyList()) }
    var downloadingAll by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(0) }

    val doSave: (List<String>) -> Unit = { urls ->
        if (urls.isNotEmpty()) {
            scope.launch {
                if (urls.size > 1) {
                    downloadingAll = true
                    downloadProgress = 0
                }
                val stamp = System.currentTimeMillis()
                var ok = 0
                var lastError: String? = null
                urls.forEachIndexed { index, url ->
                    downloadProgress = index + 1
                    val ext = url.substringAfterLast('.', "").takeIf { it.length in 1..5 } ?: "jpg"
                    val suffix = if (urls.size > 1) "_$index" else ""
                    val result = ImageSaver.save(context, url, "announcement_$stamp$suffix.$ext")
                    if (result.isSuccess) ok++ else lastError = result.exceptionOrNull()?.message
                }
                downloadingAll = false
                val msg = when {
                    urls.size == 1 -> if (ok == 1) "已保存到相册" else lastError ?: "保存失败"
                    ok == urls.size -> "已保存 $ok 张到相册"
                    else -> "已保存 $ok 张，${urls.size - ok} 张失败" + (lastError?.let { "（$it）" } ?: "")
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }
    // Android 9 及以下写公共相册目录需要存储权限（10+ 免权限，不会走到这里）
    val savePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val urls = pendingSave
        pendingSave = emptyList()
        if (granted && urls.isNotEmpty()) doSave(urls)
        else Toast.makeText(context, "未授予存储权限，无法保存", Toast.LENGTH_SHORT).show()
    }

    fun startSave(urls: List<String>) {
        if (urls.isEmpty()) return
        val needsPermission = ImageSaver.needsLegacyPermission() &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pendingSave = urls
            savePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            doSave(urls)
        }
    }

    fun load() {
        scope.launch {
            try {
                val snapshot = repo.announcementSnapshot(announcementId)
                detail = snapshot.value
                offline = snapshot.offlineSince
                error = null
            } catch (e: Exception) {
                error = e.message
            }
        }
    }
    LaunchedEffect(announcementId) { load() }

    fun act(block: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                block()
                load()
            } catch (e: ApiException) {
                message = e.message
            } catch (e: Exception) {
                message = "网络错误"
            } finally {
                busy = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("公告", maxLines = 1) },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        androidx.compose.material3.Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                actions = {
                    if (isAdmin && detail != null && offline == null) {
                        TextButton(onClick = { onEdit(announcementId) }) { Text("编辑") }
                        TextButton(onClick = { confirmArchive = !(detail?.isArchived ?: false) }) {
                            Text(if (detail?.isArchived == true) "恢复" else "归档")
                        }
                        TextButton(onClick = { confirmDelete = true }) {
                            Text("删除", color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
            )
        },
    ) { padding ->
        when {
            error != null -> ErrorBox(error ?: "", Modifier.padding(padding), retry = { load() })
            detail == null -> LoadingBox(Modifier.padding(padding))
            else -> {
                val d = detail!!
                // 「下载全部照片」的来源：images 列表 + 正文引用（去重），拼成绝对地址
                val allImageUrls = remember(d) {
                    val base = server.baseUrl.trimEnd('/')
                    (d.images.sortedBy { it.sortOrder }.map { it.path } + extractImageUrls(d.contentMarkdown))
                        .distinct()
                        .map { if (it.startsWith("/")) base + it else it }
                }
                Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    offline?.let { OfflineBanner(it, ::load) }
                    // 公告内容独立区块
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(d.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${d.author?.nickname ?: "管理员"} · ${TimeFmt.full(d.createdAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (d.isArchived) {
                                Spacer(Modifier.height(4.dp))
                                Text("已归档", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                            }
                            Spacer(Modifier.height(12.dp))
                            MarkdownText(
                                markdown = d.contentMarkdown,
                                baseUrl = server.baseUrl,
                                onImageClick = { viewerUrl = it },
                            )
                            if (allImageUrls.isNotEmpty() && offline == null) {
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = { startSave(allImageUrls) },
                                    enabled = !downloadingAll,
                                ) {
                                    if (downloadingAll) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text("下载中 $downloadProgress/${allImageUrls.size}")
                                    } else {
                                        Icon(
                                            Icons.Default.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("下载全部照片（${allImageUrls.size} 张）")
                                    }
                                }
                            }
                        }
                    }

                    // 评论：不使用卡片，改为聊天气泡
                    Spacer(Modifier.height(16.dp))
                    Text("评论（${d.comments.size}）", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    for (c in d.comments) {
                        CommentBubble(
                            comment = c,
                            isMine = c.isMine || (myUserId != null && c.user.id == myUserId),
                            isAdmin = isAdmin,
                            onDelete = if (offline == null) ({ act { repo.deleteComment(c.id) } }) else null,
                        )
                        Spacer(Modifier.height(6.dp))
                    }

                    // 发表评论
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        enabled = offline == null,
                        value = commentText,
                        onValueChange = { commentText = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("写下你的评论（500 字以内）") },
                        minLines = 2,
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            if (commentText.isBlank()) return@Button
                            act {
                                repo.postComment(announcementId, commentText.trim())
                                commentText = ""
                            }
                        },
                        enabled = offline == null && !busy && commentText.isNotBlank(),
                    ) { Text("发表评论") }

                    message?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    // 全屏图片查看（单击正文图片打开；BackHandler 优先于页面返回）
    viewerUrl?.let { url ->
        FullScreenImageViewer(
            url = url,
            onDismiss = { viewerUrl = null },
            onDownload = { startSave(listOf(url)) },
        )
    }

    confirmArchive?.let { toArchive ->
        ConfirmDialog(
            title = if (toArchive) "归档公告" else "恢复公告",
            message = if (toArchive) "归档后普通队员将看不到该公告。" else "恢复后公告重新对全员可见。",
            onDismiss = { confirmArchive = null },
            onConfirm = {
                confirmArchive = null
                act { repo.archiveAnnouncement(announcementId, toArchive) }
            },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "删除公告",
            message = "确定删除该公告及全部评论吗？",
            confirmText = "删除", danger = true,
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    try {
                        repo.deleteAnnouncement(announcementId)
                        onBack()
                    } catch (e: Exception) {
                        message = e.message
                    }
                }
            },
        )
    }
}

@Composable
private fun CommentBubble(
    comment: com.yoorme.squadsignup.core.Comment,
    isMine: Boolean,
    isAdmin: Boolean,
    onDelete: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(
        topStart = 16.dp,
        topEnd = 16.dp,
        bottomStart = if (isMine) 16.dp else 4.dp,
        bottomEnd = if (isMine) 4.dp else 16.dp,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
    ) {
        Text(
            comment.user.nickname,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 2.dp),
        )
        Surface(
            color = if (isMine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            shape = shape,
            modifier = Modifier.widthIn(max = 340.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(comment.content, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        TimeFmt.full(comment.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (onDelete != null && (isMine || isAdmin)) {
                        Text(
                            "删除",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .padding(start = 10.dp)
                                .clickable(onClick = onDelete),
                        )
                    }
                }
            }
        }
    }
}

// ============ 公告编辑 ============

// 与网站管理端保持一致：最多 20 张；单张 >5MB 由 ImagePreparer 自动压缩
private const val MAX_ANNOUNCEMENT_IMAGES = 20

private fun extOfMime(mime: String): String = when {
    mime.contains("png", true) -> "png"
    mime.contains("gif", true) -> "gif"
    mime.contains("webp", true) -> "webp"
    mime.contains("bmp", true) -> "bmp"
    else -> "jpg"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnouncementEditScreen(
    repo: Repo,
    announcementId: String?,
    serverBase: String,
    onDone: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var images by remember { mutableStateOf<List<String>>(emptyList()) }
    // 本次编辑中已上传、尚未保存的图片：离开页面时清理，避免残留在服务器 tmp 目录
    var sessionUploads by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(announcementId != null) }
    // 编辑已有公告时详情加载失败：不展示空白表单，避免用户误以为内容为空而覆盖原公告
    var loadFailed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // 离开编辑页（保存成功 / 点取消 / 系统返回 / 预测式返回手势）时清理本次未保存的上传：
    // 保存成功分支会先清空 sessionUploads，因此这里只处理「没保存就离开」的 tmp 图。
    // 放在 onDispose 里，系统返回交给 NavHost 的预测式返回预览（不再抢占手势）。
    DisposableEffect(Unit) {
        onDispose {
            val orphans = sessionUploads
            sessionUploads = emptyList()
            if (orphans.isNotEmpty()) {
                SquadApp.appScope.launch {
                    for (p in orphans) runCatching { repo.deleteUpload(p) }
                }
            }
        }
    }

    // 保存进行中屏蔽返回（含预测式手势），避免打断已发出的保存请求
    BackHandler(enabled = saving) { }

    LaunchedEffect(announcementId, reloadKey) {
        if (announcementId != null) {
            try {
                val d = repo.announcementDetail(announcementId)
                title = d.title
                content = d.contentMarkdown
                images = d.images.sortedBy { it.sortOrder }.map { it.path }
                loadFailed = false
            } catch (e: Exception) {
                error = e.message
                loadFailed = true
            } finally {
                loading = false
            }
        }
    }

    // 系统相册/图片选择（Photo Picker，无需存储权限）
    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (images.size + uris.size > MAX_ANNOUNCEMENT_IMAGES) {
            error = "最多 $MAX_ANNOUNCEMENT_IMAGES 张图片"
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            uploading = true; error = null; notice = null
            var uploaded = 0
            for (uri in uris) {
                // ≤5MB 原样上传；>5MB 自动压缩并纠正 EXIF 方向
                val picked = ImagePreparer.prepare(context, uri)
                if (picked.isFailure) {
                    error = picked.exceptionOrNull()?.message ?: "图片读取失败"
                    break
                }
                val (bytes, mime) = picked.getOrThrow()
                try {
                    val path = repo.uploadImage(bytes, "image.${extOfMime(mime)}", mime)
                    images = images + path
                    sessionUploads = sessionUploads + path
                    // 与网站管理端一致：上传后立即插入正文末尾（服务端保存时迁移 tmp→正式并改写路径）
                    content = "$content\n\n![图片]($path)\n"
                    uploaded++
                } catch (_: AuthRequiredException) {
                    // 会话失效：Repo 已清本地会话，界面会自动回登录页
                    uploading = false
                    return@launch
                } catch (e: ApiException) {
                    error = e.message
                    break
                } catch (e: Exception) {
                    error = "上传失败，请检查网络后重试"
                    break
                }
            }
            if (uploaded > 0) notice = "已上传 $uploaded 张图片，保存公告后正式生效"
            uploading = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (announcementId == null) "发布公告" else "编辑公告") },
                navigationIcon = {
                    androidx.compose.material3.IconButton(
                        onClick = { if (!saving) onDone() },
                    ) {
                        androidx.compose.material3.Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "取消",
                            tint = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (loading) {
                LoadingBox()
            } else if (loadFailed) {
                ErrorBox(
                    message = error ?: "加载失败",
                    retry = {
                        loading = true
                        error = null
                        reloadKey++
                    },
                )
            } else {
                LabeledTextField("标题", title, { title = it })
                Column {
                    Text("正文（支持 Markdown）", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("# 标题\n\n正文内容…\n\n- 列表项\n- **加粗** 文本") },
                        minLines = 10,
                    )
                }

                // ---- 图片上传（插入正文 + 随公告保存；服务端负责 tmp→正式迁移与删除清理）----
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (images.size >= MAX_ANNOUNCEMENT_IMAGES) {
                                error = "最多 $MAX_ANNOUNCEMENT_IMAGES 张图片"
                            } else {
                                pickImages.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        },
                        enabled = !uploading && !saving,
                    ) {
                        if (uploading) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("上传中…")
                        } else {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("添加图片")
                        }
                    }
                    Text(
                        "最多 $MAX_ANNOUNCEMENT_IMAGES 张，单张不超过 5MB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (images.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(images, key = { it }) { path ->
                            Box {
                                AsyncImage(
                                    model = serverBase.trimEnd('/') + path + "?thumb=1",
                                    contentDescription = "公告图片",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(96.dp)
                                        .clip(MaterialTheme.shapes.medium),
                                )
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(3.dp)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f))
                                        .clickable {
                                            images = images.filterNot { it == path }
                                            // 与网站端一致：同时移除正文中的引用行（保存时服务端删除不再引用的文件）
                                            content = content.replace(
                                                Regex("\\n*!\\[[^\\]]*\\]\\(${Regex.escape(path)}\\)\\n*"),
                                                "\n",
                                            )
                                            // 本次会话刚上传、还没保存的图：立即删掉服务器上的 tmp 文件
                                            if (path in sessionUploads) {
                                                sessionUploads = sessionUploads - path
                                                SquadApp.appScope.launch {
                                                    runCatching { repo.deleteUpload(path) }
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "移除图片",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                notice?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Button(
                    onClick = {
                        if (title.isBlank() || content.isBlank()) {
                            error = "标题与正文不能为空"; return@Button
                        }
                        saving = true; error = null
                        scope.launch {
                            try {
                                if (announcementId == null) repo.createAnnouncement(title.trim(), content, images)
                                else repo.updateAnnouncement(announcementId, title.trim(), content, images)
                                // 保存成功：服务端已把 tmp 图迁移到正式目录，清空跟踪列表避免 onDispose 误删
                                sessionUploads = emptyList()
                                onDone()
                            } catch (_: AuthRequiredException) {
                                // 会话失效：Repo 已清本地会话，界面会自动回登录页
                            } catch (e: ApiException) {
                                error = e.message
                            } catch (e: Exception) {
                                error = "网络错误，请重试"
                            } finally {
                                saving = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    enabled = !saving && !uploading,
                ) { Text(if (announcementId == null) "发布" else "保存") }
            }
        }
    }
}
