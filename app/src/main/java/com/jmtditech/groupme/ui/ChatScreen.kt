package com.jmtditech.groupme.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.jmtditech.groupme.data.AppState
import com.jmtditech.groupme.data.MessageEntity
import com.jmtditech.groupme.data.Repository
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(convKey: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val vm: ChatViewModel = viewModel(
        key = convKey,
        factory = viewModelFactory { initializer { ChatViewModel(convKey) } },
    )
    val conv by vm.conv.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val sending by vm.sending.collectAsStateWithLifecycle()
    val loadingOlder by vm.loadingOlder.collectAsStateWithLifecycle()

    var text by rememberSaveable { mutableStateOf("") }
    var image by remember { mutableStateOf<Uri?>(null) }
    var selected by remember { mutableStateOf<MessageEntity?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MessageEntity?>(null) }
    var deleting by remember { mutableStateOf<MessageEntity?>(null) }
    var reacting by remember { mutableStateOf<MessageEntity?>(null) }
    var seeReactions by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var showPinned by remember { mutableStateOf(false) }
    var showGroup by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showExtras by remember { mutableStateOf(false) }
    var showPollCreate by remember { mutableStateOf(false) }
    var openPoll by remember { mutableStateOf<String?>(null) }
    var showEvents by remember { mutableStateOf(false) }
    var showTopics by remember { mutableStateOf(false) }
    var showGallery by remember { mutableStateOf(false) }
    var showAlbum by remember { mutableStateOf(false) }
    val pinned by vm.pinned.collectAsStateWithLifecycle()
    val reactions by vm.reactions.collectAsStateWithLifecycle()
    val removing by vm.removing.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val newestFocus = remember { FocusRequester() }
    val sendFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    // For D-pad scrolling inside messages taller than the screen.
    val bubbleCoords = remember { mutableMapOf<String, LayoutCoordinates>() }
    val focusedId = remember { arrayOfNulls<String>(1) }
    val listCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var focusedOnce by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) image = it }

    DisposableEffect(convKey) {
        AppState.openConvKey = convKey
        onDispose { if (AppState.openConvKey == convKey) AppState.openConvKey = null }
    }
    LaunchedEffect(Unit) { vm.errors.collect { snackbar.showSnackbar(it) } }

    // D-pad: start with focus on the newest message.
    LaunchedEffect(messages.isNotEmpty()) {
        if (messages.isNotEmpty() && !focusedOnce) {
            delay(200)
            runCatching { newestFocus.requestFocus() }
            focusedOnce = true
        }
    }

    // Reverse layout: the last visible index is the oldest message currently on screen.
    val nearTop by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearTop, messages.size) { if (nearTop) vm.loadOlder() }
    LaunchedEffect(messages.firstOrNull()?.id) { vm.sendReadReceipt() }
    LaunchedEffect(messages.firstOrNull()?.id) {
        if (listState.firstVisibleItemIndex <= 2 && !listState.isScrollInProgress) listState.scrollToItem(0)
    }

    fun doSend() {
        if ((text.isBlank() && image == null) || sending) return
        val t = text.trim()
        val img = image
        text = ""
        image = null
        vm.send(t, img) { ok ->
            if (!ok) {
                if (text.isEmpty()) text = t
                if (image == null) image = img
            }
        }
    }

    Scaffold(
        topBar = {
            val muted = conv?.muted == true
            CompactBar(title = conv?.name ?: "", onBack = onBack, actions = {
                PadIcon(
                    if (muted) Icons.Default.NotificationsOff else Icons.Default.Notifications,
                    if (muted) "Unmute" else "Mute",
                    { vm.toggleMute() },
                )
                PadIcon(Icons.Default.MoreVert, "More", { showOptions = true })
                PadIcon(Icons.Default.Delete, "Delete", { confirmDelete = true })
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .consumeWindowInsets(pad)
                .imePadding()
                .fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { listCoords[0] = it }
                    .onPreviewKeyEvent { ev ->
                        // If the focused message extends past the visible area, Up/Down scroll within
                        // it; once its edge is on screen, focus moves to the neighbouring message.
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val down = when (ev.key) {
                            Key.DirectionDown -> true
                            Key.DirectionUp -> false
                            else -> return@onPreviewKeyEvent false
                        }
                        val c = focusedId[0]?.let { bubbleCoords[it] }?.takeIf { it.isAttached }
                            ?: return@onPreviewKeyEvent false
                        val l = listCoords[0]?.takeIf { it.isAttached } ?: return@onPreviewKeyEvent false
                        // positionInWindow + size gives the UNclipped bounds (boundsInWindow clips to the
                        // visible area, which hid the off-screen part of tall messages).
                        val bTop = c.positionInWindow().y
                        val bBottom = bTop + c.size.height
                        val vTop = l.positionInWindow().y
                        val vBottom = vTop + l.size.height
                        val maxStep = (vBottom - vTop) * 0.5f
                        if (down && bBottom > vBottom + 4f) {
                            // Reverse layout: a negative delta moves the view towards newer (lower) content.
                            listState.dispatchRawDelta(-minOf(bBottom - vBottom, maxStep))
                            true
                        } else if (!down && bTop < vTop - 4f) {
                            listState.dispatchRawDelta(minOf(vTop - bTop, maxStep))
                            true
                        } else false
                    },
                contentPadding = PaddingValues(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(messages, key = { it.id }) { m ->
                    MessageBubble(
                        m = m,
                        mine = m.senderId == vm.myId,
                        showName = conv?.type == Repository.GROUP,
                        myId = vm.myId,
                        modifier = if (m.id == messages.firstOrNull()?.id) Modifier.focusRequester(newestFocus) else Modifier,
                        onClick = { selected = m },
                        onFocused = { focusedId[0] = m.id },
                        onPlaced = { c ->
                            if (bubbleCoords.size > 200) bubbleCoords.entries.removeAll { !it.value.isAttached }
                            bubbleCoords[m.id] = c
                        },
                    )
                }
                if (loadingOlder) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(6.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }

            image?.let { uri ->
                Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = uri,
                        contentDescription = "Attached image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Image attached", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    PadIcon(Icons.Default.Close, "Remove image", { image = null })
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PadIcon(Icons.Default.AttachFile, "Attach image", { picker.launch("image/*") })
                CompactField(
                    value = text,
                    onValueChange = { text = it },
                    hint = "Message",
                    imeAction = ImeAction.Send,
                    onImeAction = { doSend() },
                    // Up: jump back to the newest message so the chat can be scrolled again.
                    onUp = {
                        scope.launch {
                            listState.scrollToItem(0)
                            delay(60)
                            runCatching { newestFocus.requestFocus() }
                        }
                        true
                    },
                    // Down: go to the Send button.
                    onDown = { runCatching { sendFocus.requestFocus() }.isSuccess },
                    modifier = Modifier.weight(1f),
                )
                if (sending) {
                    Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                } else {
                    PadIcon(
                        Icons.AutoMirrored.Filled.Send, "Send", { doSend() },
                        modifier = Modifier.focusRequester(sendFocus),
                        enabled = text.isNotBlank() || image != null,
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        (conv)?.let { c ->
            DeleteDialog(
                conv = c,
                busy = removing,
                onDismiss = { confirmDelete = false },
                onConfirm = { forEveryone -> vm.remove(forEveryone) { confirmDelete = false; onBack() } },
            )
        }
    }

    selected?.let { m ->
        MessageActionsDialog(
            m = m,
            mine = m.senderId == vm.myId,
            liked = vm.myId in m.likeList(),
            pinned = pinned.any { it.id == m.id },
            onDismiss = { selected = null },
            onLike = { vm.toggleLike(m); selected = null },
            onOpenImage = { url -> openUrl(ctx, url); selected = null },
            onCopy = { clipboard.setText(AnnotatedString(m.text)); selected = null },
            onEdit = { editing = m; selected = null },
            onDelete = { deleting = m; selected = null },
            onPin = { vm.togglePin(m); selected = null },
            onReact = { reacting = m; selected = null },
            onReactions = { vm.loadReactions(m); seeReactions = true; selected = null },
            onPoll = { id -> openPoll = id; selected = null },
        )
    }

    editing?.let { m ->
        TextPromptDialog("Edit message", m.text, "Save", { editing = null }) { vm.editMessage(m, it); editing = null }
    }
    deleting?.let { m ->
        ConfirmDialog("Delete this message for everyone?", "Delete", { deleting = null }) { vm.deleteMessage(m); deleting = null }
    }
    reacting?.let { m ->
        ReactionPickerDialog({ reacting = null }) { vm.react(m, it); reacting = null }
    }
    if (seeReactions) {
        ListDialog("Reactions", reactions, "No reactions yet.") { seeReactions = false }
    }
    if (showPinned) {
        ListDialog(
            "Pinned messages",
            pinned.map { (if (it.name.isNotBlank()) it.name + ": " else "") + it.preview() },
            "Nothing is pinned.",
        ) { showPinned = false }
    }
    if (confirmClear) {
        ConfirmDialog("Clear this chat's history? It is removed from your account.", "Clear", { confirmClear = false }) {
            vm.clearHistory()
            confirmClear = false
        }
    }
    if (showGroup) GroupSettingsDialog(vm) { showGroup = false }
    if (showPollCreate) {
        FormDialog(
            title = "New poll",
            hints = listOf("Question", "Option 1", "Option 2", "Option 3 (optional)", "Option 4 (optional)"),
            required = 3,
            confirmLabel = "Create",
            onDismiss = { showPollCreate = false },
        ) { v ->
            vm.createPoll(v[0], v.drop(1).filter { it.isNotBlank() })
            showPollCreate = false
        }
    }
    openPoll?.let { id -> PollDialog(vm, id) { openPoll = null } }
    if (showEvents) EventsDialog(vm) { showEvents = false }
    if (showTopics) TopicsDialog(vm) { showTopics = false }
    if (showGallery) GalleryDialog(vm) { showGallery = false }
    if (showAlbum) {
        TextPromptDialog("Album name", "", "Create", { showAlbum = false }) { vm.createAlbum(it); showAlbum = false }
    }
    if (showExtras) {
        conv?.let { c ->
            ExtrasDialog(
                conv = c,
                onDismiss = { showExtras = false },
                onPoll = { showPollCreate = true; showExtras = false },
                onEvents = { showEvents = true; showExtras = false },
                onTopics = { showTopics = true; showExtras = false },
                onGallery = { showGallery = true; showExtras = false },
                onAlbum = { showAlbum = true; showExtras = false },
            )
        }
    }
    if (showOptions) {
        conv?.let { c ->
            ChatOptionsDialog(
                conv = c,
                onDismiss = { showOptions = false },
                onPinned = { vm.refreshPinned(); showPinned = true; showOptions = false },
                onClear = { confirmClear = true; showOptions = false },
                onGroup = { showGroup = true; showOptions = false },
                onBlock = { vm.block(true); showOptions = false },
                onUnblock = { vm.block(false); showOptions = false },
                onPinChat = { vm.togglePinChat(); showOptions = false },
                onExtras = { showExtras = true; showOptions = false },
            )
        }
    }
}

@Composable
private fun MessageBubble(
    m: MessageEntity,
    mine: Boolean,
    showName: Boolean,
    myId: String,
    modifier: Modifier,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    onPlaced: (LayoutCoordinates) -> Unit,
) {
    val ctx = LocalContext.current
    val compact = LocalCompact.current

    if (m.system) {
        Text(
            m.text,
            modifier = modifier.fillMaxWidth().focusRing().focusable().padding(vertical = 2.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    val likes = m.likeList()
    val liked = myId in likes
    val screenW = LocalConfiguration.current.screenWidthDp
    val maxW = if (compact) (screenW - 16).dp else 300.dp
    val shape = RoundedCornerShape(12.dp)

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!mine && !compact) {
            Avatar(m.avatarUrl, m.name, 32.dp)
            Spacer(Modifier.width(6.dp))
        }
        // Each bubble is a D-pad focus stop; OK/Enter opens the message actions.
        Column(
            modifier = modifier
                .widthIn(max = maxW)
                .clip(shape)
                .background(
                    if (mine) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant
                )
                .onGloballyPositioned(onPlaced)
                .focusRing(shape)
                .onFocusChanged { if (it.hasFocus) onFocused() }
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (!mine && showName && m.name.isNotBlank()) {
                Text(m.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            m.imageList().forEach { url ->
                AsyncImage(
                    model = url,
                    contentDescription = "Image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.sizeIn(maxHeight = if (compact) 120.dp else 240.dp).clip(RoundedCornerShape(6.dp)),
                )
            }
            if (m.text.isNotBlank()) Text(m.text, style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatTime(ctx, m.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (likes.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Default.Favorite, "Likes",
                        Modifier.size(11.dp),
                        tint = if (liked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(likes.size.toString(), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
