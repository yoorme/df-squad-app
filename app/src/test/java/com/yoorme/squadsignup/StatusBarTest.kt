package com.yoorme.squadsignup

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.yoorme.squadsignup.ui.StatusBarFrame
import com.yoorme.squadsignup.ui.components.ImageViewerStatusIcons
import com.yoorme.squadsignup.ui.theme.SquadTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StatusBarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun fixedHeaderReservesInsetExactlyOnceAndFollowsRotation() {
        val inset = mutableStateOf(42.dp)
        rule.setContent {
            StatusBarFrame(inset.value, scrollBehind = false) { contentInset ->
                Box(Modifier.padding(top = contentInset).testTag("header").fillMaxWidth().height(48.dp))
            }
        }
        val header = rule.onNodeWithTag("header")
        assertEquals(with(rule.density) { 42.dp.toPx() }, header.fetchSemanticsNode().boundsInRoot.top, 1f)
        rule.runOnIdle { inset.value = 0.dp }
        assertEquals(0f, header.fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test fun scrollableContentFadesBehindStatusIcons() {
        lateinit var scroll: ScrollState
        rule.setContent {
            SquadTheme(darkTheme = false) {
                scroll = rememberScrollState()
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    StatusBarFrame(32.dp, scrollBehind = true) { contentInset ->
                        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = contentInset)) {
                            Box(Modifier.testTag("first").fillMaxWidth().height(1200.dp).background(Color.Black))
                        }
                    }
                }
            }
        }
        val first = rule.onNodeWithTag("first")
        assertEquals(with(rule.density) { 32.dp.toPx() }, first.fetchSemanticsNode().boundsInRoot.top, 1f)
        rule.runOnIdle { runBlocking { scroll.scrollTo(200) } }
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        assertTrue(pixels[40, 20].red > 0.8f)
        assertTrue(pixels[40, 120].red < 0.1f)
    }

    @Test fun imageViewerRestoresStatusIconsOnExit() {
        val visible = mutableStateOf(false)
        val window = rule.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        rule.setContent { if (visible.value) ImageViewerStatusIcons() }
        rule.runOnIdle {
            controller.isAppearanceLightStatusBars = true
            visible.value = true
        }
        rule.runOnIdle {
            assertFalse(controller.isAppearanceLightStatusBars)
            visible.value = false
        }
        rule.runOnIdle { assertTrue(controller.isAppearanceLightStatusBars) }
    }
}
