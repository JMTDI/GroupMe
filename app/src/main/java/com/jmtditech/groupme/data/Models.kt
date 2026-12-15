package com.jmtditech.groupme.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Envelope<T>(val response: T? = null, val meta: Meta? = null)

@Serializable
data class Meta(val code: Int? = null, val errors: List<String>? = null)

@Serializable
data class UserDto(
    val id: String,
    val name: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

@Serializable
data class Attachment(
    val type: String = "",
    val url: String? = null,
    @SerialName("poll_id") val pollId: String? = null,
)

@Serializable
data class PreviewDto(
    val nickname: String? = null,
    val text: String? = null,
    val attachments: List<Attachment> = emptyList(),
)

@Serializable
data class GroupMsgInfo(
    val count: Int = 0,
    @SerialName("last_message_id") val lastMessageId: String? = null,
    @SerialName("last_message_created_at") val lastMessageCreatedAt: Long = 0,
    val preview: PreviewDto? = null,
)

@Serializable
data class MemberDto(
    /** Membership id (not the user id); needed to remove a member / leave a group. */
    val id: String? = null,
    @SerialName("user_id") val userId: String,
    val nickname: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    val roles: List<String> = emptyList(),
)

@Serializable
data class GroupDto(
    val id: String,
    val name: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    val description: String? = null,
    @SerialName("share_url") val shareUrl: String? = null,
    @SerialName("creator_user_id") val creatorUserId: String? = null,
    @SerialName("created_at") val createdAt: Long = 0,
    @SerialName("updated_at") val updatedAt: Long = 0,
    val messages: GroupMsgInfo? = null,
    val members: List<MemberDto> = emptyList(),
    @SerialName("unread_count") val unreadCount: Int? = null,
)

@Serializable
data class ChatDto(
    @SerialName("updated_at") val updatedAt: Long = 0,
    @SerialName("last_message") val lastMessage: MessageDto? = null,
    @SerialName("other_user") val otherUser: UserDto,
    @SerialName("unread_count") val unreadCount: Int? = null,
)

@Serializable
data class ReactionDto(
    val code: String? = null,
    val type: String? = null,
    @SerialName("user_ids") val userIds: List<String> = emptyList(),
)

/** The message's full reaction list after reacting. */
@Serializable
data class ReactionsResp(val reactions: List<ReactionDto> = emptyList())

/** Used for both group messages and direct messages (and push payloads). */
@Serializable
data class MessageDto(
    val id: String,
    @SerialName("created_at") val createdAt: Long = 0,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("sender_id") val senderId: String? = null,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("recipient_id") val recipientId: String? = null,
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val text: String? = null,
    val system: Boolean = false,
    @SerialName("favorited_by") val favoritedBy: List<String> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val reactions: List<ReactionDto> = emptyList(),
) {
    val sender: String get() = senderId ?: userId ?: ""
}

@Serializable
data class GroupMessagesResp(val count: Int = 0, val messages: List<MessageDto> = emptyList())

@Serializable
data class DmResp(
    val count: Int = 0,
    @SerialName("direct_messages") val directMessages: List<MessageDto> = emptyList(),
)

@Serializable
data class OutMessage(
    @SerialName("source_guid") val sourceGuid: String,
    val text: String,
    val attachments: List<Attachment> = emptyList(),
)

@Serializable
data class SendGroupBody(val message: OutMessage)

@Serializable
data class OutDm(
    @SerialName("source_guid") val sourceGuid: String,
    @SerialName("recipient_id") val recipientId: String,
    val text: String,
    val attachments: List<Attachment> = emptyList(),
)

@Serializable
data class SendDmBody(@SerialName("direct_message") val directMessage: OutDm)

@Serializable
data class SendGroupResp(val message: MessageDto? = null)

@Serializable
data class SendDmResp(@SerialName("direct_message") val directMessage: MessageDto? = null)

@Serializable
data class UploadResp(val payload: UploadPayload? = null)

@Serializable
data class UploadPayload(
    val url: String? = null,
    @SerialName("picture_url") val pictureUrl: String? = null,
)

@Serializable
data class CreateGroupBody(
    val name: String,
    val description: String? = null,
    val share: Boolean = false,
)

@Serializable
data class MemberAdd(
    val nickname: String,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("phone_number") val phoneNumber: String? = null,
    val email: String? = null,
)

@Serializable
data class AddMembersBody(val members: List<MemberAdd>)

/** Observed edit body: bare text and attachments, not wrapped in "message". */
@Serializable
data class EditMessageBody(val text: String, val attachments: List<Attachment>? = null)

@Serializable
data class LikeIcon(val type: String, val code: String)

@Serializable
data class ReactionBody(@SerialName("like_icon") val likeIcon: LikeIcon)

@Serializable
data class UpdateGroupBody(val name: String? = null, val description: String? = null)

@Serializable
data class RoleBody(val role: String)

@Serializable
data class OwnerChange(@SerialName("group_id") val groupId: String, @SerialName("owner_id") val ownerId: String)

@Serializable
data class ChangeOwnersBody(val requests: List<OwnerChange>)

@Serializable
data class NicknameChange(val nickname: String)

@Serializable
data class NicknameBody(val membership: NicknameChange)

/** Minutes; left out entirely (an empty body) to mute "always", as the official app does. */
@Serializable
data class MuteBody(val duration: Int? = null)

@Serializable
data class ApprovalBody(val approval: String, @SerialName("membership_ids") val membershipIds: List<Long>)

@Serializable
data class JoinBody(@SerialName("share_token") val shareToken: String)

@Serializable
data class ReadReceiptBody(@SerialName("last_read_message_id") val lastReadMessageId: String)

@Serializable
data class Receipt(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("last_read_message_id") val lastReadMessageId: String? = null,
)

@Serializable
data class ReceiptsResp(val receipts: List<Receipt> = emptyList())

@Serializable
data class PinnedIdsResp(@SerialName("pinned_conversation_ids") val ids: List<String> = emptyList())

/** Group ids and "a+b" direct-chat keys, mixed in one list. */
@Serializable
data class PinnedConversationsBody(@SerialName("pinned_conversation_ids") val ids: List<String>)

@Serializable
data class ProfileName(val name: String)

@Serializable
data class ProfileBody(val user: ProfileName)

@Serializable
data class PollOptionBody(val title: String)

@Serializable
data class CreatePollBody(
    val subject: String,
    val options: List<PollOptionBody>,
    val expiration: Long,
    val type: String,
    val visibility: String,
)

@Serializable
data class CreateEventBody(
    val name: String,
    @SerialName("start_at") val startAt: String,
    @SerialName("end_at") val endAt: String,
    @SerialName("is_all_day") val isAllDay: Boolean,
    @SerialName("end_at_set") val endAtSet: Boolean,
    val timezone: String,
    val description: String? = null,
    @SerialName("scheduled_call") val scheduledCall: Boolean,
    val reminders: List<Int>,
)

@Serializable
data class TopicBody(val topic: String, val description: String = "")

@Serializable
data class TitleBody(val title: String)
