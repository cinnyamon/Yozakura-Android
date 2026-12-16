package dev.toyai.yozakura.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Send
import dev.toyai.yozakura.data.Message
import kotlinx.coroutines.delay

@Composable
fun ChatScreen(nav: NavHostController, vm: ChatViewModel, chatId: String) {
    val chats by vm.chats.collectAsState()
    val error by vm.error.collectAsState()
    val streaming by vm.streamingChat.collectAsState()
    val version by vm.messagesVersion.collectAsState()
    val characters by vm.characters.collectAsState()
    var pickerOpen by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    val chat = chats.firstOrNull { it.id == chatId }
    // Copy on each bump so LazyColumn sees fresh contents, not a mutated list.
    val messages = remember(chatId, version) { vm.messagesOf(chatId).toList() }
    val listState = rememberLazyListState()

    // Stick to the bottom as content arrives. On first open, force-scroll once
    // (waiting for layout); afterwards only follow if the reader is already
    // near the bottom, so scrolling back through history isn't fought.
    var initialScrollDone by remember(chatId) { mutableStateOf(false) }
    LaunchedEffect(chatId, version) {
        while (listState.layoutInfo.visibleItemsInfo.isEmpty()) delay(16)
        if (messages.isEmpty()) return@LaunchedEffect
        val lastVisible = listState.layoutInfo.visibleItemsInfo.last().index
        val nearBottom = lastVisible >= messages.lastIndex - 2
        if (!initialScrollDone || nearBottom) {
            listState.scrollToItem(messages.lastIndex)
            initialScrollDone = true
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(Yozakura.Ink)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            IconButton(onClick = { nav.popBackStack() }) {
                Icon(Lucide.ChevronLeft, contentDescription = "Back",
                     tint = Yozakura.Soft)
            }
            if (chat != null) {
                CharacterAvatar(chat.character.name, characterAccent(chat.character.id), size = 34, ring = true, avatar = chat.character.avatar)
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { pickerOpen = true }
                        .padding(vertical = 4.dp),
                ) {
                    Text(chat.character.name, style = MaterialTheme.typography.titleMedium)
                    Text(chat.title, style = MaterialTheme.typography.labelMedium,
                         maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { vm.stopAll() }) {
                Text("STOP", color = Yozakura.Blush, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }

        if (error != null) {
            Text(error!!, color = Yozakura.Blush, style = MaterialTheme.typography.bodyMedium,
                 modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }

        // messages
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp),
        ) {
            items(messages) { msg ->
                when (msg.role) {
                    "user" -> UserBubble(msg.content)
                    "assistant" -> AssistantBubble(msg.content, chat?.character?.name ?: "AI",
                                                   chat?.character?.id ?: "", chat?.character?.avatar)
                    else -> ToolBubble(msg)
                }
            }
        }

        // composer - imePadding lifts it above the keyboard
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .background(Yozakura.Ink)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            TextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Say something…", color = Yozakura.Dim) },
                enabled = streaming == null,
                maxLines = 4,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Yozakura.Panel,
                    unfocusedContainerColor = Yozakura.Panel,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    cursorColor = Yozakura.Blossom,
                    focusedTextColor = Yozakura.Paper,
                    unfocusedTextColor = Yozakura.Paper,
                ),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                enabled = streaming == null && draft.isNotBlank(),
                onClick = {
                    vm.send(chatId, draft)
                    draft = ""
                },
            ) {
                Icon(Lucide.Send, contentDescription = "Send",
                     tint = if (streaming == null && draft.isNotBlank()) Yozakura.Blossom else Yozakura.Dim)
            }
        }
    }

    if (pickerOpen) {
        AlertDialog(
            onDismissRequest = { pickerOpen = false },
            containerColor = Yozakura.Panel,
            title = { Text("Switch companion", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    characters.forEach { c ->
                        Text(
                            c.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (c.id == chat?.character?.id) Yozakura.Blossom else Yozakura.Paper,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable {
                                    vm.setCharacter(chatId, c.id)
                                    pickerOpen = false
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickerOpen = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp, topEnd = 16.dp,
                        bottomStart = 16.dp, bottomEnd = 4.dp,
                    )
                )
                .background(Yozakura.Panel2)
                .padding(horizontal = 16.dp, vertical = 11.dp),
        ) {
            Text(text, color = Yozakura.Paper, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun AssistantBubble(text: String, name: String, characterId: String, avatar: String? = null) {
    Row(modifier = Modifier.fillMaxWidth()) {
        CharacterAvatar(name, characterAccent(characterId), size = 30, ring = true, avatar = avatar)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium,
                 fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
                 modifier = Modifier.padding(bottom = 4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(
                        RoundedCornerShape(
                            topStart = 4.dp, topEnd = 16.dp,
                            bottomStart = 16.dp, bottomEnd = 16.dp,
                        )
                    )
                    .background(Yozakura.Grape)
                    .padding(horizontal = 15.dp, vertical = 11.dp),
            ) {
                Text(richText(text), style = MaterialTheme.typography.bodyLarge,
                     color = Yozakura.Paper.copy(alpha = 0.94f))
            }
        }
    }
}

@Composable
private fun ToolBubble(msg: Message) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(Yozakura.Panel.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column {
            Text("motor · ${msg.name ?: "action"}", style = MaterialTheme.typography.labelMedium,
                 color = Yozakura.Lantern)
            msg.commands.forEach {
                Text(it.substringAfterLast(' '), style = MaterialTheme.typography.labelMedium,
                     color = Yozakura.Jade, fontFamily = FontFamily.Monospace)
            }
            msg.result?.let {
                Text(if (msg.commands.isEmpty()) "running…" else it,
                     style = MaterialTheme.typography.labelMedium,
                     color = if (msg.result == null) Yozakura.Dim else Yozakura.Dim)
            }
        }
    }
}