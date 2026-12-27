package com.yoorme.squadsignup

import android.app.Application
import android.content.Context
import android.graphics.Rect
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.window.layout.FoldingFeature
import com.yoorme.squadsignup.core.*
import com.yoorme.squadsignup.notify.NoticeGate
import com.yoorme.squadsignup.ui.AdaptivePanes
import com.yoorme.squadsignup.ui.components.FeedList
import com.yoorme.squadsignup.ui.events.*
import com.yoorme.squadsignup.ui.theme.SquadTheme
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeedFeaturesTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun onlyOneChannelWinsForTheSameNotification() = runBlocking {
        val key = NoticeGate.key("""{"type":"NEW_EVENT","eventId":"42"}""")!!
        assertEquals("NEW_EVENT:42", key)
        assertEquals("NEW_ANNOUNCEMENT:42", NoticeGate.key("""{"type":"NEW_ANNOUNCEMENT","announcementId":"42"}"""))
        assertNull(NoticeGate.key("invalid"))
        NoticeGate.clear(context)
        val results = List(6) { async(Dispatchers.IO) { NoticeGate.claim(context, key, 100) } }.awaitAll()
        assertEquals(1, results.count { it })
        assertTrue(NoticeGate.claim(context, "EVENT_REMINDER:42", 101))
        assertTrue(NoticeGate.claim(context, key, 100 + 48L * 3600000))
    }

    @Test fun arrivingPushBlocksPollingWithoutBlockingItself() {
        val key = "NEW_ANNOUNCEMENT:test"
        NoticeGate.clear(context)
        NoticeGate.arrived(context, key)
        assertFalse(NoticeGate.claim(context, key, polling = true))
        assertTrue(NoticeGate.claim(context, key))
        assertFalse(NoticeGate.claim(context, key))
        assertTrue(NoticeGate.claim(context, "NEW_EVENT:next", polling = true))
        assertFalse(NoticeGate.claim(context, "NEW_EVENT:next"))
    }

    @Test fun cacheIsReadOnlyScopedAndClearedOnLogout() = runBlocking {
        val store = SessionStore(context)
        store.saveLogin("test-token", LoginUser("1","demo","测试","MEMBER"))
        val cache = store.offline
        val scope = store.cacheScope()
        val original = FeedPage(listOf("item"), false)
        val fresh = cache.load(scope, "test") { original }
        assertNull(fresh.offlineSince)
        suspend fun read(scope: String?) = cache.load<FeedPage<String>>(scope, "test") { throw IOException() }
        assertEquals(original, read(scope).value)
        assertNotNull(read(scope).offlineSince)
        assertTrue(runCatching { read("another-user") }.exceptionOrNull() is IOException)
        assertTrue(runCatching {
            cache.load<FeedPage<String>>(scope, "test") { throw ApiException("无权访问", 403) }
        }.exceptionOrNull() is ApiException)
        assertTrue(runCatching { read(scope) }.isFailure)
        cache.load(scope, "test") { original }
        store.clear()
        assertTrue(runCatching { read(scope) }.isFailure)
    }

    @Test fun oldReadCannotRestoreCacheAfterLogout() = runBlocking {
        val cache = OfflineCache(context)
        cache.clear()
        cache.load("session", "poll:stale") {
            cache.clear()
            "old result"
        }
        assertTrue(runCatching {
            cache.load<String>("session", "poll:stale") { throw IOException() }
        }.exceptionOrNull() is IOException)
    }

    @Test fun writeInvalidatesOnlyItsFeedAndDetailForThisAccount() = runBlocking<Unit> {
        val cache = OfflineCache(context)
        cache.clear()
        val keys = listOf("poll:removed", "polls:false:2", "polls:archived:1", "poll:other", "events:ALL:1:null")
        for (key in keys) for (account in listOf("first", "other")) cache.load(account, key) { "ok" }
        cache.invalidate("first", "poll", "removed")
        suspend fun cached(account: String, key: String) = runCatching {
            cache.load<String>(account, key) { throw IOException() }
        }.isSuccess
        for (key in keys.take(3)) assertFalse(key, cached("first", key))
        for (key in keys.drop(3)) assertTrue(key, cached("first", key))
        for (key in keys) assertTrue(key, cached("other", key))
        cache.clear()
    }

    @Test fun legacyAndPagedResponsesHaveIdenticalBoundaries() {
        val list = Json.parseToJsonElement((1..21).toList().toString())
        val paged = Json.parseToJsonElement("""{"items":[21],"hasNext":false}""")
        assertEquals(FeedPage((1..20).toList(), true), parsePage<Int>(list, 1))
        assertEquals(parsePage<Int>(paged, 2), parsePage<Int>(list, 2))
        assertTrue(parsePage<Int>(list, 3).items.isEmpty())
    }

    @Test fun nextAndPreviousPageReplaceCurrentRows() {
        rule.setContent {
            SquadTheme {
                FeedList<String>("history", 0, 0.dp, 8.dp, "空",
                    load = { page -> Snapshot(FeedPage(listOf("场次$page"), page == 1)) },
                    id = { it }) { Text(it) }
            }
        }
        rule.onNodeWithText("下一页").performClick()
        rule.onNodeWithText("场次2").assertExists()
        rule.onNodeWithText("场次1").assertDoesNotExist()
        rule.onNodeWithText("上一页").performClick()
        rule.onNodeWithText("场次1").assertExists()
    }

    @Test fun monthRolloverUsesShanghaiTimeAndCountdownCloses() {
        val event = EventSummary("1","测试","2026-12-31T16:00:00Z","UPCOMING",20,
            nature = EventNature("1","比赛"), createdAt = "2026-12-01T00:00:00Z")
        assertEquals("2027-01-01", event.date().toString())
        assertEquals("报名已截止", deadlineText(0))
        assertEquals("距报名截止 45 秒", deadlineText(45))
        var selected = 0
        rule.setContent { SquadTheme {
            CalendarHeader(YearMonth.of(2027, 1), 0, listOf(event), {}, { selected = it })
        } }
        rule.onNodeWithContentDescription("2027-01-01 有赛事").performClick()
        assertEquals(1, selected)
    }

    @Test fun narrowWindowUsesSinglePane() {
        rule.setContent { AdaptivePanes(null, primary = { Text("列表") }, detail = { Text("详情") }) }
        rule.onNodeWithText("详情").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w1000dp-h600dp-xhdpi")
    fun tabletAvoidsVerticalHinge() {
        val hinge = object : FoldingFeature {
            override val bounds = Rect(970, 0, 1030, 1200)
            override val isSeparating = true
            override val orientation = FoldingFeature.Orientation.VERTICAL
            override val state = FoldingFeature.State.HALF_OPENED
            override val occlusionType = FoldingFeature.OcclusionType.FULL
        }
        rule.setContent {
            AdaptivePanes(hinge,
                primary = { Box(Modifier.fillMaxSize().testTag("left")) },
                detail = { Box(Modifier.fillMaxSize().testTag("right")) })
        }
        assertTrue(rule.onNodeWithTag("left").fetchSemanticsNode().boundsInRoot.right <= 970f)
        assertTrue(rule.onNodeWithTag("right").fetchSemanticsNode().boundsInRoot.left >= 1030f)
    }
}
