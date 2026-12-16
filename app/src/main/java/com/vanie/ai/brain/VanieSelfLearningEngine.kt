package com.vanie.ai.brain

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.python.VaniePythonBridge
import com.vanie.ai.util.VanieResponseFormatter
import java.util.Locale

interface LearningStore {
    fun readStateJson(): String?
    fun writeStateJson(json: String)
}

class SharedPrefsLearningStore(context: Context) : LearningStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("vanie_self_learning", Context.MODE_PRIVATE)

    override fun readStateJson(): String? = prefs.getString("brain_state_v1", null)

    override fun writeStateJson(json: String) {
        prefs.edit().putString("brain_state_v1", json).apply()
    }
}

class InMemoryLearningStore : LearningStore {
    private var snapshot: String? = null
    override fun readStateJson(): String? = snapshot
    override fun writeStateJson(json: String) {
        snapshot = json
    }
}

data class UserPersonalProfile(
    var preferredName: String = "",
    var homeCity: String = "",
    var hinglishWeight: Float = 0.5f,
    var totalInteractions: Int = 0,
    val personalFacts: MutableMap<String, String> = mutableMapOf()
)

data class LearnedFactEntry(
    val normalizedQuery: String,
    val originalQuery: String,
    val answer: String,
    val source: String,
    val learnedAtMs: Long,
    var hits: Int = 1
)

data class LearnedCommandRule(
    val triggerPhrase: String,
    val actionCommand: String,
    val targetName: String? = null,
    val messageBody: String? = null,
    val replyTemplate: String = "",
    var hits: Int = 0
)

data class ApiReliabilityStats(
    val apiId: String,
    var successes: Int = 0,
    var failures: Int = 0,
    var positiveFeedback: Int = 0,
    var negativeFeedback: Int = 0,
    var avgLatencyMs: Long = 0L
) {
    fun score(): Double {
        val total = (successes + failures).coerceAtLeast(1)
        val successRate = (successes + 1.0) / (total + 2.0)
        val fbBias = (positiveFeedback - negativeFeedback * 1.5) * 0.08
        val latencyPenalty = (avgLatencyMs / 10000.0).coerceAtMost(0.35)
        return (successRate + fbBias - latencyPenalty).coerceIn(0.0, 2.0)
    }
}

data class PersistentBrainState(
    val profile: UserPersonalProfile = UserPersonalProfile(),
    val learnedFacts: MutableList<LearnedFactEntry> = mutableListOf(),
    val customRules: MutableList<LearnedCommandRule> = mutableListOf(),
    val apiStats: MutableMap<String, ApiReliabilityStats> = mutableMapOf(),
    val recentQueries: MutableList<String> = mutableListOf()
)

data class MatchedLearnedRule(
    val actionCommand: ActionCommand,
    val targetName: String?,
    val messageBody: String?,
    val replyText: String
)

/**
 * Persistent self-learning, self-improving, and user-personalization backend brain.
 * - Learns user profile attributes (name, home city, Hinglish/English style, facts) automatically.
 * - Learns custom phrase -> command shortcuts ("whenever I say study mode -> DND on").
 * - Distills online/Tooler/AI answers into offline knowledge memory for future offline recall.
 * - Tracks per-API reliability, latency, and user 👍/👎 feedback to self-optimize API selection.
 */
class VanieSelfLearningEngine(private val store: LearningStore) {

    constructor(context: Context) : this(SharedPrefsLearningStore(context))

    private val gson = Gson()
    private val lock = Any()
    private var state: PersistentBrainState = loadState()

    private fun loadState(): PersistentBrainState {
        val raw = store.readStateJson() ?: return PersistentBrainState()
        return try {
            gson.fromJson(raw, PersistentBrainState::class.java) ?: PersistentBrainState()
        } catch (_: Exception) {
            PersistentBrainState()
        }
    }

    private fun persistLocked() {
        store.writeStateJson(gson.toJson(state))
    }

