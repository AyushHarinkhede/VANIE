package com.vanie.ai.nlp

import com.vanie.ai.api.ChatHistoryTurn
import com.vanie.ai.brain.OfflineChatTopic
import com.vanie.ai.brain.VanieOfflineChatEngine
import com.vanie.ai.telephony.PendingStep
import com.vanie.ai.telephony.VanieContactMatcher
import com.vanie.ai.telephony.VaniePendingActionStore
import java.util.Locale

enum class QueryKind {
    EMPTY,
    GREETING,
    ACKNOWLEDGEMENT,
    CONVERSATIONAL,
    PERSONAL_SELF,
    ASSISTANT_IDENTITY,
    FOLLOW_UP,
    DEVICE_OR_UTILITY,
    FACTUAL_QUESTION,
    OPEN_CHAT
}

enum class PersonalSlot {
    NAME,
    CITY,
    AGE,
    PROFILE_SUMMARY
}

enum class KnowledgeIntent {
    NONE,
    WHO_OFFICEHOLDER,
    WHO_FOUNDER,
    CAPITAL_OF,
    DEFINITION_OR_CONCEPT,
    GENERAL_FACT
}

enum class DetectedLanguage {
    ENGLISH,
    HINGLISH
}

data class QueryAnalysis(
    val rawQuery: String,
    val effectiveQuery: String,
    val normalizedQuery: String,
    val queryKind: QueryKind,
    val language: DetectedLanguage,
    val personalSlot: PersonalSlot? = null,
    val isInformationalQuestion: Boolean = false,
    val knowledgeIntent: KnowledgeIntent = KnowledgeIntent.NONE,
    val searchTopic: String = "",
    val targetEntity: String = "",
    val followUpTopic: String? = null,
    val followUpDirective: String? = null,
    val isSearchableKnowledgeQuery: Boolean = false,
    val directSuggestedReply: String? = null
)

/**
 * Semantic query analyzer that prevents intent hijacking, normalizes Hinglish/slang/typos,
 * resolves follow-up pronouns from conversation history, and protects knowledge APIs
 * from casual chat utterances.
 */
object VanieQueryUnderstanding {

    private val hinglishMarkers = setOf(
        "hai", "hain", "ho", "hoon", "hu", "ka", "ki", "ke", "ko", "se", "me", "mein",
        "kya", "kaun", "kon", "kyun", "kyu", "kaise", "kese", "kab", "kahan", "kidhar",
        "kitna", "kitne", "kitni", "batao", "bata", "btao", "karo", "kro", "kr",
        "mera", "meri", "mere", "tum", "aap", "apka", "aapka", "hum", "main", "mai",
        "naam", "shehar", "rajdhani", "pradhanmantri", "rashtrapati", "mukhyamantri",
        "chalu", "band", "kholo", "bhejo", "lagao", "accha", "acha", "theek", "thik",
        "haan", "ha", "nahi", "na", "aur", "uska", "unka", "iska", "baare", "samjhao",
        "matlab", "jaanti", "jante", "sakti", "sakte", "ji", "bhai", "yaar", "dost"
    )

    private val greetingOnlySet = setOf(
        "hi", "hii", "hello", "helo", "hlo", "hlw", "hey", "hy", "hola", "yo",
        "namaste", "namaskar", "pranam", "gm", "gn", "ga", "ge",
        "good morning", "good afternoon", "good evening", "good night",
        "hi vanie", "hello vanie", "hey vanie", "namaste vanie",
        "good morning vanie", "good evening vanie", "good night vanie"
    )

    private val greetingLeadRegex = Regex(
        "(?i)^(?:(?:hi+|hello+|helo+|hlo|hlw|hey+|hy|namaste|namaskar|hola|yo|ok|okay)[,!.:\\s]+(?:vanie|vani)|" +
            "(?:hi+|hello+|helo+|hlo|hlw|hey+|hy|namaste|namaskar|hola|yo|vanie|vani))[,!.:\\s]+(.+)$"
    )

    private val acknowledgementSet = setOf(
        "ok", "okay", "okk", "k", "kk", "hmm", "hmmm", "hm", "accha", "acha",
        "theek", "theek hai", "thik", "thik hai", "thik h", "sahi", "sahi hai",
        "nice", "cool", "great", "awesome", "good", "fine", "mast", "badhiya",
        "haan", "ha", "haa", "yes", "yep", "yup", "nahi", "na", "no", "nope",
        "kuch nahi", "nothing", "never mind", "nevermind", "chodo", "jane do",
        "haha", "hahaha", "lol", "lmao", "hehe", "oh", "ohh", "wow", "ji",
        "alright", "got it", "understood", "samajh gaya", "samajh gayi", "done"
    )

