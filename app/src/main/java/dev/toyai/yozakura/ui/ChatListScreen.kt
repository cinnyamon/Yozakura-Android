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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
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
import com.composables.icons.lucide.PenLine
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
@Composable
fun characterAccent(id: String): Color = when (id) {
    "yae_miko" -> MaterialTheme.colorScheme.primary
    "sparkle" -> MaterialTheme.colorScheme.secondary
    "chocola" -> MaterialTheme.colorScheme.tertiary
    else -> {
        val palette = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.tertiary,
        )
        palette[Math.floorMod(id.hashCode(), palette.size)]
    }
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
    // Avatars arrive three ways: a backend URL (root-relative path resolved
    // against the server), a local file URI from a direct-mode upload, or a
    // content URI from the gallery picker while the editor is open.
    val model: Any? = when {
        avatar == null -> null
        avatar.startsWith("http") -> avatar
        avatar.startsWith("file://") || avatar.startsWith("content://") ->
            android.net.Uri.parse(avatar)
        else -> ServiceLocator.api.baseUrl + avatar
    }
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
        model?.let {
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
        // Direct mode has no backend to fetch art from: use the bundled
        // drawable, but only while the character has no photo of their own.
        if (avatar == null) avatarRes?.let { res ->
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

@Composable
fun ChatListScreen(nav: NavHostController, vm: ChatViewModel) {
    val chats by vm.chats.collectAsState()
    val characters by vm.characters.collectAsState()
    val health by vm.health.collectAsState()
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp),
        ) {
            // Wordmark + connection chip
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            ) {
                Text(
                    AnnotatedString.Builder().apply {
                        pushStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Serif,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        )
                        append("Yoz")
                        pop()
                        pushStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        )
                        append("akura")
                        pop()
                    }.toAnnotatedString(),
                    fontSize = 26.sp,
                    lineHeight = 34.sp,
                    modifier = Modifier.weight(1f),
                )
                if (health != null) {
                    // A plain label now: the model either answers or it does
                    // not, and failures speak through the top toast instead.
                    StatusChip(
                        label = "Model loaded",
                        color = Yozakura.Jade,
                        showDot = false,
                    )
                }
            }

            // Search pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .padding(start = 14.dp, end = 6.dp),
            ) {
                Icon(Lucide.Search, contentDescription = null,
                     tint = MaterialTheme.colorScheme.muted, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text("Search chats", color = MaterialTheme.colorScheme.muted,
                             fontSize = 13.sp, lineHeight = 18.sp)
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = MaterialTheme.colorScheme.primary,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SectionLabel(
                if (query.isBlank()) "CHATS" else "RESULTS",
                modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 6.dp),
            )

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
                                Modifier.size(56.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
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
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 17.sp, lineHeight = 23.sp,
                                fontFamily = FontFamily.Serif,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (query.isBlank()) "Tap + to start a conversation." else "No chats match your search.",
                                color = MaterialTheme.colorScheme.muted,
                                fontSize = 12.5.sp, lineHeight = 17.sp,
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
            ExtendedFloatingActionButton(
                onClick = { newChatOpen = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
            ) {
                Icon(Lucide.Plus, contentDescription = null,
                     modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("New", style = MaterialTheme.typography.labelLarge,
                     fontSize = 15.sp, lineHeight = 20.sp,
                     fontWeight = FontWeight.SemiBold)
            }
        }
    }

    // --------------------------------------------------------- new chat picker
    if (newChatOpen) {
        AlertDialog(
            onDismissRequest = { newChatOpen = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Who are you seeing?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable {
                                newChatOpen = false
                                nav.navigate("characters")
                            }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                    ) {
                        Icon(Lucide.PenLine, contentDescription = null,
                             tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Edit companions", style = MaterialTheme.typography.labelLarge,
                             color = MaterialTheme.colorScheme.primary)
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
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Delete chat?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    chat.character.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteChat(chat.id)
                    confirmDelete = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(chatTime(chat.updatedAt), color = MaterialTheme.colorScheme.muted,
                     fontSize = 10.sp, lineHeight = 14.sp)
                Spacer(Modifier.height(5.dp))
                if (unread) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }

        // Long-press menu: pin and delete.
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            DropdownMenuItem(
                text = { Text(if (pinned) "Unpin" else "Pin to top") },
                leadingIcon = {
                    Icon(
                        if (pinned) Lucide.PinOff else Lucide.Pin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                },
                onClick = {
                    menuOpen = false
                    onTogglePin()
                },
            )
            DropdownMenuItem(
                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(Lucide.Trash2, contentDescription = null,
                         tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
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
