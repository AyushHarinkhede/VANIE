package com.vanie.ai.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp

data class RichTextSegment(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val code: Boolean = false,
    val isHeading: Boolean = false
)

/**
 * Normalizes VANIE chat responses for mature tone, zero symbol noise,
 * and proper Bold / Italic / Underline rich-text rendering in Compose.
 */
object VanieResponseFormatter {

    // Emoji ranges without touching degree sign (°), currency symbols, math operators, bullets, or Indic scripts
    private val bmpEmojiRegex = Regex(
        "[\\u231A-\\u231B\\u23E9-\\u23FA\\u25AA-\\u25FE\\u2600-\\u27BF\\u2934-\\u2935\\u2B05-\\u2B55\\u3030\\u303D\\u3297\\u3299\\uFE0E\\uFE0F\\u200D]"
    )

    private fun stripEmojis(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isSupplementaryEmoji = cp in 0x1F000..0x1FAFF || cp in 0xE0000..0xE007F
            if (!isSupplementaryEmoji) {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }
        return bmpEmojiRegex.replace(sb.toString(), "")
    }

    private val decorativeDividerLineRegex = Regex(
        "(?m)^[ \\t]*(?:[-_=*~•\\u2500-\\u257F]{3,}|(?:\\*\\*|__)[_\\-=*~.\\s]{2,}(?:\\*\\*|__))[ \\t]*$"
    )

    private val inlineSymbolNoiseRegex = Regex(
        "(?:\\*\\*|__)[_\\-=*~.\\s]{2,}(?:\\*\\*|__)|[_]{3,}|[-]{3,}|[=]{3,}"
    )

    private val emptyBoldRegex = Regex("\\*\\*[ \\t]*\\*\\*")
    private val emptyUnderlineRegex = Regex("__[ \\t]*__")
    private val spacedBoldRegex = Regex("\\*\\*[ \\t]*([^\\n*]+?)[ \\t]*\\*\\*")
    private val spacedUnderlineRegex = Regex("(?<![A-Za-z0-9])__[ \\t]*([^\\n_]+?)[ \\t]*__(?![A-Za-z0-9])")

