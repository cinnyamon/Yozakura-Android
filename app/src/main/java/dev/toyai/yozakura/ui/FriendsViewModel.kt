package dev.toyai.yozakura.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.toyai.yozakura.data.AppSettings
import dev.toyai.yozakura.data.RelayAuthException
import dev.toyai.yozakura.data.RelayClient
import dev.toyai.yozakura.data.RelayEvent
import dev.toyai.yozakura.data.RelayFriend
import dev.toyai.yozakura.data.RelayLocator
import dev.toyai.yozakura.data.RelayMessage
import dev.toyai.yozakura.data.RelayUser
import dev.toyai.yozakura.data.ToyBle
import dev.toyai.yozakura.data.UrlPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * State for the friends tab: the relay session, the friend list, the open
 * chat thread and toy-control grants. Everything lives in memory except the
 * session (token + username) and the relay URL, which persist in settings.
 */
class FriendsViewModel(app: android.app.Application) : AndroidViewModel(app) {

    val settings = AppSettings(app)
    private val relay: RelayClient = RelayLocator.get()

    // ----------------------------------------------------------- session

    private val _me = MutableStateFlow<RelayUser?>(null)
    val me: StateFlow<RelayUser?> = _me

    val socketOnline: StateFlow<Boolean> = relay.socketOnline

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    // ----------------------------------------------------------- friends

    private val _friends = MutableStateFlow<List<RelayFriend>>(emptyList())
    val friends: StateFlow<List<RelayFriend>> = _friends

    private val _unread = MutableStateFlow<Map<String, Int>>(emptyMap())
    val unread: StateFlow<Map<String, Int>> = _unread

    /** Invite code this user generated for others, if any. */
    private val _myInvite = MutableStateFlow<String?>(null)
    val myInvite: StateFlow<String?> = _myInvite

    /** Last toy ack: "ok" or "fail", for brief feedback in the chat. */
    private val _toyAck = MutableStateFlow<String?>(null)
    val toyAck: StateFlow<String?> = _toyAck

    // -------------------------------------------------------------- calls

    /** Incoming call: friend id to display name, while the banner shows. */
    private val _incomingCall = MutableStateFlow<Pair<String, String>?>(null)
    val incomingCall: StateFlow<Pair<String, String>?> = _incomingCall

    /** Peer we are connected to right now, if any. */
    private val _activeCall = MutableStateFlow<String?>(null)
    val activeCall: StateFlow<String?> = _activeCall

    /** When the current call went active, for the running timer. */
    private val _callStartedAt = MutableStateFlow<Long?>(null)
    val callStartedAt: StateFlow<Long?> = _callStartedAt

    /** One-line call notices: declined, busy, offline, ended. */
    private val _callNotice = MutableStateFlow<String?>(null)
    val callNotice: StateFlow<String?> = _callNotice

    // ------------------------------------------------------------- thread

    private val _thread = MutableStateFlow<RelayFriend?>(null)
    val thread: StateFlow<RelayFriend?> = _thread

    private val _messages = MutableStateFlow<List<RelayMessage>>(emptyList())
    val messages: StateFlow<List<RelayMessage>> = _messages

    private var lastMessageId = 0L

    init {
        relay.baseUrl = settings.relayUrl
        relay.device = settings.deviceId
        ToyBle.lovespousePrefix = settings.lovespousePrefix
        // Parse the bundled device catalog once so catalog ids resolve here too.
        viewModelScope.launch {
            dev.toyai.yozakura.data.Devices.loadCatalog(getApplication())
        }
        // Restore a previous session without asking for the password again.
        val saved = settings.relayToken
        if (saved != null) {
            relay.token = saved
            startKeepAlive()
            viewModelScope.launch {
                runCatching { relay.me() }
                    .onSuccess { user ->
                        _me.value = user
                        relay.connect()
                        refreshFriends()
                    }
                    .onFailure { dropSession() }
            }
        }
        viewModelScope.launch {
            relay.events.collect(::onEvent)
        }
    }

