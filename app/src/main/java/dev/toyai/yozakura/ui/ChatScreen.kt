package dev.toyai.yozakura.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Zap
import dev.toyai.yozakura.data.Message
import dev.toyai.yozakura.data.ToolChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.PI
import kotlin.math.sin

/** One Json instance for the whole screen: tool-arg parsing happens per chip. */
private val chipArgsJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

@Composable
fun ChatScreen(nav: NavHostController, vm: ChatViewModel, chatId: String) {
    val chats by vm.chats.collectAsState()
    val allTurnError by vm.turnError.collectAsState()
    val streaming by vm.streamingChat.collectAsState()
    val running by vm.runningAction.collectAsState()
    val version by vm.messagesVersion.collectAsState()
    val deviceId by vm.deviceId.collectAsState()
    val patternHead by vm.patternHead.collectAsState()
    val playingPatternId by vm.playingPatternId.collectAsState()
    val aiPatternKey by vm.aiPatternKey.collectAsState()
    val paused by vm.paused.collectAsState()
    val bloomPlaying by vm.bloomPlaying.collectAsState()
    val catalogReady by dev.toyai.yozakura.data.Devices.catalogReady.collectAsState()
    val deviceProfile = remember(deviceId, catalogReady) {
        dev.toyai.yozakura.data.Devices.profile(deviceId)
    }
    var draft by remember { mutableStateOf("") }
    // Photos waiting on the next send, as downscaled data URLs.
    var pendingImages by remember(chatId) { mutableStateOf(listOf<String>()) }
    val vision by vm.visionSupported.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val encoded = withContext(Dispatchers.Default) {
                encodeAttachment(context.contentResolver, uri)
            }
            if (encoded == null) {
                TopToast.show("Could not read that photo.", error = true)
            } else {
                pendingImages = (pendingImages + encoded).takeLast(MAX_ATTACHMENTS)
            }
        }
    }

    val chat = chats.firstOrNull { it.id == chatId }
    // This chat's own turn failure, if the last turn here did not complete.
    val turnError = allTurnError?.takeIf { it.first == chatId }?.second
    // Messages typed while the AI was talking: translucent, sticky at the
    // bottom, released one by one as replies land.
    val queuedAll by vm.queued.collectAsState()
    val queuedForChat = queuedAll[chatId] ?: emptyList()
    // Copy on each bump so LazyColumn sees fresh contents, not a mutated list.
    val messages = remember(chatId, version) { vm.messagesOf(chatId).toList() }
    val listState = rememberLazyListState()
    // A turn that died on a tool call ends on a card, not on a reply box, so
    // its failure still needs the character's own box to land in.
    val orphanError = turnError?.takeIf { messages.lastOrNull()?.role != "assistant" }

    Column(modifier = Modifier.fillMaxSize()) {
        // header: paints behind the status bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            IconButton(onClick = { nav.popBackStack() }) {
                Icon(Lucide.ChevronLeft, contentDescription = "Back",
                     tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (chat != null) {
                CharacterAvatar(chat.character.name, characterAccent(chat.character.id), size = 34, ring = true, avatar = chat.character.avatar, avatarRes = vm.avatarResFor(chat.character.id))
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { nav.navigate("character/${chat.character.id}") }
                        .padding(vertical = 4.dp),
                ) {
                    Text(chat.character.name, style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.width(8.dp))
            // Pause, not stop: it freezes whatever the toy is doing (pattern,
            // lone speed, drawn loop) and the same button resumes it.
            val motorBusy = paused || playingPatternId != null || running != null || bloomPlaying
            IconButton(onClick = { vm.togglePause() }, enabled = motorBusy) {
                Icon(
                    if (paused) Lucide.Play else Lucide.Pause,
                    contentDescription = if (paused) "Resume" else "Pause",
                    tint = when {
                        paused -> MaterialTheme.colorScheme.primary
                        motorBusy -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.muted.copy(alpha = 0.5f)
                    },
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // Setup, connection and motor failures speak through the top toast
        // now; a failed turn's error is shown inside the character's reply
        // box instead, so it never appears twice.

        // messages
        BoxWithConstraints(
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            // The list shrinks under the keyboard, which would slide the newest
            // messages out of view; this keeps the reader at the bottom.
            ChatStickToBottom(
                listState = listState,
                itemCount = messages.size + queuedForChat.size,
                availableHeight = maxHeight.value,
                refreshKey = version,
                screenKey = chatId,
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(vertical = 16.dp),
            ) {
                itemsIndexed(messages) { index, msg ->
                    val last = index == messages.lastIndex
                    when (msg.role) {
                        "user" -> UserBubble(msg.content, msg.images)
                        "assistant" -> {
                            // Only the trailing bubble of a live turn waits:
                            // the dots sit inside it and hand over to the words.
                            val waiting =
                                last && streaming == chatId && msg.content.isBlank()
                            if (msg.content.isNotBlank() || msg.tools.isNotEmpty() ||
                                waiting || (last && turnError != null)
                            ) {
                                AssistantBubble(
                                    text = msg.content,
                                    tools = msg.tools,
                                    profile = deviceProfile,
                                    name = chat?.character?.name ?: "AI",
                                    characterId = chat?.character?.id ?: "",
                                    avatar = chat?.character?.avatar,
                                    avatarRes = vm.avatarResFor(chat?.character?.id ?: ""),
                                    pending = waiting,
                                    streaming = streaming == chatId,
                                    patternRunning = playingPatternId != null,
                                    patternKey = aiPatternKey,
                                    playhead = patternHead,
                                    failure = if (last) turnError else null,
                                )
                            }
                        }
                        else -> {} // nothing else renders: one turn is one bubble
                    }
                }
                if (orphanError != null) {
                    item {
                        PendingBubble(
                            name = chat?.character?.name ?: "AI",
                            characterId = chat?.character?.id ?: "",
                            avatar = chat?.character?.avatar,
                            avatarRes = vm.avatarResFor(chat?.character?.id ?: ""),
                            failure = orphanError,
                        )
                    }
                }
                // The queue sticks to the bottom: translucent bubbles that
                // wait their turn behind the in-flight reply.
                items(queuedForChat.size) { i ->
                    QueuedBubble(
                        text = queuedForChat[i].text,
                        images = queuedForChat[i].images,
                        onDrop = { vm.dropQueued(chatId, i) },
                    )
                }
            }
        }

        // Composer: the shared pill composer, lifted above the keyboard.
        // Background before the inset padding so the theme surface also
        // paints the strips the keyboard and nav reserves leave behind;
        // the other order exposes the Scaffold background and leaves a
        // seam of a second colour under the input.
        Column(
            Modifier.fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.surface,
                    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                )
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
        ) {
            // Chosen photos sit on the band above the composer, left
            // aligned, with the add button beside them; the pill itself
            // keeps its size and the band grows to fit the tiles.
            if (vision && pendingImages.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp),
                ) {
                    pendingImages.forEachIndexed { i, url ->
                        AttachmentTile(
                            url, tileSize = 56.dp,
                            onRemove = {
                                pendingImages =
                                    pendingImages.filterIndexed { j, _ -> j != i }
                            },
                        )
                    }
                    if (pendingImages.size < MAX_ATTACHMENTS) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable {
                                    pickImage.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Lucide.Plus, "Add a photo",
                                Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.muted,
                            )
                        }
                    }
                }
            }
            ChatComposer(
                draft = draft,
                onDraftChange = { draft = it },
                onSend = {
                    vm.send(chatId, draft, pendingImages)
                    draft = ""
                    pendingImages = emptyList()
                },
                // The composer stays alive mid-reply: a send while the AI
                // talks queues up instead of racing a second turn.
                placeholder = if (streaming == chatId) {
                    "Queued until this reply lands"
                } else {
                    "Say something…"
                },
                // Photos ride on the band; the picker only appears on
                // models that can actually see images.
                attachedImages = pendingImages,
                onAttach = if (vision) {
                    {
                        pickImage.launch(
                            PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly
                            )
                        )
                    }
                } else null,
            )
        }
    }

}

