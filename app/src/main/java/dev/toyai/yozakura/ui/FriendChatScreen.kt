package dev.toyai.yozakura.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ImagePlus
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Phone
import com.composables.icons.lucide.Send
import dev.toyai.yozakura.R
import dev.toyai.yozakura.data.Devices
import dev.toyai.yozakura.data.RelayMessage
import kotlinx.coroutines.delay

/**
 * One-on-one chat with a friend. The phone icon starts a call; picking up
 * (either side) opens the toy controls for both directions.
 */
@Composable
fun FriendChatScreen(nav: NavHostController, vm: FriendsViewModel, friendId: String) {
    val friends by vm.friends.collectAsState()
    val thread by vm.thread.collectAsState()
    val messages by vm.messages.collectAsState()
    val toyAck by vm.toyAck.collectAsState()
    val activeCall by vm.activeCall.collectAsState()
    val incomingCall by vm.incomingCall.collectAsState()
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scheme = MaterialTheme.colorScheme

    // Resolve the thread from the route, so the screen also works after a
    // process restart or a deep link.
    LaunchedEffect(friendId, friends) {
        val current = vm.thread.value
        if (current == null || current.id != friendId) {
            friends.firstOrNull { it.id == friendId }?.let { vm.openThread(it) }
        }
    }

    val friend = thread ?: return

    // A call going up (placed or answered) opens the full-screen call view.
    LaunchedEffect(activeCall) {
        if (activeCall != null) nav.navigate("call/$activeCall")
    }

    LaunchedEffect(toyAck) {
        if (toyAck != null) {
            kotlinx.coroutines.delay(1500)
            vm.clearToyAck()
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Header: paints behind the status bar, same band as the AI chat.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(scheme.surface)
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            IconButton(onClick = { vm.openThread(null); nav.popBackStack() }) {
                Icon(Lucide.ChevronLeft, "Back", tint = scheme.onSurfaceVariant)
            }
            // The friend's initial on a disc, matching the friend row, the
            // call screen and the chat header.
            Box(
                Modifier.size(34.dp).background(scheme.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    friend.username.take(1).uppercase(),
                    color = scheme.primary, fontSize = 15.sp, lineHeight = 20.sp,
                    fontFamily = FontFamily.Serif,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    friend.username,
                    color = scheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(6.dp)
                            .background(
                                if (friend.online) Yozakura.Jade else scheme.muted,
                                CircleShape,
                            ),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (friend.online) "Online" else "Offline",
                        color = if (friend.online) Yozakura.Jade else scheme.muted,
                        fontSize = 11.sp, lineHeight = 15.sp,
                    )
                }
            }
            // Call them: picking up opens the toy controls both ways.
            IconButton(
                enabled = activeCall == null || activeCall == friend.id,
                onClick = { vm.startCall(friend.id) },
            ) {
                Icon(
                    Lucide.Phone, "Call",
                    tint = if (activeCall == friend.id) Yozakura.Jade
                           else scheme.onSurfaceVariant,
                )
            }
        }

        // Toy buttons appear while we are in a call with this friend.
        if (activeCall == friend.id) {
            val catalogReady by Devices.catalogReady.collectAsState()
            val profile = remember(friend.device, catalogReady) {
                Devices.byId(friend.device)
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                profile.groups.forEach { group ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 6.dp),
                    ) {
                        Text(
                            group.title,
                            color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
                            modifier = Modifier.width(58.dp),
                        )
                        // Catalog groups can hold many buttons; let the strip
                        // scroll instead of squeezing them off screen.
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            group.actions.forEach { action ->
                                ToyButton(action.label) { vm.sendToyCommand(action.id) }
                            }
                        }
                    }
                }
                if (toyAck != null) {
                    Text(
                        if (toyAck == "ok") "sent" else "failed",
                        color = if (toyAck == "ok") Yozakura.Jade else scheme.error,
                        fontSize = 12.sp, lineHeight = 16.sp,
                    )
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            ChatStickToBottom(
                listState = listState,
                itemCount = messages.size,
                availableHeight = maxHeight.value,
                screenKey = friendId,
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
            ) {
                if (messages.isEmpty()) {
                    item {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(56.dp)
                                    .background(scheme.surfaceContainerHigh, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_sakura_mark),
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "No messages yet",
                                color = scheme.onSurface, fontSize = 17.sp, lineHeight = 23.sp,
                                fontFamily = FontFamily.Serif,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Say hello to ${friend.username}.",
                                color = scheme.muted, fontSize = 12.5.sp, lineHeight = 17.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                items(messages, key = { it.id }) { msg ->
                    MessageBubble(msg = msg, mine = msg.from == vm.me.value?.id)
                }
            }
        }

        // Composer band: paints behind the keyboard and gesture bar.
        Box(
            Modifier.fillMaxWidth()
                .background(scheme.surface)
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        ) {
            ChatComposer(draft = draft, onDraftChange = { draft = it }, onSend = {
                vm.send(draft)
                draft = ""
            })
        }
    }

    if (incomingCall != null) {
        val name = incomingCall!!.second.ifEmpty { "A friend" }
        AlertDialog(
            onDismissRequest = { vm.declineCall() },
            containerColor = scheme.surfaceContainer,
            title = {
                Text(
                    "$name is calling", color = scheme.onSurface,
                    fontSize = 17.sp, lineHeight = 23.sp,
                )
            },
            text = {
                Text(
                    "Picking up opens your toy to them, and theirs to you.",
                    color = scheme.onSurfaceVariant, fontSize = 12.5.sp, lineHeight = 17.sp,
                )
            },
            confirmButton = {
                Button(
                    onClick = { vm.answerCall() },
                    colors = primaryButtonColors(),
                ) {
                    Icon(Lucide.Phone, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Answer")
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.declineCall() }) {
                    Text("Decline", color = scheme.error)
                }
            },
        )
    }
}

