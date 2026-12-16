package com.vanie.ai.brain

import com.vanie.ai.api.ApiProvider
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.api.ChatHistoryTurn
import com.vanie.ai.api.PlannedActionStep
import com.vanie.ai.api.ToolApiResult
import com.vanie.ai.api.ToolerApiSuite
import com.vanie.ai.api.VanieOnlineApiClient
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.nlp.DetectedLanguage
import com.vanie.ai.nlp.KnowledgeIntent
import com.vanie.ai.nlp.NlpResult
import com.vanie.ai.nlp.QueryAnalysis
import com.vanie.ai.nlp.QueryKind
import com.vanie.ai.nlp.VanieQueryUnderstanding
import com.vanie.ai.python.VaniePythonBridge
import com.vanie.ai.util.VanieResponseFormatter
import java.util.Locale

enum class ApiRouteCategory {
    NONE,
    AIR_QUALITY,
    WEATHER,
    CURRENCY,
    NET_SPEED,
    IP_GEO,
    DNS_WEB,
    BARCODE_BOOK,
    DICTIONARY,
    RADIO,
    TECH_NEWS,
    DEVICE_SPECS,
    OPEN_QUERY
}

data class AgentResolution(
    val responseText: String,
    val intent: String,
    val confidence: Float,
    val actionCommand: ActionCommand = ActionCommand.NONE,
    val targetName: String? = null,
    val messageBody: String? = null,
    val plannedSteps: List<PlannedActionStep> = emptyList(),
    val sourceTag: String = "offline_npu",
    val apiUsed: String = "local_npu"
)

/**
 * Autonomous backend planner that combines:
 * - Semantic query understanding (Hinglish/slang normalization, follow-up resolution, intent guarding)
 * - Personal profile & self-learned memory recall (before any web search)
 * - Offline device/NLP execution
 * - Tooler live API suite (Weather + AQI, Currency FX, Speed Test, IP Geo, DNS/Web, Barcode/ISBN, Dictionary, Radio)
 * - Multi-provider Online AI grounded in user personalization & live telemetry
 * - Free knowledge resolution (Wikidata + relevance-ranked Wikipedia + DuckDuckGo)
 */
