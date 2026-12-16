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
import com.vanie.ai.brain.VanieAgentOrchestrator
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
import com.vanie.ai.service.VanieVoiceService
import com.vanie.ai.telephony.VanieTelephonyController
import com.vanie.ai.ui.screens.ChatMessage
import com.vanie.ai.ui.screens.ChatScreen
import com.vanie.ai.ui.theme.VANIETheme
import com.vanie.ai.update.VanieAppUpdater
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
    private val isThinkingState = mutableStateOf(false)
    private val isVoiceListeningState = mutableStateOf(false)
    private val voicePartialTextState = mutableStateOf("")
    private val voiceRmsLevelState = mutableStateOf(0f)
    private val voiceRmsDbState = mutableStateOf(0)
    private val isVanieSpeakingState = mutableStateOf(false)
    private var lastPartialUpdateAtMs = 0L
    private var accumulatedPauseDraft = ""
    private val userProfileState = mutableStateOf(VanieUserProfile())
    private val apiSettingsState = mutableStateOf(ApiSettingsSnapshot())
    private val automationSettingsState = mutableStateOf(AutomationSettingsSnapshot())
    private val updateUiState = mutableStateOf(VanieAppUpdater.UpdateUiState())
    private val openUpdateTriggerState = mutableStateOf(0)
    private val googleSyncBusyState = mutableStateOf(false)
    private val googleSyncStatusState = mutableStateOf<String?>(null)
    private val customGoogleClientIdState = mutableStateOf("")
    private val apiTestStatusState = mutableStateOf<String?>(null)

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
                    isThinking = isThinkingState.value,
                    isVoiceListening = isVoiceListeningState.value,
                    voicePartialText = voicePartialTextState.value,
                    voiceRmsLevel = voiceRmsLevelState.value,
                    voiceRmsDb = voiceRmsDbState.value,
                    isVanieSpeaking = isVanieSpeakingState.value,
                    userProfile = userProfileState.value,
                    apiSettings = apiSettingsState.value,
                    automationSettings = automationSettingsState.value,
                    updateState = updateUiState.value,
                    openUpdateTrigger = openUpdateTriggerState.value,
                    googleSyncBusy = googleSyncBusyState.value,
                    googleSyncStatus = googleSyncStatusState.value,
                    customGoogleClientId = customGoogleClientIdState.value,
                    apiTestStatus = apiTestStatusState.value,
                    onSendMessage = { query -> handleUserMessage(query) },
                    onMicClick = { toggleVoiceInput() },
                    onStopSpeaking = { stopVanieSpeaking() },
                    onNewChat = { startNewChatSession() },
                    onClearChat = { clearChatHistory() },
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
                    onSaveApiConfig = { snapshot -> saveApiSettings(snapshot) },
                    onTestApiConnection = { snapshot -> testApiSettings(snapshot) },
                    onUpdateAutomation = { snapshot -> updateAutomationSettings(snapshot) },
                    onOpenSpecialPermission = { perm -> deviceController.openSpecialPermissionSetting(perm) },
                    onRequestSystemReport = { handleUserMessage("system report") },
                    onCheckUpdate = { appUpdater.checkForUpdate(autoDownloadIfAvailable = false) },
                    onDownloadAndInstallUpdate = { force ->
                        appUpdater.startUpdate(forceDownload = force, autoInstallAfterDownload = true)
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
        aiChatHistory.clear()
        for (msg in savedMessages.takeLast(12)) {
            aiChatHistory.add(
                ChatHistoryTurn(
                    role = if (msg.sender == "user") "user" else "assistant",
                    text = msg.text
                )
            )
        }
    }

    private fun currentTimeLabel(): String {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    private fun handleUserMessage(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty() || isThinkingState.value) return

        chatMessages.add(
            ChatMessage(
                sender = "user",
                text = query,
                timestamp = currentTimeLabel()
            )
        )
        VanieChatStorage.saveMessages(this, chatMessages)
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
                val historyCopy = synchronized(aiChatHistory) { aiChatHistory.toList() }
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
                    userCity = userProfileState.value.city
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
                            aiChatHistory.add(ChatHistoryTurn("user", query))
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
                        if (userProfileState.value.ttsEnabled && isTtsReady) {
                            VanieTtsUtils.speakExpressive(
                                tts = textToSpeech,
                                text = "Completed ${compoundSteps.size} live steps.",
                                utteranceId = "VANIE_CHAT_REPLY",
                                speechSpeed = userProfileState.value.speechRate
                            )
                        }
                    }
                    return@launch
                }

                val hasPending = VanieAlarmState.isWaitingForAmPm || telephonyController.hasPendingDraft()
                val resolution = agentOrchestrator.processQuery(
                    query = query,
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
                }

                withContext(Dispatchers.Main) {
                    try {
                        if (resolution.plannedSteps.isEmpty()) {
                            val actionFeedback = executeAction(
                                resolution.actionCommand,
                                resolution.targetName,
                                resolution.messageBody
                            )
                            if (!actionFeedback.isNullOrBlank()) {
                                finalResponse = actionFeedback
                            }
                        }
                        syncAutomationState()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    finalResponse = VanieResponseFormatter.sanitizeResponse(finalResponse).ifBlank {
                        "Done."
                    }

                    synchronized(aiChatHistory) {
                        aiChatHistory.add(ChatHistoryTurn("user", query))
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
                    if (userProfileState.value.ttsEnabled && isTtsReady && !quietMuteAction) {
                        VanieTtsUtils.speakExpressive(
                            tts = textToSpeech,
                            text = finalResponse,
                            utteranceId = "VANIE_CHAT_REPLY",
                            speechSpeed = userProfileState.value.speechRate
                        )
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
                }
            }
        }
    }

    private fun startNewChatSession() {
        chatMessages.clear()
        aiChatHistory.clear()
        VanieChatStorage.clearMessages(this)
        textToSpeech?.stop()
        if (userProfileState.value.isGoogleLinked) {
            scheduleCloudBackupUpload()
        }
        Toast.makeText(this, "Started a new chat", Toast.LENGTH_SHORT).show()
    }

    private fun clearChatHistory() {
        chatMessages.clear()
        aiChatHistory.clear()
        VanieChatStorage.clearMessages(this)
        textToSpeech?.stop()
        if (userProfileState.value.isGoogleLinked) {
            scheduleCloudBackupUpload()
        }
        Toast.makeText(this, "Chat history cleared", Toast.LENGTH_SHORT).show()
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
        if (isVoiceListeningState.value) {
            stopVoiceListening()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            startVoiceListening()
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
            Toast.makeText(this, "Speech recognition unavailable on this device", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            stopVanieSpeaking()
            lastPartialUpdateAtMs = 0L
            accumulatedPauseDraft = ""
            voiceRmsLevelState.value = 0.08f
            voiceRmsDbState.value = 0
            VanieVoiceService.isForegroundUiListening = true
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isVoiceListeningState.value = true
                        voicePartialTextState.value = ""
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {
                        val (targetNorm, db) = VanieVoiceTranscriptProcessor.normalizeRmsDb(rmsdB)
                        voiceRmsLevelState.value = VanieVoiceTranscriptProcessor.smoothLevel(
                            voiceRmsLevelState.value,
                            targetNorm
                        )
                        voiceRmsDbState.value = db
                    }
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        val buffered = accumulatedPauseDraft
                        accumulatedPauseDraft = ""
                        lastPartialUpdateAtMs = 0L
                        voiceRmsLevelState.value = 0f
                        voiceRmsDbState.value = 0
                        VanieVoiceService.isForegroundUiListening = false
                        isVoiceListeningState.value = false
                        voicePartialTextState.value = ""
                        if (buffered.isNotBlank() &&
                            (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
                        ) {
                            val recovered = VanieVoiceTranscriptProcessor.finalizeSpokenSentence(buffered)
                            if (recovered.isNotBlank()) {
                                handleUserMessage(recovered)
                                return
                            }
                        }
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that, try again"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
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
                        voiceRmsDbState.value = 0
                        VanieVoiceService.isForegroundUiListening = false
                        isVoiceListeningState.value = false
                        voicePartialTextState.value = ""
                        if (finalSentence.isNotBlank()) {
                            handleUserMessage(finalSentence)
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
            voiceRmsDbState.value = 0
            VanieVoiceService.isForegroundUiListening = false
            isVoiceListeningState.value = false
            Toast.makeText(this, "Could not start voice input: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopVoiceListening() {
        val buffered = accumulatedPauseDraft
        accumulatedPauseDraft = ""
        lastPartialUpdateAtMs = 0L
        voiceRmsLevelState.value = 0f
        voiceRmsDbState.value = 0
        VanieVoiceService.isForegroundUiListening = false
        isVoiceListeningState.value = false
        voicePartialTextState.value = ""
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
        if (buffered.isNotBlank()) {
            val formatted = VanieVoiceTranscriptProcessor.finalizeSpokenSentence(buffered)
            if (formatted.isNotBlank()) {
                handleUserMessage(formatted)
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

    override fun onResume() {
        super.onResume()
        appUpdater.onHostResume()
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
                        mainHandler.post { isVanieSpeakingState.value = true }
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post { isVanieSpeakingState.value = textToSpeech?.isSpeaking == true }
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post { isVanieSpeakingState.value = textToSpeech?.isSpeaking == true }
                }
                override fun onDone(utteranceId: String?) {
                    if (utteranceId != null && utteranceId.startsWith("VANIE_CHAT_REPLY")) {
                        mainHandler.postDelayed({
                            val ttsBusy = textToSpeech?.isSpeaking == true
                            if (!ttsBusy) {
                                isVanieSpeakingState.value = false
                            }
                            if (!ttsBusy &&
                                userProfileState.value.autoListenAfterReply &&
                                !isVoiceListeningState.value &&
                                !isDestroyed &&
                                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            ) {
                                startVoiceListening()
                            }
                        }, 320L)
                    }
                }
            })
            isTtsReady = true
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
                    openUpdateTriggerState.value += 1
                    appUpdater.checkForUpdate(autoDownloadIfAvailable = false)
                    "Opening VANIE Update panel and checking GitHub for the latest APK..."
                }
                ActionCommand.INSTALL_APP_UPDATE -> {
                    openUpdateTriggerState.value += 1
                    val curState = appUpdater.getCurrentUiState()
                    if (curState.readyToInstall) {
                        appUpdater.installDownloadedUpdate()
                        "Opening Android installer to replace VANIE with the downloaded update..."
                    } else {
                        appUpdater.startUpdate(forceDownload = false, autoInstallAfterDownload = true)
                        "Checking GitHub and downloading the latest VANIE APK to replace the app..."
                    }
                }
                else -> systemControlApi.executeAction(action, targetName, messageBody)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
