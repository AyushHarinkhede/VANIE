package com.vanie.ai

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.vanie.ai.api.ApiProvider
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.api.ChatHistoryTurn
import com.vanie.ai.api.HttpResponseData
import com.vanie.ai.api.HttpTransport
import com.vanie.ai.api.InMemoryFxCache
import com.vanie.ai.api.ToolerApiSuite
import com.vanie.ai.api.VanieApiConfig
import com.vanie.ai.api.VanieExtendedApis
import com.vanie.ai.api.VanieOnlineApiClient
import com.vanie.ai.api.WebSearchProvider
import com.vanie.ai.brain.ApiRouteCategory
import com.vanie.ai.brain.InMemoryLearningStore
import com.vanie.ai.brain.OfflineChatTopic
import com.vanie.ai.brain.VanieAgentOrchestrator
import com.vanie.ai.brain.VanieOfflineChatEngine
import com.vanie.ai.brain.VanieSelfLearningEngine
import com.vanie.ai.cloud.CloudProfileData
import com.vanie.ai.cloud.CloudSyncPayload
import com.vanie.ai.cloud.VanieGoogleAuthManager
import com.vanie.ai.cloud.VanieGoogleCloudSyncClient
import com.vanie.ai.control.AutomationSettingsSnapshot
import com.vanie.ai.control.DeviceControlStep
import com.vanie.ai.control.VanieAlarmState
import com.vanie.ai.control.VanieLiveControlRunner
import com.vanie.ai.control.VanieStopwatch
import com.vanie.ai.control.VanieTaskManager
import com.vanie.ai.control.VanieSystemControlApi
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.nlp.DetectedLanguage
import com.vanie.ai.nlp.KnowledgeIntent
import com.vanie.ai.nlp.NlpResult
import com.vanie.ai.nlp.PersonalSlot
import com.vanie.ai.nlp.QueryKind
import com.vanie.ai.nlp.VanieQueryUnderstanding
import com.vanie.ai.notification.VanieNotificationService
import com.vanie.ai.python.VaniePythonBridge
import com.vanie.ai.receiver.CallPhase
import com.vanie.ai.receiver.VanieCallReceiver
import com.vanie.ai.accessibility.VanieAccessibilityService
import com.vanie.ai.service.VanieVoiceService
import com.vanie.ai.telephony.ContactResolutionResult
import com.vanie.ai.telephony.PendingActionKind
import com.vanie.ai.telephony.PendingStep
import com.vanie.ai.telephony.PendingTelephonyInteraction
import com.vanie.ai.telephony.ResolvedContact
import com.vanie.ai.telephony.VanieContactMatcher
import com.vanie.ai.telephony.VaniePendingActionStore
import com.vanie.ai.ui.screens.ChatMessage
import kotlinx.coroutines.runBlocking
import com.vanie.ai.update.VanieAppUpdater
import com.vanie.ai.util.VanieChatStorage
import com.vanie.ai.util.VanieResponseFormatter
import com.vanie.ai.util.VanieSuggestionEngine
import com.vanie.ai.util.VanieTtsUtils
import com.vanie.ai.util.VanieUserProfile
import com.vanie.ai.util.VanieVoiceTranscriptProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.regex.Pattern

class VanieCoreUnitTest {

    @Test
    fun ttsCleanerStripsEmojisAndMarkdownWhilePreservingSpeech() {
        val raw = "🤖 **Flashlight** turned ON! 🔦 लाइट चालू"
        val cleaned = VanieTtsUtils.cleanTextForTts(raw)
        assertFalse(cleaned.contains("🤖"))
        assertFalse(cleaned.contains("🔦"))
        assertFalse(cleaned.contains("**"))
        assertTrue(cleaned.contains("Flashlight turned ON!"))
        assertTrue(cleaned.contains("लाइट चालू"))
    }

    @Test
    fun taskManagerAndStopwatchManageStateCleanly() {
        VanieTaskManager.clearTasks()
        assertTrue(VanieTaskManager.getTasks().contains("koi pending task nahi"))

        val added = VanieTaskManager.addTask("Buy milk")
        assertTrue(added.contains("Buy milk"))
        assertTrue(VanieTaskManager.getTasks().contains("1. Buy milk"))
        assertEquals(listOf("Buy milk"), VanieTaskManager.getTaskListSnapshot())
        VanieTaskManager.clearTasks()

        assertTrue(VanieStopwatch.reset().contains("00:00"))
        assertTrue(VanieStopwatch.start().contains("Started"))
        assertTrue(VanieStopwatch.pause().contains("Paused"))
        VanieStopwatch.reset()

        VanieAlarmState.pendingHour = 6
        VanieAlarmState.pendingMinute = 30
        assertEquals(6, VanieAlarmState.pendingHour)
        assertEquals(30, VanieAlarmState.pendingMinute)
    }

    @Test
    fun datasetJsonAndMathPatternAvoidFalsePositives() {
        val candidates = listOf(
            File("src/main/assets/vanie_dataset.json"),
            File("app/src/main/assets/vanie_dataset.json")
        )
        val datasetFile = candidates.firstOrNull { it.exists() }
        assertTrue("vanie_dataset.json should exist", datasetFile != null)

        val json = Gson().fromJson(datasetFile!!.readText(Charsets.UTF_8), JsonObject::class.java)
        val intents = json.getAsJsonObject("intents")
        val mathRegex = Pattern.compile(
            intents.get("math").asString,
            Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        )

        assertFalse("Hyphenated word wi-fi must not match math", mathRegex.matcher("turn on wi-fi").find())
        assertFalse("Hyphenated word e-mail must not match math", mathRegex.matcher("check my e-mail").find())
        assertTrue("Arithmetic expression must match math", mathRegex.matcher("calculate 25 * 4").find())

        val torchHindi = Pattern.compile(
            intents.get("torch_on").asString,
            Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE or Pattern.UNICODE_CHARACTER_CLASS
        )
        assertTrue("Hindi torch_on phrase must match", torchHindi.matcher("लाइट चालू").find())
    }

    @Test
    fun apiConfigProvidersAndMaskingWorkCorrectly() {
        assertEquals(ApiProvider.GROQ, ApiProvider.fromId("groq"))
        assertEquals("llama-3.3-70b-versatile", ApiProvider.GROQ.defaultModel)
        assertEquals(ApiProvider.GEMINI, ApiProvider.fromId("unknown_provider"))

        val snapshot = ApiSettingsSnapshot(
            onlineAiEnabled = true,
            provider = "gemini",
            apiKey = "AIzaSySecretKey12349xYz",
            model = "",
            customBaseUrl = ""
        )
        assertEquals("gemini-2.5-flash", snapshot.effectiveModel())
        assertEquals("https://generativelanguage.googleapis.com/v1beta", snapshot.effectiveBaseUrl())
        assertEquals("AIza••••9xYz", snapshot.maskedKey())

        val publicMap = VanieApiConfig.buildPublicConfigMap(snapshot)
        assertEquals(true, publicMap["hasApiKey"])
        assertEquals(true, publicMap["toolerApisEnabled"])
        assertEquals(true, publicMap["selfLearningEnabled"])
        assertEquals("AIza••••9xYz", publicMap["maskedApiKey"])
        assertNull("Raw API key must never be serialized into public map", publicMap["apiKey"])
    }

    @Test
    fun savedCustomEndpointIsUsedByCustomProviderOnly() {
        val requestedUrls = mutableListOf<String>()
        val client = VanieOnlineApiClient(null, HttpTransport { url, _, _, _ ->
            requestedUrls += url
            HttpResponseData(404, "{}")
        })
        val saved = ApiSettingsSnapshot(
            provider = ApiProvider.CUSTOM.id,
            apiKey = "test-key",
            customBaseUrl = " https://custom.example.test/v1 "
        )

        client.queryOnlineAi("hi", saved)
        assertEquals(listOf("https://custom.example.test/v1/chat/completions"), requestedUrls)

        ApiProvider.entries.filter { it != ApiProvider.CUSTOM }.forEach { provider ->
            requestedUrls.clear()
            client.queryOnlineAi("hi", saved.copy(provider = provider.id, model = ""))
            assertTrue(provider.id, requestedUrls.isNotEmpty())
            assertTrue(provider.id, requestedUrls.all { it.startsWith(provider.defaultBaseUrl) })
        }
    }

    @Test
    fun onlineAiStructuredJsonAndPlainTextParsingWork() {
        val fencedJson = """
            ```json
            {"reply":"Turning on your torch now!","action":"TORCH_ON","target":null,"message":null}
            ```
        """.trimIndent()
        val torchResult = VanieOnlineApiClient.parseStructuredAiResponse(fencedJson)
        assertTrue(torchResult.success)
        assertEquals("Turning on your torch now!", torchResult.reply)
        assertEquals("TORCH_ON", torchResult.action)
        assertNull(torchResult.targetName)

        val msgJson = """{"reply":"Drafted WhatsApp for Mom","action":"SEND_WHATSAPP","target":"Mom","message":"Reached safely"}"""
        val msgResult = VanieOnlineApiClient.parseStructuredAiResponse(msgJson)
        assertTrue(msgResult.success)
        assertEquals("SEND_WHATSAPP", msgResult.action)
        assertEquals("Mom", msgResult.targetName)
        assertEquals("Reached safely", msgResult.messageBody)

        val plainResult = VanieOnlineApiClient.parseStructuredAiResponse("Photosynthesis converts sunlight into chemical energy.")
        assertTrue(plainResult.success)
        assertEquals("NONE", plainResult.action)
        assertTrue(plainResult.reply.contains("Photosynthesis"))
    }

    @Test
    fun onlineAiPayloadsWeatherAndWebParsersWork() {
        val geminiReq = VanieOnlineApiClient.buildGeminiPayload(
            systemPrompt = "System",
            history = listOf(ChatHistoryTurn("user", "Hi"), ChatHistoryTurn("assistant", "Hello")),
            userQuery = "What is AI?"
        )
        assertTrue(geminiReq.contains("systemInstruction"))
        assertTrue(geminiReq.contains("What is AI?"))

        val geminiResp = """{"candidates":[{"content":{"parts":[{"text":"{\"reply\":\"AI is smart\",\"action\":\"NONE\"}"}]}}]}"""
        assertEquals("{\"reply\":\"AI is smart\",\"action\":\"NONE\"}", VanieOnlineApiClient.extractModelText(ApiProvider.GEMINI, geminiResp))

        val openAiResp = """{"choices":[{"message":{"content":"{\"reply\":\"Done\",\"action\":\"WIFI_ON\"}"}}]}"""
        assertEquals("{\"reply\":\"Done\",\"action\":\"WIFI_ON\"}", VanieOnlineApiClient.extractModelText(ApiProvider.OPENAI, openAiResp))

        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            VanieOnlineApiClient.resolveOpenAiCompletionsUrl("https://api.groq.com/openai/v1")
        )
        assertEquals(
            "https://my.proxy.local/v1/chat/completions",
            VanieOnlineApiClient.resolveOpenAiCompletionsUrl("https://my.proxy.local/v1/chat/completions")
        )

        assertEquals("mumbai", VanieOnlineApiClient.extractCityName("What is the weather in Mumbai?"))
        val geo = VanieOnlineApiClient.parseGeocodingResult(
            """{"results":[{"name":"Mumbai","country":"India","latitude":19.076,"longitude":72.8777}]}"""
        )
        assertNotNull(geo)
        assertEquals("Mumbai, India", geo!!.displayName)

        val weather = VanieOnlineApiClient.parseOpenMeteoForecast(
            """{"current":{"temperature_2m":31.4,"apparent_temperature":34.2,"relative_humidity_2m":64,"wind_speed_10m":12.3,"weather_code":2}}""",
            geo.displayName
        )
        assertNotNull(weather)
        assertTrue(weather!!.contains("Mumbai, India"))
        assertTrue(weather.contains("Partly cloudy"))
        assertTrue(weather.contains("31°C"))