    fun sanitizeResponse(raw: String): String {
        if (raw.isBlank()) return ""

        var cleaned = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        // Convert common HTML tags returned by web/LLM APIs into markdown equivalents
        cleaned = cleaned
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p\\s*>"), "\n")
            .replace(Regex("(?i)<p[^>]*>"), "")
            .replace(Regex("(?i)<(b|strong)>(.*?)</\\1>"), "**$2**")
            .replace(Regex("(?i)<(i|em)>(.*?)</\\1>"), "*$2*")
            .replace(Regex("(?i)<(u|ins)>(.*?)</\\1>"), "__$2__")
            .replace(Regex("(?i)<(s|del|strike)>(.*?)</\\1>"), "~~$2~~")
            // Convert raw Markdown links [Title](https://...) to clean readable Title
            .replace(Regex("\\[([^\\]\\n]{1,120})]\\(https?://[^)\\s]+\\)"), "$1")

        // Strip emojis for a mature, calm presentation
        cleaned = stripEmojis(cleaned)

        // Remove horizontal rules and stray decorative symbols like **_____** or ----
        cleaned = decorativeDividerLineRegex.replace(cleaned, "")
        cleaned = inlineSymbolNoiseRegex.replace(cleaned, "")
        cleaned = emptyBoldRegex.replace(cleaned, "")
        cleaned = emptyUnderlineRegex.replace(cleaned, "")

        // Fix spaced markers like "**   word   **" -> "**word**"
        cleaned = spacedBoldRegex.replace(cleaned) { match ->
            val inner = match.groupValues[1].trim()
            if (inner.isEmpty() || inner.all { it == '_' || it == '-' || it == '*' }) "" else "**$inner**"
        }
        cleaned = spacedUnderlineRegex.replace(cleaned) { match ->
            val inner = match.groupValues[1].trim()
            if (inner.isEmpty() || inner.all { it == '_' || it == '-' || it == '*' }) "" else "__${inner}__"
        }

        // Process line-by-line to normalize spacing and strip unpaired dangling ** or __ markers
        val lines = cleaned.lines().map { rawLine ->
            var line = rawLine.replace(Regex("[ \\t]{2,}"), " ").trim()
            line = stripUnbalancedPairMarker(line, "**")
            line = stripUnbalancedPairMarker(line, "__")
            line
        }

        return lines
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun stripUnbalancedPairMarker(line: String, marker: String): String {
        var count = 0
        var idx = 0
        while (true) {
            val found = line.indexOf(marker, idx)
            if (found == -1) break
            count++
            idx = found + marker.length
        }
        if (count % 2 == 1) {
            val lastIdx = line.lastIndexOf(marker)
            if (lastIdx != -1) {
                return (line.substring(0, lastIdx) + line.substring(lastIdx + marker.length)).trim()
            }
        }
        return line
    }

    fun stripFormattingForCopy(raw: String): String {
        val segments = parseRichSegments(raw)
        return segments.joinToString("") { it.text }.trim()
    }

    fun parseRichSegments(rawText: String): List<RichTextSegment> {
        val sanitized = sanitizeResponse(rawText)
        if (sanitized.isEmpty()) return emptyList()

        val result = mutableListOf<RichTextSegment>()
        val lines = sanitized.lines()

        lines.forEachIndexed { lineIndex, rawLine ->
            if (lineIndex > 0) {
                result.add(RichTextSegment("\n"))
            }

            val headingMatch = Regex("^#{1,4}\\s+(.+)$").find(rawLine)
            if (headingMatch != null) {
                val headingBody = headingMatch.groupValues[1].trim()
                val parsed = parseInlineTokens(headingBody)
                parsed.forEach { seg ->
                    result.add(seg.copy(bold = true, isHeading = true))
                }
                return@forEachIndexed
            }

            val bulletMatch = Regex("^[-*+]\\s+(.+)$").find(rawLine)
            if (bulletMatch != null) {
                result.add(RichTextSegment("• "))
                result.addAll(parseInlineTokens(bulletMatch.groupValues[1].trim()))
                return@forEachIndexed
            }

            result.addAll(parseInlineTokens(rawLine))
        }

        return result
    }

    private fun parseInlineTokens(
        text: String,
        inheritBold: Boolean = false,
        inheritItalic: Boolean = false,
        inheritUnderline: Boolean = false,
        inheritStrike: Boolean = false
    ): List<RichTextSegment> {
        if (text.isEmpty()) return emptyList()

        val segments = mutableListOf<RichTextSegment>()
        val plainBuffer = StringBuilder()
        var i = 0

        fun flushPlain() {
            if (plainBuffer.isNotEmpty()) {
                segments.add(
                    RichTextSegment(
                        text = plainBuffer.toString(),
                        bold = inheritBold,
                        italic = inheritItalic,
                        underline = inheritUnderline,
                        strikethrough = inheritStrike
                    )
                )
                plainBuffer.clear()
            }
        }

        while (i < text.length) {
            // 1. Inline code: `code`
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flushPlain()
                    segments.add(
                        RichTextSegment(
                            text = text.substring(i + 1, end),
                            bold = inheritBold,
                            italic = inheritItalic,
                            underline = inheritUnderline,
                            strikethrough = inheritStrike,
                            code = true
                        )
                    )
                    i = end + 1
                    continue
                }
            }

            // 2. Bold + Italic: ***text***
            if (text.startsWith("***", i)) {
                val end = findClosingDelimiter(text, "***", i + 3)
                if (end > i + 3) {
                    val inner = text.substring(i + 3, end).trim()
                    if (inner.isNotEmpty()) {
                        flushPlain()
                        segments.addAll(
                            parseInlineTokens(
                                inner,
                                inheritBold = true,
                                inheritItalic = true,
                                inheritUnderline = inheritUnderline,
                                inheritStrike = inheritStrike
                            )
                        )
                    }
                    i = end + 3
                    continue
                }
            }

            // 3. Bold: **text**
            if (text.startsWith("**", i)) {
                val end = findClosingDelimiter(text, "**", i + 2)
                if (end > i + 2) {
                    val inner = text.substring(i + 2, end).trim()
                    if (inner.isNotEmpty()) {
                        flushPlain()
                        segments.addAll(
                            parseInlineTokens(
                                inner,
                                inheritBold = true,
                                inheritItalic = inheritItalic,
                                inheritUnderline = inheritUnderline,
                                inheritStrike = inheritStrike
                            )
                        )
                    }
                    i = end + 2
                    continue
                }
            }

            // 4. Underline: __text__
            if (text.startsWith("__", i)) {
                val end = findClosingDelimiter(text, "__", i + 2)
                if (end > i + 2) {
                    val inner = text.substring(i + 2, end).trim()
                    if (inner.isNotEmpty()) {
                        flushPlain()
                        segments.addAll(
                            parseInlineTokens(
                                inner,
                                inheritBold = inheritBold,
                                inheritItalic = inheritItalic,
                                inheritUnderline = true,
                                inheritStrike = inheritStrike
                            )
                        )
                    }
                    i = end + 2
                    continue
                }
            }

            // 5. Strikethrough: ~~text~~
            if (text.startsWith("~~", i)) {
                val end = findClosingDelimiter(text, "~~", i + 2)
                if (end > i + 2) {
                    val inner = text.substring(i + 2, end).trim()
                    if (inner.isNotEmpty()) {
                        flushPlain()
                        segments.addAll(
                            parseInlineTokens(
                                inner,
                                inheritBold = inheritBold,
                                inheritItalic = inheritItalic,
                                inheritUnderline = inheritUnderline,
                                inheritStrike = true
                            )
                        )
                    }
                    i = end + 2
                    continue
                }
            }

            // 6. Italic with *: *text* (only when not whitespace-padded so "3 * 4 * 5" stays math)
            if (text[i] == '*' && !text.startsWith("**", i)) {
                val end = findSingleStarEnd(text, i + 1)
                if (end > i + 1) {
                    val inner = text.substring(i + 1, end)
                    if (!inner.startsWith(' ') && !inner.endsWith(' ')) {
                        flushPlain()
                        segments.addAll(
                            parseInlineTokens(
                                inner,
                                inheritBold = inheritBold,
                                inheritItalic = true,
                                inheritUnderline = inheritUnderline,
                                inheritStrike = inheritStrike
                            )
                        )
                        i = end + 1
                        continue
                    }
                }
            }

            // 7. Italic with _: _text_ (word-boundary safe so snake_case is preserved)
            if (text[i] == '_' && !text.startsWith("__", i)) {
                val prevOk = i == 0 || !text[i - 1].isLetterOrDigit()
                if (prevOk) {
                    val end = findSingleUnderscoreEnd(text, i + 1)
                    if (end > i + 1) {
                        val inner = text.substring(i + 1, end)
                        if (!inner.startsWith(' ') && !inner.endsWith(' ')) {
                            flushPlain()
                            segments.addAll(
                                parseInlineTokens(
                                    inner,
                                    inheritBold = inheritBold,
                                    inheritItalic = true,
                                    inheritUnderline = inheritUnderline,
                                    inheritStrike = inheritStrike
                                )
                            )
                            i = end + 1
                            continue
                        }
                    }
                }
            }

            plainBuffer.append(text[i])
            i++
        }