    private fun onEvent(event: RelayEvent) {
        when (event) {
            is RelayEvent.Message -> {
                val open = _thread.value
                if (open != null &&
                    (event.msg.from == open.id || event.msg.to == open.id)
                ) {
                    if (event.msg.id > lastMessageId) {
                        lastMessageId = event.msg.id
                        _messages.value = _messages.value + event.msg
                    }
                } else if (event.msg.from != _me.value?.id) {
                    _unread.value = _unread.value +
                        (event.msg.from to (_unread.value[event.msg.from] ?: 0) + 1)
                }
            }
            is RelayEvent.Presence -> {
                _friends.value = _friends.value.map {
                    if (it.id == event.userId) it.copy(online = event.online) else it
                }
            }
            is RelayEvent.FriendAdded -> refreshFriends()
            is RelayEvent.Control -> refreshFriends()
            is RelayEvent.SocketState -> {
                // After a reconnect, refresh so stale call/grant state gets
                // reconciled against what the server actually still holds.
                if (event.online) refreshFriends()
            }
            is RelayEvent.AuthFailed -> {
                // The relay says our token is dead: clean up like a logout
                // (revocation is best effort and will simply 401).
                logout()
            }
            is RelayEvent.ToyExec -> {
                viewModelScope.launch {
                    val ok = runCatching {
                        execToyCommand(event.command)
                    }.getOrDefault(false)
                    relay.sendAck(event.execId, ok)
                }
            }
            is RelayEvent.ToyAck -> {
                _toyAck.value = if (event.ok) "ok" else "fail"
            }
            is RelayEvent.CallInvite -> {
                _incomingCall.value = event.from to event.name
            }
            is RelayEvent.CallActive -> {
                _incomingCall.value = null
                _activeCall.value = event.with
                _callStartedAt.value = System.currentTimeMillis()
            }
            is RelayEvent.CallEnded -> {
                _activeCall.value = null
                _callStartedAt.value = null
                _callNotice.value = "Call ended by ${event.by.ifEmpty { "your friend" }}"
            }
            is RelayEvent.CallDeclined -> {
                _incomingCall.value = null
                _activeCall.value = null
                _callStartedAt.value = null
                _callNotice.value = "${event.by.ifEmpty { "They" }} declined"
            }
            is RelayEvent.CallBusy -> {
                _incomingCall.value = null
                _activeCall.value = null
                _callStartedAt.value = null
                _callNotice.value = "Already in a call"
            }
            is RelayEvent.CallOffline -> {
                _incomingCall.value = null
                _activeCall.value = null
                _callStartedAt.value = null
                _callNotice.value = "They are offline"
            }
        }
    }

    // ------------------------------------------------------------ call api

    fun startCall(friendId: String) {
        if (_activeCall.value != null) return
        relay.sendCallInvite(friendId)
    }

    fun answerCall() {
        val (from, _) = _incomingCall.value ?: return
        _incomingCall.value = null
        relay.sendCallAccept(from)
    }

    fun declineCall() {
        _incomingCall.value = null
        relay.sendCallDecline()
    }

    fun endCall() {
        val peer = _activeCall.value ?: return
        _activeCall.value = null
        _callStartedAt.value = null
        relay.sendCallEnd(peer)
    }

    fun clearCallNotice() {
        _callNotice.value = null
    }

    fun clearToyAck() {
        _toyAck.value = null
    }

    // -------------------------------------------------------------- auth

    fun login(serverUrl: String, username: String, password: String) {
        // Android refuses cleartext HTTP to anything but loopback/Tailscale
        // hosts; say so here instead of failing obscurely at connect time.
        UrlPolicy.violation(serverUrl)?.let { reason ->
            _error.value = reason
            return
        }
        act {
            relay.baseUrl = serverUrl
            val user = relay.login(username.trim(), password)
            settings.relayUrl = serverUrl
            settings.relayToken = relay.token
            settings.relayUsername = user.username
            _me.value = user
            relay.connect()
            startKeepAlive()
            refreshFriends()
        }
    }

    fun register(serverUrl: String, username: String, password: String) {
        UrlPolicy.violation(serverUrl)?.let { reason ->
            _error.value = reason
            return
        }
        act {
            relay.baseUrl = serverUrl
            val user = relay.register(username.trim(), password)
            settings.relayUrl = serverUrl
            settings.relayToken = relay.token
            settings.relayUsername = user.username
            _me.value = user
            relay.connect()
            startKeepAlive()
        }
    }

    fun logout() {
        // Revoke the token server-side (best effort, never blocks the UI):
        // capture it now because dropSession() clears it below.
        val current = relay.token
        viewModelScope.launch { relay.logout(current) }
        relay.disconnect()
        dropSession()
        if (!settings.backgroundKeepAlive) {
            getApplication<Application>().stopService(
                android.content.Intent(getApplication(), dev.toyai.yozakura.data.KeepAliveService::class.java),
            )
        }
    }

    private fun dropSession() {
        settings.relayToken = null
        settings.relayUsername = null
        relay.token = null
        _me.value = null
        _friends.value = emptyList()
        _thread.value = null
        _messages.value = emptyList()
        _myInvite.value = null
    }

    /**
     * True when the relay rejected our session (401): drop it and report
     * that it was handled, so callers do not also show a confusing error.
     * Login and register never hit this: they run without a token, so a 401
     * there just means "wrong password" and must surface as an error.
     */
    private fun handleAuthFailure(t: Throwable): Boolean {
        if (t is RelayAuthException && t.status == 401 && relay.token != null) {
            dropSession()
            return true
        }
        return false
    }

