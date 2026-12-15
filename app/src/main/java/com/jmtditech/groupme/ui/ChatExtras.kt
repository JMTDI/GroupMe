package com.jmtditech.groupme.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmtditech.groupme.data.ConversationEntity
import com.jmtditech.groupme.data.Repository
import kotlinx.coroutines.delay

/** Several single-line fields; the first [required] must be filled in. */
@Composable
fun FormDialog(
    title: String,
    hints: List<String>,
    required: Int,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    val values = remember { mutableStateListOf<String>().apply { repeat(hints.size) { add("") } } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { focus.requestFocus() } }
    PadDialog(onDismiss) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        hints.forEachIndexed { i, hint ->
            CompactField(
                value = values[i],
                onValueChange = { values[i] = it },
                hint = hint,
                modifier = Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(focus) else Modifier),
            )
        }
        PadButton("Cancel", onDismiss, Modifier.fillMaxWidth(), primary = false)
        PadButton(
            confirmLabel,
            { onConfirm(values.map { it.trim() }) },
            Modifier.fillMaxWidth(),
            enabled = values.take(required).all { it.isNotBlank() },
        )
    }
}

@Composable
fun ExtrasDialog(
    conv: ConversationEntity,
    onDismiss: () -> Unit,
    onPoll: () -> Unit,
    onEvents: () -> Unit,
    onTopics: () -> Unit,
    onGallery: () -> Unit,
    onAlbum: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { first.requestFocus() } }
    PadDialog(onDismiss) {
        Text("More in ${conv.name}", style = MaterialTheme.typography.titleSmall, maxLines = 1)
        PadButton("Create poll", onPoll, Modifier.fillMaxWidth().focusRequester(first), primary = false)
        PadButton("Events", onEvents, Modifier.fillMaxWidth(), primary = false)
        if (conv.type == Repository.GROUP) PadButton("Topics", onTopics, Modifier.fillMaxWidth(), primary = false)
        PadButton("Gallery", onGallery, Modifier.fillMaxWidth(), primary = false)
        PadButton("Create album", onAlbum, Modifier.fillMaxWidth(), primary = false)
        PadButton("Close", onDismiss, Modifier.fillMaxWidth(), primary = false)
    }
}

@Composable
fun PollDialog(vm: ChatViewModel, pollId: String, onDismiss: () -> Unit) {
    val poll by vm.poll.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    LaunchedEffect(pollId) { vm.loadPoll(pollId) }
    LaunchedEffect(poll?.id) { delay(100); runCatching { first.requestFocus() } }
    PadDialog(onDismiss) {
        val p = poll
        if (p == null) {
            Text("Loading…", style = MaterialTheme.typography.bodySmall)
        } else {
            Text(p.subject.ifBlank { "Poll" }, style = MaterialTheme.typography.titleSmall)
            p.options.forEachIndexed { i, o ->
                PadButton(
                    "${o.title}  (${o.votes})",
                    { vm.vote(p.id, o.id) },
                    Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                    primary = false,
                )
            }
            PadButton("End poll", { vm.endPoll(p.id) }, Modifier.fillMaxWidth(), primary = false)
        }
        PadButton(
            "Close", onDismiss,
            Modifier.fillMaxWidth().then(if (poll?.options.isNullOrEmpty()) Modifier.focusRequester(first) else Modifier),
            primary = false,
        )
    }
}

