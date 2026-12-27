package com.yoorme.squadsignup

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.yoorme.squadsignup.core.Repo
import com.yoorme.squadsignup.core.Servers
import com.yoorme.squadsignup.core.SessionStore
import com.yoorme.squadsignup.core.ThemeMode
import com.yoorme.squadsignup.core.ThemeSettings
import com.yoorme.squadsignup.notify.Notifier
import com.yoorme.squadsignup.ui.Root
import com.yoorme.squadsignup.ui.theme.SquadTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class MainActivity : ComponentActivity() {

    // 通知点击的跳转意图（singleTask 下通过 onNewIntent 送达）
    private val pendingOpen = mutableStateOf<String?>(null)
    private val pendingId = mutableStateOf<String?>(null)

    // 主题偏好（读取完成前保持启动画面，避免先默认色再跳动态色的闪烁）
    private val initialTheme = mutableStateOf<ThemeSettings?>(null)
    // 会话首读结果：作为 Root 里 token 状态的初值，避免已登录用户冷启动先闪一下登录页
    private val initialToken = mutableStateOf<String?>(null)
    private val sessionReady = mutableStateOf(false)
    // 已下线站点（如 YFD）升级提示：启动时清掉旧会话并展示一次
    private val retiredNotice = mutableStateOf<String?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifier.createChannels(this)
        requestNotificationPermission()
        readIntent(intent)

        val store = SessionStore(applicationContext)
        val repo = Repo(store)

        splash.setKeepOnScreenCondition { initialTheme.value == null || !sessionReady.value }
        lifecycleScope.launch {
            initialTheme.value = runCatching {
                withTimeout(2000) { store.theme.first() }
            }.getOrDefault(ThemeSettings())

            // 老版本升级：本地 serverId 可能指向已下线站点（如 YFD）。
            // 若不处理，旧 token 会带着新默认站点（MMR）的 baseUrl 发出并 401，
            // 且登录页会因 serverId 不匹配而没有任何战队被选中。
            val storedServer = runCatching {
                withTimeout(2000) { store.serverId.first() }
            }.getOrNull()
            if (storedServer != null && Servers.ALL.none { it.id == storedServer }) {
                runCatching { store.clear() }
                runCatching { store.setServer(Servers.ALL.first().id) }
                retiredNotice.value = "「${Servers.RETIRED[storedServer] ?: "原战队站点"}」站点已下线，请重新选择战队登录"
            } else {
                // currentToken() 同时预热 SessionStore 的 token 内存快照（拦截器同步读取）
                initialToken.value = runCatching {
                    withTimeout(2000) { store.currentToken() }
                }.getOrNull()
            }
            sessionReady.value = true
        }

        setContent {
            val liveTheme by store.theme.collectAsState(initial = null)
            val settings = liveTheme ?: initialTheme.value ?: return@setContent
            // 启动时先使用已保存的颜色，刷新图标不阻塞首帧，也不因新颜色写入而重复请求。
            LaunchedEffect(settings.mode, settings.server) {
                if (settings.mode == ThemeMode.TEAM_ICON) store.iconPalette.refresh()
            }
            SquadTheme(settings = settings) {
                val windowSizeClass = calculateWindowSizeClass(this)
                // 在透明状态栏下方铺满当前主题，登录、转场和页面加载时都不露出启动窗口底色。
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Root(
                        store = store,
                        repo = repo,
                        windowWidth = windowSizeClass.widthSizeClass,
                        initialToken = initialToken.value,
                        retiredNotice = retiredNotice.value,
                        onRetiredNoticeHandled = { retiredNotice.value = null },
                        pendingOpen = pendingOpen.value,
                        pendingId = pendingId.value,
                        onPendingHandled = {
                            pendingOpen.value = null
                            pendingId.value = null
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    // Android 13+ 通知权限需要运行时请求，否则推送到达也不显示
    private fun requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    private fun readIntent(intent: Intent?) {
        val open = intent?.getStringExtra(Notifier.EXTRA_OPEN) ?: return
        pendingOpen.value = open
        pendingId.value = intent.getStringExtra(Notifier.EXTRA_TARGET_ID)
    }
}