    fun getPersonalContextPrompt(): String = synchronized(lock) {
        val p = state.profile
        val parts = mutableListOf<String>()
        if (p.preferredName.isNotBlank()) parts.add("User Name: ${p.preferredName}")
        if (p.homeCity.isNotBlank()) parts.add("User Home City: ${p.homeCity}")
        parts.add(
            if (p.hinglishWeight >= 0.55f) "Preferred Style: Natural friendly Hinglish (mix of Hindi & English)"
            else "Preferred Style: Crisp clear English"
        )
        if (p.personalFacts.isNotEmpty()) {
            val factSummary = p.personalFacts.entries.take(6).joinToString("; ") { "${it.key}=${it.value}" }
            parts.add("Known User Facts: $factSummary")
        }
        parts.joinToString(" | ")
    }

    fun getPreferredCity(): String? = synchronized(lock) {
        state.profile.homeCity.takeIf { it.isNotBlank() }
    }

    fun getProfileSnapshot(): UserPersonalProfile = synchronized(lock) {
        state.profile.copy(personalFacts = state.profile.personalFacts.toMutableMap())
    }

    fun updateUserProfile(
        name: String,
        city: String,
        bio: String,
        age: Int? = null,
        email: String? = null
    ) = synchronized(lock) {
        state.profile.preferredName = name.trim()
        state.profile.homeCity = city.trim()
        val cleanBio = bio.trim()
        if (cleanBio.isNotEmpty()) {
            state.profile.personalFacts["bio"] = cleanBio
        } else {
            state.profile.personalFacts.remove("bio")
        }
        if (age != null && age in 1..130) {
            state.profile.personalFacts["age"] = age.toString()
        } else {
            state.profile.personalFacts.remove("age")
        }
        val cleanEmail = email?.trim().orEmpty()
        if (cleanEmail.isNotEmpty()) {
            state.profile.personalFacts["google_email"] = cleanEmail
        } else if (email != null) {
            state.profile.personalFacts.remove("google_email")
        }
        persistLocked()
    }

    fun prefersHinglish(): Boolean = synchronized(lock) {
        state.profile.hinglishWeight >= 0.55f
    }

    /**
     * Passive learning on every incoming query: adapts language style and captures identity/location cues.
     */
    fun observeUserMessage(rawQuery: String) {
        val clean = rawQuery.trim()
        if (clean.isBlank()) return

        synchronized(lock) {
            state.profile.totalInteractions++
            val hinglishSignals = listOf("hai", "ka", "ki", "ko", "kya", "mera", "meri", "karo", "batao", "chalu", "band", "kholo", "yaad", "bhai", "ji", "kr", "tum")
            val words = clean.lowercase(Locale.US).split(Regex("\\s+"))
            val hits = words.count { it in hinglishSignals }
            val sampleWeight = if (hits > 0) 0.85f else 0.25f
            state.profile.hinglishWeight = ((state.profile.hinglishWeight * 0.82f) + (sampleWeight * 0.18f)).coerceIn(0.1f, 0.95f)

            // Passive name capture: "my name is Ayush", "mera naam Ayush hai", "I am Ayush"
            val nonNameWords = setOf(
                "fine", "good", "sad", "happy", "bored", "tired", "busy", "okay", "ok", "well",
                "here", "there", "back", "sorry", "asking", "looking", "trying", "going", "from",
                "not", "very", "really", "feeling", "doing", "working", "studying", "hungry",
                "thirsty", "sleepy", "angry", "confused", "right", "wrong", "sure", "ready",
                "done", "free", "single", "indian", "theek", "thik", "badhiya", "mast", "kaun", "kon"
            )
            val explicitNameMatch = Regex("(?i)(?:my name is|mera naam)\\s+([A-Za-z]{2,20})(?:\\s+hai)?\\b").find(clean)
            val introNameMatch = Regex("(?i)^(?:hi|hello|hey)?[,!\\s]*(?:i am|i'm)\\s+([A-Z][a-z]{1,19})\\s*$").find(clean)
            (explicitNameMatch ?: introNameMatch)?.let { m ->
                val candidate = m.groupValues[1].trim()
                if (candidate.lowercase(Locale.US) !in nonNameWords) {
                    state.profile.preferredName = candidate.replaceFirstChar { it.uppercase() }
                }
            }

            // Passive home city capture: "I live in Bhopal", "my city is Bhopal", "main Bhopal mein rehta hoon"
            val enCityMatch = Regex("(?i)(?:i live in|my city is|home city is)\\s+([A-Za-z][A-Za-z\\s]{1,22}?)(?:\\s+(?:city|now)|[,.!?]|$)").find(clean)
            val hiCityMatch = Regex("(?i)(?:main|mai)\\s+([A-Za-z][A-Za-z\\s]{1,22}?)\\s+(?:mein|me)\\s+(?:rehta|rehti|rehte|rahta|rahti)\\b").find(clean)
            (enCityMatch ?: hiCityMatch)?.let { m ->
                val city = m.groupValues[1].trim()
                val cityLower = city.lowercase(Locale.US)
                val nonCities = setOf("theek", "thik", "kaun", "kon", "fine", "good", "home", "office", "ghar", "yahan", "wahan", "want", "need")
                if (city.length >= 3 && cityLower !in nonCities && !cityLower.contains("want")) {
                    state.profile.homeCity = city.split(Regex("\\s+")).joinToString(" ") { w ->
                        w.replaceFirstChar { it.uppercase() }
                    }
                }
            }

            state.recentQueries.add(clean)
            while (state.recentQueries.size > 20) state.recentQueries.removeAt(0)
            persistLocked()
        }
    }

