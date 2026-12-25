package com.liquidglass.timer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.glassomui.GlassomPalette
import dev.glassomui.LocalGlassomPalette

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class BulletItem(val text: String, val indentLevel: Int = 0) : MarkdownBlock
    data class NumberedItem(val number: String, val text: String, val indentLevel: Int = 0) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class CodeBlock(val code: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data object Divider : MarkdownBlock
}

sealed interface MarkdownInlineSpan {
    data class Plain(val text: String) : MarkdownInlineSpan
    data class Bold(val text: String) : MarkdownInlineSpan
    data class Italic(val text: String) : MarkdownInlineSpan
    data class Code(val text: String) : MarkdownInlineSpan
    data class Strike(val text: String) : MarkdownInlineSpan
    data class Link(val label: String, val url: String) : MarkdownInlineSpan
}

/**
 * Pure-Kotlin GitHub release-notes Markdown parser (headings, bullet & numbered lists,
 * blockquotes, horizontal rules, fenced code blocks, bold/italic/strike/inline-code/links).
 */
object ReleaseMarkdownParser {

    private val headingRegex = Regex("^(#{1,4})\\s+(.+?)\\s*#*$")
    private val bulletRegex = Regex("^(\\s*)[-*+]\\s+(.+)$")
    private val numberedRegex = Regex("^(\\s*)(\\d+)\\.\\s+(.+)$")
    private val dividerRegex = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")

    fun parseBlocks(markdown: String): List<MarkdownBlock> {
        if (markdown.isBlank()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').lines()
        val blocks = mutableListOf<MarkdownBlock>()
        val paragraphBuf = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraphBuf.isNotEmpty()) {
                blocks += MarkdownBlock.Paragraph(paragraphBuf.joinToString("\n"))
                paragraphBuf.clear()
            }
        }

        var index = 0
        while (index < lines.size) {
            val raw = lines[index]
            val trimmed = raw.trim()

            if (trimmed.isEmpty()) {
                flushParagraph()
                index++
                continue
            }

            if (trimmed.startsWith("```")) {
                flushParagraph()
                val codeLines = mutableListOf<String>()
                index++
                while (index < lines.size && !lines[index].trim().startsWith("```")) {
                    codeLines += lines[index]
                    index++
                }
                if (index < lines.size) index++ // skip closing fence
                if (codeLines.isNotEmpty()) {
                    blocks += MarkdownBlock.CodeBlock(codeLines.joinToString("\n"))
                }
                continue
            }

            if (dividerRegex.matches(trimmed)) {
                flushParagraph()
                blocks += MarkdownBlock.Divider
                index++
                continue
            }

            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                blocks += MarkdownBlock.Heading(
                    level = headingMatch.groupValues[1].length.coerceIn(1, 4),
                    text = headingMatch.groupValues[2].trim()
                )
                index++
                continue
            }

            if (trimmed.startsWith(">")) {
                flushParagraph()
                val quoteLines = mutableListOf<String>()
                while (index < lines.size && lines[index].trim().startsWith(">")) {
                    quoteLines += lines[index].trim().removePrefix(">").trimStart()
                    index++
                }
                blocks += MarkdownBlock.Quote(quoteLines.joinToString("\n"))
                continue
            }

            val bulletMatch = bulletRegex.matchEntire(raw)
            if (bulletMatch != null) {
                flushParagraph()
                val indent = (bulletMatch.groupValues[1].replace("\t", "  ").length / 2).coerceIn(0, 3)
                blocks += MarkdownBlock.BulletItem(
                    text = bulletMatch.groupValues[2].trim(),
                    indentLevel = indent
                )
                index++
                continue
            }

            val numberedMatch = numberedRegex.matchEntire(raw)
            if (numberedMatch != null) {
                flushParagraph()
                val indent = (numberedMatch.groupValues[1].replace("\t", "  ").length / 2).coerceIn(0, 3)
                blocks += MarkdownBlock.NumberedItem(
                    number = numberedMatch.groupValues[2],
                    text = numberedMatch.groupValues[3].trim(),
                    indentLevel = indent
                )
                index++
                continue
            }

            paragraphBuf += trimmed
            index++
        }

        flushParagraph()
        return blocks
    }

    fun parseInline(text: String): List<MarkdownInlineSpan> {
        if (text.isEmpty()) return emptyList()
        val result = mutableListOf<MarkdownInlineSpan>()
        val plain = StringBuilder()

        fun flushPlain() {
            if (plain.isNotEmpty()) {
                result += MarkdownInlineSpan.Plain(plain.toString())
                plain.setLength(0)
            }
        }

        var i = 0
        val n = text.length
        while (i < n) {
            when {
                // Escaped character
                text[i] == '\\' && i + 1 < n -> {
                    plain.append(text[i + 1])
                    i += 2
                }
                // Inline code: `code`
                text[i] == '`' -> {
                    val end = text.indexOf('`', startIndex = i + 1)
                    if (end > i + 1) {
                        flushPlain()
                        result += MarkdownInlineSpan.Code(text.substring(i + 1, end))
                        i = end + 1
                    } else {
                        plain.append('`')
                        i++
                    }
                }
                // Bold: **text** or __text__
                (text.startsWith("**", i) || text.startsWith("__", i)) -> {
                    val delim = text.substring(i, i + 2)
                    val end = text.indexOf(delim, startIndex = i + 2)
                    if (end > i + 2) {
                        flushPlain()
                        result += MarkdownInlineSpan.Bold(text.substring(i + 2, end))
                        i = end + 2
                    } else {
                        plain.append(delim)
                        i += 2
                    }
                }
                // Strikethrough: ~~text~~
                text.startsWith("~~", i) -> {
                    val end = text.indexOf("~~", startIndex = i + 2)
                    if (end > i + 2) {
                        flushPlain()
                        result += MarkdownInlineSpan.Strike(text.substring(i + 2, end))
                        i = end + 2
                    } else {
                        plain.append("~~")
                        i += 2
                    }
                }
                // Markdown link: [label](url)
                text[i] == '[' -> {
                    val closeBracket = text.indexOf(']', startIndex = i + 1)
                    val openParen = if (closeBracket != -1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                        closeBracket + 1
                    } else {
                        -1
                    }
                    val closeParen = if (openParen != -1) text.indexOf(')', startIndex = openParen + 1) else -1
                    if (closeBracket > i + 1 && closeParen > openParen + 1) {
                        val label = text.substring(i + 1, closeBracket)
                        val url = text.substring(openParen + 1, closeParen).trim()
                        flushPlain()
                        result += MarkdownInlineSpan.Link(label = label, url = url)
                        i = closeParen + 1
                    } else {
                        plain.append('[')
                        i++
                    }
                }
                // Italic: *text* (avoid splitting math expressions like "3 * 4")
                text[i] == '*' && i + 1 < n && !text[i + 1].isWhitespace() -> {
                    val end = text.indexOf('*', startIndex = i + 1)
                    if (end > i + 1 && !text[end - 1].isWhitespace()) {
                        flushPlain()
                        result += MarkdownInlineSpan.Italic(text.substring(i + 1, end))
                        i = end + 1
                    } else {
                        plain.append('*')
                        i++
                    }
                }
                else -> {
                    plain.append(text[i])
                    i++
                }
            }
        }
        flushPlain()
        return result
    }
}

