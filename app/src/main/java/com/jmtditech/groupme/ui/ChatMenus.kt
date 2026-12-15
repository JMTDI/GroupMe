package com.jmtditech.groupme.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmtditech.groupme.data.ConversationEntity
import com.jmtditech.groupme.data.MemberDto
import com.jmtditech.groupme.data.MessageEntity
import com.jmtditech.groupme.data.Repository
import kotlinx.coroutines.delay

/** One line of text input with Cancel / confirm buttons. */
@Composable
fun TextPromptDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { focus.requestFocus() } }
    PadDialog(onDismiss) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        CompactField(
            value = value,
            onValueChange = { value = it },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            imeAction = ImeAction.Done,
            onImeAction = { if (value.isNotBlank()) onConfirm(value.trim()) },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PadButton("Cancel", onDismiss, Modifier.weight(1f), primary = false)
            PadButton(confirmLabel, { onConfirm(value.trim()) }, Modifier.weight(1f), enabled = value.isNotBlank())
        }
    }
}

/** Yes / No question; focus starts on Cancel. */
@Composable
fun ConfirmDialog(message: String, confirmLabel: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val cancel = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { cancel.requestFocus() } }
    PadDialog(onDismiss) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
        PadButton("Cancel", onDismiss, Modifier.fillMaxWidth().focusRequester(cancel), primary = false)
        PadButton(confirmLabel, onConfirm, Modifier.fillMaxWidth())
    }
}

@Composable
fun MessageActionsDialog(
    m: MessageEntity,
    mine: Boolean,
    liked: Boolean,
    pinned: Boolean,
    onDismiss: () -> Unit,
    onLike: () -> Unit,
    onOpenImage: (String) -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onPin: () -> Unit,
    onReact: () -> Unit,
    onReactions: () -> Unit,
    onPoll: (String) -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { first.requestFocus() } }
    PadDialog(onDismiss) {
        if (m.text.isNotBlank()) Text(m.text, style = MaterialTheme.typography.bodySmall, maxLines = 4)
        m.pollId?.let { id -> PadButton("Open poll", { onPoll(id) }, Modifier.fillMaxWidth()) }
        PadButton(if (liked) "Unlike" else "Like", onLike, Modifier.fillMaxWidth().focusRequester(first))
        PadButton("React", onReact, Modifier.fillMaxWidth(), primary = false)
        PadButton("See reactions", onReactions, Modifier.fillMaxWidth(), primary = false)
        PadButton(if (pinned) "Unpin" else "Pin", onPin, Modifier.fillMaxWidth(), primary = false)
        m.imageList().firstOrNull()?.let { url ->
            PadButton("Open image", { onOpenImage(url) }, Modifier.fillMaxWidth(), primary = false)
        }
        if (m.text.isNotBlank()) PadButton("Copy text", onCopy, Modifier.fillMaxWidth(), primary = false)
        if (mine && !m.system) {
            if (m.text.isNotBlank() || m.imageList().isEmpty()) PadButton("Edit", onEdit, Modifier.fillMaxWidth(), primary = false)
            PadButton("Delete", onDelete, Modifier.fillMaxWidth(), primary = false)
        }
        PadButton("Close", onDismiss, Modifier.fillMaxWidth(), primary = false)
    }
}

@Composable
fun ReactionPickerDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { first.requestFocus() } }
    val rows = listOf(listOf("👍", "❤️", "😂"), listOf("😮", "😢", "🙏"))
    PadDialog(onDismiss) {
        Text("React", style = MaterialTheme.typography.titleSmall)
        rows.forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { i, e ->
                    PadButton(
                        e, { onPick(e) },
                        Modifier.weight(1f).then(if (r == 0 && i == 0) Modifier.focusRequester(first) else Modifier),
                        primary = false,
                    )
                }
            }
        }
        PadButton("Cancel", onDismiss, Modifier.fillMaxWidth(), primary = false)
    }
}

/** [lines] is null while loading. */
@Composable
fun ListDialog(title: String, lines: List<String>?, empty: String, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { first.requestFocus() } }
    PadDialog(onDismiss) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        when {
            lines == null -> Text("Loading…", style = MaterialTheme.typography.bodySmall)
            lines.isEmpty() -> Text(empty, style = MaterialTheme.typography.bodySmall)
            else -> lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        PadButton("Close", onDismiss, Modifier.fillMaxWidth().focusRequester(first), primary = false)
    }
}

