package com.vanie.ai.telephony

import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class ResolvedContact(
    val id: String,
    val name: String,
    val number: String
)

sealed class ContactResolutionResult {
    data class SingleMatch(val contact: ResolvedContact) : ContactResolutionResult()
    data class MultipleMatches(val query: String, val matches: List<ResolvedContact>) : ContactResolutionResult()
    object NoMatch : ContactResolutionResult()
}

data class PendingMessageDraft(
    val contactName: String,
    val number: String,
    val messageText: String,
    val isWhatsApp: Boolean
)

enum class PendingActionKind {
    CALL,
    WHATSAPP_CALL,
    SMS,
    WHATSAPP_MESSAGE
}

enum class PendingStep {
    AWAITING_CONTACT_CHOICE,
    AWAITING_MESSAGE_BODY,
    AWAITING_FINAL_CONFIRM
}

data class PendingTelephonyInteraction(
    val kind: PendingActionKind,
    val step: PendingStep,
    val originalQuery: String,
    val candidates: List<ResolvedContact> = emptyList(),
    val selectedContact: ResolvedContact? = null,
    val messageBody: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class PendingDecision {
    CONFIRM,
    REJECT,
    SELECT_CANDIDATE,
    UNKNOWN
}

/**
 * Shared thread-safe store for active call/message disambiguation and confirmations
 * across foreground chat UI, floating live bubble, background voice service, and local API.
 */
object VaniePendingActionStore {
    private const val EXPIRY_MS = 180_000L

    @Volatile
    private var current: PendingTelephonyInteraction? = null

    fun getActive(): PendingTelephonyInteraction? {
        val snap = current ?: return null
        if (System.currentTimeMillis() - snap.createdAtMs > EXPIRY_MS) {
            current = null
            return null
        }
        return snap
    }

    fun set(interaction: PendingTelephonyInteraction?) {
        current = interaction
    }

    fun clear() {
        current = null
    }

    fun hasActive(): Boolean = getActive() != null
}

/**
 * Pure-Kotlin offline fuzzy & phonetic contact matching algorithm, ordinal choice parser,
 * and confirmation detector for hands-free calls and messages.
 */
object VanieContactMatcher {

    private val honorificNoise = setOf("ji", "sir", "madam", "bhai", "bhaiya", "bro", "dost", "di")

    private val confirmRegex = Regex(
        "^(?:yes|yeah|yep|yup|haan|ha|haa|haanji|ha ji|ok|okay|okk|agree|i agree|" +
            "confirm|confirmed|sure|proceed|do it|go ahead|karo|laga do|lagao|" +
            "call karo|bhej do|send|send it|yes call|yes send|yes please|theek hai|thik hai|bilkul|done)[!.,?\\s]*$",
        RegexOption.IGNORE_CASE
    )

    private val rejectRegex = Regex(
        "^(?:no|nope|nah|nahi|na|naa|disagree|i disagree|cancel|cancel it|abort|" +
            "stop|mat karo|mat bhejo|mat lagao|ruko|dont|don't|chodo|chhodo|jane do|galat)[!.,?\\s]*$",
        RegexOption.IGNORE_CASE
    )

    fun isConfirmPhrase(raw: String): Boolean = confirmRegex.matches(raw.trim())

    fun isRejectPhrase(raw: String): Boolean = rejectRegex.matches(raw.trim())

    fun normalizePhoneKey(number: String): String {
        val digits = number.filter { it.isDigit() }
        return if (digits.length >= 10) digits.takeLast(10) else digits
    }

    fun normalizeNameForMatch(raw: String): String {
        val tokens = raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in honorificNoise }
        return tokens.joinToString(" ")
    }

    fun consonantSkeleton(raw: String): String {
        val clean = normalizeNameForMatch(raw).replace(" ", "")
        if (clean.isEmpty()) return ""
        val simplified = clean
            .replace("ph", "f")
            .replace("gh", "g")
            .replace("kh", "k")
            .replace("sh", "s")
            .replace("aa", "a")
            .replace("ee", "i")
            .replace("oo", "u")
        val sb = StringBuilder()
        var lastCh = '\u0000'
        simplified.forEachIndexed { idx, ch ->
            if (idx == 0 || ch !in "aeiou") {
                if (ch != lastCh) {
                    sb.append(ch)
                    lastCh = ch
                }
            }
        }
        return sb.toString()
    }

    fun similarityScore(queryRaw: String, candidateRaw: String): Double {
        val q = normalizeNameForMatch(queryRaw)
        val c = normalizeNameForMatch(candidateRaw)
        if (q.isBlank() || c.isBlank()) return 0.0
        if (q == c) return 1.0

        val qNoSpace = q.replace(" ", "")
        val cNoSpace = c.replace(" ", "")
        if (qNoSpace == cNoSpace) return 0.98

        val cTokens = c.split(" ").filter { it.isNotBlank() }
        val qTokens = q.split(" ").filter { it.isNotBlank() }

        // Direct token equality (e.g. "rahul" matches "rahul sharma")
        if (cTokens.any { it == qNoSpace } || qTokens.all { qt -> cTokens.any { it == qt } }) {
            val closeness = (q.length.toDouble() / max(q.length, c.length).toDouble()) * 0.04
            return 0.91 + closeness
        }

        // Prefix match
        if (c.startsWith(q) || cTokens.any { it.startsWith(qNoSpace) && qNoSpace.length >= 2 }) {
            val closeness = (q.length.toDouble() / max(q.length, c.length).toDouble()) * 0.04
            return 0.87 + closeness
        }

        // Phonetic skeleton equality (e.g. "Ayush" vs "Aayush", "Vikas" vs "Vikash")
        val qSkel = consonantSkeleton(q)
        val cSkel = consonantSkeleton(c)
        if (qSkel.length >= 3 && (cSkel == qSkel || cTokens.any { consonantSkeleton(it) == qSkel })) {
            return 0.85
        }

        // Substring
        if (qNoSpace.length >= 3 && cNoSpace.contains(qNoSpace)) {
            return 0.80
        }

        // Fuzzy edit distance against whole name and best individual token
        val wholeLev = normalizedLevenshtein(qNoSpace, cNoSpace)
        val tokenLev = cTokens.maxOfOrNull { ct ->
            val lev = normalizedLevenshtein(qNoSpace, ct)
            val skelLev = if (qSkel.length >= 2) normalizedLevenshtein(qSkel, consonantSkeleton(ct)) * 0.95 else 0.0
            max(lev, skelLev)
        } ?: 0.0

        val bestFuzzy = max(wholeLev, tokenLev)
        return if (bestFuzzy >= 0.58) bestFuzzy.coerceAtMost(0.84) else 0.0
    }

    fun rankCandidates(
        query: String,
        allContacts: List<ResolvedContact>,
        maxResults: Int = 5
    ): ContactResolutionResult {
        val normQuery = normalizeNameForMatch(query)
        if (normQuery.isBlank() || allContacts.isEmpty()) return ContactResolutionResult.NoMatch

        // Keep separate entries if phone numbers differ (e.g. same name saved twice with 2 numbers)
        val deduped = allContacts
            .filter { it.name.isNotBlank() && it.number.isNotBlank() }
            .distinctBy { "${it.name.trim().lowercase(Locale.US)}|${normalizePhoneKey(it.number)}" }

        val scored = deduped.mapNotNull { contact ->
            val score = similarityScore(query, contact.name)
            if (score >= 0.60) contact to score else null
        }.sortedWith(compareByDescending<Pair<ResolvedContact, Double>> { it.second }.thenBy { it.first.name.length })

        if (scored.isEmpty()) return ContactResolutionResult.NoMatch

        val exactEquals = scored.filter {
            normalizeNameForMatch(it.first.name) == normQuery
        }
        if (exactEquals.size == 1) {
            return ContactResolutionResult.SingleMatch(exactEquals[0].first)
        }
        if (exactEquals.size > 1) {
            return ContactResolutionResult.MultipleMatches(
                query = query.trim(),
                matches = exactEquals.take(maxResults).map { it.first }
            )
        }

        val topScore = scored[0].second
        val closeMatches = scored.filter { it.second >= 0.72 || it.second >= topScore - 0.12 }
        if (closeMatches.size == 1) {
            return ContactResolutionResult.SingleMatch(closeMatches[0].first)
        }
        return ContactResolutionResult.MultipleMatches(
            query = query.trim(),
            matches = closeMatches.take(maxResults).map { it.first }
        )
    }

    fun parseSpokenCandidateChoice(
        input: String,
        candidates: List<ResolvedContact>
    ): ResolvedContact? {
        if (candidates.isEmpty()) return null
        val lower = input.lowercase(Locale.US).trim().trimEnd('.', '?', '!', ',')
        if (lower.isBlank()) return null

        val digitMatch = Regex("\\b([1-9])\\b").find(lower)
        if (digitMatch != null) {
            val idx = digitMatch.groupValues[1].toInt() - 1
            if (idx in candidates.indices) return candidates[idx]
        }

        val ordinalIdx = when {
            Regex("\\b(first|1st|one|pehla|pahla|first wala|ek)\\b").containsMatchIn(lower) -> 0
            Regex("\\b(second|2nd|two|dusra|doosra|second wala|do)\\b").containsMatchIn(lower) -> 1
            Regex("\\b(third|3rd|three|tisra|teesra|third wala|teen)\\b").containsMatchIn(lower) -> 2
            Regex("\\b(fourth|4th|four|chautha|fourth wala|char)\\b").containsMatchIn(lower) -> 3
            Regex("\\b(fifth|5th|five|panchva|panchwa|fifth wala|paanch)\\b").containsMatchIn(lower) -> 4
            Regex("\\b(last|aakhiri|akhiri)\\b").containsMatchIn(lower) -> candidates.lastIndex
            else -> -1
        }
        if (ordinalIdx in candidates.indices) return candidates[ordinalIdx]

        // Match spoken full name / surname against candidates
        val stripped = lower
            .replace(Regex("^(?:call|dial|message|whatsapp|sms|select|choose|pick)\\s+"), "")
            .trim()
        val best = candidates.mapNotNull { c ->
            val score = max(similarityScore(stripped, c.name), similarityScore(lower, c.name))
            if (score >= 0.72) c to score else null
        }.maxByOrNull { it.second }
        return best?.first
    }

    private fun normalizedLevenshtein(a: String, b: String): Double {
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = i - 1
            dp[0] = i
            for (j in 1..b.length) {
                val cur = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = cur
            }
        }
        return 1.0 - (dp[b.length].toDouble() / maxLen.toDouble())
    }
}
