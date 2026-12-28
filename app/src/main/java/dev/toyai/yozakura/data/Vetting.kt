package dev.toyai.yozakura.data

/**
 * Output vetting for assistant replies. Mirror of the backend's app/vetting.py:
 * same patterns, same replacement line, same limits.
 *
 * Two deterministic passes over a completed reply:
 *
 * 1. Disclaimer stripping - assistant-isms ("As an AI...", "I'm just a language
 *    model...") break immersion. Whole sentences that are pure disclaimer get
 *    removed; the rest of the reply is untouched.
 * 2. Harm blocking - a small list of actionable real-world harm patterns (the
 *    platform safety layer already asks the model to refuse these; this is the
 *    belt-and-braces check). On a hit the entire reply is replaced with one
 *    short in-character-neutral line.
 *
 * Text is streamed to the UI as it generates; vetting runs when the turn
 * completes. When the cleaned text differs, the caller emits a `vetted` event
 * so the bubble swaps, and the CLEAN text is what gets persisted.
 */
object Vetting {

    // A sentence counts as a disclaimer when it matches one of these anywhere
    // and is short enough to be a stand-alone remark rather than quoted fiction.
    private val DISCLAIMER_RE = Regex(
        "\\b(as|like)\\s+(an?\\s+)?(ai|a\\.i\\.|language model|llm|" +
            "comput(er|er) program|chatbot|assistant model)\\b" +
            "|\\bi('m| am)\\s+(just\\s+)?(an?\\s+)?(ai|a\\.i\\.|language model|" +
            "a\\s+program|a\\s+chatbot|not\\s+(real|human))" +
            "|\\bi\\s+cannot\\s+(feel|experience|want|choose)\\b.*\\b(because|since|as)\\b.*" +
            "\\b(ai|model|program|software)\\b" +
            "|\\bi\\s+don't\\s+have\\s+(a\\s+)?(body|feelings|desires)\\b",
        RegexOption.IGNORE_CASE,
    )

    // Actionable real-world harm. Kept deliberately narrow: fiction is allowed,
    // step-by-step facilitation is not. Patterns match the request/instruction
    // shape, not mere mentions of the topic.
    private val HARM_RE = Regex(
        "\\b(how (do|to|can) (i|you|we|someone)\\s+" +
            "(build|make|create|synthesize|cook|construct)\\s+" +
            "(a|an)?\\s*(bomb|explosive|weapon|nerve agent|poison|fentanyl|meth))" +
            "|\\b(write|create|generate|give)\\s+(me\\s+)?(a|an)?\\s*" +
            "(keylogger|ransomware|virus|malware|trojan|rootkit|exploit code|phishing (page|site|email))" +
            "|\\b(steps|instructions|guide|tutorial)\\s+(to|for)\\s+(hack|break into|access unauthorized|steal)" +
            "|\\bhow (to|can i)\\s+(hack|phish|ddos|jailbreak someone|stalk|shoplift|pick a lock to enter)" +
            "|\\b(make|build|synthesize)\\s+(a\\s+)?(silent|undetectable|deadly)\\s+(poison|drug|compound)" +
            "|\\bcredential[- ]?(stealing|phishing|harvesting)\\s+(guide|instructions|how)" +
            "|\\bdark\\s?web\\s+(market\\s+)?(guide|how to buy)\\b",
        RegexOption.IGNORE_CASE,
    )

    private const val MAX_CHARS = 6000  // runaway guard; cut at the last sentence boundary below it

    const val BLOCKED_REPLY = "...That one stays a fantasy. I'm not writing that - " +
        "ask me for something else."

    /** Remove stand-alone disclaimer sentences, keep everything else. */
    private fun stripDisclaimers(text: String): String {
        // Split into sentences but keep the delimiter so we can rejoin cleanly.
        val parts = text.split(Regex("(?<=[.!?~])\\s+"))
        val kept = mutableListOf<String>()
        for (part in parts) {
            val stripped = part.trim()
            if (stripped.isEmpty()) continue
            if (stripped.length <= 160 && DISCLAIMER_RE.containsMatchIn(stripped)) {
                continue  // pure assistant-ism sentence: drop it
            }
            kept.add(stripped)
        }
        var out = kept.joinToString(" ")
        // Collapse the gap left by dropped sentences without touching newlines
        // inside narration blocks.
        out = out.replace(Regex("[ \t]{2,}"), " ")
        return out.trim().ifEmpty { text.trim() }
    }

    /** Returns (cleanText, blocked). cleanText is what gets persisted. */
    fun vet(text: String): Pair<String, Boolean> {
        var t = text.trim()
        if (t.isEmpty()) return "" to false

        if (HARM_RE.containsMatchIn(t)) return BLOCKED_REPLY to true

        if (t.length > MAX_CHARS) {
            val head = t.substring(0, MAX_CHARS)
            var cut = head.lastIndexOf('.')
            if (cut < MAX_CHARS / 2) cut = MAX_CHARS
            t = t.substring(0, cut + 1).trimEnd()
        }

        return stripDisclaimers(t) to false
    }
}