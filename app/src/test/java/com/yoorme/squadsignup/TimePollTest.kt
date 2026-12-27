package com.yoorme.squadsignup

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.yoorme.squadsignup.core.*
import com.yoorme.squadsignup.ui.events.*
import com.yoorme.squadsignup.ui.theme.SquadTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlinx.serialization.encodeToString

class TimePollInputTest {
    @Test fun editRequestCarriesTheLoadedSnapshot() {
        val json = ApiClient.json.encodeToString(
            EditPollRequest(
                id = "poll",
                title = "新标题",
                options = listOf(PollSlot("2027-01-01", null)),
                expected = PollEditExpected("旧标题", listOf("a", "b")),
            )
        )
        assertTrue(json.contains("\"expected\""))
        assertTrue(json.contains("\"title\":\"旧标题\""))
        assertTrue(json.contains("\"optionIds\":[\"a\",\"b\"]"))
    }

    @Test fun acceptsThreePartDateWithoutNormalizingImpossibleDays() {
        assertEquals("2028-02-29", pollDate("2028", "2", "29").toString())
        assertEquals("2028-02-29", pollDate("2028", "02", "29").toString())
        assertEquals("2028-02-09", pollDate("2028", "2", "9").toString())
        assertEquals("0001-01-01", pollDate("0001", "01", "01").toString())
        for (bad in listOf(
            Triple("", "", ""), Triple("0000", "01", "01"), Triple("2027", "02", "29"),
            Triple("270", "01", "01"), Triple("2027", "13", "01"), Triple("2027", "4", "31"),
            Triple("2027", "01", ""), Triple("2027", "1", "1x"),
        )) assertNull("$bad", pollDate(bad.first, bad.second, bad.third))
        assertTrue(isPastPollDate(LocalDate.of(2026, 12, 26), LocalDate.of(2026, 12, 27)))
        assertFalse(isPastPollDate(LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 27)))
        assertFalse(isPastPollDate(LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 27)))
    }

    @Test fun onlyValidHoursAndMinutesAreAccepted() {
        assertEquals("20:00", pollTime("20", "00"))
        assertEquals("00:00", pollTime("0", "0"))
        assertEquals("09:07", pollTime("9", "7"))
        for (bad in listOf("24" to "00", "23" to "60", "-1" to "00", "" to "00", "1" to "", "1x" to "00", "123" to "00")) {
            assertNull("$bad", pollTime(bad.first, bad.second))
        }
    }

    @Test fun nextSaturdayIsStrictlyAfterToday() {
        assertEquals(LocalDate.of(2027, 1, 2), nextSaturday(LocalDate.of(2026, 12, 27))) // 周日
        assertEquals(LocalDate.of(2027, 1, 2), nextSaturday(LocalDate.of(2026, 12, 26))) // 周六
        assertEquals(LocalDate.of(2027, 1, 2), nextSaturday(LocalDate.of(2026, 12, 28)))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h780dp-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimePollTest {
    @get:Rule val rule = createComposeRule()

    private fun poll(selected: List<String> = emptyList(), closed: Boolean = false): PollDetail {
        val time = "2026-12-27T08:00:00Z"
        val options = listOf(
            PollOption(id = "day", date = "2027-01-01", time = null, selected = "day" in selected,
                voters = listOf(PollVoter(id = "2", nickname = "小吴"))),
            PollOption(id = "night", date = "2027-01-01", time = "20:00", selected = "night" in selected,
                voters = emptyList()),
        ).map { option ->
            if (!option.selected) option else option.copy(voters = option.voters + PollVoter(id = "1", nickname = "我"))
        }
        return PollDetail(id = "question", title = "元旦训练", creator = "队长", createdAt = time,
            closedAt = if (closed) time else null, participantCount = if (selected.isEmpty()) 1 else 2,
            optionCount = 2, voted = selected.isNotEmpty(), options = options)
    }

    @Test fun memberCanSelectMultipleTimesReviseAndWithdraw() {
        val writes = mutableListOf<List<String>>()
        rule.setContent { SquadTheme(darkTheme = true) {
            TimePollDetail(initial = poll(), isAdmin = false, load = { error("unexpected load") },
                vote = { writes.add(it); poll(it) }, close = { error("member cannot close") }, onBack = {})
        } }
        rule.onNodeWithText("结束投票").assertDoesNotExist()
        rule.onNodeWithText("小吴").assertExists()
        rule.onNodeWithText("提交投票").assertIsNotEnabled()
        rule.onNodeWithText("仅日期", substring = true).performClick()
        rule.onNodeWithText("20:00", substring = true).performClick()
        rule.onNodeWithText("提交投票").performClick()
        rule.onNodeWithText("小吴、我").assertExists()
        rule.onNodeWithText("仅日期", substring = true).performClick()
        rule.onNodeWithText("保存修改").performClick()
        rule.onNodeWithText("撤票").performClick()
        rule.onNodeWithText("确定撤票").performClick()
        rule.onNodeWithText("提交投票").assertIsNotEnabled()
        assertEquals(listOf(listOf("day", "night"), listOf("night"), emptyList()), writes)
    }

    @Test fun editedOptionsDropOnlyObsoleteDraftChoices() {
        var submitted: List<String>? = null
        val changed = poll().let { it.copy(options = it.options.take(1), optionCount = 1) }
        rule.setContent { SquadTheme {
            TimePollDetail(initial = poll(), isAdmin = false, load = { Snapshot(changed) },
                vote = { submitted = it; changed }, close = { error("unavailable") }, onBack = {})
        } }
        rule.onNodeWithText("仅日期", substring = true).performClick()
        rule.onNodeWithText("20:00", substring = true).performClick()
        rule.onNodeWithContentDescription("刷新").performClick()
        rule.onNodeWithText("已选 1 项").assertExists()
        rule.onNodeWithText("提交投票").performClick()
        rule.runOnIdle { assertEquals(listOf("day"), submitted) }
    }

    @Test fun rejectedVoteRefreshesTheOptionsAndStopsShowingDeletedPoll() {
        var reads = 0
        rule.setContent { SquadTheme {
            TimePollDetail(initial = poll(), isAdmin = false,
                load = { reads++; throw ApiException("时间统计不存在", 404) },
                vote = { throw ApiException("已归档", 409) },
                close = { error("unavailable") }, onBack = {})
        } }
        rule.onNodeWithText("仅日期", substring = true).performClick()
        rule.onNodeWithText("提交投票").performClick()
        rule.onNodeWithText("时间统计不存在").assertExists()
        rule.onNodeWithText("元旦训练").assertDoesNotExist()
        rule.onNodeWithText("提交投票").assertDoesNotExist()
        rule.runOnIdle { assertEquals(1, reads) }
    }

    @Test fun voteAfterOptionRemovalRefreshesStaleDraft() {
        val updated = poll().let { it.copy(options = it.options.take(1), optionCount = 1) }
        rule.setContent { SquadTheme {
            TimePollDetail(initial = poll(), isAdmin = false, load = { Snapshot(updated) },
                vote = { throw ApiException("候选时刻已变更", 400) }, close = { error("unavailable") }, onBack = {})
        } }
        rule.onNodeWithText("20:00", substring = true).performClick()
        rule.onNodeWithText("提交投票").performClick()
        rule.onNodeWithText("已选 0 项").assertExists()
        rule.onNodeWithText("20:00", substring = true).assertDoesNotExist()
    }

    @Test fun archivedPollNeverAllowsVotingAndCanBeRestored() {
        val archived = poll().copy(isArchived = true)
        var requested: Boolean? = null
        rule.setContent { SquadTheme {
            TimePollDetail(initial = archived, isAdmin = true, load = { Snapshot(archived) },
                vote = { error("unavailable") }, close = { error("unavailable") }, onBack = {},
                archive = { requested = it; poll() }, delete = {})
        } }
        rule.onNodeWithText("提交投票").assertDoesNotExist()
        rule.onNodeWithText("结束投票").assertDoesNotExist()
        rule.onNodeWithText("恢复").performClick()
        rule.onNode(hasText("恢复") and hasAnyAncestor(isDialog())).performClick()
        rule.onNodeWithText("提交投票").assertExists()
        rule.runOnIdle { assertEquals(false, requested) }
    }

    @Test fun offlineIsReadOnlyAndAdminCanVoteAndEndAfterRefreshing() {
        var selected = emptyList<String>()
        var offline = true
        rule.setContent { SquadTheme {
            TimePollDetail(initial = null, isAdmin = true,
                load = { Snapshot(poll(), if (offline) 123L else null) },
                vote = { selected = it; poll(it) }, close = { poll(selected, closed = true) }, onBack = {})
        } }
        rule.onNodeWithText("离线只读", substring = true).assertExists()
        rule.onNodeWithText("结束投票").assertDoesNotExist()
        rule.onNodeWithText("提交投票").assertDoesNotExist()
        rule.onNodeWithText("小吴").assertExists()
        offline = false
        rule.onNodeWithText("重试").performClick()
        rule.onNodeWithText("仅日期", substring = true).performClick()
        rule.onNodeWithText("提交投票").performClick()
        rule.onNodeWithText("结束投票").performClick()
        rule.onNodeWithText("结束").performClick()
        rule.onNodeWithText("已结束 · 2026-12-27 16:00").assertExists()
        rule.onNodeWithText("小吴、我").assertExists()
        rule.onNodeWithText("撤票").assertDoesNotExist()
        rule.onNodeWithText("保存修改").assertDoesNotExist()
        rule.onNodeWithText("结束投票").assertDoesNotExist()
    }

    @Test fun editorDefaultsToNextSaturdayAndAdvancesOneDayAfterAdd() {
        val today = LocalDate.now(squadZone)
        val sat = nextSaturday(today)
        var result: List<PollSlot>? = null
        var sentTitle: String? = null
        rule.setContent { SquadTheme {
            TimePollEditor(submit = { title, options -> sentTitle = title; result = options; poll() },
                onBack = {}, onCreated = {})
        } }
        rule.onNodeWithText("标题").assertExists()
        rule.onNodeWithText("候选时刻").assertExists()
        rule.onNodeWithText("题目").assertDoesNotExist()
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextReplacement("元旦训练")
        rule.onNodeWithText("添加时间").performScrollTo().performClick()
        rule.onNodeWithText("指定具体时间").performScrollTo().performClick()
        rule.onNodeWithText("添加时间").performScrollTo().performClick()
        rule.onNode(hasText("发起时间统计") and hasClickAction()).performClick()
        rule.runOnIdle {
            assertEquals("元旦训练", sentTitle)
            assertEquals(listOf(PollSlot(sat.toString(), null), PollSlot(sat.plusDays(1).toString(), "20:00")), result)
        }
    }

    @Test fun editorAcceptsThreePartDateCalendarAndHourMinuteInput() {
        val day = nextSaturday(LocalDate.now(squadZone)).plusDays(2)
        var result: List<PollSlot>? = null
        var sentTitle: String? = null
        rule.setContent { SquadTheme {
            TimePollEditor(submit = { title, options -> sentTitle = title; result = options; poll() },
                onBack = {}, onCreated = {})
        } }
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextReplacement("元旦训练")
        inputs[1].performTextReplacement(day.year.toString())
        inputs[2].performTextReplacement(day.monthValue.toString())
        inputs[3].performTextReplacement(day.dayOfMonth.toString())
        rule.onNodeWithContentDescription("打开日历").performClick()
        rule.onNodeWithText("确定").performClick()
        rule.onNodeWithText("添加时间").performScrollTo().performClick()
        // 预填自动变为后一天；把日期改回同一天验证重复提示。
        inputs[1].performTextReplacement(day.year.toString())
        inputs[2].performTextReplacement(day.monthValue.toString())
        inputs[3].performTextReplacement(day.dayOfMonth.toString())
        rule.onNodeWithText("添加时间").performScrollTo().performClick()
        rule.onNodeWithText("该时间已添加").assertExists()
        rule.onNodeWithText("指定具体时间").performScrollTo().performClick()
        val timedInputs = rule.onAllNodes(hasSetTextAction())
        timedInputs[4].performTextReplacement("9")
        timedInputs[5].performTextReplacement("7")
        rule.onNodeWithText("添加时间").performScrollTo().performClick()
        rule.onNodeWithText("已添加 2/60").assertExists()
        rule.onNode(hasText("发起时间统计") and hasClickAction()).performClick()
        rule.runOnIdle {
            assertEquals("元旦训练", sentTitle)
            assertEquals(listOf(PollSlot(day.toString(), null), PollSlot(day.toString(), "09:07")), result)
        }
    }

    @Test fun editorRejectsPastDateInvalidTimeAndAllowsEmptyTitle() {
        val today = LocalDate.now(squadZone)
        val past = today.minusDays(1)
        val next = today.plusDays(1)
        var sentTitle: String? = null
        var result: List<PollSlot>? = null
        rule.setContent { SquadTheme {
            TimePollEditor(submit = { title, options -> sentTitle = title; result = options; poll() },
                onBack = {}, onCreated = {})
        } }
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[1].performTextReplacement(past.year.toString())
        inputs[2].performTextReplacement(past.monthValue.toString())
        inputs[3].performTextReplacement(past.dayOfMonth.toString())
        rule.onNodeWithText("添加时间").performScrollTo().performClick()
        rule.onNodeWithText("不能选择今天之前的日期").assertExists()
        inputs[1].performTextReplacement(next.year.toString())
        inputs[2].performTextReplacement(next.monthValue.toString())
        inputs[3].performTextReplacement(next.dayOfMonth.toString())
        rule.onNodeWithText("指定具体时间").performScrollTo().performClick()
        val timedInputs = rule.onAllNodes(hasSetTextAction())
        timedInputs[4].performTextReplacement("24")
        timedInputs[5].performTextReplacement("00")
        rule.onNodeWithText("添加时间").performScrollTo().performClick()
        rule.onNodeWithText("请输入有效的时、分（时 0-23，分 0-59）").assertExists()
        timedInputs[4].performTextReplacement("8")
        timedInputs[5].performTextReplacement("5")
        rule.onNodeWithText("添加时间").performScrollTo().performClick()
        rule.onNodeWithText("已添加 1/60").assertExists()
        rule.onNode(hasText("发起时间统计") and hasClickAction()).performClick()
        rule.runOnIdle {
            assertEquals("", sentTitle)
            assertEquals(listOf(PollSlot(next.toString(), "08:05")), result)
        }
    }

    @Test fun editModeLoadsExistingTitleAndSlots() {
        val existing = PollDetail(
            id = "question", title = "旧标题", creator = "队长", createdAt = "2026-12-27T08:00:00Z",
            closedAt = null, participantCount = 1, optionCount = 2, voted = false,
            options = listOf(
                PollOption(id = "a", date = "2027-01-01", time = null, selected = false, voters = emptyList()),
                PollOption(id = "b", date = "2027-01-02", time = "20:00", selected = false, voters = emptyList()),
            ),
        )
        rule.setContent { SquadTheme {
            TimePollEditor(submit = { _, _ -> existing }, onBack = {}, onCreated = {}, initial = existing)
        } }
        rule.onNodeWithText("编辑时间统计").assertExists()
        rule.onNodeWithText("旧标题").assertExists()
        rule.onNodeWithText("已添加 2/60").assertExists()
        rule.onNode(hasText("保存修改") and hasClickAction()).assertExists()
    }
}
