package com.yoorme.squadsignup.core

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.decodeFromJsonElement

class AuthRequiredException : Exception("登录已过期")

// 统一仓库层：负责按当前战队切换 Retrofit 实例、错误包装
class Repo(private val store: SessionStore) {

    private var cachedServer: SquadServer? = null
    private var cachedApi: SquadApi? = null

    private suspend fun api(): SquadApi {
        val server = store.currentServer()
        if (server != cachedServer || cachedApi == null) {
            cachedApi = ApiClient.build(server) { store.tokenSnapshot() }
            cachedServer = server
        }
        return cachedApi!!
    }

    private suspend fun <T> call(
        expiredOn401: Boolean = true,
        block: suspend SquadApi.() -> ApiEnvelope<T>,
    ): T {
        val env = try {
            block(api())
        } catch (e: HttpException) {
            if (e.code() == 401 && expiredOn401) {
                // 会话失效：直接清除本地会话（token 变空 → UI 自动回到登录页）
                store.clear()
                throw AuthRequiredException()
            }
            val serverMessage = runCatching {
                e.response()?.errorBody()?.string()?.let { body ->
                    org.json.JSONObject(body).optString("error").takeIf { it.isNotBlank() }
                }
            }.getOrNull()
            throw ApiException(serverMessage ?: "请求失败（${e.code()}）", e.code())
        }
        if (!env.ok) throw ApiException(env.error ?: "请求失败", 400)
        return env.data ?: throw ApiException("响应数据为空", 500)
    }

    // ---- 认证 ----
    suspend fun login(username: String, password: String): LoginResponse =
        call(expiredOn401 = false) { appLogin(LoginRequest(username, password)) }

    suspend fun register(invitationCode: String, nickname: String, password: String): RegisterResponse =
        call { register(RegisterRequest(invitationCode, nickname, password)) }

    // ---- 赛事 ----
    suspend fun events(status: String): List<EventSummary> = call { events(status) }
    suspend fun eventPage(status: String, page: Int, month: String? = null): Snapshot<FeedPage<EventSummary>> =
        store.offline.load(store.cacheScope(), "events:$status:$page:$month") {
            when {
                month != null -> {
                    val data = call { eventFeed("ALL", null, month) }
                    // 老服务端忽略 month，客户端仍按北京时间过滤。
                    withContext(Dispatchers.Default) {
                        val events = ApiClient.json.decodeFromJsonElement<List<EventSummary>>(data)
                        FeedPage(events.filter { TimeFmt.full(it.eventTime).startsWith(month) }.sortedBy { it.eventTime })
                    }
                }
                status == "ARCHIVED" || status == "ALL" -> {
                    val data = call { eventFeed(status, page, null) }
                    withContext(Dispatchers.Default) { parsePage<EventSummary>(data, page) }
                }
                status == "UPCOMING" -> FeedPage(call { events(status, order = "soonest") })
                else -> FeedPage(events(status))
            }
        }

    suspend fun eventSnapshot(id: String): Snapshot<EventDetail> =
        store.offline.load(store.cacheScope(), "event:$id") { eventDetail(id) }

    suspend fun pollPage(closed: Boolean, page: Int, archived: Boolean? = null): Snapshot<FeedPage<PollSummary>> {
        val key = when (archived) {
            true -> "polls:archived:$page"
            else -> "polls:$closed:$page"
        }
        return store.offline.load(store.cacheScope(), key) { call { pollPage(closed, page, archived) } }
    }

    suspend fun pollDetail(id: String): Snapshot<PollDetail> =
        store.offline.load(store.cacheScope(), "poll:$id") { call { pollDetail(id) } }

    // 写操作只使用服务器确认的结果，绝不把离线快照作为提交成功的响应。
    private suspend fun savePoll(request: suspend SquadApi.() -> ApiEnvelope<PollDetail>): PollDetail {
        val scope = store.cacheScope()
        val result = call(block = request)
        store.offline.invalidate(scope, "poll", result.id)
        if (scope != null && scope == store.cacheScope()) {
            store.offline.load(scope, "poll:${result.id}") { result }
        }
        return result
    }

    suspend fun createPoll(title: String, options: List<PollSlot>): PollDetail =
        savePoll { createPoll(CreatePollRequest(title, options)) }