    /**
     * Explicit self-teaching parser:
     * - "when I say study mode turn on dnd" / "jab main bolu night mode tab brightness 15 karo"
     * - "remember that office starts at 9:30 AM" / "yaad rakhna mera Wi-Fi password ..."
     */
    fun tryHandleExplicitTeaching(rawQuery: String, resolver: (String) -> ActionCommand): String? {
        val clean = rawQuery.trim()
        // 1. Custom shortcut rule teaching
        val explicitRuleRegex = Regex("(?i)^(?:when i say|whenever i say|if i say|jab main bolu|agar main bolu)\\s+['\"]?(.+?)['\"]?\\s+(?:then|do|run|means|tab|to|karo)\\s+(.+)$")
        val implicitVerbRegex = Regex("(?i)^(?:when i say|whenever i say|if i say|jab main bolu|agar main bolu)\\s+['\"]?(.+?)['\"]?\\s+((?:turn|set|open|launch|enable|disable|activate|switch|call|send|mute|lock|take|start|pause|reset|add)\\b.+)$")
        val ruleMatch = explicitRuleRegex.find(clean) ?: implicitVerbRegex.find(clean)
        if (ruleMatch != null) {
            val trigger = ruleMatch.groupValues[1].trim().lowercase(Locale.US)
            val actionDesc = ruleMatch.groupValues[2].trim()
            val mappedAction = inferActionFromText(actionDesc, resolver)
            val numTarget = Regex("\\d+").find(actionDesc)?.value
            val appTarget = if (mappedAction == ActionCommand.LAUNCH_APP) {
                actionDesc.replace(Regex("(?i)\\b(open|launch|kholo)\\b"), "").trim()
            } else numTarget

            synchronized(lock) {
                state.customRules.removeAll { it.triggerPhrase == trigger }
                state.customRules.add(
                    LearnedCommandRule(
                        triggerPhrase = trigger,
                        actionCommand = mappedAction.name,
                        targetName = appTarget,
                        messageBody = if (mappedAction == ActionCommand.NONE) actionDesc else null,
                        replyTemplate = if (mappedAction != ActionCommand.NONE) {
                            "Executing learned shortcut '$trigger' (${mappedAction.name})!"
                        } else {
                            actionDesc
                        }
                    )
                )
                persistLocked()
            }
            return "Shortcut saved. Whenever you say \"$trigger\", I will run \"$actionDesc\" (${mappedAction.name})."
        }

        // 2. Fact teaching ("remember ...", "yaad rakhna ...")
        val factMatch = Regex("(?i)^(?:remember(?:\\s+that)?|yaad rakhna(?:\\s+ki)?|note that|learn this)\\s+(.+)$").find(clean)
        if (factMatch != null) {
            val fact = factMatch.groupValues[1].trim()
            if (fact.isNotBlank()) {
                synchronized(lock) {
                    val key = "fact_${state.profile.personalFacts.size + 1}"
                    val kvMatch = Regex("(?i)^(?:my|mera|meri)\\s+([a-z0-9\\s]{2,24}?)\\s+(?:is|hai)\\s+(.+)$").find(fact)
                    if (kvMatch != null) {
                        val attrKey = kvMatch.groupValues[1].trim().lowercase(Locale.US)
                        val attrVal = kvMatch.groupValues[2].trim()
                        state.profile.personalFacts[attrKey] = attrVal
                        if (attrKey == "name" || attrKey == "naam") state.profile.preferredName = attrVal
                        if (attrKey == "city" || attrKey == "home" || attrKey == "shehar") state.profile.homeCity = attrVal
                    } else {
                        state.profile.personalFacts[key] = fact
                    }
                    learnFactLocked(
                        query = fact,
                        answer = "Aapne mujhe bataya tha: $fact",
                        source = "learned_memory"
                    )
                    persistLocked()
                }
                return "Saved to memory. I'll remember that."
            }
        }

        return null
    }

