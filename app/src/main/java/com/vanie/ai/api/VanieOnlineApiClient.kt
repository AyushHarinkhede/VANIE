package com.vanie.ai.api

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.vanie.ai.nlp.VanieQueryUnderstanding
import com.vanie.ai.util.VanieResponseFormatter
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class HttpResponseData(
    val statusCode: Int,
    val body: String,
    val error: String? = null
)

data class ChatHistoryTurn(
    val role: String,
    val text: String
)

data class PlannedActionStep(
    val action: String,
    val target: String? = null,
    val message: String? = null,
    val delayAfterMs: Long = 380L
)

data class OnlineAiResult(
    val success: Boolean,
    val reply: String,
    val action: String = "NONE",
    val targetName: String? = null,
    val messageBody: String? = null,
    val steps: List<PlannedActionStep> = emptyList(),
    val source: String = "online_ai",
    val error: String? = null
)

data class ApiTestResult(
    val ok: Boolean,
    val provider: String,
    val model: String,
    val message: String,
    val latencyMs: Long = 0L
)

data class WebSearchSnippet(
    val title: String,
    val snippet: String,
    val url: String = "",
    val sourceName: String = ""
)

data class WebSearchApiResponse(
    val success: Boolean,
    val providerLabel: String,
    val directAnswer: String = "",
    val snippets: List<WebSearchSnippet> = emptyList(),
    val latencyMs: Long = 0L,
    val error: String? = null
)

fun interface HttpTransport {
    fun execute(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String?
    ): HttpResponseData
}

