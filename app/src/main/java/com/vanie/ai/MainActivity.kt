package com.vanie.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.api.ChatHistoryTurn
import com.vanie.ai.api.ToolerApiSuite
import com.vanie.ai.api.VanieApiConfig
import com.vanie.ai.api.VanieOnlineApiClient
import com.vanie.ai.accessibility.VanieAccessibilityService
import com.vanie.ai.brain.VanieAgentOrchestrator
import com.vanie.ai.brain.VanieOfflineChatEngine
import com.vanie.ai.brain.VanieSelfLearningEngine
import com.vanie.ai.cloud.CloudProfileData
import com.vanie.ai.cloud.CloudSyncPayload
import com.vanie.ai.cloud.GoogleAuthResult
import com.vanie.ai.cloud.VanieGoogleAuthManager
import com.vanie.ai.cloud.VanieGoogleCloudSyncClient
import com.vanie.ai.control.AutomationSettingsSnapshot
import com.vanie.ai.control.DeviceControlStep
import com.vanie.ai.control.VanieAlarmState
import com.vanie.ai.control.VanieAutomationConfig
import com.vanie.ai.control.VanieDeviceController
import com.vanie.ai.control.VanieLiveControlRunner
import com.vanie.ai.control.VanieLocalControlServer
import com.vanie.ai.control.VanieStopwatch
import com.vanie.ai.control.VanieSystemControlApi
import com.vanie.ai.control.VanieTaskManager
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.nlp.VanieNlpEngine
import com.vanie.ai.nlp.VanieQueryUnderstanding
import com.vanie.ai.notification.VanieNotificationService
import com.vanie.ai.python.VaniePythonBridge
import com.vanie.ai.receiver.VanieCallReceiver
import com.vanie.ai.service.VanieFloatingBubbleService
import com.vanie.ai.service.VanieVoiceService
import com.vanie.ai.telephony.PendingActionKind
import com.vanie.ai.telephony.VaniePendingActionStore
import com.vanie.ai.telephony.VanieTelephonyController
import com.vanie.ai.ui.screens.ChatMessage
import com.vanie.ai.ui.screens.ChatScreen
import com.vanie.ai.ui.theme.VANIETheme
import com.vanie.ai.update.VanieAppUpdater
import com.vanie.ai.util.VanieChatSession
import com.vanie.ai.util.VanieChatStorage
import com.vanie.ai.util.VanieHaptics
import com.vanie.ai.util.VanieResponseFormatter
import com.vanie.ai.util.VanieTtsUtils
import com.vanie.ai.util.VanieUserProfile
import com.vanie.ai.util.VanieVoiceTranscriptProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var pythonBridge: VaniePythonBridge
    private val offlineNlpEngine by lazy { VanieNlpEngine(this) }
    private lateinit var deviceController: VanieDeviceController
    private lateinit var telephonyController: VanieTelephonyController
    private lateinit var automationConfig: VanieAutomationConfig
    private lateinit var systemControlApi: VanieSystemControlApi
    private lateinit var localControlServer: VanieLocalControlServer
    private lateinit var googleAuthManager: VanieGoogleAuthManager
    private lateinit var cloudSyncClient: VanieGoogleCloudSyncClient
    private lateinit var appUpdater: VanieAppUpdater
    private lateinit var apiConfig: VanieApiConfig
    private lateinit var onlineApiClient: VanieOnlineApiClient
    private lateinit var toolerApiSuite: ToolerApiSuite
    private lateinit var selfLearningEngine: VanieSelfLearningEngine
    private lateinit var agentOrchestrator: VanieAgentOrchestrator

    private val mainHandler = Handler(Looper.getMainLooper())
    private var textToSpeech: TextToSpeech? = null
    private var isTtsReady = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var cloudBackupJob: Job? = null

    @Volatile
    private var pendingNativeAccount: GoogleSignInAccount? = null
    @Volatile
    private var pendingDeviceAccountEmail: String? = null

    private val aiChatHistory = mutableListOf<ChatHistoryTurn>()
    private val chatMessages = mutableStateListOf<ChatMessage>()
    private val chatSessionsState = mutableStateListOf<VanieChatSession>()
    private val isThinkingState = mutableStateOf(false)
    private val isVoiceListeningState = mutableStateOf(false)
    private val isContinuousVoiceSessionState = mutableStateOf(false)
    private val voicePartialTextState = mutableStateOf("")
    private val voiceRmsLevelState = mutableStateOf(0f)
    private val isVanieSpeakingState = mutableStateOf(false)
    private var lastPartialUpdateAtMs = 0L
    private var accumulatedPauseDraft = ""
    @Volatile
    private var pendingVoiceAutoResumeAfterReply = false
    @Volatile
    private var endVoiceSessionAfterSpeech = false
    @Volatile
    private var promptedOverlayThisLaunch = false
    @Volatile
    private var resumeVoiceOnForegroundReturn = false
    private var voiceHardErrorCount = 0
    private val restartVoiceRunnable = Runnable {
        if (isContinuousVoiceSessionState.value &&
            !isVoiceListeningState.value &&
            !isThinkingState.value &&
            !isVanieSpeakingState.value &&
            !isDestroyed &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            startVoiceListening()
        }
    }
    private val userProfileState = mutableStateOf(VanieUserProfile())
    private val apiSettingsState = mutableStateOf(ApiSettingsSnapshot())
    private val automationSettingsState = mutableStateOf(AutomationSettingsSnapshot())
    private val updateUiState = mutableStateOf(VanieAppUpdater.UpdateUiState())
    private val openUpdateTriggerState = mutableStateOf(0)
    private val googleSyncBusyState = mutableStateOf(false)
    private val googleSyncStatusState = mutableStateOf<String?>(null)
    private val customGoogleClientIdState = mutableStateOf("")
    private val apiTestStatusState = mutableStateOf<String?>(null)
    private val accessibilityControlConnectedState = mutableStateOf(false)

    private val googleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val parsed = googleAuthManager.parseNativeSignInResult(result.data)
        parsed.onSuccess { account ->
            pendingNativeAccount = account
            pendingDeviceAccountEmail = account.email
            googleSyncBusyState.value = true
            googleSyncStatusState.value = "Connecting Google account..."
            lifecycleScope.launch(Dispatchers.IO) {
                val tokenRes = googleAuthManager.fetchTokenForNativeAccount(account)
                handleGoogleAuthOutcome(tokenRes, preferRemoteCloud = true, quiet = false)
            }
        }.onFailure { err ->
            if (err.message == "NATIVE_OAUTH_UNREGISTERED") {
                launchDeviceGoogleAccountPicker()
            } else {
                googleSyncBusyState.value = false
                googleSyncStatusState.value = err.message ?: "Google sign-in canceled."
            }
        }
    }

    private val googleDeviceAccountLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val chosenEmail = if (result.resultCode == RESULT_OK) {
            googleAuthManager.extractChosenAccountEmail(result.data)
        } else null
        if (chosenEmail.isNullOrBlank()) {
            googleSyncBusyState.value = false
            googleSyncStatusState.value = null
            return@registerForActivityResult
        }
        pendingNativeAccount = null
        pendingDeviceAccountEmail = chosenEmail
        googleSyncBusyState.value = true
        googleSyncStatusState.value = "Connecting $chosenEmail..."
        lifecycleScope.launch(Dispatchers.IO) {
            val tokenRes = googleAuthManager.fetchTokenForAccountEmail(chosenEmail)
            handleGoogleAuthOutcome(tokenRes, preferRemoteCloud = true, quiet = false)
        }
    }

    private val googleRecoverScopeLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val account = pendingNativeAccount
        val fallbackEmail = pendingDeviceAccountEmail
        if (result.resultCode == RESULT_OK && (account != null || !fallbackEmail.isNullOrBlank())) {
            googleSyncBusyState.value = true
            lifecycleScope.launch(Dispatchers.IO) {
                val tokenRes = if (account != null) {
                    googleAuthManager.fetchTokenForNativeAccount(account)
                } else {
                    googleAuthManager.fetchTokenForAccountEmail(fallbackEmail.orEmpty())
                }
                handleGoogleAuthOutcome(tokenRes, preferRemoteCloud = true, quiet = false)
            }
        } else if (!fallbackEmail.isNullOrBlank()) {
            applyDeviceLinkedGoogleProfile(
                email = fallbackEmail,
                displayName = account?.displayName.orEmpty()
                    .ifBlank { VanieGoogleAuthManager.deriveFriendlyNameFromEmail(fallbackEmail) },
                photoUrl = account?.photoUrl?.toString().orEmpty()
            )
        } else {
            googleSyncBusyState.value = false
            googleSyncStatusState.value = "Google sign-in canceled."
        }
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isContinuousVoiceSessionState.value = userProfileState.value.autoListenAfterReply
            voiceHardErrorCount = 0
            startVoiceListening()
        } else {
            Toast.makeText(this, "Microphone permission is needed for voice input", Toast.LENGTH_SHORT).show()
        }
    }

    private val bgControlPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            VanieVoiceService.setVoiceEnabled(this, true)
            Toast.makeText(this, "Background Live Voice Control active", Toast.LENGTH_SHORT).show()
        } else {
            automationConfig.update { it.copy(bgVoiceControlEnabled = false) }
            automationSettingsState.value = automationConfig.load()
            Toast.makeText(this, "Microphone permission is required for BG Live Voice Control", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.setFlags(
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        )
        enableHighRefreshRate()

        VanieTaskManager.init(this)
        apiConfig = VanieApiConfig(this)
        onlineApiClient = VanieOnlineApiClient(this)
        toolerApiSuite = ToolerApiSuite(this)
        selfLearningEngine = VanieSelfLearningEngine(this)
        agentOrchestrator = VanieAgentOrchestrator(onlineApiClient, toolerApiSuite, selfLearningEngine)
        pythonBridge = VaniePythonBridge(this)
        deviceController = VanieDeviceController(this)
        telephonyController = VanieTelephonyController(this)
        automationConfig = VanieAutomationConfig(this)
        systemControlApi = VanieSystemControlApi(this, deviceController, telephonyController, automationConfig)
        localControlServer = VanieLocalControlServer(this, systemControlApi, automationConfig)
        googleAuthManager = VanieGoogleAuthManager(this)
        cloudSyncClient = VanieGoogleCloudSyncClient()
        customGoogleClientIdState.value = googleAuthManager.getCustomOAuthClientId()
        appUpdater = VanieAppUpdater(this, this).apply {
            onUiStateChanged = { state -> updateUiState.value = state }
        }
        updateUiState.value = appUpdater.getCurrentUiState()
        if (intent?.getBooleanExtra(VanieAppUpdater.EXTRA_OPEN_UPDATE_DIALOG, false) == true) {
            openUpdateTriggerState.value += 1
        }
        textToSpeech = TextToSpeech(this, this)

        loadInitialState()
        if (onlineApiClient.isNetworkAvailable()) {
            appUpdater.checkForUpdate(autoDownloadIfAvailable = false, respectWifiAutoSetting = true)
            if (userProfileState.value.isGoogleLinked) {
                syncGoogleAccountNow(preferRemoteCloud = true, quiet = true)
            }
        }

        setContent {
            VANIETheme {
                ChatScreen(
                    messages = chatMessages,
                    chatSessions = chatSessionsState,
                    isThinking = isThinkingState.value,
                    isVoiceListening = isVoiceListeningState.value,
                    isContinuousVoiceActive = isContinuousVoiceSessionState.value,
                    voicePartialText = voicePartialTextState.value,
                    voiceRmsLevel = voiceRmsLevelState.value,
                    isVanieSpeaking = isVanieSpeakingState.value,
                    userProfile = userProfileState.value,
                    apiSettings = apiSettingsState.value,
                    automationSettings = automationSettingsState.value,
                    accessibilityControlConnected = accessibilityControlConnectedState.value,
                    updateState = updateUiState.value,
                    openUpdateTrigger = openUpdateTriggerState.value,
                    googleSyncBusy = googleSyncBusyState.value,
                    googleSyncStatus = googleSyncStatusState.value,
                    customGoogleClientId = customGoogleClientIdState.value,
                    apiTestStatus = apiTestStatusState.value,
                    onSendMessage = { query -> handleUserMessage(query, fromVoice = false) },
                    onSendReply = { query, message ->
                        handleUserMessage(query, fromVoice = false, replyContext = message)
                    },
                    onMicClick = { toggleVoiceInput() },
                    onStopVoiceSession = { stopContinuousVoiceSession() },
                    onStopSpeaking = { stopVanieSpeaking() },
                    onNewChat = { startNewChatSession() },
                    onClearChat = { clearCurrentChat() },
                    onOpenChatHistory = { refreshChatSessions() },
                    onOpenChatSession = { sessionId -> openChatSession(sessionId) },
                    onToggleMessageReaction = { messageId, reaction ->
                        toggleMessageReaction(messageId, reaction)
                    },
                    onExportChat = { exportChatHistory() },
                    onSaveProfile = { name, age, city, bio, avatarPath ->
                        saveUserProfile(name, age, city, bio, avatarPath)
                    },
                    onGoogleSignIn = { startGoogleSignIn() },
                    onGooglePkceSignIn = { clientId -> startGooglePkceSignIn(clientId) },
                    onGoogleSyncNow = { syncGoogleAccountNow(preferRemoteCloud = false, quiet = false) },
                    onGoogleSignOut = { signOutGoogleAccount() },
                    onToggleTts = { enabled -> updateTtsEnabled(enabled) },
                    onChangeSpeechRate = { rate -> updateSpeechRate(rate) },
                    onToggleTypingAnim = { enabled -> updateTypingAnimEnabled(enabled) },
                    onToggleConciseMode = { enabled -> updateConciseMode(enabled) },
                    onToggleAutoListen = { enabled -> updateAutoListenAfterReply(enabled) },
                    onToggleFloatingBubble = { enabled -> updateFloatingBubbleEnabled(enabled) },
                    onSaveApiConfig = { snapshot -> saveApiSettings(snapshot) },
                    onTestApiConnection = { snapshot -> testApiSettings(snapshot) },
                    onUpdateAutomation = { snapshot -> updateAutomationSettings(snapshot) },
                    onOpenSpecialPermission = { perm -> deviceController.openSpecialPermissionSetting(perm) },
                    onRequestSystemReport = { handleUserMessage("system report") },
                    onCheckUpdate = {
                        appUpdater.checkForUpdate(
                            autoDownloadIfAvailable = false,
                            respectWifiAutoSetting = true
                        )
                    },
                    onDownloadAndInstallUpdate = { force ->
                        appUpdater.startUpdate(forceDownload = force, autoInstallAfterDownload = false)
                    },
                    onInstallReadyUpdate = { appUpdater.installDownloadedUpdate() },
                    onCancelUpdate = { appUpdater.cancelUpdate() },
                    onToggleAutoWifiUpdate = { enabled -> appUpdater.setAutoDownloadOnWifi(enabled) },
                    onDismissJustUpdatedBanner = { appUpdater.dismissJustUpdatedBanner() }
                )
            }
        }
    }

    private fun loadInitialState() {
        val storedProfile = VanieChatStorage.loadProfile(this)
        val brainProfile = selfLearningEngine.getProfileSnapshot()
        val brainAge = brainProfile.personalFacts["age"]?.toIntOrNull()?.takeIf { it in 1..130 }
        val mergedProfile = storedProfile.copy(
            name = storedProfile.name.takeIf { it != "Friend" || brainProfile.preferredName.isBlank() }
                ?: brainProfile.preferredName.ifBlank { "Friend" },
            age = storedProfile.age ?: brainAge,
            city = storedProfile.city.ifBlank { brainProfile.homeCity },
            bio = storedProfile.bio.ifBlank { brainProfile.personalFacts["bio"].orEmpty() }
        )
        userProfileState.value = mergedProfile
        apiSettingsState.value = apiConfig.load()
        val loadedAuto = automationConfig.load()
        automationSettingsState.value = loadedAuto
        if (loadedAuto.localControlApiEnabled) {
            localControlServer.start(loadedAuto.localControlPort)
        }
        if (loadedAuto.bgVoiceControlEnabled &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            VanieVoiceService.setVoiceEnabled(this, true)
        }
        if (mergedProfile.name != "Friend" ||
            mergedProfile.city.isNotBlank() ||
            mergedProfile.bio.isNotBlank() ||
            mergedProfile.age != null ||
            mergedProfile.email.isNotBlank()
        ) {
            selfLearningEngine.updateUserProfile(
                name = if (mergedProfile.name == "Friend") "" else mergedProfile.name,
                city = mergedProfile.city,
                bio = mergedProfile.bio,
                age = mergedProfile.age,
                email = mergedProfile.email.ifBlank { null }
            )
        }

        val savedMessages = VanieChatStorage.loadMessages(this)
        chatMessages.clear()
        chatMessages.addAll(savedMessages)
        refreshChatSessions()
        aiChatHistory.clear()
        for (msg in savedMessages.takeLast(12)) {
            aiChatHistory.add(
                ChatHistoryTurn(
                    role = if (msg.sender == "user") "user" else "assistant",
                    text = messageTextForContext(msg)
                )
            )
        }
    }

    private fun currentTimeLabel(): String {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    private fun handleUserMessage(
        rawQuery: String,
        fromVoice: Boolean = false,
        replyContext: ChatMessage? = null
    ) {
        val query = rawQuery.trim()
        if (query.isEmpty() || isThinkingState.value) return
        val contextualQuery = replyContext?.let { repliedMessage ->
            val repliedSpeaker = if (repliedMessage.sender == "user") "the user" else "VANIE"
            "The user is replying to this message from $repliedSpeaker: " +
                "\"${repliedMessage.text.take(1200)}\"\n\n" +
                "Use it as context for the user's reply: $query"
        } ?: query

        mainHandler.removeCallbacks(restartVoiceRunnable)
        chatMessages.add(
            ChatMessage(
                sender = "user",
                text = query,
                timestamp = currentTimeLabel(),
                replyToMessageId = replyContext?.id,
                replyToText = replyContext?.text,
                replyToSender = replyContext?.sender
            )
        )
        VanieChatStorage.saveMessages(this, chatMessages)

        // End continuous voice mode gracefully on farewell / thanks / done spoken phrases
        if (fromVoice && isContinuousVoiceSessionState.value && VanieVoiceTranscriptProcessor.isVoiceExitCommand(query)) {
            isContinuousVoiceSessionState.value = false
            pendingVoiceAutoResumeAfterReply = false
            endVoiceSessionAfterSpeech = true
            val lang = VanieQueryUnderstanding.detectLanguage(query)
            val closingGreeting = VanieResponseFormatter.sanitizeResponse(
                VanieOfflineChatEngine.generateVoiceClosingGreeting(
                    language = lang,
                    userName = userProfileState.value.name
                )
            ).ifBlank { "Take care. Talk to you again whenever you need me." }

            synchronized(aiChatHistory) {
                aiChatHistory.add(ChatHistoryTurn("user", query))
                aiChatHistory.add(ChatHistoryTurn("assistant", closingGreeting))
                while (aiChatHistory.size > 12) aiChatHistory.removeAt(0)
            }
            chatMessages.add(
                ChatMessage(
                    sender = "vanie",
                    text = closingGreeting,
                    timestamp = currentTimeLabel(),
                    animateTyping = userProfileState.value.typingAnimationEnabled
                )
            )
            VanieChatStorage.saveMessages(this, chatMessages)
            VanieHaptics.performDoubleTick(this)
            if (isTtsReady && (userProfileState.value.ttsEnabled || fromVoice) &&
                VanieTtsUtils.cleanTextForTts(closingGreeting).isNotBlank()
            ) {
                isVanieSpeakingState.value = true
                VanieTtsUtils.speakExpressive(
                    tts = textToSpeech,
                    text = closingGreeting,
                    utteranceId = "VANIE_CHAT_REPLY",
                    speechSpeed = userProfileState.value.speechRate
                )
            } else {
                endVoiceSessionAfterSpeech = false
                VanieVoiceService.isForegroundUiListening = false
            }
            return
        }

        val resumeVoiceForThisTurn = isContinuousVoiceSessionState.value
        pendingVoiceAutoResumeAfterReply = resumeVoiceForThisTurn
        endVoiceSessionAfterSpeech = false
        isThinkingState.value = true

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val pyResult = pythonBridge.processWithPython(query)
                val baseSettings = apiConfig.load()
                val settings = if (userProfileState.value.conciseMode) {
                    val conciseInstruction = "Keep your response concise, direct, and under 3 crisp sentences unless details are explicitly requested."
                    baseSettings.copy(
                        systemPromptExtra = listOf(baseSettings.systemPromptExtra, conciseInstruction)
                            .filter { it.isNotBlank() }
                            .joinToString("\n")
                    )
                } else {
                    baseSettings
                }
                val hasInternet = onlineApiClient.isNetworkAvailable()
                val priorHistory = synchronized(aiChatHistory) { aiChatHistory.toList() }
                val historyCopy = if (replyContext == null) {
                    priorHistory
                } else {
                    priorHistory + ChatHistoryTurn(
                        role = if (replyContext.sender == "user") "user" else "assistant",
                        text = replyContext.text
                    )
                }
                val callPhase = VanieCallReceiver.currentCallPhase
                val callInfoPart = if (callPhase != com.vanie.ai.receiver.CallPhase.IDLE) {
                    "Call ${callPhase.name} (${VanieCallReceiver.lastCallerName ?: "Unknown"})"
                } else {
                    "Call IDLE"
                }
                val unreadCount = VanieNotificationService.getRecentMessagesSnapshot(20).size
                val deviceCtx = "Battery ${deviceController.getBatteryPercentage()}%, " +
                    "Audio ${deviceController.getRingerModeName()}, " +
                    "Brightness ${deviceController.getScreenBrightnessPercent()}%, " +
                    "Volume ${deviceController.getVolumePercent()}%, " +
                    "Torch ${if (deviceController.isTorchEnabled()) "ON" else "OFF"}, " +
                    "$callInfoPart, TrackedMessages $unreadCount, " +
                    "BGVoice ${if (VanieVoiceService.isServiceRunning) "ON" else "OFF"}"

                // 1. Check multi-step compound device command first (instant offline step-by-step control)
                val quickAnalysis = VanieQueryUnderstanding.analyze(
                    rawQuery = query,
                    history = historyCopy,
                    userName = userProfileState.value.name,
                    userCity = userProfileState.value.city,
                    hasPendingDraftOrAlarm = VanieAlarmState.isWaitingForAmPm || telephonyController.hasPendingDraft()
                )
                val compoundSteps = if (!quickAnalysis.isInformationalQuestion) {
                    VanieLiveControlRunner.buildCompoundPlan(query) { seg -> offlineNlpEngine.processMessage(seg) }
                } else null

                if (compoundSteps != null) {
                    val stepReport = systemControlApi.executeStepPlan(compoundSteps)
                    val cleanStepReply = VanieResponseFormatter.sanitizeResponse(stepReport).ifBlank { "Steps completed." }
                    withContext(Dispatchers.Main) {
                        syncAutomationState()
                        synchronized(aiChatHistory) {
                            aiChatHistory.add(ChatHistoryTurn("user", contextualQuery))
                            aiChatHistory.add(ChatHistoryTurn("assistant", cleanStepReply))
                            while (aiChatHistory.size > 12) aiChatHistory.removeAt(0)
                        }
                        isThinkingState.value = false
                        chatMessages.add(
                            ChatMessage(
                                sender = "vanie",
                                text = cleanStepReply,
                                timestamp = currentTimeLabel(),
                                animateTyping = userProfileState.value.typingAnimationEnabled
                            )
                        )
                        VanieChatStorage.saveMessages(this@MainActivity, chatMessages)
                        VanieHaptics.performDoubleTick(this@MainActivity)
                        if (userProfileState.value.isGoogleLinked) scheduleCloudBackupUpload()
                        val compoundSpeech = "Completed ${compoundSteps.size} live steps."
                        val shouldSpeakCompound = isTtsReady &&
                            (userProfileState.value.ttsEnabled || fromVoice) &&
                            VanieTtsUtils.cleanTextForTts(compoundSpeech).isNotBlank()
                        if (shouldSpeakCompound) {
                            isVanieSpeakingState.value = true
                            VanieTtsUtils.speakExpressive(
                                tts = textToSpeech,
                                text = compoundSpeech,
                                utteranceId = "VANIE_CHAT_REPLY",
                                speechSpeed = userProfileState.value.speechRate
                            )
                        } else {
                            scheduleNextVoiceTurnIfSessionActive(delayMs = 450L)
                        }
                    }
                    return@launch
                }

                val hasPending = VanieAlarmState.isWaitingForAmPm || telephonyController.hasPendingDraft()
                val resolution = agentOrchestrator.processQuery(
                    query = contextualQuery,
                    offlineNlp = pyResult,
                    settings = settings,
                    hasInternet = hasInternet,
                    history = historyCopy,
                    deviceContextSummary = deviceCtx,
                    nluActionResolver = { desc -> pythonBridge.inferActionCommand(desc) },
                    hasPendingDraftOrAlarm = hasPending
                )

                var finalResponse = resolution.responseText

                if (resolution.plannedSteps.isNotEmpty()) {
                    val aiSteps = resolution.plannedSteps.map {
                        DeviceControlStep(it.action, it.target, it.message, it.delayAfterMs)
                    }
                    val stepReport = systemControlApi.executeStepPlan(aiSteps)
                    finalResponse = listOf(resolution.responseText, stepReport)
                        .filter { it.isNotBlank() }
                        .joinToString("\n\n")
                } else {
                    val pendingBefore = VaniePendingActionStore.getActive()
                    val actionFeedback = executeAction(
                        resolution.actionCommand,
                        resolution.targetName,
                        resolution.messageBody
                    )
                    if (!actionFeedback.isNullOrBlank()) {
                        finalResponse = actionFeedback
                    }
                    // Yield mic cleanly when a confirmed phone call starts dialing
                    if (resolution.actionCommand == ActionCommand.CONFIRM_PENDING_ACTION &&
                        pendingBefore?.kind == PendingActionKind.CALL
                    ) {
                        isContinuousVoiceSessionState.value = false
                        pendingVoiceAutoResumeAfterReply = false
                    }
                }

                withContext(Dispatchers.Main) {
                    try {
                        syncAutomationState()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    finalResponse = VanieResponseFormatter.sanitizeResponse(finalResponse).ifBlank {
                        "Done."
                    }

                    synchronized(aiChatHistory) {
                        aiChatHistory.add(ChatHistoryTurn("user", contextualQuery))
                        aiChatHistory.add(ChatHistoryTurn("assistant", finalResponse))
                        while (aiChatHistory.size > 12) {
                            aiChatHistory.removeAt(0)
                        }
                    }

                    isThinkingState.value = false
                    chatMessages.add(
                        ChatMessage(
                            sender = "vanie",
                            text = finalResponse,
                            timestamp = currentTimeLabel(),
                            animateTyping = userProfileState.value.typingAnimationEnabled
                        )
                    )
                    VanieChatStorage.saveMessages(this@MainActivity, chatMessages)
                    VanieHaptics.performDoubleTick(this@MainActivity)
                    if (userProfileState.value.isGoogleLinked) {
                        scheduleCloudBackupUpload()
                    }

                    val quietMuteAction = resolution.actionCommand == ActionCommand.MUTE_CALL &&
                        VanieCallReceiver.currentCallPhase == com.vanie.ai.receiver.CallPhase.RINGING
                    val shouldSpeak = isTtsReady &&
                        !quietMuteAction &&
                        (userProfileState.value.ttsEnabled || fromVoice) &&
                        VanieTtsUtils.cleanTextForTts(finalResponse).isNotBlank()
                    if (shouldSpeak) {
                        isVanieSpeakingState.value = true
                        VanieTtsUtils.speakExpressive(
                            tts = textToSpeech,
                            text = finalResponse,
                            utteranceId = "VANIE_CHAT_REPLY",
                            speechSpeed = userProfileState.value.speechRate
                        )
                    } else {
                        scheduleNextVoiceTurnIfSessionActive(delayMs = 450L)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    isThinkingState.value = false
                    chatMessages.add(
                        ChatMessage(
                            sender = "vanie",
                            text = "I processed your command offline.",
                            timestamp = currentTimeLabel(),
                            animateTyping = userProfileState.value.typingAnimationEnabled
                        )
                    )
                    VanieChatStorage.saveMessages(this@MainActivity, chatMessages)
                    scheduleNextVoiceTurnIfSessionActive(delayMs = 500L)
                }
            }
        }
    }

    private fun startNewChatSession() {
        if (isThinkingState.value) return
        VanieChatStorage.startNewSession(this, chatMessages.toList())
        chatMessages.clear()
        aiChatHistory.clear()
        refreshChatSessions()
        textToSpeech?.stop()
        if (userProfileState.value.isGoogleLinked) {
            scheduleCloudBackupUpload()
        }
        Toast.makeText(this, "Started a new chat", Toast.LENGTH_SHORT).show()
    }

    private fun clearCurrentChat() {
        if (isThinkingState.value) return
        chatMessages.clear()
        aiChatHistory.clear()
        VanieChatStorage.clearCurrentSession(this)
        refreshChatSessions()
        textToSpeech?.stop()
        if (userProfileState.value.isGoogleLinked) {
            scheduleCloudBackupUpload()
        }
        Toast.makeText(this, "Current chat cleared", Toast.LENGTH_SHORT).show()
    }

    private fun refreshChatSessions() {
        chatSessionsState.clear()
        chatSessionsState.addAll(VanieChatStorage.loadChatSessions(this))
    }

    private fun openChatSession(sessionId: String) {
        if (isThinkingState.value) {
            Toast.makeText(this, "Wait for the current response to finish", Toast.LENGTH_SHORT).show()
            return
        }
        val restoredMessages = VanieChatStorage.openChatSession(
            context = this,
            sessionId = sessionId,
            currentMessages = chatMessages.toList()
        )
        if (restoredMessages == null) {
            refreshChatSessions()
            Toast.makeText(this, "This chat is no longer available", Toast.LENGTH_SHORT).show()
            return
        }
        chatMessages.clear()
        chatMessages.addAll(restoredMessages)
        synchronized(aiChatHistory) {
            aiChatHistory.clear()
            restoredMessages.takeLast(12).forEach { message ->
                aiChatHistory.add(
                    ChatHistoryTurn(
                        role = if (message.sender == "user") "user" else "assistant",
                        text = messageTextForContext(message)
                    )
                )
            }
        }
        refreshChatSessions()
        textToSpeech?.stop()
    }

    private fun messageTextForContext(message: ChatMessage): String {
        val quotedText = message.replyToText?.takeIf { it.isNotBlank() } ?: return message.text
        val speaker = if (message.replyToSender == "user") "the user" else "VANIE"
        return "Replying to $speaker: \"$quotedText\"\n${message.text}"
    }

    private fun toggleMessageReaction(messageId: String, reaction: String) {
        val index = chatMessages.indexOfFirst { it.id == messageId }
        if (index < 0) return
        val current = chatMessages[index]
        chatMessages[index] = current.copy(
            reaction = reaction.takeUnless { current.reaction == it }
        )
        VanieChatStorage.saveMessages(this, chatMessages)
    }

    private fun exportChatHistory() {
        val status = VanieChatStorage.exportAndShareTranscript(
            context = this,
            profile = userProfileState.value,
            messages = chatMessages.toList()
        )
        Toast.makeText(this, status, Toast.LENGTH_SHORT).show()
    }

    private fun saveUserProfile(name: String, age: Int?, city: String, bio: String, avatarPath: String) {
        val updated = userProfileState.value.copy(
            name = name,
            age = age,
            city = city,
            bio = bio,
            avatarPath = avatarPath
        )
        userProfileState.value = updated
        VanieChatStorage.saveProfile(this, updated)
        selfLearningEngine.updateUserProfile(
            name = if (name == "Friend") "" else name,
            city = city,
            bio = bio,
            age = age,
            email = updated.email.ifBlank { null }
        )
        if (updated.isGoogleLinked) {
            scheduleCloudBackupUpload()
        }
        Toast.makeText(this, "Profile saved", Toast.LENGTH_SHORT).show()
    }

    private fun startGoogleSignIn() {
        if (!onlineApiClient.isNetworkAvailable()) {
            launchDeviceGoogleAccountPicker()
            return
        }
        val savedClientId = googleAuthManager.getCustomOAuthClientId()
        if (googleAuthManager.isPlayServicesAvailable()) {
            googleSyncBusyState.value = true
            googleSyncStatusState.value = "Choose your Google account..."
            try {
                googleSignInLauncher.launch(googleAuthManager.buildNativeSignInIntent())
            } catch (_: Exception) {
                launchDeviceGoogleAccountPicker()
            }
        } else if (savedClientId.isNotBlank()) {
            startGooglePkceSignIn(savedClientId)
        } else {
            launchDeviceGoogleAccountPicker()
        }
    }

    private fun launchDeviceGoogleAccountPicker() {
        try {
            googleSyncBusyState.value = true
            googleSyncStatusState.value = "Select a Google account..."
            googleDeviceAccountLauncher.launch(googleAuthManager.buildDeviceAccountChooserIntent())
        } catch (_: Exception) {
            googleSyncBusyState.value = false
            googleSyncStatusState.value = "No Google account found on device."
        }
    }

    private suspend fun handleGoogleAuthOutcome(
        tokenRes: GoogleAuthResult,
        preferRemoteCloud: Boolean,
        quiet: Boolean
    ) {
        if (tokenRes.ok && tokenRes.accessToken.isNotBlank()) {
            performGoogleFullSync(
                accessToken = tokenRes.accessToken,
                fallbackName = tokenRes.displayName,
                fallbackEmail = tokenRes.email,
                fallbackPhotoUrl = tokenRes.photoUrl,
                preferRemoteCloud = preferRemoteCloud,
                quiet = quiet
            )
        } else if (tokenRes.ok && tokenRes.deviceLinkedOnly && tokenRes.email.isNotBlank()) {
            withContext(Dispatchers.Main) {
                applyDeviceLinkedGoogleProfile(
                    email = tokenRes.email,
                    displayName = tokenRes.displayName,
                    photoUrl = tokenRes.photoUrl,
                    quiet = quiet
                )
            }
        } else if (!quiet && tokenRes.recoverIntent != null) {
            withContext(Dispatchers.Main) {
                googleSyncStatusState.value = "Confirm Google permission..."
                googleRecoverScopeLauncher.launch(tokenRes.recoverIntent)
            }
        } else {
            withContext(Dispatchers.Main) {
                googleSyncBusyState.value = false
                if (!quiet) {
                    googleSyncStatusState.value = tokenRes.error ?: "Could not connect Google account."
                }
            }
        }
    }

    private fun applyDeviceLinkedGoogleProfile(
        email: String,
        displayName: String,
        photoUrl: String,
        quiet: Boolean = false
    ) {
        lifecycleScope.launch(Dispatchers.IO) {
            val cur = userProfileState.value
            val downloadedAvatar = if (photoUrl.isNotBlank() && (cur.avatarPath.isBlank() || !File(cur.avatarPath).exists())) {
                VanieChatStorage.saveProfileAvatarFromUrl(this@MainActivity, photoUrl)
            } else null

            val resolvedName = if (cur.name == "Friend" || cur.name.isBlank()) {
                displayName.ifBlank { VanieGoogleAuthManager.deriveFriendlyNameFromEmail(email) }
            } else {
                cur.name
            }

            val updated = cur.copy(
                name = resolvedName,
                email = email,
                avatarPath = downloadedAvatar ?: cur.avatarPath,
                isGoogleLinked = true,
                lastCloudSyncMs = System.currentTimeMillis()
            )

            withContext(Dispatchers.Main) {
                userProfileState.value = updated
                VanieChatStorage.saveProfile(this@MainActivity, updated)
                selfLearningEngine.updateUserProfile(
                    name = if (updated.name == "Friend") "" else updated.name,
                    city = updated.city,
                    bio = updated.bio,
                    age = updated.age,
                    email = updated.email.ifBlank { null }
                )
                googleSyncBusyState.value = false
                googleSyncStatusState.value = "Cloud backup linked & active"
                if (!quiet) {
                    Toast.makeText(this@MainActivity, "Google account connected", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun startGooglePkceSignIn(clientId: String) {
        val cleanId = clientId.trim()
        if (cleanId.isBlank()) {
            googleSyncStatusState.value = "Enter a valid Google OAuth Client ID first."
            return
        }
        googleAuthManager.setCustomOAuthClientId(cleanId)
        customGoogleClientIdState.value = cleanId
        googleSyncBusyState.value = true
        googleSyncStatusState.value = "Waiting for Google sign-in in browser..."
        lifecycleScope.launch(Dispatchers.IO) {
            val authRes = googleAuthManager.signInWithPkceBrowser(this@MainActivity, cleanId)
            if (authRes.ok && authRes.accessToken.isNotBlank()) {
                performGoogleFullSync(
                    accessToken = authRes.accessToken,
                    fallbackName = authRes.displayName,
                    fallbackEmail = authRes.email,
                    fallbackPhotoUrl = authRes.photoUrl,
                    preferRemoteCloud = true
                )
            } else {
                withContext(Dispatchers.Main) {
                    googleSyncBusyState.value = false
                    googleSyncStatusState.value = authRes.error ?: "Google browser sign-in failed."
                }
            }
        }
    }

    private fun syncGoogleAccountNow(preferRemoteCloud: Boolean, quiet: Boolean) {
        if (!onlineApiClient.isNetworkAvailable()) {
            if (!quiet) googleSyncStatusState.value = "Offline: connect to internet to sync cloud backup."
            return
        }
        if (!quiet) {
            googleSyncBusyState.value = true
            googleSyncStatusState.value = "Syncing Google profile & cloud backup..."
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val tokenRes = googleAuthManager.getValidAccessTokenSilently()
            handleGoogleAuthOutcome(tokenRes, preferRemoteCloud = preferRemoteCloud, quiet = quiet)
        }
    }

    private fun scheduleCloudBackupUpload() {
        cloudBackupJob?.cancel()
        cloudBackupJob = lifecycleScope.launch(Dispatchers.IO) {
            delay(1_200L)
            if (!onlineApiClient.isNetworkAvailable()) return@launch
            val tokenRes = googleAuthManager.getValidAccessTokenSilently()
            if (!tokenRes.ok || tokenRes.accessToken.isBlank()) return@launch

            val snapshotProfile = userProfileState.value
            val snapshotMessages = withContext(Dispatchers.Main) { chatMessages.toList() }
            val existingFileId = snapshotProfile.cloudFileId.ifBlank {
                cloudSyncClient.findCloudBackupFileId(tokenRes.accessToken)
            }
            val nowMs = System.currentTimeMillis()
            val payload = CloudSyncPayload(
                schemaVersion = 1,
                updatedAtMs = nowMs,
                googleEmail = snapshotProfile.email,
                profile = CloudProfileData(
                    name = snapshotProfile.name,
                    age = snapshotProfile.age,
                    city = snapshotProfile.city,
                    bio = snapshotProfile.bio,
                    ttsEnabled = snapshotProfile.ttsEnabled,
                    speechRate = snapshotProfile.speechRate,
                    typingAnimationEnabled = snapshotProfile.typingAnimationEnabled,
                    conciseMode = snapshotProfile.conciseMode,
                    autoListenAfterReply = snapshotProfile.autoListenAfterReply
                ),
                messages = snapshotMessages
            )
            val uploadRes = cloudSyncClient.uploadCloudBackup(
                accessToken = tokenRes.accessToken,
                existingFileId = existingFileId,
                payload = payload
            )
            if (uploadRes.ok) {
                withContext(Dispatchers.Main) {
                    val syncedProfile = userProfileState.value.copy(
                        cloudFileId = uploadRes.fileId.ifBlank { userProfileState.value.cloudFileId },
                        lastCloudSyncMs = uploadRes.updatedAtMs
                    )
                    userProfileState.value = syncedProfile
                    VanieChatStorage.saveProfile(this@MainActivity, syncedProfile)
                }
            }
        }
    }

    private suspend fun performGoogleFullSync(
        accessToken: String,
        fallbackName: String = "",
        fallbackEmail: String = "",
        fallbackPhotoUrl: String = "",
        preferRemoteCloud: Boolean = true,
        quiet: Boolean = false
    ) {
        val people = cloudSyncClient.fetchGooglePeopleProfile(accessToken)
        val resolvedEmail = people.email.ifBlank { fallbackEmail }.ifBlank { userProfileState.value.email }
        val resolvedGoogleName = people.displayName.ifBlank { fallbackName }
        val resolvedPhotoUrl = people.photoUrl.ifBlank { fallbackPhotoUrl }

        // Download & persist Google avatar if local avatar isn't set or during fresh login
        val curAvatar = userProfileState.value.avatarPath
        val downloadedAvatarPath = if (resolvedPhotoUrl.isNotBlank() &&
            (preferRemoteCloud || curAvatar.isBlank() || !File(curAvatar).exists())
        ) {
            VanieChatStorage.saveProfileAvatarFromUrl(this@MainActivity, resolvedPhotoUrl)
        } else null

        val remoteFileId = cloudSyncClient.findCloudBackupFileId(accessToken)
            ?: userProfileState.value.cloudFileId.takeIf { it.isNotBlank() }
        val cloudBackup = remoteFileId?.let { cloudSyncClient.downloadCloudBackup(accessToken, it) }

        val currentSnapshot = withContext(Dispatchers.Main) {
            Triple(userProfileState.value, chatMessages.toList(), System.currentTimeMillis())
        }
        val curProf = currentSnapshot.first
        val localMsgs = currentSnapshot.second
        val cloudProf = cloudBackup?.profile

        val mergedMessages = if (cloudBackup != null && preferRemoteCloud) {
            VanieGoogleCloudSyncClient.mergeMessagesForRestore(localMsgs, cloudBackup.messages)
        } else {
            localMsgs
        }

        val resolvedName = listOf(
            resolvedGoogleName,
            if (curProf.name == "Friend") "" else curProf.name,
            cloudProf?.name?.takeIf { it != "Friend" }.orEmpty()
        ).firstOrNull { it.isNotBlank() } ?: "Friend"

        val resolvedAge = people.age ?: curProf.age ?: cloudProf?.age
        val resolvedLocation = listOf(
            people.mainLocation,
            curProf.city,
            cloudProf?.city.orEmpty()
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val resolvedBio = curProf.bio.ifBlank { cloudProf?.bio.orEmpty() }
        val resolvedAvatar = downloadedAvatarPath ?: curProf.avatarPath
        val nowMs = System.currentTimeMillis()

        val updatedProfile = curProf.copy(
            name = resolvedName,
            age = resolvedAge,
            city = resolvedLocation,
            bio = resolvedBio,
            avatarPath = resolvedAvatar,
            email = resolvedEmail,
            googleSub = people.googleSub.ifBlank { curProf.googleSub },
            isGoogleLinked = true,
            cloudFileId = remoteFileId.orEmpty(),
            ttsEnabled = cloudProf?.ttsEnabled ?: curProf.ttsEnabled,
            speechRate = cloudProf?.speechRate ?: curProf.speechRate,
            typingAnimationEnabled = cloudProf?.typingAnimationEnabled ?: curProf.typingAnimationEnabled,
            conciseMode = cloudProf?.conciseMode ?: curProf.conciseMode,
            autoListenAfterReply = cloudProf?.autoListenAfterReply ?: curProf.autoListenAfterReply
        )

        val uploadPayload = CloudSyncPayload(
            schemaVersion = 1,
            updatedAtMs = nowMs,
            googleEmail = resolvedEmail,
            profile = CloudProfileData(
                name = updatedProfile.name,
                age = updatedProfile.age,
                city = updatedProfile.city,
                bio = updatedProfile.bio,
                ttsEnabled = updatedProfile.ttsEnabled,
                speechRate = updatedProfile.speechRate,
                typingAnimationEnabled = updatedProfile.typingAnimationEnabled,
                conciseMode = updatedProfile.conciseMode,
                autoListenAfterReply = updatedProfile.autoListenAfterReply
            ),
            messages = mergedMessages
        )
        val uploadRes = cloudSyncClient.uploadCloudBackup(
            accessToken = accessToken,
            existingFileId = remoteFileId,
            payload = uploadPayload
        )

        val finalProfile = updatedProfile.copy(
            cloudFileId = uploadRes.fileId.ifBlank { updatedProfile.cloudFileId },
            lastCloudSyncMs = if (uploadRes.ok) nowMs else curProf.lastCloudSyncMs
        )

        withContext(Dispatchers.Main) {
            userProfileState.value = finalProfile
            VanieChatStorage.saveProfile(this@MainActivity, finalProfile)
            selfLearningEngine.updateUserProfile(
                name = if (finalProfile.name == "Friend") "" else finalProfile.name,
                city = finalProfile.city,
                bio = finalProfile.bio,
                age = finalProfile.age,
                email = finalProfile.email.ifBlank { null }
            )
            if (mergedMessages != localMsgs) {
                chatMessages.clear()
                chatMessages.addAll(mergedMessages)
                VanieChatStorage.saveMessages(this@MainActivity, chatMessages)
                synchronized(aiChatHistory) {
                    aiChatHistory.clear()
                    mergedMessages.takeLast(12).forEach { msg ->
                        aiChatHistory.add(
                            ChatHistoryTurn(
                                role = if (msg.sender == "user") "user" else "assistant",
                                text = msg.text
                            )
                        )
                    }
                }
            }
            googleSyncBusyState.value = false
            googleSyncStatusState.value = if (uploadRes.ok) {
                val restoredCount = cloudBackup?.messages?.size ?: 0
                if (restoredCount > 0 && preferRemoteCloud) {
                    "Synced with Google & restored $restoredCount cloud message(s)."
                } else {
                    "Google profile & cloud backup synced."
                }
            } else {
                uploadRes.error ?: "Google profile linked (Drive sync skipped)."
            }
            if (!quiet && uploadRes.ok) {
                Toast.makeText(this@MainActivity, "Google profile & chat synced", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun signOutGoogleAccount() {
        googleAuthManager.signOutAll {
            mainHandler.post {
                pendingNativeAccount = null
                pendingDeviceAccountEmail = null
                val cleared = userProfileState.value.copy(
                    isGoogleLinked = false,
                    cloudFileId = "",
                    email = "",
                    googleSub = ""
                )
                userProfileState.value = cleared
                VanieChatStorage.saveProfile(this, cleared)
                googleSyncStatusState.value = "Signed out of Google. Local chat kept."
                Toast.makeText(this, "Signed out of Google", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private inline fun updateProfilePreference(transform: (VanieUserProfile) -> VanieUserProfile) {
        val updated = transform(userProfileState.value)
        userProfileState.value = updated
        VanieChatStorage.saveProfile(this, updated)
        if (updated.isGoogleLinked) {
            scheduleCloudBackupUpload()
        }
    }

    private fun updateTtsEnabled(enabled: Boolean) {
        updateProfilePreference { it.copy(ttsEnabled = enabled) }
        if (!enabled) {
            textToSpeech?.stop()
        }
    }

    private fun updateSpeechRate(rate: Float) {
        updateProfilePreference { it.copy(speechRate = rate.coerceIn(0.75f, 1.35f)) }
    }

    private fun updateTypingAnimEnabled(enabled: Boolean) {
        updateProfilePreference { it.copy(typingAnimationEnabled = enabled) }
    }

    private fun updateConciseMode(enabled: Boolean) {
        updateProfilePreference { it.copy(conciseMode = enabled) }
    }

    private fun updateAutoListenAfterReply(enabled: Boolean) {
        updateProfilePreference { it.copy(autoListenAfterReply = enabled) }
        if (!enabled) {
            stopContinuousVoiceSession()
        }
    }

    private fun updateFloatingBubbleEnabled(enabled: Boolean) {
        updateProfilePreference { it.copy(floatingBubbleEnabled = enabled) }
        if (!enabled) {
            VanieFloatingBubbleService.hideBubble(this)
        }
    }

    private fun saveApiSettings(snapshot: ApiSettingsSnapshot) {
        apiConfig.save(snapshot)
        apiSettingsState.value = apiConfig.load()
        apiTestStatusState.value = "Settings saved locally"
        Toast.makeText(this, "AI settings saved", Toast.LENGTH_SHORT).show()
    }

    private fun testApiSettings(snapshot: ApiSettingsSnapshot) {
        apiTestStatusState.value = "Testing connection..."
        lifecycleScope.launch(Dispatchers.IO) {
            val res = onlineApiClient.testApiConnection(snapshot)
            withContext(Dispatchers.Main) {
                apiTestStatusState.value = (if (res.ok) "Connected: " else "Error: ") + res.message
            }
        }
    }

    private fun updateAutomationSettings(snapshot: AutomationSettingsSnapshot) {
        val prev = automationConfig.load()
        automationConfig.save(snapshot)
        syncAutomationState()
        if (snapshot.bgVoiceControlEnabled && !prev.bgVoiceControlEnabled) {
            requestBgControlPermissionsAndStart()
        } else if (!snapshot.bgVoiceControlEnabled && prev.bgVoiceControlEnabled) {
            VanieVoiceService.setVoiceEnabled(this, false)
        }
        Toast.makeText(this, "Automation settings updated", Toast.LENGTH_SHORT).show()
    }

    private fun requestBgControlPermissionsAndStart() {
        val required = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            required.add(Manifest.permission.ANSWER_PHONE_CALLS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            required.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = required.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            VanieVoiceService.setVoiceEnabled(this, true)
        } else {
            bgControlPermissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun syncAutomationState() {
        val latest = automationConfig.load()
        automationSettingsState.value = latest
        if (latest.localControlApiEnabled && !localControlServer.isRunning()) {
            localControlServer.start(latest.localControlPort)
        } else if (!latest.localControlApiEnabled && localControlServer.isRunning()) {
            localControlServer.stop()
        }
        if (latest.bgVoiceControlEnabled &&
            !VanieVoiceService.isServiceRunning &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            VanieVoiceService.setVoiceEnabled(this, true)
        }
    }

    private fun toggleVoiceInput() {
        if (isContinuousVoiceSessionState.value || isVoiceListeningState.value) {
            stopContinuousVoiceSession()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            isContinuousVoiceSessionState.value = userProfileState.value.autoListenAfterReply
            voiceHardErrorCount = 0
            if (userProfileState.value.floatingBubbleEnabled &&
                !VanieFloatingBubbleService.canDrawOverlay(this) &&
                !promptedOverlayThisLaunch
            ) {
                promptedOverlayThisLaunch = true
                Toast.makeText(
                    this,
                    "Tip: Enable Display over other apps in Menu for Floating Bubble mode",
                    Toast.LENGTH_SHORT
                ).show()
            }
            startVoiceListening()
        }
    }

    private fun releaseForegroundVoiceEngine() {
        mainHandler.removeCallbacks(restartVoiceRunnable)
        accumulatedPauseDraft = ""
        lastPartialUpdateAtMs = 0L
        isContinuousVoiceSessionState.value = false
        pendingVoiceAutoResumeAfterReply = false
        endVoiceSessionAfterSpeech = false
        voiceRmsLevelState.value = 0f
        isVoiceListeningState.value = false
        voicePartialTextState.value = ""
        VanieVoiceService.isForegroundUiListening = false
        stopVanieSpeaking()
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (_: Exception) {
        }
    }

    private fun stopContinuousVoiceSession() {
        val buffered = accumulatedPauseDraft
        releaseForegroundVoiceEngine()
        if (buffered.isNotBlank()) {
            val formatted = VanieVoiceTranscriptProcessor.finalizeSpokenSentence(buffered)
            if (formatted.isNotBlank() && !VanieVoiceTranscriptProcessor.isVoiceExitCommand(formatted)) {
                handleUserMessage(formatted, fromVoice = false)
            }
        }
    }

    private fun scheduleNextVoiceTurnIfSessionActive(delayMs: Long = 380L) {
        mainHandler.removeCallbacks(restartVoiceRunnable)
        if (!isContinuousVoiceSessionState.value && !pendingVoiceAutoResumeAfterReply) {
            VanieVoiceService.isForegroundUiListening = false
            return
        }
        pendingVoiceAutoResumeAfterReply = false
        if (isContinuousVoiceSessionState.value &&
            !isDestroyed &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            mainHandler.postDelayed(restartVoiceRunnable, delayMs.coerceAtLeast(220L))
        } else {
            VanieVoiceService.isForegroundUiListening = false
        }
    }

    private fun stopVanieSpeaking() {
        isVanieSpeakingState.value = false
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
        }
    }

    private fun startVoiceListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            isContinuousVoiceSessionState.value = false
            VanieVoiceService.isForegroundUiListening = false
            Toast.makeText(this, "Speech recognition unavailable on this device", Toast.LENGTH_SHORT).show()
            return
        }
        if (isVoiceListeningState.value) return
        try {
            mainHandler.removeCallbacks(restartVoiceRunnable)
            stopVanieSpeaking()
            lastPartialUpdateAtMs = 0L
            accumulatedPauseDraft = ""
            voiceRmsLevelState.value = 0.08f
            VanieVoiceService.isForegroundUiListening = true
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        voiceHardErrorCount = 0
                        isVoiceListeningState.value = true
                        voicePartialTextState.value = ""
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {
                        val (targetNorm, _) = VanieVoiceTranscriptProcessor.normalizeRmsDb(rmsdB)
                        voiceRmsLevelState.value = VanieVoiceTranscriptProcessor.smoothLevel(
                            voiceRmsLevelState.value,
                            targetNorm
                        )
                    }
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        val buffered = accumulatedPauseDraft
                        accumulatedPauseDraft = ""
                        lastPartialUpdateAtMs = 0L
                        voiceRmsLevelState.value = 0f
                        isVoiceListeningState.value = false
                        voicePartialTextState.value = ""
                        try {
                            speechRecognizer?.destroy()
                            speechRecognizer = null
                        } catch (_: Exception) {
                        }

                        if (buffered.isNotBlank() &&
                            (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
                        ) {
                            val recovered = VanieVoiceTranscriptProcessor.finalizeSpokenSentence(buffered)
                            if (recovered.isNotBlank()) {
                                handleUserMessage(recovered, fromVoice = true)
                                return
                            }
                        }

                        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                            isContinuousVoiceSessionState.value = false
                            VanieVoiceService.isForegroundUiListening = false
                            Toast.makeText(this@MainActivity, "Microphone permission required", Toast.LENGTH_SHORT).show()
                            return
                        }

                        if (isContinuousVoiceSessionState.value) {
                            val isIdleTimeout = error == SpeechRecognizer.ERROR_NO_MATCH ||
                                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                            if (isIdleTimeout) {
                                mainHandler.postDelayed(restartVoiceRunnable, 420L)
                            } else {
                                voiceHardErrorCount++
                                if (voiceHardErrorCount <= 6) {
                                    mainHandler.postDelayed(restartVoiceRunnable, 850L)
                                } else {
                                    isContinuousVoiceSessionState.value = false
                                    VanieVoiceService.isForegroundUiListening = false
                                    Toast.makeText(this@MainActivity, "Voice paused due to recognizer error ($error)", Toast.LENGTH_SHORT).show()
                                }
                            }
                            return
                        }

                        VanieVoiceService.isForegroundUiListening = false
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that, try again"
                            else -> "Voice input error ($error)"
                        }
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    }

                    override fun onResults(results: Bundle?) {
                        val rawSpoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        val gapMs = if (lastPartialUpdateAtMs == 0L) 0L else (System.currentTimeMillis() - lastPartialUpdateAtMs)
                        val merged = VanieVoiceTranscriptProcessor.mergePauseAwarePartial(
                            accumulated = accumulatedPauseDraft,
                            nextPartial = rawSpoken,
                            pauseGapMs = gapMs
                        )
                        val finalSentence = VanieVoiceTranscriptProcessor.finalizeSpokenSentence(
                            merged.ifBlank { rawSpoken }
                        )
                        accumulatedPauseDraft = ""
                        lastPartialUpdateAtMs = 0L
                        voiceRmsLevelState.value = 0f
                        isVoiceListeningState.value = false
                        voicePartialTextState.value = ""
                        if (!isContinuousVoiceSessionState.value) {
                            VanieVoiceService.isForegroundUiListening = false
                        }
                        if (finalSentence.isNotBlank()) {
                            handleUserMessage(finalSentence, fromVoice = true)
                        } else if (isContinuousVoiceSessionState.value) {
                            mainHandler.postDelayed(restartVoiceRunnable, 320L)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!partial.isNullOrBlank()) {
                            val now = System.currentTimeMillis()
                            val gapMs = if (lastPartialUpdateAtMs == 0L) 0L else (now - lastPartialUpdateAtMs).coerceAtLeast(0L)
                            lastPartialUpdateAtMs = now
                            accumulatedPauseDraft = VanieVoiceTranscriptProcessor.mergePauseAwarePartial(
                                accumulated = accumulatedPauseDraft,
                                nextPartial = partial,
                                pauseGapMs = gapMs
                            )
                            voicePartialTextState.value = accumulatedPauseDraft
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2100L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1300L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
            }
            isVoiceListeningState.value = true
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            accumulatedPauseDraft = ""
            lastPartialUpdateAtMs = 0L
            voiceRmsLevelState.value = 0f
            isVoiceListeningState.value = false
            if (!isContinuousVoiceSessionState.value) {
                VanieVoiceService.isForegroundUiListening = false
                Toast.makeText(this, "Could not start voice input: ${e.message}", Toast.LENGTH_SHORT).show()
            } else {
                mainHandler.postDelayed(restartVoiceRunnable, 800L)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(VanieAppUpdater.EXTRA_OPEN_UPDATE_DIALOG, false)) {
            openUpdateTriggerState.value += 1
        }
    }

    override fun onStart() {
        super.onStart()
        val bubbleWasVoice = VanieFloatingBubbleService.wasVoiceSessionActive()
        if (VanieFloatingBubbleService.isBubbleRunning) {
            VanieFloatingBubbleService.hideBubble(this)
        }
        if ((resumeVoiceOnForegroundReturn || bubbleWasVoice) &&
            userProfileState.value.autoListenAfterReply &&
            !isDestroyed &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            resumeVoiceOnForegroundReturn = false
            isContinuousVoiceSessionState.value = true
            mainHandler.postDelayed({
                if (!isDestroyed && !isVoiceListeningState.value && !isThinkingState.value && !isVanieSpeakingState.value) {
                    startVoiceListening()
                }
            }, 260L)
        } else {
            resumeVoiceOnForegroundReturn = false
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isFinishing) {
            val liveWasActive = isContinuousVoiceSessionState.value ||
                isVoiceListeningState.value ||
                pendingVoiceAutoResumeAfterReply
            if (liveWasActive) {
                resumeVoiceOnForegroundReturn = true
                releaseForegroundVoiceEngine()
                if (userProfileState.value.floatingBubbleEnabled &&
                    VanieFloatingBubbleService.canDrawOverlay(this) &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                ) {
                    VanieFloatingBubbleService.showBubble(this, autoStartVoice = true)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appUpdater.onHostResume()
        mainHandler.postDelayed({
            accessibilityControlConnectedState.value = VanieAccessibilityService.isConnected()
        }, 300L)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = textToSpeech?.setLanguage(Locale.US)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.setLanguage(Locale.getDefault())
            }
            textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    if (utteranceId != null && utteranceId.startsWith("VANIE_CHAT_REPLY")) {
                        mainHandler.post {
                            isVanieSpeakingState.value = true
                            voiceRmsLevelState.value = if (utteranceId.endsWith("_pause")) 0.22f else 0.58f
                        }
                    }
                }

                override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                    if (utteranceId != null && utteranceId.startsWith("VANIE_CHAT_REPLY")) {
                        val wordLenBoost = ((end - start).coerceIn(1, 10) / 10f) * 0.42f
                        val cadenceWave = kotlin.math.abs(kotlin.math.sin((start + frame) * 0.65)).toFloat() * 0.46f
                        val target = (0.34f + wordLenBoost + cadenceWave).coerceIn(0.32f, 0.98f)
                        mainHandler.post {
                            voiceRmsLevelState.value = VanieVoiceTranscriptProcessor.smoothLevel(
                                voiceRmsLevelState.value,
                                target
                            )
                        }
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        isVanieSpeakingState.value = textToSpeech?.isSpeaking == true
                        if (utteranceId != null && utteranceId.startsWith("VANIE_CHAT_REPLY")) {
                            handlePostReplyVoiceTransition()
                        }
                    }
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post {
                        isVanieSpeakingState.value = textToSpeech?.isSpeaking == true
                        if (utteranceId != null && utteranceId.startsWith("VANIE_CHAT_REPLY")) {
                            handlePostReplyVoiceTransition()
                        }
                    }
                }
                override fun onDone(utteranceId: String?) {
                    if (utteranceId != null && utteranceId.startsWith("VANIE_CHAT_REPLY")) {
                        mainHandler.postDelayed({
                            handlePostReplyVoiceTransition()
                        }, 340L)
                    }
                }
            })
            isTtsReady = true
        }
    }

    private fun handlePostReplyVoiceTransition() {
        val ttsBusy = textToSpeech?.isSpeaking == true
        if (ttsBusy) return
        isVanieSpeakingState.value = false
        voiceRmsLevelState.value = 0f
        if (endVoiceSessionAfterSpeech) {
            endVoiceSessionAfterSpeech = false
            pendingVoiceAutoResumeAfterReply = false
            isContinuousVoiceSessionState.value = false
            VanieVoiceService.isForegroundUiListening = false
            return
        }
        if ((isContinuousVoiceSessionState.value || pendingVoiceAutoResumeAfterReply) &&
            userProfileState.value.autoListenAfterReply &&
            !isVoiceListeningState.value &&
            !isThinkingState.value &&
            !isDestroyed &&
            ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            pendingVoiceAutoResumeAfterReply = false
            startVoiceListening()
        } else if (!isContinuousVoiceSessionState.value) {
            VanieVoiceService.isForegroundUiListening = false
        }
    }

    override fun onDestroy() {
        VanieVoiceService.isForegroundUiListening = false
        isVanieSpeakingState.value = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            appUpdater.dispose()
        } catch (_: Exception) {
        }
        try {
            localControlServer.stop()
        } catch (_: Exception) {
        }
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        try {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun enableHighRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    display
                } else {
                    @Suppress("DEPRECATION")
                    windowManager.defaultDisplay
                }
                if (display != null) {
                    var maxMode = display.mode
                    var maxRate = maxMode.refreshRate
                    for (mode in display.supportedModes) {
                        if (mode.refreshRate > maxRate) {
                            maxRate = mode.refreshRate
                            maxMode = mode
                        }
                    }
                    val params = window.attributes
                    params.preferredDisplayModeId = maxMode.modeId
                    window.attributes = params
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun executeAction(
        action: ActionCommand,
        targetName: String?,
        messageBody: String?
    ): String? {
        return try {
            when (action) {
                ActionCommand.CHECK_APP_UPDATE -> {
                    mainHandler.post { openUpdateTriggerState.value += 1 }
                    appUpdater.checkForUpdate(
                        autoDownloadIfAvailable = false,
                        respectWifiAutoSetting = true
                    )
                    "Opening VANIE Update panel and checking for the latest update..."
                }
                ActionCommand.INSTALL_APP_UPDATE -> {
                    mainHandler.post { openUpdateTriggerState.value += 1 }
                    val curState = appUpdater.getCurrentUiState()
                    if (curState.readyToInstall) {
                        appUpdater.installDownloadedUpdate()
                        "Opening Android installer to replace VANIE with the downloaded update..."
                    } else {
                        appUpdater.startUpdate(forceDownload = false, autoInstallAfterDownload = true)
                        "Downloading the latest VANIE update. Android will ask you to confirm installation."
                    }
                }
                ActionCommand.FLOATING_BUBBLE_ON -> {
                    mainHandler.post { updateProfilePreference { it.copy(floatingBubbleEnabled = true) } }
                    systemControlApi.executeAction(action, targetName, messageBody)
                }
                ActionCommand.FLOATING_BUBBLE_OFF -> {
                    mainHandler.post { updateProfilePreference { it.copy(floatingBubbleEnabled = false) } }
                    systemControlApi.executeAction(action, targetName, messageBody)
                }
                else -> systemControlApi.executeAction(action, targetName, messageBody)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
