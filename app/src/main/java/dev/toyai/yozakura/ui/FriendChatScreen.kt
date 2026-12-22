package dev.toyai.yozakura.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Phone
import com.composables.icons.lucide.Send
import dev.toyai.yozakura.R
import dev.toyai.yozakura.data.Devices
import dev.toyai.yozakura.data.RelayMessage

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
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 14.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        ) {
            IconButton(onClick = { vm.openThread(null); nav.popBackStack() }) {
                Icon(Lucide.ArrowLeft, "Back", tint = Yozakura.Soft)
            }
            Spacer(Modifier.width(6.dp))
            // The friend's mark: our blossom on a panel disc, like the
            // friend row it came from.
            Box(
                Modifier.size(38.dp).background(Yozakura.Panel2, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_sakura_mark),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    friend.username, color = Yozakura.Paper,
                    fontSize = 17.sp, lineHeight = 22.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(6.dp)
                            .background(
                                if (friend.online) Yozakura.Jade else Yozakura.Dim,
                                CircleShape,
                            ),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (friend.online) "Online" else "Offline",
                        color = if (friend.online) Yozakura.Jade else Yozakura.Dim,
                        fontSize = 12.sp, lineHeight = 16.sp,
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
                    tint = if (activeCall == friend.id) Yozakura.Jade else Yozakura.Soft,
                )
            }
        }

        // Toy buttons appear while we are in a call with this friend.
        if (activeCall == friend.id) {
            val profile = Devices.byId(friend.device)
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                profile.groups.forEach { group ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 6.dp),
                    ) {
                        Text(
                            group.title,
                            color = Yozakura.Dim, fontSize = 11.sp, lineHeight = 15.sp,
                            modifier = Modifier.width(58.dp),
                        )
                        group.actions.forEach { action ->
                            ToyButton(action.label) { vm.sendToyCommand(action.id) }
                        }
                    }
                }
                if (toyAck != null) {
                    Text(
                        if (toyAck == "ok") "sent" else "failed",
                        color = if (toyAck == "ok") Yozakura.Jade else Yozakura.EmberHi,
                        fontSize = 12.sp, lineHeight = 16.sp,
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            if (messages.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(56.dp).background(Yozakura.Panel2, CircleShape),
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
                            color = Yozakura.Paper, fontSize = 17.sp, lineHeight = 23.sp,
                            fontFamily = FontFamily.Serif,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Say hello to ${friend.username}.",
                            color = Yozakura.Dim, fontSize = 12.5.sp, lineHeight = 17.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { msg ->
                MessageBubble(msg = msg, mine = msg.from == vm.me.value?.id)
            }
        }

        // Composer: the shared pill composer, lifted above the keyboard.
        Box(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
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
            containerColor = Yozakura.Panel,
            title = {
                Text(
                    "$name is calling", color = Yozakura.Paper,
                    fontSize = 17.sp, lineHeight = 23.sp,
                )
            },
            text = {
                Text(
                    "Picking up opens your toy to them, and theirs to you.",
                    color = Yozakura.Soft, fontSize = 12.5.sp, lineHeight = 17.sp,
                )
            },
            confirmButton = {
                Button(
                    onClick = { vm.answerCall() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Yozakura.Blossom, contentColor = Color(0xFF2A0F1D),
                    ),
                ) {
                    Icon(Lucide.Phone, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Answer")
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.declineCall() }) {
                    Text("Decline", color = Yozakura.EmberHi)
                }
            },
        )
    }
}

/** Sakura field styling for the chat composers, shared with the call screen:
 *  the pill behind the field provides the surface, so the field itself stays
 *  transparent with blossom cursor and paper text. */
@Composable
internal fun chatFieldColors(): TextFieldColors = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    cursorColor = Yozakura.Blossom,
    focusedTextColor = Yozakura.Paper,
    unfocusedTextColor = Yozakura.Paper,
)

/** The shared chat composer used by the AI chat, the friend chat and the
 *  call screen: a rounded pill for the text and a round send button that
 *  fills with blossom once there is something to send. The field and the
 *  button sit inline, centered against each other. */
@Composable
internal fun ChatComposer(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    enabled: Boolean = true,
    placeholder: String = "Message",
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            Modifier.weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(Yozakura.Panel2)
                .border(1.dp, Yozakura.Line, RoundedCornerShape(24.dp)),
        ) {
            TextField(
                value = draft,
                onValueChange = onDraftChange,
                enabled = enabled,
                placeholder = { Text(placeholder, color = Yozakura.Dim, fontSize = 14.sp) },
                maxLines = 4,
                colors = chatFieldColors(),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.width(10.dp))
        val canSend = enabled && draft.isNotBlank()
        Box(
            Modifier.size(46.dp)
                .background(if (canSend) Yozakura.Blossom else Yozakura.Panel2, CircleShape)
                .border(
                    1.dp,
                    if (canSend) Yozakura.Blossom else Yozakura.Line,
                    CircleShape,
                )
                .clip(CircleShape)
                .clickable(enabled = canSend, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Lucide.Send, "Send", Modifier.size(20.dp),
                tint = if (canSend) Color(0xFF2A0F1D) else Yozakura.Dim,
            )
        }
    }
}

@Composable
private fun ToyButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Yozakura.Panel2)
            .border(1.dp, Yozakura.Line, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(label, color = Yozakura.Moon, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
internal fun MessageBubble(msg: RelayMessage, mine: Boolean) {
    // Same bubble language as the AI chat: panel for what I sent, grape
    // for what arrived from the other side.
    val bg = if (mine) Yozakura.Panel2 else Yozakura.Grape
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            Modifier
                .widthIn(max = 300.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 14.dp, topEnd = 14.dp,
                        bottomStart = if (mine) 14.dp else 4.dp,
                        bottomEnd = if (mine) 4.dp else 14.dp,
                    )
                )
                .background(bg)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(msg.text, color = Yozakura.Paper, fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}