    suspend fun votePoll(id: String, optionIds: List<String>): PollDetail =
        savePoll { votePoll(VotePollRequest(id, optionIds)) }

    suspend fun closePoll(id: String): PollDetail =
        savePoll { closePoll(ClosePollRequest(id, closed = true)) }

    suspend fun editPoll(
        id: String,
        title: String,
        options: List<PollSlot>,
        expected: PollEditExpected,
    ): PollDetail = savePoll { editPoll(EditPollRequest(id, title, options, expected)) }

    suspend fun archivePoll(id: String, archived: Boolean): PollDetail =
        savePoll { archivePoll(ArchivePollRequest(id, archived)) }

    suspend fun deletePoll(id: String) {
        changeFeed("poll", id) { deletePoll(id) }
    }

    // 写入确认后移除本账号的列表和对应详情，避免断网时显示刚删除或移出的内容。
    private suspend fun <T> changeFeed(
        kind: String, id: String?, request: suspend SquadApi.() -> ApiEnvelope<T>,
    ): T {
        val scope = store.cacheScope()
        val result = call(block = request)
        store.offline.invalidate(scope, kind, id)
        return result
    }

    suspend fun eventDetail(id: String): EventDetail = call { eventDetail(id) }
    suspend fun createEvent(body: EventCreateRequest): String =
        changeFeed("event", null) { createEvent(body) }.id

    suspend fun manageEvent(body: EventManageRequest) {
        changeFeed("event", body.id) { manageEvent(body) }
    }

    suspend fun deleteEvent(id: String) {
        changeFeed("event", id) { deleteEvent(id) }
    }

    suspend fun assign(eventId: String, moves: List<AssignMove>) {
        changeFeed("event", eventId) { assign(AssignRequest(eventId = eventId, moves = moves)) }
    }

    // 成员接口包含当前账号的最新角色，打开选择器时同步，提交时仍由服务端鉴权。
    suspend fun substituteCandidates(): List<MemberProfile> {
        val current = store.user.first() ?: throw AuthRequiredException()
        val members = members()
        val role = members.firstOrNull { it.id == current.id }?.role
        if (role != "ADMIN") {
            if (role == "MEMBER") store.updateRole(role)
            throw ApiException("需要管理员权限", 403)
        }
        return members
    }

    suspend fun addSubstitutes(eventId: String, userIds: List<String>): AddSubstitutesResult = try {
        changeFeed("event", eventId) { addSubstitutes(AddSubstitutesRequest(eventId, userIds)) }
    } catch (e: ApiException) {
        if (e.code == 403 && e.message == "无权限") store.updateRole("MEMBER")
        throw e
    }

    suspend fun removeSubstitute(eventId: String, registrationId: String) {
        try {
            changeFeed("event", eventId) { removeSubstitute(eventId, registrationId) }
        } catch (e: ApiException) {
            if (e.code == 403 && e.message == "无权限") store.updateRole("MEMBER")
            throw e
        }
    }

    suspend fun registerEvent(eventId: String, squadId: String?, asSubstitute: Boolean): RegisterEventResponse =
        changeFeed("event", eventId) { registerEvent(RegisterEventRequest(eventId, squadId, asSubstitute)) }

    suspend fun cancelRegistration(eventId: String, registrationId: String) {
        changeFeed("event", eventId) { cancelRegistration(registrationId) }
    }

    // ---- 公告 ----
    // 轮询只检查最新一页，不回退到离线数据，以免移动通知水位。
    suspend fun latestAnnouncements(): List<AnnouncementSummary> {
        val data = call { announcementFeed("normal", 1) }
        return parsePage<AnnouncementSummary>(data, 1).items
    }
    suspend fun announcementPage(status: String, page: Int): Snapshot<FeedPage<AnnouncementSummary>> =
        store.offline.load(store.cacheScope(), "announcements:$status:$page") {
            val data = call { announcementFeed(status, page) }
            withContext(Dispatchers.Default) { parsePage<AnnouncementSummary>(data, page) }
        }

    suspend fun announcementSnapshot(id: String): Snapshot<AnnouncementDetail> =
        store.offline.load(store.cacheScope(), "announcement:$id") { announcementDetail(id) }

    suspend fun announcementDetail(id: String): AnnouncementDetail =
        call { announcementDetail(status = null, mode = "detail", id = id) }