@Composable
fun MarkdownReleaseNotes(
    markdown: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val palette = LocalGlassomPalette.current
    val blocks = remember(markdown) { ReleaseMarkdownParser.parseBlocks(markdown) }
    if (blocks.isEmpty()) return

    val bodyStyle = if (compact) {
        MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 19.5.sp)
    } else {
        MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.5.sp)
    }
    val bodyColor = palette.ink.copy(alpha = 0.88f)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        blocks.forEachIndexed { idx, block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val topSpace = if (idx == 0) 0.dp else if (compact) 4.dp else 6.dp
                    val headingStyle = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium.copy(
                            fontSize = if (compact) 15.5.sp else 16.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        2 -> MaterialTheme.typography.titleMedium.copy(
                            fontSize = if (compact) 14.5.sp else 15.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        else -> MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = buildMarkdownAnnotated(block.text, palette, isHeading = true),
                        style = headingStyle,
                        color = if (block.level <= 2) palette.ink else palette.accent,
                        modifier = Modifier.padding(top = topSpace)
                    )
                }

                is MarkdownBlock.BulletItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 14).dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = if (block.indentLevel == 0) "•" else "◦",
                            style = bodyStyle.copy(fontWeight = FontWeight.Bold),
                            color = palette.accent
                        )
                        Text(
                            text = buildMarkdownAnnotated(block.text, palette),
                            style = bodyStyle,
                            color = bodyColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.NumberedItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 14).dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "${block.number}.",
                            style = bodyStyle.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = palette.accent
                        )
                        Text(
                            text = buildMarkdownAnnotated(block.text, palette),
                            style = bodyStyle,
                            color = bodyColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.tonal)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(palette.accent)
                        )
                        Text(
                            text = buildMarkdownAnnotated(block.text, palette),
                            style = bodyStyle,
                            color = palette.muted,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.tonal)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = block.code,
                            style = bodyStyle.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            ),
                            color = palette.ink
                        )
                    }
                }

                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = buildMarkdownAnnotated(block.text, palette),
                        style = bodyStyle,
                        color = bodyColor
                    )
                }

                MarkdownBlock.Divider -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .height(1.dp)
                            .background(palette.border)
                    )
                }
            }
        }
    }
}

private fun buildMarkdownAnnotated(
    text: String,
    palette: GlassomPalette,
    isHeading: Boolean = false
): AnnotatedString = buildAnnotatedString {
    val spans = ReleaseMarkdownParser.parseInline(text)
    for (span in spans) {
        when (span) {
            is MarkdownInlineSpan.Plain -> append(span.text)
            is MarkdownInlineSpan.Bold -> withStyle(
                SpanStyle(
                    fontWeight = FontWeight.Bold,
                    color = palette.ink
                )
            ) {
                append(span.text)
            }
            is MarkdownInlineSpan.Italic -> withStyle(
                SpanStyle(fontStyle = FontStyle.Italic)
            ) {
                append(span.text)
            }
            is MarkdownInlineSpan.Code -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 0.90.em,
                    color = palette.accent,
                    background = palette.tonal
                )
            ) {
                append(" ${span.text} ")
            }
            is MarkdownInlineSpan.Strike -> withStyle(
                SpanStyle(
                    textDecoration = TextDecoration.LineThrough,
                    color = palette.muted
                )
            ) {
                append(span.text)
            }
            is MarkdownInlineSpan.Link -> {
                val safeUrl = span.url.takeIf {
                    it.startsWith("https://", ignoreCase = true) ||
                        it.startsWith("http://", ignoreCase = true)
                }
                val linkStyle = SpanStyle(
                    color = palette.accent,
                    fontWeight = if (isHeading) FontWeight.Bold else FontWeight.SemiBold,
                    textDecoration = TextDecoration.Underline
                )
                if (safeUrl != null) {
                    withLink(
                        LinkAnnotation.Url(
                            url = safeUrl,
                            styles = TextLinkStyles(style = linkStyle)
                        )
                    ) {
                        append(span.label)
                    }
                } else {
                    withStyle(linkStyle) {
                        append(span.label)
                    }
                }
            }
        }
    }
}