@Composable
fun EventsDialog(vm: ChatViewModel, onDismiss: () -> Unit) {
    val events by vm.events.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Repository.NamedItem?>(null) }
    var creating by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { vm.loadEvents() }
    LaunchedEffect(events) { delay(100); runCatching { first.requestFocus() } }

    PadDialog(onDismiss) {
        Text("Events", style = MaterialTheme.typography.titleSmall)
        val list = events
        when {
            list == null -> Text("Loading…", style = MaterialTheme.typography.bodySmall)
            list.isEmpty() -> Text("No events.", style = MaterialTheme.typography.bodySmall)
            else -> list.forEach { e ->
                PadButton(e.label, { selected = e }, Modifier.fillMaxWidth(), primary = false)
            }
        }
        PadButton("New event", { creating = true }, Modifier.fillMaxWidth().focusRequester(first))
        PadButton("Close", onDismiss, Modifier.fillMaxWidth(), primary = false)
    }

    selected?.let { e ->
        PadDialog({ selected = null }) {
            Text(e.label, style = MaterialTheme.typography.bodyMedium)
            PadButton("I'm going", { vm.rsvp(e.id, true); selected = null }, Modifier.fillMaxWidth())
            PadButton("Not going", { vm.rsvp(e.id, false); selected = null }, Modifier.fillMaxWidth(), primary = false)
            PadButton("Delete event", { vm.deleteEvent(e.id); selected = null }, Modifier.fillMaxWidth(), primary = false)
            PadButton("Back", { selected = null }, Modifier.fillMaxWidth(), primary = false)
        }
    }
    if (creating) {
        FormDialog(
            title = "New event",
            hints = listOf("Name", "Start, e.g. 2026-12-31 18:30", "Description (optional)"),
            required = 2,
            confirmLabel = "Create",
            onDismiss = { creating = false },
        ) { v ->
            vm.createEvent(v[0], v[1], v[2])
            creating = false
        }
    }
}

@Composable
fun TopicsDialog(vm: ChatViewModel, onDismiss: () -> Unit) {
    val topics by vm.topics.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Repository.NamedItem?>(null) }
    var renaming by remember { mutableStateOf<Repository.NamedItem?>(null) }
    var creating by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { vm.loadTopics() }
    LaunchedEffect(topics) { delay(100); runCatching { first.requestFocus() } }

    PadDialog(onDismiss) {
        Text("Topics", style = MaterialTheme.typography.titleSmall)
        val list = topics
        when {
            list == null -> Text("Loading…", style = MaterialTheme.typography.bodySmall)
            list.isEmpty() -> Text("No topics.", style = MaterialTheme.typography.bodySmall)
            else -> list.forEach { t ->
                PadButton(t.label, { selected = t }, Modifier.fillMaxWidth(), primary = false)
            }
        }
        PadButton("New topic", { creating = true }, Modifier.fillMaxWidth().focusRequester(first))
        PadButton("Close", onDismiss, Modifier.fillMaxWidth(), primary = false)
    }

    selected?.let { t ->
        PadDialog({ selected = null }) {
            Text(t.label, style = MaterialTheme.typography.titleSmall)
            PadButton("Rename", { renaming = t; selected = null }, Modifier.fillMaxWidth(), primary = false)
            PadButton("Mute", { vm.muteTopic(t.id, true); selected = null }, Modifier.fillMaxWidth(), primary = false)
            PadButton("Unmute", { vm.muteTopic(t.id, false); selected = null }, Modifier.fillMaxWidth(), primary = false)
            PadButton("Delete", { vm.deleteTopic(t.id); selected = null }, Modifier.fillMaxWidth(), primary = false)
            PadButton("Back", { selected = null }, Modifier.fillMaxWidth(), primary = false)
        }
    }
    renaming?.let { t ->
        TextPromptDialog("Topic name", t.label, "Rename", { renaming = null }) { vm.renameTopic(t.id, it); renaming = null }
    }
    if (creating) {
        TextPromptDialog("Topic name", "", "Create", { creating = false }) { vm.createTopic(it); creating = false }
    }
}

@Composable
fun GalleryDialog(vm: ChatViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val images by vm.gallery.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { vm.loadGallery() }
    LaunchedEffect(images) { delay(100); runCatching { first.requestFocus() } }
    PadDialog(onDismiss) {
        Text("Gallery", style = MaterialTheme.typography.titleSmall)
        val list = images
        when {
            list == null -> Text("Loading…", style = MaterialTheme.typography.bodySmall)
            list.isEmpty() -> Text("Nothing in the gallery yet.", style = MaterialTheme.typography.bodySmall)
            else -> list.take(30).forEachIndexed { i, url ->
                PadButton("Open image ${i + 1}", { openUrl(ctx, url) }, Modifier.fillMaxWidth(), primary = false)
            }
        }
        PadButton("Close", onDismiss, Modifier.fillMaxWidth().focusRequester(first), primary = false)
    }
}