    suspend fun createAnnouncement(title: String, contentMarkdown: String, images: List<String>) {
        changeFeed("announcement", null) { saveAnnouncement(AnnouncementSaveRequest(title = title, contentMarkdown = contentMarkdown, images = images)) }
    }

    // 编辑必须走 PATCH（POST 是新建接口，传 id 会被服务端忽略导致重复创建）
    // images 传完整列表：服务端按新旧对比做 tmp→正式迁移、跨公告隔离与删除
    suspend fun updateAnnouncement(id: String, title: String, contentMarkdown: String, images: List<String>) {
        changeFeed("announcement", id) { patchAnnouncement(AnnouncementSaveRequest(id = id, title = title, contentMarkdown = contentMarkdown, images = images)) }
    }

    // 上传公告图片（仅管理员）：与网站管理端同一接口，返回 /uploads/tmp/xxx 路径
    suspend fun uploadImage(bytes: ByteArray, fileName: String, mimeType: String): String {
        val body = bytes.toRequestBody(mimeType.toMediaTypeOrNull())
        val part = MultipartBody.Part.createFormData("file", fileName, body)
        return call { uploadImage(part) }.path
    }

    // 删除上传文件（仅管理员）：用于清理未保存就离开编辑页时留在 tmp 的图片
    suspend fun deleteUpload(path: String) {
        call { deleteUpload(path) }
    }

    suspend fun archiveAnnouncement(id: String, archived: Boolean) {
        changeFeed("announcement", id) { patchAnnouncement(AnnouncementSaveRequest(id = id, isArchived = archived)) }
    }

    suspend fun deleteAnnouncement(id: String) {
        changeFeed("announcement", id) { deleteAnnouncement(id) }
    }

    suspend fun comments(announcementId: String): List<Comment> = call { comments(announcementId) }
    suspend fun postComment(announcementId: String, content: String): Comment =
        call { postComment(CommentRequest(announcementId, content)) }

    suspend fun deleteComment(id: String) {
        call { deleteComment(id) }
    }

    // ---- 成员 ----
    suspend fun members(): List<MemberProfile> = call { members() }
    suspend fun member(id: String): MemberProfile = call { member(id) }

    // ---- 我的 ----
    suspend fun me(): MemberProfile = call { me() }

    suspend fun patchMe(body: MePatchRequest) {
        call { patchMe(body) }
    }

    suspend fun notificationSettings(): NotificationSettings =
        try {
            call { notificationSettings() }
        } catch (e: AuthRequiredException) {
            // 会话失效必须向上传递（调用方据此回登录页），不能伪装成默认设置
            throw e
        } catch (e: Exception) {
            NotificationSettings() // 网络失败等场景按默认值处理
        }

    suspend fun patchNotificationSettings(body: NotificationSettingsPatch): NotificationSettings =
        call { patchNotificationSettings(body) }

    suspend fun registerDevice(body: DeviceRegisterRequest) {
        call { registerDevice(body) }
    }

    suspend fun unregisterDevice(registrationId: String) {
        call { unregisterDevice(registrationId) }
    }

    // ---- 标签 / 选项 ----
    suspend fun options(): OptionsResponse = call { options() }
    suspend fun tags(): TagsResponse = call { tags() }
    suspend fun adminTags(type: String): List<AdminTag> = call { adminTags(type) }
    suspend fun mutateTag(body: TagMutation) {
        call { mutateTag(body) }
    }

    // ---- 管理员 ----
    suspend fun adminUsers(): List<AdminUser> = call { adminUsers() }

    suspend fun patchUser(id: String, role: String?, disabled: Boolean?) {
        call { patchUser(UserPatchRequest(id, role, disabled)) }
    }

    suspend fun resetPassword(id: String, password: String) {
        call { resetPassword(ResetPasswordRequest(id, password)) }
    }

    suspend fun deleteUser(id: String) {
        call { deleteUser(id) }
    }

    suspend fun invitations(): List<InvitationCode> = call { invitations() }

    suspend fun createInvitation(maxUses: Int): InvitationCode =
        call { createInvitation(InvitationCreateRequest(maxUses)) }

    suspend fun deleteInvitation(id: String) {
        call { deleteInvitation(id) }
    }
}