    private val thanksSet = setOf(
        "thanks", "thank you", "thanku", "thank you so much", "thanks a lot",
        "thx", "ty", "shukriya", "dhanyawad", "bohot shukriya", "bahut dhanyawad"
    )

    private val byeSet = setOf(
        "bye", "byee", "goodbye", "good bye", "see you", "cya", "alvida",
        "take care", "talk later", "phir milenge", "fir milenge"
    )

    private val howAreYouRegex = Regex(
        "(?i)^(?:how are you|how r u|hru|how do you do|what's up|whats up|wassup|" +
            "kaise ho|kaise hain|kya haal|kya haal hai|kya hal|kaisa chal raha hai|sab theek|kya kar rahi ho|what are you doing)[?!.]*$"
    )

    private val followUpRegex = Regex(
        "(?i)^(?:tell me more|more details?|more info|explain more|elaborate|continue|go on|" +
            "aur batao|aur btao|detail me(?:in)?(?: batao)?|vistaar se batao|aage batao|" +
            "in short|briefly|summarize|summary|short me(?:in)?(?: batao)?|" +
            "in hindi|hindi me(?:in)?(?: batao)?|in hinglish|hinglish me(?:in)?(?: batao)?|" +
            "in english|english me(?:in)?(?: batao)?|" +
            "example|examples|give example|example do|udaharan|" +
            "why|why\\??|kyun|kyu|kaise|how\\??|uska naam|unka naam|who is he|who is she|their name|iska matlab|explain this|samjhao)[?!.]*$"
    )

    private val liveStatusOrToolMarkers = Regex(
        "(?i)\\b(weather|mausam|mosam|aqi|air quality|pm2\\.?5|pm10|pollution|speed test|net speed|" +
            "mbps|my ip|public ip|ip address|dns|whois|barcode|upc|ean|isbn|radio station|fm station|" +
            "tech news|trending tech|hacker news|tech headlines|latest news|breaking news|today'?s news|" +
            "live news|aaj ki khabar|taza khabar|samachar|crypto price|bitcoin price|btc price|eth price|" +
            "ethereum price|solana price|dogecoin price|public holidays|holidays in|iss location|" +
            "space station|today in history|on this day|aaj ke din|world time|calories in|nutrition of|" +
            "synonyms? of|antonyms? of|rhym(?:e|es|ing)|github repo|npm package|pypi|" +
            "currency|exchange rate|forex|usd|inr|eur|gbp|aed|battery percentage|battery status|kitni battery|" +
            "network info|sim info|unread notification|read notification|read message|kiska call|kon call|kaun call|" +
            "whose call|who is calling|who'?s calling|caller name|kiska phone|kiska message|kon message|" +
            "whose message|who messaged|any new message|storage info|ram info|free space|installed apps|" +
            "read clipboard|clipboard content|what time|what's the time|time kya|" +
            "kitne baje|today'?s date|aaj ki date|aaj ki tarikh|system report|device report|device status|" +
            "automation status|control status|device architecture|system architecture)\\b"
    )

    private val conceptualQuestionRegex = Regex(
        "(?i)^(?:who|who's|whose|why|when|where|explain|define|describe|meaning of|definition of|how does|how do)\\b|" +
            "^what (?:is|are|was|were) (?:a |an |the )?(?!my |today|time|weather|battery|aqi|speed|currency|ip|storage|ram)\\w+|" +
            "\\b(?:kaun hai|kon hai|kya hota hai|kya hoti hai|kyun hota|full form|ka matlab)\\b"
    )

    private val explicitActionCommandRegex = Regex(
        "(?i)^(?:please\\s+)?(?:turn on|turn off|switch on|switch off|enable|disable|toggle|set|open|launch|" +
            "call|dial|whatsapp|sms|text|message|reply|tap|click|press|long press|type|scroll|swipe|pause|resume|skip|navigate|" +
            "play|start|pause|reset|add task|clear tasks|show tasks|take screenshot|lock|go back|go home|" +
            "pick|pickup|answer|cut|disconnect|reject|mute|unmute|silence|dismiss|clear notification|" +
            "search inside|search in app|in app search|search for|search|select|choose|submit|hit enter|press enter|clear text|clear input|" +
            "activate|focus mode|sleep mode|driving mode|meeting mode|split screen|copy|search web|" +
            "check update|check for update|update vanie|update app|install update|download update)\\b"
    )

    private val informationalQuestionStartRegex = Regex(
        "(?i)^(?:who|who's|whos|whose|what|what's|whats|why|how|when|where|which|" +
            "explain|define|describe|tell me about|give me info|difference between|compare|" +
            "meaning of|definition of|history of|full form of|list of)\\b"
    )