        flushPlain()
        return segments
    }

    private fun findClosingDelimiter(text: String, delimiter: String, startIndex: Int): Int {
        var idx = startIndex
        while (idx <= text.length - delimiter.length) {
            if (text.startsWith(delimiter, idx)) {
                return idx
            }
            idx++
        }
        return -1
    }

    private fun findSingleStarEnd(text: String, startIndex: Int): Int {
        var idx = startIndex
        while (idx < text.length) {
            if (text[idx] == '*') {
                val prevIsStar = idx > 0 && text[idx - 1] == '*'
                val nextIsStar = idx + 1 < text.length && text[idx + 1] == '*'
                if (!prevIsStar && !nextIsStar) {
                    return idx
                }
            }
            idx++
        }
        return -1
    }

    private fun findSingleUnderscoreEnd(text: String, startIndex: Int): Int {
        var idx = startIndex
        while (idx < text.length) {
            if (text[idx] == '_') {
                val prevIsUnderscore = idx > 0 && text[idx - 1] == '_'
                val nextIsUnderscore = idx + 1 < text.length && text[idx + 1] == '_'
                val afterOk = idx + 1 >= text.length || !text[idx + 1].isLetterOrDigit()
                if (!prevIsUnderscore && !nextIsUnderscore && afterOk) {
                    return idx
                }
            }
            idx++
        }
        return -1
    }

    fun buildChatAnnotatedString(
        rawText: String,
        headingColor: Color = Color.White,
        codeTextColor: Color = Color(0xFFE9D5FF),
        codeBgColor: Color = Color(0x26FFFFFF)
    ): AnnotatedString {
        val segments = parseRichSegments(rawText)
        return buildAnnotatedString {
            for (seg in segments) {
                val decorations = mutableListOf<TextDecoration>()
                if (seg.underline) decorations.add(TextDecoration.Underline)
                if (seg.strikethrough) decorations.add(TextDecoration.LineThrough)
                val combinedDecoration = when {
                    decorations.isEmpty() -> null
                    decorations.size == 1 -> decorations.first()
                    else -> TextDecoration.combine(decorations)
                }

                val hasStyle = seg.bold || seg.italic || combinedDecoration != null || seg.code || seg.isHeading
                if (hasStyle) {
                    pushStyle(
                        SpanStyle(
                            fontWeight = if (seg.bold) FontWeight.Bold else null,
                            fontStyle = if (seg.italic) FontStyle.Italic else null,
                            textDecoration = combinedDecoration,
                            fontFamily = if (seg.code) FontFamily.Monospace else null,
                            fontSize = if (seg.isHeading) 16.sp else if (seg.code) 13.5.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                            color = when {
                                seg.code -> codeTextColor
                                seg.isHeading -> headingColor
                                else -> Color.Unspecified
                            },
                            background = if (seg.code) codeBgColor else Color.Unspecified
                        )
                    )
                    append(seg.text)
                    pop()
                } else {
                    append(seg.text)
                }
            }
        }
    }
}
