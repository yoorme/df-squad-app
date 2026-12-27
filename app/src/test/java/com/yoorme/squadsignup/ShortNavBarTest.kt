package com.yoorme.squadsignup

import android.content.Context
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.unit.dp
import com.yoorme.squadsignup.ui.MainTabScaffold
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.yoorme.squadsignup.core.Repo
import com.yoorme.squadsignup.core.SessionStore
import com.yoorme.squadsignup.ui.MainTabs
import com.yoorme.squadsignup.ui.theme.SquadTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 底栏回归测试：真实渲染 MainTabs（含 Scaffold / insets / AnimatedContent / 数据层），
 * 断言四种页签都渲染出来且有正宽度 —— 覆盖「底栏只剩赛事一项」的回归。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShortNavBarTest {

    @get:Rule
    val rule = createComposeRule()

    private fun renderMainTabs(floating: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SessionStore(context)
        runBlocking { store.setFloatingBar(floating) }
        rule.setContent {
            SquadTheme {
                val nav = rememberNavController()
                MainTabs(
                    store = store,
                    repo = remember { Repo(store) },
                    navController = nav,
                    session = null,
                    windowWidth = WindowWidthSizeClass.Compact,
                    refresh = 0,
                    onRefresh = {},
                )
            }
        }
        assertItemVisible("赛事")
        assertItemVisible("公告")
        assertItemVisible("成员")
        assertItemVisible("我的")
    }

    @Test
    fun floatingBar_allFourTabsRendered() = renderMainTabs(floating = true)

    @Test
    fun attachedBar_allFourTabsRendered() = renderMainTabs(floating = false)

    private fun checkViewport(floating: Boolean) {
        lateinit var scroll: ScrollState
        rule.setContent {
            SquadTheme {
                MainTabScaffold(0, {}, floating) { _, clearance ->
                    scroll = rememberScrollState()
                    Column(
                        Modifier.fillMaxSize().testTag("viewport")
                            .verticalScroll(scroll)
                            .padding(bottom = clearance),
                    ) {
                        repeat(30) { Text("第 $it 项", Modifier.padding(16.dp)) }
                    }
                }
            }
        }
        val viewport = rule.onNodeWithTag("viewport")
        val bar = rule.onNodeWithText("赛事")
        val edge = viewport.fetchSemanticsNode().boundsInRoot.bottom
        val barTop = bar.fetchSemanticsNode().boundsInRoot.top
        assertTrue(if (floating) edge > barTop else edge <= barTop)
        // 滚到内容尽头时，末项应能完全露出。
        rule.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
        val last = rule.onNodeWithText("第 29 项").fetchSemanticsNode()
        assertTrue(last.boundsInRoot.height > 0 && last.boundsInRoot.bottom <= barTop)
    }

    @Test fun floatingBarOverlaysScrollableContent() = checkViewport(true)

    @Test fun attachedBarReservesItsOwnSpace() = checkViewport(false)

    private fun assertItemVisible(label: String) {
        val node = rule.onNodeWithText(label).fetchSemanticsNode()
        println("[ShortNavBarTest] $label width=${node.size.width} x=${node.positionInRoot.x}")
        assertTrue("$label 应有正宽度", node.size.width > 0)
    }
}
