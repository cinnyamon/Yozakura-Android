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

/**
 * Renders the RP narration conventions as an AnnotatedString:
 *   **bold**  -> semibold base text
 *   *italic*  -> serif italic, slightly dimmed (the "scene text" voice)
 * Everything else passes through untouched. No markup injection is possible —
 * this only ever builds spans, never interprets HTML.
 */
fun richText(text: String, color: Color): AnnotatedString = buildAnnotatedString {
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
