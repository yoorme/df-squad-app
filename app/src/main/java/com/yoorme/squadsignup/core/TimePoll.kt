package com.yoorme.squadsignup.core

import kotlinx.serialization.Serializable

// 日期和具体时刻按北京时间原样传输，日期票不附加默认时刻。
@Serializable
data class PollSlot(val date: String, val time: String?)

@Serializable
data class PollVoter(val id: String, val nickname: String)

@Serializable
data class PollOption(
    val id: String, val date: String, val time: String?, val selected: Boolean, val voters: List<PollVoter>,
)

@Serializable
data class PollSummaryOption(val date: String, val time: String?, val votes: Int = 0)

@Serializable
data class PollSummary(
    val id: String, val title: String, val createdAt: String, val closedAt: String?, val creator: String,
    val participantCount: Int, val optionCount: Int, val voted: Boolean, val isArchived: Boolean = false,
    val options: List<PollSummaryOption> = emptyList(),
)

@Serializable
data class PollDetail(
    val id: String, val title: String, val createdAt: String, val closedAt: String?, val creator: String,
    val participantCount: Int, val optionCount: Int, val voted: Boolean, val options: List<PollOption>,
    val isArchived: Boolean = false,
)

@Serializable
data class CreatePollRequest(val title: String, val options: List<PollSlot>)

@Serializable
data class PollEditExpected(val title: String, val optionIds: List<String>)

@Serializable
data class EditPollRequest(
    val id: String,
    val title: String,
    val options: List<PollSlot>,
    val expected: PollEditExpected,
)

@Serializable
data class VotePollRequest(val id: String, val optionIds: List<String>)

@Serializable
data class ClosePollRequest(val id: String, val closed: Boolean)

@Serializable
data class ArchivePollRequest(val id: String, val archived: Boolean)
