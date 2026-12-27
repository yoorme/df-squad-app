package com.yoorme.squadsignup.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yoorme.squadsignup.core.AppIconManager
import com.yoorme.squadsignup.core.DeviceRegisterRequest
import com.yoorme.squadsignup.core.Repo
import com.yoorme.squadsignup.core.SessionStore
import com.yoorme.squadsignup.core.Servers
import com.yoorme.squadsignup.notify.PushManager
import com.yoorme.squadsignup.notify.PollWorker
import com.yoorme.squadsignup.ui.announcements.AnnouncementDetailScreen
import com.yoorme.squadsignup.ui.announcements.AnnouncementEditScreen
import com.yoorme.squadsignup.ui.auth.LoginScreen
import com.yoorme.squadsignup.ui.auth.RegisterScreen
import com.yoorme.squadsignup.ui.admin.AdminInvitationsScreen
import com.yoorme.squadsignup.ui.admin.AdminTagsScreen
import com.yoorme.squadsignup.ui.admin.AdminUsersScreen
import com.yoorme.squadsignup.ui.events.AssignScreen
import com.yoorme.squadsignup.ui.events.EventDetailScreen
import com.yoorme.squadsignup.ui.events.EventEditScreen
import com.yoorme.squadsignup.ui.events.TimePollDetail
import com.yoorme.squadsignup.ui.events.TimePollEditScreen
import com.yoorme.squadsignup.ui.events.TimePollEditor
import com.yoorme.squadsignup.ui.me.AppearanceScreen
import com.yoorme.squadsignup.ui.me.NotificationSettingsScreen
import com.yoorme.squadsignup.ui.members.MemberDetailScreen
import com.yoorme.squadsignup.ui.theme.SquadMotion

// ============ 页面转场：M3 共享轴 X（进入位移 20% + 淡入，退出更短更快） ============

private val pageEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    slideInHorizontally(
        initialOffsetX = { it / 5 },
        animationSpec = tween(SquadMotion.Medium2, easing = SquadMotion.EmphasizedDecelerate),
    ) + fadeIn(tween(SquadMotion.Short4, easing = SquadMotion.StandardDecelerate))
}

private val pageExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    slideOutHorizontally(
        targetOffsetX = { -it / 5 },
        animationSpec = tween(SquadMotion.Short4, easing = SquadMotion.EmphasizedAccelerate),
    ) + fadeOut(tween(SquadMotion.Short4, easing = SquadMotion.StandardAccelerate))
}

private val pagePopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    slideInHorizontally(
        initialOffsetX = { -it / 5 },
        animationSpec = tween(SquadMotion.Medium2, easing = SquadMotion.EmphasizedDecelerate),
    ) + fadeIn(tween(SquadMotion.Short4, easing = SquadMotion.StandardDecelerate))
}

private val pagePopExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    slideOutHorizontally(
        targetOffsetX = { it / 5 },
        animationSpec = tween(SquadMotion.Short4, easing = SquadMotion.EmphasizedAccelerate),
    ) + fadeOut(tween(SquadMotion.Short4, easing = SquadMotion.StandardAccelerate))
}

