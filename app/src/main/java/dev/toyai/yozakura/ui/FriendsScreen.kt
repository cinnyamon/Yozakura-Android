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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Flower2
import com.composables.icons.lucide.KeyRound
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.LogOut
import com.composables.icons.lucide.Phone
import com.composables.icons.lucide.UserPlus
import dev.toyai.yozakura.R
import dev.toyai.yozakura.data.RelayFriend

/**
 * Friends tab: sign in to the relay, manage the friend list, create invite
 * codes and accept someone else's.
 */
@Composable
fun FriendsScreen(nav: NavHostController, vm: FriendsViewModel) {
    val me by vm.me.collectAsState()
    val friends by vm.friends.collectAsState()
    val unread by vm.unread.collectAsState()
    val socketOnline by vm.socketOnline.collectAsState()
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()
    val myInvite by vm.myInvite.collectAsState()
    val incomingCall by vm.incomingCall.collectAsState()
    val callNotice by vm.callNotice.collectAsState()
    val activeCall by vm.activeCall.collectAsState()

    var serverUrl by remember { mutableStateOf(vm.settings.relayUrl) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showMyCode by remember { mutableStateOf(false) }
    var showEnterCode by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(myInvite) {
        if (myInvite != null) showMyCode = true
    }

    // A call going up (placed or answered) opens the full-screen call view.
    LaunchedEffect(activeCall) {
        if (activeCall != null) nav.navigate("call/$activeCall")
    }

    LaunchedEffect(callNotice) {
        if (callNotice != null) {
            kotlinx.coroutines.delay(2600)
            vm.clearCallNotice()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        ) {
            ScreenTitle("Friends", modifier = Modifier.weight(1f))
            if (me != null) {
                // socket state dot + logout
                Box(
                    Modifier.size(9.dp)
                        .background(if (socketOnline) Yozakura.Jade else MaterialTheme.colorScheme.muted, CircleShape),
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { vm.logout() }) {
                    Icon(Lucide.LogOut, "Log out", tint = MaterialTheme.colorScheme.muted)
                }
            }
        }

        if (error != null) {
            Text(
                error!!,
                color = MaterialTheme.colorScheme.error, fontSize = 12.5.sp, lineHeight = 17.sp,
                modifier = Modifier.fillMaxWidth().clickable { vm.dismissError() }
                    .padding(bottom = 8.dp),
            )
        }

        if (callNotice != null) {
            Text(
                callNotice!!,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        if (activeCall != null) {
            val peer = friends.firstOrNull { it.id == activeCall }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Yozakura.Jade.copy(alpha = 0.10f))
                    .border(1.dp, Yozakura.Jade.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .clickable(enabled = peer != null) {
                        // Back into the call view for this peer.
                        peer?.let {
                            vm.openThread(it)
                            nav.navigate("call/${it.id}")
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Box(
                    Modifier.size(8.dp).background(Yozakura.Jade, CircleShape),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    peer?.let { "In call with $it" } ?: "In call",
                    color = Yozakura.Jade, fontSize = 12.5.sp, lineHeight = 17.sp,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { vm.endCall() }) {
                    Text("End", color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        val user = me
        if (user == null) {
            LoginView(
                serverUrl = serverUrl, onServerUrl = { serverUrl = it },
                username = username, onUsername = { username = it },
                password = password, onPassword = { password = it },
                busy = busy,
                onLogin = { vm.login(serverUrl, username, password) },
                onRegister = { vm.register(serverUrl, username, password) },
            )
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Tonal pills, same secondary style as the settings buttons;
                // the icons carry the accent instead of a default outline.
                Button(
                    onClick = { vm.createInvite() }, enabled = !busy,
                    colors = secondaryButtonColors(),
                ) {
                    Icon(Lucide.KeyRound, null, Modifier.size(16.dp),
                         tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text("My code")
                }
                Button(
                    onClick = { showEnterCode = true }, enabled = !busy,
                    colors = secondaryButtonColors(),
                ) {
                    Icon(Lucide.UserPlus, null, Modifier.size(16.dp),
                         tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text("Enter code")
                }
            }
            Spacer(Modifier.height(10.dp))
            if (friends.isEmpty()) {
                // The empty list gets a real state, not a stray sentence:
                // motif, heading, one line of guidance.
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(56.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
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
                        "No friends yet",
                        color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, lineHeight = 23.sp,
                        fontFamily = FontFamily.Serif,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Make a code for a friend, or enter theirs.",
                        color = MaterialTheme.colorScheme.muted, fontSize = 12.5.sp, lineHeight = 17.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(friends, key = { it.id }) { friend ->
                    FriendRow(
                        friend = friend,
                        unreadCount = unread[friend.id] ?: 0,
                        onClick = {
                            vm.openThread(friend)
                            nav.navigate("friend/${friend.id}")
                        },
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------- dialogs

    if (incomingCall != null) {
        val name = incomingCall!!.second.ifEmpty { "A friend" }
        AlertDialog(
            onDismissRequest = { vm.declineCall() },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    "$name is calling", color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp, lineHeight = 23.sp,
                )
            },
            text = {
                Text(
                    "Picking up opens your toy to them, and theirs to you.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.5.sp, lineHeight = 17.sp,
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
                    Text("Decline", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }

    if (showMyCode && myInvite != null) {
        AlertDialog(
            onDismissRequest = { showMyCode = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    "Your invite code", color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp, lineHeight = 23.sp,
                )
            },
            text = {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // The code sits in its own plate so it reads as the one
                    // thing to copy, not as body text.
                    Box(
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text(
                            myInvite!!,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 28.sp, lineHeight = 36.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Valid for 15 minutes. Your friend types it into Enter code.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.5.sp, lineHeight = 17.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { clipboard.setText(AnnotatedString(myInvite!!)) }) {
                    Icon(Lucide.Copy, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Copy", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMyCode = false }) {
                    Text("Done", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    if (showEnterCode) {
        AlertDialog(
            onDismissRequest = { showEnterCode = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    "Enter invite code", color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp, lineHeight = 23.sp,
                )
            },
            text = {
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { codeInput = it.uppercase() },
                    placeholder = { Text("CODE", color = MaterialTheme.colorScheme.muted) },
                    singleLine = true,
                    // Reads like a code, not a form field: monospace,
                    // spread out, centered.
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 20.sp, lineHeight = 26.sp,
                        letterSpacing = 6.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                        unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                        cursorColor = MaterialTheme.colorScheme.primary,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = codeInput.length >= 4 && !busy,
                    onClick = {
                        vm.acceptInvite(codeInput)
                        codeInput = ""
                        showEnterCode = false
                    },
                ) {
                    Text("Add friend", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEnterCode = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }
}

/**
 * Sign-in view: a plain app login page under the Friends title. Bare
 * underline fields, a show/hide password, the server tucked away under
 * "Advanced", one blossom action, and the account toggle underneath.
 */
@Composable
private fun LoginView(
    serverUrl: String, onServerUrl: (String) -> Unit,
    username: String, onUsername: (String) -> Unit,
    password: String, onPassword: (String) -> Unit,
    busy: Boolean,
    onLogin: () -> Unit,
    onRegister: () -> Unit,
) {
    var isLogin by remember { mutableStateOf(true) }
    var showPassword by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    val ready = !busy && username.isNotBlank() && password.isNotBlank()
    Box(Modifier.fillMaxWidth()) {
        // One soft glow, top right. Static, so it costs nothing.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(240.dp)
                .background(
                    Brush.radialGradient(
                        listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), Color.Transparent)
                    )
                ),
        )
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            Text(
                if (isLogin) "Sign in to add friends and share your toys."
                else "Pick a name and a password. An invite is still needed to add friends.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(bottom = 18.dp),
            )
            // Sakura seam: two hairlines with a blossom between them.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier.weight(1f).height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, MaterialTheme.colorScheme.outlineVariant)
                            )
                        ),
                )
                Image(
                    painter = painterResource(R.drawable.ic_sakura_mark),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Box(
                    Modifier.weight(1f).height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(MaterialTheme.colorScheme.outlineVariant, Color.Transparent)
                            )
                        ),
                )
            }
            Spacer(Modifier.height(18.dp))
            UnderlineField(
                label = "Username", value = username, onValueChange = onUsername,
                imeAction = ImeAction.Next,
            )
            Spacer(Modifier.height(6.dp))
            UnderlineField(
                label = "Password", value = password, onValueChange = onPassword,
                imeAction = ImeAction.Done,
                keyboardType = KeyboardType.Password,
                visualTransformation =
                    if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showPassword = !showPassword }) {
                        Text(
                            if (showPassword) "Hide" else "Show",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp,
                        )
                    }
                },
            )
            TextButton(
                onClick = { advanced = !advanced },
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
            ) {
                Text(
                    if (advanced) "Hide advanced" else "Advanced",
                    color = MaterialTheme.colorScheme.muted, fontSize = 12.5.sp,
                )
            }
            if (advanced) {
                Spacer(Modifier.height(6.dp))
                UnderlineField(
                    label = "Server", value = serverUrl, onValueChange = onServerUrl,
                    imeAction = ImeAction.Done,
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { if (isLogin) onLogin() else onRegister() },
                enabled = ready,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = primaryButtonColors(),
            ) {
                Text(if (isLogin) "Log in" else "Create account")
            }
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            ) {
                Text(
                    if (isLogin) "New here?" else "Already have an account?",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp,
                )
                TextButton(onClick = { isLogin = !isLogin }, enabled = !busy) {
                    Text(
                        if (isLogin) "Create an account" else "Log in",
                        color = MaterialTheme.colorScheme.primary, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** Website-style sign-in input: a bare bottom line, no box, accent on focus. */
@Composable
private fun UnderlineField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    imeAction: ImeAction = ImeAction.Next,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    TextField(
        value = value, onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(imeAction = imeAction, keyboardType = keyboardType),
        trailingIcon = trailingIcon,
        textStyle = TextStyle(fontSize = 16.sp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            focusedIndicatorColor = MaterialTheme.colorScheme.primary,
            unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
            cursorColor = MaterialTheme.colorScheme.primary,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            focusedLabelColor = MaterialTheme.colorScheme.primary,
            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FriendRow(friend: RelayFriend, unreadCount: Int, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            Modifier.size(42.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                friend.username.take(1).uppercase(),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 16.sp, lineHeight = 22.sp,
                fontFamily = FontFamily.Serif,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(friend.username, color = MaterialTheme.colorScheme.onSurface,
                 fontSize = 15.sp, lineHeight = 20.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Same status dot language as the header and the room screen.
                Box(
                    Modifier.size(6.dp)
                        .background(
                            if (friend.online) Yozakura.Jade
                            else MaterialTheme.colorScheme.muted,
                            CircleShape,
                        ),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    if (friend.online) "Online" else "Offline",
                    color = if (friend.online) Yozakura.Jade
                            else MaterialTheme.colorScheme.muted,
                    fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
        }
        if (friend.controlsMyToy || friend.iControlTheirs) {
            val hint = buildString {
                if (friend.controlsMyToy) append("Uses your toy")
                if (friend.controlsMyToy && friend.iControlTheirs) append(" · ")
                if (friend.iControlTheirs) append("You use their toy")
            }
            Text(
                hint, color = MaterialTheme.colorScheme.secondary,
                fontSize = 10.5.sp, lineHeight = 14.sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        if (unreadCount > 0) {
            Box(
                Modifier.size(20.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$unreadCount", color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 11.sp, lineHeight = 14.sp,
                )
            }
        }
    }
}
