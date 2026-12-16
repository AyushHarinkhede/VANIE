package com.vanie.ai.util

import java.util.Locale

/**
 * Pure JVM helper for real-time voice RMS normalization, natural pause punctuation
 * (comma / full-stop insertion on pauses), and spoken punctuation normalization.
 */
object VanieVoiceTranscriptProcessor {

    private val QUESTION_STARTERS = setOf(
        "what", "whats", "what's",
        "who", "whos", "who's",
        "where", "wheres", "where's",
        "when", "why", "how", "which", "whose", "whom",
        "is", "are", "am", "was", "were",
        "can", "could", "will", "would", "should", "shall",
        "do", "does", "did", "have", "has", "had",
        "kya", "kaun", "kab", "kahan", "kaha", "kaise", "kyun", "kyu"
    )

    private val QUESTION_TAILS = setOf(
        "kya", "right", "hai na"
    )

    private val SPOKEN_PUNCTUATION_RULES = listOf(
        Regex("""\bquestion mark\b""", RegexOption.IGNORE_CASE) to "?",
        Regex("""\bexclamation (mark|point)\b""", RegexOption.IGNORE_CASE) to "!",
        Regex("""\bfull stop\b""", RegexOption.IGNORE_CASE) to ".",
        Regex("""\bperiod\b""", RegexOption.IGNORE_CASE) to ".",
        Regex("""\bcomma\b""", RegexOption.IGNORE_CASE) to ","
    )

    /**
     * Converts Android SpeechRecognizer's raw [rmsdB] reading (typically -2..12 dB)
     * into a normalized amplitude in `[0.06f, 1.0f]` and a user-friendly Sound dB readout (`0..92`).
     */
    fun normalizeRmsDb(rmsdB: Float): Pair<Float, Int> {
        if (!rmsdB.isFinite()) return 0.06f to 0
        val clamped = rmsdB.coerceIn(-2f, 12f)
        val norm = ((clamped + 2f) / 12f).coerceIn(0.06f, 1.0f)
        val displayDb = ((clamped + 2f) * 6.5f).toInt().coerceIn(0, 92)
        return norm to displayDb
    }

    /**
     * Exponentially smooths the animated waveform amplitude so bars react crisply on
     * voice onset and decay organically between syllables.
     */
    fun smoothLevel(current: Float, target: Float): Float {
        val t = target.coerceIn(0.05f, 1.0f)
        val factor = if (t > current) 0.56f else 0.24f
        return (current + (t - current) * factor).coerceIn(0.05f, 1.0f)
    }

    /**
     * Merges streaming partial speech results while respecting natural speaking pauses:
     * - Medium pauses (>= 850 ms) insert a comma if new words follow.
     * - Longer pauses (>= 1750 ms) close the prior clause with a full stop before the next phrase.
     * - Rapid self-corrections (< 850 ms) replace cleanly without duplicating words.
     */
    fun mergePauseAwarePartial(
        accumulated: String,
        nextPartial: String,
        pauseGapMs: Long
    ): String {
        val next = collapseSpaces(nextPartial)
        if (next.isEmpty()) return collapseSpaces(accumulated)

        val prev = collapseSpaces(accumulated)
        if (prev.isEmpty()) return next

        val prevStripped = prev.trimEnd(',', '.', '?', '!', ' ')
        val prevHadBoundary = prev.lastOrNull() in setOf(',', '.', '?', '!')

        if (next.lowercase(Locale.ROOT).startsWith(prevStripped.lowercase(Locale.ROOT))) {
            val tail = next.substring(prevStripped.length).trimStart()
            if (tail.isEmpty()) {
                return prev
            }
            if (prevHadBoundary) {
                val boundary = prev.last()
                val formattedTail = if (boundary in setOf('.', '?', '!')) capitalizeFirst(tail) else tail
                return "$prevStripped$boundary $formattedTail"
            }
            return when {
                pauseGapMs >= 1750L -> "$prevStripped. ${capitalizeFirst(tail)}"
                pauseGapMs >= 850L -> "$prevStripped, $tail"
                else -> next
            }
        }

        // Rapid self-correction within the same clause (e.g. "i am" -> "I'm")
        if (pauseGapMs < 850L || sharesOpeningWord(prevStripped, next)) {
            return next
        }

        // Recognizer started a new clause after an appreciable pause
        val boundary = when {
            prev.lastOrNull() in setOf('.', '?', '!', ',') -> ""
            pauseGapMs >= 1750L -> "."
            else -> ","
        }
        val formattedNext = if (boundary == "." || prev.lastOrNull() in setOf('.', '?', '!')) {
            capitalizeFirst(next)
        } else {
            next
        }
        return "$prev$boundary $formattedNext"
    }

    /**
     * Applies spoken punctuation keywords ("comma", "full stop", "period", "question mark"),
     * fixes punctuation spacing & sentence capitalization, and ensures an accurate terminal
     * `.` or `?`.
     */
    fun finalizeSpokenSentence(rawText: String): String {
        var text = collapseSpaces(rawText)
        if (text.isEmpty()) return ""

        for ((pattern, symbol) in SPOKEN_PUNCTUATION_RULES) {
            text = pattern.replace(text, symbol)
        }

        // Remove spaces before punctuation, enforce single space after internal punctuation
        text = text
            .replace(Regex("""\s+([,.?!])"""), "$1")
            .replace(Regex("""([,.?!])([^\s,.?!])"""), "$1 $2")
            .let(::collapseSpaces)
            .trimEnd(',', ' ')

        if (text.isEmpty()) return ""

        text = capitalizeSentenceBoundaries(text)

        val lastChar = text.last()
        if (lastChar == '.' || lastChar == '?' || lastChar == '!') {
            return text
        }

        return if (looksLikeQuestion(text)) "$text?" else "$text."
    }

    private fun looksLikeQuestion(text: String): Boolean {
        val lastClause = text.substringAfterLast('.')
            .substringAfterLast('!')
            .trim()
            .lowercase(Locale.ROOT)
        if (lastClause.isEmpty()) return false

        val firstWord = lastClause.substringBefore(' ').trim(',', ' ')
        if (firstWord in QUESTION_STARTERS) return true
        return QUESTION_TAILS.any { lastClause.endsWith(it) }
    }

    private fun sharesOpeningWord(a: String, b: String): Boolean {
        val w1 = a.lowercase(Locale.ROOT).substringBefore(' ').trim('\'', '"')
        val w2 = b.lowercase(Locale.ROOT).substringBefore(' ').trim('\'', '"')
        return w1.length >= 3 && w2.startsWith(w1.take(3))
    }

    private fun capitalizeFirst(s: String): String {
        val chars = s.toCharArray()
        for (i in chars.indices) {
            if (chars[i].isLetter()) {
                chars[i] = chars[i].uppercaseChar()
                break
            }
        }
        return String(chars)
    }

    private fun capitalizeSentenceBoundaries(input: String): String {
        val sb = StringBuilder(input.length)
        var capitalizeNext = true
        for (ch in input) {
            if (capitalizeNext && ch.isLetter()) {
                sb.append(ch.uppercaseChar())
                capitalizeNext = false
            } else {
                sb.append(ch)
                if (ch == '.' || ch == '?' || ch == '!') {
                    capitalizeNext = true
                } else if (!ch.isWhitespace()) {
                    capitalizeNext = false
                }
            }
        }
        return sb.toString()
    }

    private fun collapseSpaces(text: String): String =
        text.trim().replace(Regex("""\s+"""), " ")
}