    fun matchCustomLearnedRule(rawQuery: String): MatchedLearnedRule? = synchronized(lock) {
        val clean = normalizeTokens(rawQuery)
        if (clean.isBlank()) return@synchronized null

        val match = state.customRules.firstOrNull { rule ->
            val trig = normalizeTokens(rule.triggerPhrase)
            clean == trig || clean.contains(trig)
        } ?: return@synchronized null

        match.hits++
        persistLocked()
        val cmd = VaniePythonBridge.resolveExactActionTag(match.actionCommand)
        MatchedLearnedRule(
            actionCommand = cmd,
            targetName = match.targetName,
            messageBody = match.messageBody,
            replyText = match.replyTemplate.ifBlank { "Executed learned command." }
        )
    }

    fun learnSuccessfulAnswer(query: String, answer: String, source: String) {
        val cleanQ = normalizeTokens(query)
        val trimmedAns = VanieResponseFormatter.sanitizeResponse(answer)
        if (cleanQ.length < 4 || trimmedAns.length < 6) return
        // Skip caching ephemeral/live-telemetry answers or disambiguation pages
        if (source in setOf(
                "speed_api",
                "weather_api",
                "news_api",
                "crypto_api",
                "currency_api",
                "time_api",
                "iss_api",
                "web_search_live"
            )
        ) return
        if (trimmedAns.contains("may refer to:", ignoreCase = true)) return

        synchronized(lock) {
            learnFactLocked(query, trimmedAns, source)
            persistLocked()
        }
    }

    private fun learnFactLocked(query: String, answer: String, source: String) {
        val norm = normalizeTokens(query)
        if (norm.isBlank()) return
        val existing = state.learnedFacts.firstOrNull { it.normalizedQuery == norm }
        if (existing != null) {
            state.learnedFacts.remove(existing)
        }
        state.learnedFacts.add(
            LearnedFactEntry(
                normalizedQuery = norm,
                originalQuery = query.trim(),
                answer = answer.take(900),
                source = source,
                learnedAtMs = System.currentTimeMillis(),
                hits = (existing?.hits ?: 0) + 1
            )
        )
        while (state.learnedFacts.size > 150) {
            state.learnedFacts.removeAt(0)
        }
    }

    fun recallLearnedAnswer(query: String): LearnedFactEntry? = synchronized(lock) {
        val queryTokens = tokenizeSet(query)
        if (queryTokens.isEmpty()) return@synchronized null

        // Check personal facts first (e.g., "what is my name", "mera wifi password kya hai")
        val lower = query.lowercase(Locale.US)
        for ((k, v) in state.profile.personalFacts) {
            if (lower.contains(k) && (lower.contains("my") || lower.contains("mera") || lower.contains("meri") || lower.contains("what") || lower.contains("kya"))) {
                return@synchronized LearnedFactEntry(
                    normalizedQuery = k,
                    originalQuery = query,
                    answer = "Your **$k** is **$v** (from saved memory).",
                    source = "learned_memory",
                    learnedAtMs = System.currentTimeMillis(),
                    hits = 1
                )
            }
        }
        if ((lower.contains("my name") || lower.contains("mera naam")) && state.profile.preferredName.isNotBlank()) {
            return@synchronized LearnedFactEntry(
                normalizedQuery = "name",
                originalQuery = query,
                answer = "Your name is **${state.profile.preferredName}**.",
                source = "learned_memory",
                learnedAtMs = System.currentTimeMillis(),
                hits = 1
            )
        }

        // Exact or Jaccard token similarity across learned facts
        var best: LearnedFactEntry? = null
        var bestSim = 0.0
        val cleanNorm = normalizeTokens(query)
        for (entry in state.learnedFacts) {
            if (entry.normalizedQuery == cleanNorm) {
                entry.hits++
                persistLocked()
                return@synchronized entry
            }
            val entryTokens = tokenizeSet(entry.normalizedQuery)
            val intersection = queryTokens.intersect(entryTokens).size
            val union = queryTokens.union(entryTokens).size.coerceAtLeast(1)
            val sim = intersection.toDouble() / union.toDouble()
            if (sim > bestSim && sim >= 0.62) {
                bestSim = sim
                best = entry
            }
        }
        if (best != null) {
            best.hits++
            persistLocked()
        }
        best
    }

