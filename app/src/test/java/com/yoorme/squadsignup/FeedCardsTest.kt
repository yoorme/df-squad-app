package com.yoorme.squadsignup

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yoorme.squadsignup.core.AnnouncementAuthor
import com.yoorme.squadsignup.core.AnnouncementSummary
import com.yoorme.squadsignup.core.Ability
import com.yoorme.squadsignup.core.Duty
import com.yoorme.squadsignup.core.MemberProfile
import com.yoorme.squadsignup.core.Operator
import com.yoorme.squadsignup.ui.announcements.PublishActions
import com.yoorme.squadsignup.ui.members.MemberCard
import com.yoorme.squadsignup.core.EventNature
import com.yoorme.squadsignup.core.EventSummary
import com.yoorme.squadsignup.core.MyRegistration
import com.yoorme.squadsignup.ui.announcements.AnnouncementCard
import com.yoorme.squadsignup.ui.announcements.CombinedAnnouncementsPolls
import com.yoorme.squadsignup.core.FeedPage
import com.yoorme.squadsignup.core.PollSummary
import com.yoorme.squadsignup.core.Snapshot
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CompletableDeferred
import com.yoorme.squadsignup.ui.events.EventCard
import com.yoorme.squadsignup.ui.events.CalendarHeader
import com.yoorme.squadsignup.ui.components.ListTabs
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import java.time.YearMonth
import com.yoorme.squadsignup.ui.components.ProfileTags
import com.yoorme.squadsignup.ui.me.ProfileField
import com.yoorme.squadsignup.ui.theme.SquadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeedCardsTest {
    @get:Rule val rule = createComposeRule()
    private val time = "2026-12-31T12:00:00Z"
    private val event = EventSummary(
        id = "1", title = "测试赛事", eventTime = time, createdAt = time, status = "UPCOMING",
        nature = EventNature("1", "训练赛"), requiredCount = 8, totalRegistered = 5,
        myRegistration = MyRegistration(isSubstitute = true), totalSubstitutes = 1,
    )

    @Test fun memberLabelsAlignWithFirstTagEvenWhenAbilitiesWrap() {
        val member = MemberProfile("1", "MMR", "队员", "MEMBER", time,
            duties = listOf(Duty("1", "队长")),
            abilities = listOf(Ability("1", "正面", "INFANTRY"), Ability("2", "机动", "INFANTRY"),
                Ability("3", "反载", "INFANTRY"), Ability("4", "绕后", "INFANTRY"),
                Ability("5", "载具驾驶与支援", "VEHICLE")),
            operators = listOf(Operator("1", "深蓝")))
        rule.setContent { SquadTheme { MemberCard(member, Modifier) {} } }
        fun bounds(text: String) = rule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
        for ((label, tag) in listOf("职责" to "队长", "能力" to "正面", "擅长干员" to "深蓝")) {
            assertEquals(bounds(label).top + bounds(label).bottom, bounds(tag).top + bounds(tag).bottom)
            assertEquals(bounds("正面").left, bounds(tag).left)
        }
        assertTrue(bounds("载具驾驶与支援").top > bounds("正面").top)
        rule.onNodeWithText("步兵").assertDoesNotExist()
        rule.onNodeWithText("载具").assertDoesNotExist()
    }

    @Test fun publishPollIsBelowAnnouncementAndUsesItsOwnAction() {
        var action = ""
        rule.setContent { SquadTheme {
            PublishActions({ action = "announcement" }, { action = "poll" })
        } }
        fun actionButton(text: String) = rule.onNode(
            hasClickAction() and hasAnyDescendant(hasText(text)), useUnmergedTree = true,
        )
        val announcement = actionButton("发布公告")
        val poll = actionButton("发布时间统计")
        val top = announcement.getUnclippedBoundsInRoot()
        val bottom = poll.getUnclippedBoundsInRoot()
        assertTrue(top.bottom < bottom.top)
        assertEquals(top.right, bottom.right)
        assertEquals(top.left, bottom.left)
        announcement.performClick()
        rule.runOnIdle { assertEquals("announcement", action) }
        poll.performClick()
        rule.runOnIdle { assertEquals("poll", action) }
    }

    @Test fun mixedListOnlyShowsOneDelayedProgressAndNeverAnEarlyEmptyState() {
        val announcements = CompletableDeferred<Unit>()
        val polls = CompletableDeferred<Unit>()
        val progress = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        rule.mainClock.autoAdvance = false
        rule.setContent { SquadTheme {
            CombinedAnnouncementsPolls(
                status = "normal", refreshToken = 0,
                loadAnnouncements = { announcements.await(); Snapshot(FeedPage(emptyList())) },
                loadPolls = { polls.await(); Snapshot(FeedPage(emptyList())) },
                openAnnouncement = {}, openPoll = {}, top = 0.dp, bottom = 0.dp,
                onAnnouncementsOffline = {}, onPollsOffline = {},
            )
        } }
        rule.mainClock.advanceTimeBy(160)
        rule.onAllNodes(progress).assertCountEquals(0)
        announcements.complete(Unit)
        rule.mainClock.advanceTimeBy(64)
        rule.onAllNodes(progress).assertCountEquals(0)
        rule.onNodeWithText("暂无公告").assertDoesNotExist()
        rule.mainClock.advanceTimeBy(320)
        rule.onAllNodes(progress).assertCountEquals(1)
        polls.complete(Unit)
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText("暂无公告").assertIsDisplayed()
        rule.onAllNodes(progress).assertCountEquals(0)
    }

    @Test fun archivedAnnouncementsExcludeActivePolls() {
        rule.setContent { SquadTheme {
            CombinedAnnouncementsPolls(
                status = "archived", refreshToken = 0,
                loadAnnouncements = { Snapshot(FeedPage(emptyList())) },
                loadPolls = { Snapshot(FeedPage(listOf(PollSummary("poll", "训练统计", time, null, "队长", 0, 1, false)))) },
                openAnnouncement = {}, openPoll = {}, top = 0.dp, bottom = 0.dp,
                onAnnouncementsOffline = {}, onPollsOffline = {},
            )
        } }
        rule.onNodeWithText("暂无已归档公告").assertIsDisplayed()
        rule.onNodeWithText("训练统计").assertDoesNotExist()
    }

    @Test fun slowPollListDoesNotBlockAnnouncements() {
        val item = AnnouncementSummary("1", "队内公告", AnnouncementAuthor(username = "队长", nickname = ""), time, time)
        rule.setContent { SquadTheme {
            CombinedAnnouncementsPolls(
                status = "normal", refreshToken = 0,
                loadAnnouncements = { Snapshot(FeedPage(listOf(item))) },
                loadPolls = { awaitCancellation() },
                openAnnouncement = {}, openPoll = {}, top = 0.dp, bottom = 0.dp,
                onAnnouncementsOffline = {}, onPollsOffline = {},
            )
        } }
        rule.onNodeWithText("队内公告").assertIsDisplayed()
        rule.onNodeWithText("暂无公告").assertDoesNotExist()
    }

    @Test fun phoneCanOpenBothFullListAndCalendar() {
        var tab = 0
        rule.setContent { SquadTheme { ListTabs(0, "即将进行", "已结束", "全部", "日历") { tab = it } } }
        rule.onNodeWithText("全部").assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(2, tab) }
        rule.onNodeWithText("日历").assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(3, tab) }
    }

    @Test fun monthLabelClearsTheDayWithoutJumpingToToday() {
        var day = 30
        rule.setContent { SquadTheme {
            CalendarHeader(YearMonth.of(2026, 12), 30, listOf(event),
                onMonth = { error("应保留当前月份") }, onDay = { day = it })
        } }
        rule.onNodeWithText("2026 年 12 月").performClick()
        rule.runOnIdle { assertEquals(0, day) }
        rule.onNodeWithContentDescription("2026-12-31 有赛事").performClick()
        rule.runOnIdle { assertEquals(31, day) }
    }

    @Test fun statusLabelsDoNotStealCardClicks() {
        var clicks = 0
        rule.setContent { SquadTheme { EventCard(event, { clicks++ }) } }
        rule.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        rule.onNodeWithText("未读").assertExists()
        rule.onNodeWithText("还差", substring = true).assertDoesNotExist()
        rule.onNodeWithText("报名 5/8").assertExists()
        rule.onNodeWithText("替补 1").assertExists()
        rule.onNodeWithText("替补中").performClick()
        rule.runOnIdle { assertEquals(1, clicks) }
    }

    @Test fun fullRosterKeepsReserveCountWithoutExtraPrompt() {
        rule.setContent { SquadTheme { EventCard(event.copy(requiredCount = 20, totalRegistered = 20, totalSubstitutes = 9), {}) } }
        rule.onNodeWithText("报名 20/20").assertExists()
        rule.onNodeWithText("替补 9").assertExists()
        rule.onNodeWithText("人数已达标").assertDoesNotExist()
    }

    @Test fun archivedEventHasNoSignupPrompt() {
        rule.setContent { SquadTheme { EventCard(event.copy(status = "ARCHIVED"), {}) } }
        rule.onNodeWithText("已结束").assertExists()
        rule.onNodeWithText("还差 3 人").assertDoesNotExist()
        rule.onNodeWithText("未读").assertDoesNotExist()
    }

    @Test fun emptyDutyHasOneEditActionForTheWholeRow() {
        var clicks = 0
        rule.setContent {
            SquadTheme {
                ProfileField("职责", onEdit = { clicks++ }) { ProfileTags(listOf("无")) }
            }
        }
        rule.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        rule.onNodeWithText("暂无").performClick()
        rule.runOnIdle { assertEquals(1, clicks) }
    }

    @Test fun archivedAnnouncementShowsUpdateAndFallbackAuthor() {
        val item = AnnouncementSummary("1", "队内公告", AnnouncementAuthor(username = "队长", nickname = ""),
            time, "2027-01-01T12:00:00Z", isArchived = true, isRead = true)
        rule.setContent { SquadTheme { AnnouncementCard(item, {}) } }
        rule.onNodeWithText("已归档").assertExists()
        rule.onNodeWithText("已更新").assertExists()
        rule.onNodeWithText("未读").assertDoesNotExist()
        rule.onNodeWithText("队长 · 0 条留言").assertExists()
    }
}
