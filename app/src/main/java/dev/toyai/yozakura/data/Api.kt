package dev.toyai.yozakura.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

// --------------------------------------------------------------------- models

@Serializable
data class CharacterInfo(
    val id: String,
    val name: String,
    val description: String = "",
    val avatar: String? = null,
    val greeting: String? = null,
    @SerialName("system_prompt") val systemPrompt: String = "",
    val temperature: Float = 0.6f,
    val builtin: Boolean = true,
    val customized: Boolean = false,
    val tagline: String = "",
    val tags: List<String> = emptyList(),
    @SerialName("pattern_tools") val patternTools: Boolean = true,
)

@Serializable
data class ChatInfo(
    val id: String,
    val title: String? = null,
    @SerialName("created_at") val createdAt: Double = 0.0,
    @SerialName("updated_at") val updatedAt: Double = 0.0,
    val character: CharacterInfo,
)

/**
 * One tool call riding inside the assistant bubble that made it, rendered as
 * a compact chip card. One turn is one message: the words and the tool call
 * live together, never as separate bubbles.
 */
@Serializable
data class ToolChip(
    val id: String? = null,
    val name: String? = null,
    val args: String? = null,
    val commands: List<String> = emptyList(),
    val result: String? = null,
)

/** One UI bubble. [tools] are the motor calls made inside this same message. */
@Serializable
data class Message(
    val role: String,                       // "user" | "assistant"
    val content: String = "",
    val name: String? = null,
    val args: String? = null,
    val commands: List<String> = emptyList(),
    val result: String? = null,
    val tools: List<ToolChip> = emptyList(),
    /** Photos attached to this message, as data URLs (user role only). */
    val images: List<String> = emptyList(),
)

@Serializable
data class CommandLogEntry(
    val time: String,
    val command: String,
    val result: String? = null,
    @SerialName("returncode") val returnCode: Int? = null,
)

class ApiException(message: String) : Exception(message)

// --------------------------------------------------------------------- client

class ApiClient {
    /** Mutable so the settings screen can point the app at a different PC. */
    @Volatile
    var baseUrl: String = "http://10.0.2.2:8000"
        set(value) {
            field = value.trim().trimEnd('/')
        }

    /** Shared secret for backends started with TOY_API_TOKEN; null = none. */
    @Volatile
    var apiToken: String? = null

