package dev.toyai.yozakura.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import dev.toyai.yozakura.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pin
import com.composables.icons.lucide.PinOff
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Trash2
import dev.toyai.yozakura.data.ChatInfo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Character accent colors for avatar rings, keyed by character id. */
fun characterAccent(id: String): Color = when (id) {
    "miko" -> Yozakura.Blossom
    "sparkle" -> Yozakura.Moon
    "chocola" -> Yozakura.Lantern
    else -> Yozakura.Soft
}

/**
 * Avatar with a soft gradient ring, like the mockup. The ring is a gradient
 * circle with the panel color inset inside it, so the photo sits in a frame.
 */
@Composable
fun CharacterAvatar(
    name: String,
    accent: Color,
    size: Int = 38,
    ring: Boolean = false,
    avatar: String? = null,
    avatarRes: Int? = null,
) {
    val initial = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
    // Backend serves avatars as root-relative paths; resolve against the server.
    val url = avatar?.let { if (it.startsWith("http")) it else ServiceLocator.api.baseUrl + it }
    val ringWidth = if (ring) 2 else 0
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size.dp),
    ) {
        if (ring) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .matchParentSize()
                    .clip(CircleShape)
                    .background(
                        Brush.sweepGradient(
                            listOf(
                                accent,
                                accent.copy(alpha = 0.35f),
                                Color.White.copy(alpha = 0.7f),
                                accent,
                            )
                        )
                    ),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size((size - ringWidth * 2).dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    Text(initial, color = accent, fontSize = (size * 0.4f).sp,
                         fontFamily = FontFamily.Serif)
                }
            }
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .matchParentSize()
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
            ) {
                Text(initial, color = accent, fontSize = (size * 0.42f).sp,
                     fontFamily = FontFamily.Serif)
            }
        }
        url?.let {
            coil.compose.AsyncImage(
                model = it,
                contentDescription = name,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .padding(ringWidth.dp)
                    .clip(CircleShape),
            )
        }
        // Direct mode has no backend to fetch art from: use the bundled drawable.
        avatarRes?.let { res ->
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(res),
                contentDescription = name,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .padding(ringWidth.dp)
                    .clip(CircleShape),
            )
        }
    }
}

