package dev.toyai.yozakura.data

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Text-level tool-call scrubbing for models whose chat template writes tool
 * calls as plain text inside the completion. Some Qwen-family builds emit
 *
 *     <tool_call>
 *     <function=name>
 *     <parameter=key>
 *     value
 *     ...
 *     </tool_call>
 *
 * (or the Hermes JSON envelope inside the same pair of markers) as ordinary
 * tokens whenever the server handed it no tool schemas - a character with toy
 * control off, for instance. Left alone, the markup lands in the chat bubble
 * as raw gibberish, and the model sees it in its own history and keeps doing
 * it.
 *
 * [scrub] removes every complete or truncated block from a finished string and
 * returns the calls recovered from the complete ones. [StreamFilter] is the
 * streaming-safe wrapper: it withholds the tail that could still turn out to
 * be markup, so nothing flashes on screen mid-turn.
 */
object TextToolCalls {

    /** Envelope markers as the templates render them. */
    const val OPEN_MARKER = "<tool_call>"
    private const val CLOSE_MARKER = "</tool_call>"

    /** A recovered call: function name plus its raw argument JSON text. */
    data class Call(val name: String, val arguments: String)

    private val FUNC_RE = Regex("<\\s*function\\s*=\\s*([\\w.\\-]+)\\s*>", RegexOption.IGNORE_CASE)
    private val PARAM_RE = Regex(
        "<\\s*parameter\\s*=\\s*([^>]+?)\\s*>(.*?)(?:<\\s*/\\s*parameter\\s*>|(?=<\\s*parameter\\s*=))",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    /**
     * Strip every tool-call block from [text]. Truncated blocks (no closing
     * marker) are dropped with their remainder, matching what the streaming
     * filter withholds. Returns the prose plus the recovered calls in order.
     */
    /**
     * A line that is nothing but a bare tool label, e.g. "motor_pattern:
     * steps slow-fast, 0.5s each". Some models write the call they just made
     * (or meant to make) as a visible label instead of keeping it inside the
     * machinery; as prose it is technical confirmation the layers forbid.
     */
    private val LABEL_LINE = Regex("""^\s*\**\s*(motor|motor_pattern)\s*[:=].*$""", RegexOption.IGNORE_CASE)

    fun scrub(text: String): Pair<String, List<Call>> {
        if (!text.contains(OPEN_MARKER)) return dropLabelLines(text) to emptyList()
        val out = StringBuilder()
        val calls = mutableListOf<Call>()
        var pos = 0
        while (pos < text.length) {
            val start = text.indexOf(OPEN_MARKER, pos)
            if (start < 0) {
                out.append(text, pos, text.length)
                break
            }
            val end = text.indexOf(CLOSE_MARKER, start + OPEN_MARKER.length)
            out.append(text, pos, start)
            if (end < 0) break
            parseBody(text.substring(start + OPEN_MARKER.length, end))?.let { calls.add(it) }
            pos = end + CLOSE_MARKER.length
        }
        return dropLabelLines(out.toString()) to calls
    }

    /** Removes bare tool-label lines and tidies the blank lines they leave. */
    private fun dropLabelLines(text: String): String {
        if (!text.contains(Regex("""(?i)\b(motor|motor_pattern)\s*[:=]"""))) return text
        val kept = text.split('\n').filterNot { LABEL_LINE.matches(it) }
        if (kept.size == text.split('\n').size) return text
        return kept.joinToString("\n").replace(Regex("\n{3,}"), "\n\n")
    }

    private fun parseBody(body: String): Call? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null
        // Hermes JSON envelope: {"name": ..., "arguments": ...}
        if (trimmed.startsWith("{")) {
            val obj = runCatching { DirectEngine.json.parseToJsonElement(trimmed) }.getOrNull()
                ?.let { runCatching { it.jsonObject }.getOrNull() }
            if (obj != null) {
                val name = (obj["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                if (name != null) {
                    val args = obj["arguments"]
                    val argsText = when (args) {
                        null -> "{}"
                        is JsonPrimitive -> args.content
                        else -> args.toString()
                    }
                    return Call(name, argsText)
                }
            }
        }
        // XML envelope: <function=name> ... <parameter=key>value ...
        val fn = FUNC_RE.find(trimmed) ?: return null
        val params = linkedMapOf<String, String>()
        for (pm in PARAM_RE.findAll(trimmed)) {
            val key = pm.groupValues[1].trim()
            if (key.isEmpty()) continue
            params[key] = pm.groupValues[2].trim().trim('\n')
        }
        val obj = buildJsonObject {
            params.forEach { (k, v) ->
                // Keep native JSON types where the value parses as one, so
                // numbers stay numbers and step lists stay arrays.
                put(k, runCatching { DirectEngine.json.parseToJsonElement(v) }.getOrNull()
                    ?: JsonPrimitive(v))
            }
        }
        return Call(fn.groupValues[1].trim(), obj.toString())
    }

    /**
     * Streaming filter: feed content chunks, get back only prose that cannot
     * turn out to be markup. Inside a block everything is withheld until the
     * closing marker; outside, a tail that is a prefix of the open marker (or
     * a bare "<") is held back for the next chunk.
     */
    class StreamFilter {
        private var inBlock = false
        private var held = ""

        fun feed(chunk: String): String {
            held += chunk
            val out = StringBuilder()
            while (true) {
                if (inBlock) {
                    val end = held.indexOf(CLOSE_MARKER)
                    if (end < 0) return out.toString()
                    held = held.substring(end + CLOSE_MARKER.length)
                    inBlock = false
                    continue
                }
                val start = held.indexOf(OPEN_MARKER)
                if (start < 0) {
                    var keepFrom = held.length
                    for (cut in 1 until minOf(OPEN_MARKER.length, held.length)) {
                        if (held.endsWith(OPEN_MARKER.substring(0, cut))) {
                            keepFrom = held.length - cut
                            break
                        }
                    }
                    if (keepFrom < held.length) {
                        out.append(held, 0, keepFrom)
                        held = held.substring(keepFrom)
                    }
                    return out.toString()
                }
                out.append(held, 0, start)
                held = held.substring(start + OPEN_MARKER.length)
                inBlock = true
            }
        }

        /**
         * End of stream. Held text inside a block was a truncated block and is
         * dropped; held text outside one was only a marker prefix or plain
         * prose and is handed back to be shown.
         */
        fun finish(): String {
            val tail = held
            val wasInBlock = inBlock
            held = ""
            inBlock = false
            return if (wasInBlock) "" else tail
        }
    }
}