    val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.MINUTES)      // long-lived SSE stream
        .build()

    private fun request(path: String, method: String, body: String? = null): Request {
        val builder = Request.Builder().url(baseUrl + path)
        apiToken?.takeIf { it.isNotEmpty() }?.let {
            builder.header("Authorization", "Bearer $it")
        }
        body?.let {
            builder.method(method, it.toRequestBody("application/json".toMediaType()))
        } ?: builder.method(method, null)
        return builder.build()
    }

    private fun parseError(responseBody: String): String {
        return try {
            json.parseToJsonElement(responseBody).jsonObject["detail"]?.jsonPrimitive?.content
                ?: "Request failed"
        } catch (e: Exception) {
            "Request failed"
        }
    }

    suspend fun get(path: String): kotlinx.serialization.json.JsonElement = withContext(Dispatchers.IO) {
        http.newCall(request(path, "GET")).execute().use { resp ->
            val text = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw ApiException(parseError(text))
            json.parseToJsonElement(text)
        }
    }

    suspend fun post(path: String, body: kotlinx.serialization.json.JsonElement? = null):
        kotlinx.serialization.json.JsonElement = withContext(Dispatchers.IO) {
        val payload = body?.toString()
        http.newCall(request(path, "POST", payload)).execute().use { resp ->
            val text = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw ApiException(parseError(text))
            if (text.isEmpty()) json.parseToJsonElement("{}") else json.parseToJsonElement(text)
        }
    }

    suspend fun put(path: String, body: kotlinx.serialization.json.JsonElement):
        kotlinx.serialization.json.JsonElement = withContext(Dispatchers.IO) {
        http.newCall(request(path, "PUT", body.toString())).execute().use { resp ->
            val text = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw ApiException(parseError(text))
            if (text.isEmpty()) json.parseToJsonElement("{}") else json.parseToJsonElement(text)
        }
    }

    suspend fun delete(path: String): kotlinx.serialization.json.JsonElement =
        withContext(Dispatchers.IO) {
            http.newCall(request(path, "DELETE")).execute().use { resp ->
                val text = resp.body?.string() ?: ""
                if (!resp.isSuccessful) throw ApiException(parseError(text))
                json.parseToJsonElement(if (text.isEmpty()) "{}" else text)
            }
        }

    /** Upload one form file (character profile pictures); same error rules. */
    suspend fun uploadAvatar(
        path: String,
        bytes: ByteArray,
        filename: String,
        mime: String,
    ): kotlinx.serialization.json.JsonElement = withContext(Dispatchers.IO) {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                filename,
                bytes.toRequestBody(mime.toMediaType()),
            )
            .build()
        val builder = Request.Builder().url(baseUrl + path).post(body)
        apiToken?.takeIf { it.isNotEmpty() }?.let {
            builder.header("Authorization", "Bearer $it")
        }
        http.newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw ApiException(parseError(text))
            json.parseToJsonElement(if (text.isEmpty()) "{}" else text)
        }
    }

    /**
     * Asks the backend whether the model server behind it reports vision, so
     * the attach control can stay hidden on text-only setups.
     */
    suspend fun backendVision(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(request("/api/vision", "GET")).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = Json.parseToJsonElement(resp.body?.string() ?: "{}")
                body.jsonObject["vision"]?.jsonPrimitive?.content == "true"
            }
        }.getOrDefault(false)
    }

    /**
     * Streams one chat turn. Events arrive as `data: {...}` SSE lines with
     * types: text | tool | tool_result | done | error. Runs until the stream
     * closes or the returned Job is cancelled.
     */
    fun streamChat(
        scope: CoroutineScope,
        chatId: String,
        message: String,
        images: List<String> = emptyList(),
        model: String?,
        phoneMotor: Boolean = false,
        device: String? = null,
        actions: List<String>? = null,
        actionLabels: Map<String, String>? = null,
        onEvent: (JsonObject) -> Unit,
        onDone: (String?) -> Unit,
    ): Job = scope.launch(Dispatchers.IO) {
        var failure: String? = null
        try {
            val payload = kotlinx.serialization.json.buildJsonObject {
                put("chat_id", kotlinx.serialization.json.JsonPrimitive(chatId))
                if (images.isEmpty()) {
                    put("message", kotlinx.serialization.json.JsonPrimitive(message))
                } else {
                    // Parts format, same as direct mode: text first, then the
                    // photos as data URLs. The backend forwards them as-is.
                    put("message", kotlinx.serialization.json.buildJsonArray {
                        add(kotlinx.serialization.json.buildJsonObject {
                            put("type", kotlinx.serialization.json.JsonPrimitive("text"))
                            put("text", kotlinx.serialization.json.JsonPrimitive(message))
                        })
                        images.forEach { url ->
                            add(kotlinx.serialization.json.buildJsonObject {
                                put("type", kotlinx.serialization.json.JsonPrimitive("image_url"))
                                put("image_url", kotlinx.serialization.json.buildJsonObject {
                                    put("url", kotlinx.serialization.json.JsonPrimitive(url))
                                })
                            })
                        }
                    })
                }
                model?.let { put("model", kotlinx.serialization.json.JsonPrimitive(it)) }
                // The phone executes motor tool calls over its own Bluetooth;
                // the backend only tells the model what happened.
                put("phone_motor", kotlinx.serialization.json.JsonPrimitive(phoneMotor))
                // Which toy family this phone drives, so the model uses its
                // action vocabulary (v1-9, s1-5 for LoveSpouse toys).
                device?.let { put("device", kotlinx.serialization.json.JsonPrimitive(it)) }
                // Catalog devices send their exact action vocabulary and
                // labels, so the model picks real controls instead of guessing.
                actions?.takeIf { it.isNotEmpty() }?.let { list ->
                    put("actions", kotlinx.serialization.json.buildJsonArray {
                        list.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                }
                actionLabels?.takeIf { it.isNotEmpty() }?.let { labels ->
                    put("action_labels", kotlinx.serialization.json.buildJsonObject {
                        labels.forEach { (id, label) ->
                            put(id, kotlinx.serialization.json.JsonPrimitive(label))
                        }
                    })
                }
            }.toString()
            val request = Request.Builder()
                .url("$baseUrl/api/chat/stream")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .apply {
                    apiToken?.takeIf { it.isNotEmpty() }?.let {
                        header("Authorization", "Bearer $it")
                    }
                }
                .build()
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw ApiException(parseError(resp.body?.string() ?: ""))
                }
                resp.body?.source()?.let { source ->
                    while (!source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data: ")) continue
                        val event = json.parseToJsonElement(line.removePrefix("data: ")).jsonObject
                        val type = event["type"]?.jsonPrimitive?.content
                        if (type == "error") {
                            throw ApiException(event["error"]?.jsonPrimitive?.content ?: "Stream error")
                        }
                        onEvent(event)
                    }
                }
            }
        } catch (e: Exception) {
            failure = e.message ?: "Connection failed"
        }
        onDone(failure)
    }
}