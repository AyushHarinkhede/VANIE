package com.vanie.ai.brain

import com.vanie.ai.api.ApiProvider
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.api.ChatHistoryTurn
import com.vanie.ai.api.PlannedActionStep
import com.vanie.ai.api.ToolApiResult
import com.vanie.ai.api.ToolerApiSuite
import com.vanie.ai.api.VanieExtendedApis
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
    CRYPTO,
    NET_SPEED,
    IP_GEO,
    DNS_WEB,
    WEB_READER,
    BARCODE_BOOK,
    FOOD_NUTRITION,
    DICTIONARY,
    WORD_TOOLS,
    TRANSLATE,
    WORLD_TIME,
    HOLIDAYS,
    COUNTRY_INFO,
    RECIPE,
    BOOK_SEARCH,
    MEDIA_INFO,
    SCIENCE_RESEARCH,
    ISS_LIVE,
    ON_THIS_DAY,
    DEV_LOOKUP,
    RADIO,
    TECH_NEWS,
    LIVE_NEWS,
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

        // Pre-classify route so live web/tool queries aren't hijacked by loose offline action matches
        val preRoute = classifyApiRoute(analysis.effectiveQuery, offlineNlp.intent)
        val explicitBrowserCmd = offlineNlp.actionCommand in setOf(ActionCommand.OPEN_URL, ActionCommand.WEB_SEARCH)

        // 4. Offline Hardware / Telephony Actions (guarded so informational questions & tool routes never trigger actions)
        if (offlineNlp.actionCommand != ActionCommand.NONE &&
            !analysis.isInformationalQuestion &&
            (preRoute == ApiRouteCategory.OPEN_QUERY || preRoute == ApiRouteCategory.NONE || explicitBrowserCmd)
        ) {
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
        val isDedicatedToolRoute = route !in setOf(
            ApiRouteCategory.NONE,
            ApiRouteCategory.OPEN_QUERY,
            ApiRouteCategory.DEVICE_SPECS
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

            // 7. Open Questions / Coding / Follow-ups / General Knowledge -> Online AI (with live internet grounding) + Free Fallbacks
            if (hasAiCredentials) {
                val groundingParts = mutableListOf<String>()
                var usedGroundingSource = ""

                if (settings.liveWebGroundingEnabled &&
                    (settings.toolerApisEnabled || settings.webFallbackEnabled) &&
                    shouldFetchInternetGrounding(route, analysis, lower)
                ) {
                    val groundingQuery = when {
                        analysis.queryKind == QueryKind.FOLLOW_UP && !analysis.followUpTopic.isNullOrBlank() ->
                            "${analysis.followUpTopic} ${analysis.effectiveQuery}"
                        analysis.searchTopic.isNotBlank() -> analysis.searchTopic
                        else -> analysis.effectiveQuery
                    }

                    if (analysis.knowledgeIntent in setOf(
                            KnowledgeIntent.WHO_OFFICEHOLDER,
                            KnowledgeIntent.WHO_FOUNDER,
                            KnowledgeIntent.CAPITAL_OF
                        )
                    ) {
                        val smartRes = toolerApis.searchSmartKnowledge(analysis.effectiveQuery)
                        if (smartRes.success && smartRes.rawContextForLlm.isNotBlank()) {
                            learningEngine.recordApiOutcome(smartRes.apiId, true, smartRes.latencyMs)
                            groundingParts.add(smartRes.rawContextForLlm)
                            usedGroundingSource = smartRes.apiId
                        }
                    }

                    val hasExternalSearchKey = settings.effectiveWebSearchProvider().requiresKey &&
                        settings.webSearchApiKey.isNotBlank()
                    val isFresh = isFreshOrTimeSensitiveQuery(lower)
                    if (groundingParts.isEmpty() || isFresh || hasExternalSearchKey) {
                        val webBundle = toolerApis.extended.searchInternetUnified(
                            rawQuery = analysis.effectiveQuery,
                            topicHint = groundingQuery,
                            isFreshQuery = isFresh,
                            settings = settings,
                            onlineClient = onlineClient,
                            includeHindiWikiFallback = analysis.language == DetectedLanguage.HINGLISH
                        )
                        if (webBundle.success && webBundle.groundingContext.isNotBlank()) {
                            learningEngine.recordApiOutcome(webBundle.apiId, true, webBundle.latencyMs)
                            groundingParts.add(webBundle.groundingContext)
                            if (usedGroundingSource.isBlank()) usedGroundingSource = webBundle.apiId
                        }
                    }
                }

                val optionalGrounding = groundingParts.distinct().joinToString("\n\n").take(3800)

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
                    val isTimeSensitive = isFreshOrTimeSensitiveQuery(lower)
                    if (settings.selfLearningEnabled &&
                        !isTimeSensitive &&
                        cmd == ActionCommand.NONE &&
                        steps.isEmpty() &&
                        analysis.queryKind != QueryKind.FOLLOW_UP
                    ) {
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
                        apiUsed = if (optionalGrounding.isNotBlank()) {
                            "online_ai+${usedGroundingSource.ifBlank { "web_grounding" }}"
                        } else "online_ai"
                    )
                }

                // Online AI errored -> try free web fallbacks ONLY when query is genuinely searchable
                if (settings.webFallbackEnabled && (analysis.isSearchableKnowledgeQuery || analysis.isInformationalQuestion)) {
                    val freeAns = runRankedFreeKnowledgeFallbacks(analysis, settings)
                    if (freeAns != null) return freeAns
                }

                if (!aiRes.error.isNullOrBlank()) {
                    val errorFallback = if (!analysis.isInformationalQuestion && analysis.queryKind != QueryKind.FOLLOW_UP) {
                        analysis.directSuggestedReply ?: VanieOfflineChatEngine.generateReply(
                            topic = VanieOfflineChatEngine.detectTopic(clean) ?: OfflineChatTopic.CASUAL_FALLBACK,
                            language = analysis.language,
                            userName = brainProfile.preferredName,
                            userCity = brainProfile.homeCity,
                            history = history
                        )
                    } else {
                        "Cloud AI unavailable (${aiRes.error}). ${buildHonestClarificationReply(analysis)}"
                    }
                    return AgentResolution(
                        responseText = errorFallback,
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

        // 9. Rich offline daily chat for casual conversation + honest clarification for unresolved info queries
        val fallbackReply = when {
            analysis.directSuggestedReply != null -> analysis.directSuggestedReply
            analysis.queryKind == QueryKind.OPEN_CHAT || analysis.queryKind == QueryKind.CONVERSATIONAL -> {
                val dailyTopic = VanieOfflineChatEngine.detectTopic(clean) ?: OfflineChatTopic.CASUAL_FALLBACK
                VanieOfflineChatEngine.generateReply(
                    topic = dailyTopic,
                    language = analysis.language,
                    userName = brainProfile.preferredName,
                    userCity = brainProfile.homeCity,
                    history = history
                )
            }
            analysis.isInformationalQuestion || analysis.queryKind == QueryKind.FOLLOW_UP -> {
                buildHonestClarificationReply(analysis)
            }
            else -> offlineNlp.responseText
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
            ApiRouteCategory.CRYPTO -> if (settings.toolerApisEnabled) toolerApis.extended.fetchCryptoPrice(query) else null
            ApiRouteCategory.NET_SPEED -> if (settings.toolerApisEnabled) toolerApis.runNetworkSpeedTest() else null
            ApiRouteCategory.IP_GEO -> if (settings.toolerApisEnabled) toolerApis.detectAutoLocationCity() else null
            ApiRouteCategory.DNS_WEB -> if (settings.toolerApisEnabled) toolerApis.lookupDnsAndWebsite(query) else null
            ApiRouteCategory.WEB_READER -> if (settings.toolerApisEnabled || settings.webFallbackEnabled) toolerApis.extended.fetchWebpageContent(query) else null
            ApiRouteCategory.BARCODE_BOOK -> if (settings.toolerApisEnabled) toolerApis.lookupBarcodeOrIsbn(query) else null
            ApiRouteCategory.FOOD_NUTRITION -> if (settings.toolerApisEnabled) toolerApis.searchFoodNutrition(query) else null
            ApiRouteCategory.DICTIONARY -> if (settings.toolerApisEnabled) toolerApis.lookupDictionaryDefinition(query) else null
            ApiRouteCategory.WORD_TOOLS -> if (settings.toolerApisEnabled) toolerApis.extended.fetchWordSynonymsOrAntonyms(query) else null
            ApiRouteCategory.TRANSLATE -> if (settings.toolerApisEnabled) toolerApis.extended.translateText(query) else null
            ApiRouteCategory.WORLD_TIME -> if (settings.toolerApisEnabled) toolerApis.extended.fetchWorldTime(query) else null
            ApiRouteCategory.HOLIDAYS -> if (settings.toolerApisEnabled) toolerApis.extended.fetchPublicHolidays(query) else null
            ApiRouteCategory.COUNTRY_INFO -> if (settings.toolerApisEnabled) toolerApis.extended.fetchCountryInfo(query) else null
            ApiRouteCategory.RECIPE -> if (settings.toolerApisEnabled) toolerApis.extended.fetchRecipe(query) else null
            ApiRouteCategory.BOOK_SEARCH -> if (settings.toolerApisEnabled) toolerApis.extended.searchBooks(query) else null
            ApiRouteCategory.MEDIA_INFO -> if (settings.toolerApisEnabled) toolerApis.extended.searchEntertainment(query) else null
            ApiRouteCategory.SCIENCE_RESEARCH -> if (settings.toolerApisEnabled) toolerApis.extended.searchResearchPapers(query) else null
            ApiRouteCategory.ISS_LIVE -> if (settings.toolerApisEnabled) toolerApis.extended.fetchIssLocation() else null
            ApiRouteCategory.ON_THIS_DAY -> if (settings.toolerApisEnabled) toolerApis.extended.fetchOnThisDay() else null
            ApiRouteCategory.DEV_LOOKUP -> if (settings.toolerApisEnabled) toolerApis.extended.searchGitHubAndPackages(query) else null
            ApiRouteCategory.RADIO -> if (settings.toolerApisEnabled) toolerApis.searchRadioStations(query) else null
            ApiRouteCategory.TECH_NEWS -> if (settings.toolerApisEnabled) toolerApis.fetchTechHeadlines(query) else null
            ApiRouteCategory.LIVE_NEWS -> if (settings.toolerApisEnabled || settings.webFallbackEnabled) toolerApis.extended.fetchLiveNews(query) else null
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

        val lower = analysis.effectiveQuery.lowercase(Locale.US)
        val hasExternalSearchKey = settings.effectiveWebSearchProvider().requiresKey &&
            settings.webSearchApiKey.isNotBlank()
        val isFresh = isFreshOrTimeSensitiveQuery(lower)

        // 1. Structured factual questions (PM, President, CEO, Capital, Founder) prioritize Wikidata + Multi-Candidate Wikipedia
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

        // 2. External Web Search API (Tavily / Serper / Brave) or Fresh/Current-Events Internet Search
        if ((hasExternalSearchKey || isFresh) && settings.webFallbackEnabled) {
            val unified = toolerApis.extended.searchInternetUnified(
                rawQuery = analysis.effectiveQuery,
                topicHint = searchQuery,
                isFreshQuery = isFresh,
                settings = settings,
                onlineClient = onlineClient,
                includeHindiWikiFallback = analysis.language == DetectedLanguage.HINGLISH
            )
            learningEngine.recordApiOutcome(unified.apiId, unified.success, unified.latencyMs)
            if (unified.success && unified.formattedAnswer.isNotBlank()) {
                if (settings.selfLearningEnabled && !isFresh && analysis.queryKind != QueryKind.FOLLOW_UP) {
                    learningEngine.learnSuccessfulAnswer(analysis.rawQuery, unified.formattedAnswer, "web_api")
                }
                return AgentResolution(
                    responseText = unified.formattedAnswer,
                    intent = "web_api",
                    confidence = 0.90f,
                    sourceTag = "web_api",
                    apiUsed = unified.apiId
                )
            }
        }

        // 3. Self-scored DDG Instant + Wikipedia ranked knowledge lookup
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

        // 4. Final Multi-Source Web Aggregator fallback (Hindi Wikipedia + Google News RSS + OpenAlex)
        if (settings.webFallbackEnabled) {
            val unified = toolerApis.extended.searchInternetUnified(
                rawQuery = analysis.effectiveQuery,
                topicHint = searchQuery,
                isFreshQuery = false,
                settings = settings,
                onlineClient = onlineClient,
                includeHindiWikiFallback = analysis.language == DetectedLanguage.HINGLISH
            )
            learningEngine.recordApiOutcome(unified.apiId, unified.success, unified.latencyMs)
            if (unified.success && unified.formattedAnswer.isNotBlank()) {
                return AgentResolution(
                    responseText = unified.formattedAnswer,
                    intent = "web_api",
                    confidence = 0.84f,
                    sourceTag = "web_api",
                    apiUsed = unified.apiId
                )
            }
        }
        return null
    }

    companion object {
        private val escalatableIntents = setOf("general", "weather", "science_space", "tech_ai", "study_work", "food_tea")
        private val verifiedLocalUtilityIntents = setOf("math", "conversion", "time", "date", "day_night_phase", "age_calc")
        private val cacheableToolRoutes = setOf(
            ApiRouteCategory.DICTIONARY,
            ApiRouteCategory.WORD_TOOLS,
            ApiRouteCategory.BARCODE_BOOK,
            ApiRouteCategory.FOOD_NUTRITION,
            ApiRouteCategory.DNS_WEB,
            ApiRouteCategory.COUNTRY_INFO,
            ApiRouteCategory.BOOK_SEARCH,
            ApiRouteCategory.RECIPE,
            ApiRouteCategory.DEVICE_SPECS
        )

        fun isFreshOrTimeSensitiveQuery(lower: String): Boolean {
            return Regex(
                "\\b(today|todays|today's|latest|current|currently|right now|recent|recently|live|" +
                    "2025|2026|2027|news|headlines|price|rate|score|winner|won|beat|election|ipo|stock|" +
                    "share price|gold rate|silver rate|launch|launched|released|update|updates|aaj|abhi|" +
                    "taza|naya|nayi|khabar|match|points table|standings|results?|trending|happening)\\b"
            ).containsMatchIn(lower)
        }

        fun shouldFetchInternetGrounding(
            route: ApiRouteCategory,
            analysis: QueryAnalysis,
            lower: String
        ): Boolean {
            if (route == ApiRouteCategory.DEVICE_SPECS) return true
            if (analysis.knowledgeIntent in setOf(
                    KnowledgeIntent.WHO_OFFICEHOLDER,
                    KnowledgeIntent.WHO_FOUNDER,
                    KnowledgeIntent.CAPITAL_OF
                )
            ) {
                return true
            }

            // Skip internet search for pure coding, drafting, or creative prompts
            val isPureCodeOrCreative = Regex(
                "\\b(write (?:a |me )?(?:code|script|function|program|class|sql|regex|essay|poem|story|email|letter|caption|bio|message)|" +
                    "debug|fix this|refactor|code in|python code|kotlin code|java code|javascript|html|css|" +
                    "study plan|routine|motivate me|tell me a joke|riddle)\\b"
            ).containsMatchIn(lower)
            if (isPureCodeOrCreative && !isFreshOrTimeSensitiveQuery(lower)) {
                return false
            }

            if (isFreshOrTimeSensitiveQuery(lower)) return true
            return analysis.queryKind == QueryKind.FOLLOW_UP ||
                (analysis.isInformationalQuestion && analysis.isSearchableKnowledgeQuery)
        }

        fun classifyApiRoute(query: String, offlineIntent: String): ApiRouteCategory {
            val lower = query.lowercase(Locale.US).trim()

            // Explicit webpage reading / summarizing via URL
            if (Regex("(?i)https?://[^\\s]+").containsMatchIn(query) &&
                !Regex("^(?:open url|open website|launch)\\b").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.WEB_READER
            }
            if ((Regex("\\b(dns|whois|ip of|records? of)\\b").containsMatchIn(lower) ||
                    Regex("\\b(check|analyze|status)\\b").containsMatchIn(lower)) &&
                Regex("(?i)[a-z0-9-]+\\.[a-z]{2,}").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.DNS_WEB
            }
            if (Regex("\\b(summarize|read|scrape|fetch|what is on)\\b").containsMatchIn(lower) &&
                Regex("(?i)[a-z0-9-]+\\.[a-z]{2,}").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.WEB_READER
            }

            if (Regex("\\b(aqi|air quality|pm2\\.?5|pm10|pollution|smog|hawa kaisi)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.AIR_QUALITY
            }
            if (offlineIntent == "weather" || Regex("\\b(weather|mausam|mosam|rain|barish|temperature|humidity|forecast)\\b").containsMatchIn(lower)) {
                if (!Regex("\\b(acid rain|weathering)\\b").containsMatchIn(lower)) {
                    return ApiRouteCategory.WEATHER
                }
            }

            // Live Crypto Prices (distinguish live price vs conceptual "what is bitcoin")
            val mentionsCrypto = Regex("\\b(bitcoin|btc|ethereum|eth|solana|sol|dogecoin|doge|ripple|xrp|cardano|ada|binance|bnb|toncoin|litecoin|ltc|shiba|polkadot|crypto|cryptocurrency)\\b")
                .containsMatchIn(lower)
            val asksPriceOrMarket = Regex("\\b(price|rate|value|worth|usd|inr|today|live|current|market|kitna|kya chal|check)\\b")
                .containsMatchIn(lower)
            if (mentionsCrypto && (asksPriceOrMarket || !Regex("^(?:what is|explain|how does|define)\\b").containsMatchIn(lower))) {
                return ApiRouteCategory.CRYPTO
            }

            // Currency Conversion (avoid capturing conceptual "what is forex / explain how exchange rate works")
            val isCurrencyConceptual = Regex(
                "^(?:what is|what are|explain|how does|how do|why|define|describe)\\b.*\\b(?:currency|forex|exchange rate)\\b"
            ).containsMatchIn(lower) && !Regex("\\b(?:usd|inr|eur|gbp|jpy|aed)\\s+to\\s+").containsMatchIn(lower)
            if (!isCurrencyConceptual &&
                (Regex("\\b(usd|inr|eur|gbp|jpy|aed|currency|exchange rate|dollar rate|forex|dollar to|rupee to|euro to|pound to)\\b").containsMatchIn(lower) ||
                    Regex("\\d+\\s*(dollars?|rupees?|rupay|euros?|pounds?|yen|dirhams?|usd|inr|eur|gbp|aed)").containsMatchIn(lower))
            ) {
                return ApiRouteCategory.CURRENCY
            }

            if (Regex("\\b(speed test|internet speed|wifi speed|download speed|bandwidth|ping test|mbps|net speed)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.NET_SPEED
            }
            if (Regex("\\b(my ip|public ip|ip address|isp info|mera ip)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.IP_GEO
            }
            if ((Regex("\\b(barcode|upc|ean|isbn|product lookup)\\b").containsMatchIn(lower) && Regex("\\d{8,14}").containsMatchIn(lower)) ||
                Regex("^\\s*(?:isbn[:\\s]*)?\\d{10,13}\\s*$").matches(lower)
            ) {
                return ApiRouteCategory.BARCODE_BOOK
            }
            if (Regex("\\b(calories in|nutrition of|nutritional value|protein in|carbs in|sugar in)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.FOOD_NUTRITION
            }
            if (VanieExtendedApis.parseTranslationRequest(query) != null) {
                return ApiRouteCategory.TRANSLATE
            }
            if (Regex("\\b(synonyms? of|antonyms? of|opposite of|rhym(?:e|es|ing) (?:with|of|for))\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.WORD_TOOLS
            }
            if (Regex("^(?:define|meaning of|definition of)\\s+[a-z-]+").containsMatchIn(lower) ||
                Regex("\\b(dictionary|ka matlab|word meaning)\\b").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.DICTIONARY
            }
            if (Regex("\\b(current|local|live|what|kya)?\\s*time\\s+(in|at|of)\\s+[a-z]").containsMatchIn(lower) ||
                Regex("\\b[a-z]+\\s+(?:me|mein)\\s+(?:abhi\\s+)?(?:kitne\\s+baje|time\\s+kya)\\b").containsMatchIn(lower) ||
                Regex("\\bworld time\\b").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.WORLD_TIME
            }
            if (Regex("\\b(public holidays?|upcoming holidays?|holidays? in|national holidays?)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.HOLIDAYS
            }
            if (Regex("\\b(iss location|where is (?:the )?iss|international space station|iss right now)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.ISS_LIVE
            }
            if (Regex("\\b(today in history|on this day|aaj ke din.*itihas|historical events today)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.ON_THIS_DAY
            }
            if (Regex("\\b(tech news|trending tech|hacker news|latest tech headlines|tech headlines)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.TECH_NEWS
            }
            if (Regex("\\b(latest news|breaking news|today'?s news|top news|live news|news headlines|aaj ki khabar|taza khabar|samachar|space news|nasa news|isro news|cricket news|india news|world news|tech updates?)\\b").containsMatchIn(lower) ||
                Regex("^news\\s+(?:about|on|for|in)\\s+").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.LIVE_NEWS
            }
            if (Regex("\\b(recipe|recipes|how to cook|banane ki recipe|banane ka tarika|ingredients (?:of|for))\\b").containsMatchIn(lower) ||
                (Regex("\\bhow to make\\b").containsMatchIn(lower) &&
                    !Regex("\\b(money|friends|app|website|video|resume|pdf|account|call)\\b").containsMatchIn(lower))
            ) {
                return ApiRouteCategory.RECIPE
            }
            if (Regex("\\b(research papers?|arxiv|academic papers?|scientific papers?|latest study on)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.SCIENCE_RESEARCH
            }
            if (Regex("\\b(github repo|github repository|github repositories|pypi|pip package|npm package|npmjs)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.DEV_LOOKUP
            }
            if (Regex("\\b(?:books?|novels?)\\s+(?:on|by|about|like|for)\\b").containsMatchIn(lower) ||
                Regex("\\b(book summary|recommend books?|suggest books?)\\b").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.BOOK_SEARCH
            }
            if (Regex("\\b(?:tv show|tv series|web series|anime|movie|film)\\s+(?:rating|cast|plot|summary|episodes?|about)\\b").containsMatchIn(lower) ||
                Regex("^(?:anime|tv show|web series)\\s+[a-z0-9]").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.MEDIA_INFO
            }
            if (Regex("\\b(population|currency|languages?|area|timezones?)\\s+(?:of|in)\\s+[a-z]").containsMatchIn(lower) ||
                Regex("\\bcountry info\\b").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.COUNTRY_INFO
            }
            if (Regex("\\b(radio station|fm station|internet radio|live radio|radio channels?)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.RADIO
            }
            if (Regex("\\b(specs|specification|processor|chipset|ram|antutu|snapdragon|dimensity)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.DEVICE_SPECS
            }
            return ApiRouteCategory.OPEN_QUERY
        }

        fun asksForAdviceOrSynthesis(lower: String): Boolean {
            return Regex(
                "\\b(should i|wear|carry|umbrella|advise|advice|suggest|outfit|safe|good time|" +
                    "explain|why|compare|comparison|summarize|summary|analyze|review|tips|plan|" +
                    "meaning with example|example|in hindi|in hinglish|hindi me|hinglish me|" +
                    "detail me|kya pehnu|jaana chahiye)\\b"
            ).containsMatchIn(lower)
        }
    }
}