@Composable
fun Root(
    store: SessionStore,
    repo: Repo,
    windowWidth: WindowWidthSizeClass,
    initialToken: String?,
    retiredNotice: String?,
    onRetiredNoticeHandled: () -> Unit,
    pendingOpen: String?,
    pendingId: String?,
    onPendingHandled: () -> Unit,
) {
    val context = LocalContext.current
    val token by store.token.collectAsState(initial = initialToken)
    val user by store.user.collectAsState(initial = null)
    val serverId by store.serverId.collectAsState(initial = null)
    var showRegister by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }

    // 桌面图标跟随所选战队（mmr/default；yfd 仅为老用户升级兼容保留）
    LaunchedEffect(serverId) {
        AppIconManager.applyForServer(context, serverId)
    }

    // 登录成功后调度轮询 + 上报极光设备绑定
    LaunchedEffect(token) {
        if (token != null) {
            // WorkManager 初始化异常不应拖垮界面；调度失败时后台轮询缺席，但不影响使用
            runCatching { PollWorker.schedule(context) }
            // 等极光 SDK 完成注册（启动初期 registrationId 为空），最长约 60 秒
            repeat(30) {
                val rid = PushManager.registrationId(context)
                if (rid.isNotBlank()) {
                    runCatching {
                        repo.registerDevice(DeviceRegisterRequest(registrationId = rid))
                    }
                    return@LaunchedEffect
                }
                kotlinx.coroutines.delay(2000)
            }
        }
    }

    // 通知点击跳转
    val navController = rememberNavController()
    LaunchedEffect(pendingOpen, pendingId, token) {
        if (token != null && pendingOpen != null && pendingId != null) {
            val route = if (pendingOpen == "event") "event/$pendingId" else "ann/$pendingId"
            navController.navigate(route)
            onPendingHandled()
        }
    }

    // 注册页（不在 NavHost 内）系统返回应回到登录页，否则会直接退出应用
    BackHandler(enabled = token == null && showRegister) { showRegister = false }

    if (token == null) {
        if (showRegister) {
            RegisterScreen(
                store = store,
                repo = repo,
                initialServerId = serverId,
                onRegistered = { _, _, _ -> showRegister = false },
                onBack = { showRegister = false },
            )
        } else {
            LoginScreen(
                store = store,
                repo = repo,
                initialServerId = serverId,
                notice = retiredNotice,
                onLoggedIn = {
                    showRegister = false
                    // 登录成功后清掉一次性提示，避免以后每次退出登录都再次出现
                    onRetiredNoticeHandled()
                },
                onGoRegister = { showRegister = true },
            )
        }
        return
    }

    NavHost(
        navController,
        startDestination = "main",
        enterTransition = pageEnter,
        exitTransition = pageExit,
        popEnterTransition = pagePopEnter,
        popExitTransition = pagePopExit,
    ) {
        composable("main") {
            MainTabs(
                store = store,
                repo = repo,
                navController = navController,
                session = user,
                windowWidth = windowWidth,
                refresh = refresh,
                onRefresh = { refresh++ },
            )
        }
        composable("pollEdit") {
            TimePollEditor(
                submit = repo::createPoll,
                onBack = { navController.popBackStack() },
                onCreated = { poll ->
                    refresh++
                    navController.navigate("poll/${poll.id}") {
                        popUpTo("pollEdit") { inclusive = true }
                    }
                },
            )
        }
        composable("pollEdit/{id}") { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            TimePollEditScreen(
                repo = repo,
                pollId = id,
                onBack = { navController.popBackStack() },
                onSaved = {
                    refresh++
                    navController.popBackStack()
                },
            )
        }
        composable("poll/{id}") { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            TimePollDetail(
                initial = null,
                isAdmin = user?.isAdmin == true,
                load = { repo.pollDetail(id) },
                vote = { repo.votePoll(id, it) },
                close = { repo.closePoll(id) },
                onBack = {
                    refresh++
                    navController.popBackStack()
                },
                archive = { repo.archivePoll(id, it) },
                delete = { repo.deletePoll(id) },
                onEdit = { navController.navigate("pollEdit/$id") },
                onDeleted = {
                    refresh++
                    navController.popBackStack()
                },
                refreshToken = refresh,
            )
        }
        composable("event/{id}") { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            EventDetailScreen(
                repo = repo,
                eventId = id,
                isAdmin = user?.isAdmin == true,
                myUserId = user?.id ?: "",
                serverBase = Servers.byId(serverId).baseUrl,
                onBack = { navController.popBackStack() },
                onDeleted = { navController.popBackStack() },
                onEdit = { navController.navigate("eventEdit/$id") },
                onAssign = { navController.navigate("assign/$id") },
                onChanged = { refresh++ },
            )
        }
        composable("eventEdit/{eventId}") { entry ->
            val eventId = entry.arguments?.getString("eventId")?.takeIf { it != "new" }
            EventEditScreen(
                repo = repo,
                eventId = eventId,
                onDone = { refresh++; navController.popBackStack() },
                onCancel = { navController.popBackStack() },
            )
        }
        composable("assign/{eventId}") { entry ->
            val eventId = entry.arguments?.getString("eventId") ?: return@composable
            AssignScreen(
                repo = repo,
                eventId = eventId,
                isAdmin = user?.isAdmin == true,
                onDone = { refresh++; navController.popBackStack() },
            )
        }
        composable("ann/{id}") { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            AnnouncementDetailScreen(
                repo = repo,
                announcementId = id,
                isAdmin = user?.isAdmin == true,
                myUserId = user?.id,
                server = Servers.byId(serverId),
                onBack = { navController.popBackStack() },
                onEdit = { navController.navigate("annEdit/$id") },
            )
        }
        composable("annEdit/{id}") { entry ->
            val id = entry.arguments?.getString("id")?.takeIf { it != "new" }
            AnnouncementEditScreen(
                repo = repo,
                announcementId = id,
                serverBase = Servers.byId(serverId).baseUrl,
                onDone = { refresh++; navController.popBackStack() },
            )
        }
        composable("member/{id}") { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            MemberDetailScreen(
                repo = repo,
                memberId = id,
                isAdmin = user?.isAdmin == true,
                onBack = { navController.popBackStack() },
            )
        }
        composable("notifSettings") {
            NotificationSettingsScreen(repo = repo, onBack = { navController.popBackStack() })
        }
        composable("adminUsers") {
            AdminUsersScreen(repo = repo, onBack = { navController.popBackStack() })
        }
        composable("adminInvites") {
            AdminInvitationsScreen(repo = repo, onBack = { navController.popBackStack() })
        }
        composable("adminTags") {
            AdminTagsScreen(repo = repo, onBack = { navController.popBackStack() })
        }
        composable("appearance") {
            AppearanceScreen(store = store, onBack = { navController.popBackStack() })
        }
    }
}
