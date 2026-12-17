package com.yoorme.squadsignup.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.yoorme.squadsignup.core.Repo
import com.yoorme.squadsignup.core.Servers
import com.yoorme.squadsignup.core.SessionStore
import com.yoorme.squadsignup.core.SessionUser
import com.yoorme.squadsignup.notify.PollWorker
import com.yoorme.squadsignup.notify.PushManager
import com.yoorme.squadsignup.ui.announcements.AnnouncementsScreen
import com.yoorme.squadsignup.ui.events.EventDetailContent
import com.yoorme.squadsignup.ui.events.EventsScreen
import com.yoorme.squadsignup.ui.me.MeScreen
import com.yoorme.squadsignup.ui.members.MembersScreen
import com.yoorme.squadsignup.ui.theme.SquadMotion
import kotlinx.coroutines.launch

// 底部四页签主界面：底栏（悬浮胶囊/贴底，避让系统手势指示条）+ 标签页切换动画 + 各列表页
@Composable
internal fun MainTabs(
    store: SessionStore,
    repo: Repo,
    navController: NavHostController,
    session: SessionUser?,
    windowWidth: WindowWidthSizeClass,
    refresh: Int,
    onRefresh: () -> Unit,
) {
    val serverId by store.serverId.collectAsState(initial = null)
    val server = Servers.byId(serverId)
    // 记住所在标签页：从详情页返回后仍停在原位置（如：成员 → 队员详情 → 返回 = 成员）
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val floatingBar by store.floatingBar.collectAsState(initial = true)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // 底部系统 inset：导航栏 ∪ 强制系统手势区（全面屏手势的系统指示条所在区域）。
    // 手势导航下部分机型 navigationBars 不含指示条高度、只有 mandatorySystemGestures 有值；
    // 取并集确保底栏（悬浮胶囊与贴底样式）都不压到系统手势指示条、不占用其手势区。
    val bottomBarInsets = WindowInsets.navigationBars.union(
        WindowInsets.mandatorySystemGestures.only(WindowInsetsSides.Bottom)
    )

    Scaffold(
        bottomBar = {
            if (floatingBar) {
                // M3 Expressive 悬浮胶囊底栏：圆角 + 阴影，四周留白并避开系统手势指示条；
                // Scaffold 仍按该槽位高度给页面内容预留底部内边距（内容让位）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(bottomBarInsets)
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SquadNavBar(
                        selectedTab = tab,
                        onSelect = { tab = it },
                        floating = true,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                    )
                }
            } else {
                // 贴底样式：背景延伸到屏幕底部，内容让出导航栏与系统手势指示条区域
                SquadNavBar(
                    selectedTab = tab,
                    onSelect = { tab = it },
                    floating = false,
                    contentInsets = bottomBarInsets,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) { padding ->
        // M3 fade-through：旧页 90ms 淡出，新页自 92% 放大淡入
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                (fadeIn(tween(210, easing = SquadMotion.EmphasizedDecelerate)) +
                    scaleIn(
                        initialScale = 0.92f,
                        animationSpec = tween(210, easing = SquadMotion.EmphasizedDecelerate),
                    )).togetherWith(fadeOut(tween(90, easing = SquadMotion.StandardAccelerate)))
            },
            label = "mainTab",
        ) { currentTab ->
        when (currentTab) {
            0 -> if (windowWidth >= WindowWidthSizeClass.Medium) {
                // 平板/横屏：列表 + 详情双栏
                var selectedEvent by rememberSaveable { mutableStateOf<String?>(null) }
                Row(Modifier.padding(padding).fillMaxSize()) {
                    Column(Modifier.weight(0.42f)) {
                        EventsScreen(
                            repo = repo,
                            isAdmin = session?.isAdmin == true,
                            openEvent = { selectedEvent = it },
                            createEvent = { navController.navigate("eventEdit/new") },
                            refreshToken = refresh,
                        )
                    }
                    Column(Modifier.weight(0.58f)) {
                        selectedEvent?.let { id ->
                            EventDetailContent(
                                repo = repo,
                                eventId = id,
                                isAdmin = session?.isAdmin == true,
                                myUserId = session?.id ?: "",
                                serverBase = server.baseUrl,
                                onBack = null,
                                onDeleted = { selectedEvent = null },
                                onEdit = { navController.navigate("eventEdit/$id") },
                                onAssign = { navController.navigate("assign/$id") },
                                onChanged = onRefresh,
                            )
                        }
                    }
                }
            } else {
                Box(Modifier.padding(padding)) {
                    EventsScreen(
                        repo = repo,
                        isAdmin = session?.isAdmin == true,
                        openEvent = { navController.navigate("event/$it") },
                        createEvent = { navController.navigate("eventEdit/new") },
                        refreshToken = refresh,
                    )
                }
            }
            1 -> Box(Modifier.padding(padding)) {
                AnnouncementsScreen(
                    repo = repo,
                    isAdmin = session?.isAdmin == true,
                    openAnnouncement = { navController.navigate("ann/$it") },
                    createAnnouncement = { navController.navigate("annEdit/new") },
                    refreshToken = refresh,
                )
            }
            2 -> Box(Modifier.padding(padding)) {
                MembersScreen(repo = repo, openMember = { navController.navigate("member/$it") })
            }
            3 -> Box(Modifier.padding(padding)) {
                MeScreen(
                    repo = repo,
                    store = store,
                    session = session,
                    onOpenNotificationSettings = { navController.navigate("notifSettings") },
                    onOpenAppearance = { navController.navigate("appearance") },
                    onOpenUsers = { navController.navigate("adminUsers") },
                    onOpenInvitations = { navController.navigate("adminInvites") },
                    onOpenTags = { navController.navigate("adminTags") },
                    onSwitchServer = {
                        scope.launch {
                            // 切换战队即退出当前登录（不同站点账号体系独立）
                            // 先向旧站点解绑推送设备（此时 store 仍指向旧站点/旧 token），
                            // 否则旧战队账号的推送会继续发到本机
                            runCatching {
                                repo.unregisterDevice(PushManager.registrationId(context))
                            }
                            // DataStore 写失败不应崩溃，最多这次没清干净
                            runCatching { store.clear() }
                        }
                    },
                    onLogout = {
                        scope.launch {
                            // 先解绑推送设备，再清除本地会话
                            runCatching {
                                repo.unregisterDevice(PushManager.registrationId(context))
                            }
                            runCatching { store.clear() }
                        }
                    },
                    refreshToken = refresh,
                )
            }
        }
        }
    }
}