@Composable
fun ChatOptionsDialog(
    conv: ConversationEntity,
    onDismiss: () -> Unit,
    onPinned: () -> Unit,
    onClear: () -> Unit,
    onGroup: () -> Unit,
    onBlock: () -> Unit,
    onUnblock: () -> Unit,
    onPinChat: () -> Unit,
    onExtras: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { first.requestFocus() } }
    PadDialog(onDismiss) {
        Text(conv.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        PadButton(if (conv.pinned) "Unpin chat" else "Pin chat to top", onPinChat, Modifier.fillMaxWidth().focusRequester(first), primary = false)
        PadButton("Pinned messages", onPinned, Modifier.fillMaxWidth(), primary = false)
        PadButton("Polls, events, gallery…", onExtras, Modifier.fillMaxWidth(), primary = false)
        if (conv.type == Repository.GROUP) {
            PadButton("Group settings", onGroup, Modifier.fillMaxWidth(), primary = false)
        } else {
            PadButton("Block user", onBlock, Modifier.fillMaxWidth(), primary = false)
            PadButton("Unblock user", onUnblock, Modifier.fillMaxWidth(), primary = false)
        }
        PadButton("Clear history", onClear, Modifier.fillMaxWidth(), primary = false)
        PadButton("Close", onDismiss, Modifier.fillMaxWidth(), primary = false)
    }
}