/**
 * Keeps a chat list pinned to its newest message. It scrolls once when the
 * list first opens, keeps following while the reader is already near the
 * bottom, and always falls back to the bottom when the keyboard shrinks the
 * list: without that last one the newest messages slide out of view above the
 * keyboard and the reader types above them.
 *
 * [availableHeight] is the list's current height in dp, read from the
 * surrounding BoxWithConstraints, so a shrinking height means the keyboard
 * just opened.
 */
@Composable
internal fun ChatStickToBottom(
    listState: LazyListState,
    itemCount: Int,
    availableHeight: Float,
    refreshKey: Any? = Unit,
    screenKey: Any? = Unit,
) {
    var opened by remember(screenKey) { mutableStateOf(false) }
    var previousHeight by remember(screenKey) { mutableStateOf(0f) }
    LaunchedEffect(screenKey, refreshKey, itemCount, availableHeight) {
        // Wait for the first layout: before it there is nothing to scroll to.
        while (listState.layoutInfo.visibleItemsInfo.isEmpty()) delay(16)
        if (itemCount == 0) return@LaunchedEffect
        val last = itemCount - 1
        val nearBottom =
            listState.layoutInfo.visibleItemsInfo.last().index >= last - 2
        val keyboardOpened = availableHeight > 0f && availableHeight < previousHeight
        previousHeight = availableHeight
        if (!opened || nearBottom || keyboardOpened) {
            listState.scrollToItem(last)
            opened = true
        }
    }
}

/** Field styling for the shared chat composer: the pill behind the field
 *  provides the surface, so the field itself stays transparent. */
@Composable
internal fun chatFieldColors(): TextFieldColors {
    val scheme = MaterialTheme.colorScheme
    return TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        cursorColor = scheme.primary,
        focusedTextColor = scheme.onSurface,
        unfocusedTextColor = scheme.onSurface,
        disabledTextColor = scheme.onSurfaceVariant,
        focusedPlaceholderColor = scheme.muted,
        unfocusedPlaceholderColor = scheme.muted,
        disabledPlaceholderColor = scheme.muted,
    )
}

/** The shared chat composer used by the AI chat, the friend chat and the
 *  call screen: a rounded pill for the text and a round send button that
 *  fills with the theme accent once there is something to send. The field and
 *  the button sit inline, centered against each other. */
@Composable
internal fun ChatComposer(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    enabled: Boolean = true,
    placeholder: String = "Message",
    /** Photos waiting on this send; they enable sending and swap the
     *  picker icon for the add button the chat strip shows. */
    attachedImages: List<String> = emptyList(),
    /** Opens the photo picker; null keeps the composer text-only. */
    onAttach: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // A disabled composer reads as disabled: dimmed pill, dimmed button.
        modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.55f),
    ) {
        Box(
            Modifier.weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(scheme.surfaceContainerHigh)
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(24.dp)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    enabled = enabled,
                    placeholder = { Text(placeholder, color = scheme.muted, fontSize = 14.sp) },
                    maxLines = 4,
                    colors = chatFieldColors(),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f),
                )
                // The picker sits inside the pill, right of the field and
                // centered against it; photos on board move adding to the
                // strip the chat draws above the composer.
                if (onAttach != null && attachedImages.isEmpty()) {
                    Box(
                        Modifier
                            .padding(end = 8.dp)
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onAttach),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Lucide.ImagePlus, "Attach a photo",
                            Modifier.size(20.dp), tint = scheme.muted,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        // Photos alone are a sendable message: the bubble shows the tiles.
        val canSend = enabled && (draft.isNotBlank() || attachedImages.isNotEmpty())
        Box(
            Modifier.size(46.dp)
                .background(
                    if (canSend) scheme.primary else scheme.surfaceContainerHigh,
                    CircleShape,
                )
                .border(
                    1.dp,
                    if (canSend) scheme.primary else scheme.outlineVariant,
                    CircleShape,
                )
                .clip(CircleShape)
                .clickable(enabled = canSend, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Lucide.Send, "Send", Modifier.size(20.dp),
                tint = if (canSend) scheme.onPrimary else scheme.muted,
            )
        }
    }
}

@Composable
private fun ToyButton(label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.surfaceContainerHigh)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(label, color = scheme.onSurface, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
internal fun MessageBubble(msg: RelayMessage, mine: Boolean) {
    // Same bubble language as the AI chat: primary container for what I sent,
    // secondary container for what arrived from the other side.
    val scheme = MaterialTheme.colorScheme
    val bg = if (mine) scheme.primaryContainer else scheme.secondaryContainer
    val fg = if (mine) scheme.onPrimaryContainer else scheme.onSecondaryContainer
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            Modifier
                .widthIn(max = 300.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp, topEnd = 16.dp,
                        bottomStart = if (mine) 16.dp else 4.dp,
                        bottomEnd = if (mine) 4.dp else 16.dp,
                    )
                )
                .background(bg)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                msg.text,
                color = fg,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
