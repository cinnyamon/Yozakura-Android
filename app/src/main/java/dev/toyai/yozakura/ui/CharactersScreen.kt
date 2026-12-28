package dev.toyai.yozakura.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.PenLine
import com.composables.icons.lucide.Plus
import dev.toyai.yozakura.data.CharacterInfo
import dev.toyai.yozakura.data.CharacterStore
import kotlin.math.roundToInt

private data class CharacterDraft(
    val existingId: String?,
    val isBuiltin: Boolean,
    val customized: Boolean,
    val name: String,
    val description: String,
    val tagline: String,
    val tags: String,
    val greeting: String,
    val systemPrompt: String,
    val temperature: Float,
    val patternTools: Boolean,
    val avatar: String?,
) {
    companion object {
        fun new() = CharacterDraft(
            null, false, false, "", "", "", "", "", "", 0.6f, true, null,
        )
        fun from(c: CharacterInfo) = CharacterDraft(
            existingId = c.id,
            isBuiltin = c.builtin,
            customized = c.customized,
            name = c.name,
            description = c.description,
            tagline = c.tagline,
            tags = c.tags.joinToString(", "),
            greeting = c.greeting.orEmpty(),
            systemPrompt = c.systemPrompt,
            temperature = c.temperature,
            patternTools = c.patternTools,
            avatar = c.avatar,
        )
    }
}

/** Comma separated tag input -> lowercase, trimmed, deduped, capped chips. */
private fun parseTags(raw: String): List<String> {
    val out = mutableListOf<String>()
    for (part in raw.split(',')) {
        val tag = part.trim().lowercase().take(CharacterStore.TAG_MAX)
        if (tag.isNotEmpty() && tag !in out) out.add(tag)
    }
    return out
}

@Composable
fun CharactersScreen(nav: NavHostController, vm: ChatViewModel, initialEditId: String? = null) {
    val characters by vm.characters.collectAsState()
    var draft by remember { mutableStateOf<CharacterDraft?>(null) }
    var editorKey by remember { mutableStateOf(0) }

    BackHandler(enabled = draft != null) { draft = null }

    // Deep link from the companion bio page: open the editor straight on this
    // character once the roster has loaded.
    var openedEdit by remember { mutableStateOf(false) }
    LaunchedEffect(initialEditId, characters) {
        if (openedEdit || initialEditId == null) return@LaunchedEffect
        val target = characters.firstOrNull { it.id == initialEditId } ?: return@LaunchedEffect
        openedEdit = true
        editorKey++
        draft = CharacterDraft.from(target)
    }

    val current = draft
    if (current == null) {
        CompanionList(
            characters = characters,
            vm = vm,
            onBack = { nav.popBackStack() },
            onNew = {
                editorKey++
                draft = CharacterDraft.new()
            },
            onEdit = {
                editorKey++
                draft = CharacterDraft.from(it)
            },
        )
    } else {
        key(editorKey) {
            CharacterEditor(
                initial = current,
                templates = characters.filter { it.builtin },
                vm = vm,
                onBack = { draft = null },
                onSaved = { draft = null },
            )
        }
    }
}

@Composable
private fun CompanionList(
    characters: List<CharacterInfo>,
    vm: ChatViewModel,
    onBack: () -> Unit,
    onNew: () -> Unit,
    onEdit: (CharacterInfo) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Lucide.ChevronLeft, contentDescription = "Back",
                     tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ScreenTitle("Companions", modifier = Modifier.weight(1f))
            Button(
                onClick = onNew,
                colors = primaryButtonColors(),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp),
            ) {
                Icon(Lucide.Plus, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("New", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(
            "Tap a companion to change their greeting or definition. Changes apply to new and existing chats.",
            color = MaterialTheme.colorScheme.muted,
            fontSize = 12.sp, lineHeight = 17.sp,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 14.dp),
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(characters, key = { it.id }) { c ->
                CompanionCard(c, vm) { onEdit(c) }
            }
        }
    }
}