    private val informationalHinglishQuestionRegex = Regex(
        "(?i)\\b(kaun hai|kon hai|kaun the|kya hai|kya hota hai|kya hoti hai|kyun hota|kyu hota|" +
            "kaise hota|kaise kaam|kab hua|kab bana|kahan hai|kahan sthit|ke baare mein|ke bare me|" +
            "ka full form|ka matlab|ki rajdhani|ka pm|ke pm|ka pradhanmantri|ke pradhanmantri|" +
            "ka rashtrapati|ka cm|ka mukhyamantri|ka ceo|ka founder)\\b"
    )

    fun analyze(
        rawQuery: String,
        history: List<ChatHistoryTurn> = emptyList(),
        userName: String = "",
        userCity: String = "",
        userAge: String = "",
        hasPendingDraftOrAlarm: Boolean = false
    ): QueryAnalysis {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            return QueryAnalysis(
                rawQuery = rawQuery,
                effectiveQuery = "",
                normalizedQuery = "",
                queryKind = QueryKind.EMPTY,
                language = DetectedLanguage.ENGLISH,
                directSuggestedReply = "Please enter a message or command."
            )
        }

        val normalized = normalizeElongationsAndSlang(trimmed)
        val language = detectLanguage(normalized)
        val cleanName = userName.trim().takeIf { it.isNotBlank() && !it.equals("Friend", ignoreCase = true) }
        val cleanCity = userCity.trim()
        val cleanAge = userAge.trim().takeIf { it.isNotBlank() }

        // 1. Strip casual greeting lead-in if followed by a substantive request ("Hii who is PM of India?")
        val strippedGreetingQuery = stripGreetingPrefixIfSubstantive(normalized)
        val effective = strippedGreetingQuery ?: normalized
        val lowerEff = effective.lowercase(Locale.US).trim().trimEnd('?', '.', '!', ',')

        // 1b. Active pending call/message confirmation, contact disambiguation, or draft body capture
        val activePending = VaniePendingActionStore.getActive()
        if (hasPendingDraftOrAlarm || activePending != null) {
            val isConfirmOrReject = VanieContactMatcher.isConfirmPhrase(effective) ||
                VanieContactMatcher.isRejectPhrase(effective)
            val isChoiceTurn = activePending?.step == PendingStep.AWAITING_CONTACT_CHOICE &&
                !informationalQuestionStartRegex.containsMatchIn(effective.trim())
            val isBodyTurn = activePending?.step == PendingStep.AWAITING_MESSAGE_BODY &&
                effective.isNotBlank()
            if (isConfirmOrReject || isChoiceTurn || isBodyTurn) {
                return QueryAnalysis(
                    rawQuery = rawQuery,
                    effectiveQuery = effective,
                    normalizedQuery = normalized,
                    queryKind = QueryKind.DEVICE_OR_UTILITY,
                    language = language,
                    isInformationalQuestion = false
                )
            }
        }

        // 2. Pure Greeting
        if (strippedGreetingQuery == null && lowerEff in greetingOnlySet) {
            val greetTopic = VanieOfflineChatEngine.detectTopic(lowerEff) ?: OfflineChatTopic.GREETING
            return QueryAnalysis(
                rawQuery = rawQuery,
                effectiveQuery = effective,
                normalizedQuery = normalized,
                queryKind = QueryKind.GREETING,
                language = language,
                directSuggestedReply = VanieOfflineChatEngine.generateReply(
                    topic = greetTopic,
                    language = language,
                    userName = cleanName,
                    userCity = cleanCity,
                    history = history
                )
            )
        }

        // 3. Personal Self-Memory / Profile Questions (must resolve BEFORE any web search!)
        val personalSlot = detectPersonalSlot(lowerEff)
        if (personalSlot != null) {
            return QueryAnalysis(
                rawQuery = rawQuery,
                effectiveQuery = effective,
                normalizedQuery = normalized,
                queryKind = QueryKind.PERSONAL_SELF,
                language = language,
                personalSlot = personalSlot,
                directSuggestedReply = buildPersonalSlotReply(personalSlot, cleanName, cleanCity, cleanAge, language)
            )
        }

        // 4. Assistant Identity Queries
        if (isAssistantIdentityQuery(lowerEff)) {
            val reply = if (language == DetectedLanguage.HINGLISH) {
                "Main **VANIE** (Virtual Agent of Neural Integrated Engine) hoon, jise **Aayush Harinkhede** ne design aur develop kiya hai. Main device controls, calls/messages, live utilities aur aapke sawaalon me madad kar sakti hoon."
            } else {
                "I am **VANIE** (Virtual Agent of Neural Integrated Engine), designed and built by **Aayush Harinkhede**. I can assist with device controls, calls and messages, live utilities, and answering your questions."
            }
            return QueryAnalysis(
                rawQuery = rawQuery,
                effectiveQuery = effective,
                normalizedQuery = normalized,
                queryKind = QueryKind.ASSISTANT_IDENTITY,
                language = language,
                directSuggestedReply = reply
            )
        }