class VanieOnlineApiClient(
    context: Context? = null,
    private val transport: HttpTransport = defaultHttpTransport
) {
    private val appContext = context?.applicationContext

    fun isNetworkAvailable(): Boolean {
        val ctx = appContext ?: return false
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            false
        }
    }

    fun queryOnlineAi(
        query: String,
        settings: ApiSettingsSnapshot,
        history: List<ChatHistoryTurn> = emptyList(),
        deviceContextSummary: String = "",
        personalizationContext: String = "",
        toolGroundingContext: String = ""
    ): OnlineAiResult {
        if (!settings.onlineAiEnabled) {
            return OnlineAiResult(false, "", error = "Online AI API is disabled in API Setup.")
        }
        val provider = ApiProvider.fromId(settings.provider)
        if (provider != ApiProvider.CUSTOM && settings.apiKey.isBlank()) {
            return OnlineAiResult(false, "", error = "No API key configured for ${provider.displayName}.")
        }
        if (provider == ApiProvider.CUSTOM && settings.effectiveBaseUrl().isBlank()) {
            return OnlineAiResult(false, "", error = "Custom API base URL is empty.")
        }

        val startMs = System.currentTimeMillis()
        val systemPrompt = buildSystemPrompt(
            deviceContextSummary = deviceContextSummary,
            extraPrompt = settings.systemPromptExtra,
            personalizationContext = personalizationContext,
            toolGroundingContext = toolGroundingContext
        )
        val response = dispatchChatRequest(provider, settings, systemPrompt, history, query)
        val elapsed = System.currentTimeMillis() - startMs

        if (response.statusCode !in 200..299) {
            val apiError = extractApiError(response.body).ifBlank {
                response.error ?: "HTTP ${response.statusCode}"
            }
            return OnlineAiResult(
                success = false,
                reply = "",
                error = "${provider.displayName} API error ($apiError)"
            )
        }

        val rawText = extractModelText(provider, response.body)
        if (rawText.isBlank()) {
            return OnlineAiResult(
                success = false,
                reply = "",
                error = "${provider.displayName} returned an empty response (${elapsed}ms)."
            )
        }

        val parsed = parseStructuredAiResponse(rawText, source = "online_ai")
        if (provider == ApiProvider.PERPLEXITY && parsed.success) {
            val citations = extractPerplexityCitations(response.body)
            if (citations.isNotEmpty() && !parsed.reply.contains("Sources:", ignoreCase = true)) {
                val cleanSources = citations.take(3).joinToString(", ") { url ->
                    extractDomainHostLabel(url)
                }
                if (cleanSources.isNotBlank()) {
                    return parsed.copy(reply = "${parsed.reply}\n\nSources: $cleanSources")
                }
            }
        }
        return parsed
    }

    fun executeWebSearchApi(query: String, settings: ApiSettingsSnapshot): WebSearchApiResponse {
        val searchProvider = settings.effectiveWebSearchProvider()
        val key = settings.webSearchApiKey.trim()
        if (!searchProvider.requiresKey || key.isBlank()) {
            return WebSearchApiResponse(false, searchProvider.displayName, error = "No external search key configured.")
        }

        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return WebSearchApiResponse(false, searchProvider.displayName, error = "Empty query.")
        }

        val start = System.currentTimeMillis()
        val resp = when (searchProvider) {
            WebSearchProvider.TAVILY -> {
                val payload = gson.toJson(
                    mapOf(
                        "api_key" to key,
                        "query" to cleanQuery,
                        "search_depth" to "basic",
                        "include_answer" to true,
                        "max_results" to 5
                    )
                )
                transport.execute(
                    url = "https://api.tavily.com/search",
                    method = "POST",
                    headers = mapOf("Content-Type" to "application/json", "Accept" to "application/json"),
                    body = payload
                )
            }
            WebSearchProvider.SERPER -> {
                val payload = gson.toJson(
                    mapOf(
                        "q" to cleanQuery,
                        "gl" to "in",
                        "hl" to "en",
                        "num" to 5
                    )
                )
                transport.execute(
                    url = "https://google.serper.dev/search",
                    method = "POST",
                    headers = mapOf(
                        "Content-Type" to "application/json",
                        "Accept" to "application/json",
                        "X-API-KEY" to key
                    ),
                    body = payload
                )
            }
            WebSearchProvider.BRAVE -> {
                val url = "https://api.search.brave.com/res/v1/web/search?q=${URLEncoder.encode(cleanQuery, "UTF-8")}&count=5"
                transport.execute(
                    url = url,
                    method = "GET",
                    headers = mapOf(
                        "Accept" to "application/json",
                        "X-Subscription-Token" to key
                    ),
                    body = null
                )
            }
            WebSearchProvider.AUTO_FREE -> {
                return WebSearchApiResponse(false, searchProvider.displayName, error = "Free provider uses ToolerApiSuite.")
            }
        }
        val elapsed = System.currentTimeMillis() - start
        if (resp.statusCode !in 200..299) {
            val apiErr = extractApiError(resp.body).ifBlank { resp.error ?: "HTTP ${resp.statusCode}" }
            return WebSearchApiResponse(false, searchProvider.displayName, latencyMs = elapsed, error = apiErr)
        }

        val parsed = when (searchProvider) {
            WebSearchProvider.TAVILY -> parseTavilySearchResponse(resp.body, elapsed)
            WebSearchProvider.SERPER -> parseSerperSearchResponse(resp.body, elapsed)
            WebSearchProvider.BRAVE -> parseBraveSearchResponse(resp.body, elapsed)
            WebSearchProvider.AUTO_FREE -> null
        }
        return parsed ?: WebSearchApiResponse(
            false,
            searchProvider.displayName,
            latencyMs = elapsed,
            error = "No search results returned."
        )
    }

    fun testApiConnection(settings: ApiSettingsSnapshot): ApiTestResult {
        val provider = ApiProvider.fromId(settings.provider)
        val model = settings.effectiveModel()
        if (provider != ApiProvider.CUSTOM && settings.apiKey.isBlank()) {
            return ApiTestResult(
                ok = false,
                provider = provider.displayName,
                model = model,
                message = "Please enter an API key first."
            )
        }
        if (!isNetworkAvailable()) {
            return ApiTestResult(
                ok = false,
                provider = provider.displayName,
                model = model,
                message = "No active internet connection detected."
            )
        }

        val startMs = System.currentTimeMillis()
        val response = dispatchChatRequest(
            provider = provider,
            settings = settings,
            systemPrompt = "Respond strictly with valid JSON: {\"reply\":\"Connection OK\",\"action\":\"NONE\",\"target\":null,\"message\":null}",
            history = emptyList(),
            userQuery = "Ping connection test"
        )
        val elapsed = System.currentTimeMillis() - startMs

        if (response.statusCode !in 200..299) {
            val err = extractApiError(response.body).ifBlank { response.error ?: "HTTP ${response.statusCode}" }
            return ApiTestResult(false, provider.displayName, model, "Failed: $err", elapsed)
        }

        val text = extractModelText(provider, response.body)
        return if (text.isNotBlank()) {
            val parsed = parseStructuredAiResponse(text)
            ApiTestResult(
                ok = true,
                provider = provider.displayName,
                model = model,
                message = "Connected (${elapsed}ms): ${parsed.reply.take(80)}",
                latencyMs = elapsed
            )
        } else {
            ApiTestResult(false, provider.displayName, model, "Empty reply from API (${elapsed}ms).", elapsed)
        }
    }

    fun fetchLiveWeather(cityQuery: String): OnlineAiResult {
        val cleanCity = extractCityName(cityQuery).ifBlank { "New Delhi" }
        val encodedCity = URLEncoder.encode(cleanCity, "UTF-8")
        val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&format=json"
        val geoResp = transport.execute(geoUrl, "GET", emptyMap(), null)
        if (geoResp.statusCode !in 200..299) {
            return OnlineAiResult(false, "", error = "Weather geocoding failed (${geoResp.statusCode}).")
        }

        val location = parseGeocodingResult(geoResp.body)
            ?: return OnlineAiResult(false, "", error = "Could not find city '$cleanCity' in Open-Meteo.")

        val forecastUrl =
            "https://api.open-meteo.com/v1/forecast?latitude=${location.lat}&longitude=${location.lon}" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto"
        val weatherResp = transport.execute(forecastUrl, "GET", emptyMap(), null)
        if (weatherResp.statusCode !in 200..299) {
            return OnlineAiResult(false, "", error = "Weather forecast fetch failed (${weatherResp.statusCode}).")
        }

        val formatted = parseOpenMeteoForecast(weatherResp.body, location.displayName)
            ?: return OnlineAiResult(false, "", error = "Could not parse weather forecast.")

        return OnlineAiResult(
            success = true,
            reply = formatted,
            action = "NONE",
            source = "weather_api"
        )
    }

    fun fetchInstantKnowledge(query: String): OnlineAiResult {
        val clean = query.trim()
        if (clean.isBlank()) {
            return OnlineAiResult(false, "", error = "Blank query.")
        }

        // 1. Try DuckDuckGo Instant Answer API (free, no key)
        val ddgUrl = "https://api.duckduckgo.com/?q=${URLEncoder.encode(clean, "UTF-8")}&format=json&no_html=1&skip_disambig=1"
        val ddgResp = transport.execute(ddgUrl, "GET", mapOf("Accept" to "application/json"), null)
        if (ddgResp.statusCode in 200..299) {
            val ddgAnswer = parseDuckDuckGoAnswer(ddgResp.body)
            if (!ddgAnswer.isNullOrBlank()) {
                return OnlineAiResult(
                    success = true,
                    reply = ddgAnswer,
                    action = "NONE",
                    source = "web_api"
                )
            }
        }

        // 2. Fallback to Wikipedia REST Summary API (free, no key)
        val topic = cleanTopicForWiki(clean)
        if (topic.isNotBlank() && topic.length >= 3) {
            val wikiSlug = URLEncoder.encode(topic.replace(" ", "_"), "UTF-8").replace("+", "%20")
            val wikiUrl = "https://en.wikipedia.org/api/rest_v1/page/summary/$wikiSlug"
            val wikiResp = transport.execute(wikiUrl, "GET", mapOf("Accept" to "application/json"), null)
            if (wikiResp.statusCode in 200..299) {
                val summary = parseWikipediaSummary(wikiResp.body)
                if (!summary.isNullOrBlank()) {
                    return OnlineAiResult(
                        success = true,
                        reply = summary,
                        action = "NONE",
                        source = "web_api"
                    )
                }
            }
        }

        return OnlineAiResult(false, "", error = "No instant web answer found.")
    }

    private fun dispatchChatRequest(
        provider: ApiProvider,
        settings: ApiSettingsSnapshot,
        systemPrompt: String,
        history: List<ChatHistoryTurn>,
        userQuery: String
    ): HttpResponseData {
        return when (provider) {
            ApiProvider.GEMINI -> {
                val baseUrl = settings.effectiveBaseUrl().trimEnd('/')
                val model = settings.effectiveModel().removePrefix("models/")
                val url = "$baseUrl/models/$model:generateContent?key=${URLEncoder.encode(settings.apiKey.trim(), "UTF-8")}"
                val payload = buildGeminiPayload(systemPrompt, history, userQuery)
                transport.execute(
                    url = url,
                    method = "POST",
                    headers = mapOf("Content-Type" to "application/json"),
                    body = payload
                )
            }
            ApiProvider.ANTHROPIC -> {
                val url = resolveAnthropicMessagesUrl(settings.effectiveBaseUrl())
                val payload = buildAnthropicPayload(settings.effectiveModel(), systemPrompt, history, userQuery)
                transport.execute(
                    url = url,
                    method = "POST",
                    headers = mapOf(
                        "Content-Type" to "application/json",
                        "x-api-key" to settings.apiKey.trim(),
                        "anthropic-version" to "2023-06-01"
                    ),
                    body = payload
                )
            }
            else -> {
                val url = resolveOpenAiCompletionsUrl(settings.effectiveBaseUrl())
                val payload = buildOpenAiPayload(settings.effectiveModel(), systemPrompt, history, userQuery)
                val headers = mutableMapOf("Content-Type" to "application/json")
                if (settings.apiKey.isNotBlank()) {
                    headers["Authorization"] = "Bearer ${settings.apiKey.trim()}"
                }
                if (provider == ApiProvider.OPENROUTER) {
                    headers["HTTP-Referer"] = "https://vanie-ai.local"
                    headers["X-Title"] = "VANIE Android Assistant"
                }
                transport.execute(url = url, method = "POST", headers = headers, body = payload)
            }
        }
    }

    companion object {
        private val gson = Gson()

        val defaultHttpTransport = HttpTransport { urlStr, method, headers, body ->
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 15_000
                    readTimeout = 25_000
                    setRequestProperty("User-Agent", "VANIE-Android-AI/2.0")
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                    if (body != null && (method == "POST" || method == "PUT" || method == "PATCH")) {
                        doOutput = true
                        OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
                            writer.write(body)
                            writer.flush()
                        }
                    }
                }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val respBody = if (stream != null) {
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                } else {
                    ""
                }
                HttpResponseData(code, respBody)
            } catch (e: Exception) {
                HttpResponseData(0, "", e.message ?: "Network error")
            } finally {
                conn?.disconnect()
            }
        }

        fun buildSystemPrompt(
            deviceContextSummary: String,
            extraPrompt: String,
            personalizationContext: String = "",
            toolGroundingContext: String = ""
        ): String {
            val dateLabel = SimpleDateFormat("yyyy-MM-dd (EEEE)", Locale.US).format(Date())
            val extraBlock = if (extraPrompt.isNotBlank()) "\nUser preference: $extraPrompt" else ""
            val ctxBlock = if (deviceContextSummary.isNotBlank()) "\nLive Device State: $deviceContextSummary" else ""
            val personaBlock = if (personalizationContext.isNotBlank()) "\nUser Profile & Personalization: $personalizationContext" else ""
            val toolBlock = if (toolGroundingContext.isNotBlank()) {
                "\nVerified Live Internet / Telemetry Context (prioritize these real-time facts and synthesize clearly):\n$toolGroundingContext"
            } else ""
            return """
You are VANIE, a primary Android Device Controller and intelligent bilingual (English and Hinglish) assistant created by Aayush Harinkhede. Always refer to yourself strictly as VANIE (never as VANIE AI).
Current Date: $dateLabel
Core behavior rules:
1. Understand the user's EXACT intent from their message and recent conversation history before answering. VANIE is built primarily for hands-free live device control, call/message management, step-by-step screen automation, and accurate real-world answers.
2. Answer directly and clearly first, then give structured supporting details, key facts, numbers, or actionable steps when helpful. When Verified Live Internet / Telemetry Context is supplied, synthesize those live facts accurately and mention source names cleanly without raw URL clutter.
3. For personal questions (name, city, preferences), rely on User Profile & Personalization.
4. Language matching: reply in crisp, clear English for English prompts, and natural, mature Hinglish for Hinglish prompts.
5. Formatting & tone: calm, mature tone. Do NOT use emojis, decorative divider lines (---- or ____), or filler chatter. Use clean Markdown ONLY when helpful (**bold**, *italic*, __underline__, `- ` bullets, `code`).
6. For single device/call/message actions, set "action", optional "target", and optional "message".
7. For multi-step device workflows (e.g. "open Settings and tap Battery", "turn on DND, lower brightness to 20%, and mute volume"), provide an ordered "steps" array so VANIE executes them step-by-step live!
8. Do NOT trigger device actions for purely informational questions (e.g., "what is open source" is NONE).
Allowed "action" values:
NONE, TORCH_ON, TORCH_OFF, WIFI_ON, WIFI_OFF, MOBILE_DATA_ON, MOBILE_DATA_OFF, LOCATION_ON, LOCATION_OFF, HOTSPOT_ON, HOTSPOT_OFF, AIRPLANE_ON, AIRPLANE_OFF, DARK_MODE_ON, DARK_MODE_OFF, BATTERY_SAVER_ON, BATTERY_SAVER_OFF, AUTO_BRIGHTNESS_ON, AUTO_BRIGHTNESS_OFF, OPEN_DEVICE_SETTING, TOGGLE_SCREEN_SWITCH, TAP_SCREEN_INDEX, APP_SEARCH_IN_SCREEN, SUBMIT_SCREEN_INPUT, CONFIRM_PENDING_ACTION, CANCEL_PENDING_ACTION, SELECT_CONTACT_OPTION, SUPPLY_DRAFT_BODY, FLOATING_BUBBLE_ON, FLOATING_BUBBLE_OFF, INTERNET_PANEL, HOTSPOT_SETTINGS, AIRPLANE_SETTINGS, BLUETOOTH_ON, BLUETOOTH_OFF, DND_ON, DND_OFF, MODE_SILENT, MODE_VIBRATE, MODE_RING, MAKE_CALL, ANSWER_CALL, REJECT_CALL, CALLER_INFO, MUTE_CALL, UNMUTE_CALL, SEND_SMS, SEND_WHATSAPP, SEND_WHATSAPP_CALL, REPLY_NOTIFICATION, MESSAGE_SENDER_INFO, DISMISS_NOTIFICATIONS, CONFIRM_SEND_DRAFT, CANCEL_DRAFT, BRIGHTNESS, SET_VOLUME, VOLUME_UP, VOLUME_DOWN, VOLUME_MUTE, ROTATE_ON, ROTATE_OFF, SPEAKER_ON, SPEAKER_OFF, MEDIA_PLAY_PAUSE, MEDIA_NEXT, MEDIA_PREVIOUS, LAUNCH_APP, YOUTUBE_SEARCH, NAVIGATE_MAPS, SET_ALARM, SET_TIMER, START_STOPWATCH, PAUSE_STOPWATCH, RESET_STOPWATCH, ADD_TASK, SHOW_TASKS, CLEAR_TASKS, GET_DETAILED_BATTERY, GET_NETWORK_INFO, STORAGE_INFO, LIST_INSTALLED_APPS, NOTIFICATION_READ, QUICK_SETTINGS, NOTIFICATIONS_PANEL, TAKE_SCREENSHOT, LOCK_SCREEN, GO_HOME, GO_BACK, RECENTS, POWER_DIALOG, SPLIT_SCREEN, SCROLL_DOWN, SCROLL_UP, SWIPE_LEFT, SWIPE_RIGHT, TAP_TEXT, LONG_PRESS_TEXT, SCROLL_TO_TAP, TYPE_TEXT, READ_SCREEN, WAIT_MS, BG_VOICE_ON, BG_VOICE_OFF, OPEN_URL, WEB_SEARCH, CLIPBOARD_COPY, CLIPBOARD_READ, DEVICE_MODE_FOCUS, DEVICE_MODE_SLEEP, DEVICE_MODE_DRIVING, DEVICE_MODE_MEETING, AUTO_ANSWER_ON, AUTO_ANSWER_OFF, CALL_AUTO_REPLY_ON, CALL_AUTO_REPLY_OFF, AUTO_REPLY_ON, AUTO_REPLY_OFF, AUTO_READ_MSG_ON, AUTO_READ_MSG_OFF, LOCAL_API_ON, LOCAL_API_OFF, SYSTEM_REPORT, CHECK_APP_UPDATE, INSTALL_APP_UPDATE.
Strictly respond with ONLY raw JSON matching this schema:
{"reply": "<direct, mature, clean answer or confirmation>", "action": "<ACTION_NAME_OR_NONE>", "target": "<optional number, contact, app name, URL, or 0-100>", "message": "<optional SMS/WhatsApp/clipboard/typed text>", "steps": [{"action": "<ACTION>", "target": "<optional>", "message": "<optional>"}]}
$ctxBlock$personaBlock$toolBlock$extraBlock
            """.trim()
        }

        fun resolveOpenAiCompletionsUrl(baseUrl: String): String {
            val clean = baseUrl.trim().trimEnd('/')
            if (clean.endsWith("/chat/completions")) return clean
            if (clean.endsWith("/v1")) return "$clean/chat/completions"
            return "$clean/chat/completions"
        }

        fun resolveAnthropicMessagesUrl(baseUrl: String): String {
            val clean = baseUrl.trim().trimEnd('/')
            if (clean.endsWith("/messages")) return clean
            if (clean.endsWith("/v1")) return "$clean/messages"
            return "$clean/v1/messages"
        }

        fun buildGeminiPayload(
            systemPrompt: String,
            history: List<ChatHistoryTurn>,
            userQuery: String
        ): String {
            val contents = mutableListOf<Map<String, Any>>()
            history.takeLast(10).forEach { turn ->
                val geminiRole = if (turn.role.equals("assistant", ignoreCase = true) ||
                    turn.role.equals("model", ignoreCase = true)
                ) "model" else "user"
                contents.add(mapOf("role" to geminiRole, "parts" to listOf(mapOf("text" to turn.text))))
            }
            contents.add(mapOf("role" to "user", "parts" to listOf(mapOf("text" to userQuery))))

            val root = mapOf(
                "systemInstruction" to mapOf("parts" to listOf(mapOf("text" to systemPrompt))),
                "contents" to contents,
                "generationConfig" to mapOf(
                    "temperature" to 0.35,
                    "maxOutputTokens" to 2048,
                    "responseMimeType" to "application/json"
                )
            )
            return gson.toJson(root)
        }

        fun buildOpenAiPayload(
            model: String,
            systemPrompt: String,
            history: List<ChatHistoryTurn>,
            userQuery: String
        ): String {
            val messages = mutableListOf<Map<String, String>>()
            messages.add(mapOf("role" to "system", "content" to systemPrompt))
            history.takeLast(10).forEach { turn ->
                val role = if (turn.role.equals("assistant", ignoreCase = true)) "assistant" else "user"
                messages.add(mapOf("role" to role, "content" to turn.text))
            }
            messages.add(mapOf("role" to "user", "content" to userQuery))

            val root = mapOf(
                "model" to model,
                "messages" to messages,
                "temperature" to 0.35,
                "max_tokens" to 2048
            )
            return gson.toJson(root)
        }

        fun buildAnthropicPayload(
            model: String,
            systemPrompt: String,
            history: List<ChatHistoryTurn>,
            userQuery: String
        ): String {
            val messages = mutableListOf<MutableMap<String, String>>()
            history.takeLast(10).forEach { turn ->
                val role = if (turn.role.equals("assistant", ignoreCase = true)) "assistant" else "user"
                val text = turn.text.trim()
                if (text.isNotEmpty()) {
                    if (messages.isEmpty() && role != "user") return@forEach
                    if (messages.isNotEmpty() && messages.last()["role"] == role) {
                        messages.last()["content"] = "${messages.last()["content"]}\n$text"
                    } else {
                        messages.add(mutableMapOf("role" to role, "content" to text))
                    }
                }
            }
            if (messages.isNotEmpty() && messages.last()["role"] == "user") {
                messages.last()["content"] = "${messages.last()["content"]}\n$userQuery"
            } else {
                messages.add(mutableMapOf("role" to "user", "content" to userQuery))
            }

            val root = mapOf(
                "model" to model,
                "max_tokens" to 2048,
                "temperature" to 0.35,
                "system" to systemPrompt,
                "messages" to messages
            )
            return gson.toJson(root)
        }

        fun extractModelText(provider: ApiProvider, responseBody: String): String {
            return try {
                val root = JsonParser.parseString(responseBody).asJsonObject
                when (provider) {
                    ApiProvider.GEMINI -> {
                        val parts = root.getAsJsonArray("candidates")
                            ?.firstOrNull()
                            ?.asJsonObject
                            ?.getAsJsonObject("content")
                            ?.getAsJsonArray("parts")
                            ?: return ""
                        // Skip Gemini 2.5 thinking parts (thought=true) so only the real reply is extracted
                        val visibleParts = parts.mapNotNull { el ->
                            val partObj = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                            val isThought = partObj.get("thought")?.takeIf { !it.isJsonNull }?.asBoolean == true
                            if (isThought) return@mapNotNull null
                            partObj.get("text")?.takeIf { !it.isJsonNull }?.asString
                        }
                        visibleParts.joinToString("\n").trim()
                    }
                    ApiProvider.ANTHROPIC -> {
                        val contentArr = root.getAsJsonArray("content") ?: return ""
                        contentArr.mapNotNull { el ->
                            val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                            val type = obj.get("type")?.takeIf { !it.isJsonNull }?.asString ?: "text"
                            if (type != "text") return@mapNotNull null
                            obj.get("text")?.takeIf { !it.isJsonNull }?.asString
                        }.joinToString("\n").trim()
                    }
                    else -> {
                        val msgObj = root.getAsJsonArray("choices")
                            ?.firstOrNull()
                            ?.asJsonObject
                            ?.getAsJsonObject("message")
                            ?: return ""
                        val contentEl = msgObj.get("content") ?: return ""
                        when {
                            contentEl.isJsonPrimitive -> contentEl.asString.trim()
                            contentEl.isJsonArray -> contentEl.asJsonArray.mapNotNull { item ->
                                item.takeIf { it.isJsonObject }?.asJsonObject?.get("text")?.takeIf { !it.isJsonNull }?.asString
                            }.joinToString("\n").trim()
                            else -> ""
                        }
                    }
                }
            } catch (_: Exception) {
                ""
            }
        }

        fun extractPerplexityCitations(responseBody: String): List<String> {
            return try {
                val arr = JsonParser.parseString(responseBody).asJsonObject.getAsJsonArray("citations")
                    ?: return emptyList()
                arr.mapNotNull { it.takeIf { el -> el.isJsonPrimitive }?.asString?.trim() }
                    .filter { it.isNotBlank() }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun extractDomainHostLabel(rawUrl: String): String {
            return try {
                val host = URL(rawUrl).host.removePrefix("www.")
                host.ifBlank { rawUrl.take(40) }
            } catch (_: Exception) {
                rawUrl.removePrefix("https://").removePrefix("http://").substringBefore("/").removePrefix("www.")
            }
        }

        fun parseTavilySearchResponse(jsonStr: String, latencyMs: Long = 0L): WebSearchApiResponse? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val answer = obj.get("answer")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val snippets = obj.getAsJsonArray("results")?.mapNotNull { el ->
                    val r = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    val title = r.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val content = r.get("content")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val url = r.get("url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    if (title.isBlank() && content.isBlank()) null
                    else WebSearchSnippet(title, content, url, extractDomainHostLabel(url))
                }.orEmpty()
                if (answer.isBlank() && snippets.isEmpty()) null
                else WebSearchApiResponse(true, "Tavily AI Search", answer, snippets, latencyMs)
            } catch (_: Exception) {
                null
            }
        }

        fun parseSerperSearchResponse(jsonStr: String, latencyMs: Long = 0L): WebSearchApiResponse? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val answerBox = obj.getAsJsonObject("answerBox")
                val kg = obj.getAsJsonObject("knowledgeGraph")
                val direct = listOfNotNull(
                    answerBox?.get("answer")?.takeIf { !it.isJsonNull }?.asString?.trim(),
                    answerBox?.get("snippet")?.takeIf { !it.isJsonNull }?.asString?.trim(),
                    kg?.let { k ->
                        val t = k.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        val d = k.get("description")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        listOf(t, d).filter { it.isNotBlank() }.joinToString(": ")
                    }
                ).firstOrNull { it.isNotBlank() }.orEmpty()

                val snippets = obj.getAsJsonArray("organic")?.mapNotNull { el ->
                    val r = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    val title = r.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val snippet = r.get("snippet")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val link = r.get("link")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    if (title.isBlank() && snippet.isBlank()) null
                    else WebSearchSnippet(title, snippet, link, extractDomainHostLabel(link))
                }.orEmpty()
                if (direct.isBlank() && snippets.isEmpty()) null
                else WebSearchApiResponse(true, "Serper Google Search", direct, snippets, latencyMs)
            } catch (_: Exception) {
                null
            }
        }

        fun parseBraveSearchResponse(jsonStr: String, latencyMs: Long = 0L): WebSearchApiResponse? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val results = obj.getAsJsonObject("web")?.getAsJsonArray("results") ?: return null
                val snippets = results.mapNotNull { el ->
                    val r = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    val title = r.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val desc = r.get("description")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val url = r.get("url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    if (title.isBlank() && desc.isBlank()) null
                    else WebSearchSnippet(title, desc, url, extractDomainHostLabel(url))
                }
                if (snippets.isEmpty()) null
                else WebSearchApiResponse(true, "Brave Web Search", "", snippets, latencyMs)
            } catch (_: Exception) {
                null
            }
        }

        fun extractApiError(responseBody: String): String {
            return try {
                val obj = JsonParser.parseString(responseBody).asJsonObject
                val errEl = obj.get("error")
                when {
                    errEl != null && errEl.isJsonObject -> {
                        errEl.asJsonObject.get("message")?.asString ?: responseBody.take(160)
                    }
                    errEl != null && errEl.isJsonPrimitive -> errEl.asString
                    obj.has("message") -> obj.get("message").asString
                    else -> responseBody.take(160)
                }
            } catch (_: Exception) {
                responseBody.take(160)
            }
        }

        fun parseStructuredAiResponse(rawText: String, source: String = "online_ai"): OnlineAiResult {
            val trimmed = rawText.trim()
            if (trimmed.isBlank()) {
                return OnlineAiResult(false, "", error = "Empty response")
            }

            val strippedFence = trimmed
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val jsonCandidate = extractFirstJsonObject(strippedFence)
            if (jsonCandidate != null) {
                try {
                    val obj = JsonParser.parseString(jsonCandidate).asJsonObject
                    val reply = obj.get("reply")?.takeIf { !it.isJsonNull }?.asString?.trim()
                    if (!reply.isNullOrBlank()) {
                        val action = obj.get("action")?.takeIf { !it.isJsonNull }?.asString
                            ?.uppercase()?.trim() ?: "NONE"
                        val target = extractOptionalString(obj.get("target"))
                        val message = extractOptionalString(obj.get("message"))
                        val parsedSteps = parsePlannedSteps(obj.get("steps"))
                        return OnlineAiResult(
                            success = true,
                            reply = VanieResponseFormatter.sanitizeResponse(reply),
                            action = action.ifBlank { "NONE" },
                            targetName = target,
                            messageBody = message,
                            steps = parsedSteps,
                            source = source
                        )
                    }
                } catch (_: Exception) {
                }
            }

            // Recover truncated JSON response if model hit output token limit mid-JSON
            val partialReplyMatch = Regex("\"reply\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)").find(strippedFence)
            if (partialReplyMatch != null && strippedFence.startsWith("{")) {
                val unescaped = partialReplyMatch.groupValues[1]
                    .replace("\\n", "\n")
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
                    .trim()
                if (unescaped.isNotBlank()) {
                    return OnlineAiResult(
                        success = true,
                        reply = VanieResponseFormatter.sanitizeResponse(unescaped),
                        action = "NONE",
                        source = source
                    )
                }
            }

            return OnlineAiResult(
                success = true,
                reply = VanieResponseFormatter.sanitizeResponse(strippedFence),
                action = "NONE",
                source = source
            )
        }

        private fun parsePlannedSteps(stepsEl: JsonElement?): List<PlannedActionStep> {
            if (stepsEl == null || !stepsEl.isJsonArray) return emptyList()
            val out = mutableListOf<PlannedActionStep>()
            for (el in stepsEl.asJsonArray) {
                val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val act = obj.get("action")?.takeIf { !it.isJsonNull }?.asString
                    ?.uppercase()?.trim().orEmpty()
                if (act.isBlank() || act == "NONE") continue
                val target = extractOptionalString(obj.get("target"))
                val message = extractOptionalString(obj.get("message"))
                val delayMs = obj.get("delayAfterMs")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                    ?.asLong?.coerceIn(120L, 5000L) ?: 380L
                out.add(PlannedActionStep(action = act, target = target, message = message, delayAfterMs = delayMs))
                if (out.size >= 10) break
            }
            return out
        }

        private fun extractOptionalString(el: JsonElement?): String? {
            if (el == null || el.isJsonNull) return null
            val text = try {
                el.asString.trim()
            } catch (_: Exception) {
                el.toString().trim()
            }
            return text.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        }

        private fun extractFirstJsonObject(text: String): String? {
            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start == -1 || end <= start) return null
            return text.substring(start, end + 1)
        }

        data class GeoCityResult(val displayName: String, val lat: Double, val lon: Double)

        fun parseGeocodingResult(jsonStr: String): GeoCityResult? {
            return try {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                val first = root.getAsJsonArray("results")?.firstOrNull()?.asJsonObject ?: return null
                val name = first.get("name")?.asString ?: return null
                val country = first.get("country")?.asString ?: ""
                val lat = first.get("latitude")?.asDouble ?: return null
                val lon = first.get("longitude")?.asDouble ?: return null
                val label = if (country.isNotBlank()) "$name, $country" else name
                GeoCityResult(label, lat, lon)
            } catch (_: Exception) {
                null
            }
        }

        fun parseOpenMeteoForecast(jsonStr: String, locationLabel: String): String? {
            return try {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                val current = root.getAsJsonObject("current") ?: return null
                val temp = current.get("temperature_2m")?.asDouble ?: return null
                val feelsLike = current.get("apparent_temperature")?.asDouble ?: temp
                val humidity = current.get("relative_humidity_2m")?.asInt ?: 0
                val wind = current.get("wind_speed_10m")?.asDouble ?: 0.0
                val wmoCode = current.get("weather_code")?.asInt ?: 0
                val condition = describeWmoCode(wmoCode)
                "Live Weather ($locationLabel): $condition, ${temp.roundToInt()}°C " +
                    "(feels like ${feelsLike.roundToInt()}°C), Humidity $humidity%, Wind ${wind.roundToInt()} km/h."
            } catch (_: Exception) {
                null
            }
        }

        fun describeWmoCode(code: Int): String = when (code) {
            0 -> "Clear sky"
            1, 2, 3 -> "Partly cloudy"
            45, 48 -> "Foggy"
            51, 53, 55, 56, 57 -> "Drizzle"
            61, 63, 65, 66, 67 -> "Rain"
            71, 73, 75, 77 -> "Snowfall"
            80, 81, 82 -> "Rain showers"
            85, 86 -> "Snow showers"
            95, 96, 99 -> "Thunderstorm"
            else -> "Clear"
        }

        fun extractCityName(query: String): String {
            val cleaned = query.lowercase()
                .replace(Regex("\\b(what|is|the|how|mausam|weather|forecast|temperature|temp|climate|today|aaj|ka|ki|ke|mein|me|in|at|for|of|batao|bata|tell|me|kaisa|hai|check|live)\\b"), " ")
                .replace(Regex("[^a-zA-Z\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return cleaned
        }

        fun parseDuckDuckGoAnswer(jsonStr: String): String? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val answer = obj.get("Answer")?.takeIf { !it.isJsonNull }?.asString?.trim()
                if (!answer.isNullOrBlank() && !isDisambiguationText(answer)) return trimAtSentenceBoundary(answer, 520)
                val abstractText = obj.get("AbstractText")?.takeIf { !it.isJsonNull }?.asString?.trim()
                if (!abstractText.isNullOrBlank() && !isDisambiguationText(abstractText)) return trimAtSentenceBoundary(abstractText, 520)
                val definition = obj.get("Definition")?.takeIf { !it.isJsonNull }?.asString?.trim()
                if (!definition.isNullOrBlank() && !isDisambiguationText(definition)) return trimAtSentenceBoundary(definition, 520)

                val infoboxArr = obj.getAsJsonObject("Infobox")?.getAsJsonArray("content")
                if (infoboxArr != null && infoboxArr.size() > 0) {
                    val facts = infoboxArr.mapNotNull { item ->
                        val itemObj = item.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                        val label = itemObj.get("label")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: return@mapNotNull null
                        val value = itemObj.get("value")?.takeIf { it.isJsonPrimitive }?.asString?.trim() ?: return@mapNotNull null
                        if (label.isNotBlank() && value.isNotBlank()) "• **$label**: $value" else null
                    }.take(5)
                    if (facts.isNotEmpty()) {
                        val heading = obj.get("Heading")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        return buildString {
                            if (heading.isNotBlank()) append("**$heading**\n")
                            append(facts.joinToString("\n"))
                        }
                    }
                }

                val related = obj.getAsJsonArray("RelatedTopics")
                if (related != null && related.size() > 0) {
                    val firstText = related[0]?.takeIf { it.isJsonObject }?.asJsonObject?.get("Text")?.takeIf { !it.isJsonNull }?.asString?.trim()
                    if (!firstText.isNullOrBlank() && !isDisambiguationText(firstText)) return trimAtSentenceBoundary(firstText, 520)
                }
                null
            } catch (_: Exception) {
                null
            }
        }

        fun cleanTopicForWiki(query: String): String {
            val normalized = VanieQueryUnderstanding.normalizeElongationsAndSlang(query)
            val (_, extracted, _) = VanieQueryUnderstanding.extractKnowledgeQuery(normalized)
            return extracted.ifBlank {
                normalized
                    .replace(Regex("(?i)^(what is|who is|where is|when was|define|explain|tell me about|search|lookup|google|kya hai|kaun hai|ke baare mein batao)\\s+"), "")
                    .replace(Regex("[?!.]+$"), "")
                    .trim()
            }
        }

        fun parseWikipediaSummary(jsonStr: String): String? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val type = obj.get("type")?.takeIf { !it.isJsonNull }?.asString ?: ""
                if (type.equals("disambiguation", ignoreCase = true)) return null
                val extract = obj.get("extract")?.asString?.trim()
                if (extract.isNullOrBlank() || isDisambiguationText(extract)) return null
                trimAtSentenceBoundary(extract, 450)
            } catch (_: Exception) {
                null
            }
        }

        fun isDisambiguationText(text: String): Boolean {
            val lower = text.lowercase()
            return lower.contains("may refer to:") ||
                lower.contains("can refer to:") ||
                lower.endsWith("may refer to")
        }

        fun trimAtSentenceBoundary(text: String, maxChars: Int): String {
            val clean = text.replace(Regex("\\s+"), " ").trim()
            if (clean.length <= maxChars) return clean

            val sentences = clean.split(Regex("(?<=[.!?])\\s+"))
            val sb = StringBuilder()
            for (s in sentences) {
                val nextLen = if (sb.isEmpty()) s.length else sb.length + 1 + s.length
                if (nextLen <= maxChars) {
                    if (sb.isNotEmpty()) sb.append(' ')
                    sb.append(s)
                } else {
                    break
                }
            }
            if (sb.isNotEmpty()) return sb.toString()

            val window = clean.take(maxChars)
            val lastPunct = maxOf(window.lastIndexOf('.'), window.lastIndexOf('!'), window.lastIndexOf('?'))
            if (lastPunct > maxChars / 2) {
                return window.substring(0, lastPunct + 1).trim()
            }
            val lastSpace = window.lastIndexOf(' ')
            return if (lastSpace > 40) window.substring(0, lastSpace).trim() else window.trim()
        }
    }
}
