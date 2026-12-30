package dev.toyai.yozakura.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

// --------------------------------------------------------------------- models

@Serializable
data class RelayUser(
    val id: String,
    val username: String,
    val online: Boolean = false,
)

@Serializable
data class RelayFriend(
    val id: String,
    val username: String,
    val online: Boolean = false,
    /** The friend may drive my toy (I granted them control). */
    val controlsMyToy: Boolean = false,
    /** I may drive the friend's toy (they granted me control). */
    val iControlTheirs: Boolean = false,
    /** Which toy family the friend owns. */
    val device: String = "classic",
    /** Set when I am currently in a call with this friend (reconciles stale state). */
    val callWith: String? = null,
)

@Serializable
data class RelayMessage(
    val id: Long,
    val from: String,
    val to: String,
    val text: String,
    val ts: Long,
)

/** Something the relay pushed to us over the socket. */
sealed class RelayEvent {
    data class Message(val msg: RelayMessage) : RelayEvent()
    data class Presence(val userId: String, val online: Boolean) : RelayEvent()
    data class FriendAdded(val user: RelayUser) : RelayEvent()
    data class Control(val granted: Boolean, val by: String) : RelayEvent()
    /** A friend wants this command run on our toy. */
    data class ToyExec(val execId: String, val command: String, val by: String) : RelayEvent()
    data class ToyAck(val execId: String, val ok: Boolean) : RelayEvent()
    data class SocketState(val online: Boolean) : RelayEvent()
    /** The relay rejected our session token: expired, revoked or unknown. */
    object AuthFailed : RelayEvent()
    data class CallInvite(val from: String, val name: String) : RelayEvent()
    data class CallActive(val with: String) : RelayEvent()
    data class CallEnded(val by: String) : RelayEvent()
    data class CallDeclined(val by: String) : RelayEvent()
    data class CallBusy(val with: String) : RelayEvent()
    data class CallOffline(val with: String) : RelayEvent()
}

/** Thrown for any failed HTTP call; [status] carries the HTTP code so the
 *  UI can tell "session died" (401) from "that request was wrong" (4xx). */
class RelayAuthException(message: String, val status: Int = 0) : Exception(message)

// --------------------------------------------------------------------- client

/**
 * Talks to the friends relay: plain HTTP for everything stateful, one
 * WebSocket for live pushes. The socket reconnects on its own with backoff;
 * HTTP calls just fail fast when the relay is unreachable.
 */
class RelayClient {

    val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    @Volatile
    var baseUrl: String = "https://yozakura.beamwatch.party"
        set(value) {
            field = value.trim().trimEnd('/')
        }

    @Volatile
    var token: String? = null

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val wsHttp = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // websockets stay open
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    // ------------------------------------------------------------- events

    private val _events = MutableSharedFlow<RelayEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<RelayEvent> = _events

    private val _socketOnline = MutableStateFlow(false)
    val socketOnline: StateFlow<Boolean> = _socketOnline

    // --------------------------------------------------------------- http