        // 5. Thanks / Bye / How are you / Acknowledgements (skip if awaiting draft/alarm confirmation)
        if (!hasPendingDraftOrAlarm) {
            if (lowerEff in thanksSet) {
                return QueryAnalysis(
                    rawQuery = rawQuery,
                    effectiveQuery = effective,
                    normalizedQuery = normalized,
                    queryKind = QueryKind.CONVERSATIONAL,
                    language = language,
                    directSuggestedReply = VanieOfflineChatEngine.generateReply(
                        topic = OfflineChatTopic.THANKS,
                        language = language,
                        userName = cleanName,
                        userCity = cleanCity,
                        history = history
                    )
                )
            }
            if (lowerEff in byeSet) {
                return QueryAnalysis(
                    rawQuery = rawQuery,
                    effectiveQuery = effective,
                    normalizedQuery = normalized,
                    queryKind = QueryKind.CONVERSATIONAL,
                    language = language,
                    directSuggestedReply = VanieOfflineChatEngine.generateReply(
                        topic = OfflineChatTopic.FAREWELL,
                        language = language,
                        userName = cleanName,
                        userCity = cleanCity,
                        history = history
                    )
                )
            }
            if (howAreYouRegex.matches(effective.trim())) {
                val chatTopic = if (lowerEff.contains("kar rahi") || lowerEff.contains("what are you doing")) {
                    OfflineChatTopic.WHAT_ARE_YOU_DOING
                } else {
                    OfflineChatTopic.HOW_ARE_YOU
                }
                return QueryAnalysis(
                    rawQuery = rawQuery,
                    effectiveQuery = effective,
                    normalizedQuery = normalized,
                    queryKind = QueryKind.CONVERSATIONAL,
                    language = language,
                    directSuggestedReply = VanieOfflineChatEngine.generateReply(
                        topic = chatTopic,
                        language = language,
                        userName = cleanName,
                        userCity = cleanCity,
                        history = history
                    )
                )
            }
            if (lowerEff in acknowledgementSet) {
                return QueryAnalysis(
                    rawQuery = rawQuery,
                    effectiveQuery = effective,
                    normalizedQuery = normalized,
                    queryKind = QueryKind.ACKNOWLEDGEMENT,
                    language = language,
                    directSuggestedReply = VanieOfflineChatEngine.generateReply(
                        topic = OfflineChatTopic.ACKNOWLEDGEMENT,
                        language = language,
                        userName = cleanName,
                        userCity = cleanCity,
                        history = history
                    )
                )
            }
        }

        // 6. Follow-up / Coreference against conversation history
        if (followUpRegex.matches(effective.trim()) && history.isNotEmpty()) {
            val prevTopic = extractPreviousTopic(history)
            return QueryAnalysis(
                rawQuery = rawQuery,
                effectiveQuery = effective,
                normalizedQuery = normalized,
                queryKind = QueryKind.FOLLOW_UP,
                language = language,
                followUpTopic = prevTopic,
                followUpDirective = effective,
                isInformationalQuestion = true,
                knowledgeIntent = KnowledgeIntent.GENERAL_FACT,
                searchTopic = prevTopic.orEmpty(),
                isSearchableKnowledgeQuery = !prevTopic.isNullOrBlank()
            )
        }

        // 7. Device / Utility vs Informational Question Disambiguation
        val isMathExpr = Regex("^\\s*(?:calculate\\s+)?[-+]?\\d+(?:\\.\\d+)?\\s*[+\\-*/%^]\\s*[-+]?\\d+(?:\\.\\d+)?\\s*$")
            .matches(effective.trim())
        val isConceptualQ = conceptualQuestionRegex.containsMatchIn(effective.trim())
        val isLiveTool = liveStatusOrToolMarkers.containsMatchIn(effective) ||
            Regex("(?i)^(?:translate|summarize\\s+https?://|read\\s+https?://)").containsMatchIn(effective.trim())
        val isImperativeDeviceAction = (!isConceptualQ || isLiveTool) &&
            !Regex("(?i)^(?:translate|summarize\\s+https?://|read\\s+https?://)").containsMatchIn(effective.trim()) &&
            (explicitActionCommandRegex.containsMatchIn(effective) ||
                Regex("(?i)\\b(torch|flashlight|wifi|bluetooth|hotspot|airplane|mobile data|data on|data off|dark mode|dark theme|battery saver|power saving|auto brightness|nfc|developer options|dnd|silent mode|vibrate mode|ring mode|" +
                    "brightness|volume|screenshot|lock screen|alarm|timer|stopwatch|scroll down|scroll up|swipe left|swipe right|" +
                    "read screen|inspect screen|screen par kya hai|kya options hain|what is on screen|" +
                    "split screen|go back|recent apps|power menu|auto rotate|rotation on|rotation off|speaker on|speaker off|put on speaker|put call on speaker|on speaker|speaker lagao|speaker chalu|speaker band|off speaker|take off speaker|" +
                    "toggle|switch on screen|item \\d+|option \\d+|search karo|scroll to top|go to top|clear text|clear input|press enter|submit|" +
                    "floating bubble|live bubble|bubble on|bubble off|close bubble|hide bubble|" +
                    "call karo|phone karo|phone lagao|whatsapp karo|message karo|" +
                    "pause music|pause song|play music|play song|next song|previous song|auto answer|auto pickup|" +
                    "auto reply|auto read message|missed call reply|background voice|bg voice|background control|always on voice|" +
                    "system api|control api|local api|control server|" +
                    "answer call|pick call|pickup call|cut call|disconnect call|reject call|mute call|unmute call|silence ringer|" +
                    "dismiss notification|clear notification|focus mode|sleep mode|driving mode|meeting mode|" +
                    "send it|bhej do|cancel draft|mat bhejo)\\b")
                    .containsMatchIn(effective)) &&
            !isLikelyOpenAiOrOpenSourceQuestion(lowerEff)

