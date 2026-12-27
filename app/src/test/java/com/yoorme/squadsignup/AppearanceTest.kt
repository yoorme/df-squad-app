package com.yoorme.squadsignup

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.yoorme.squadsignup.core.IconSync
import com.yoorme.squadsignup.core.SessionStore
import com.yoorme.squadsignup.core.TeamIconPalette
import com.yoorme.squadsignup.core.ThemeMode
import com.yoorme.squadsignup.core.ThemePreset
import com.yoorme.squadsignup.core.ThemeSettings
import com.yoorme.squadsignup.core.decodeIconSeed
import com.yoorme.squadsignup.ui.me.AppearanceScreen
import com.yoorme.squadsignup.ui.theme.SquadTheme
import com.yoorme.squadsignup.ui.theme.themeColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppearanceTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun allPresetsHaveDistinctDayAndNightColors() {
        for (dark in listOf(false, true)) {
            val colors = ThemePreset.entries.map { themeColors(it.seed, dark).primary }
            assertEquals(6, colors.toSet().size)
        }
    }

    @Test fun presetSurvivesModeChangesLogoutAndNewStore() = runBlocking {
        val store = SessionStore(context)
        store.selectPreset(ThemePreset.ROSE)
        store.setThemeMode(ThemeMode.DYNAMIC)
        store.clear()
        val restored = SessionStore(context)
        assertEquals(ThemeMode.DYNAMIC, restored.theme.first().mode)
        restored.setThemeMode(ThemeMode.DEFAULT)
        assertEquals(ThemePreset.ROSE, restored.theme.first().preset)
    }

    @Test fun teamColorWorksOfflineAndKeepsLastSuccessfulSeed() = runBlocking {
        val store = SessionStore(context)
        store.setThemeMode(ThemeMode.TEAM_ICON)
        val offline = TeamIconPalette(context, store) { throw IOException("offline") }
        offline.refresh()
        assertEquals(IconSync.UNAVAILABLE, offline.sync.value)
        assertNotNull(store.theme.first().teamSeed)
        val seed = 0xff008050.toInt()
        TeamIconPalette(context, store) { seed }.refresh()
        offline.refresh()
        assertEquals(seed, SessionStore(context).theme.first().teamSeed)
    }

    @Test fun emptyAndMalformedIconsAreIgnored() {
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        bitmap.recycle()
        assertNull(decodeIconSeed(stream.toByteArray()))
        assertNull(decodeIconSeed(byteArrayOf(1, 2, 3)))
    }

    @Test fun switchingModesRestoresTheSelectedSwatch() {
        val store = SessionStore(context)
        runBlocking { store.selectPreset(ThemePreset.CLASSIC) }
        rule.setContent {
            val settings by store.theme.collectAsState(ThemeSettings())
            SquadTheme(settings) { AppearanceScreen(store) {} }
        }
        fun select(label: String) {
            rule.waitUntil(5000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(label).performClick()
            rule.waitUntil(5000) {
                rule.onAllNodes(hasText(label) and isSelected()).fetchSemanticsNodes().isNotEmpty()
            }
        }
        select("暮光紫")
        select("动态取色")
        select("战队图标取色")
        select("默认方案")
        rule.onNodeWithText("暮光紫").assertIsSelected()
    }
}