/** Small dot + word status chip used in headers. */
@Composable
private fun StatusChip(connected: Boolean, label: String) {
    val color = if (connected) Yozakura.Jade else Yozakura.Blush
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.10f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(6.dp))
        Text(label, color = color, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ChatListScreen(nav: NavHostController, vm: ChatViewModel) {
    val chats by vm.chats.collectAsState()
    val characters by vm.characters.collectAsState()
    val health by vm.health.collectAsState()
    val error by vm.error.collectAsState()
    val pinned by vm.pinned.collectAsState()
    val msgsVersion by vm.messagesVersion.collectAsState()
    var newChatOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<ChatInfo?>(null) }
    val listState = rememberLazyListState()
    val showFab = remember { mutableStateOf(true) }

    // Track scroll direction: hide the FAB while scrolling down, bring it
    // back as soon as the user scrolls up.
    LaunchedEffect(listState) {
        var prev = 0 to 0
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { cur ->
            if (cur.first < prev.first ||
                (cur.first == prev.first && cur.second < prev.second)
            ) showFab.value = true
            if (cur.first > prev.first ||
                (cur.first == prev.first && cur.second > prev.second)
            ) showFab.value = false
            prev = cur
        }
    }

    // Reading msgsVersion keeps previews and unread dots fresh.
    @Suppress("UNUSED_EXPRESSION") msgsVersion

    val visible = chats
        .filter {
            query.isBlank() ||
                (it.title ?: "").contains(query, true) || it.character.name.contains(query, true)
        }
        .sortedWith(
            compareByDescending<ChatInfo> { it.id in pinned }
                .thenByDescending { it.updatedAt }
        )

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            // Wordmark + connection chip
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
            ) {
                Text(
                    AnnotatedString.Builder().apply {
                        pushStyle(SpanStyle(fontFamily = FontFamily.Serif, color = Yozakura.Paper))
                        append("Yoz")
                        pop()
                        pushStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic,
                                color = Yozakura.Blossom,
                            )
                        )
                        append("akura")
                        pop()
                    }.toAnnotatedString(),
                    fontSize = 26.sp,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(connected = health != null, if (health != null) "Connected" else "Offline")
            }

            // Search pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(Yozakura.Panel.copy(alpha = 0.7f))
                    .border(1.dp, Yozakura.Line, CircleShape)
                    .padding(start = 14.dp, end = 6.dp),
            ) {
                Icon(Lucide.Search, contentDescription = null,
                     tint = Yozakura.Dim, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search chats", color = Yozakura.Dim, fontSize = 13.sp, lineHeight = 18.sp) },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Text(
                if (query.isBlank()) "CHATS" else "RESULTS",
                color = Yozakura.Dim, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 2.5.sp,
                modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 6.dp),
            )

            if (error != null) {
                Text(error!!, color = Yozakura.Blush, fontSize = 12.sp, lineHeight = 16.sp,
                     modifier = Modifier.padding(bottom = 6.dp))
            }

            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(visible, key = { it.id }) { chat ->
                    val preview = vm.messagesOf(chat.id)
                        .lastOrNull { it.role != "tool" && it.content.isNotBlank() }?.content
                    ChatRow(
                        chat = chat,
                        preview = preview,
                        pinned = chat.id in pinned,
                        unread = vm.isUnread(chat.id, chat.updatedAt),
                        avatarRes = vm.avatarResFor(chat.character.id),
                        onOpen = {
                            vm.markChatOpened(chat.id)
                            nav.navigate("chat/${chat.id}")
                        },
                        onTogglePin = { vm.togglePin(chat.id) },
                        onDelete = { confirmDelete = chat },
                    )
                }
                if (visible.isEmpty()) {
                    item {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(56.dp).background(Yozakura.Panel2, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                androidx.compose.foundation.Image(
                                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_sakura_mark),
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                if (query.isBlank()) "No chats yet" else "Nothing found",
                                color = Yozakura.Paper, fontSize = 17.sp, lineHeight = 23.sp,
                                fontFamily = FontFamily.Serif,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (query.isBlank()) "Tap + to start a conversation." else "No chats match your search.",
                                color = Yozakura.Dim, fontSize = 12.5.sp, lineHeight = 17.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(90.dp)) }
            }
        }

        // Floating new-chat button: hides while scrolling down, returns on up.
        AnimatedVisibility(
            visible = showFab.value,
            enter = fadeIn(tween(160)) +
                slideInVertically(tween(200)) { it / 2 },
            exit = fadeOut(tween(140)) +
                slideOutVertically(tween(180)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 26.dp),
        ) {
            FloatingActionButton(
                onClick = { newChatOpen = true },
                containerColor = Yozakura.Blossom,
                contentColor = Yozakura.Ink,
                shape = CircleShape,
            ) {
                Icon(Lucide.Plus, contentDescription = "New chat",
                     modifier = Modifier.size(24.dp))
            }
        }
    }

    // --------------------------------------------------------- new chat picker
    if (newChatOpen) {
        AlertDialog(
            onDismissRequest = { newChatOpen = false },
            containerColor = Yozakura.Panel,
            title = { Text("Who are you seeing?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    characters.forEach { c ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable {
                                    vm.newChat(c.id)
                                    newChatOpen = false
                                }
                                .padding(vertical = 10.dp, horizontal = 8.dp),
                        ) {
                            CharacterAvatar(c.name, characterAccent(c.id), size = 34,
                                            ring = true, avatar = c.avatar,
                                            avatarRes = vm.avatarResFor(c.id))
                            Spacer(Modifier.width(12.dp))
                            Text(c.name, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { newChatOpen = false }) { Text("Cancel") }
            },
        )
    }

    // ------------------------------------------------------- delete confirm
    confirmDelete?.let { chat ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = Yozakura.Panel,
            title = { Text("Delete chat?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    chat.character.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Yozakura.Soft,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteChat(chat.id)
                    confirmDelete = null
                }) {
                    Text("Delete", color = Yozakura.EmberHi)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Keep") }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(
    chat: ChatInfo,
    preview: String?,
    pinned: Boolean,
    unread: Boolean,
    avatarRes: Int?,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = characterAccent(chat.character.id)
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(
                    onClick = onOpen,
                    onLongClick = { menuOpen = true },
                )
                .padding(vertical = 10.dp, horizontal = 4.dp),
        ) {
            CharacterAvatar(chat.character.name, accent, size = 54, ring = true,
                            avatar = chat.character.avatar, avatarRes = avatarRes)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        chat.character.name,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (pinned) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Lucide.Pin, contentDescription = "Pinned",
                             tint = accent, modifier = Modifier.size(12.dp))
                    }
                }
                Text(
                    preview ?: chat.character.description,
                    style = MaterialTheme.typography.bodyMedium, color = Yozakura.Dim,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(chatTime(chat.updatedAt), color = Yozakura.Dim, fontSize = 10.sp, lineHeight = 14.sp)
                Spacer(Modifier.height(5.dp))
                if (unread) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Yozakura.Blossom),
                    )
                }
            }
        }

        // Long-press menu: pin and delete.
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            containerColor = Yozakura.Panel2,
        ) {
            DropdownMenuItem(
                text = { Text(if (pinned) "Unpin" else "Pin to top") },
                leadingIcon = {
                    Icon(
                        if (pinned) Lucide.PinOff else Lucide.Pin,
                        contentDescription = null,
                        tint = Yozakura.Soft,
                        modifier = Modifier.size(16.dp),
                    )
                },
                onClick = {
                    menuOpen = false
                    onTogglePin()
                },
            )
            DropdownMenuItem(
                text = { Text("Delete", color = Yozakura.EmberHi) },
                leadingIcon = {
                    Icon(Lucide.Trash2, contentDescription = null,
                         tint = Yozakura.EmberHi, modifier = Modifier.size(16.dp))
                },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

/** "23:38" today, "Yesterday" yesterday, "3 Dec" before that. */
private fun chatTime(ts: Double): String {
    if (ts <= 0.0) return ""
    val d = Date((ts * 1000).toLong())
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { time = d }
    val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    now.add(Calendar.DAY_OF_YEAR, -1)
    val yesterday = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    return when {
        sameDay -> SimpleDateFormat("HH:mm", Locale.US).format(d)
        yesterday -> "Yesterday"
        else -> SimpleDateFormat("d MMM", Locale.US).format(d)
    }
}