        val isUtility = isMathExpr || isLiveTool || isImperativeDeviceAction

        if (isUtility) {
            return QueryAnalysis(
                rawQuery = rawQuery,
                effectiveQuery = effective,
                normalizedQuery = normalized,
                queryKind = QueryKind.DEVICE_OR_UTILITY,
                language = language,
                isInformationalQuestion = false
            )
        }

        val dailyTopic = if (!isConceptualQ &&
            !informationalQuestionStartRegex.containsMatchIn(effective.trim()) &&
            !informationalHinglishQuestionRegex.containsMatchIn(lowerEff)
        ) {
            VanieOfflineChatEngine.detectTopic(effective)
        } else {
            null
        }
        if (dailyTopic != null) {
            return QueryAnalysis(
                rawQuery = rawQuery,
                effectiveQuery = effective,
                normalizedQuery = normalized,
                queryKind = QueryKind.CONVERSATIONAL,
                language = language,
                isInformationalQuestion = false,
                directSuggestedReply = VanieOfflineChatEngine.generateReply(
                    topic = dailyTopic,
                    language = language,
                    userName = cleanName,
                    userCity = cleanCity,
                    history = history
                )
            )
        }

        val isInfoQ = informationalQuestionStartRegex.containsMatchIn(effective.trim()) ||
            informationalHinglishQuestionRegex.containsMatchIn(lowerEff) ||
            effective.trim().endsWith("?")

        val (kIntent, cleanTopic, entity) = extractKnowledgeQuery(effective)
        val searchable = isInfoQ || isValidKnowledgePhrase(cleanTopic, effective)

