package com.vanie.ai.brain

import com.vanie.ai.api.ApiProvider
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.api.ChatHistoryTurn
import com.vanie.ai.api.ToolApiResult
import com.vanie.ai.api.ToolerApiSuite
import com.vanie.ai.api.VanieOnlineApiClient
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.nlp.NlpResult
import com.vanie.ai.python.VaniePythonBridge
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
    val sourceTag: String = "offline_npu",
    val apiUsed: String = "local_npu"
)

/**
 * Autonomous backend planner that decides per query between:
 * - Self-learned custom rules & fact memory (offline zero-latency)
 * - Offline device/NLP execution
 * - Tooler live API suite (Weather + AQI, Currency FX, Speed Test, IP Geo, DNS/Web, Barcode/ISBN, Dictionary, Radio, Specs)
 * - Multi-provider Online AI (personalized with learned user profile + live API tool telemetry)
 * - Free self-ranked knowledge fallbacks (Wikipedia Search/REST + DuckDuckGo)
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
        nluActionResolver: (String) -> ActionCommand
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

        // 3. Offline Hardware / Telephony Action Commands always execute locally at zero latency
        if (offlineNlp.actionCommand != ActionCommand.NONE) {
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

        // 4. Autonomous API Route Pre-Classification
        val route = classifyApiRoute(clean, offlineNlp.intent)
        val isDedicatedToolRoute = route in setOf(
            ApiRouteCategory.AIR_QUALITY,
            ApiRouteCategory.WEATHER,
            ApiRouteCategory.CURRENCY,
            ApiRouteCategory.NET_SPEED,
            ApiRouteCategory.IP_GEO,
            ApiRouteCategory.DNS_WEB,
            ApiRouteCategory.BARCODE_BOOK,
            ApiRouteCategory.DICTIONARY,
            ApiRouteCategory.RADIO
        )

        // 5. Deterministic Local Reasoning (math, unit conversions, time, date, social chit-chat)
        if (!isDedicatedToolRoute && offlineNlp.intent !in escalatableIntents) {
            learningEngine.recordApiOutcome("offline_npu", true, 3L)
            return AgentResolution(
                responseText = offlineNlp.responseText,
                intent = offlineNlp.intent,
                confidence = offlineNlp.confidence,
                sourceTag = "offline_npu",
                apiUsed = "offline_npu"
            )
        }

        val providerEnum = ApiProvider.fromId(settings.provider)
        val hasAiCredentials = settings.onlineAiEnabled &&
            (settings.apiKey.isNotBlank() || providerEnum == ApiProvider.CUSTOM)
        val personalCtx = if (settings.autoPersonalizeEnabled) learningEngine.getPersonalContextPrompt() else ""

        // Special offline-capable Tooler API: Currency FX works offline via cached rates even without internet
        if (route == ApiRouteCategory.CURRENCY && settings.toolerApisEnabled && !hasInternet) {
            val cachedFx = toolerApis.fetchCurrencyConversion(clean)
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
            val toolResult = executeToolRouteIfEnabled(route, clean, settings)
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
                        // Ground Online AI in live Tooler telemetry for personalized advice (e.g., outfit for weather, AQI advice)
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

            // 6. Open Questions / Coding / Device Specs / General Knowledge -> Personalized Online AI + Free Fallbacks
            if (hasAiCredentials) {
                var optionalGrounding = ""
                if (route == ApiRouteCategory.DEVICE_SPECS && settings.toolerApisEnabled) {
                    val specRes = toolerApis.searchWikipediaTopic(clean)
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
                    val cmd = VaniePythonBridge.resolveExactActionTag(aiRes.action)
                    if (settings.selfLearningEnabled && cmd == ActionCommand.NONE) {
                        learningEngine.learnSuccessfulAnswer(clean, aiRes.reply, "online_ai")
                    }
                    return AgentResolution(
                        responseText = aiRes.reply,
                        intent = "online_ai",
                        confidence = 0.96f,
                        actionCommand = cmd,
                        targetName = aiRes.targetName,
                        messageBody = aiRes.messageBody,
                        sourceTag = "online_ai",
                        apiUsed = "online_ai"
                    )
                }

                // Online AI errored -> try free web fallbacks before surfacing error
                if (settings.webFallbackEnabled) {
                    val freeAns = runRankedFreeKnowledgeFallbacks(clean, settings)
                    if (freeAns != null) return freeAns
                }

                if (!aiRes.error.isNullOrBlank() && offlineNlp.intent == "general") {
                    return AgentResolution(
                        responseText = "⚠️ ${aiRes.error}\n\n${offlineNlp.responseText}",
                        intent = "general",
                        confidence = 0.5f,
                        sourceTag = "offline_npu",
                        apiUsed = "offline_fallback"
                    )
                }
            } else if (settings.webFallbackEnabled || settings.toolerApisEnabled) {
                val freeAns = runRankedFreeKnowledgeFallbacks(clean, settings)
                if (freeAns != null) return freeAns
            }
        }

        // 7. Offline Learned Memory Recall (answers previously learned questions even offline!)
        val learnedRecall = learningEngine.recallLearnedAnswer(clean)
        if (learnedRecall != null) {
            val personalized = learningEngine.personalizeReply(
                learnedRecall.answer,
                "learned_memory",
                settings.autoPersonalizeEnabled
            )
            return AgentResolution(
                responseText = "$personalized\n\n_(Recalled offline from VANIE Self-Learning Brain 🧠)_",
                intent = "learned_recall",
                confidence = 0.88f,
                sourceTag = "learned_memory",
                apiUsed = "learned_memory"
            )
        }

        return AgentResolution(
            responseText = offlineNlp.responseText,
            intent = offlineNlp.intent,
            confidence = offlineNlp.confidence,
            sourceTag = "offline_npu",
            apiUsed = "offline_npu"
        )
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
            ApiRouteCategory.DEVICE_SPECS, ApiRouteCategory.OPEN_QUERY, ApiRouteCategory.NONE -> null
        }
    }

    private fun runRankedFreeKnowledgeFallbacks(query: String, settings: ApiSettingsSnapshot): AgentResolution? {
        val ranked = learningEngine.rankCandidatesBySelfScore(listOf("ddg_instant", "wiki_specs"))
        for (candidate in ranked) {
            if (candidate == "ddg_instant" && settings.webFallbackEnabled) {
                val start = System.currentTimeMillis()
                val res = onlineClient.fetchInstantKnowledge(query)
                val lat = System.currentTimeMillis() - start
                learningEngine.recordApiOutcome("ddg_instant", res.success, lat)
                if (res.success && res.reply.isNotBlank()) {
                    if (settings.selfLearningEnabled) {
                        learningEngine.learnSuccessfulAnswer(query, res.reply, "web_api")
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
                val res = toolerApis.searchWikipediaTopic(query)
                learningEngine.recordApiOutcome(res.apiId, res.success, res.latencyMs)
                if (res.success && res.reply.isNotBlank()) {
                    if (settings.selfLearningEnabled) {
                        learningEngine.learnSuccessfulAnswer(query, res.reply, "web_api")
                    }
                    return AgentResolution(
                        responseText = res.reply,
                        intent = "web_api",
                        confidence = 0.85f,
                        sourceTag = "web_api",
                        apiUsed = "wiki_specs"
                    )
                }
            }
        }
        return null
    }

    companion object {
        private val escalatableIntents = setOf("general", "weather", "science_space", "tech_ai", "study_work")
        private val cacheableToolRoutes = setOf(ApiRouteCategory.DICTIONARY, ApiRouteCategory.BARCODE_BOOK, ApiRouteCategory.DNS_WEB, ApiRouteCategory.DEVICE_SPECS)

        fun classifyApiRoute(query: String, offlineIntent: String): ApiRouteCategory {
            val lower = query.lowercase(Locale.US).trim()

            if (Regex("\\b(aqi|air quality|pm2\\.?5|pm10|pollution|smog|hawa kaisi)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.AIR_QUALITY
            }
            if (offlineIntent == "weather" || Regex("\\b(weather|mausam|mosam|rain|barish|temperature|humidity|forecast)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.WEATHER
            }
            if (Regex("\\b(usd|inr|eur|gbp|jpy|aed|currency|exchange rate|dollar rate|forex|dollar to|rupee to|euro to|pound to)\\b").containsMatchIn(lower) ||
                Regex("\\d+\\s*(dollars?|rupees?|rupay|euros?|pounds?|yen|dirhams?|usd|inr|eur|gbp|aed)").containsMatchIn(lower)
            ) {
                return ApiRouteCategory.CURRENCY
            }
            if (Regex("\\b(speed test|internet speed|wifi speed|download speed|bandwidth|ping test|mbps|net speed)\\b").containsMatchIn(lower)) {
                return ApiRouteCategory.NET_SPEED
            }
            if (Regex("\\b(my ip|public ip|ip address|isp info|where am i|mera ip|kahan hoon)\\b").containsMatchIn(lower)) {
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