class VanieAgentOrchestrator(
    private val onlineClient: VanieOnlineApiClient,
    private val toolerApis: ToolerApiSuite,
    private val learningEngine: VanieSelfLearningEngine
) {
    fun processQuery(
        query: String,
        offlineNlp: NlpResult,
        settings: ApiSettingsSnapshot,
        hasInternet: Boolean,
        history: List<ChatHistoryTurn>,
        deviceContextSummary: String,
        nluActionResolver: (String) -> ActionCommand,
        hasPendingDraftOrAlarm: Boolean = false
    ): AgentResolution {
        val rawResult = processQueryInternal(
            query = query,
            offlineNlp = offlineNlp,
            settings = settings,
            hasInternet = hasInternet,
            history = history,
            deviceContextSummary = deviceContextSummary,
            nluActionResolver = nluActionResolver,
            hasPendingDraftOrAlarm = hasPendingDraftOrAlarm
        )
        return rawResult.copy(
            responseText = VanieResponseFormatter.sanitizeResponse(rawResult.responseText)
        )
    }

    private fun processQueryInternal(
        query: String,
        offlineNlp: NlpResult,
        settings: ApiSettingsSnapshot,
        hasInternet: Boolean,
        history: List<ChatHistoryTurn>,
        deviceContextSummary: String,
        nluActionResolver: (String) -> ActionCommand,
        hasPendingDraftOrAlarm: Boolean
    ): AgentResolution {
        val clean = query.trim()
        val lower = clean.lowercase(Locale.US)

        if (settings.selfLearningEnabled) {
            learningEngine.observeUserMessage(clean)
        }

        // 0. Introspection & memory control queries
        if (lower.contains("what have you learned") || lower.contains("brain status") ||
            lower.contains("api stats") || lower.contains("kya kya sikha") ||
            lower.contains("show learned")
        ) {
            return AgentResolution(
                responseText = learningEngine.getBrainStatusSummaryText(),
                intent = "brain_status",
                confidence = 1.0f,
                sourceTag = "learned_memory",
                apiUsed = "self_learning"
            )
        }
        if (lower.contains("reset learned memory") || lower.contains("clear brain memory")) {
            return AgentResolution(
                responseText = learningEngine.resetMemory(),
                intent = "brain_reset",
                confidence = 1.0f,
                sourceTag = "learned_memory",
                apiUsed = "self_learning"
            )
        }

        // 1. Explicit self-teaching ("when i say X then Y", "remember ...")
        if (settings.selfLearningEnabled) {
            val teachReply = learningEngine.tryHandleExplicitTeaching(clean, nluActionResolver)
            if (teachReply != null) {
                return AgentResolution(
                    responseText = teachReply,
                    intent = "self_teach",
                    confidence = 1.0f,
                    sourceTag = "learned_memory",
                    apiUsed = "self_learning"
                )
            }
        }

        // 2. User-learned custom rules (works 100% offline with instant response)
        val matchedRule = learningEngine.matchCustomLearnedRule(clean)
        if (matchedRule != null) {
            return AgentResolution(
                responseText = matchedRule.replyText,
                intent = "learned_rule",
                confidence = 1.0f,
                actionCommand = matchedRule.actionCommand,
                targetName = matchedRule.targetName,
                messageBody = matchedRule.messageBody,
                sourceTag = "learned_memory",
                apiUsed = "learned_rule"
            )
        }

        // 3. Semantic Query Understanding & Disambiguation
        val brainProfile = learningEngine.getProfileSnapshot()
        val analysis = VanieQueryUnderstanding.analyze(
            rawQuery = clean,
            history = history,
            userName = brainProfile.preferredName,
            userCity = brainProfile.homeCity,
            userAge = brainProfile.personalFacts["age"].orEmpty(),
            hasPendingDraftOrAlarm = hasPendingDraftOrAlarm
        )

        // Personal memory/profile questions MUST resolve locally before any web search
        if (analysis.queryKind == QueryKind.PERSONAL_SELF && analysis.directSuggestedReply != null) {
            return AgentResolution(
                responseText = analysis.directSuggestedReply,
                intent = "personal_self",
                confidence = 1.0f,
                sourceTag = "learned_memory",
                apiUsed = "profile_memory"
            )
        }

        // Greetings, pure acknowledgements, and assistant identity should NEVER be sent to Wikipedia
        if (analysis.queryKind in setOf(
                QueryKind.EMPTY,
                QueryKind.GREETING,
                QueryKind.ACKNOWLEDGEMENT,
                QueryKind.ASSISTANT_IDENTITY
            ) && analysis.directSuggestedReply != null
        ) {
            learningEngine.recordApiOutcome("offline_npu", true, 2L)
            return AgentResolution(
                responseText = analysis.directSuggestedReply,
                intent = analysis.queryKind.name.lowercase(Locale.US),
                confidence = 0.99f,
                sourceTag = "offline_npu",
                apiUsed = "semantic_nlu"
            )
        }

        val providerEnum = ApiProvider.fromId(settings.provider)
        val hasAiCredentials = settings.onlineAiEnabled &&
            (settings.apiKey.isNotBlank() || providerEnum == ApiProvider.CUSTOM)

        if (analysis.queryKind == QueryKind.CONVERSATIONAL && !hasAiCredentials && analysis.directSuggestedReply != null) {
            learningEngine.recordApiOutcome("offline_npu", true, 2L)
            return AgentResolution(
                responseText = analysis.directSuggestedReply,
                intent = "conversational",
                confidence = 0.96f,
                sourceTag = "offline_npu",
                apiUsed = "semantic_nlu"
            )
        }

        // 4. Offline Hardware / Telephony Actions (guarded so informational questions never trigger actions)
        if (offlineNlp.actionCommand != ActionCommand.NONE && !analysis.isInformationalQuestion) {
            learningEngine.recordApiOutcome("offline_npu", true, 3L)
            return AgentResolution(
                responseText = offlineNlp.responseText,
                intent = offlineNlp.intent,
                confidence = offlineNlp.confidence,
                actionCommand = offlineNlp.actionCommand,
                targetName = offlineNlp.targetName,
                messageBody = offlineNlp.messageBody,
                sourceTag = "offline_npu",
                apiUsed = "offline_npu"
            )
        }

        // 5. Autonomous API Route Pre-Classification
        val effectiveIntent = sanitizeOfflineIntent(offlineNlp.intent, analysis)
        val route = classifyApiRoute(analysis.effectiveQuery, effectiveIntent)
        val isDedicatedToolRoute = route in setOf(
            ApiRouteCategory.AIR_QUALITY,
            ApiRouteCategory.WEATHER,
            ApiRouteCategory.CURRENCY,
            ApiRouteCategory.NET_SPEED,
            ApiRouteCategory.IP_GEO,
            ApiRouteCategory.DNS_WEB,
            ApiRouteCategory.BARCODE_BOOK,
            ApiRouteCategory.DICTIONARY,
            ApiRouteCategory.RADIO,
            ApiRouteCategory.TECH_NEWS
        )

        // 6. Deterministic Local Reasoning (math, unit conversions, real time/date queries, entertainment)
        val isDeterministicLocal = !isDedicatedToolRoute &&
            effectiveIntent !in escalatableIntents &&
            analysis.queryKind != QueryKind.FOLLOW_UP &&
            (!analysis.isInformationalQuestion || effectiveIntent in verifiedLocalUtilityIntents)

        if (isDeterministicLocal) {
            learningEngine.recordApiOutcome("offline_npu", true, 3L)
            return AgentResolution(
                responseText = offlineNlp.responseText,
                intent = effectiveIntent,
                confidence = offlineNlp.confidence,
                sourceTag = "offline_npu",
                apiUsed = "offline_npu"
            )
        }

        val personalCtx = if (settings.autoPersonalizeEnabled) learningEngine.getPersonalContextPrompt() else ""

        // Special offline-capable Tooler API: Currency FX works offline via cached rates
        if (route == ApiRouteCategory.CURRENCY && settings.toolerApisEnabled && !hasInternet) {
            val cachedFx = toolerApis.fetchCurrencyConversion(analysis.effectiveQuery)
            if (cachedFx.success) {
                return AgentResolution(
                    responseText = cachedFx.reply,
                    intent = "currency_fx",
                    confidence = 0.96f,
                    sourceTag = cachedFx.sourceTag,
                    apiUsed = cachedFx.apiId
                )
            }
        }

        if (hasInternet) {
            val toolResult = executeToolRouteIfEnabled(route, analysis.effectiveQuery, settings)
            if (toolResult != null) {
                learningEngine.recordApiOutcome(toolResult.apiId, toolResult.success, toolResult.latencyMs)
                if (toolResult.success) {
                    val needsAiAdviceSynthesis = hasAiCredentials && asksForAdviceOrSynthesis(lower)
                    if (!needsAiAdviceSynthesis) {
                        if (settings.selfLearningEnabled && route in cacheableToolRoutes) {
                            learningEngine.learnSuccessfulAnswer(clean, toolResult.reply, toolResult.sourceTag)
                        }
                        val personalized = learningEngine.personalizeReply(
                            toolResult.reply,
                            toolResult.sourceTag,
                            settings.autoPersonalizeEnabled
                        )
                        return AgentResolution(
                            responseText = personalized,
                            intent = route.name.lowercase(Locale.US),
                            confidence = 0.96f,
                            sourceTag = toolResult.sourceTag,
                            apiUsed = toolResult.apiId
                        )
                    } else {
                        val tAiStart = System.currentTimeMillis()
                        val aiRes = onlineClient.queryOnlineAi(
                            query = clean,
                            settings = settings,
                            history = history,
                            deviceContextSummary = deviceContextSummary,
                            personalizationContext = personalCtx,
                            toolGroundingContext = toolResult.rawContextForLlm
                        )
                        val aiLat = System.currentTimeMillis() - tAiStart
                        learningEngine.recordApiOutcome("online_ai", aiRes.success, aiLat)
                        if (aiRes.success && aiRes.reply.isNotBlank()) {
                            return AgentResolution(
                                responseText = aiRes.reply,
                                intent = "online_ai",
                                confidence = 0.98f,
                                actionCommand = VaniePythonBridge.resolveExactActionTag(aiRes.action),
                                targetName = aiRes.targetName,
                                messageBody = aiRes.messageBody,
                                plannedSteps = aiRes.steps,
                                sourceTag = "online_ai",
                                apiUsed = "online_ai+${toolResult.apiId}"
                            )
                        }
                        return AgentResolution(
                            responseText = toolResult.reply,
                            intent = route.name.lowercase(Locale.US),
                            confidence = 0.95f,
                            sourceTag = toolResult.sourceTag,
                            apiUsed = toolResult.apiId
                        )
                    }
                }
            }

            // 7. Open Questions / Coding / Follow-ups / General Knowledge -> Online AI (with optional live grounding) + Free Fallbacks
            if (hasAiCredentials) {
                var optionalGrounding = ""
                if (settings.toolerApisEnabled && (
                        route == ApiRouteCategory.DEVICE_SPECS ||
                            analysis.knowledgeIntent in setOf(
                                KnowledgeIntent.WHO_OFFICEHOLDER,
                                KnowledgeIntent.WHO_FOUNDER,
                                KnowledgeIntent.CAPITAL_OF
                            )
                        )
                ) {
                    val groundingQuery = analysis.searchTopic.ifBlank { analysis.effectiveQuery }
                    val specRes = toolerApis.searchSmartKnowledge(groundingQuery)
                    if (specRes.success) {
                        learningEngine.recordApiOutcome(specRes.apiId, true, specRes.latencyMs)
                        optionalGrounding = specRes.rawContextForLlm
                    }
                }

                val tAiStart = System.currentTimeMillis()
                val aiRes = onlineClient.queryOnlineAi(
                    query = clean,
                    settings = settings,
                    history = history,
                    deviceContextSummary = deviceContextSummary,
                    personalizationContext = personalCtx,
                    toolGroundingContext = optionalGrounding
                )
                val aiLat = System.currentTimeMillis() - tAiStart
                learningEngine.recordApiOutcome("online_ai", aiRes.success, aiLat)

                if (aiRes.success && aiRes.reply.isNotBlank()) {
                    val rawCmd = VaniePythonBridge.resolveExactActionTag(aiRes.action)
                    val cmd = if (analysis.isInformationalQuestion) ActionCommand.NONE else rawCmd
                    val steps = if (analysis.isInformationalQuestion) emptyList() else aiRes.steps
                    if (settings.selfLearningEnabled && cmd == ActionCommand.NONE && steps.isEmpty() && analysis.queryKind != QueryKind.FOLLOW_UP) {
                        learningEngine.learnSuccessfulAnswer(clean, aiRes.reply, "online_ai")
                    }
                    return AgentResolution(
                        responseText = aiRes.reply,
                        intent = "online_ai",
                        confidence = 0.96f,
                        actionCommand = cmd,
                        targetName = aiRes.targetName,
                        messageBody = aiRes.messageBody,
                        plannedSteps = steps,
                        sourceTag = "online_ai",
                        apiUsed = if (optionalGrounding.isNotBlank()) "online_ai+grounding" else "online_ai"
                    )
                }

                // Online AI errored -> try free web fallbacks ONLY when query is genuinely searchable
                if (settings.webFallbackEnabled && (analysis.isSearchableKnowledgeQuery || analysis.isInformationalQuestion)) {
                    val freeAns = runRankedFreeKnowledgeFallbacks(analysis, settings)
                    if (freeAns != null) return freeAns
                }

                if (!aiRes.error.isNullOrBlank()) {
                    return AgentResolution(
                        responseText = "Cloud AI unavailable (${aiRes.error}). ${buildHonestClarificationReply(analysis)}",
                        intent = "api_error_fallback",
                        confidence = 0.55f,
                        sourceTag = "offline_npu",
                        apiUsed = "offline_fallback"
                    )
                }
            } else if ((settings.webFallbackEnabled || settings.toolerApisEnabled) &&
                (analysis.isSearchableKnowledgeQuery || analysis.isInformationalQuestion)
            ) {
                val freeAns = runRankedFreeKnowledgeFallbacks(analysis, settings)
                if (freeAns != null) return freeAns
            }
        }

        // 8. Offline Learned Memory Recall (answers previously learned questions even offline!)
        val learnedRecall = learningEngine.recallLearnedAnswer(clean)
        if (learnedRecall != null) {
            val personalized = learningEngine.personalizeReply(
                learnedRecall.answer,
                "learned_memory",
                settings.autoPersonalizeEnabled
            )
            return AgentResolution(
                responseText = personalized,
                intent = "learned_recall",
                confidence = 0.88f,
                sourceTag = "learned_memory",
                apiUsed = "learned_memory"
            )
        }

        // 9. Honest, mature fallback (avoid returning irrelevant canned Python fluff for real questions)
        val fallbackReply = if (analysis.isInformationalQuestion || analysis.queryKind == QueryKind.OPEN_CHAT || analysis.queryKind == QueryKind.FOLLOW_UP) {
            buildHonestClarificationReply(analysis)
        } else {
            offlineNlp.responseText
        }

        return AgentResolution(
            responseText = fallbackReply,
            intent = effectiveIntent,
            confidence = offlineNlp.confidence,
            sourceTag = "offline_npu",
            apiUsed = "offline_npu"
        )
    }

    private fun sanitizeOfflineIntent(rawIntent: String, analysis: QueryAnalysis): String {
        if (!analysis.isInformationalQuestion) return rawIntent
        // Protect informational questions from being hijacked by loose keyword hits
        val hijackProne = setOf(
            "general", "time", "date", "age_calc", "system_specs", "math",
            "food_tea", "friendship", "hobbies", "music_movies", "study_work",
            "emotions_happy", "emotions_sad", "emotions_stressed", "emotions_angry", "emotions_bored",
            "science_space", "tech_ai", "vanie_identity", "vanie", "battery_status", "battery",
            "location_info", "make_call", "send_whatsapp", "send_sms", "app_launch", "launch_app"
        )
        return if (rawIntent in hijackProne) "general" else rawIntent
    }

    private fun buildHonestClarificationReply(analysis: QueryAnalysis): String {
        return if (analysis.language == DetectedLanguage.HINGLISH) {
            if (analysis.isInformationalQuestion) {
                "Is sawaal ka verified answer abhi offline ya free search se nahi mil paya. Behtar aur detailed jawab ke liye AI Brain & API Setup me apni API key add karein, ya sawaal ko thoda clear likhein."
            } else {
                "Main aapki baat poori tarah samajh nahi paayi. Kripya thoda clear likhein ki aap kya poochna ya karwana chahte hain."
            }
        } else {
            if (analysis.isInformationalQuestion) {
                "I couldn't find a verified answer for that via offline or free lookup. Add an AI API key in Chat Controls -> AI Brain & API Setup for full answers, or try rephrasing your question more specifically."
            } else {
                "Could you clarify what you need help with? You can ask a specific question, use a live utility (weather, currency, dictionary), or give a device command."
            }
        }
    }

    private fun executeToolRouteIfEnabled(
        route: ApiRouteCategory,
        query: String,
        settings: ApiSettingsSnapshot
    ): ToolApiResult? {
        return when (route) {
            ApiRouteCategory.WEATHER -> {
                if (!settings.weatherApiEnabled) return null
                toolerApis.fetchWeatherAndAqi(query, preferredCity = learningEngine.getPreferredCity(), includeAqiFocus = false)
            }
            ApiRouteCategory.AIR_QUALITY -> {
                if (!settings.weatherApiEnabled && !settings.toolerApisEnabled) return null
                toolerApis.fetchWeatherAndAqi(query, preferredCity = learningEngine.getPreferredCity(), includeAqiFocus = true)
            }
            ApiRouteCategory.CURRENCY -> if (settings.toolerApisEnabled) toolerApis.fetchCurrencyConversion(query) else null
            ApiRouteCategory.NET_SPEED -> if (settings.toolerApisEnabled) toolerApis.runNetworkSpeedTest() else null
            ApiRouteCategory.IP_GEO -> if (settings.toolerApisEnabled) toolerApis.detectAutoLocationCity() else null
            ApiRouteCategory.DNS_WEB -> if (settings.toolerApisEnabled) toolerApis.lookupDnsAndWebsite(query) else null
            ApiRouteCategory.BARCODE_BOOK -> if (settings.toolerApisEnabled) toolerApis.lookupBarcodeOrIsbn(query) else null
            ApiRouteCategory.DICTIONARY -> if (settings.toolerApisEnabled) toolerApis.lookupDictionaryDefinition(query) else null
            ApiRouteCategory.RADIO -> if (settings.toolerApisEnabled) toolerApis.searchRadioStations(query) else null
            ApiRouteCategory.TECH_NEWS -> if (settings.toolerApisEnabled) toolerApis.fetchTechHeadlines(query) else null
            ApiRouteCategory.DEVICE_SPECS, ApiRouteCategory.OPEN_QUERY, ApiRouteCategory.NONE -> null
        }
    }

    private fun runRankedFreeKnowledgeFallbacks(
        analysis: QueryAnalysis,
        settings: ApiSettingsSnapshot
    ): AgentResolution? {
        val searchQuery = when {
            analysis.queryKind == QueryKind.FOLLOW_UP && !analysis.followUpTopic.isNullOrBlank() ->
                analysis.followUpTopic
            analysis.searchTopic.isNotBlank() -> analysis.searchTopic
            else -> analysis.effectiveQuery
        }
        if (searchQuery.isBlank()) return null

        // Structured factual questions (PM, President, CEO, Capital, Founder) always prioritize Wikidata + Multi-Candidate Wikipedia
        if (analysis.knowledgeIntent in setOf(
                KnowledgeIntent.WHO_OFFICEHOLDER,
                KnowledgeIntent.WHO_FOUNDER,
                KnowledgeIntent.CAPITAL_OF
            ) && (settings.toolerApisEnabled || settings.webFallbackEnabled)
        ) {
            val smartRes = toolerApis.searchSmartKnowledge(analysis.effectiveQuery)
            learningEngine.recordApiOutcome(smartRes.apiId, smartRes.success, smartRes.latencyMs)
            if (smartRes.success && smartRes.reply.isNotBlank()) {
                if (settings.selfLearningEnabled) {
                    learningEngine.learnSuccessfulAnswer(analysis.rawQuery, smartRes.reply, "web_api")
                }
                return AgentResolution(
                    responseText = smartRes.reply,
                    intent = "web_api",
                    confidence = 0.90f,
                    sourceTag = "web_api",
                    apiUsed = smartRes.apiId
                )
            }
        }

        val ranked = learningEngine.rankCandidatesBySelfScore(listOf("ddg_instant", "wiki_specs"))
        for (candidate in ranked) {
            if (candidate == "ddg_instant" && settings.webFallbackEnabled) {
                val start = System.currentTimeMillis()
                val res = onlineClient.fetchInstantKnowledge(searchQuery)
                val lat = System.currentTimeMillis() - start
                learningEngine.recordApiOutcome("ddg_instant", res.success, lat)
                if (res.success && res.reply.isNotBlank()) {
                    if (settings.selfLearningEnabled && analysis.queryKind != QueryKind.FOLLOW_UP) {
                        learningEngine.learnSuccessfulAnswer(analysis.rawQuery, res.reply, "web_api")
                    }
                    return AgentResolution(
                        responseText = res.reply,
                        intent = "web_api",
                        confidence = 0.86f,
                        sourceTag = "web_api",
                        apiUsed = "ddg_instant"
                    )
                }
            } else if (candidate == "wiki_specs" && (settings.toolerApisEnabled || settings.webFallbackEnabled)) {
                val res = toolerApis.searchSmartKnowledge(analysis.effectiveQuery)
                learningEngine.recordApiOutcome(res.apiId, res.success, res.latencyMs)
                if (res.success && res.reply.isNotBlank()) {
                    if (settings.selfLearningEnabled && analysis.queryKind != QueryKind.FOLLOW_UP) {
                        learningEngine.learnSuccessfulAnswer(analysis.rawQuery, res.reply, "web_api")
                    }
                    return AgentResolution(
                        responseText = res.reply,
                        intent = "web_api",
                        confidence = 0.85f,
                        sourceTag = "web_api",
                        apiUsed = res.apiId
                    )
                }
            }
        }
        return null
    }

    companion object {
        private val escalatableIntents = setOf("general", "weather", "science_space", "tech_ai", "study_work")
        private val verifiedLocalUtilityIntents = setOf("math", "conversion", "time", "date", "day_night_phase", "age_calc")
        private val cacheableToolRoutes = setOf(ApiRouteCategory.DICTIONARY, ApiRouteCategory.BARCODE_BOOK, ApiRouteCategory.DNS_WEB, ApiRouteCategory.DEVICE_SPECS)

        fun classifyApiRoute(query: String, offlineIntent: String): ApiRouteCategory {
            val lower = query.lowercase(Locale.US).trim()

            if (Regex("\\b(aqi|air quality|pm2\\.?5|pm10|pollution|smog|hawa kaisi)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.AIR_QUALITY
            }
            if (offlineIntent == "weather" || Regex("\\b(weather|mausam|mosam|rain|barish|temperature|humidity|forecast)\\b").containsMatchIn(lower)) {
                if (!Regex("\\b(acid rain|weathering)\\b").containsMatchIn(lower)) {
                    return ApiRouteCategory.WEATHER
                }
            }
            if (Regex("\\b(usd|inr|eur|gbp|jpy|aed|currency|exchange rate|dollar rate|forex|dollar to|rupee to|euro to|pound to)\\b").containsMatchIn(lower) ||
                Regex("\\d+\\s*(dollars?|rupees?|rupay|euros?|pounds?|yen|dirhams?|usd|inr|eur|gbp|aed)").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.CURRENCY
            }
            if (Regex("\\b(speed test|internet speed|wifi speed|download speed|bandwidth|ping test|mbps|net speed)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.NET_SPEED
            }
            if (Regex("\\b(my ip|public ip|ip address|isp info|mera ip)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.IP_GEO
            }
            if ((Regex("\\b(dns|whois|check|website|site|domain|analyze|status)\\b").containsMatchIn(lower) &&
                    Regex("(?i)[a-z0-9-]+\\.[a-z]{2,}").containsMatchIn(lower))
            ) {
                return ApiRouteCategory.DNS_WEB
            }
            if (Regex("\\b(barcode|upc|ean|isbn|product lookup)\\b").containsMatchIn(lower) && Regex("\\d{8,14}").containsMatchIn(lower) ||
                Regex("^\\s*(?:isbn[:\\s]*)?\\d{10,13}\\s*$").matches(lower)
            ) {
                return ApiRouteCategory.BARCODE_BOOK
            }
            if (Regex("^(?:define|meaning of|definition of)\\s+[a-z-]+").containsMatchIn(lower) ||
                Regex("\\b(dictionary|ka matlab|word meaning)\\b").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.DICTIONARY
            }
            if (Regex("\\b(radio station|fm station|internet radio|live radio|radio channels?)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.RADIO
            }
            if (Regex("\\b(tech news|trending tech|hacker news|latest tech headlines|tech headlines)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.TECH_NEWS
            }
            if (Regex("\\b(specs|specification|processor|chipset|ram|antutu|snapdragon|dimensity)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.DEVICE_SPECS
            }
            return ApiRouteCategory.OPEN_QUERY
        }

        fun asksForAdviceOrSynthesis(lower: String): Boolean {
            return Regex("\\b(should i|wear|carry|umbrella|advise|advice|suggest|outfit|safe|good time|explain|why|kya pehnu|jaana chahiye)\\b").containsMatchIn(lower)
        }
    }
}
