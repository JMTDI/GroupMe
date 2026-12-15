package com.jmtditech.groupme.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.util.UUID

class Repository(
    private val api: GroupMeApi,
    private val db: AppDatabase,
    private val prefs: Prefs,
    private val ctx: Context,
    private val json: Json,
) {
    companion object {
        const val GROUP = 0
        const val DM = 1
    }

    val myId: String get() = prefs.userId

    // ---------------------------------------------------------------- auth

    suspend fun signIn(token: String) {
        prefs.setTokenTemp(token)
        try {
            val me = api.me().response ?: error("Unexpected response from GroupMe")
            prefs.saveSession(token, me.id, me.name ?: "")
        } catch (e: Exception) {
            prefs.setTokenTemp(null)
            if (e is HttpException && e.code() == 401) {
                throw IllegalStateException(
                    "GroupMe rejected this token (401). Check it for typos (it is case-sensitive) or copy a fresh one from dev.groupme.com."
                )
            }
            throw e
        }
    }

    // ------------------------------------------------------- conversations

    private suspend fun <T> pages(fetch: suspend (Int) -> List<T>): List<T> {
        val out = mutableListOf<T>()
        for (p in 1..5) {
            val r = fetch(p)
            out += r
            if (r.size < 50) break
        }
        return out
    }

    suspend fun refreshConversations() = withContext(Dispatchers.IO) {
        val existing = db.conversations().getAll().associateBy { it.convKey }
        val groups = pages { api.groups(it, 50).response.orEmpty() }
        val chats = pages { api.chats(it, 50).response.orEmpty() }

        val openKey = if (AppState.foreground) AppState.openConvKey else null
        // Read positions and pinned chats come from their own endpoints; if either fails keep what we had.
        val receipts = runCatching { api.readReceipts().response?.receipts.orEmpty() }.getOrNull()
            ?.associate { it.conversationId to it.lastReadMessageId }
        val pinnedKeys = runCatching { api.pinnedConversations().response?.ids }.getOrNull()?.map { id ->
            if ('+' in id) "d:" + id.split('+').first { it != myId } else "g:$id"
        }?.toSet()
        // Like the official app: with no server count, count the stored messages after the read cursor.
        suspend fun unreadOf(key: String, convId: String, lastId: String?, lastIsMine: Boolean, server: Int?, old: Int?): Int {
            if (key == openKey) return 0
            if (server != null) return server
            val read = receipts?.get(convId)
            return if (lastId != null && read != null) {
                if (read == lastId || lastIsMine) 0
                else maxOf(db.messages().countUnreadAfter(key, read, myId), 1)
            } else old ?: 0
        }
        val list = groups.map { g ->
            val key = "g:${g.id}"
            val p = g.messages?.preview
            val preview = when {
                p == null -> ""
                !p.text.isNullOrBlank() -> (p.nickname?.let { "$it: " } ?: "") + p.text
                p.attachments.isNotEmpty() -> (p.nickname?.let { "$it: " } ?: "") + "[attachment]"
                else -> ""
            }
            val old = existing[key]
            ConversationEntity(
                convKey = key, type = GROUP, targetId = g.id,
                name = g.name ?: "Group", imageUrl = g.imageUrl, lastText = preview,
                lastAt = g.messages?.lastMessageCreatedAt?.takeIf { it > 0 } ?: g.updatedAt,
                muted = old?.muted ?: false, pinned = pinnedKeys?.contains(key) ?: old?.pinned ?: false,
                unread = unreadOf(key, g.id, g.messages?.lastMessageId, false, g.unreadCount, old?.unread),
            )
        } + chats.map { c ->
            val key = "d:${c.otherUser.id}"
            val old = existing[key]
            val last = c.lastMessage
            ConversationEntity(
                convKey = key, type = DM, targetId = c.otherUser.id,
                name = c.otherUser.name ?: "Direct chat",
                imageUrl = c.otherUser.avatarUrl ?: c.otherUser.imageUrl,
                lastText = last?.let { it.text?.takeIf { t -> t.isNotBlank() } ?: if (it.attachments.isNotEmpty()) "[image]" else "" } ?: "",
                lastAt = last?.createdAt ?: c.updatedAt,
                muted = old?.muted ?: false, pinned = pinnedKeys?.contains(key) ?: old?.pinned ?: false,
                unread = unreadOf(
                    key, listOf(myId, c.otherUser.id).sortedBy { it.toLongOrNull() ?: 0L }.joinToString("+"),
                    last?.id, last?.sender == myId, c.unreadCount, old?.unread,
                ),
                // Hidden locally until a newer message shows up.
                hiddenAt = old?.hiddenAt?.takeIf { it > 0 && (last?.createdAt ?: c.updatedAt) <= it } ?: 0,
            )
        }
        db.conversations().upsertAll(list)
        val me = myId
        val contacts = (
            chats.map {
                ContactEntity("u:${it.otherUser.id}", it.otherUser.id, it.otherUser.name.orEmpty(), it.otherUser.avatarUrl ?: it.otherUser.imageUrl)
            } + groups.flatMap { g ->
                g.members.map { ContactEntity("u:${it.userId}", it.userId, it.nickname.orEmpty(), it.imageUrl) }
            }
            )
            .filter { !it.userId.isNullOrBlank() && it.userId != me }
            .distinctBy { it.contactKey }
        db.contacts().upsertAll(contacts)
        val keys = list.map { it.convKey }
        if (keys.isNotEmpty()) db.conversations().deleteNotIn(keys)
    }

    /** Muting is always applied on this device; for groups GroupMe is asked to mute your membership too. */
    suspend fun setMuted(c: ConversationEntity, muted: Boolean) = withContext(Dispatchers.IO) {
        db.conversations().setMuted(c.convKey, muted)
        if (c.type == GROUP) {
            val r = if (muted) api.muteGroup(c.targetId, MuteBody()) else api.unmuteGroup(c.targetId)
            if (!r.isSuccessful) error("Muted on this device only: GroupMe answered HTTP ${r.code()}")
        }
    }

    suspend fun markAllRead() = withContext(Dispatchers.IO) {
        val r = api.markAllRead()
        db.conversations().markAllRead()
        androidx.core.app.NotificationManagerCompat.from(ctx).cancelAll()
        if (!r.isSuccessful) error("Marked read on this device only: GroupMe answered HTTP ${r.code()}")
    }

    suspend fun clearHistory(c: ConversationEntity) = withContext(Dispatchers.IO) {
        val r = if (c.type == GROUP) api.clearGroupHistory(c.targetId) else api.clearDirectHistory(c.targetId)
        if (!r.isSuccessful) throw HttpException(r)
        db.messages().deleteFor(c.convKey)
        db.conversations().bump(c.convKey, "", System.currentTimeMillis() / 1000, 0)
    }

    suspend fun block(c: ConversationEntity, blocked: Boolean) = withContext(Dispatchers.IO) {
        val r = if (blocked) api.block(myId, c.targetId) else api.unblock(myId, c.targetId)
        if (!r.isSuccessful) throw HttpException(r)
    }

    // ------------------------------------------------------------ messages

    private fun encodeReactions(list: List<ReactionDto>): String = list.filter { !it.code.isNullOrBlank() }
        .joinToString("\n") { "${it.code}\t${it.userIds.joinToString(",")}" }

    private fun MessageDto.toEntity(convKey: String): MessageEntity {
        val imgs = attachments.filter { it.type == "image" && !it.url.isNullOrBlank() }.mapNotNull { it.url }
        var body = text.orEmpty()
        if (body.isBlank() && imgs.isEmpty() && attachments.isNotEmpty()) body = "[${attachments.first().type.ifBlank { "attachment" }}]"
        return MessageEntity(
            id = id, convKey = convKey, createdAt = createdAt, senderId = sender,
            name = name.orEmpty(), avatarUrl = avatarUrl, text = body,
            images = imgs.joinToString("\n"), likedBy = favoritedBy.joinToString(","), system = system,
            pollId = attachments.firstOrNull { it.type == "poll" }?.pollId,
            reactions = encodeReactions(reactions),
        )
    }

    private suspend fun fetch(c: ConversationEntity, beforeId: String?, afterId: String?, limit: Int): List<MessageDto> {
        if (c.type == GROUP) {
            val r = api.groupMessages(c.targetId, limit, beforeId, afterId)
            if (r.code() == 304) return emptyList()
            if (!r.isSuccessful) throw HttpException(r)
            return r.body()?.response?.messages.orEmpty()
        }
        val r = api.directMessages(c.targetId, beforeId, afterId)
        if (r.code() == 304) return emptyList()
        if (!r.isSuccessful) throw HttpException(r)
        return r.body()?.response?.directMessages.orEmpty()
    }

    /** Insert without touching unread counts (history, or messages the user is looking at). */
    private suspend fun store(convKey: String, dtos: List<MessageDto>) {
        if (dtos.isEmpty()) return
        db.messages().insertAll(dtos.map { it.toEntity(convKey) })
    }

    /** Insert live messages, bump the conversation, and return newly seen incoming ones. */
    private suspend fun ingestLive(convKey: String, dtos: List<MessageDto>): List<MessageEntity> {
        if (dtos.isEmpty()) return emptyList()
        val entities = dtos.map { it.toEntity(convKey) }
        val known = db.messages().existing(entities.map { it.id }).toSet()
        db.messages().insertAll(entities)
        val incoming = entities.filter { it.id !in known && it.senderId != myId && !it.system }
        val newest = entities.maxWith(compareBy({ it.createdAt }, { it.id }))
        val open = AppState.foreground && AppState.openConvKey == convKey
        db.conversations().bump(convKey, newest.preview(), newest.createdAt, if (open) 0 else incoming.size)
        return incoming
    }

    private suspend fun forwardFrom(c: ConversationEntity, startId: String): List<MessageDto> {
        val out = mutableListOf<MessageDto>()
        var cursor = startId
        var rounds = 0
        while (rounds++ < 5) {
            val page = fetch(c, null, cursor, 100)
            if (page.isEmpty()) break
            out += page
            val next = page.maxWith(compareBy({ it.createdAt }, { it.id })).id
            if (next == cursor) break
            cursor = next
            if (page.size < 20) break
        }
        return out
    }

    /** Called when a chat is opened: load the latest page or catch up from the newest stored message. */
    suspend fun refreshMessages(c: ConversationEntity) = withContext(Dispatchers.IO) {
        val newest = db.messages().newest(c.convKey)
        val dtos = if (newest == null) fetch(c, null, null, 50) else forwardFrom(c, newest.id)
        store(c.convKey, dtos)
    }

    /** Returns the number of messages fetched, or -1 if nothing is stored yet. */
    suspend fun loadOlder(c: ConversationEntity): Int = withContext(Dispatchers.IO) {
        val oldest = db.messages().oldest(c.convKey) ?: return@withContext -1
        val page = fetch(c, oldest.id, null, 50)
        store(c.convKey, page)
        page.size
    }

    /**
     * Refresh the conversation list and fetch messages for conversations with new activity.
     * Returns convKeys that received new incoming messages (for notifications).
     */
    suspend fun pollOnce(): List<String> = withContext(Dispatchers.IO) {
        val before = db.conversations().getAll().associate { it.convKey to it.lastAt }
        refreshConversations()
        if (before.isEmpty()) return@withContext emptyList()
        val notify = mutableListOf<String>()
        for (c in db.conversations().getAll()) {
            val prev = before[c.convKey] ?: 0L
            if (c.lastAt <= prev) continue
            val newest = db.messages().newest(c.convKey)
            val dtos = if (newest == null) fetch(c, null, null, 50) else forwardFrom(c, newest.id)
            val (newer, older) = dtos.partition { it.createdAt > prev }
            store(c.convKey, older)
            if (ingestLive(c.convKey, newer).isNotEmpty()) notify += c.convKey
        }
        notify
    }

    // -------------------------------------------------------------- sending

    suspend fun uploadImage(uri: Uri): String = withContext(Dispatchers.IO) {
        val cr = ctx.contentResolver
        val mime = cr.getType(uri) ?: "image/jpeg"
        val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: error("Cannot read the selected image")
        require(bytes.size <= 15_000_000) { "Image is too large (15 MB max)" }
        val resp = api.upload(bytes.toRequestBody(mime.toMediaType()))
        resp.payload?.pictureUrl ?: resp.payload?.url ?: error("Image upload failed")
    }

    suspend fun send(c: ConversationEntity, text: String, imageUri: Uri?) = withContext(Dispatchers.IO) {
        val url = imageUri?.let { uploadImage(it) }
        val atts = if (url != null) listOf(Attachment("image", url)) else emptyList()
        val guid = UUID.randomUUID().toString()
        val sent: MessageDto? = if (c.type == GROUP) {
            api.sendGroup(c.targetId, SendGroupBody(OutMessage(guid, text, atts))).response?.message
        } else {
            api.sendDm(SendDmBody(OutDm(guid, c.targetId, text, atts))).response?.directMessage
        }
        val dto = sent ?: error("GroupMe did not accept the message")
        val entity = dto.toEntity(c.convKey)
        db.messages().insertAll(listOf(entity))
        // A new direct chat only exists locally until the first message is sent; make sure it has a row.
        if (db.conversations().get(c.convKey) == null) {
            db.conversations().upsertAll(listOf(c.copy(lastText = entity.preview(), lastAt = entity.createdAt)))
        } else {
            db.conversations().bump(c.convKey, entity.preview(), entity.createdAt, 0)
        }
    }

    // --------------------------------------------------- new chats

    /** Opens (or prepares) a direct chat with [contact]; it becomes real on the first message. */
    suspend fun startDirect(contact: ContactEntity): ConversationEntity = withContext(Dispatchers.IO) {
        val uid = contact.userId ?: error("This contact has no GroupMe account yet")
        val key = "d:$uid"
        db.conversations().get(key)?.let { existing ->
            if (existing.hiddenAt == 0L) return@withContext existing
            existing.copy(hiddenAt = 0).also { db.conversations().upsertAll(listOf(it)) }
        } ?: ConversationEntity(
            convKey = key, type = DM, targetId = uid,
            name = contact.name.ifBlank { "Direct chat" }, imageUrl = contact.imageUrl,
            lastText = "", lastAt = 0,
        ).also { db.conversations().upsertAll(listOf(it)) }
    }

    // ------------------------------------------------ leaving / deleting

    private suspend fun removeLocal(key: String) {
        db.conversations().delete(key)
        db.messages().deleteFor(key)
        androidx.core.app.NotificationManagerCompat.from(ctx).cancel(key.hashCode())
    }

    /**
     * Groups: leave (or, creator only, delete for everyone). Direct chats: deleted through DELETE /chats/{id};
     * they are also hidden in this app until a newer message arrives.
     */
    suspend fun removeConversation(c: ConversationEntity, forEveryone: Boolean) = withContext(Dispatchers.IO) {
        if (c.type == DM) {
            val r = api.deleteChat(c.targetId)
            if (!r.isSuccessful && r.code() != 404 && r.code() != 405) throw HttpException(r)
            db.conversations().hide(c.convKey, System.currentTimeMillis() / 1000)
            db.messages().deleteFor(c.convKey)
            androidx.core.app.NotificationManagerCompat.from(ctx).cancel(c.convKey.hashCode())
        } else if (forEveryone) {
            val r = api.destroyGroup(c.targetId)
            when {
                r.code() == 403 || r.code() == 401 -> error("Only the group's creator can delete it for everyone.")
                !r.isSuccessful -> throw HttpException(r)
            }
            removeLocal(c.convKey)
        } else {
            val g = api.group(c.targetId).response ?: error("Could not load the group")
            if (g.creatorUserId != null && g.creatorUserId == myId) {
                error("You created this group, so you can't leave it. Delete it for everyone instead.")
            }
            val membershipId = g.members.firstOrNull { it.userId == myId }?.id ?: error("Could not find your membership")
            var r = api.leaveGroup(c.targetId, membershipId)
            if (!r.isSuccessful) r = api.removeMember(c.targetId, membershipId)
            if (!r.isSuccessful) throw HttpException(r)
            removeLocal(c.convKey)
        }
    }

    // ------------------------------------------------------ contacts

    /** GroupMe wants phone numbers like "+1 2025550123". */
    private fun normalizePhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.length == 10 -> "+1 $digits"
            digits.length == 11 && digits.startsWith("1") -> "+1 ${digits.substring(1)}"
            raw.trim().startsWith("+") -> "+$digits"
            else -> digits
        }
    }

    /** Saves a contact by phone number or email (anything containing '@' is treated as an email). */
    suspend fun saveContact(name: String, phoneOrEmail: String) = withContext(Dispatchers.IO) {
        val v = phoneOrEmail.trim()
        val c = if ('@' in v) {
            ContactEntity("e:${v.lowercase()}", null, name.trim(), null, null, v, true)
        } else {
            val p = normalizePhone(v)
            require(p.count { it.isDigit() } >= 7) { "Enter a valid phone number or email" }
            ContactEntity("p:$p", null, name.trim(), null, p, null, true)
        }
        db.contacts().upsertAll(listOf(c))
    }

    suspend fun deleteContact(key: String) = withContext(Dispatchers.IO) { db.contacts().delete(key) }

    /** Imports names with phone numbers / emails from the phone's address book (needs READ_CONTACTS). */
    suspend fun importPhoneContacts(): Int = withContext(Dispatchers.IO) {
        val cr = ctx.contentResolver
        val out = LinkedHashMap<String, ContactEntity>()
        val nameCol = android.provider.ContactsContract.Contacts.DISPLAY_NAME
        cr.query(
            android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(nameCol, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null,
        )?.use { cur ->
            while (cur.moveToNext()) {
                val name = cur.getString(0).orEmpty().trim()
                val num = cur.getString(1).orEmpty()
                if (name.isBlank() || num.count { it.isDigit() } < 7) continue
                val p = normalizePhone(num)
                out.putIfAbsent("p:$p", ContactEntity("p:$p", null, name, null, p, null, true))
            }
        }
        cr.query(
            android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(nameCol, android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS),
            null, null, null,
        )?.use { cur ->
            while (cur.moveToNext()) {
                val name = cur.getString(0).orEmpty().trim()
                val mail = cur.getString(1).orEmpty().trim()
                if (name.isBlank() || '@' !in mail) continue
                out.putIfAbsent("e:${mail.lowercase()}", ContactEntity("e:${mail.lowercase()}", null, name, null, null, mail, true))
            }
        }
        db.contacts().upsertAll(out.values.toList())
        out.size
    }

    class CreateResult(val conv: ConversationEntity, val memberError: String?)

    suspend fun createGroup(
        name: String,
        description: String,
        members: List<ContactEntity>,
        extras: List<String>,
    ): CreateResult = withContext(Dispatchers.IO) {
        val g = api.createGroup(CreateGroupBody(name, description.ifBlank { null })).response
            ?: error("GroupMe did not create the group")
        val conv = ConversationEntity(
            convKey = "g:${g.id}", type = GROUP, targetId = g.id, name = g.name ?: name,
            imageUrl = g.imageUrl, lastText = "",
            lastAt = maxOf(g.createdAt, System.currentTimeMillis() / 1000),
        )
        db.conversations().upsertAll(listOf(conv))

        val adds = members.map {
            val byId = it.userId != null
            MemberAdd(
                nickname = it.name.ifBlank { "Member" },
                userId = it.userId,
                phoneNumber = if (byId) null else it.phone,
                email = if (byId) null else it.email,
            )
        } +
            extras.map { e ->
                if ('@' in e) MemberAdd(nickname = e.substringBefore('@'), email = e)
                else MemberAdd(nickname = e, phoneNumber = e)
            }
        var memberError: String? = null
        if (adds.isNotEmpty()) {
            try {
                val r = api.addMembers(g.id, AddMembersBody(adds))
                if (!r.isSuccessful) memberError = "HTTP ${r.code()}"
            } catch (e: Exception) {
                memberError = e.message ?: "unknown error"
            }
        }
        CreateResult(conv, memberError)
    }

    private fun likeConversationId(c: ConversationEntity): String =
        if (c.type == GROUP) c.targetId
        else listOf(myId, c.targetId).sortedBy { it.toLongOrNull() ?: 0L }.joinToString("+")

    suspend fun toggleLike(c: ConversationEntity, m: MessageEntity) = withContext(Dispatchers.IO) {
        val likes = m.likeList().toMutableList()
        val liked = myId in likes
        val r = if (liked) api.unlike(likeConversationId(c), m.id) else api.like(likeConversationId(c), m.id)
        if (!r.isSuccessful) throw HttpException(r)
        if (liked) likes.remove(myId) else likes.add(myId)
        db.messages().setLikes(m.id, likes.joinToString(","))
    }

    // ------------------------------------------------ message actions

    private fun ensureOk(r: retrofit2.Response<Unit>) {
        if (!r.isSuccessful) throw HttpException(r)
    }

    suspend fun editMessage(m: MessageEntity, text: String) = withContext(Dispatchers.IO) {
        val c = db.conversations().get(m.convKey) ?: error("Conversation not found")
        // GroupMe may treat an empty attachment list as "remove them", so only send it for text-only messages.
        val body = EditMessageBody(text, if (m.images.isBlank() && m.pollId == null) emptyList() else null)
        ensureOk(
            if (c.type == GROUP) api.editGroupMessage(c.targetId, m.id, body)
            else api.editDirectMessage(likeConversationId(c), m.id, body)
        )
        db.messages().setText(m.id, text)
    }

    suspend fun deleteMessage(c: ConversationEntity, m: MessageEntity) = withContext(Dispatchers.IO) {
        ensureOk(api.deleteMessage(likeConversationId(c), m.id))
        db.messages().delete(m.id)
    }

    suspend fun setPinned(c: ConversationEntity, m: MessageEntity, pinned: Boolean) = withContext(Dispatchers.IO) {
        val conv = likeConversationId(c)
        ensureOk(if (pinned) api.pinMessage(conv, m.id) else api.unpinMessage(conv, m.id))
    }

    suspend fun pinned(c: ConversationEntity): List<MessageEntity> = withContext(Dispatchers.IO) {
        val body = if (c.type == GROUP) api.pinnedGroup(c.targetId) else api.pinnedDirect(c.targetId)
        body.response.objects().mapNotNull {
            runCatching { json.decodeFromJsonElement(MessageDto.serializer(), it) }.getOrNull()?.toEntity(c.convKey)
        }
    }

    suspend fun react(c: ConversationEntity, m: MessageEntity, emoji: String) = withContext(Dispatchers.IO) {
        val all = api.react(likeConversationId(c), m.id, ReactionBody(LikeIcon("unicode", emoji))).response?.reactions
        if (all != null) db.messages().setReactions(m.id, encodeReactions(all))
    }

    /** Reactions arrive inside the message itself; one readable line each, e.g. "👍 3 (you)". */
    fun reactions(m: MessageEntity): List<String> = m.reactions.lines().filter { it.isNotBlank() }.map { line ->
        val emoji = line.substringBefore('\t')
        val ids = line.substringAfter('\t', "").split(',').filter { it.isNotBlank() }
        "$emoji ${ids.size}" + if (myId in ids) " (you)" else ""
    }

    // --------------------------------------------------- group management

    class NamedItem(val id: String, val label: String)

    suspend fun groupDetails(c: ConversationEntity): GroupDto = withContext(Dispatchers.IO) {
        api.group(c.targetId).response ?: error("Could not load the group")
    }

    suspend fun renameGroup(c: ConversationEntity, name: String) = withContext(Dispatchers.IO) {
        ensureOk(api.updateGroup(c.targetId, UpdateGroupBody(name = name)))
        db.conversations().rename(c.convKey, name)
    }

    suspend fun setNickname(c: ConversationEntity, nickname: String) = withContext(Dispatchers.IO) {
        ensureOk(api.updateNickname(c.targetId, NicknameBody(NicknameChange(nickname))))
    }

    suspend fun setAdmin(c: ConversationEntity, membershipId: String, admin: Boolean) = withContext(Dispatchers.IO) {
        ensureOk(api.updateMemberRole(c.targetId, membershipId, RoleBody(if (admin) "admin" else "user")))
    }

    suspend fun removeMember(c: ConversationEntity, membershipId: String) = withContext(Dispatchers.IO) {
        ensureOk(api.removeMember(c.targetId, membershipId))
    }

    suspend fun transferOwnership(c: ConversationEntity, newOwnerUserId: String) = withContext(Dispatchers.IO) {
        ensureOk(api.changeOwner(ChangeOwnersBody(listOf(OwnerChange(c.targetId, newOwnerUserId)))))
    }

    suspend fun resetShareLink(c: ConversationEntity): String? = withContext(Dispatchers.IO) {
        ensureOk(api.resetShareLink(c.targetId))
        api.group(c.targetId).response?.shareUrl
    }

    suspend fun pendingMembers(c: ConversationEntity): List<NamedItem> = withContext(Dispatchers.IO) {
        api.pendingMembers(c.targetId).response.objects().mapNotNull { o ->
            val id = o.str("id") ?: o.str("membership_id") ?: return@mapNotNull null
            val label = o.str("nickname") ?: o.str("name")
                ?: (o["user"] as? JsonObject)?.str("name") ?: id
            NamedItem(id, label)
        }
    }

    suspend fun answerPending(c: ConversationEntity, membershipId: String, approve: Boolean) = withContext(Dispatchers.IO) {
        val id = membershipId.toLongOrNull() ?: error("Bad membership id")
        ensureOk(api.approveMembers(c.targetId, ApprovalBody(if (approve) "approve" else "deny", listOf(id))))
    }

    suspend fun formerGroups(): List<GroupDto> = withContext(Dispatchers.IO) {
        api.formerGroups().response.objects().mapNotNull {
            runCatching { json.decodeFromJsonElement(GroupDto.serializer(), it) }.getOrNull()
        }
    }

    suspend fun rejoinGroup(id: String) = withContext(Dispatchers.IO) {
        ensureOk(api.rejoinGroup(id))
        refreshConversations()
    }

    /** Accepts a share link such as https://groupme.com/join_group/<id>/<token>; returns the new chat's key. */
    suspend fun joinByLink(link: String): String = withContext(Dispatchers.IO) {
        val m = Regex("join_group/(\\d+)/([A-Za-z0-9]+)").find(link) ?: error("That doesn't look like a GroupMe invite link")
        val (id, token) = m.destructured
        ensureOk(api.joinGroup(id, JoinBody(token)))
        refreshConversations()
        "g:$id"
    }

    /** The first array of objects in a response, whether it is the response itself or nested one level down. */
    private fun JsonElement?.objects(): List<JsonObject> = when (this) {
        is JsonArray -> filterIsInstance<JsonObject>()
        is JsonObject -> values.firstNotNullOfOrNull { it as? JsonArray }?.filterIsInstance<JsonObject>().orEmpty()
        else -> emptyList()
    }

    // ------------------------------------- read receipts, pinned chats, profile

    private fun conversationIdFor(c: ConversationEntity): String = likeConversationId(c)

    /** Tells GroupMe how far you have read; failures are ignored because it only affects unread badges. */
    suspend fun sendReadReceipt(c: ConversationEntity, messageId: String) = withContext(Dispatchers.IO) {
        // The web client sends both forms back to back; the v3 one is what notifies the other person.
        runCatching { api.readReceipt(conversationIdFor(c), ReadReceiptBody(messageId)) }
        runCatching { api.readReceiptV3(conversationIdFor(c)) }
        Unit
    }

    suspend fun setConversationPinned(c: ConversationEntity, pinned: Boolean) = withContext(Dispatchers.IO) {
        db.conversations().setPinned(c.convKey, pinned)
        val ids = db.conversations().getAll().filter { it.pinned }.map { conversationIdFor(it) }
        val r = api.pinConversations(PinnedConversationsBody(ids))
        if (!r.isSuccessful) error("Pinned on this device only: GroupMe answered HTTP ${r.code()}")
    }

    suspend fun updateProfile(name: String) = withContext(Dispatchers.IO) {
        ensureOk(api.updateProfile(myId, ProfileBody(ProfileName(name))))
        prefs.token?.let { prefs.saveSession(it, myId, name) }
    }

    // ------------------------------------------------------ ban / unban

    suspend fun banMember(c: ConversationEntity, membershipId: String) = withContext(Dispatchers.IO) {
        ensureOk(api.banMember(c.targetId, membershipId))
    }

    suspend fun unbanMember(c: ConversationEntity, membershipId: String) = withContext(Dispatchers.IO) {
        ensureOk(api.unbanMember(c.targetId, membershipId))
    }

    suspend fun inactiveMembers(c: ConversationEntity): List<NamedItem> = withContext(Dispatchers.IO) {
        api.inactiveMembers(c.targetId).response.objects().mapNotNull { o ->
            val id = o.str("id") ?: o.str("membership_id") ?: return@mapNotNull null
            val state = o.str("state")?.replace('_', ' ')?.let { " ($it)" }.orEmpty()
            NamedItem(id, (o.str("nickname") ?: o.str("name") ?: id) + state)
        }
    }

    // ------------------------------------------------------------ polls

    class PollOption(val id: String, val title: String, val votes: Int)
    class PollInfo(val id: String, val subject: String, val options: List<PollOption>)

    /** The poll appears in the chat as a message once GroupMe has created it. */
    suspend fun createPoll(c: ConversationEntity, subject: String, options: List<String>) = withContext(Dispatchers.IO) {
        val expires = System.currentTimeMillis() / 1000 + 24 * 3600
        ensureOk(
            api.createPoll(
                conversationIdFor(c),
                CreatePollBody(subject, options.map { PollOptionBody(it) }, expires, "single", "public"),
            )
        )
    }

    suspend fun poll(c: ConversationEntity, id: String): PollInfo = withContext(Dispatchers.IO) {
        val root = api.poll(conversationIdFor(c), id).response as? JsonObject ?: error("Could not load the poll")
        val wrapped = root["poll"] as? JsonObject ?: root
        // Every poll is nested one level deeper, under "data".
        val p = wrapped["data"] as? JsonObject ?: wrapped
        val options = (p["options"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty().mapNotNull { o ->
            val oid = o.str("id") ?: return@mapNotNull null
            PollOption(oid, o.str("title").orEmpty(), o.int("votes") ?: 0)
        }
        PollInfo(id, p.str("subject").orEmpty(), options)
    }

    suspend fun vote(c: ConversationEntity, pollId: String, optionId: String) = withContext(Dispatchers.IO) {
        ensureOk(api.votePoll(conversationIdFor(c), pollId, optionId))
    }

    suspend fun endPoll(c: ConversationEntity, pollId: String) = withContext(Dispatchers.IO) {
        ensureOk(api.endPoll(conversationIdFor(c), pollId))
    }

    // ----------------------------------------------------------- events

    suspend fun events(c: ConversationEntity): List<NamedItem> = withContext(Dispatchers.IO) {
        api.events(conversationIdFor(c)).response.objects().mapNotNull { o ->
            val id = o.str("event_id") ?: o.str("id") ?: return@mapNotNull null
            val start = o.str("start_at")?.take(16)?.replace('T', ' ').orEmpty()
            NamedItem(id, (o.str("name") ?: "Event") + if (start.isNotBlank()) " ($start)" else "")
        }
    }

    /** [start] is local time written as "yyyy-MM-dd HH:mm"; the event lasts one hour. */
    suspend fun createEvent(c: ConversationEntity, name: String, start: String, description: String) =
        withContext(Dispatchers.IO) {
            val zone = java.time.ZoneId.systemDefault()
            val begin = try {
                java.time.LocalDateTime.parse(
                    start.trim().replace(' ', 'T'),
                    java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME,
                ).atZone(zone)
            } catch (e: java.time.format.DateTimeParseException) {
                error("Write the start as 2026-12-31 18:30")
            }
            val fmt = java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME
            ensureOk(
                api.createEvent(
                    conversationIdFor(c),
                    CreateEventBody(
                        name = name, startAt = begin.format(fmt), endAt = begin.plusHours(1).format(fmt),
                        isAllDay = false, endAtSet = true, timezone = zone.id, description = description.ifBlank { null },
                        scheduledCall = false, reminders = emptyList(),
                    ),
                )
            )
        }

    suspend fun deleteEvent(c: ConversationEntity, eventId: String) = withContext(Dispatchers.IO) {
        ensureOk(api.deleteEvent(conversationIdFor(c), eventId))
    }

    suspend fun rsvp(c: ConversationEntity, eventId: String, going: Boolean) = withContext(Dispatchers.IO) {
        ensureOk(api.rsvp(conversationIdFor(c), eventId, going))
    }

    // ----------------------------------------------------------- topics

    suspend fun topics(c: ConversationEntity): List<NamedItem> = withContext(Dispatchers.IO) {
        api.topics(c.targetId).response.objects().mapNotNull { o ->
            val id = o.str("id") ?: o.str("topic_id") ?: return@mapNotNull null
            NamedItem(id, o.str("topic") ?: o.str("name") ?: "Topic")
        }
    }

    suspend fun createTopic(c: ConversationEntity, name: String) = withContext(Dispatchers.IO) {
        ensureOk(api.createTopic(c.targetId, TopicBody(name)))
    }

    suspend fun renameTopic(c: ConversationEntity, topicId: String, name: String) = withContext(Dispatchers.IO) {
        ensureOk(api.renameTopic(c.targetId, topicId, TopicBody(name)))
    }

    suspend fun deleteTopic(c: ConversationEntity, topicId: String) = withContext(Dispatchers.IO) {
        ensureOk(api.deleteTopic(c.targetId, topicId))
    }

    suspend fun muteTopic(c: ConversationEntity, topicId: String, muted: Boolean) = withContext(Dispatchers.IO) {
        ensureOk(
            if (muted) api.muteTopic(c.targetId, topicId, MuteBody())
            else api.unmuteTopic(c.targetId, topicId)
        )
    }

    // ------------------------------------------------- gallery and albums

    /** Image links found in the conversation's gallery. */
    suspend fun gallery(c: ConversationEntity): List<String> = withContext(Dispatchers.IO) {
        api.gallery(conversationIdFor(c)).response.objects().flatMap { o ->
            val atts = (o["attachments"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
                .mapNotNull { it.str("url") }
            atts.ifEmpty { listOfNotNull(o.str("url") ?: o.str("picture_url")) }
        }
    }

    suspend fun createAlbum(c: ConversationEntity, name: String) = withContext(Dispatchers.IO) {
        ensureOk(api.createAlbum(conversationIdFor(c), TitleBody(name)))
    }

    // ----------------------------------------------------------- search

    suspend fun search(q: String): List<Pair<ConversationEntity?, MessageEntity>> = withContext(Dispatchers.IO) {
        if (q.isBlank()) return@withContext emptyList()
        val convs = db.conversations().getAll().associateBy { it.convKey }
        db.messages().search(q.trim()).map { convs[it.convKey] to it }
    }

    // --------------------------------------------------------------- push

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull

    /** Handle a Faye data payload; returns (conversation, message) if a new incoming message was stored. */
    suspend fun handlePush(data: JsonObject): Pair<ConversationEntity, MessageEntity>? = withContext(Dispatchers.IO) {
        val type = data.str("type")
        val subject = data["subject"] as? JsonObject ?: return@withContext null
        when (type) {
            "line.create", "direct_message.create" -> {
                val dto = runCatching { json.decodeFromJsonElement(MessageDto.serializer(), subject) }.getOrNull()
                    ?: return@withContext null
                val key = if (type == "line.create") {
                    "g:" + (dto.groupId ?: return@withContext null)
                } else {
                    val chatId = subject.str("chat_id")
                    val other = when {
                        dto.sender.isNotBlank() && dto.sender != myId -> dto.sender
                        !dto.recipientId.isNullOrBlank() -> dto.recipientId
                        else -> chatId?.split("+")?.firstOrNull { it != myId }
                    }
                    "d:" + (other ?: return@withContext null)
                }
                var conv = db.conversations().get(key)
                if (conv == null) {
                    runCatching { refreshConversations() }
                    conv = db.conversations().get(key)
                }
                if (conv == null) {
                    conv = ConversationEntity(
                        convKey = key, type = if (type == "line.create") GROUP else DM,
                        targetId = key.substring(2), name = dto.name ?: "Chat", imageUrl = dto.avatarUrl,
                        lastText = "", lastAt = 0,
                    )
                    db.conversations().upsertAll(listOf(conv))
                }
                val target: ConversationEntity = conv
                val fresh = ingestLive(key, listOf(dto))
                val first = fresh.firstOrNull()
                if (first == null) null else Pair(target, first)
            }
            "favorite" -> {
                val line = subject["line"] as? JsonObject ?: return@withContext null
                val dto = runCatching { json.decodeFromJsonElement(MessageDto.serializer(), line) }.getOrNull()
                    ?: return@withContext null
                db.messages().setLikes(dto.id, dto.favoritedBy.joinToString(","))
                null
            }
            else -> null
        }
    }
}