    /** Change the relay URL while logged out; re-login applies it. */
    fun setServerUrl(url: String) {
        UrlPolicy.violation(url)?.let { reason ->
            _error.value = reason
            return
        }
        relay.baseUrl = url
        settings.relayUrl = url
    }

    // ------------------------------------------------------------ friends

    fun refreshFriends() {
        viewModelScope.launch {
            val activeAtStart = _activeCall.value
            runCatching { relay.friends() }
                .onSuccess { list ->
                    _friends.value = list
                    // If the fetch began while we believed a call was up and the
                    // server no longer sees it, we missed the call_end while the
                    // socket was down: drop the stale state.
                    val active = _activeCall.value
                    if (
                        active != null && active == activeAtStart &&
                        list.none { it.id == active && it.callWith == active }
                    ) {
                        _activeCall.value = null
                        _callStartedAt.value = null
                        _callNotice.value = "Call ended"
                    }
                }
                .onFailure { if (!handleAuthFailure(it)) _error.value = it.message }
        }
    }

    fun createInvite() {
        act { _myInvite.value = relay.createInvite() }
    }

    fun acceptInvite(code: String) {
        act {
            val friend = relay.acceptInvite(code.trim())
            _myInvite.value = null
            _unread.value = _unread.value - friend.id
            refreshFriends()
        }
    }

    fun removeFriend(id: String) {
        act {
            relay.removeFriend(id)
            _friends.value = _friends.value.filter { it.id != id }
            if (_thread.value?.id == id) openThread(null)
        }
    }

    // ------------------------------------------------------------ thread

    fun openThread(friend: RelayFriend?) {
        _thread.value = friend
        _messages.value = emptyList()
        lastMessageId = 0
        _unread.value = _unread.value - (friend?.id ?: "")
        if (friend == null) return
        viewModelScope.launch {
            runCatching {
                val history = relay.messages(friend.id)
                lastMessageId = history.maxOfOrNull { it.id } ?: 0
                _messages.value = history
            }.onFailure { if (!handleAuthFailure(it)) _error.value = it.message }
        }
    }

    fun send(text: String) {
        val friend = _thread.value ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                val msg = relay.sendMessage(friend.id, trimmed)
                if (msg.id > lastMessageId) {
                    lastMessageId = msg.id
                    _messages.value = _messages.value + msg
                }
            }.onFailure { if (!handleAuthFailure(it)) _error.value = it.message }
        }
    }

    // -------------------------------------------------------- toy control

    /** Grant or revoke this friend's control over MY toy. */
    fun setControl(granted: Boolean) {
        val friend = _thread.value ?: return
        viewModelScope.launch {
            runCatching { relay.setControl(friend.id, granted) }
                .onFailure { if (!handleAuthFailure(it)) _error.value = it.message }
            refreshFriends()
        }
    }

    /** Drive the friend's toy (requires their grant). */
    fun sendToyCommand(command: String) {
        val friend = _thread.value ?: return
        viewModelScope.launch {
            runCatching { relay.sendToyCommand(friend.id, command) }
                .onFailure { if (!handleAuthFailure(it)) _error.value = it.message }
        }
    }

    /** Keep the relay's record of which toy this phone drives up to date. */
    fun syncDevice(id: String) {
        if (relay.device == id) return
        relay.device = id
        viewModelScope.launch {
            runCatching { relay.sendDevice(id) }
        }
    }

    /**
     * Run a command a friend sent us. Catalog devices resolve the command
     * through the selected profile and dispatch its own bytes; legacy
     * families keep the plain [ToyBle.send] path.
     */
    private suspend fun execToyCommand(command: String): Boolean {
        val ctx: android.app.Application = getApplication()
        val profile = dev.toyai.yozakura.data.Devices.profile(settings.deviceId)
        if (profile == null || !profile.isCatalog) {
            return ToyBle.send(ctx, command)
        }
        if (command == "off") return ToyBle.sendStop(ctx, ToyBle.CHANNEL_FRIEND)
        val ta = profile.actionById(command) ?: return false
        val cmd = ta.command ?: return false
        ToyBle.rememberStop(
            ToyBle.CHANNEL_FRIEND,
            ta.stop ?: dev.toyai.yozakura.data.fallbackStop(cmd),
            profile.prefix,
        )
        return ToyBle.sendRf(ctx, cmd, profile.prefix)
    }

    fun dismissError() {
        _error.value = null
    }

    /** Foreground service so the relay socket survives the app going away. */
    private fun startKeepAlive() {
        getApplication<Application>().startForegroundService(
            android.content.Intent(getApplication(), dev.toyai.yozakura.data.KeepAliveService::class.java),
        )
    }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            runCatching { block() }
                .onFailure {
                    if (!handleAuthFailure(it)) {
                        _error.value = it.message ?: "something went wrong"
                    }
                }
            _busy.value = false
        }
    }
}