@Composable
private fun UserBubble(text: String, images: List<String> = emptyList()) {
    val enterA = enterState()
    Row(
        modifier = Modifier.fillMaxWidth().alpha(enterA).offset(y = ((1f - enterA) * 10f).dp),
        horizontalArrangement = Arrangement.End,
    ) {
        Column(horizontalAlignment = Alignment.End) {
            if (images.isNotEmpty()) {
                AttachmentThumbnails(images, tileSize = 110.dp)
                if (text.isNotBlank()) Spacer(Modifier.height(8.dp))
            }
            if (text.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .clip(
                            RoundedCornerShape(
                                topStart = 16.dp, topEnd = 16.dp,
                                bottomStart = 16.dp, bottomEnd = 4.dp,
                            )
                        )
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                ) {
                    Text(
                        text,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}

/**
 * A message typed while the AI was still talking: the same bubble shape, but
 * translucent and captioned, so it reads as waiting rather than sent. It
 * sticks to the bottom of the list and goes out when the reply above it
 * lands; holding it drops it back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueuedBubble(
    text: String,
    images: List<String> = emptyList(),
    onDrop: () -> Unit,
) {
    val enterA = enterState()
    Row(
        modifier = Modifier.fillMaxWidth().alpha(enterA).offset(y = ((1f - enterA) * 10f).dp),
        horizontalArrangement = Arrangement.End,
    ) {
        Column(horizontalAlignment = Alignment.End) {
            if (images.isNotEmpty()) {
                AttachmentThumbnails(images, tileSize = 110.dp)
                Spacer(Modifier.height(8.dp))
            }
            if (text.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .clip(
                            RoundedCornerShape(
                                topStart = 16.dp, topEnd = 16.dp,
                                bottomStart = 16.dp, bottomEnd = 4.dp,
                            )
                        )
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                        .combinedClickable(onClick = {}, onLongClick = onDrop)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                ) {
                    Text(
                        text,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                Spacer(Modifier.height(3.dp))
            }
            Text(
                "In Queue",
                color = MaterialTheme.colorScheme.muted,
                fontSize = 10.sp, lineHeight = 13.sp,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
    }
}

/**
 * The character's reply box. [pending] is true while its turn is still being
 * written and it has no words yet: three dots pulse inside this same bubble,
 * then fade out as the first token lands, so the reply never jumps from a
 * separate waiting message into a new one. [failure] replaces the dots with
 * why the turn did not come back.
 */
@Composable
private fun AssistantBubble(
    text: String,
    tools: List<ToolChip> = emptyList(),
    profile: dev.toyai.yozakura.data.DeviceProfile? = null,
    name: String,
    characterId: String,
    avatar: String? = null,
    avatarRes: Int? = null,
    pending: Boolean = false,
    streaming: Boolean = false,
    patternRunning: Boolean = false,
    patternKey: String? = null,
    playhead: Float? = null,
    failure: String? = null,
) {
    val enterA = enterState()
    Row(modifier = Modifier.fillMaxWidth().alpha(enterA).offset(y = ((1f - enterA) * 10f).dp)) {
        CharacterAvatar(name, characterAccent(characterId), size = 30, ring = true,
                        avatar = avatar, avatarRes = avatarRes)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium,
                 fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
                 modifier = Modifier.padding(bottom = 4.dp))
            Box(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = 4.dp, topEnd = 16.dp,
                            bottomStart = 16.dp, bottomEnd = 16.dp,
                        )
                    )
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 15.dp, vertical = 11.dp),
            ) {
                val content = MaterialTheme.colorScheme.onSecondaryContainer
                val waiting = pending && failure == null
                val dotsAlpha by animateFloatAsState(
                    targetValue = if (waiting) 1f else 0f,
                    animationSpec = tween(240),
                    label = "dots",
                )
                val hasText = text.isNotBlank()
                Column {
                    if (hasText) {
                        Text(
                            richText(text, content),
                            style = MaterialTheme.typography.bodyLarge,
                            color = content,
                        )
                    }
                    // The motor calls this message made ride inside the same
                    // bubble: one turn is one message, words and chips together.
                    tools.forEachIndexed { i, chip ->
                        if (hasText || i > 0) Spacer(Modifier.height(8.dp))
                        // The playhead only belongs to the chip whose exact
                        // args are the pattern running right now.
                        val ph = if (chip.name == "motor_pattern" && patternRunning &&
                            chip.args?.trim() == patternKey
                        ) playhead else null
                        ToolChipCard(
                            chip = chip,
                            profile = profile,
                            playhead = ph,
                            pending = streaming && chip.result == null,
                        )
                    }
                    if (failure != null) {
                        if (hasText || tools.isNotEmpty()) Spacer(Modifier.height(6.dp))
                        Text(
                            failure,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (dotsAlpha > 0.01f) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .alpha(dotsAlpha)
                                .padding(top = if (hasText || failure != null || tools.isNotEmpty()) 8.dp else 0.dp),
                        ) {
                            TypingDots(content)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The character's reply box for a turn that failed on something other than
 * its own words (a tool card was the last thing written): three dots give way
 * to the error, in the same shell as an assistant bubble, so the conversation
 * reads as one continuous thread.
 */
@Composable
private fun PendingBubble(
    name: String,
    characterId: String,
    avatar: String?,
    avatarRes: Int?,
    failure: String?,
) {
    val enterA = enterState()
    Row(modifier = Modifier.fillMaxWidth().alpha(enterA).offset(y = ((1f - enterA) * 10f).dp)) {
        CharacterAvatar(name, characterAccent(characterId), size = 30, ring = true,
                        avatar = avatar, avatarRes = avatarRes)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium,
                 fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
                 modifier = Modifier.padding(bottom = 4.dp))
            Box(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = 4.dp, topEnd = 16.dp,
                            bottomStart = 16.dp, bottomEnd = 16.dp,
                        )
                    )
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 15.dp, vertical = 12.dp),
            ) {
                if (failure != null) {
                    Text(
                        failure,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    TypingDots(MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
    }
}

/** Every bubble gets its own entrance: a short fade with a small lift. */
@Composable
private fun enterState(): Float {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val a by animateFloatAsState(targetValue = if (go) 1f else 0f, tween(240), label = "enter")
    return a
}

/** Three dots rising and falling one after another: the AI is writing. */
@Composable
private fun TypingDots(tint: Color) {
    val transition = rememberInfiniteTransition(label = "typing")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.padding(vertical = 2.dp),
    ) {
        repeat(3) { i ->
            val p = transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1100, delayMillis = i * 160),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "dot$i",
            ).value
            // One soft hump per cycle: brighten and lift mid-flight, rest at
            // both ends, so the stagger reads as a wave travelling the dots.
            val hump = sin(PI * p.toDouble()).toFloat().coerceIn(0f, 1f)
            Box(
                Modifier
                    .size(7.dp)
                    .offset(y = (-2.5f * hump).dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.25f + 0.75f * hump)),
            )
        }
    }
}

/**
 * A tool call rendered inside its assistant bubble as pure design. Collapsed
 * by default it is just a slim label row, so the chat never fills with
 * waveform cards; a tap opens the full pattern - steps, waveform and the
 * result - with a smooth expand that grows the bubble. One turn is one
 * message: the words above and this chip are the same message.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ToolChipCard(
    chip: ToolChip,
    profile: dev.toyai.yozakura.data.DeviceProfile? = null,
    playhead: Float? = null,
    pending: Boolean = false,
) {
    val args = remember(chip.args) {
        runCatching {
            chipArgsJson.parseToJsonElement(chip.args ?: "{}").jsonObject
        }.getOrNull()
    }
    val isPattern = chip.name == "motor_pattern"
    val steps = args?.get("steps")?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
    val intervalMs = (args?.get("interval_seconds")?.jsonPrimitive?.content
        ?.toFloatOrNull() ?: 1f) * 1000f
    val durationMs = (args?.get("duration_seconds")?.jsonPrimitive?.content
        ?.toFloatOrNull() ?: 0f) * 1000f
    val randomOrder = args?.get("random_order")?.jsonPrimitive?.content == "true"
    val maxIntervalMs = (args?.get("max_interval_seconds")?.jsonPrimitive?.content
        ?.toFloatOrNull() ?: 0f) * 1000f

    val segs = remember(chip.args, profile) {
        if (isPattern && steps.isNotEmpty()) {
            timelineFor(
                steps, intervalMs.toLong(),
                durationMs.toLong().coerceAtLeast(intervalMs.toLong()),
                randomOrder, maxIntervalMs.toLong(),
                seed = (chip.args ?: "").hashCode().toLong(),
                profile = profile,
            )
        } else {
            val action = args?.get("action")?.jsonPrimitive?.content
                ?: chip.commands.firstOrNull()?.substringAfterLast(' ')
            actionWave(action ?: "off", compact = true, profile = profile)
        }
    }
    val chips = if (isPattern) steps else listOfNotNull(
        args?.get("action")?.jsonPrimitive?.content
            ?: chip.commands.firstOrNull()?.substringAfterLast(' '),
    )
    // One-line summary shown in the collapsed header: the run schedule for a
    // pattern, the action name for a single motor call.
    val meta = if (isPattern) {
        buildString {
            if (durationMs > 0) append(fmtDur(durationMs / 1000f))
            append(if (durationMs > 0) " · " else "")
            append("every ").append(fmtDur(intervalMs / 1000f))
            if (randomOrder) append(" · shuffle")
        }
    } else {
        chips.firstOrNull()?.let { act -> profile?.actionById(act)?.label ?: act } ?: "off"
    }

    var expanded by remember(chip.id, chip.args) { mutableStateOf(false) }
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(240),
        label = "chip-chevron",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.35f))
            .combinedClickable(onClick = { expanded = !expanded })
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column {
            // Header: always visible - what kind of call this was and a peek
            // at its schedule, so a collapsed chip still says something.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Lucide.Zap, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary,
                     modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isPattern) "Pattern" else "Motor",
                    fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                if (pending && !expanded) {
                    // A call still in flight keeps the waiting dots alive even
                    // while collapsed, so a turn never looks frozen.
                    TypingDots(MaterialTheme.colorScheme.tertiary)
                }
                Text(
                    meta,
                    fontSize = 10.sp, lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.muted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Lucide.ChevronDown,
                    contentDescription = if (expanded) "Hide pattern" else "Show pattern",
                    tint = MaterialTheme.colorScheme.muted,
                    modifier = Modifier.size(15.dp).rotate(chevronAngle),
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                ) + fadeIn(tween(200)),
                exit = shrinkVertically(
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                ) + fadeOut(tween(140)),
            ) {
                Column {
                    Spacer(Modifier.height(7.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        chips.forEach { act -> MiniStepChip(act, profile) }
                    }
                    Spacer(Modifier.height(8.dp))
                    WaveformView(
                        segs = segs,
                        progress = playhead,
                        modifier = Modifier.fillMaxWidth().height(38.dp),
                        tint = if (isPattern) MaterialTheme.colorScheme.primary else Yozakura.Jade,
                    )
                    chip.result?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall,
                             color = MaterialTheme.colorScheme.muted)
                    }
                    if (pending) {
                        Spacer(Modifier.height(7.dp))
                        TypingDots(MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
        }
    }
}

/** A tiny pill naming one step of a pattern: its label plus its wave. */
@Composable
private fun MiniStepChip(
    action: String,
    profile: dev.toyai.yozakura.data.DeviceProfile? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 7.dp, vertical = 4.dp),
    ) {
        val label = profile?.actionById(action)?.label ?: when {
            action.startsWith("speed") -> action.removePrefix("speed")
            action.startsWith("pattern") -> "P" + action.removePrefix("pattern")
            else -> action
        }
        Text(label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
             fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
             maxLines = 1, softWrap = false)
        Spacer(Modifier.width(5.dp))
        ActionViz(action, modifier = Modifier.width(24.dp).height(10.dp),
                  tint = MaterialTheme.colorScheme.secondary, profile = profile)
    }
}

private fun fmtDur(s: Float): String =
    if (s >= 60f) {
        val m = (s / 60f).toInt(); val r = (s % 60f).toInt()
        if (r == 0) "${m}m" else "${m}m ${r}s"
    } else if (s == s.toLong().toFloat()) "${s.toLong()}s" else "${"%.1f".format(s)}s"
