package com.crowdmeasure.sample.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.crowdmeasure.sdk.model.Measurement
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.util.Locale

@OptIn(ExperimentalSerializationApi::class)
private val prettyJson = Json {
    prettyPrint = true
    prettyPrintIndent = "  "
}

/** Pretty-printed JSON of exactly what the SDK stored. */
fun Measurement.toPrettyJson(): String = prettyJson.encodeToString(serializer<Measurement>(), this)

@Immutable
private data class JsonPalette(val key: Color, val string: Color, val number: Color, val literal: Color, val punctuation: Color)

private val LightPalette = JsonPalette(
    key = Color(0xFF7A3E9D), string = Color(0xFF1C7A3A), number = Color(0xFF1F5FBF),
    literal = Color(0xFFB4560B), punctuation = Color(0xFF6B6F76),
)
private val DarkPalette = JsonPalette(
    key = Color(0xFFD2A8FF), string = Color(0xFF8DDB8C), number = Color(0xFF79C0FF),
    literal = Color(0xFFFFA657), punctuation = Color(0xFF8B949E),
)

// Pretty-printed JSON keeps every string on one line, so each line can be highlighted alone.
private val Token = Regex("\"(?:\\\\.|[^\"\\\\])*\"(\\s*:)?|-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?|true|false|null|[{}\\[\\],]")

// Monospace glyphs are about 0.6 em wide; used to hang wrapped lines under their own indent.
private const val CHAR_WIDTH_EM = 0.6f

private fun highlight(line: String, p: JsonPalette, fontSizeSp: Float): AnnotatedString = buildAnnotatedString {
    val indent = line.length - line.trimStart().length
    pushStyle(ParagraphStyle(textIndent = TextIndent(restLine = ((indent + 2) * CHAR_WIDTH_EM * fontSizeSp).sp)))
    var last = 0
    for (match in Token.findAll(line)) {
        append(line.substring(last, match.range.first))
        val text = match.value
        val style = when {
            text.startsWith("\"") && match.groupValues[1].isNotEmpty() -> SpanStyle(color = p.key)
            text.startsWith("\"") -> SpanStyle(color = p.string)
            text == "true" || text == "false" || text == "null" -> SpanStyle(color = p.literal)
            text.length == 1 && text in "{}[],"-> SpanStyle(color = p.punctuation)
            else -> SpanStyle(color = p.number)
        }
        if (match.groupValues[1].isNotEmpty()) {
            // Colour the key, keep the colon neutral.
            val colon = match.groupValues[1]
            withStyle(style) { append(text.dropLast(colon.length)) }
            withStyle(SpanStyle(color = p.punctuation)) { append(colon) }
        } else {
            withStyle(style) { append(text) }
        }
        last = match.range.last + 1
    }
    append(line.substring(last))
    pop()
}

private const val FONT_SIZE = 12.5f

@Composable
fun JsonViewerScreen(json: String) {
    val palette = if (isSystemInDarkTheme()) DarkPalette else LightPalette
    val lines = remember(json) { json.lines() }
    val highlighted = remember(json, palette) { lines.map { highlight(it, palette, FONT_SIZE) } }
    val gutterWidth = (lines.size.toString().length * 9 + 12).dp
    val codeStyle = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = FONT_SIZE.sp,
        letterSpacing = 0.sp,
        lineHeight = 18.sp,
    )

    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxSize()) {
        SelectionContainer {
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp)) {
                item {
                    Text(
                        String.format(Locale.US, "%d lines · %.1f KB", lines.size, json.toByteArray().size / 1024.0),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                    )
                }
                itemsIndexed(highlighted) { index, line ->
                    Row(Modifier.fillMaxWidth().padding(end = 12.dp)) {
                        Text(
                            (index + 1).toString(),
                            style = codeStyle,
                            color = MaterialTheme.colorScheme.outline,
                            textAlign = TextAlign.End,
                            modifier = Modifier
                                .width(gutterWidth)
                                .padding(end = 12.dp),
                        )
                        Text(line, style = codeStyle, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}
