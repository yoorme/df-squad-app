package com.yoorme.squadsignup.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
                    Surface(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowElevation = 6.dp,
                    ) {
                        ShortNavigationBar(
                            containerColor = Color.Transparent,
                            windowInsets = WindowInsets(0, 0, 0, 0),
                        ) {
                            MainTabItems(selectedTab = tab, onSelect = { tab = it })
                        }
                    }
                }
            } else {
                // M3 Expressive 短导航栏（贴底样式）：选中项展开为「图标 + 文字」胶囊；
                // 背景延伸到屏幕底部，内容（含横向）让出导航栏与系统手势指示条区域
                ShortNavigationBar(windowInsets = bottomBarInsets) {
                    MainTabItems(selectedTab = tab, onSelect = { tab = it })
                }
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

// 底部导航的四个页签：悬浮胶囊与贴底短导航栏两种样式共用同一套 item 定义
@Composable
private fun MainTabItems(selectedTab: Int, onSelect: (Int) -> Unit) {
    listOf(
        Triple("赛事", Icons.Default.EmojiEvents, 0),
        Triple("公告", Icons.Default.Campaign, 1),
        Triple("成员", Icons.Default.Groups, 2),
        Triple("我的", Icons.Default.Person, 3),
    ).forEach { (label, icon, index) ->
        val selected = selectedTab == index
        ShortNavigationBarItem(
            selected = selected,
            onClick = { onSelect(index) },
            icon = { Icon(icon, contentDescription = label) },
            label = { Text(label) },
            iconPosition = if (selected) NavigationItemIconPosition.Start
            else NavigationItemIconPosition.Top,
        )
    }
}