    fun recordApiOutcome(apiId: String, success: Boolean, latencyMs: Long) {
        synchronized(lock) {
            val stats = state.apiStats.getOrPut(apiId) { ApiReliabilityStats(apiId) }
            if (success) stats.successes++ else stats.failures++
            if (latencyMs > 0) {
                val n = (stats.successes + stats.failures).coerceAtLeast(1)
                stats.avgLatencyMs = ((stats.avgLatencyMs * (n - 1)) + latencyMs) / n
            }
            persistLocked()
        }
    }

    fun recordUserFeedback(apiOrSourceId: String, positive: Boolean, userQuery: String? = null) {
        synchronized(lock) {
            val key = apiOrSourceId.ifBlank { "general" }
            val stats = state.apiStats.getOrPut(key) { ApiReliabilityStats(key) }
            if (positive) stats.positiveFeedback++ else stats.negativeFeedback++

            // Demote bad cached answer on negative feedback so VANIE doesn't repeat a disliked cached reply
            if (!positive && !userQuery.isNullOrBlank()) {
                val norm = normalizeTokens(userQuery)
                state.learnedFacts.removeAll { it.normalizedQuery == norm }
            }
            persistLocked()
        }
    }

    fun rankCandidatesBySelfScore(apiIds: List<String>): List<String> = synchronized(lock) {
        apiIds.sortedByDescending { id -> state.apiStats[id]?.score() ?: 1.0 }
    }

    fun personalizeReply(baseReply: String, sourceTag: String, personalizeEnabled: Boolean): String {
        if (!personalizeEnabled) return baseReply
        val p = synchronized(lock) { state.profile.copy() }
        // Light, non-intrusive personalization on greeting or learned milestones without corrupting structured data
        if (p.preferredName.isNotBlank() && sourceTag == "learned_memory" && !baseReply.contains(p.preferredName)) {
            return "${p.preferredName} ji, $baseReply"
        }
        return baseReply
    }

    fun getBrainStatusSummaryText(): String = synchronized(lock) {
        val p = state.profile
        val topApis = state.apiStats.values
            .sortedByDescending { it.score() }
            .take(5)
            .joinToString("\n") { s ->
                "• `${s.apiId}`: ${s.successes} ok / ${s.failures} err (${s.avgLatencyMs}ms, +${s.positiveFeedback}/-${s.negativeFeedback})"
            }
        buildString {
            append("**VANIE Self-Learning Brain Status:**\n")
            append("• Interactions: ${p.totalInteractions} | Language Style: ${if (p.hinglishWeight >= 0.55f) "Hinglish" else "English"}\n")
            if (p.preferredName.isNotBlank()) append("• User: **${p.preferredName}**\n")
            if (p.homeCity.isNotBlank()) append("• Home City: **${p.homeCity}**\n")
            append("• Learned Facts: ${state.learnedFacts.size} | Custom Rules: ${state.customRules.size} | Personal Attrs: ${p.personalFacts.size}")
            if (topApis.isNotBlank()) {
                append("\n\n**Auto-Ranked API Telemetry:**\n$topApis")
            }
        }
    }