/**
 * 底部导航栏（悬浮胶囊 / 贴底两种形态共用）。
 * 用普通 Row + 等分 weight 自绘 M3 Expressive 短导航栏外观（选中项为「图标 + 文字」胶囊），
 * 不依赖 material3 ShortNavigationBar 的自定义测量策略。
 */
@Composable
private fun SquadNavBar(
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    floating: Boolean,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
) {
    Surface(
        modifier = modifier,
        shape = if (floating) CircleShape else RectangleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = if (floating) 6.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(contentInsets)
                .height(64.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SquadNavItem("赛事", Icons.Default.EmojiEvents, 0, selectedTab, onSelect, Modifier.weight(1f))
            SquadNavItem("公告", Icons.Default.Campaign, 1, selectedTab, onSelect, Modifier.weight(1f))
            SquadNavItem("成员", Icons.Default.Groups, 2, selectedTab, onSelect, Modifier.weight(1f))
            SquadNavItem("我的", Icons.Default.Person, 3, selectedTab, onSelect, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SquadNavItem(
    label: String,
    icon: ImageVector,
    index: Int,
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = selectedTab == index
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .selectable(
                selected = selected,
                onClick = { onSelect(index) },
                role = Role.Tab,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            // 选中：胶囊指示器内「图标 + 文字」（M3 Expressive 短导航栏选中形态）
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        } else {
            // 未选中：图标在上、文字在下
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
