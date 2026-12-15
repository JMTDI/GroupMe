package com.jmtditech.groupme.data

import kotlinx.serialization.json.JsonElement
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface GroupMeApi {
    @GET("users/me")
    suspend fun me(): Envelope<UserDto>

    @GET("groups")
    suspend fun groups(
        @Query("page") page: Int,
        @Query("per_page") perPage: Int,
        @Query("include") include: String = "unread_count",
    ): Envelope<List<GroupDto>>

    @GET("chats")
    suspend fun chats(
        @Query("page") page: Int,
        @Query("per_page") perPage: Int,
        @Query("include") include: String = "unread_count",
    ): Envelope<List<ChatDto>>

    /** 304 (no body) means "nothing new" when after_id is used. */
    @GET("groups/{id}")
    suspend fun group(@Path("id") id: String): Envelope<GroupDto>

    /** Leaving a group: destroys your own membership on the v2 host (needs the membership id). The creator can't leave. */
    @POST("https://v2.groupme.com/groups/{id}/memberships/{membershipId}/destroy")
    suspend fun leaveGroup(@Path("id") id: String, @Path("membershipId") membershipId: String): Response<Unit>

    /** Older way to leave: removing your own membership. Kept as a fallback for leaveGroup. */
    @POST("groups/{id}/members/{membershipId}/remove")
    suspend fun removeMember(@Path("id") id: String, @Path("membershipId") membershipId: String): Response<Unit>

    /** Disbands a group for everyone (creator only). */
    @POST("groups/{id}/destroy")
    suspend fun destroyGroup(@Path("id") id: String): Response<Unit>

    /** Deletes a direct chat; the id is the other user's id. */
    @DELETE("chats/{id}")
    suspend fun deleteChat(@Path("id") otherUserId: String): Response<Unit>

    @POST("groups")
    suspend fun createGroup(@Body body: CreateGroupBody): Envelope<GroupDto>

    /** Replies 202 Accepted; members are added asynchronously. */
    @POST("groups/{id}/members/add")
    suspend fun addMembers(@Path("id") id: String, @Body body: AddMembersBody): Response<Unit>

    @GET("groups/{id}/messages")
    suspend fun groupMessages(
        @Path("id") id: String,
        @Query("limit") limit: Int,
        @Query("before_id") beforeId: String?,
        @Query("after_id") afterId: String?,
    ): Response<Envelope<GroupMessagesResp>>

    @POST("groups/{id}/messages")
    suspend fun sendGroup(@Path("id") id: String, @Body body: SendGroupBody): Envelope<SendGroupResp>

    @GET("direct_messages")
    suspend fun directMessages(
        @Query("other_user_id") otherUserId: String,
        @Query("before_id") beforeId: String?,
        @Query("since_id") sinceId: String?,
    ): Response<Envelope<DmResp>>

    @POST("direct_messages")
    suspend fun sendDm(@Body body: SendDmBody): Envelope<SendDmResp>

    @POST("messages/{conv}/{msg}/like")
    suspend fun like(@Path("conv", encoded = true) conv: String, @Path("msg") msg: String): Response<Unit>

    @POST("messages/{conv}/{msg}/unlike")
    suspend fun unlike(@Path("conv", encoded = true) conv: String, @Path("msg") msg: String): Response<Unit>

    // ---- messages

    /** Editing lives on the v4 host. */
    @PUT("https://api.groupme.com/v4/groups/{id}/messages/{messageId}")
    suspend fun editGroupMessage(@Path("id") id: String, @Path("messageId") messageId: String, @Body body: EditMessageBody): Response<Unit>

    @PUT("https://api.groupme.com/v4/direct_messages/{conv}/messages/{messageId}")
    suspend fun editDirectMessage(@Path("conv", encoded = true) conv: String, @Path("messageId") messageId: String, @Body body: EditMessageBody): Response<Unit>

    /** Replies 204 with no body. [conv] is the group id, or "a+b" for a direct chat. */
    @DELETE("conversations/{conv}/messages/{messageId}")
    suspend fun deleteMessage(@Path("conv", encoded = true) conv: String, @Path("messageId") messageId: String): Response<Unit>

    @POST("conversations/{conv}/messages/{messageId}/pin")
    suspend fun pinMessage(@Path("conv", encoded = true) conv: String, @Path("messageId") messageId: String): Response<Unit>

    @POST("conversations/{conv}/messages/{messageId}/unpin")
    suspend fun unpinMessage(@Path("conv", encoded = true) conv: String, @Path("messageId") messageId: String): Response<Unit>

    @GET("pinned/groups/{id}/messages")
    suspend fun pinnedGroup(@Path("id") id: String): Envelope<JsonElement>

    @GET("pinned/direct_messages")
    suspend fun pinnedDirect(@Query("other_user_id") otherUserId: String): Envelope<JsonElement>

    /** An emoji reaction; unlike takes the same body. */
    @POST("messages/{conv}/{msg}/like")
    suspend fun react(@Path("conv", encoded = true) conv: String, @Path("msg") msg: String, @Body body: ReactionBody): Envelope<ReactionsResp>

    @POST("messages/{conv}/{msg}/unlike")
    suspend fun unreact(@Path("conv", encoded = true) conv: String, @Path("msg") msg: String, @Body body: ReactionBody): Envelope<ReactionsResp>

    // ---- conversations

    @POST("https://api.groupme.com/v4/conversations/mark_all_read")
    suspend fun markAllRead(): Response<Unit>

    @POST("https://v2.groupme.com/groups/{id}/clear_history")
    suspend fun clearGroupHistory(@Path("id") id: String): Response<Unit>

    @POST("https://v2.groupme.com/direct_messages/clear_history")
    suspend fun clearDirectHistory(@Query("other_user_id") otherUserId: String): Response<Unit>

    /** Mutes your own membership; the duration is in minutes. */
    @POST("https://v2.groupme.com/groups/{id}/memberships/mute")
    suspend fun muteGroup(@Path("id") id: String, @Body body: MuteBody): Response<Unit>

    @POST("https://v2.groupme.com/groups/{id}/memberships/unmute")
    suspend fun unmuteGroup(@Path("id") id: String): Response<Unit>

    @POST("blocks")
    suspend fun block(@Query("user") me: String, @Query("otherUser") other: String): Response<Unit>

    @DELETE("blocks")
    suspend fun unblock(@Query("user") me: String, @Query("otherUser") other: String): Response<Unit>

    // ---- group management

    @POST("groups/{id}/update")
    suspend fun updateGroup(@Path("id") id: String, @Body body: UpdateGroupBody): Response<Unit>

    @POST("groups/{id}/members/{membershipId}/update")
    suspend fun updateMemberRole(
        @Path("id") id: String,
        @Path("membershipId") membershipId: String,
        @Body body: RoleBody,
    ): Response<Unit>

    @POST("groups/change_owners")
    suspend fun changeOwner(@Body body: ChangeOwnersBody): Response<Unit>

    @POST("groups/{id}/memberships/update")
    suspend fun updateNickname(@Path("id") id: String, @Body body: NicknameBody): Response<Unit>

    @POST("groups/{id}/share_link/reset")
    suspend fun resetShareLink(@Path("id") id: String): Response<Unit>

    @GET("groups/{id}/pending_memberships")
    suspend fun pendingMembers(@Path("id") id: String): Envelope<JsonElement>

    @POST("groups/{id}/members/approvals")
    suspend fun approveMembers(@Path("id") id: String, @Body body: ApprovalBody): Response<Unit>

    @GET("groups/former")
    suspend fun formerGroups(): Envelope<JsonElement>

    @POST("https://v2.groupme.com/groups/{id}/memberships/activate")
    suspend fun rejoinGroup(@Path("id") id: String): Response<Unit>

    @POST("groups/{id}/join")
    suspend fun joinGroup(@Path("id") id: String, @Body body: JoinBody): Response<Unit>

    // ---- read state, pinned chats, profile

    /** Moves your read cursor in a conversation (group id, or "a+b" for a direct chat). Replies 202. */
    @POST("https://api.groupme.com/v4/read_receipts/{conv}")
    suspend fun readReceipt(@Path("conv", encoded = true) conv: String, @Body body: ReadReceiptBody): Response<Unit>

    /** The v3 twin of [readReceipt]; no body, marks the conversation read up to its newest message. */
    @POST("conversations/{conv}/read_receipt")
    suspend fun readReceiptV3(@Path("conv", encoded = true) conv: String): Response<Unit>

    /** Every conversation's read position in one call: receipts[].conversation_id / last_read_message_id. */
    @GET("https://api.groupme.com/v4/read_receipts")
    suspend fun readReceipts(): Envelope<ReceiptsResp>

    @GET("https://api.groupme.com/v4/pinned_conversations")
    suspend fun pinnedConversations(): Envelope<PinnedIdsResp>

    @PUT("https://api.groupme.com/v4/pinned_conversations")
    suspend fun pinConversations(@Body body: PinnedConversationsBody): Response<Unit>

    @POST("https://v2.groupme.com/users/{id}")
    suspend fun updateProfile(@Path("id") id: String, @Body body: ProfileBody): Response<Unit>

    // ---- ban / unban (v2 host)

    @POST("https://v2.groupme.com/groups/{id}/memberships/{membershipId}/destroy")
    suspend fun banMember(
        @Path("id") id: String,
        @Path("membershipId") membershipId: String,
        @Query("force") force: Boolean = true,
    ): Response<Unit>

    @POST("https://v2.groupme.com/groups/{id}/memberships/{membershipId}/activate")
    suspend fun unbanMember(@Path("id") id: String, @Path("membershipId") membershipId: String): Response<Unit>

    @GET("groups/{id}/members")
    suspend fun inactiveMembers(@Path("id") id: String, @Query("filter") filter: String = "inactive"): Envelope<JsonElement>

    // ---- polls

    @POST("poll/{conv}")
    suspend fun createPoll(@Path("conv", encoded = true) conv: String, @Body body: CreatePollBody): Response<Unit>

    @GET("poll/{conv}/{id}")
    suspend fun poll(@Path("conv", encoded = true) conv: String, @Path("id") id: String): Envelope<JsonElement>

    /** The vote is the option id in the path; there is no body. */
    @POST("poll/{conv}/{id}/{option}")
    suspend fun votePoll(
        @Path("conv", encoded = true) conv: String,
        @Path("id") id: String,
        @Path("option") optionId: String,
    ): Response<Unit>

    @POST("poll/{conv}/{id}/end")
    suspend fun endPoll(@Path("conv", encoded = true) conv: String, @Path("id") id: String): Response<Unit>

    // ---- events

    @GET("conversations/{conv}/events/list")
    suspend fun events(@Path("conv", encoded = true) conv: String, @Query("limit") limit: Int = 100): Envelope<JsonElement>

    @POST("conversations/{conv}/events/create")
    suspend fun createEvent(@Path("conv", encoded = true) conv: String, @Body body: CreateEventBody): Response<Unit>

    @DELETE("conversations/{conv}/events/delete")
    suspend fun deleteEvent(@Path("conv", encoded = true) conv: String, @Query("event_id") eventId: String): Response<Unit>

    @POST("conversations/{conv}/events/rsvp")
    suspend fun rsvp(
        @Path("conv", encoded = true) conv: String,
        @Query("event_id") eventId: String,
        @Query("going") going: Boolean,
    ): Response<Unit>

    @DELETE("conversations/{conv}/events/rsvp/delete")
    suspend fun deleteRsvp(@Path("conv", encoded = true) conv: String, @Query("event_id") eventId: String): Response<Unit>

    // ---- topics

    @GET("groups/{id}/subgroups")
    suspend fun topics(@Path("id") id: String): Envelope<JsonElement>

    @POST("groups/{id}/subgroups")
    suspend fun createTopic(@Path("id") id: String, @Body body: TopicBody): Response<Unit>

    @PUT("groups/{id}/subgroups/{topicId}")
    suspend fun renameTopic(@Path("id") id: String, @Path("topicId") topicId: String, @Body body: TopicBody): Response<Unit>

    @DELETE("groups/{id}/subgroups/{topicId}")
    suspend fun deleteTopic(@Path("id") id: String, @Path("topicId") topicId: String): Response<Unit>

    @POST("groups/{id}/subgroups/{topicId}/mute")
    suspend fun muteTopic(@Path("id") id: String, @Path("topicId") topicId: String, @Body body: MuteBody): Response<Unit>

    @POST("groups/{id}/subgroups/{topicId}/unmute")
    suspend fun unmuteTopic(@Path("id") id: String, @Path("topicId") topicId: String): Response<Unit>

    // ---- gallery and albums

    @GET("conversations/{conv}/gallery")
    suspend fun gallery(@Path("conv", encoded = true) conv: String, @Query("acceptFiles") acceptFiles: Boolean = true): Envelope<JsonElement>

    @POST("conversations/{conv}/albums/create")
    suspend fun createAlbum(@Path("conv", encoded = true) conv: String, @Body body: TitleBody): Response<Unit>

    @POST("https://image.groupme.com/pictures")
    suspend fun upload(@Body body: RequestBody): UploadResp
}