/** Rename, nickname, members and their roles, join requests and the share link of a group. */
@Composable
fun GroupSettingsDialog(vm: ChatViewModel, onDismiss: () -> Unit) {
    val group by vm.group.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val banned by vm.banned.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var page by remember { mutableStateOf("main") }
    var member by remember { mutableStateOf<MemberDto?>(null) }
    var prompt by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val first = remember { FocusRequester() }

    val g = group
    val me = g?.members?.firstOrNull { it.userId == vm.myId }
    val owner = g != null && g.creatorUserId == vm.myId
    val admin = owner || me?.roles?.any { it == "admin" || it == "owner" } == true

    LaunchedEffect(Unit) { vm.loadGroup() }
    LaunchedEffect(page) {
        if (page == "pending") vm.loadPending()
        if (page == "banned") vm.loadBanned()
    }
    // Re-focus when the page or its list changes, so removing the focused row never leaves the D-pad without focus.
    LaunchedEffect(page, g?.id, banned?.size, pending.size, g?.members?.size) { delay(100); runCatching { first.requestFocus() } }

    fun back() {
        when (page) {
            "main" -> onDismiss()
            "member" -> page = "members"
            else -> page = "main"
        }
    }

    fun firstIf(cond: Boolean) = if (cond) Modifier.focusRequester(first) else Modifier

    PadDialog({ back() }) {
        when {
            g == null -> {
                Text("Loading…", style = MaterialTheme.typography.bodySmall)
                PadButton("Close", onDismiss, Modifier.fillMaxWidth().focusRequester(first), primary = false)
            }

            page == "members" -> {
                Text("Members", style = MaterialTheme.typography.titleSmall)
                g.members.forEachIndexed { i, mm ->
                    val tag = when {
                        mm.userId == g.creatorUserId -> " (owner)"
                        "admin" in mm.roles -> " (admin)"
                        else -> ""
                    } + if (mm.userId == vm.myId) " (you)" else ""
                    PadButton(
                        (mm.nickname ?: "Member") + tag,
                        { member = mm; page = "member" },
                        Modifier.fillMaxWidth().then(firstIf(i == 0)),
                        primary = false,
                    )
                }
                PadButton("Back", { back() }, Modifier.fillMaxWidth(), primary = false)
            }

            page == "member" -> {
                val mm = member
                if (mm == null) {
                    PadButton("Back", { back() }, Modifier.fillMaxWidth().focusRequester(first), primary = false)
                } else {
                    val isAdmin = "admin" in mm.roles
                    val name = mm.nickname ?: "this member"
                    Text(name, style = MaterialTheme.typography.titleSmall)
                    val membershipId = mm.id
                    val hasActions = membershipId != null && mm.userId != vm.myId && (admin || owner)
                    if (mm.userId == vm.myId || membershipId == null) {
                        Text(
                            if (mm.userId == vm.myId) "That's you." else "This member can't be changed.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        if (admin) {
                            PadButton(
                                if (isAdmin) "Remove admin" else "Make admin",
                                { vm.setAdmin(membershipId, !isAdmin); page = "members" },
                                Modifier.fillMaxWidth().focusRequester(first),
                                primary = false,
                            )
                            PadButton(
                                "Ban from group",
                                { confirm = "Ban $name? They cannot rejoin until unbanned." to { vm.ban(membershipId); page = "members" } },
                                Modifier.fillMaxWidth(),
                                primary = false,
                            )
                            PadButton(
                                "Remove from group",
                                { confirm = "Remove $name from this group?" to { vm.removeMember(membershipId); page = "members" } },
                                Modifier.fillMaxWidth(),
                                primary = false,
                            )
                        }
                        if (owner) {
                            PadButton(
                                "Make owner",
                                { confirm = "Make $name the owner? You will no longer own this group." to { vm.transferOwnership(mm.userId); page = "members" } },
                                Modifier.fillMaxWidth(),
                                primary = false,
                            )
                        }
                    }
                    PadButton("Back", { back() }, Modifier.fillMaxWidth().then(firstIf(!hasActions)), primary = false)
                }
            }

            page == "banned" -> {
                Text("Removed and banned members", style = MaterialTheme.typography.titleSmall)
                val list = banned
                when {
                    list == null -> Text("Loading…", style = MaterialTheme.typography.bodySmall)
                    list.isEmpty() -> Text("Nobody here.", style = MaterialTheme.typography.bodySmall)
                    else -> list.forEachIndexed { i, b ->
                        PadButton("Unban ${b.label}", { vm.unban(b.id) }, Modifier.fillMaxWidth().then(firstIf(i == 0)), primary = false)
                    }
                }
                PadButton("Back", { back() }, Modifier.fillMaxWidth().then(firstIf(list.isNullOrEmpty())), primary = false)
            }

            page == "pending" -> {
                Text("Join requests", style = MaterialTheme.typography.titleSmall)
                if (pending.isEmpty()) Text("No requests.", style = MaterialTheme.typography.bodySmall)
                pending.forEachIndexed { i, p ->
                    Text(p.label, style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PadButton("Deny", { vm.answerPending(p.id, false) }, Modifier.weight(1f).then(firstIf(i == 0)), primary = false)
                        PadButton("Approve", { vm.answerPending(p.id, true) }, Modifier.weight(1f))
                    }
                }
                PadButton("Back", { back() }, Modifier.fillMaxWidth().then(firstIf(pending.isEmpty())), primary = false)
            }

            else -> {
                Text(g.name ?: "Group", style = MaterialTheme.typography.titleSmall)
                if (!g.description.isNullOrBlank()) Text(g.description, style = MaterialTheme.typography.bodySmall)
                if (admin) PadButton("Rename group", { prompt = "rename" }, Modifier.fillMaxWidth().focusRequester(first), primary = false)
                PadButton("My nickname", { prompt = "nick" }, Modifier.fillMaxWidth().then(firstIf(!admin)), primary = false)
                PadButton("Members (${g.members.size})", { page = "members" }, Modifier.fillMaxWidth(), primary = false)
                if (admin) PadButton("Join requests", { page = "pending" }, Modifier.fillMaxWidth(), primary = false)
                if (admin) PadButton("Banned members", { page = "banned" }, Modifier.fillMaxWidth(), primary = false)
                if (!g.shareUrl.isNullOrBlank()) {
                    Text(g.shareUrl, style = MaterialTheme.typography.bodySmall)
                    PadButton("Copy share link", { clipboard.setText(AnnotatedString(g.shareUrl)) }, Modifier.fillMaxWidth(), primary = false)
                }
                if (admin) {
                    PadButton(
                        "Reset share link",
                        { confirm = "Reset the share link? The old link will stop working." to { vm.resetShareLink() } },
                        Modifier.fillMaxWidth(),
                        primary = false,
                    )
                }
                PadButton("Close", onDismiss, Modifier.fillMaxWidth(), primary = false)
            }
        }
    }

    when (prompt) {
        "rename" -> TextPromptDialog("Group name", g?.name.orEmpty(), "Rename", { prompt = null }) { vm.renameGroup(it); prompt = null }
        "nick" -> TextPromptDialog("Your nickname here", me?.nickname.orEmpty(), "Save", { prompt = null }) { vm.setNickname(it); prompt = null }
    }
    confirm?.let { (msg, action) ->
        ConfirmDialog(msg, "Yes", { confirm = null }) { confirm = null; action() }
    }
}