    fun getBrainStatusJson(): String = synchronized(lock) {
        val payload = mapOf(
            "preferredName" to state.profile.preferredName,
            "homeCity" to state.profile.homeCity,
            "style" to if (state.profile.hinglishWeight >= 0.55f) "Hinglish" else "English",
            "totalInteractions" to state.profile.totalInteractions,
            "learnedFactsCount" to state.learnedFacts.size,
            "customRulesCount" to state.customRules.size,
            "personalFacts" to state.profile.personalFacts,
            "customRules" to state.customRules.takeLast(8).map {
                mapOf("trigger" to it.triggerPhrase, "action" to it.actionCommand, "hits" to it.hits)
            },
            "recentFacts" to state.learnedFacts.takeLast(6).map {
                mapOf("query" to it.originalQuery, "source" to it.source, "hits" to it.hits)
            },
            "apiStats" to state.apiStats.values.sortedByDescending { it.score() }.map {
                mapOf(
                    "apiId" to it.apiId,
                    "successes" to it.successes,
                    "failures" to it.failures,
                    "positive" to it.positiveFeedback,
                    "negative" to it.negativeFeedback,
                    "avgLatencyMs" to it.avgLatencyMs,
                    "score" to String.format(Locale.US, "%.2f", it.score())
                )
            }
        )
        gson.toJson(payload)
    }

    fun resetMemory(): String = synchronized(lock) {
        state = PersistentBrainState()
        persistLocked()
        "VANIE self-learning memory, learned facts, and API scores have been reset."
    }

    private fun inferActionFromText(actionDesc: String, resolver: (String) -> ActionCommand): ActionCommand {
        val lower = actionDesc.lowercase(Locale.US)
        val isOff = Regex("\\b(off|disable|band)\\b").containsMatchIn(lower)
        return when {
            lower.contains("torch") || lower.contains("flashlight") ->
                if (isOff) ActionCommand.TORCH_OFF else ActionCommand.TORCH_ON
            lower.contains("dnd") || lower.contains("do not disturb") ->
                if (isOff) ActionCommand.DND_OFF else ActionCommand.DND_ON
            lower.contains("silent") -> ActionCommand.MODE_SILENT
            lower.contains("vibrate") -> ActionCommand.MODE_VIBRATE
            lower.contains("ring") -> ActionCommand.MODE_RING
            lower.contains("brightness") -> ActionCommand.BRIGHTNESS
            lower.contains("volume up") -> ActionCommand.VOLUME_UP
            lower.contains("volume down") -> ActionCommand.VOLUME_DOWN
            lower.contains("focus mode") -> ActionCommand.DEVICE_MODE_FOCUS
            lower.contains("sleep mode") || lower.contains("night mode") -> ActionCommand.DEVICE_MODE_SLEEP
            lower.contains("driving mode") -> ActionCommand.DEVICE_MODE_DRIVING
            lower.contains("meeting mode") -> ActionCommand.DEVICE_MODE_MEETING
            lower.contains("mute call") -> ActionCommand.MUTE_CALL
            lower.contains("unmute call") -> ActionCommand.UNMUTE_CALL
            lower.contains("background voice") || lower.contains("bg voice") ->
                if (isOff) ActionCommand.BG_VOICE_OFF else ActionCommand.BG_VOICE_ON
            lower.contains("mute") -> ActionCommand.VOLUME_MUTE
            lower.contains("volume") -> ActionCommand.SET_VOLUME
            lower.contains("wifi") ->
                if (isOff) ActionCommand.WIFI_OFF else ActionCommand.WIFI_ON
            lower.contains("bluetooth") ->
                if (isOff) ActionCommand.BLUETOOTH_OFF else ActionCommand.BLUETOOTH_ON
            lower.contains("screenshot") -> ActionCommand.TAKE_SCREENSHOT
            lower.contains("lock") -> ActionCommand.LOCK_SCREEN
            lower.contains("open ") || lower.contains("launch ") -> ActionCommand.LAUNCH_APP
            else -> resolver(actionDesc)
        }
    }

    companion object {
        private val stopWords = setOf(
            "what", "is", "the", "a", "an", "of", "in", "on", "to", "for", "and",
            "kya", "hai", "ka", "ki", "ke", "mein", "me", "ko", "se", "how", "who", "tell", "batao"
        )

        fun normalizeTokens(text: String): String {
            return text.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() && it !in stopWords }
                .joinToString(" ")
                .trim()
        }

        fun tokenizeSet(text: String): Set<String> {
            return normalizeTokens(text).split(" ").filter { it.length >= 2 }.toSet()
        }
    }
}