@Composable
private fun CompanionCard(c: CharacterInfo, vm: ChatViewModel, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        CharacterAvatar(
            c.name, characterAccent(c.id), size = 44, ring = true,
            avatar = c.avatar, avatarRes = vm.avatarResFor(c.id),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    c.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!c.patternTools) {
                    Spacer(Modifier.width(8.dp))
                    CharacterTag("No toy", MaterialTheme.colorScheme.muted)
                }
                if (!c.builtin) {
                    Spacer(Modifier.width(8.dp))
                    CharacterTag("Custom", MaterialTheme.colorScheme.primary)
                } else if (c.customized) {
                    Spacer(Modifier.width(8.dp))
                    CharacterTag("Edited", MaterialTheme.colorScheme.tertiary)
                }
            }
            if (c.tagline.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    c.tagline,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp, lineHeight = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (c.description.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    c.description,
                    color = MaterialTheme.colorScheme.muted,
                    fontSize = 12.sp, lineHeight = 16.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(Lucide.PenLine, contentDescription = "Edit", tint = MaterialTheme.colorScheme.muted,
             modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun CharacterTag(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun CharacterEditor(
    initial: CharacterDraft,
    templates: List<CharacterInfo>,
    vm: ChatViewModel,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var description by remember { mutableStateOf(initial.description) }
    var tagline by remember { mutableStateOf(initial.tagline) }
    var tagsText by remember { mutableStateOf(initial.tags) }
    var greeting by remember { mutableStateOf(initial.greeting) }
    var systemPrompt by remember { mutableStateOf(initial.systemPrompt) }
    var temperature by remember { mutableStateOf(initial.temperature) }
    var patternTools by remember { mutableStateOf(initial.patternTools) }
    var nameError by remember { mutableStateOf(false) }
    var promptError by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    // Gallery pick not saved yet, and whether the current photo was removed.
    var pickedAvatar by remember { mutableStateOf<android.net.Uri?>(null) }
    var removeAvatar by remember { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pickedAvatar = uri
            removeAvatar = false
        }
    }
    val hasPhoto = pickedAvatar != null || (initial.avatar != null && !removeAvatar)
    val previewAvatar = pickedAvatar?.toString()
        ?: if (removeAvatar) null else initial.avatar

    fun applyTemplate(c: CharacterInfo?) {
        if (c == null) {
            name = ""
            description = ""
            tagline = ""
            tagsText = ""
            greeting = ""
            systemPrompt = ""
            temperature = 0.6f
            patternTools = true
        } else {
            name = c.name + " Copy"
            description = c.description
            tagline = c.tagline
            tagsText = c.tags.joinToString(", ")
            greeting = c.greeting.orEmpty()
            systemPrompt = c.systemPrompt
            temperature = c.temperature
            patternTools = c.patternTools
        }
        nameError = false
        promptError = false
        saveError = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Lucide.ChevronLeft, contentDescription = "Back",
                     tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ScreenTitle(
                if (initial.existingId == null) "New companion" else "Edit companion",
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            if (initial.existingId == null) "Give them a name, a voice and the rules they follow."
            else "Change who they are and how they speak.",
            color = MaterialTheme.colorScheme.muted,
            fontSize = 12.sp, lineHeight = 17.sp,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 14.dp),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            CharacterAvatar(
                name.ifBlank { "?" }, characterAccent(initial.existingId ?: "new"),
                size = 52, ring = true, avatar = previewAvatar,
                avatarRes = vm.avatarResFor(initial.existingId.orEmpty()),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Profile picture",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "A photo shows up everywhere this companion appears.",
                    color = MaterialTheme.colorScheme.muted,
                    fontSize = 11.sp, lineHeight = 15.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = !saving,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text(
                            if (hasPhoto) "Change photo" else "Add photo",
                            color = MaterialTheme.colorScheme.primary, fontSize = 12.5.sp,
                        )
                    }
                    if (hasPhoto) {
                        TextButton(
                            onClick = {
                                pickedAvatar = null
                                removeAvatar = true
                            },
                            enabled = !saving,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) {
                            Text(
                                "Remove",
                                color = MaterialTheme.colorScheme.tertiary, fontSize = 12.5.sp,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        if (initial.existingId == null && templates.isNotEmpty()) {
            Text(
                "Start from",
                color = MaterialTheme.colorScheme.muted,
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold, lineHeight = 15.sp,
                modifier = Modifier.padding(start = 2.dp, bottom = 7.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                TemplateChip("Blank") { applyTemplate(null) }
                templates.forEach { c ->
                    TemplateChip(c.name) { applyTemplate(c) }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        OutlinedTextField(
            value = name,
            onValueChange = {
                if (it.length <= 60) {
                    name = it
                    if (it.isNotBlank()) nameError = false
                }
            },
            label = { Text("Name") },
            placeholder = { Text("e.g. Mochi") },
            singleLine = true,
            isError = nameError,
            colors = surfaceFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        if (nameError) {
            Text("Give this companion a name.", color = MaterialTheme.colorScheme.error,
                 fontSize = 11.sp, lineHeight = 15.sp,
                 modifier = Modifier.padding(start = 4.dp, top = 3.dp))
        }
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = description,
            onValueChange = { if (it.length <= 200) description = it },
            label = { Text("Description") },
            placeholder = { Text("A short line shown on your chat list") },
            singleLine = true,
            colors = surfaceFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = tagline,
            onValueChange = { if (it.length <= CharacterStore.TAGLINE_MAX) tagline = it },
            label = { Text("Tagline") },
            placeholder = { Text("One line under the name that sets the tone") },
            singleLine = true,
            colors = surfaceFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = tagsText,
            onValueChange = { if (it.length <= 200) tagsText = it },
            label = { Text("Tags") },
            placeholder = { Text("Comma separated, e.g. teasing, kitsune, fantasy") },
            singleLine = true,
            colors = surfaceFieldColors(),
            supportingText = {
                val count = parseTags(tagsText).size
                Text(
                    if (count > CharacterStore.TAGS_MAX) {
                        "At most ${CharacterStore.TAGS_MAX} tags"
                    } else {
                        "$count / ${CharacterStore.TAGS_MAX}"
                    },
                    color = if (count > CharacterStore.TAGS_MAX) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.muted
                    },
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        val tagPreview = parseTags(tagsText)
        if (tagPreview.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 6.dp),
            ) {
                tagPreview.forEach { t ->
                    CharacterTag(t, MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = greeting,
            onValueChange = { if (it.length <= 2000) greeting = it },
            label = { Text("Greeting") },
            placeholder = { Text("*yawns and curls her tail around you* You're finally here...") },
            minLines = 3,
            maxLines = 6,
            colors = surfaceFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = systemPrompt,
            onValueChange = {
                if (it.length <= 12000) {
                    systemPrompt = it
                    if (it.isNotBlank()) promptError = false
                }
            },
            label = { Text("Definition") },
            placeholder = {
                Text("You are Mochi, a sleepy shrine fox...\n\nDescribe their personality, how they speak, and how they treat you.")
            },
            minLines = 7,
            maxLines = 14,
            isError = promptError,
            colors = surfaceFieldColors(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 170.dp),
        )
        if (promptError) {
            Text("Write a definition so the model knows who to be.",
                 color = MaterialTheme.colorScheme.error,
                 fontSize = 11.sp, lineHeight = 15.sp,
                 modifier = Modifier.padding(start = 4.dp, top = 3.dp))
        } else {
            Text(
                "Personality, backstory, speech patterns and rules. Platform safety and roleplay rules are added on top and cannot be changed here.",
                color = MaterialTheme.colorScheme.muted,
                fontSize = 11.sp, lineHeight = 15.sp,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
        }
        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Temperature", color = MaterialTheme.colorScheme.onSurface,
                         fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("How adventurous the replies feel. Low keeps them on the script, high lets them improvise.",
                         color = MaterialTheme.colorScheme.muted, fontSize = 11.sp, lineHeight = 15.sp)
                }
                Text(
                    fmtSpeed(temperature),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(6.dp))
            MiniSlider(
                value = temperature,
                range = 0f..1.5f,
                accent = MaterialTheme.colorScheme.primary,
                onChange = { temperature = (it * 100f).roundToInt() / 100f },
                onDone = {},
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("0", color = MaterialTheme.colorScheme.muted, fontSize = 10.sp)
                Text("1.5", color = MaterialTheme.colorScheme.muted, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(12.dp))

        // Toy control: off means the model never receives motor tool calls in
        // this character's chats, so it cannot drive the device even by accident.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Toy control", color = MaterialTheme.colorScheme.onSurface,
                     fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (patternTools)
                        "They can drive the toy with tool calls while you chat."
                    else
                        "No tool calls: they simply converse, with no device control.",
                    color = MaterialTheme.colorScheme.muted,
                    fontSize = 11.sp, lineHeight = 15.sp,
                )
            }
            Spacer(Modifier.width(10.dp))
            Switch(
                checked = patternTools,
                onCheckedChange = { patternTools = it },
                enabled = !saving,
            )
        }
        Spacer(Modifier.height(16.dp))

        val failure = saveError ?: actionError
        if (failure != null) {
            Text(
                failure,
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    nameError = name.isBlank()
                    promptError = systemPrompt.isBlank()
                    if (nameError || promptError) return@Button
                    saving = true
                    saveError = null
                    vm.saveCharacter(
                        id = initial.existingId,
                        name = name,
                        description = description,
                        greeting = greeting,
                        systemPrompt = systemPrompt,
                        temperature = temperature,
                        tagline = tagline,
                        tags = parseTags(tagsText),
                        patternTools = patternTools,
                        avatarUri = pickedAvatar,
                        removeAvatar = removeAvatar && initial.avatar != null,
                    ) { err ->
                        saving = false
                        if (err == null) onSaved() else saveError = err
                    }
                },
                enabled = !saving,
                colors = primaryButtonColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp),
            ) { Text(if (saving) "Saving..." else "Save", fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
            Button(
                onClick = onBack,
                enabled = !saving,
                colors = secondaryButtonColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(48.dp),
            ) { Text("Cancel", fontSize = 14.sp) }
        }

        if (initial.existingId != null && initial.isBuiltin && initial.customized) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { confirm = "reset" }) {
                Text("Reset to original", color = MaterialTheme.colorScheme.tertiary, fontSize = 13.sp)
            }
        }
        if (initial.existingId != null && !initial.isBuiltin) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { confirm = "delete" }) {
                Text("Delete companion", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirm == "reset" && initial.existingId != null) {
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Reset to original?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text("This restores ${initial.name}'s original description, greeting, prompt, temperature and photo.",
                     color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    saving = true
                    vm.resetCharacter(initial.existingId) { err ->
                        saving = false
                        if (err == null) onSaved() else actionError = err
                    }
                }) { Text("Reset", color = MaterialTheme.colorScheme.tertiary) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("Keep") }
            },
        )
    }
    if (confirm == "delete" && initial.existingId != null) {
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Delete companion?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text("Chats with ${initial.name} will switch back to the default companion and start fresh.",
                     color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    saving = true
                    vm.deleteCharacter(initial.existingId) { err ->
                        saving = false
                        if (err == null) onSaved() else actionError = err
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("Keep") }
            },
        )
    }
}

@Composable
private fun TemplateChip(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