        return QueryAnalysis(
            rawQuery = rawQuery,
            effectiveQuery = effective,
            normalizedQuery = normalized,
            queryKind = if (isInfoQ) QueryKind.FACTUAL_QUESTION else QueryKind.OPEN_CHAT,
            language = language,
            isInformationalQuestion = isInfoQ,
            knowledgeIntent = if (kIntent != KnowledgeIntent.NONE) kIntent else if (searchable) KnowledgeIntent.GENERAL_FACT else KnowledgeIntent.NONE,
            searchTopic = cleanTopic,
            targetEntity = entity,
            isSearchableKnowledgeQuery = searchable
        )
    }

    fun normalizeElongationsAndSlang(input: String): String {
        var text = input.trim().replace(Regex("\\s+"), " ")
        // Collapse repeated chat elongations ("hiii" -> "hii" -> "hi", "hellooo" -> "hello", "okkk" -> "ok")
        text = text.replace(Regex("(?i)\\bh+i{2,}\\b"), "hi")
        text = text.replace(Regex("(?i)\\bhe+l+o{2,}\\b"), "hello")
        text = text.replace(Regex("(?i)\\b(hlw|hlo)\\b"), "hello")
        text = text.replace(Regex("(?i)\\bhe+y{2,}\\b"), "hey")
        text = text.replace(Regex("(?i)\\bo+k{2,}\\b"), "ok")
        text = text.replace(Regex("(?i)\\boka+y{2,}\\b"), "okay")
        text = text.replace(Regex("(?i)\\bha{2,}n+\\b"), "haan")
        text = text.replace(Regex("(?i)\\bnah+i{2,}\\b"), "nahi")
        text = text.replace(Regex("(?i)\\bac+h+a{2,}\\b"), "accha")
        text = text.replace(Regex("(?i)\\bby+e{2,}\\b"), "bye")
        text = text.replace(Regex("(?i)\\bthanku+\\b"), "thanku")
        text = text.replace(Regex("(?i)\\bwhat'?s\\b"), "what is")
        text = text.replace(Regex("(?i)\\bwho'?s\\b"), "who is")
        text = text.replace(Regex("(?i)\\bwhere'?s\\b"), "where is")
        text = text.replace(Regex("(?i)\\bwhen'?s\\b"), "when is")
        text = text.replace(Regex("(?i)\\bwhats\\b"), "what is")
        text = text.replace(Regex("(?i)\\bwhos\\b"), "who is")
        return text
    }

    private fun stripGreetingPrefixIfSubstantive(normalized: String): String? {
        val m = greetingLeadRegex.find(normalized) ?: return null
        val rest = m.groupValues[1].trim()
        val lowerRest = rest.lowercase(Locale.US).trimEnd('?', '.', '!')
        if (rest.isBlank() || lowerRest in setOf("vanie", "ai", "ji", "bro", "bhai", "dear", "friend")) {
            return null
        }
        return rest
    }

    fun detectLanguage(text: String): DetectedLanguage {
        val tokens = text.lowercase(Locale.US).split(Regex("[^a-zA-Z0-9]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return DetectedLanguage.ENGLISH
        val hits = tokens.count { it in hinglishMarkers }
        return if (hits >= 1) DetectedLanguage.HINGLISH else DetectedLanguage.ENGLISH
    }

    private fun detectPersonalSlot(lowerEff: String): PersonalSlot? {
        if (Regex("\\b(my name|mera naam|mere naam|who am i|main kaun|mai kon|say my name)\\b").containsMatchIn(lowerEff) &&
            !lowerEff.contains("change") && !lowerEff.contains("song") && !lowerEff.contains("movie")
        ) {
            return PersonalSlot.NAME
        }
        if (Regex("\\b(where do i live|my city|my home city|where am i from|mera shehar|meri city|main kahan rehta|kahan rehta hu|my location)\\b").containsMatchIn(lowerEff)) {
            return PersonalSlot.CITY
        }
        if (Regex("\\b(my age|how old am i|meri age|meri umar|kitne saal ka|what is my age)\\b").containsMatchIn(lowerEff)) {
            return PersonalSlot.AGE
        }
        if (Regex("\\b(what do you know about me|tell me about myself|tell me about me|my profile|mere baare me|mere bare me)\\b").containsMatchIn(lowerEff)) {
            return PersonalSlot.PROFILE_SUMMARY
        }
        return null
    }

    private fun isAssistantIdentityQuery(lowerEff: String): Boolean {
        return Regex(
            "\\b(who are you|what is your name|tell me about yourself|who made you|who created you|" +
                "who built you|who is your creator|who is your developer|tum kaun ho|aap kaun ho|" +
                "tumhara naam|apka naam|aapka naam|tumhe kisne banaya|what is vanie|full form of vanie|" +
                "about vanie|who is (?:aayush|ayush) harinkhede|(?:aayush|ayush) harinkhede kaun)\\b"
        ).containsMatchIn(lowerEff)
    }

    private fun isLikelyOpenAiOrOpenSourceQuestion(lowerEff: String): Boolean {
        return lowerEff.contains("open source") ||
            lowerEff.contains("openai") ||
            lowerEff.contains("open ai") ||
            lowerEff.contains("github") ||
            lowerEff.startsWith("translate ") ||
            lowerEff.startsWith("what ") ||
            lowerEff.startsWith("who ") ||
            lowerEff.startsWith("why ") ||
            lowerEff.startsWith("how ")
    }

    private fun buildGreetingReply(userName: String?, language: DetectedLanguage): String {
        return VanieOfflineChatEngine.generateReply(
            topic = OfflineChatTopic.GREETING,
            language = language,
            userName = userName
        )
    }

    private fun buildPersonalSlotReply(
        slot: PersonalSlot,
        userName: String?,
        userCity: String,
        userAge: String?,
        language: DetectedLanguage
    ): String {
        return when (slot) {
            PersonalSlot.NAME -> {
                if (!userName.isNullOrBlank()) {
                    if (language == DetectedLanguage.HINGLISH) {
                        "Aapka naam **$userName** hai."
                    } else {
                        "Your name is **$userName**."
                    }
                } else {
                    if (language == DetectedLanguage.HINGLISH) {
                        "Abhi aapka naam save nahi hai. Aap Google se sign in karke ya profile icon par tap karke save kar sakte hain."
                    } else {
                        "I don't have your name saved yet. You can sign in with Google or tap your profile icon at the top left to set it."
                    }
                }
            }
            PersonalSlot.CITY -> {
                if (userCity.isNotBlank()) {
                    if (language == DetectedLanguage.HINGLISH) {
                        "Aapki saved location **$userCity** hai."
                    } else {
                        "Your saved location is **$userCity**."
                    }
                } else {
                    if (language == DetectedLanguage.HINGLISH) {
                        "Aapki location abhi save nahi hai. Aap Google sign-in ya profile editor me add kar sakte hain."
                    } else {
                        "Your location isn't saved yet. You can sync it via Google sign-in or add it in your profile."
                    }
                }
            }
            PersonalSlot.AGE -> {
                if (!userAge.isNullOrBlank()) {
                    if (language == DetectedLanguage.HINGLISH) {
                        "Aapki saved age **$userAge years** hai."
                    } else {
                        "Your saved age is **$userAge years**."
                    }
                } else {
                    if (language == DetectedLanguage.HINGLISH) {
                        "Aapki age abhi save nahi hai. Profile me add karein ya Google account se sync karein."
                    } else {
                        "Your age isn't saved yet. Add it in your profile or sync with your Google account."
                    }
                }
            }
            PersonalSlot.PROFILE_SUMMARY -> {
                val details = mutableListOf<String>()
                if (!userName.isNullOrBlank()) details.add("Name: **$userName**")
                if (!userAge.isNullOrBlank()) details.add("Age: **$userAge years**")
                if (userCity.isNotBlank()) details.add("Location: **$userCity**")
                if (details.isEmpty()) {
                    "I don't have personal profile details saved for you yet. Tap your profile icon anytime to sign in with Google or set your info."
                } else {
                    "Here is what I know from your profile:\n• ${details.joinToString("\n• ")}"
                }
            }
        }
    }

    private fun extractPreviousTopic(history: List<ChatHistoryTurn>): String? {
        val lastUser = history.lastOrNull { it.role.equals("user", ignoreCase = true) }?.text?.trim()
        if (!lastUser.isNullOrBlank() && !followUpRegex.matches(lastUser)) {
            val (_, topic, _) = extractKnowledgeQuery(normalizeElongationsAndSlang(lastUser))
            if (topic.isNotBlank()) return topic
        }
        val lastAssistant = history.lastOrNull { !it.role.equals("user", ignoreCase = true) }?.text?.trim()
        if (!lastAssistant.isNullOrBlank()) {
            val boldMatch = Regex("\\*\\*([^*\\n]{2,60})\\*\\*").find(lastAssistant)
            if (boldMatch != null) return boldMatch.groupValues[1].trim()
        }
        return null
    }

    /**
     * Rewrites Hinglish/English natural questions into crisp semantic search intents and topics.
     */
    fun extractKnowledgeQuery(effectiveQuery: String): Triple<KnowledgeIntent, String, String> {
        var q = effectiveQuery.trim()

        // Normalize common Hinglish & abbreviated political/role phrases before parsing
        q = q
            .replace(Regex("(?i)\\bpradhan\\s*mantri\\b"), "prime minister")
            .replace(Regex("(?i)\\bpm\\b"), "prime minister")
            .replace(Regex("(?i)\\bmukhya\\s*mantri\\b"), "chief minister")
            .replace(Regex("(?i)\\bcm\\b"), "chief minister")
            .replace(Regex("(?i)\\brashtrapati\\b"), "president")
            .replace(Regex("(?i)\\brajdhani\\b"), "capital")
            .replace(Regex("(?i)\\bbharat\\b"), "India")
            .replace(Regex("(?i)\\busa\\b"), "United States")

        val qLower = q.lowercase(Locale.US)

        // Pattern 1: "who is the [role] of [entity]" or "[entity] ka/ke [role] kaun hai"
        val roleEnRegex = Regex(
            "(?i)(?:who is|who was)?\\s*(?:the\\s+)?(?:current\\s+|present\\s+)?(prime minister|president|chief minister|governor|king|queen|mayor|chancellor|ceo|director|chairman|founder|owner|captain|coach)\\s+(?:of|for)\\s+([a-zA-Z0-9\\s.'-]+)"
        )
        val roleEnMatch = roleEnRegex.find(q)
        if (roleEnMatch != null) {
            val role = toTitleCaseRole(roleEnMatch.groupValues[1])
            val entity = cleanTrailingQuestionWords(roleEnMatch.groupValues[2])
            if (entity.isNotBlank()) {
                val intent = if (role.equals("Founder", ignoreCase = true)) KnowledgeIntent.WHO_FOUNDER else KnowledgeIntent.WHO_OFFICEHOLDER
                return Triple(intent, "$role of $entity", entity)
            }
        }

        val roleHiRegex = Regex(
            "(?i)([a-zA-Z0-9\\s.'-]+?)\\s+(?:ka|ki|ke)\\s+(?:current\\s+|abhi\\s+)?(prime minister|president|chief minister|ceo|founder|governor|captain)\\s*(?:kaun|kon)?\\s*(?:hai|hain|h|the)?"
        )
        val roleHiMatch = roleHiRegex.find(q)
        if (roleHiMatch != null) {
            val entity = cleanTrailingQuestionWords(roleHiMatch.groupValues[1])
            val role = toTitleCaseRole(roleHiMatch.groupValues[2])
            if (entity.isNotBlank()) {
                val intent = if (role.equals("Founder", ignoreCase = true)) KnowledgeIntent.WHO_FOUNDER else KnowledgeIntent.WHO_OFFICEHOLDER
                return Triple(intent, "$role of $entity", entity)
            }
        }

        // Pattern 2: "who founded/invented/created/discovered X"
        val founderRegex = Regex("(?i)who\\s+(?:founded|invented|created|discovered|started|made|wrote)\\s+(?:the\\s+)?([a-zA-Z0-9\\s.'-]+)")
        val founderMatch = founderRegex.find(q)
        if (founderMatch != null) {
            val entity = cleanTrailingQuestionWords(founderMatch.groupValues[1])
            if (entity.isNotBlank()) {
                return Triple(KnowledgeIntent.WHO_FOUNDER, entity, entity)
            }
        }

        // Pattern 3: "capital of X" / "X ki capital"
        val capEn = Regex("(?i)(?:what is\\s+)?(?:the\\s+)?capital\\s+(?:city\\s+)?of\\s+([a-zA-Z0-9\\s.'-]+)").find(q)
        if (capEn != null) {
            val entity = cleanTrailingQuestionWords(capEn.groupValues[1])
            if (entity.isNotBlank()) {
                return Triple(KnowledgeIntent.CAPITAL_OF, entity, entity)
            }
        }
        val capHi = Regex("(?i)([a-zA-Z0-9\\s.'-]+?)\\s+ki\\s+capital\\b").find(q)
        if (capHi != null) {
            val entity = cleanTrailingQuestionWords(capHi.groupValues[1])
            if (entity.isNotBlank()) {
                return Triple(KnowledgeIntent.CAPITAL_OF, entity, entity)
            }
        }

        // Pattern 4: Generic topic cleanup ("who is Alan Turing", "Alan Turing kaun hai", "what is quantum computing")
        var topic = q
            .replace(Regex("(?i)^(?:please\\s+|can you\\s+|could you\\s+|tell me\\s+|batao\\s+|zara\\s+)+"), "")
            .replace(Regex("(?i)^(?:what happened(?:\\s+(?:with|to|in))?|what is|what are|what was|who is|who are|who was|where is|when was|when did|why is|how does|how do|how to|define|explain|describe|tell me about|search|lookup|google)\\s+(?:the\\s+|a\\s+|an\\s+)?"), "")
            .replace(Regex("(?i)\\s+(?:kya hai|kya hota hai|kya hoti hai|kaun hai|kon hai|ke baare mein batao|ke bare me batao|batao|bataiye|samjhao|in hindi|in english)$"), "")
            .replace(Regex("[?!.]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Strip trailing "hai" / "h" if Hinglish question ended with it
        topic = topic.replace(Regex("(?i)\\s+(?:hai|hain)$"), "").trim()

        val intent = if (qLower.startsWith("what is") || qLower.startsWith("define") || qLower.contains("kya hai") || qLower.contains("kya hota")) {
            KnowledgeIntent.DEFINITION_OR_CONCEPT
        } else {
            KnowledgeIntent.GENERAL_FACT
        }
        return Triple(intent, topic, topic)
    }

    private fun toTitleCaseRole(rawRole: String): String {
        val clean = rawRole.trim()
        if (clean.equals("ceo", ignoreCase = true)) return "CEO"
        return clean.split(Regex("\\s+")).joinToString(" ") { w ->
            w.lowercase(Locale.US).replaceFirstChar { it.uppercase() }
        }
    }

    private fun cleanTrailingQuestionWords(raw: String): String {
        return raw
            .replace(Regex("(?i)\\b(right now|currently|at present|today|abhi|aaj|please|batao|bataiye|hai|hain|kaun|kon)\\b"), "")
            .replace(Regex("[?!.,]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun isValidKnowledgePhrase(cleanTopic: String, effective: String): Boolean {
        val tokens = cleanTopic.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
        if (tokens.isEmpty()) return false
        // Reject tiny 1-token chat fragments unless it's a substantial specific word/acronym (>= 4 chars)
        if (tokens.size == 1) {
            val only = tokens[0]
            if (only.length < 4) return false
            if (only in acknowledgementSet || only in greetingOnlySet || only in thanksSet || only in byeSet) return false
            // Reject keyboard mash / nonsense without vowels when >= 5 chars
            if (only.length >= 5 && !only.any { it in "aeiouy0123456789" }) return false
        }
        return effective.length >= 3
    }
}
