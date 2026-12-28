package dev.toyai.yozakura.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private val TOKEN = Regex("""\*\*[^*\n]+\*\*|\*[^*\n]+\*""")
private val WORDS = Regex("""\S+""")

/** A span needs at least this many words to count as a narration beat. */
private const val BEAT_MIN_WORDS = 4

/**
 * Gives every narration beat its own paragraph. Models do not always obey the
 * writing layer and tuck a beat inside a line of dialogue; splitting here
 * keeps action and speech apart on screen, including in transcripts saved
 * before the layer existed. Short spans such as *oh* stay inline emphasis.
 */
private fun splitBeats(text: String): String {
    if (!text.contains('*')) return text
    val sb = StringBuilder()
    var cursor = 0
    var breakAfter = false
    for (m in TOKEN.findAll(text)) {
        val inner = m.value.trim('*')
        if (WORDS.findAll(inner).count() < BEAT_MIN_WORDS) continue
        sb.append(text, cursor, m.range.first)
        if (sb.isNotEmpty() && !sb.endsWith("\n\n")) sb.append("\n\n")
        sb.append(m.value)
        cursor = m.range.last + 1
        breakAfter = true
    }
    if (cursor == 0 && !breakAfter) return text
    val rest = text.substring(cursor)
    if (breakAfter && rest.isNotEmpty() && !rest.startsWith("\n")) sb.append("\n\n")
    sb.append(rest)
    return sb.toString().replace(Regex("\n{3,}"), "\n\n")
}

/**
 * Renders the RP narration conventions as an AnnotatedString:
 *   **bold**  -> semibold base text
 *   *italic*  -> serif italic, slightly dimmed (the "scene text" voice)
 * Everything else passes through untouched. No markup injection is possible —
 * this only ever builds spans, never interprets HTML.
 */
fun richText(text: String, color: Color): AnnotatedString = buildAnnotatedString {
    val text = splitBeats(text)
    var cursor = 0
    TOKEN.findAll(text).forEach { match ->
        if (match.range.first > cursor) append(text.substring(cursor, match.range.first))
        val token = match.value
        when {
            token.startsWith("**") -> withStyle(
                SpanStyle(fontWeight = FontWeight.SemiBold, color = color)
            ) {
                append(token.removeSurrounding("**", "**"))
            }
            else -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    color = color.copy(alpha = 0.80f),
                )
            ) {
                append(token.removeSurrounding("*", "*"))
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}
