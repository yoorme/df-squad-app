package com.yoorme.squadsignup

import android.app.Application
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.yoorme.squadsignup.core.Ability
import com.yoorme.squadsignup.core.AddSubstitutesRequest
import com.yoorme.squadsignup.core.AddSubstitutesResult
import com.yoorme.squadsignup.core.ApiClient
import com.yoorme.squadsignup.core.ApiEnvelope
import com.yoorme.squadsignup.core.ApiException
import com.yoorme.squadsignup.core.Duty
import com.yoorme.squadsignup.core.EventDetail
import com.yoorme.squadsignup.core.EventNature
import com.yoorme.squadsignup.core.MemberProfile
import com.yoorme.squadsignup.core.Operator
import com.yoorme.squadsignup.core.SquadDetail
import com.yoorme.squadsignup.core.SquadMember
import com.yoorme.squadsignup.core.SquadNature
import com.yoorme.squadsignup.core.matchingMembers
import com.yoorme.squadsignup.ui.events.SubstitutePicker
import com.yoorme.squadsignup.ui.events.toggleMembers
import com.yoorme.squadsignup.ui.events.unregistered
import com.yoorme.squadsignup.ui.theme.SquadTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SubstitutePickerTest {
    @get:Rule val rule = createComposeRule()
    private val event = EventDetail(
        "event", "训练赛", "2099-08-10T12:00:00Z", "UPCOMING", 8,
        nature = EventNature("1", "训练赛"), createdAt = "2026-12-01T00:00:00Z",
        squads = listOf(SquadDetail("team", 1, 4, SquadNature("1", "步兵"), 1,
            listOf(SquadMember("r1", "1", "MMR丨甲", "甲")))),
        substitutes = listOf(SquadMember("r2", "2", "MMR丨乙", "乙")),
    )
    private val members = listOf(
        MemberProfile("1", "MMR丨甲", "甲", "MEMBER", ""),
        MemberProfile("2", "MMR丨乙", "乙", "MEMBER", ""),
        MemberProfile("3", "MMR丨小王", "小王", "ADMIN", "",
            duties = listOf(Duty("d", "队长")), operators = listOf(Operator("o", "蜂医")),
            abilities = listOf(Ability("a", "步枪", "INFANTRY"))),
        MemberProfile("4", "MMR丨小陈", "小陈", "MEMBER", ""),
    )

    @Test fun sendsMemberIdsAndReceivesBothCounts() {
        val json = ApiClient.json
        assertEquals("""{"eventId":"event","userIds":["3","4"]}""",
            json.encodeToString(AddSubstitutesRequest(event.id, listOf("3", "4"))))
        val result = json.decodeFromString<ApiEnvelope<AddSubstitutesResult>>(
            """{"ok":true,"data":{"added":1,"skipped":1}}""")
        assertEquals(AddSubstitutesResult(1, 1), result.data)
    }

    @Test fun filtersRegistrationsAndCombinesFieldsAcrossWhitespace() {
        val candidates = event.unregistered(members)
        assertEquals(listOf("3", "4"), candidates.matchingMembers("  ").map { it.id })
        assertEquals(listOf("3"), candidates.matchingMembers(" mmr丨 小王　队长  步枪 蜂医 ").map { it.id })
        assertEquals(emptyList<MemberProfile>(), candidates.matchingMembers("小陈 蜂医"))
        val picked = setOf("3").toggleMembers(setOf("4", "5"))
        assertEquals(setOf("3", "4", "5"), picked)
        assertEquals(setOf("3"), picked.toggleMembers(setOf("4", "5")))
    }

    @Test fun narrowDialogKeepsSelectionsAcrossSearchAndRetries() {
        var loads = 0
        var attempts = 0
        var refreshes = 0
        var dismissals = 0
        rule.setContent {
            SquadTheme {
                SubstitutePicker(event,
                    loadMembers = { if (++loads == 1) throw IOException() else members },
                    submit = {
                        assertEquals(listOf("3", "4"), it)
                        if (++attempts == 1) throw IOException()
                        AddSubstitutesResult(1, 1)
                    },
                    remove = { error("不应移出") },
                    onDismiss = { dismissals++ }, onRefresh = { refreshes++ })
            }
        }
        rule.onNodeWithText("重试").performClick()
        rule.onNodeWithText("未报名 2 人").assertExists()
        rule.onNodeWithText("加入替补池").assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextReplacement("步枪 蜂医")
        rule.onNodeWithText("全选结果").performClick()
        rule.onNode(hasSetTextAction()).performTextReplacement("小陈")
        rule.onNodeWithText("全选结果").performClick()
        rule.onNodeWithText("已选 2 人").performClick()
        rule.onNodeWithText("MMR丨小王").assertExists()
        rule.onNodeWithText("MMR丨小陈").assertExists()
        rule.onNodeWithText("加入替补池（2）").performClick()
        rule.onNodeWithText("未能确认添加结果", substring = true).assertExists()
        rule.runOnIdle { assertEquals(0, refreshes) }
        rule.onNodeWithText("加入替补池（2）").performClick()
        rule.runOnIdle {
            assertEquals(2, attempts)
            assertEquals(1, dismissals)
            assertEquals(1, refreshes)
        }
    }

    @Test fun deadlinePreventsSubmission() {
        rule.setContent {
            SquadTheme {
                SubstitutePicker(event.copy(eventTime = "2000-01-01T00:00:00Z"),
                    loadMembers = { members }, submit = { error("不应提交") }, remove = { error("不应移出") },
                    onDismiss = {}, onRefresh = {})
            }
        }
        rule.onNodeWithText("全选").performClick()
        rule.onNodeWithText("报名已截止，无法增删替补").assertExists()
        rule.onNodeWithText("加入替补池（2）").assertIsNotEnabled()
    }

    @Test fun serverDeadlineConflictClosesAndRefreshesStaleRoster() {
        var refreshes = 0
        var dismissals = 0
        rule.setContent {
            SquadTheme {
                SubstitutePicker(event, loadMembers = { members },
                    submit = { throw ApiException("报名已截止", 409) },
                    remove = { error("不应移出") },
                    onDismiss = { dismissals++ }, onRefresh = { refreshes++ })
            }
        }
        rule.onNodeWithText("全选").performClick()
        rule.onNodeWithText("加入替补池（2）").performClick()
        rule.runOnIdle {
            assertEquals(1, dismissals)
            assertEquals(1, refreshes)
        }
    }

    @Test fun removesSubstituteOnlyAfterConfirmation() {
        var removed: String? = null
        var refreshes = 0
        rule.setContent {
            SquadTheme {
                SubstitutePicker(event, loadMembers = { members },
                    submit = { AddSubstitutesResult(0, 0) }, remove = { removed = it },
                    onDismiss = {}, onRefresh = { refreshes++ })
            }
        }
        rule.onNodeWithText("当前替补 1 人").assertExists()
        rule.onNodeWithText("管理替补池").assertExists()
        rule.onNodeWithContentDescription("将 乙 移出替补池").performClick()
        rule.onNodeWithText("移出替补池").assertExists()
        rule.runOnIdle { assertEquals(null, removed) }
        rule.onNodeWithText("移出").performClick()
        rule.runOnIdle {
            assertEquals("r2", removed)
            assertEquals(1, refreshes)
        }
        rule.onNodeWithText("当前替补 0 人").assertExists()
        rule.onNodeWithText("未报名 3 人").assertExists()
    }
}
