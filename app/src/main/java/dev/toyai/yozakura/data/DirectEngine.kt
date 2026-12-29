package dev.toyai.yozakura.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Direct mode: talks to any OpenAI-compatible model server (LM Studio,
 * llama-server, ...) with no Yozakura backend in between. Mirrors the
 * backend's chat_stream exactly: same tool schemas, same validation and error
 * strings, same event shapes (text / tool / tool_result / vetted), one
 * completion per turn. Motor calls are validated here and reported as executed
 * over Bluetooth; the ViewModel's event handler does the actual BLE dispatch.
 */
object DirectEngine {

    val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.MINUTES)      // long-lived SSE stream
        .build()

    private val actionsClassic = listOf(
        "speed1", "speed2", "speed3", "off",
        "pattern4", "pattern5", "pattern6", "pattern7", "pattern8", "pattern9",
    )
    private val actionsLovespouse =
        (1..9).map { "v$it" } + (1..5).map { "s$it" } + listOf("heat_on", "heat_off", "off")

    private const val MIN_INTERVAL = 0.25
    private const val MAX_DURATION = 600.0

    fun actionsFor(deviceId: String?): List<String> =
        if (deviceId == "lovespouse") actionsLovespouse else actionsClassic

    // ----------------------------------------------------------------- models
    /**
     * List models the way the backend does: LM Studio's native endpoint knows
     * load state, everything else falls back to /v1/models.
     */
    suspend fun detectLoadedModel(baseUrl: String): String? = withContext(Dispatchers.IO) {
        val root = baseUrl.trimEnd('/').removeSuffix("/v1")
        val loadedFromNative = runCatching {
            val data = httpGet("$root/api/v0/models")["data"]?.jsonArray ?: return@runCatching null
            val models = data.filter {
                it.jsonObject["type"]?.jsonPrimitive?.contentOrNull != "embeddings"
            }
            val loaded = models.firstOrNull {
                it.jsonObject["state"]?.jsonPrimitive?.contentOrNull == "loaded"
            }
            (loaded ?: models.firstOrNull())?.jsonObject?.modelId()
        }.getOrNull()
        loadedFromNative ?: run {
            val body = httpGet("${baseUrl.trimEnd('/')}/models")
            // OpenAI calls the list "data" with an "id" per model; llama.cpp
            // builds call it "models" with "name"/"model". Accept both.
            val data = body["data"]?.jsonArray ?: body["models"]?.jsonArray
                ?: return@withContext null
            data.firstOrNull()?.jsonObject?.modelId()
        }
    }

    /**
     * True when the loaded model reports the multimodal capability, i.e. it
     * can actually see images. Servers that do not say are treated as
     * text-only; probing with a test image would burn prefill for nothing.
     */
    suspend fun detectVision(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val root = baseUrl.trimEnd('/').removeSuffix("/v1")
        val body = runCatching { httpGet("$root/v1/models") }.getOrNull()
            ?: return@withContext false
        // The capability list lives in different spellings per server: OpenAI's
        // envelope under "data", llama.cpp's native listing under "models"
        // (sometimes only there), so both are scanned.
        val lists = listOfNotNull(body["data"]?.jsonArray, body["models"]?.jsonArray)
        lists.any { list ->
            list.any { model ->
                model.jsonObject["capabilities"]?.jsonArray
                    ?.any { it.jsonPrimitive.contentOrNull == "multimodal" } == true
            }
        }
    }

    /** The identifier of one listed model, whatever spelling the server uses. */
    private fun JsonObject.modelId(): String? =
        listOf("id", "name", "model").firstNotNullOfOrNull { field ->
            this[field]?.jsonPrimitive?.contentOrNull
        }

    private fun httpGet(url: String): JsonObject {
        http.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw ApiException("HTTP ${resp.code}")
            return json.parseToJsonElement(resp.body?.string() ?: "{}").jsonObject
        }
    }

    // ------------------------------------------------------------- tool loop
    /**
     * One chat turn, streamed. Emits the same events as the backend's
     * /api/chat/stream and calls [onTranscript] with the updated OpenAI-format
     * transcript after every persisted batch, so the caller can save it.
     */
    fun streamChat(
        scope: CoroutineScope,
        baseUrl: String,
        model: String?,
        systemPrompt: String,
        temperature: Float,
        history: List<JsonObject>,
        userText: String,
        userImages: List<String> = emptyList(),
        deviceId: String?,
        toolsEnabled: Boolean = true,
        onTranscript: (List<JsonObject>) -> Unit,
        onEvent: (JsonObject) -> Unit,
        onDone: (String?) -> Unit,
    ): Job = scope.launch(Dispatchers.IO) {
        var failure: String? = null
        try {
            val profile = Devices.profile(deviceId ?: "")
            val catalog = profile?.takeIf { it.isCatalog }
            val actions = catalog?.let { it.actionIds() + "off" } ?: actionsFor(deviceId)
            // A character with pattern tools off gets NO tool schemas at all:
            // it cannot attempt a call, even by accident.
            val tools: List<JsonObject>? = if (toolsEnabled) {
                buildTools(
                    actions,
                    lovespouse = deviceId == "lovespouse",
                    hint = catalog?.let { toolHint(it) },
                )
            } else null
            val url = baseUrl.trimEnd('/') + "/chat/completions"

            // The transcript never holds the system prompt; it is rebuilt
            // from the character every turn, same as the backend's sessions.
            // Older transcripts can still hold text-form tool markup from
            // before the scrubber existed: strip it so the model never sees
            // itself writing gibberish, and with tools off drop the native
            // tool history too - the character cannot act on it anyway.
            val messages = mutableListOf<JsonObject>()
            history.forEach { m ->
                val role = m["role"]?.jsonPrimitive?.contentOrNull
                if (!toolsEnabled && role == "tool") return@forEach
                val map = m.toMutableMap()
                if (!toolsEnabled) map.remove("tool_calls")
                when (val content = map["content"]) {
                    is JsonPrimitive -> {
                        val text = content.contentOrNull
                        if (text != null && text.contains(TextToolCalls.OPEN_MARKER)) {
                            map["content"] = JsonPrimitive(TextToolCalls.scrub(text).first)
                        }
                    }
                    is JsonArray -> {
                        // Photo turns store content as text/image parts; scrub
                        // only the text parts and keep the images intact.
                        map["content"] = JsonArray(content.map { part ->
                            val obj = part as? JsonObject ?: return@map part
                            val text = (obj["text"] as? JsonPrimitive)?.contentOrNull
                            if (text != null && text.contains(TextToolCalls.OPEN_MARKER)) {
                                JsonObject(obj + ("text" to JsonPrimitive(TextToolCalls.scrub(text).first)))
                            } else {
                                obj
                            }
                        })
                    }
                    else -> Unit
                }
                messages.add(JsonObject(map))
            }
            messages.add(buildJsonObject {
                put("role", JsonPrimitive("user"))
                if (userImages.isEmpty()) {
                    put("content", JsonPrimitive(userText))
                } else {
                    // Parts format: the text first, then each photo as a data
                    // URL (the only image form model servers accept). Stored
                    // as-is in the transcript, so later turns still see the
                    // pictures and the character can reference them again.
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", JsonPrimitive("text"))
                            put("text", JsonPrimitive(userText))
                        })
                        userImages.forEach { url ->
                            add(buildJsonObject {
                                put("type", JsonPrimitive("image_url"))
                                put("image_url", buildJsonObject {
                                    put("url", JsonPrimitive(url))
                                })
                            })
                        }
                    })
                }
            })
            onTranscript(messages.toList())

            val system = buildJsonObject {
                put("role", JsonPrimitive("system"))
                put("content", JsonPrimitive(systemPrompt))
            }

            var modelId = model?.takeIf { it.isNotBlank() && it != "auto" }
                ?: detectLoadedModel(baseUrl)
            if (modelId == null) throw ApiException("No model found on the server. Load one first.")

            // ONE completion per turn: the reply and its tool calls are a
            // single message and the turn ends after the tools run, so there
            // is no second reply that could mimic the first.
            while (true) {
                val payload = buildJsonObject {
                    put("model", JsonPrimitive(modelId))
                    put("messages", buildJsonArray {
                        add(system)
                        messages.forEach { add(it) }
                    })
                    if (tools != null) {
                        put("tools", JsonArray(tools))
                        put("tool_choice", JsonPrimitive("auto"))
                    }
                    put("temperature", JsonPrimitive(temperature))
                    put("stream", JsonPrimitive(true))
                }
                val toolCalls = sortedMapOf<Int, ToolCallSlot>()
                var content = ""
                var shown = ""
                // Withhold any tail that could still turn out to be a
                // text-form tool call so the markup never flashes on screen.
                val filter = TextToolCalls.StreamFilter()
                val request = Request.Builder().url(url)
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw ApiException(errorFrom(resp.body?.string() ?: "", resp.code))
                    }
                    resp.body?.source()?.let { source ->
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data: ")) continue
                            val data = line.removePrefix("data: ").trim()
                            if (data == "[DONE]") continue
                            val chunk = runCatching {
                                json.parseToJsonElement(data).jsonObject
                            }.getOrNull() ?: continue
                            val delta = chunk["choices"]?.jsonArray?.firstOrNull()
                                ?.jsonObject?.get("delta")?.jsonObject ?: continue
                            delta["tool_calls"]?.jsonArray?.forEach { tcEl ->
                                val tc = tcEl.jsonObject
                                val idx = tc["index"]?.jsonPrimitive?.intOrNull ?: 0
                                val slot = toolCalls.getOrPut(idx) { ToolCallSlot() }
                                tc["id"]?.jsonPrimitive?.contentOrNull?.let { slot.id = it }
                                tc["function"]?.jsonObject?.let { fn ->
                                    fn["name"]?.jsonPrimitive?.contentOrNull?.let { slot.name = it }
                                    fn["arguments"]?.jsonPrimitive?.contentOrNull
                                        ?.let { slot.arguments += it }
                                }
                            }
                            // Thinking models stream their reasoning first;
                            // show it live, then replace with the clean reply
                            // once the answer is vetted.
                            val thought = delta["reasoning_content"]?.jsonPrimitive?.contentOrNull
                                ?: delta["reasoning"]?.jsonPrimitive?.contentOrNull
                            if (!thought.isNullOrEmpty()) {
                                shown += thought
                                onEvent(buildJsonObject {
                                    put("type", JsonPrimitive("text"))
                                    put("content", JsonPrimitive(thought))
                                })
                            }
                            val piece = delta["content"]?.jsonPrimitive?.contentOrNull
                            if (!piece.isNullOrEmpty()) {
                                val visible = filter.feed(piece)
                                if (visible.isNotEmpty()) {
                                    content += visible
                                    shown += visible
                                    onEvent(buildJsonObject {
                                        put("type", JsonPrimitive("text"))
                                        put("content", JsonPrimitive(visible))
                                    })
                                }
                            }
                        }
                    }
                }
                // Whatever the filter still holds was a marker prefix or a
                // truncated block: prose is shown, truncated markup is not.
                val tail = filter.finish()
                if (tail.isNotEmpty()) {
                    content += tail
                    shown += tail
                    onEvent(buildJsonObject {
                        put("type", JsonPrimitive("text"))
                        put("content", JsonPrimitive(tail))
                    })
                }

                // Strip any text-form tool call that slipped past the stream
                // filter, then vet the completed reply before persisting it.
                // The UI already streamed the prose and receives a `vetted`
                // event with the replacement (disclaimers stripped or harm
                // blocked); the transcript stores the clean version.
                val (stripped, textCalls) = TextToolCalls.scrub(content)
                // A server that did not parse the template fell back to
                // writing the calls as text; with tools on, recover them so
                // the toy still moves. With tools off they are dropped, and
                // the filter kept them off the screen.
                if (toolCalls.isEmpty() && toolsEnabled) {
                    textCalls.forEachIndexed { i, c ->
                        toolCalls[i] = ToolCallSlot().apply {
                            name = c.name
                            arguments = c.arguments
                        }
                    }
                }
                var finalContent = stripped
                if (finalContent.isNotEmpty()) {
                    finalContent = Vetting.vet(finalContent).first
                }
                // Whatever the stream showed but the scrub removed (a bare
                // tool label, leftover markup) is replaced on screen now.
                if (finalContent != shown) {
                    onEvent(buildJsonObject {
                        put("type", JsonPrimitive("vetted"))
                        put("content", JsonPrimitive(finalContent))
                    })
                }

                if (toolCalls.isNotEmpty()) {
                    val calls = toolCalls.values.toList()
                    messages.add(buildJsonObject {
                        put("role", JsonPrimitive("assistant"))
                        if (finalContent.isNotEmpty()) put("content", JsonPrimitive(finalContent))
                        put("tool_calls", buildJsonArray {
                            calls.forEachIndexed { n, c ->
                                add(buildJsonObject {
                                    put("id", JsonPrimitive(c.id.ifEmpty {
                                        "call_${System.currentTimeMillis()}_$n"
                                    }))
                                    put("type", JsonPrimitive("function"))
                                    put("function", buildJsonObject {
                                        put("name", JsonPrimitive(c.name))
                                        put("arguments", JsonPrimitive(c.arguments))
                                    })
                                })
                            }
                        })
                    })
                    onTranscript(messages.toList())

                    calls.forEachIndexed { n, c ->
                        val id = c.id.ifEmpty { "call_${System.currentTimeMillis()}_$n" }
                        val args = parseArgsObject(c.arguments)
                        onEvent(buildJsonObject {
                            put("type", JsonPrimitive("tool"))
                            put("id", JsonPrimitive(id))
                            put("name", JsonPrimitive(c.name))
                            put("args", JsonPrimitive(c.arguments))
                            put("commands", buildJsonArray {
                                previewCommands(c.name, args, actions).forEach {
                                    add(JsonPrimitive(it))
                                }
                            })
                        })
                        val result = handleCall(c.name, c.arguments, actions)
                        onEvent(buildJsonObject {
                            put("type", JsonPrimitive("tool_result"))
                            put("id", JsonPrimitive(id))
                            put("name", JsonPrimitive(c.name))
                            put("result", JsonPrimitive(result))
                        })
                        messages.add(buildJsonObject {
                            put("role", JsonPrimitive("tool"))
                            put("tool_call_id", JsonPrimitive(id))
                            put("content", JsonPrimitive(result))
                        })
                    }
                    onTranscript(messages.toList())
                    // The tools ran inside this one message: the turn is
                    // complete. No follow-up completion is requested, so there
                    // is nothing to mimic the first reply.
                    break
                }

                if (finalContent.isNotEmpty()) {
                    messages.add(buildJsonObject {
                        put("role", JsonPrimitive("assistant"))
                        put("content", JsonPrimitive(finalContent))
                    })
                }
                onTranscript(messages.toList())
                break
            }
        } catch (e: Exception) {
            failure = e.message ?: "Connection failed"
        }
        onDone(failure)
    }

    private class ToolCallSlot {
        var id: String = ""
        var name: String = ""
        var arguments: String = ""
    }

    // --------------------------------------------------------------- tools
    /**
     * One-line description of a catalog device's controls, built from the
     * profile's groups so the model picks real controls instead of guessing.
     */
    private fun toolHint(profile: DeviceProfile): String {
        val items = profile.groups.flatMap { g ->
            g.actions.map { "${it.id} (${it.label}, ${g.title})" }
        }
        return "This device's controls: ${items.joinToString("; ")}. " +
            "off stops the toy. Nothing else is accepted."
    }

    /** Mirrors the backend's _build_tools: one schema pair per device family. */
    private fun buildTools(
        actions: List<String>,
        lovespouse: Boolean,
        hint: String? = null,
    ): List<JsonObject> {
        val (actionHint, example) = when {
            hint != null -> hint to
                "{\"action\": \"${actions.firstOrNull { it != "off" } ?: "off"}\"}"
            lovespouse ->
                ("v1 to v9 are vibration modes (1 gentle to 9 intense), " +
                    "s1 to s5 are suction levels (1 soft to 5 strong), " +
                    "heat_on/heat_off control the heater, off stops the toy.") to
                "{\"action\": \"v3\"}"
            else ->
                ("speed1/2/3 are fixed speeds, off stops the toy, " +
                    "pattern4-9 are stronger/irregular app patterns. Nothing else is accepted.") to
                "{\"action\": \"speed2\"}"
        }
        val joined = actions.joinToString(", ")
        return listOf(
            buildJsonObject {
                put("type", JsonPrimitive("function"))
                put("function", buildJsonObject {
                    put("name", JsonPrimitive("motor"))
                    put("description", JsonPrimitive(
                        "Set the motor to one fixed speed or turn it off. " +
                            "Use this for a single immediate change (start, stop, or one specific speed). " +
                            "Example arguments: $example"
                    ))
                    put("parameters", buildJsonObject {
                        put("type", JsonPrimitive("object"))
                        put("properties", buildJsonObject {
                            put("action", buildJsonObject {
                                put("type", JsonPrimitive("string"))
                                put("enum", buildJsonArray {
                                    actions.forEach { add(JsonPrimitive(it)) }
                                })
                                put("description", JsonPrimitive(
                                    "Must be exactly one of: $joined. $actionHint"
                                ))
                            })
                        })
                        put("required", buildJsonArray { add(JsonPrimitive("action")) })
                        put("additionalProperties", JsonPrimitive(false))
                    })
                })
            },
            buildJsonObject {
                put("type", JsonPrimitive("function"))
                put("function", buildJsonObject {
                    put("name", JsonPrimitive("motor_pattern"))
                    put("description", JsonPrimitive(
                        "Cycle through a list of motor states repeatedly (e.g. alternate speed1 and speed3), " +
                            "then automatically stop. Use this whenever the motor should change more than once. " +
                            "Example arguments: {\"steps\": [\"speed1\", \"speed3\"], \"interval_seconds\": 2.5, " +
                            "\"duration_seconds\": 180, \"random_order\": false}"
                    ))
                    put("parameters", buildJsonObject {
                        put("type", JsonPrimitive("object"))
                        put("properties", buildJsonObject {
                            put("steps", buildJsonObject {
                                put("type", JsonPrimitive("array"))
                                put("items", buildJsonObject {
                                    put("type", JsonPrimitive("string"))
                                    put("enum", buildJsonArray {
                                        actions.forEach { add(JsonPrimitive(it)) }
                                    })
                                })
                                put("description", JsonPrimitive(
                                    "1 or more states, each exactly one of: $joined. " +
                                        "They are cycled in order (or randomly if random_order is true)."
                                ))
                            })
                            put("interval_seconds", buildJsonObject {
                                put("type", JsonPrimitive("number"))
                                put("description", JsonPrimitive(
                                    "How long each step lasts before moving to the next, in seconds. " +
                                        "Must be >= 0.25. Typical values: 0.5 to 30."
                                ))
                            })
                            put("duration_seconds", buildJsonObject {
                                put("type", JsonPrimitive("number"))
                                put("description", JsonPrimitive(
                                    "Total time the pattern runs before auto-stopping, in seconds. " +
                                        "Must be between 1 and 600. The user usually wants 120-300."
                                ))
                            })
                            put("random_order", buildJsonObject {
                                put("type", JsonPrimitive("boolean"))
                                put("description", JsonPrimitive(
                                    "If true, pick a random step each time instead of cycling in order. " +
                                        "Defaults to false."
                                ))
                            })
                            put("max_interval_seconds", buildJsonObject {
                                put("type", JsonPrimitive("number"))
                                put("description", JsonPrimitive(
                                    "Optional. If set (> interval_seconds), each wait is a random value between " +
                                        "interval_seconds and this value, making the pattern feel less mechanical. " +
                                        "Must be >= 0.25."
                                ))
                            })
                        })
                        put("required", buildJsonArray {
                            add(JsonPrimitive("steps"))
                            add(JsonPrimitive("interval_seconds"))
                            add(JsonPrimitive("duration_seconds"))
                        })
                        put("additionalProperties", JsonPrimitive(false))
                    })
                })
            },
        )
    }

    /** What a tool call moves, for the chat bubble chips (no shell wrapper). */
    private fun previewCommands(name: String?, args: JsonObject?, actions: List<String>): List<String> {
        if (args == null) return emptyList()
        return when (name) {
            "motor" -> {
                val action = args["action"]?.jsonPrimitive?.contentOrNull
                if (action in actions) listOf(action!!) else emptyList()
            }
            "motor_pattern" -> {
                val steps = args["steps"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                steps.filter { it in actions }.distinct()
            }
            else -> emptyList()
        }
    }

    // ------------------------------------------------------------- handling
    private fun parseArgsObject(raw: String?): JsonObject? =
        runCatching { json.parseToJsonElement(raw?.trim().orEmpty()).jsonObject }.getOrNull()

    /**
     * Validate one tool call and report what the phone did with it. The
     * wording mirrors the backend's phone_motor path, since here the phone is
     * always the one executing over its own Bluetooth.
     */
    private fun handleCall(name: String, rawArgs: String?, actions: List<String>): String {
        val raw = (rawArgs ?: "").trim()
        if (raw.isEmpty()) {
            return "ERROR: No arguments were provided. Retry with a valid JSON object."
        }
        val args = runCatching { json.parseToJsonElement(raw) }.getOrNull()
            ?: return "ERROR: Invalid JSON in arguments. Retry with a valid JSON object, " +
                "e.g. {\"action\": \"speed1\"}."
        if (args !is JsonObject) {
            return "ERROR: Arguments must be a JSON object. Retry."
        }

        return when (name) {
            "motor" -> {
                val action = args["action"]?.jsonPrimitive?.contentOrNull
                if (action !in actions) {
                    "ERROR: unknown action ${action ?: "null"}. The 'action' must be exactly " +
                        "one of: ${actions.joinToString(", ")}. Retry the motor call with a valid action."
                } else {
                    "executed over Bluetooth: $action"
                }
            }
            "motor_pattern" -> {
                val rawSteps = args["steps"]?.jsonArray
                    ?.map { it.jsonPrimitive.contentOrNull }.orEmpty()
                val steps = rawSteps.filterNotNull().filter { it in actions }.distinct()
                val invalid = rawSteps.filterNot { it in actions }
                if (invalid.isNotEmpty()) {
                    "ERROR: invalid steps $invalid in motor_pattern. Only " +
                        "${actions.joinToString(", ")} are allowed. Retry with at least 2 valid steps, " +
                        "e.g. [\"speed1\", \"speed3\"]."
                } else if (steps.isEmpty()) {
                    "ERROR: motor_pattern needs at least 1 valid step. Retry with e.g. " +
                        "[\"speed1\", \"speed2\", \"speed3\"]."
                } else {
                    val interval = args["interval_seconds"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    if (interval == null || interval < MIN_INTERVAL) {
                        "ERROR: interval_seconds must be a number >= $MIN_INTERVAL " +
                            "(got ${args["interval_seconds"]}). Retry with a valid interval, e.g. 2.5."
                    } else {
                        val duration = args["duration_seconds"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                        if (duration == null || duration < 1 || duration > MAX_DURATION) {
                            "ERROR: duration_seconds must be a number between 1 and " +
                                "${MAX_DURATION.toInt()} (got ${args["duration_seconds"]}). " +
                            "Retry with a valid duration, e.g. 180."
                        } else {
                            "pattern queued over Bluetooth: $steps every ${interval}s for ${duration}s"
                        }
                    }
                }
            }
            else -> "ERROR: unknown tool '$name'. Available tools: motor, motor_pattern."
        }
    }

    private fun errorFrom(body: String, code: Int): String {
        val detail = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")
                ?.jsonPrimitive?.contentOrNull
                ?: json.parseToJsonElement(body).jsonObject["detail"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        return detail ?: "Model server error (HTTP $code)"
    }
}