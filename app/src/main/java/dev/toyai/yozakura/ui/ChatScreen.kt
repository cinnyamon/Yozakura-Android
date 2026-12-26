package dev.toyai.yozakura.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.CircleStop
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.PenLine
import com.composables.icons.lucide.Zap
import dev.toyai.yozakura.data.Message
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun ChatScreen(nav: NavHostController, vm: ChatViewModel, chatId: String) {
    val chats by vm.chats.collectAsState()
    val error by vm.error.collectAsState()
    val allTurnError by vm.turnError.collectAsState()
    val streaming by vm.streamingChat.collectAsState()
    val running by vm.runningAction.collectAsState()
    val version by vm.messagesVersion.collectAsState()
    val characters by vm.characters.collectAsState()
    val deviceId by vm.deviceId.collectAsState()
    val patternHead by vm.patternHead.collectAsState()
    val playingPatternId by vm.playingPatternId.collectAsState()
    val aiPatternKey by vm.aiPatternKey.collectAsState()
    val catalogReady by dev.toyai.yozakura.data.Devices.catalogReady.collectAsState()
    val deviceProfile = remember(deviceId, catalogReady) {
        dev.toyai.yozakura.data.Devices.profile(deviceId)
    }
    var pickerOpen by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    val chat = chats.firstOrNull { it.id == chatId }
    // This chat's own turn failure, if the last turn here did not complete.
    val turnError = allTurnError?.takeIf { it.first == chatId }?.second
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
                        .clickable { pickerOpen = true }
                        .padding(vertical = 4.dp),
                ) {
                    Text(chat.character.name, style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.width(8.dp))
            val active = streaming != null || running != null
            IconButton(onClick = { vm.stopAll() }) {
                Icon(
                    Lucide.CircleStop, contentDescription = "Stop",
                    tint = if (active) MaterialTheme.colorScheme.error
                           else MaterialTheme.colorScheme.muted.copy(alpha = 0.5f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // Setup/connection errors live up here; a failed turn's error is shown
        // inside the character's reply box instead, so it never appears twice.
        if (error != null && turnError == null) {
            Text(error!!, color = MaterialTheme.colorScheme.error,
                 style = MaterialTheme.typography.bodyMedium,
                 modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }

        // messages
        BoxWithConstraints(
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            // The list shrinks under the keyboard, which would slide the newest
            // messages out of view; this keeps the reader at the bottom.
            ChatStickToBottom(
                listState = listState,
                itemCount = messages.size,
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
                        "user" -> UserBubble(msg.content)
                        "assistant" -> {
                            // Only the trailing bubble of a live turn waits:
                            // the dots sit inside it and hand over to the words.
                            val waiting =
                                last && streaming == chatId && msg.content.isBlank()
                            if (msg.content.isNotBlank() || waiting ||
                                (last && turnError != null)
                            ) {
                                AssistantBubble(
                                    text = msg.content,
                                    name = chat?.character?.name ?: "AI",
                                    characterId = chat?.character?.id ?: "",
                                    avatar = chat?.character?.avatar,
                                    avatarRes = vm.avatarResFor(chat?.character?.id ?: ""),
                                    pending = waiting,
                                    failure = if (last) turnError else null,
                                )
                            }
                        }
                        else -> {
                            // The playhead only belongs to the tool card whose
                            // exact args are the pattern running right now.
                            val key = msg.args?.trim()
                            val playhead = if (msg.name == "motor_pattern" &&
                                playingPatternId != null && key != null && key == aiPatternKey
                            ) patternHead else null
                            ToolBubble(msg, deviceProfile, playhead = playhead)
                        }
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
            }
        }

        // Composer: the shared pill composer, lifted above the keyboard.
        // Background before the inset padding so the theme surface also
        // paints the strips the keyboard and nav reserves leave behind;
        // the other order exposes the Scaffold background and leaves a
        // seam of a second colour under the input.
        Box(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
        ) {
            ChatComposer(
                draft = draft,
                onDraftChange = { draft = it },
                onSend = {
                    vm.send(chatId, draft)
                    draft = ""
                },
                enabled = streaming == null,
                placeholder = "Say something…",
            )
        }
    }

    if (pickerOpen) {
        AlertDialog(
            onDismissRequest = { pickerOpen = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Switch companion", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    characters.forEach { c ->
                        Text(
                            c.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (c.id == chat?.character?.id) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable {
                                pickerOpen = false
                                nav.navigate("characters")
                            }
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                    ) {
                        Icon(Lucide.PenLine, contentDescription = null,
                             tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Edit companions",
                             style = MaterialTheme.typography.labelLarge,
                             color = MaterialTheme.colorScheme.primary)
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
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
    name: String,
    characterId: String,
    avatar: String? = null,
    avatarRes: Int? = null,
    pending: Boolean = false,
    failure: String? = null,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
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
                    if (failure != null) {
                        if (hasText) Spacer(Modifier.height(6.dp))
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
                                .padding(top = if (hasText || failure != null) 8.dp else 0.dp),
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
    Row(modifier = Modifier.fillMaxWidth()) {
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
 * A tool call rendered as pure design: just the waveform of what the AI
 * built. All the text lives in the long-press details dialog, so the chat
 * stays quiet and visual.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ToolBubble(
    msg: Message,
    profile: dev.toyai.yozakura.data.DeviceProfile? = null,
    playhead: Float? = null,
) {
    val args = remember(msg.args) {
        runCatching {
            kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                .parseToJsonElement(msg.args ?: "{}").jsonObject
        }.getOrNull()
    }
    val isPattern = msg.name == "motor_pattern"
    val steps = args?.get("steps")?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
    val intervalMs = (args?.get("interval_seconds")?.jsonPrimitive?.content
        ?.toFloatOrNull() ?: 1f) * 1000f
    val durationMs = (args?.get("duration_seconds")?.jsonPrimitive?.content
        ?.toFloatOrNull() ?: 0f) * 1000f
    val randomOrder = args?.get("random_order")?.jsonPrimitive?.content == "true"
    val maxIntervalMs = (args?.get("max_interval_seconds")?.jsonPrimitive?.content
        ?.toFloatOrNull() ?: 0f) * 1000f

    val segs = remember(msg.args, profile) {
        if (isPattern && steps.isNotEmpty()) {
            timelineFor(
                steps, intervalMs.toLong(),
                durationMs.toLong().coerceAtLeast(intervalMs.toLong()),
                randomOrder, maxIntervalMs.toLong(),
                seed = (msg.args ?: "").hashCode().toLong(),
                profile = profile,
            )
        } else {
            val action = args?.get("action")?.jsonPrimitive?.content
                ?: msg.commands.firstOrNull()?.substringAfterLast(' ')
            actionWave(action ?: "off", compact = true, profile = profile)
        }
    }
    var details by remember(msg.args) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
            .combinedClickable(onClick = {}, onLongClick = { details = true })
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column {
            // Header: what kind of command this was, plus how long it runs.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Lucide.Zap, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary,
                     modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isPattern) "Pattern" else "Motor",
                    fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (isPattern) {
                    Text(
                        buildString {
                            if (durationMs > 0) append(fmtDur(durationMs / 1000f))
                            append(if (durationMs > 0) " · " else "")
                            append("every ").append(fmtDur(intervalMs / 1000f))
                            if (randomOrder) append(" · shuffle")
                        },
                        fontSize = 10.sp, lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.muted, maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            val chips = if (isPattern) steps else listOfNotNull(
                args?.get("action")?.jsonPrimitive?.content
                    ?: msg.commands.firstOrNull()?.substringAfterLast(' '),
            )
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
                modifier = Modifier.fillMaxWidth().height(44.dp),
                tint = if (isPattern) MaterialTheme.colorScheme.primary else Yozakura.Jade,
            )
        }
    }

    if (details) {
        AlertDialog(
            onDismissRequest = { details = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(if (isPattern) "Pattern" else "Motor") },
            text = {
                Column {
                    if (isPattern) {
                        Text(steps.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "every ${fmtDur(intervalMs / 1000f)}" +
                                (if (durationMs > 0) " · ${fmtDur(durationMs / 1000f)}" else "") +
                                (if (randomOrder) " · random order" else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.muted,
                        )
                    } else {
                        val action = args?.get("action")?.jsonPrimitive?.content
                            ?: msg.commands.firstOrNull()?.substringAfterLast(' ')
                        Text(action ?: "unknown", style = MaterialTheme.typography.bodyMedium)
                    }
                    msg.result?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall,
                             color = MaterialTheme.colorScheme.muted)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { details = false }) { Text("Close") }
            },
        )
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