        assertEquals("Alan Turing", VanieOnlineApiClient.cleanTopicForWiki("Who is Alan Turing?"))
        val wiki = VanieOnlineApiClient.parseWikipediaSummary("""{"extract":"Alan Turing was an English mathematician."}""")
        assertEquals("Alan Turing was an English mathematician.", wiki)
    }

    @Test
    fun toolerApiSuiteParsesAllToolerEndpointsAndCachesCurrencyOffline() {
        val fxReq = ToolerApiSuite.parseCurrencyQuery("Convert 100 dollars to INR")
        assertEquals(100.0, fxReq.amount, 0.01)
        assertEquals("USD", fxReq.fromCode)
        assertEquals("INR", fxReq.toCode)

        val fxCache = InMemoryFxCache()
        var online = true
        val mockTransport = HttpTransport { url, _, _, _ ->
            if (!online) return@HttpTransport HttpResponseData(0, "", "offline")
            when {
                url.contains("open.er-api.com") -> HttpResponseData(200, """{"result":"success","rates":{"USD":1.0,"INR":85.0,"EUR":0.92}}""")
                url.contains("air-quality-api") -> HttpResponseData(200, """{"current":{"us_aqi":78,"pm2_5":24.6,"pm10":41.0}}""")
                url.contains("ipwho.is") -> HttpResponseData(200, """{"success":true,"ip":"49.36.1.2","city":"Bhopal","region":"MP","country":"India","latitude":23.25,"longitude":77.41,"connection":{"isp":"Jio"},"timezone":{"id":"Asia/Kolkata"}}""")
                url.contains("dns.google") -> HttpResponseData(200, """{"Answer":[{"data":"142.250.193.78"}]}""")
                url.contains("api.microlink.io") -> HttpResponseData(200, """{"data":{"title":"Google","description":"Search Engine"}}""")
                url.contains("dictionaryapi.dev") -> HttpResponseData(200, """[{"word":"serendipity","phonetic":"/sɛrənˈdɪpɪti/","meanings":[{"partOfSpeech":"noun","definitions":[{"definition":"Finding good things by luck."}]}]}]""")
                url.contains("openfoodfacts.org") -> HttpResponseData(200, """{"status":1,"product":{"product_name":"Marie Biscuit","brands":"Britannia","quantity":"250g","nutriscore_grade":"c"}}""")
                else -> HttpResponseData(404, "{}")
            }
        }

        val suite = ToolerApiSuite(mockTransport, fxCache)
        val liveFx = suite.fetchCurrencyConversion("Convert 10 USD to INR")
        assertTrue(liveFx.success)
        assertTrue(liveFx.reply.contains("850.00 INR"))

        // Drop network: offline cached FX must still work!
        online = false
        val offlineFx = suite.fetchCurrencyConversion("2 USD to INR")
        assertTrue(offlineFx.success)
        assertTrue(offlineFx.reply.contains("170.00 INR"))
        online = true

        assertTrue(suite.detectAutoLocationCity().reply.contains("Bhopal"))
        assertTrue(suite.lookupDnsAndWebsite("check google.com").reply.contains("142.250.193.78"))
        assertTrue(suite.lookupDictionaryDefinition("define serendipity").reply.contains("Finding good things by luck."))
        assertTrue(suite.lookupBarcodeOrIsbn("8901063142121").reply.contains("Britannia — Marie Biscuit"))
        val aqiStr = ToolerApiSuite.parseOpenMeteoAqi("""{"current":{"us_aqi":78,"pm2_5":24.6,"pm10":41.0}}""")
        assertTrue(aqiStr!!.contains("US AQI **78** (Moderate"))
    }

    @Test
    fun selfLearningEngineAndOrchestratorLearnAdaptAndPersonalize() {
        val store = InMemoryLearningStore()
        val learner = VanieSelfLearningEngine(store)

        learner.observeUserMessage("mera naam Ayush hai and I live in Bhopal")
        val teachRule = learner.tryHandleExplicitTeaching("when i say chill mode turn on dnd") { ActionCommand.NONE }
        assertNotNull(teachRule)
        learner.tryHandleExplicitTeaching("remember my favorite color is emerald") { ActionCommand.NONE }

        learner.recordApiOutcome("ddg_instant", success = false, latencyMs = 1500)
        learner.recordApiOutcome("wiki_specs", success = true, latencyMs = 180)
        learner.recordUserFeedback("wiki_specs", positive = true)
        val ranked = learner.rankCandidatesBySelfScore(listOf("ddg_instant", "wiki_specs"))
        assertEquals("wiki_specs", ranked.first())

        // Reload from persisted JSON store to verify durability
        val reloaded = VanieSelfLearningEngine(store)
        assertTrue(reloaded.getPersonalContextPrompt().contains("Ayush"))
        assertTrue(reloaded.getPreferredCity() == "Bhopal")
        val matched = reloaded.matchCustomLearnedRule("activate chill mode please")
        assertNotNull(matched)
        assertEquals(ActionCommand.DND_ON, matched!!.actionCommand)
        val recalled = reloaded.recallLearnedAnswer("what is my favorite color?")
        assertNotNull(recalled)
        assertTrue(recalled!!.answer.contains("emerald"))

        // Verify autonomous orchestrator classification and end-to-end tool routing
        assertEquals(ApiRouteCategory.CURRENCY, VanieAgentOrchestrator.classifyApiRoute("100 USD to INR", "conversion"))
        assertEquals(ApiRouteCategory.AIR_QUALITY, VanieAgentOrchestrator.classifyApiRoute("check AQI in Bhopal", "general"))
        assertEquals(ApiRouteCategory.NET_SPEED, VanieAgentOrchestrator.classifyApiRoute("run speed test", "general"))
        assertEquals(ApiRouteCategory.DICTIONARY, VanieAgentOrchestrator.classifyApiRoute("define algorithm", "general"))

        val mockTransport = HttpTransport { url, _, _, _ ->
            when {
                url.contains("open.er-api.com") -> HttpResponseData(200, """{"result":"success","rates":{"USD":1.0,"INR":84.5}}""")
                else -> HttpResponseData(404, "{}")
            }
        }
        val onlineClient = VanieOnlineApiClient(null, mockTransport)
        val toolSuite = ToolerApiSuite(mockTransport, InMemoryFxCache())
        val orchestrator = VanieAgentOrchestrator(onlineClient, toolSuite, reloaded)

        // Ensure USD->INR overrides offline Python "conversion" intent cleanly
        val fxRes = orchestrator.processQuery(
            query = "100 usd to inr",
            offlineNlp = NlpResult("conversion", 0.9f, "neutral", 0.5f, "Calculated"),
            settings = ApiSettingsSnapshot(),
            hasInternet = true,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        assertEquals("currency_api", fxRes.sourceTag)
        assertTrue(fxRes.responseText.contains("8,450.00 INR"))

        // Verify learned custom rule executes even when offline
        val ruleRes = orchestrator.processQuery(
            query = "chill mode",
            offlineNlp = NlpResult("general", 0.35f, "neutral", 0.5f, "fallback"),
            settings = ApiSettingsSnapshot(),
            hasInternet = false,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        assertEquals(ActionCommand.DND_ON, ruleRes.actionCommand)
        assertEquals("learned_memory", ruleRes.sourceTag)
    }

    @Test
    fun pythonBridgeActionTagResolverCoversAllDeviceCommands() {
        assertEquals(ActionCommand.TORCH_ON, VaniePythonBridge.resolveExactActionTag("TORCH_ON"))
        assertEquals(ActionCommand.SET_VOLUME, VaniePythonBridge.resolveExactActionTag("set_volume"))
        assertEquals(ActionCommand.INTERNET_PANEL, VaniePythonBridge.resolveExactActionTag("INTERNET_PANEL"))
        assertEquals(ActionCommand.QUICK_SETTINGS, VaniePythonBridge.resolveExactActionTag("QUICK_SETTINGS"))
        assertEquals(ActionCommand.TAKE_SCREENSHOT, VaniePythonBridge.resolveExactActionTag("TAKE_SCREENSHOT"))
        assertEquals(ActionCommand.LOCK_SCREEN, VaniePythonBridge.resolveExactActionTag("LOCK_SCREEN"))
        assertEquals(ActionCommand.ADD_TASK, VaniePythonBridge.resolveExactActionTag("ADD_TASK"))
        assertEquals(ActionCommand.START_STOPWATCH, VaniePythonBridge.resolveExactActionTag("START_STOPWATCH"))
        assertEquals(ActionCommand.CANCEL_DRAFT, VaniePythonBridge.resolveExactActionTag("CANCEL_DRAFT"))
        assertEquals(ActionCommand.CONFIRM_SEND_DRAFT, VaniePythonBridge.resolveExactActionTag("CONFIRM_SEND_DRAFT"))
        assertEquals(ActionCommand.MAKE_CALL, VaniePythonBridge.resolveExactActionTag("CALL_CONTACT"))
        assertEquals(ActionCommand.BRIGHTNESS, VaniePythonBridge.resolveExactActionTag("SET_BRIGHTNESS"))
        assertEquals(ActionCommand.NONE, VaniePythonBridge.resolveExactActionTag("UNKNOWN_XYZ"))
    }

    @Test
    fun appUpdaterParsesVersionsDetectsUpdatesAndSanitizesMessages() {
        val gradleSample = """
            defaultConfig {
                applicationId = "com.vanie.ai"
                versionCode = 5
                versionName = "3.4.2"
            }
        """.trimIndent()
        val parsed = VanieAppUpdater.parseGradleVersionMetadata(gradleSample)
        assertEquals(5L, parsed.versionCode)
        assertEquals("3.4.2", parsed.versionName)
        assertEquals(30402L, VanieAppUpdater.parseReleaseTagVersionCode("v3.4.2"))

        assertTrue(VanieAppUpdater.isNewerRemoteBuild(2L, "3.1.0", 50_000_000L, 3L, "3.2.0", 51_000_000L))
        assertTrue(VanieAppUpdater.isNewerRemoteBuild(2L, "3.1.0", 50_000_000L, 2L, "3.1.0", 52_000_000L))
        assertFalse(VanieAppUpdater.isNewerRemoteBuild(3L, "3.2.0", 51_000_000L, 2L, "3.1.0", 50_000_000L))
        assertFalse(VanieAppUpdater.isNewerRemoteBuild(2L, "3.1.0", 50_000_000L, 2L, "3.1.0", 50_000_000L))

        val leakedUrlErr = VanieAppUpdater.sanitizeUserMessage("HTTP 404 from https://github.com/AyushHarinkhede/VANIE/app/build/outputs/apk/debug/app-debug.apk")
        assertFalse(leakedUrlErr.contains("github", ignoreCase = true))
        assertFalse(leakedUrlErr.contains("app/build", ignoreCase = true))
        assertFalse(leakedUrlErr.contains(".apk", ignoreCase = true))

        val offlineErr = VanieAppUpdater.sanitizeUserMessage("java.net.UnknownHostException: Unable to resolve host")
        assertTrue(offlineErr.contains("Internet connection unavailable"))
        val unreachableErr = VanieAppUpdater.sanitizeUserMessage("Network is unreachable")
        assertTrue(unreachableErr.contains("Internet connection unavailable"))

        // Git blob SHA-1 comparison catches same-version rebuilds and confirms exact installs
        assertTrue(
            VanieAppUpdater.isNewerRemoteBuild(
                curCode = 5L,
                curName = "3.3.0",
                installedBytes = 64_000_000L,
                remoteCode = 5L,
                remoteName = "3.3.0",
                remoteBytes = 64_000_000L,
                installedBlobSha = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                remoteBlobSha = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
            )
        )
        assertFalse(
            VanieAppUpdater.isNewerRemoteBuild(
                curCode = 5L,
                curName = "3.3.0",
                installedBytes = 64_100_000L,
                remoteCode = 5L,
                remoteName = "3.3.0",
                remoteBytes = 64_000_000L,
                installedBlobSha = "0d67dc2f9c5bb0e9523c200c7a72b2811150aef4",
                remoteBlobSha = "0d67dc2f9c5bb0e9523c200c7a72b2811150aef4"
            )
        )
        assertTrue(VanieAppUpdater.compareVersionNames("3.4.0", "3.3.0") > 0)
        assertTrue(VanieAppUpdater.compareVersionNames("3.3.0", "3.10.0") < 0)

        // Atom feed parser extracts latest commit SHA, message, and ISO timestamp without REST rate limit
        val sampleAtom = """
            <feed>
              <entry>
                <id>tag:github.com,2008:Grit::Commit/10a9fdf4b62a288f1a5dafa839c5c77d90ca0fbc</id>
                <updated>2026-12-16T09:04:44Z</updated>
                <content type="html"><pre>feat: Better updater &amp; liquid UI</pre></content>
              </entry>
            </feed>
        """.trimIndent()
        val parsedCommit = VanieAppUpdater.parseApkCommitsAtomFeed(sampleAtom)
        assertNotNull(parsedCommit)
        assertEquals("10a9fdf4b62a288f1a5dafa839c5c77d90ca0fbc", parsedCommit!!.commitSha)
        assertEquals("feat: Better updater & liquid UI", parsedCommit.commitTitle)
        assertEquals("2026-12-16T09:04:44Z", parsedCommit.commitDateIso)

        // Git Blob SHA-1 matches canonical git hash-object output ("hello\n" -> ce013625...)
        val tmp = File.createTempFile("vanie_blob_test", ".bin")
        try {
            tmp.writeBytes("hello\n".toByteArray(Charsets.UTF_8))
            assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", VanieAppUpdater.computeGitBlobSha1(tmp))
        } finally {
            tmp.delete()
        }

        // Transfer telemetry formatting & ActionCommand resolution for voice updates
        val xfer = VanieAppUpdater.formatTransferProgressLabel(32L * 1024L * 1024L, 64L * 1024L * 1024L, 4L * 1024L * 1024L, 8L)
        assertTrue(xfer.contains("50%"))
        assertTrue(xfer.contains("MB/s"))
        assertTrue(xfer.contains("8s left"))
        assertEquals(ActionCommand.CHECK_APP_UPDATE, VaniePythonBridge.resolveExactActionTag("CHECK_APP_UPDATE"))
        assertEquals(ActionCommand.INSTALL_APP_UPDATE, VaniePythonBridge.resolveExactActionTag("INSTALL_APP_UPDATE"))

        // Release semver check prevents false endless updates when release tag omits numeric build code
        assertFalse(VanieAppUpdater.isNewerRemoteBuild(10L, "3.7.0", 65_000_000L, 0L, "3.7.0", 65_000_000L))
        assertTrue(VanieAppUpdater.isNewerRemoteBuild(10L, "3.7.0", 65_000_000L, 0L, "3.8.0", 65_200_000L))
    }

    @Test
    fun chatStorageGreetingExportAndProfileSyncWorkCleanly() {
        assertEquals("Good morning,", VanieChatStorage.timeGreeting(8))
        assertEquals("Good afternoon,", VanieChatStorage.timeGreeting(14))
        assertEquals("Good evening,", VanieChatStorage.timeGreeting(19))
        assertEquals("Good night,", VanieChatStorage.timeGreeting(23))
        assertEquals("Good morning,", VanieChatStorage.extendedHeroGreeting(8).first)
        assertTrue(VanieChatStorage.extendedHeroGreeting(14).second.length >= 20)
        assertTrue(VanieChatStorage.extendedHeroGreeting(19).second.contains("tuned in"))
        assertEquals(
            "Turn on the flashlight",
            VanieChatStorage.buildChatSessionTitle(
                listOf(
                    ChatMessage(sender = "vanie", text = "Ready"),
                    ChatMessage(sender = "user", text = "Turn on the flashlight")
                )
            )
        )
        assertEquals("New chat", VanieChatStorage.buildChatSessionTitle(emptyList()))
        assertEquals(
            "${"A".repeat(45)}...",
            VanieChatStorage.buildChatSessionTitle(
                listOf(ChatMessage(sender = "user", text = "A".repeat(60)))
            )
        )

        val profile = VanieUserProfile(name = "Ayush", city = "Bhopal", bio = "Android Engineer")
        val transcript = VanieChatStorage.buildExportTranscript(
            profile,
            listOf(
                ChatMessage(id = "1", sender = "user", text = "Hello VANIE", timestamp = "10:00"),
                ChatMessage(id = "2", sender = "vanie", text = "Hi Ayush!", timestamp = "10:01")
            )
        )
        assertTrue(transcript.contains("VANIE — Chat Transcript"))
        assertTrue(transcript.contains("User: Ayush"))
        assertTrue(transcript.contains("[Ayush • 10:00]"))
        assertTrue(transcript.contains("Hello VANIE"))
        assertTrue(transcript.contains("[VANIE • 10:01]"))
        assertTrue(transcript.contains("Hi Ayush!"))
        assertFalse(transcript.contains("VANIE AI"))

        val store = InMemoryLearningStore()
        val learner = VanieSelfLearningEngine(store)
        learner.updateUserProfile("Ayush", "Bhopal", "Kotlin builder")
        val snap = learner.getProfileSnapshot()
        assertEquals("Ayush", snap.preferredName)
        assertEquals("Bhopal", snap.homeCity)
        assertEquals("Kotlin builder", snap.personalFacts["bio"])
        assertTrue(learner.getPersonalContextPrompt().contains("Ayush"))
    }

    @Test
    fun responseFormatterSanitizesNoiseAndParsesBoldItalicUnderline() {
        val noisy = """
            📚 **_____**
            ----
            **  Narendra Modi  ** is *current* __Prime Minister__ of India.
            Temperature is 31°C 😊🚀 and **    ** empty bold is gone.
            <u>Important Note</u>: use `snake_case_var` and 3 * 4 * 5 = 60.
        """.trimIndent()

        val sanitized = VanieResponseFormatter.sanitizeResponse(noisy)
        assertFalse(sanitized.contains("📚"))
        assertFalse(sanitized.contains("😊"))
        assertFalse(sanitized.contains("🚀"))
        assertFalse(sanitized.contains("_____"))
        assertFalse(sanitized.contains("----"))
        assertFalse(sanitized.contains("**    **"))
        assertTrue(sanitized.contains("31°C"))
        assertTrue(sanitized.contains("**Narendra Modi**"))
        assertTrue(sanitized.contains("__Important Note__"))

        val segments = VanieResponseFormatter.parseRichSegments(sanitized)
        val plain = segments.joinToString("") { it.text }
        assertFalse("No raw ** markers should appear", plain.contains("**"))
        assertFalse("No raw __ markers should appear", plain.contains("__"))
        assertTrue("snake_case_var must remain intact", plain.contains("snake_case_var"))
        assertTrue("Math expression must remain intact", plain.contains("3 * 4 * 5 = 60"))

        val modiSeg = segments.firstOrNull { it.text == "Narendra Modi" }
        assertNotNull(modiSeg)
        assertTrue(modiSeg!!.bold)

        val currentSeg = segments.firstOrNull { it.text == "current" }
        assertNotNull(currentSeg)
        assertTrue(currentSeg!!.italic)

        val pmSeg = segments.firstOrNull { it.text == "Prime Minister" }
        assertNotNull(pmSeg)
        assertTrue(pmSeg!!.underline)

        val noteSeg = segments.firstOrNull { it.text == "Important Note" }
        assertNotNull(noteSeg)
        assertTrue(noteSeg!!.underline)
    }

    @Test
    fun queryUnderstandingPreventsHijackingAndResolvesUserContext() {
        val hiAnalysis = VanieQueryUnderstanding.analyze("Hii", userName = "Ayush")
        assertEquals(QueryKind.GREETING, hiAnalysis.queryKind)
        assertFalse(hiAnalysis.isSearchableKnowledgeQuery)
        assertTrue(hiAnalysis.directSuggestedReply!!.contains("Ayush"))

        val okAnalysis = VanieQueryUnderstanding.analyze("okkk")
        assertEquals(QueryKind.ACKNOWLEDGEMENT, okAnalysis.queryKind)
        assertFalse(okAnalysis.isSearchableKnowledgeQuery)

        val nameAnalysis = VanieQueryUnderstanding.analyze("What's my name", userName = "Ayush")
        assertEquals(QueryKind.PERSONAL_SELF, nameAnalysis.queryKind)
        assertEquals(PersonalSlot.NAME, nameAnalysis.personalSlot)
        assertTrue(nameAnalysis.directSuggestedReply!!.contains("**Ayush**"))

        val pmEn = VanieQueryUnderstanding.analyze("Who's the prime minister of India")
        assertEquals(QueryKind.FACTUAL_QUESTION, pmEn.queryKind)
        assertEquals(KnowledgeIntent.WHO_OFFICEHOLDER, pmEn.knowledgeIntent)
        assertEquals("Prime Minister of India", pmEn.searchTopic)

        val pmHi = VanieQueryUnderstanding.analyze("India ka PM kaun hai")
        assertEquals(QueryKind.FACTUAL_QUESTION, pmHi.queryKind)
        assertEquals(KnowledgeIntent.WHO_OFFICEHOLDER, pmHi.knowledgeIntent)
        assertEquals("Prime Minister of India", pmHi.searchTopic)

        val followUp = VanieQueryUnderstanding.analyze(
            "aur batao",
            history = listOf(ChatHistoryTurn("user", "Who is Narendra Modi"))
        )
        assertEquals(QueryKind.FOLLOW_UP, followUp.queryKind)
        assertEquals("Narendra Modi", followUp.followUpTopic)

        // Ensure orchestrator never sends "Hii" or "What's my name" to Wikipedia and resolves PM via Wikidata
        val store = InMemoryLearningStore()
        val learner = VanieSelfLearningEngine(store)
        learner.updateUserProfile("Ayush", "Bhopal", "")
        learner.observeUserMessage("main theek hoon")
        assertEquals("City should not be overwritten by 'main theek hoon'", "Bhopal", learner.getPreferredCity())

        var wikiCallCount = 0
        val mockTransport = HttpTransport { url, _, _, _ ->
            if (url.contains("wikipedia.org")) wikiCallCount++
            when {
                url.contains("wbsearchentities") -> HttpResponseData(200, """{"search":[{"id":"Q192711"}]}""")
                url.contains("wbgetentities") && url.contains("Q192711") -> HttpResponseData(
                    200,
                    """{"entities":{"Q192711":{"claims":{"P1308":[{"rank":"preferred","mainsnak":{"datavalue":{"value":{"id":"Q1058"}}}}]}}}}"""
                )
                url.contains("wbgetentities") && url.contains("Q1058") -> HttpResponseData(
                    200,
                    """{"entities":{"Q1058":{"labels":{"en":{"value":"Narendra Modi"}},"descriptions":{"en":{"value":"Prime Minister of India since 2014"}}}}}"""
                )
                url.contains("page/summary/Narendra_Modi") -> HttpResponseData(
                    200,
                    """{"type":"standard","extract":"Narendra Damodardas Modi is an Indian politician who has served as the Prime Minister of India since 2014."}"""
                )
                else -> HttpResponseData(404, "{}")
            }
        }
        val onlineClient = VanieOnlineApiClient(null, mockTransport)
        val suite = ToolerApiSuite(mockTransport, InMemoryFxCache())
        val orchestrator = VanieAgentOrchestrator(onlineClient, suite, learner)

        val hiRes = orchestrator.processQuery(
            query = "Hii",
            offlineNlp = NlpResult("general", 0.35f, "neutral", 0.5f, "fallback"),
            settings = ApiSettingsSnapshot(onlineAiEnabled = false),
            hasInternet = true,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        assertEquals(0, wikiCallCount)
        assertTrue(hiRes.responseText.contains("Ayush"))

        val nameRes = orchestrator.processQuery(
            query = "What's my name",
            offlineNlp = NlpResult("general", 0.35f, "neutral", 0.5f, "fallback"),
            settings = ApiSettingsSnapshot(onlineAiEnabled = false),
            hasInternet = true,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        assertEquals(0, wikiCallCount)
        assertTrue(nameRes.responseText.contains("**Ayush**"))

        // False-positive Python action ("what is this called?" -> MAKE_CALL) must be blocked by question guard
        val falseCallRes = orchestrator.processQuery(
            query = "What is this called?",
            offlineNlp = NlpResult("make_call", 0.9f, "neutral", 0.5f, "Calling...", ActionCommand.MAKE_CALL, "this"),
            settings = ApiSettingsSnapshot(onlineAiEnabled = false),
            hasInternet = false,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        assertEquals(ActionCommand.NONE, falseCallRes.actionCommand)

        val pmRes = orchestrator.processQuery(
            query = "Who's the prime minister of India",
            offlineNlp = NlpResult("general", 0.35f, "neutral", 0.5f, "fallback"),
            settings = ApiSettingsSnapshot(onlineAiEnabled = false),
            hasInternet = true,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        assertTrue(pmRes.responseText.contains("**Narendra Modi**"))
        assertFalse(pmRes.responseText.contains("📚"))
    }

    @Test
    fun geminiThoughtPartSkippingAndWikipediaSentenceBoundaryWork() {
        val geminiWithThought = """
            {"candidates":[{"content":{"parts":[
              {"thought":true,"text":"Internal reasoning..."},
              {"text":"{\"reply\":\"**Bold Answer**\",\"action\":\"NONE\"}"}
            ]}}]}
        """.trimIndent()
        val extracted = VanieOnlineApiClient.extractModelText(ApiProvider.GEMINI, geminiWithThought)
        val parsed = VanieOnlineApiClient.parseStructuredAiResponse(extracted)
        assertTrue(parsed.success)
        assertEquals("**Bold Answer**", parsed.reply)

        val disambigJson = """{"type":"disambiguation","extract":"What's My Name? may refer to:"}"""
        assertNull(VanieOnlineApiClient.parseWikipediaSummary(disambigJson))

        val wikiSearchJson = """
            {"query":{"search":[
              {"title":"List of prime ministers of India","snippet":"List of PMs"},
              {"title":"Prime Minister of India","snippet":"The Prime Minister of India is the head of government"}
            ]}}
        """.trimIndent()
        val ranked = ToolerApiSuite.parseWikiSearchRankedTitles(wikiSearchJson, "Prime Minister of India")
        assertEquals("Prime Minister of India", ranked.first())
    }

    @Test
    fun deviceIntegrationSystemApiAndOfflineReplyWork() {
        val expectedTags = mapOf(
            "SCROLL_DOWN" to ActionCommand.SCROLL_DOWN,
            "SCROLL_UP" to ActionCommand.SCROLL_UP,
            "TAP_TEXT" to ActionCommand.TAP_TEXT,
            "TYPE_TEXT" to ActionCommand.TYPE_TEXT,
            "READ_SCREEN" to ActionCommand.READ_SCREEN,
            "MEDIA_PLAY_PAUSE" to ActionCommand.MEDIA_PLAY_PAUSE,
            "MEDIA_NEXT" to ActionCommand.MEDIA_NEXT,
            "MEDIA_PREVIOUS" to ActionCommand.MEDIA_PREVIOUS,
            "ROTATE_ON" to ActionCommand.ROTATE_ON,
            "ROTATE_OFF" to ActionCommand.ROTATE_OFF,
            "SPEAKER_ON" to ActionCommand.SPEAKER_ON,
            "SPEAKER_OFF" to ActionCommand.SPEAKER_OFF,
            "REPLY_NOTIFICATION" to ActionCommand.REPLY_NOTIFICATION,
            "AUTO_ANSWER_ON" to ActionCommand.AUTO_ANSWER_ON,
            "AUTO_ANSWER_OFF" to ActionCommand.AUTO_ANSWER_OFF,
            "AUTO_REPLY_ON" to ActionCommand.AUTO_REPLY_ON,
            "AUTO_REPLY_OFF" to ActionCommand.AUTO_REPLY_OFF,
            "AUTO_READ_MSG_ON" to ActionCommand.AUTO_READ_MSG_ON,
            "AUTO_READ_MSG_OFF" to ActionCommand.AUTO_READ_MSG_OFF,
            "CALL_AUTO_REPLY_ON" to ActionCommand.CALL_AUTO_REPLY_ON,
            "CALL_AUTO_REPLY_OFF" to ActionCommand.CALL_AUTO_REPLY_OFF,
            "LOCAL_API_ON" to ActionCommand.LOCAL_API_ON,
            "LOCAL_API_OFF" to ActionCommand.LOCAL_API_OFF,
            "SYSTEM_REPORT" to ActionCommand.SYSTEM_REPORT,
            "YOUTUBE_SEARCH" to ActionCommand.YOUTUBE_SEARCH,
            "NAVIGATE_MAPS" to ActionCommand.NAVIGATE_MAPS,
            "GO_BACK" to ActionCommand.GO_BACK,
            "RECENTS" to ActionCommand.RECENTS,
            "POWER_DIALOG" to ActionCommand.POWER_DIALOG
        )
        for ((tag, expectedCommand) in expectedTags) {
            assertEquals(expectedCommand, VaniePythonBridge.resolveExactActionTag(tag))
        }

        assertEquals("Xiaomi HyperOS / MIUI", VanieSystemControlApi.detectOemUiLayer("Xiaomi", "Redmi"))
        assertEquals("Samsung One UI", VanieSystemControlApi.detectOemUiLayer("Samsung", "samsung"))
        assertEquals("Pixel / Stock Android", VanieSystemControlApi.detectOemUiLayer("Google", "google"))
        assertEquals("Android AOSP", VanieSystemControlApi.detectOemUiLayer("Generic", "generic"))

        val locationReply = VanieNotificationService.buildOfflineSmartReply("kahan ho")
        val urgentReply = VanieNotificationService.buildOfflineSmartReply("call me urgent")
        val greetingReply = VanieNotificationService.buildOfflineSmartReply("hi")
        val ackReply = VanieNotificationService.buildOfflineSmartReply("ok")
        val fallbackReply = VanieNotificationService.buildOfflineSmartReply("random message xyz")
        assertTrue(locationReply.isNotBlank())
        assertTrue(urgentReply.isNotBlank())
        assertTrue(greetingReply.isNotBlank())
        assertTrue(ackReply.isNotBlank())
        assertTrue(fallbackReply.isNotBlank())
        assertTrue(locationReply != urgentReply)

        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("auto answer calls on").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("scroll down").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("reply to Rahul saying busy").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("system report").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("what is battery percentage?").queryKind)
        assertEquals(QueryKind.FACTUAL_QUESTION, VanieQueryUnderstanding.analyze("what is auto reply?").queryKind)

        val creatorEn = VanieQueryUnderstanding.analyze("who created you?")
        assertEquals(QueryKind.ASSISTANT_IDENTITY, creatorEn.queryKind)
        assertTrue(creatorEn.directSuggestedReply!!.contains("Aayush Harinkhede"))
        assertFalse(creatorEn.directSuggestedReply!!.contains("VANIE AI"))

        val extendedProfile = VanieUserProfile(
            name = "Aayush",
            avatarPath = "/data/user/0/com.vanie.ai/files/profile_avatars/test.jpg",
            speechRate = 1.15f,
            conciseMode = true,
            autoListenAfterReply = true
        )
        assertEquals(1.15f, extendedProfile.speechRate, 0.01f)
        assertTrue(extendedProfile.conciseMode)
        assertTrue(extendedProfile.autoListenAfterReply)
    }

    @Test
    fun dynamicSuggestionsAndGoogleCloudSyncWork() {
        // 1. Fresh non-repeating suggestions
        val batch1 = VanieSuggestionEngine.generateFreshSuggestions(
            count = 4,
            userCity = "Bhopal",
            userAge = 21,
            seed = 101L
        )
        assertEquals(4, batch1.size)
        val batch1Titles = batch1.map { it.title }.toSet()
        assertEquals(4, batch1Titles.size)

        val batch2 = VanieSuggestionEngine.generateFreshSuggestions(
            count = 4,
            excludeTitles = batch1Titles,
            userCity = "Bhopal",
            userAge = 21,
            seed = 202L
        )
        assertEquals(4, batch2.size)
        assertTrue("Batch 2 must not repeat Batch 1 titles", batch2.none { it.title in batch1Titles })

        // 2. Google People API parsing (exact birthday before/after calculation + high-res avatar + location)
        val refCal = Calendar.getInstance().apply { set(2026, Calendar.MARCH, 10) }
        val peopleJson = """
            {
              "resourceName": "people/10987654321",
              "names": [{"displayName": "Aayush Harinkhede"}],
              "emailAddresses": [{"value": "aayush@gmail.com"}],
              "photos": [{"url": "https://lh3.googleusercontent.com/a/avatar=s96-c"}],
              "birthdays": [{"date": {"year": 2005, "month": 6, "day": 15}}],
              "addresses": [{"city": "Bhopal", "region": "Madhya Pradesh", "country": "India"}]
            }
        """.trimIndent()
        val parsedPeople = VanieGoogleCloudSyncClient.parsePeopleApiResponse(peopleJson, refCal)
        assertTrue(parsedPeople.ok)
        assertEquals("Aayush Harinkhede", parsedPeople.displayName)
        assertEquals("aayush@gmail.com", parsedPeople.email)
        assertEquals("10987654321", parsedPeople.googleSub)
        assertEquals("https://lh3.googleusercontent.com/a/avatar=s512-c", parsedPeople.photoUrl)
        assertEquals(20, parsedPeople.age) // June 15 not reached yet on March 10, 2026
        assertEquals("Bhopal, Madhya Pradesh", parsedPeople.mainLocation)

        // 3. Google Drive appDataFolder mock sync & chat merge restore
        var storedBackupJson: String? = null
        val mockTransport = HttpTransport { url, method, headers, body ->
            when {
                url.contains("drive/v3/files?spaces=appDataFolder") -> {
                    if (storedBackupJson == null) HttpResponseData(200, """{"files":[]}""")
                    else HttpResponseData(200, """{"files":[{"id":"drv_file_99"}]}""")
                }
                url.contains("upload/drive/v3/files") && method == "POST" -> {
                    val jsonStart = body?.indexOf("{\"schemaVersion\"") ?: -1
                    if (jsonStart >= 0) storedBackupJson = body!!.substring(jsonStart, body.lastIndexOf('}') + 1)
                    if (url.contains("drv_file_99")) {
                        assertEquals("PATCH", headers["X-HTTP-Method-Override"])
                    }
                    HttpResponseData(200, """{"id":"drv_file_99"}""")
                }
                url.contains("drive/v3/files/drv_file_99?alt=media") -> {
                    HttpResponseData(200, storedBackupJson ?: "{}")
                }
                else -> HttpResponseData(404, "{}")
            }
        }
        val syncClient = VanieGoogleCloudSyncClient(mockTransport)
        assertNull(syncClient.findCloudBackupFileId("tok"))

        val payload = CloudSyncPayload(
            updatedAtMs = 1797400000000L,
            googleEmail = "aayush@gmail.com",
            profile = CloudProfileData(name = "Aayush", age = 21, city = "Bhopal"),
            messages = listOf(
                ChatMessage(id = "m1", sender = "user", text = "Hello VANIE", timestamp = "10:00"),
                ChatMessage(id = "m2", sender = "vanie", text = "Hi Aayush!", timestamp = "10:01")
            )
        )
        val up1 = syncClient.uploadCloudBackup("tok", null, payload)
        assertTrue(up1.ok)
        assertEquals("drv_file_99", up1.fileId)
        assertEquals("drv_file_99", syncClient.findCloudBackupFileId("tok"))

        val downloaded = syncClient.downloadCloudBackup("tok", "drv_file_99")
        assertNotNull(downloaded)
        assertEquals(2, downloaded!!.messages.size)
        assertEquals("Bhopal", downloaded.profile.city)

        val merged = VanieGoogleCloudSyncClient.mergeMessagesForRestore(
            localMessages = listOf(
                ChatMessage(id = "m2", sender = "vanie", text = "Hi Aayush!", timestamp = "10:01"),
                ChatMessage(id = "m3", sender = "user", text = "New message", timestamp = "10:05")
            ),
            cloudMessages = downloaded.messages
        )
        assertEquals(3, merged.size)

        // Update existing file via X-HTTP-Method-Override: PATCH
        val up2 = syncClient.uploadCloudBackup("tok", "drv_file_99", payload.copy(messages = merged))
        assertTrue(up2.ok)

        // 4. Legacy profile JSON backwards safety + AGE NLU resolution + PKCE challenge
        val legacyProf = VanieChatStorage.parseProfileJsonSafe("""{"name":"Aayush","ttsEnabled":true}""")
        assertEquals("Aayush", legacyProf.name)
        assertEquals("", legacyProf.email)
        assertFalse(legacyProf.isGoogleLinked)

        val ageQuery = VanieQueryUnderstanding.analyze("what's my age?", userAge = "21")
        assertEquals(QueryKind.PERSONAL_SELF, ageQuery.queryKind)
        assertEquals(PersonalSlot.AGE, ageQuery.personalSlot)
        assertTrue(ageQuery.directSuggestedReply!!.contains("21 years"))

        val verifier = VanieGoogleAuthManager.generateCodeVerifier()
        assertTrue(verifier.length >= 43)
        assertTrue(VanieGoogleAuthManager.computeS256CodeChallenge(verifier).isNotBlank())
        val qp = VanieGoogleAuthManager.parseQueryParams("code=abc123&state=xyz")
        assertEquals("abc123", qp["code"])
    }

    @Test
    fun `test voice transcript pause full stop and sound dB normalization`() {
        val (quietNorm, quietDb) = VanieVoiceTranscriptProcessor.normalizeRmsDb(-2f)
        assertTrue(quietNorm <= 0.1f)
        assertEquals(0, quietDb)

        val (midNorm, midDb) = VanieVoiceTranscriptProcessor.normalizeRmsDb(4f)
        assertEquals(0.5f, midNorm, 0.01f)
        assertEquals(39, midDb)

        val (peakNorm, peakDb) = VanieVoiceTranscriptProcessor.normalizeRmsDb(10f)
        assertEquals(1.0f, peakNorm, 0.01f)
        assertEquals(78, peakDb)

        val (nanNorm, nanDb) = VanieVoiceTranscriptProcessor.normalizeRmsDb(Float.NaN)
        assertEquals(0.06f, nanNorm, 0.01f)
        assertEquals(0, nanDb)

        // Rapid self-correction keeps single clean clause
        assertEquals(
            "I'm ready",
            VanieVoiceTranscriptProcessor.mergePauseAwarePartial("i am", "I'm ready", pauseGapMs = 180L)
        )

        // Appreciable speaking pause inserts comma automatically
        assertEquals(
            "hello, how are you",
            VanieVoiceTranscriptProcessor.mergePauseAwarePartial("hello", "hello how are you", pauseGapMs = 1050L)
        )

        // Long pause starts next clause after full stop
        assertEquals(
            "open settings. Turn on bluetooth",
            VanieVoiceTranscriptProcessor.mergePauseAwarePartial(
                "open settings",
                "turn on bluetooth",
                pauseGapMs = 1950L
            )
        )

        // Spoken punctuation and automatic question/period detection
        assertEquals(
            "Hey vanie, what is the weather?",
            VanieVoiceTranscriptProcessor.finalizeSpokenSentence("hey vanie comma what is the weather question mark")
        )
        assertEquals(
            "Turn on torch. Thank you.",
            VanieVoiceTranscriptProcessor.finalizeSpokenSentence("turn on torch full stop thank you")
        )
        assertEquals(
            "Who created you?",
            VanieVoiceTranscriptProcessor.finalizeSpokenSentence("who created you")
        )
        assertEquals(
            "Open calculator.",
            VanieVoiceTranscriptProcessor.finalizeSpokenSentence("open calculator")
        )
    }

    @Test
    fun `test google account fallback friendly name and userinfo parser`() {
        assertEquals(
            "Aayush Harinkhede",
            VanieGoogleAuthManager.deriveFriendlyNameFromEmail("aayush.harinkhede99@gmail.com")
        )
        assertEquals(
            "Ayush",
            VanieGoogleAuthManager.deriveFriendlyNameFromEmail("ayush01@gmail.com")
        )

        val userInfoJson = """
            {
              "sub": "1122334455",
              "name": "Aayush Harinkhede",
              "email": "aayush@gmail.com",
              "picture": "https://lh3.googleusercontent.com/a/photo=s96-c"
            }
        """.trimIndent()
        val parsed = VanieGoogleCloudSyncClient.parseUserInfoResponse(userInfoJson)
        assertTrue(parsed.ok)
        assertEquals("Aayush Harinkhede", parsed.displayName)
        assertEquals("aayush@gmail.com", parsed.email)
        assertEquals("1122334455", parsed.googleSub)
        assertEquals("https://lh3.googleusercontent.com/a/photo=s512-c", parsed.photoUrl)
    }

    @Test
    fun silentCallMessageBgControlAndStepPlannerWorkProperly() {
        // 1. Default automation settings keep calls and messages silent unless asked
        val defaults = AutomationSettingsSnapshot()
        assertFalse(defaults.autoAnnounceIncomingCalls)
        assertFalse(defaults.autoReadMessages)

        assertFalse(
            "Must stay silent when autoAnnounce is disabled",
            VanieCallReceiver.shouldAnnounceIncomingCall(
                autoAnnounceEnabled = false,
                alreadyAnnounced = false,
                isRingerMutedOrSilent = false,
                isRingerSilencedByUser = false
            )
        )
        assertFalse(
            "Must stay silent when device ringer is muted/silent",
            VanieCallReceiver.shouldAnnounceIncomingCall(
                autoAnnounceEnabled = true,
                alreadyAnnounced = false,
                isRingerMutedOrSilent = true,
                isRingerSilencedByUser = false
            )
        )
        assertFalse(
            "Must not repeat announcement for same call",
            VanieCallReceiver.shouldAnnounceIncomingCall(
                autoAnnounceEnabled = true,
                alreadyAnnounced = true,
                isRingerMutedOrSilent = false,
                isRingerSilencedByUser = false
            )
        )
        assertTrue(
            VanieCallReceiver.shouldAnnounceIncomingCall(
                autoAnnounceEnabled = true,
                alreadyAnnounced = false,
                isRingerMutedOrSilent = false,
                isRingerSilencedByUser = false
            )
        )

        // Caller state summary reflects active incoming call accurately
        VanieCallReceiver.currentCallPhase = CallPhase.RINGING
        VanieCallReceiver.lastCallerName = "Rahul"
        VanieCallReceiver.lastCallerNumber = "+919876543210"
        val callerSummary = VanieCallReceiver.getCallerInfoSummary()
        assertTrue(callerSummary.contains("Rahul"))
        assertTrue(callerSummary.contains("Incoming call"))
        VanieCallReceiver.currentCallPhase = CallPhase.IDLE
        VanieCallReceiver.lastCallerName = null
        VanieCallReceiver.lastCallerNumber = null

        // 2. Wake word detection & stripping for BG voice control
        assertTrue(VanieVoiceService.containsWakeWord("Hey VANIE pick call"))
        assertTrue(VanieVoiceService.containsWakeWord("VANIE kiska call hai"))
        assertEquals("pick call", VanieVoiceService.stripWakeWord("Hey VANIE pick call"))
        assertEquals("kiska call hai", VanieVoiceService.stripWakeWord("VANIE kiska call hai"))
        assertEquals("disconnect call", VanieVoiceService.stripWakeWord("Ok vani disconnect call"))

        // 3. New ActionCommand mappings in Python bridge
        val newTags = mapOf(
            "CALLER_INFO" to ActionCommand.CALLER_INFO,
            "MUTE_CALL" to ActionCommand.MUTE_CALL,
            "UNMUTE_CALL" to ActionCommand.UNMUTE_CALL,
            "MESSAGE_SENDER_INFO" to ActionCommand.MESSAGE_SENDER_INFO,
            "DISMISS_NOTIFICATIONS" to ActionCommand.DISMISS_NOTIFICATIONS,
            "SWIPE_LEFT" to ActionCommand.SWIPE_LEFT,
            "SWIPE_RIGHT" to ActionCommand.SWIPE_RIGHT,
            "SPLIT_SCREEN" to ActionCommand.SPLIT_SCREEN,
            "SCROLL_TO_TAP" to ActionCommand.SCROLL_TO_TAP,
            "LONG_PRESS_TEXT" to ActionCommand.LONG_PRESS_TEXT,
            "BG_VOICE_ON" to ActionCommand.BG_VOICE_ON,
            "BG_VOICE_OFF" to ActionCommand.BG_VOICE_OFF,
            "STORAGE_INFO" to ActionCommand.STORAGE_INFO,
            "LIST_INSTALLED_APPS" to ActionCommand.LIST_INSTALLED_APPS,
            "OPEN_URL" to ActionCommand.OPEN_URL,
            "WEB_SEARCH" to ActionCommand.WEB_SEARCH,
            "CLIPBOARD_COPY" to ActionCommand.CLIPBOARD_COPY,
            "CLIPBOARD_READ" to ActionCommand.CLIPBOARD_READ,
            "DEVICE_MODE_FOCUS" to ActionCommand.DEVICE_MODE_FOCUS,
            "DEVICE_MODE_SLEEP" to ActionCommand.DEVICE_MODE_SLEEP,
            "DEVICE_MODE_DRIVING" to ActionCommand.DEVICE_MODE_DRIVING,
            "DEVICE_MODE_MEETING" to ActionCommand.DEVICE_MODE_MEETING
        )
        newTags.forEach { (tag, expected) ->
            assertEquals(expected, VaniePythonBridge.resolveExactActionTag(tag))
        }

        // 4. Query understanding never hijacks call/message identity queries to Wikipedia
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("kiska call hai?").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("who is calling?").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("kiska message hai?").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("whose message is this?").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("mute call").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("pick call").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("disconnect call").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("enable background voice").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("activate focus mode").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("storage info").queryKind)

        // 5. Multi-step JSON parsing & live step-by-step execution runner
        val multiStepJson = """
            {
              "reply": "Activating quiet workflow.",
              "action": "NONE",
              "steps": [
                {"action": "DND_ON"},
                {"action": "BRIGHTNESS", "target": "25"},
                {"action": "VOLUME_MUTE"}
              ]
            }
        """.trimIndent()
        val aiMulti = VanieOnlineApiClient.parseStructuredAiResponse(multiStepJson)
        assertTrue(aiMulti.success)
        assertEquals(3, aiMulti.steps.size)
        assertEquals("DND_ON", aiMulti.steps[0].action)
        assertEquals("25", aiMulti.steps[1].target)

        // Compound command splitting preserves messaging bodies while splitting multi-action chains
        val compound = VanieLiveControlRunner.buildCompoundPlan("turn on torch and set brightness 40") { seg ->
            if (seg.contains("torch")) NlpResult("torch_on", 0.95f, "neutral", 0.5f, "ok", ActionCommand.TORCH_ON)
            else if (seg.contains("brightness")) NlpResult("brightness", 0.95f, "neutral", 0.5f, "ok", ActionCommand.BRIGHTNESS, "40")
            else NlpResult("general", 0.3f, "neutral", 0.5f, "")
        }
        assertNotNull(compound)
        assertEquals(2, compound!!.size)
        assertEquals("TORCH_ON", compound[0].action)
        assertEquals("BRIGHTNESS", compound[1].action)

        val focusSteps = VanieLiveControlRunner.buildRoutineSteps(ActionCommand.DEVICE_MODE_FOCUS)
        assertEquals(3, focusSteps.size)

        val executed = runBlocking {
            VanieLiveControlRunner.executePlan(
                steps = listOf(
                    DeviceControlStep("DND_ON", delayAfterMs = 120L),
                    DeviceControlStep("WAIT_MS", target = "150", delayAfterMs = 120L),
                    DeviceControlStep("VOLUME_MUTE", delayAfterMs = 120L)
                ),
                stepExecutor = { s -> true to "Ran ${s.action}" }
            )
        }
        assertTrue(executed.contains("3/3 completed"))
        assertTrue(executed.contains("Ran DND_ON"))

        // 6. Live Tech Headlines route & HackerNews parser
        assertEquals(
            ApiRouteCategory.TECH_NEWS,
            VanieAgentOrchestrator.classifyApiRoute("Summarize trending tech news from today", "general")
        )
        val hnJson = """
            {"hits":[
              {"title":"Kotlin Multiplatform 2.1 Released","points":420},
              {"title":"Local AI Agents on Android","points":315}
            ]}
        """.trimIndent()
        val parsedNews = ToolerApiSuite.parseHackerNewsHeadlines(hnJson)
        assertNotNull(parsedNews)
        assertTrue(parsedNews!!.contains("Kotlin Multiplatform 2.1 Released"))
        assertTrue(parsedNews.contains("420 pts"))
    }

    @Test
    fun expandedAiProvidersWebSearchAndAnthropicPerplexityWork() {
        assertEquals(ApiProvider.ANTHROPIC, ApiProvider.fromId("anthropic"))
        assertEquals("claude-3-5-haiku-latest", ApiProvider.ANTHROPIC.defaultModel)
        assertEquals(ApiProvider.PERPLEXITY, ApiProvider.fromId("perplexity"))
        assertEquals(ApiProvider.DEEPSEEK, ApiProvider.fromId("deepseek"))
        assertEquals(ApiProvider.MISTRAL, ApiProvider.fromId("mistral"))
        assertEquals(ApiProvider.CEREBRAS, ApiProvider.fromId("cerebras"))
        assertEquals(ApiProvider.XAI, ApiProvider.fromId("xai"))
        assertEquals(WebSearchProvider.TAVILY, WebSearchProvider.fromId("tavily"))
        assertEquals(WebSearchProvider.AUTO_FREE, WebSearchProvider.fromId("unknown_search"))

        val snap = ApiSettingsSnapshot(
            provider = ApiProvider.ANTHROPIC.id,
            apiKey = "sk-ant-1234567890abcd",
            webSearchProvider = WebSearchProvider.TAVILY.id,
            webSearchApiKey = "tvly-secret-99887766"
        )
        assertEquals("tvly••••7766", snap.maskedWebSearchKey())
        val pubMap = VanieApiConfig.buildPublicConfigMap(snap)
        assertEquals("tavily", pubMap["webSearchProvider"])
        assertEquals(true, pubMap["hasWebSearchKey"])
        assertNull("Raw web search key must never appear in public map", pubMap["webSearchApiKey"])

        // Anthropic Messages API payload & response extraction
        val anthropicPayload = VanieOnlineApiClient.buildAnthropicPayload(
            model = "claude-3-5-haiku-latest",
            systemPrompt = "You are VANIE.",
            history = listOf(
                ChatHistoryTurn("assistant", "Old assistant lead should be skipped"),
                ChatHistoryTurn("user", "Hi"),
                ChatHistoryTurn("user", "How are you?")
            ),
            userQuery = "Tell me about Kotlin"
        )
        assertTrue(anthropicPayload.contains("\"system\":\"You are VANIE.\""))
        assertEquals(
            "https://api.anthropic.com/v1/messages",
            VanieOnlineApiClient.resolveAnthropicMessagesUrl("https://api.anthropic.com/v1")
        )
        val anthropicResp = """{"content":[{"type":"text","text":"{\"reply\":\"Kotlin is modern and concise.\",\"action\":\"NONE\"}"}]}"""
        assertEquals(
            "{\"reply\":\"Kotlin is modern and concise.\",\"action\":\"NONE\"}",
            VanieOnlineApiClient.extractModelText(ApiProvider.ANTHROPIC, anthropicResp)
        )

        // Perplexity citations + Tavily / Serper / Brave parsing
        val pplxMock = HttpTransport { url, _, _, _ ->
            when {
                url.contains("api.perplexity.ai") -> HttpResponseData(
                    200,
                    """{"choices":[{"message":{"content":"{\"reply\":\"India won the match.\",\"action\":\"NONE\"}"}}],"citations":["https://www.espncricinfo.com/story/123","https://bbc.com/sport"]}"""
                )
                url.contains("api.tavily.com") -> HttpResponseData(
                    200,
                    """{"answer":"Bitcoin is trading near 95,000 USD.","results":[{"title":"BTC Price","url":"https://coingecko.com/btc","content":"Live BTC market update"}]}"""
                )
                url.contains("google.serper.dev") -> HttpResponseData(
                    200,
                    """{"answerBox":{"answer":"New Delhi"},"organic":[{"title":"India Capital","link":"https://en.wikipedia.org/wiki/New_Delhi","snippet":"New Delhi is the capital of India."}]}"""
                )
                url.contains("api.search.brave.com") -> HttpResponseData(
                    200,
                    """{"web":{"results":[{"title":"Kotlin 2.1","url":"https://kotlinlang.org","description":"Latest Kotlin release notes"}]}}"""
                )
                else -> HttpResponseData(404, "{}")
            }
        }
        val client = VanieOnlineApiClient(null, pplxMock)
        val pplxOut = client.queryOnlineAi(
            query = "Who won?",
            settings = ApiSettingsSnapshot(provider = ApiProvider.PERPLEXITY.id, apiKey = "pplx-key")
        )
        assertTrue(pplxOut.success)
        assertTrue(pplxOut.reply.contains("India won the match."))
        assertTrue(pplxOut.reply.contains("espncricinfo.com"))

        val tavilyRes = client.executeWebSearchApi("btc price", ApiSettingsSnapshot(webSearchProvider = "tavily", webSearchApiKey = "tvly-k"))
        assertTrue(tavilyRes.success)
        assertTrue(tavilyRes.directAnswer.contains("95,000"))

        val serperRes = client.executeWebSearchApi("capital of india", ApiSettingsSnapshot(webSearchProvider = "serper", webSearchApiKey = "srp-k"))
        assertTrue(serperRes.success)
        assertEquals("New Delhi", serperRes.directAnswer)

        val braveRes = client.executeWebSearchApi("kotlin release", ApiSettingsSnapshot(webSearchProvider = "brave", webSearchApiKey = "brv-k"))
        assertTrue(braveRes.success)
        assertEquals("kotlinlang.org", braveRes.snippets.first().sourceName)

        // Markdown link sanitization keeps clean readable label
        assertEquals(
            "Check Kotlin Docs for details.",
            VanieResponseFormatter.sanitizeResponse("Check [Kotlin Docs](https://kotlinlang.org/docs) for details.")
        )
    }

    @Test
    fun extendedInternetApisAndUnifiedSearchGroundingWorkEndToEnd() {
        val mockTransport = HttpTransport { url, _, _, body ->
            when {
                url.contains("news.google.com/rss") -> HttpResponseData(
                    200,
                    """
                    <rss><channel>
                      <item><title>ISRO launches new navigation satellite - The Hindu</title><source>The Hindu</source><pubDate>Thu, 17 Dec 2026 04:00:00 GMT</pubDate></item>
                      <item><title>India AI Mission expands GPU cluster</title><source>LiveMint</source><pubDate>Thu, 17 Dec 2026 03:00:00 GMT</pubDate></item>
                    </channel></rss>
                    """.trimIndent()
                )
                url.contains("api.spaceflightnewsapi.net") -> HttpResponseData(
                    200,
                    """{"results":[{"title":"ISRO Gaganyaan Test Flight Success","news_site":"SpaceNews","summary":"Uncrewed orbital test completed safely."}]}"""
                )
                url.contains("api.coingecko.com/api/v3/simple/price") -> HttpResponseData(
                    200,
                    """{"bitcoin":{"usd":95200.5,"inr":8105000.0,"usd_24h_change":3.42,"usd_market_cap":1880000000000}}"""
                )
                url.contains("restcountries.com/v3.1/name/") -> HttpResponseData(
                    200,
                    """[{"name":{"common":"Japan","official":"Japan"},"capital":["Tokyo"],"region":"Asia","subregion":"Eastern Asia","population":123294513,"area":377930,"currencies":{"JPY":{"name":"Japanese yen","symbol":"¥"}},"languages":{"jpn":"Japanese"},"timezones":["UTC+09:00"]}]"""
                )
                url.contains("geocoding-api.open-meteo.com") && url.contains("tokyo", ignoreCase = true) -> HttpResponseData(
                    200,
                    """{"results":[{"name":"Tokyo","country":"Japan","latitude":35.68,"longitude":139.69,"timezone":"Asia/Tokyo"}]}"""
                )
                url.contains("date.nager.at/api/v3/NextPublicHolidays/IN") -> HttpResponseData(
                    200,
                    """[{"date":"2026-12-25","name":"Christmas Day"},{"date":"2027-01-26","name":"Republic Day"}]"""
                )
                url.contains("api.mymemory.translated.net") -> HttpResponseData(
                    200,
                    """{"responseData":{"translatedText":"सुप्रभात"}}"""
                )
                url.contains("api.datamuse.com") -> HttpResponseData(
                    200,
                    """[{"word":"joyful"},{"word":"cheerful"},{"word":"content"}]"""
                )
                url.contains("themealdb.com") -> HttpResponseData(
                    200,
                    """{"meals":[{"strMeal":"Arrabiata Penne","strCategory":"Vegetarian","strArea":"Italian","strInstructions":"Boil pasta. Simmer garlic and tomatoes. Toss together.","strIngredient1":"Penne","strMeasure1":"250g","strIngredient2":"Tomatoes","strMeasure2":"400g"}]}"""
                )
                url.contains("openlibrary.org/search.json") -> HttpResponseData(
                    200,
                    """{"docs":[{"title":"Atomic Habits","author_name":["James Clear"],"first_publish_year":2018,"number_of_pages_median":320}]}"""
                )
                url.contains("api.tvmaze.com") -> HttpResponseData(
                    200,
                    """[{"show":{"name":"Breaking Bad","status":"Ended","premiered":"2008-01-20","rating":{"average":9.5},"genres":["Drama","Crime"],"summary":"<p>A chemistry teacher turns to making meth.</p>"}}]"""
                )
                url.contains("api.wheretheiss.at") -> HttpResponseData(
                    200,
                    """{"latitude":23.25,"longitude":77.41,"altitude":418.4,"velocity":27598.0,"visibility":"daylight"}"""
                )
                url.contains("api.openalex.org") -> HttpResponseData(
                    200,
                    """{"results":[{"title":"Attention Is All You Need","publication_year":2017,"cited_by_count":125000,"authorships":[{"author":{"display_name":"Ashish Vaswani"}}]}]}"""
                )
                url.contains("api.github.com/search/repositories") -> HttpResponseData(
                    200,
                    """{"items":[{"full_name":"langchain-ai/langchain","stargazers_count":98000,"language":"Python","description":"Build context-aware reasoning apps"}]}"""
                )
                url.contains("pypi.org/pypi/fastapi/json") -> HttpResponseData(
                    200,
                    """{"info":{"name":"fastapi","version":"0.115.6","summary":"FastAPI framework, high performance","license":"MIT"}}"""
                )
                url.contains("r.jina.ai/") -> HttpResponseData(
                    200,
                    "Title: Kotlin Language\nMarkdown Content:\nKotlin is a concise multiplatform programming language."
                )
                url.contains("world.openfoodfacts.org/cgi/search.pl") -> HttpResponseData(
                    200,
                    """{"products":[{"product_name":"Oreo Original","brands":"Mondelez","nutriments":{"energy-kcal_100g":480.0,"proteins_100g":5.0,"carbohydrates_100g":68.0}}]}"""
                )
                url.contains("generativelanguage.googleapis.com") -> {
                    val hasGrounding = body?.contains("ISRO") == true &&
                        (body.contains("Gaganyaan") || body.contains("navigation satellite"))
                    val reply = if (hasGrounding) "Based on live internet news, ISRO mission update confirmed." else "Un-grounded reply."
                    HttpResponseData(
                        200,
                        """{"candidates":[{"content":{"parts":[{"text":"{\"reply\":\"$reply\",\"action\":\"NONE\"}"}]}}]}"""
                    )
                }
                else -> HttpResponseData(404, "{}")
            }
        }

        val toolSuite = ToolerApiSuite(mockTransport, InMemoryFxCache())
        val ext = toolSuite.extended

        assertTrue(ext.fetchLiveNews("latest news today").reply.contains("ISRO launches new navigation satellite"))
        assertTrue(ext.fetchLiveNews("ISRO space news").reply.contains("Gaganyaan"))
        assertTrue(ext.fetchCryptoPrice("bitcoin price today").reply.contains("8,105,000.00"))
        assertTrue(ext.fetchCountryInfo("population of Japan").reply.contains("Tokyo"))
        assertTrue(ext.fetchWorldTime("current time in Tokyo").reply.contains("Asia/Tokyo"))
        assertTrue(ext.fetchPublicHolidays("upcoming holidays in India").reply.contains("Republic Day"))
        assertTrue(ext.translateText("translate good morning to hindi").reply.contains("सुप्रभात"))
        assertTrue(ext.fetchWordSynonymsOrAntonyms("synonyms of happy").reply.contains("joyful"))
        assertTrue(ext.fetchRecipe("pasta recipe").reply.contains("Arrabiata Penne"))
        assertTrue(ext.searchBooks("books by James Clear").reply.contains("Atomic Habits"))
        assertTrue(ext.searchEntertainment("tv show Breaking Bad").reply.contains("9.5/10"))
        assertTrue(ext.fetchIssLocation().reply.contains("418.4 km"))
        assertTrue(ext.searchResearchPapers("research papers on transformers").reply.contains("Attention Is All You Need"))
        assertTrue(ext.searchGitHubAndPackages("github repo langchain").reply.contains("langchain-ai/langchain"))
        assertTrue(ext.searchGitHubAndPackages("pypi package fastapi").reply.contains("0.115.6"))
        assertTrue(ext.fetchWebpageContent("summarize https://kotlinlang.org").reply.contains("Kotlin Language"))
        assertTrue(toolSuite.searchFoodNutrition("calories in oreo").reply.contains("480 kcal"))

        // Route classification checks + conceptual guards
        assertEquals(ApiRouteCategory.CRYPTO, VanieAgentOrchestrator.classifyApiRoute("bitcoin price in inr", "general"))
        assertEquals(ApiRouteCategory.OPEN_QUERY, VanieAgentOrchestrator.classifyApiRoute("what is bitcoin?", "general"))
        assertEquals(ApiRouteCategory.OPEN_QUERY, VanieAgentOrchestrator.classifyApiRoute("explain how exchange rate works", "general"))
        assertEquals(ApiRouteCategory.TRANSLATE, VanieAgentOrchestrator.classifyApiRoute("translate good morning to hindi", "general"))
        assertEquals(ApiRouteCategory.WORLD_TIME, VanieAgentOrchestrator.classifyApiRoute("current time in Tokyo", "time"))
        assertEquals(ApiRouteCategory.LIVE_NEWS, VanieAgentOrchestrator.classifyApiRoute("latest news today", "general"))
        assertEquals(ApiRouteCategory.RECIPE, VanieAgentOrchestrator.classifyApiRoute("how to make butter chicken recipe", "general"))
        assertEquals(ApiRouteCategory.WEB_READER, VanieAgentOrchestrator.classifyApiRoute("summarize https://kotlinlang.org", "general"))

        // Orchestrator feeds live internet news grounding into Online AI for fresh questions
        val learner = VanieSelfLearningEngine(InMemoryLearningStore())
        val onlineClient = VanieOnlineApiClient(null, mockTransport)
        val orchestrator = VanieAgentOrchestrator(onlineClient, toolSuite, learner)

        val groundedAiRes = orchestrator.processQuery(
            query = "What happened with ISRO satellite today?",
            offlineNlp = NlpResult("general", 0.35f, "neutral", 0.5f, "fallback"),
            settings = ApiSettingsSnapshot(onlineAiEnabled = true, provider = "gemini", apiKey = "AIza-fake-key"),
            hasInternet = true,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        assertEquals("online_ai", groundedAiRes.sourceTag)
        assertTrue(groundedAiRes.apiUsed.contains("web_search"))
        assertTrue(groundedAiRes.responseText.contains("ISRO mission update confirmed"))

        // Zero-key mode still answers current/fresh queries via live Spaceflight / Google News RSS
        val freeFreshRes = orchestrator.processQuery(
            query = "What happened with ISRO satellite today?",
            offlineNlp = NlpResult("general", 0.35f, "neutral", 0.5f, "fallback"),
            settings = ApiSettingsSnapshot(onlineAiEnabled = false),
            hasInternet = true,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        assertEquals("web_api", freeFreshRes.sourceTag)
        assertTrue(freeFreshRes.responseText.contains("Gaganyaan"))

        val freeGeneralNewsRes = orchestrator.processQuery(
            query = "What happened in India AI Mission today?",
            offlineNlp = NlpResult("general", 0.35f, "neutral", 0.5f, "fallback"),
            settings = ApiSettingsSnapshot(onlineAiEnabled = false),
            hasInternet = true,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        assertEquals("web_api", freeGeneralNewsRes.sourceTag)
        assertTrue(freeGeneralNewsRes.responseText.contains("ISRO launches new navigation satellite"))

        // Volatile live sources must NOT be stale-cached in offline learned memory
        learner.learnSuccessfulAnswer("bitcoin price today", "old btc price", "crypto_api")
        assertNull(learner.recallLearnedAnswer("bitcoin price today"))

        // Pure coding prompts skip internet search grounding
        val codeAnalysis = VanieQueryUnderstanding.analyze("Write a python function to sort a list")
        assertFalse(
            VanieAgentOrchestrator.shouldFetchInternetGrounding(
                ApiRouteCategory.OPEN_QUERY,
                codeAnalysis,
                "write a python function to sort a list"
            )
        )
    }

    @Test
    fun offlineDailyChatDeviceTogglesAndContinuousVoiceWork() = runBlocking {
        // 1. Offline daily chat varies across repeated turns without exact back-to-back repeats
        val greet1 = VanieOfflineChatEngine.generateReply(OfflineChatTopic.GREETING, DetectedLanguage.HINGLISH, userName = "Ayush")
        val greet2 = VanieOfflineChatEngine.generateReply(OfflineChatTopic.GREETING, DetectedLanguage.HINGLISH, userName = "Ayush")
        val greet3 = VanieOfflineChatEngine.generateReply(OfflineChatTopic.GREETING, DetectedLanguage.HINGLISH, userName = "Ayush")
        assertTrue(greet1 != greet2 && greet2 != greet3)
        assertTrue(greet1.contains("Ayush"))

        val bored1 = VanieQueryUnderstanding.analyze("bore ho raha hoon", userName = "Ayush")
        val bored2 = VanieQueryUnderstanding.analyze("bore ho raha hoon", userName = "Ayush")
        assertEquals(QueryKind.CONVERSATIONAL, bored1.queryKind)
        assertFalse(bored1.isSearchableKnowledgeQuery)
        assertNotEquals(bored1.directSuggestedReply, bored2.directSuggestedReply)

        val meal1 = VanieQueryUnderstanding.analyze("khana khaya?", userName = "Ayush")
        val meal2 = VanieQueryUnderstanding.analyze("khana khaya?", userName = "Ayush")
        assertEquals(QueryKind.CONVERSATIONAL, meal1.queryKind)
        assertNotEquals(meal1.directSuggestedReply, meal2.directSuggestedReply)

        // Orchestrator offline resolution never drops casual Hinglish chats into generic clarification
        val learner = VanieSelfLearningEngine(InMemoryLearningStore())
        val mockTransport = HttpTransport { _, _, _, _ -> HttpResponseData(0, "") }
        val onlineClient = VanieOnlineApiClient(null, mockTransport)
        val toolSuite = ToolerApiSuite(mockTransport)
        val orchestrator = VanieAgentOrchestrator(onlineClient, toolSuite, learner)

        val offlineChat1 = orchestrator.processQuery(
            query = "thak gaya aaj bahut",
            offlineNlp = NlpResult("general", 0.35f, "neutral", 0.5f, "fallback"),
            settings = ApiSettingsSnapshot(onlineAiEnabled = false),
            hasInternet = false,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        val offlineChat2 = orchestrator.processQuery(
            query = "thak gaya aaj bahut",
            offlineNlp = NlpResult("general", 0.35f, "neutral", 0.5f, "fallback"),
            settings = ApiSettingsSnapshot(onlineAiEnabled = false),
            hasInternet = false,
            history = emptyList(),
            deviceContextSummary = "",
            nluActionResolver = { ActionCommand.NONE }
        )
        assertEquals("offline_npu", offlineChat1.sourceTag)
        assertNotEquals(offlineChat1.responseText, offlineChat2.responseText)

        // 2. Full live-screen and device-setting routing & action tags
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("turn on dark mode").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("mobile data on").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("open nfc settings").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("toggle auto sync switch").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("tap option 2").queryKind)
        assertEquals(QueryKind.DEVICE_OR_UTILITY, VanieQueryUnderstanding.analyze("type hello in search box").queryKind)
        assertEquals(QueryKind.FACTUAL_QUESTION, VanieQueryUnderstanding.analyze("what is dark mode?").queryKind)

        val expectedTags = mapOf(
            "MOBILE_DATA_ON" to ActionCommand.MOBILE_DATA_ON,
            "MOBILE_DATA_OFF" to ActionCommand.MOBILE_DATA_OFF,
            "LOCATION_ON" to ActionCommand.LOCATION_ON,
            "LOCATION_OFF" to ActionCommand.LOCATION_OFF,
            "HOTSPOT_ON" to ActionCommand.HOTSPOT_ON,
            "HOTSPOT_OFF" to ActionCommand.HOTSPOT_OFF,
            "AIRPLANE_ON" to ActionCommand.AIRPLANE_ON,
            "AIRPLANE_OFF" to ActionCommand.AIRPLANE_OFF,
            "DARK_MODE_ON" to ActionCommand.DARK_MODE_ON,
            "DARK_MODE_OFF" to ActionCommand.DARK_MODE_OFF,
            "BATTERY_SAVER_ON" to ActionCommand.BATTERY_SAVER_ON,
            "BATTERY_SAVER_OFF" to ActionCommand.BATTERY_SAVER_OFF,
            "AUTO_BRIGHTNESS_ON" to ActionCommand.AUTO_BRIGHTNESS_ON,
            "AUTO_BRIGHTNESS_OFF" to ActionCommand.AUTO_BRIGHTNESS_OFF,
            "OPEN_DEVICE_SETTING" to ActionCommand.OPEN_DEVICE_SETTING,
            "TOGGLE_SCREEN_SWITCH" to ActionCommand.TOGGLE_SCREEN_SWITCH,
            "TAP_SCREEN_INDEX" to ActionCommand.TAP_SCREEN_INDEX
        )
        expectedTags.forEach { (tag, cmd) ->
            assertEquals(cmd, VaniePythonBridge.resolveExactActionTag(tag))
        }

        // 3. Continuous voice exit command detector + farewell greeting variety
        assertTrue(VanieVoiceTranscriptProcessor.isVoiceExitCommand("bye"))
        assertTrue(VanieVoiceTranscriptProcessor.isVoiceExitCommand("Ok bye bye Vanie"))
        assertTrue(VanieVoiceTranscriptProcessor.isVoiceExitCommand("thanks"))
        assertTrue(VanieVoiceTranscriptProcessor.isVoiceExitCommand("Thank you so much"))
        assertTrue(VanieVoiceTranscriptProcessor.isVoiceExitCommand("ab ho gaya"))
        assertTrue(VanieVoiceTranscriptProcessor.isVoiceExitCommand("abb ho gaya Vanie"))
        assertTrue(VanieVoiceTranscriptProcessor.isVoiceExitCommand("bas karo"))
        assertTrue(VanieVoiceTranscriptProcessor.isVoiceExitCommand("stop listening"))
        assertTrue(VanieVoiceTranscriptProcessor.isVoiceExitCommand("shukriya"))

        assertFalse(VanieVoiceTranscriptProcessor.isVoiceExitCommand("thanks open youtube"))
        assertFalse(VanieVoiceTranscriptProcessor.isVoiceExitCommand("what does thank you mean"))
        assertFalse(VanieVoiceTranscriptProcessor.isVoiceExitCommand("turn on dark mode"))

        val byeVoice1 = VanieOfflineChatEngine.generateVoiceClosingGreeting(DetectedLanguage.HINGLISH, "Ayush")
        val byeVoice2 = VanieOfflineChatEngine.generateVoiceClosingGreeting(DetectedLanguage.HINGLISH, "Ayush")
        assertTrue(byeVoice1.isNotBlank() && byeVoice2.isNotBlank())
        assertNotEquals(byeVoice1, byeVoice2)

        // 4. Seamless continuous-voice migration default in storage profile parser
        val upgradedProfile = VanieChatStorage.parseProfileJsonSafe("""{"name":"Ayush","autoListenAfterReply":false}""")
        assertTrue(upgradedProfile.autoListenAfterReply)
        val animationEnabledProfile = VanieChatStorage.parseProfileJsonSafe(
            """{"name":"Ayush","typingAnimationEnabled":false}"""
        )
        assertTrue(animationEnabledProfile.typingAnimationEnabled)
        val explicitOffProfile = VanieChatStorage.parseProfileJsonSafe("""{"name":"Ayush","continuousVoiceV2":true,"autoListenAfterReply":false}""")
        assertFalse(explicitOffProfile.autoListenAfterReply)
    }

    @Test
    fun deepAppControlContactConfirmationAndVoiceCallWork() {
        try {
            // 1. Offline fuzzy, phonetic & duplicate-name contact matching
            val phoneBook = listOf(
                ResolvedContact("1", "Mom", "+91 9811111111"),
                ResolvedContact("2", "Mom", "9811111111"), // duplicate formatted same number
                ResolvedContact("3", "Rahul Sharma", "+91 9822222221"),
                ResolvedContact("4", "Rahul Verma", "+91 9822222222"),
                ResolvedContact("5", "Priya", "+91 9833333331"),
                ResolvedContact("6", "Priya", "+91 9833333332"), // identical name, different number
                ResolvedContact("7", "Ayush", "+91 9844444444")
            )

            // Same person + same normalized 10-digit number deduplicates to SingleMatch
            val momMatch = VanieContactMatcher.rankCandidates("Mom", phoneBook)
            assertTrue(momMatch is ContactResolutionResult.SingleMatch)
            assertEquals("Mom", (momMatch as ContactResolutionResult.SingleMatch).contact.name)

            // Phonetic offline match ("Aayush" -> "Ayush")
            val phoneticMatch = VanieContactMatcher.rankCandidates("Aayush", phoneBook)
            assertTrue(phoneticMatch is ContactResolutionResult.SingleMatch)
            assertEquals("Ayush", (phoneticMatch as ContactResolutionResult.SingleMatch).contact.name)

            // Shared token ("Rahul" -> "Rahul Sharma" + "Rahul Verma") triggers guided disambiguation
            val rahulMatch = VanieContactMatcher.rankCandidates("Rahul", phoneBook)
            assertTrue(rahulMatch is ContactResolutionResult.MultipleMatches)
            assertEquals(2, (rahulMatch as ContactResolutionResult.MultipleMatches).matches.size)

            // Identical contact name with two distinct numbers preserves both for disambiguation
            val priyaMatch = VanieContactMatcher.rankCandidates("Priya", phoneBook)
            assertTrue(priyaMatch is ContactResolutionResult.MultipleMatches)
            assertEquals(2, (priyaMatch as ContactResolutionResult.MultipleMatches).matches.size)

            // 2. Spoken choice & Yes/Agree / No/Disagree confirmation detection
            // Shorter exact-token match ("Rahul Verma", len 11) ranks #1 before ("Rahul Sharma", len 12)
            val candidates = rahulMatch.matches
            assertEquals("Rahul Verma", candidates[0].name)
            assertEquals("Rahul Sharma", candidates[1].name)
            assertEquals("Rahul Sharma", VanieContactMatcher.parseSpokenCandidateChoice("2", candidates)?.name)
            assertEquals("Rahul Sharma", VanieContactMatcher.parseSpokenCandidateChoice("dusra wala", candidates)?.name)
            assertEquals("Rahul Verma", VanieContactMatcher.parseSpokenCandidateChoice("first", candidates)?.name)
            assertEquals("Rahul Sharma", VanieContactMatcher.parseSpokenCandidateChoice("call Rahul Sharma", candidates)?.name)

            assertTrue(VanieContactMatcher.isConfirmPhrase("yes"))
            assertTrue(VanieContactMatcher.isConfirmPhrase("I agree"))
            assertTrue(VanieContactMatcher.isConfirmPhrase("haanji"))
            assertTrue(VanieContactMatcher.isRejectPhrase("no"))
            assertTrue(VanieContactMatcher.isRejectPhrase("disagree"))
            assertTrue(VanieContactMatcher.isRejectPhrase("mat karo"))

            // 3. Pending interaction store + QueryUnderstanding guard (keeps Yes/No/Draft in device routing)
            VaniePendingActionStore.set(
                PendingTelephonyInteraction(
                    kind = PendingActionKind.CALL,
                    step = PendingStep.AWAITING_FINAL_CONFIRM,
                    originalQuery = "Mom",
                    selectedContact = momMatch.contact
                )
            )
            assertEquals(
                QueryKind.DEVICE_OR_UTILITY,
                VanieQueryUnderstanding.analyze("yes", hasPendingDraftOrAlarm = false).queryKind
            )
            assertEquals(
                QueryKind.DEVICE_OR_UTILITY,
                VanieQueryUnderstanding.analyze("agree", hasPendingDraftOrAlarm = false).queryKind
            )
            assertEquals(
                QueryKind.DEVICE_OR_UTILITY,
                VanieQueryUnderstanding.analyze("disagree", hasPendingDraftOrAlarm = false).queryKind
            )

            VaniePendingActionStore.set(
                PendingTelephonyInteraction(
                    kind = PendingActionKind.WHATSAPP_MESSAGE,
                    step = PendingStep.AWAITING_MESSAGE_BODY,
                    originalQuery = "Ayush",
                    selectedContact = phoneticMatch.contact
                )
            )
            assertEquals(
                QueryKind.DEVICE_OR_UTILITY,
                VanieQueryUnderstanding.analyze("I will reach home in 15 minutes", hasPendingDraftOrAlarm = false).queryKind
            )
            VaniePendingActionStore.clear()
            assertNull(VaniePendingActionStore.getActive())

            // 4. Deep in-app screen ordinals, action tags & floating bubble commands
            assertEquals(1, VanieAccessibilityService.resolveSpokenItemIndex("first"))
            assertEquals(2, VanieAccessibilityService.resolveSpokenItemIndex("dusra"))
            assertEquals(3, VanieAccessibilityService.resolveSpokenItemIndex("tap 3"))
            assertEquals(5, VanieAccessibilityService.resolveSpokenItemIndex("fifth option"))

            assertEquals(ActionCommand.APP_SEARCH_IN_SCREEN, VaniePythonBridge.resolveExactActionTag("APP_SEARCH_IN_SCREEN"))
            assertEquals(ActionCommand.SUBMIT_SCREEN_INPUT, VaniePythonBridge.resolveExactActionTag("SUBMIT_SCREEN_INPUT"))
            assertEquals(ActionCommand.CONFIRM_PENDING_ACTION, VaniePythonBridge.resolveExactActionTag("CONFIRM_PENDING_ACTION"))
            assertEquals(ActionCommand.CANCEL_PENDING_ACTION, VaniePythonBridge.resolveExactActionTag("CANCEL_PENDING_ACTION"))
            assertEquals(ActionCommand.SELECT_CONTACT_OPTION, VaniePythonBridge.resolveExactActionTag("SELECT_CONTACT_OPTION"))
            assertEquals(ActionCommand.SUPPLY_DRAFT_BODY, VaniePythonBridge.resolveExactActionTag("SUPPLY_DRAFT_BODY"))
            assertEquals(ActionCommand.FLOATING_BUBBLE_ON, VaniePythonBridge.resolveExactActionTag("FLOATING_BUBBLE_ON"))
            assertEquals(ActionCommand.FLOATING_BUBBLE_OFF, VaniePythonBridge.resolveExactActionTag("FLOATING_BUBBLE_OFF"))

            assertEquals(
                QueryKind.DEVICE_OR_UTILITY,
                VanieQueryUnderstanding.analyze("search lo-fi beats here").queryKind
            )
            assertEquals(
                QueryKind.DEVICE_OR_UTILITY,
                VanieQueryUnderstanding.analyze("start floating bubble").queryKind
            )
            assertEquals(
                QueryKind.DEVICE_OR_UTILITY,
                VanieQueryUnderstanding.analyze("hey VANIE put on speaker").queryKind
            )

            // 5. Floating bubble preference persistence defaults cleanly to enabled
            val defaultBubbleProfile = VanieChatStorage.parseProfileJsonSafe("""{"name":"Ayush"}""")
            assertTrue(defaultBubbleProfile.floatingBubbleEnabled)
            val disabledBubbleProfile = VanieChatStorage.parseProfileJsonSafe("""{"name":"Ayush","floatingBubbleEnabled":false}""")
            assertFalse(disabledBubbleProfile.floatingBubbleEnabled)
        } finally {
            VaniePendingActionStore.clear()
        }
    }
}