    private suspend fun request(
        path: String,
        method: String = "GET",
        body: String? = null,
        auth: Boolean = true,
    ): JsonObject = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(baseUrl + path)
        if (auth) token?.let { builder.header("Authorization", "Bearer $it") }
        val payload = body?.toRequestBody("application/json".toMediaType())
        when (method) {
            "POST" -> builder.post(payload ?: ByteArray(0).toRequestBody(null))
            "DELETE" -> builder.delete(payload)
            else -> builder.get()
        }
        http.newCall(builder.build()).execute().use { res ->
            val text = res.body?.string().orEmpty()
            val obj = runCatching { json.parseToJsonElement(text).jsonObject }
                .getOrNull() ?: JsonObject(emptyMap())
            if (!res.isSuccessful) {
                val msg = obj["error"]?.jsonPrimitive?.contentOrNull ?: "request failed"
                throw RelayAuthException(msg, res.code)
            }
            obj
        }
    }

    /** Tiny JSON builder: strings get quoted and escaped, booleans stay raw. */
    private fun jsonBody(vararg pairs: Pair<String, Any>): String =
        pairs.joinToString(",", "{", "}") { (k, v) ->
            val value = when (v) {
                is Boolean, is Number -> v.toString()
                else -> "\"" + v.toString()
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n") + "\""
            }
            "\"" + k + "\":" + value
        }

    suspend fun register(username: String, password: String): RelayUser =
        adoptSession(request("/api/register", "POST",
            jsonBody("username" to username, "password" to password), auth = false))

    suspend fun login(username: String, password: String): RelayUser =
        adoptSession(request("/api/login", "POST",
            jsonBody("username" to username, "password" to password), auth = false))

    /**
     * Revoke a session server-side so the token stops working everywhere.
     * Best effort: never throws, never hangs (4 second cap), because the UI
     * clears the local session regardless of what the relay says.
     */
    suspend fun logout(sessionToken: String?) {
        val t = sessionToken ?: return
        runCatching {
            withTimeoutOrNull(4_000) {
                withContext(Dispatchers.IO) {
                    val req = Request.Builder()
                        .url(baseUrl + "/api/logout")
                        .header("Authorization", "Bearer $t")
                        .post(ByteArray(0).toRequestBody(null))
                        .build()
                    http.newCall(req).execute().use { /* any status is fine */ }
                }
            }
        }
    }

    private fun adoptSession(obj: JsonObject): RelayUser {
        val t = obj["token"]?.jsonPrimitive?.contentOrNull
            ?: throw RelayAuthException("relay did not return a token")
        token = t
        return json.decodeFromJsonElement(RelayUser.serializer(), obj["user"]!!)
    }

    suspend fun me(): RelayUser =
        json.decodeFromJsonElement(RelayUser.serializer(), request("/api/me")["user"]!!)

    suspend fun friends(): List<RelayFriend> {
        val arr = request("/api/friends")["friends"]?.jsonArray ?: return emptyList()
        return arr.map { json.decodeFromJsonElement(RelayFriend.serializer(), it) }
    }

    suspend fun createInvite(): String =
        request("/api/friends/invite", "POST", "{}")["code"]?.jsonPrimitive?.contentOrNull ?: ""

    suspend fun acceptInvite(code: String): RelayFriend {
        val obj = request("/api/friends/accept", "POST", jsonBody("code" to code))
        return json.decodeFromJsonElement(RelayFriend.serializer(), obj["friend"]!!)
    }

    suspend fun removeFriend(id: String) {
        request("/api/friends/$id", "DELETE")
    }

    /**
     * Older relays answered the history endpoint with the raw table rows
     * ({from_id, to_id}); the canonical shape is {from, to}. Accept both so
     * a stale relay does not break the thread with a serialization error.
     */
    private fun decodeMessage(obj: JsonObject): RelayMessage {
        var normalized = obj
        if (!obj.containsKey("from") && obj.containsKey("from_id")) {
            normalized = JsonObject(normalized + ("from" to obj.getValue("from_id")))
        }
        if (!obj.containsKey("to") && obj.containsKey("to_id")) {
            normalized = JsonObject(normalized + ("to" to obj.getValue("to_id")))
        }
        return json.decodeFromJsonElement(RelayMessage.serializer(), normalized)
    }

    suspend fun messages(friendId: String, after: Long = 0): List<RelayMessage> {
        val arr = request("/api/friends/$friendId/messages?after=$after")["messages"]?.jsonArray
            ?: return emptyList()
        // One malformed row should not sink the whole thread.
        return arr.mapNotNull { runCatching { decodeMessage(it.jsonObject) }.getOrNull() }
    }

    suspend fun sendMessage(friendId: String, text: String): RelayMessage {
        val obj = request("/api/friends/$friendId/messages", "POST", jsonBody("text" to text))
        return decodeMessage(obj["message"]!!.jsonObject)
    }

    suspend fun setControl(friendId: String, granted: Boolean) {
        request("/api/friends/$friendId/control", "POST", jsonBody("granted" to granted))
    }

    /** Ask the relay to run [command] on the friend's toy. Returns the exec id. */
    suspend fun sendToyCommand(friendId: String, command: String): String {
        val obj = request("/api/friends/$friendId/toy", "POST", jsonBody("command" to command))
        return obj["execId"]?.jsonPrimitive?.contentOrNull ?: ""
    }

    /** Tell the relay the local toy finished (or failed) an exec command. */
    fun sendAck(execId: String, ok: Boolean) {
        socket?.send(jsonBody("type" to "toy_ack", "execId" to execId, "ok" to ok))
    }

    /** Which toy family this phone owns; sent on connect so friends see it. */
    @Volatile
    var device: String = "classic"

    /** Push a device change to the relay while the socket is open. */
    fun sendDevice(id: String) {
        socket?.send(jsonBody("type" to "device", "device" to id))
    }

    // --------------------------------------------------------------- calls

    fun sendCallInvite(to: String) {
        socket?.send(jsonBody("type" to "call_invite", "to" to to))
    }

    fun sendCallAccept(from: String) {
        socket?.send(jsonBody("type" to "call_accept", "from" to from))
    }

    fun sendCallDecline() {
        socket?.send(jsonBody("type" to "call_decline"))
    }

    fun sendCallEnd(to: String) {
        socket?.send(jsonBody("type" to "call_end", "to" to to))
    }

    // ---------------------------------------------------------- websocket

    private var socket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var closedByUser = false

    /** Set when the relay closes the socket with 4001: the token is dead. */
    @Volatile
    private var authRejected = false

    /** Start the socket loop. Safe to call repeatedly; only one loop runs. */
    fun connect() {
        if (reconnectJob?.isActive == true) return
        closedByUser = false
        reconnectJob = scope.launch {
            var attempt = 0
            while (isActive && token != null && !closedByUser) {
                authRejected = false
                val wasConnected = runCatching { openSocket() }.getOrDefault(false)
                _socketOnline.value = false
                _events.tryEmit(RelayEvent.SocketState(false))
                if (authRejected) {
                    // Token expired, revoked or unknown: stop looping and let
                    // the UI fall back to the login screen.
                    _events.tryEmit(RelayEvent.AuthFailed)
                    break
                }
                if (closedByUser || token == null) break
                if (wasConnected) {
                    attempt = 0
                    delay(1000)
                } else {
                    val wait = minOf(1000L * (1 shl minOf(attempt, 5)), 30_000L)
                    attempt++
                    delay(wait)
                }
            }
        }
    }

    fun disconnect() {
        closedByUser = true
        reconnectJob?.cancel()
        reconnectJob = null
        socket?.close(1000, "bye")
        socket = null
        _socketOnline.value = false
    }

    /** Suspends until the socket closes; returns true if it had connected. */
    private suspend fun openSocket(): Boolean = suspendCancellableCoroutine { cont ->
        val t = token ?: return@suspendCancellableCoroutine
        var opened = false
        // No token in the URL: URLs end up verbatim in server access logs.
        // Auth rides as the first message on the socket instead.
        val url = baseUrl.toWebSocketUrl() + "/ws"
        val ws = wsHttp.newWebSocket(Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    opened = true
                    webSocket.send(jsonBody("type" to "auth", "token" to t))
                    _socketOnline.value = true
                    _events.tryEmit(RelayEvent.SocketState(true))
                    webSocket.send(jsonBody("type" to "device", "device" to device))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handlePush(text)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (code == 4001) authRejected = true
                    if (socket === webSocket) socket = null
                    if (cont.isActive) cont.resume(opened)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (socket === webSocket) socket = null
                    if (cont.isActive) cont.resume(opened)
                }
            })
        socket = ws
        cont.invokeOnCancellation { runCatching { ws.close(1000, null) } }
    }

    private fun handlePush(text: String) {
        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        when (obj["type"]?.jsonPrimitive?.contentOrNull) {
            "message" -> obj["message"]?.let {
                val msg = runCatching { decodeMessage(it.jsonObject) }.getOrNull()
                if (msg != null) _events.tryEmit(RelayEvent.Message(msg))
            }
            "presence" -> {
                val id = obj["userId"]?.jsonPrimitive?.contentOrNull ?: return
                val online = obj["online"]?.jsonPrimitive?.contentOrNull == "true"
                _events.tryEmit(RelayEvent.Presence(id, online))
            }
            "friend_added" -> obj["user"]?.let {
                _events.tryEmit(RelayEvent.FriendAdded(json.decodeFromJsonElement(RelayUser.serializer(), it)))
            }
            "control" -> {
                val granted = obj["granted"]?.jsonPrimitive?.contentOrNull == "true"
                val by = obj["by"]?.jsonPrimitive?.contentOrNull ?: ""
                _events.tryEmit(RelayEvent.Control(granted, by))
            }
            "toy_exec" -> {
                val execId = obj["execId"]?.jsonPrimitive?.contentOrNull ?: return
                val command = obj["command"]?.jsonPrimitive?.contentOrNull ?: return
                val by = obj["by"]?.jsonPrimitive?.contentOrNull ?: ""
                _events.tryEmit(RelayEvent.ToyExec(execId, command, by))
            }
            "toy_ack" -> {
                val execId = obj["execId"]?.jsonPrimitive?.contentOrNull ?: return
                val ok = obj["ok"]?.jsonPrimitive?.contentOrNull == "true"
                _events.tryEmit(RelayEvent.ToyAck(execId, ok))
            }
            "call_invite" -> {
                val from = obj["from"]?.jsonPrimitive?.contentOrNull ?: return
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: ""
                _events.tryEmit(RelayEvent.CallInvite(from, name))
            }
            "call_active" -> {
                val with = obj["with"]?.jsonPrimitive?.contentOrNull ?: return
                _events.tryEmit(RelayEvent.CallActive(with))
            }
            "call_end" -> {
                val by = obj["by"]?.jsonPrimitive?.contentOrNull ?: ""
                _events.tryEmit(RelayEvent.CallEnded(by))
            }
            "call_declined" -> {
                val by = obj["by"]?.jsonPrimitive?.contentOrNull ?: ""
                _events.tryEmit(RelayEvent.CallDeclined(by))
            }
            "call_busy" -> {
                val with = obj["with"]?.jsonPrimitive?.contentOrNull ?: ""
                _events.tryEmit(RelayEvent.CallBusy(with))
            }
            "call_offline" -> {
                val with = obj["with"]?.jsonPrimitive?.contentOrNull ?: ""
                _events.tryEmit(RelayEvent.CallOffline(with))
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

        fun String.toWebSocketUrl(): String = when {
            startsWith("https://") -> "wss://" + removePrefix("https://")
            startsWith("http://") -> "ws://" + removePrefix("http://")
            else -> this
        }
    }
}

/**
 * Process-wide relay client. One socket for the whole app, so it survives
 * screen navigation and config changes.
 */
object RelayLocator {
    @Volatile
    private var instance: RelayClient? = null

    fun get(): RelayClient = instance ?: synchronized(this) {
        instance ?: RelayClient().also { instance = it }
    }
}