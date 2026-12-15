package com.vanie.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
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
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.api.ChatHistoryTurn
import com.vanie.ai.api.ToolerApiSuite
import com.vanie.ai.api.VanieApiConfig
import com.vanie.ai.api.VanieOnlineApiClient
import com.vanie.ai.brain.VanieAgentOrchestrator
import com.vanie.ai.brain.VanieSelfLearningEngine
import com.vanie.ai.control.VanieAlarmState
import com.vanie.ai.control.VanieDeviceController
import com.vanie.ai.control.VanieStopwatch
import com.vanie.ai.control.VanieTaskManager
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.notification.VanieNotificationService
import com.vanie.ai.python.VaniePythonBridge
import com.vanie.ai.receiver.VanieCallReceiver
import com.vanie.ai.service.VanieVoiceService
import com.vanie.ai.telephony.VanieTelephonyController
import com.vanie.ai.ui.screens.ChatMessage
import com.vanie.ai.ui.screens.ChatScreen
import com.vanie.ai.ui.theme.VANIETheme
import com.vanie.ai.util.VanieChatStorage
import com.vanie.ai.util.VanieHaptics
import com.vanie.ai.util.VanieResponseFormatter
import com.vanie.ai.util.VanieTtsUtils
import com.vanie.ai.util.VanieUserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var pythonBridge: VaniePythonBridge
    private lateinit var deviceController: VanieDeviceController
    private lateinit var telephonyController: VanieTelephonyController
    private lateinit var apiConfig: VanieApiConfig
    private lateinit var onlineApiClient: VanieOnlineApiClient
    private lateinit var toolerApiSuite: ToolerApiSuite
    private lateinit var selfLearningEngine: VanieSelfLearningEngine
    private lateinit var agentOrchestrator: VanieAgentOrchestrator
    private val callReceiver = VanieCallReceiver()

    private var textToSpeech: TextToSpeech? = null
    private var isTtsReady = false
    private var speechRecognizer: SpeechRecognizer? = null

    private val aiChatHistory = mutableListOf<ChatHistoryTurn>()
    private val chatMessages = mutableStateListOf<ChatMessage>()
    private val isThinkingState = mutableStateOf(false)
    private val isVoiceListeningState = mutableStateOf(false)
    private val voicePartialTextState = mutableStateOf("")
    private val userProfileState = mutableStateOf(VanieUserProfile())
    private val apiSettingsState = mutableStateOf(ApiSettingsSnapshot())
    private val apiTestStatusState = mutableStateOf<String?>(null)

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceListening()
        } else {
            Toast.makeText(this, "Microphone permission is needed for voice input", Toast.LENGTH_SHORT).show()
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
        textToSpeech = TextToSpeech(this, this)

        loadInitialState()

        setContent {
            VANIETheme {
                ChatScreen(
                    messages = chatMessages,
                    isThinking = isThinkingState.value,
                    isVoiceListening = isVoiceListeningState.value,
                    voicePartialText = voicePartialTextState.value,
                    userProfile = userProfileState.value,
                    apiSettings = apiSettingsState.value,
                    apiTestStatus = apiTestStatusState.value,
                    onSendMessage = { query -> handleUserMessage(query) },
                    onMicClick = { toggleVoiceInput() },
                    onClearChat = { clearChatHistory() },
                    onExportChat = { exportChatHistory() },
                    onSaveProfile = { name, city, bio -> saveUserProfile(name, city, bio) },
                    onToggleTts = { enabled -> updateTtsEnabled(enabled) },
                    onToggleTypingAnim = { enabled -> updateTypingAnimEnabled(enabled) },
                    onSaveApiConfig = { snapshot -> saveApiSettings(snapshot) },
                    onTestApiConnection = { snapshot -> testApiSettings(snapshot) }
                )
            }
        }
    }

    private fun loadInitialState() {
        val storedProfile = VanieChatStorage.loadProfile(this)
        val brainProfile = selfLearningEngine.getProfileSnapshot()
        val mergedProfile = storedProfile.copy(
            name = storedProfile.name.takeIf { it != "Friend" || brainProfile.preferredName.isBlank() }
                ?: brainProfile.preferredName.ifBlank { "Friend" },
            city = storedProfile.city.ifBlank { brainProfile.homeCity },
            bio = storedProfile.bio.ifBlank { brainProfile.personalFacts["bio"].orEmpty() }
        )
        userProfileState.value = mergedProfile
        apiSettingsState.value = apiConfig.load()
        if (mergedProfile.name != "Friend" || mergedProfile.city.isNotBlank() || mergedProfile.bio.isNotBlank()) {
            selfLearningEngine.updateUserProfile(
                name = if (mergedProfile.name == "Friend") "" else mergedProfile.name,
                city = mergedProfile.city,
                bio = mergedProfile.bio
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
                val settings = apiConfig.load()
                val hasInternet = onlineApiClient.isNetworkAvailable()
                val historyCopy = synchronized(aiChatHistory) { aiChatHistory.toList() }
                val deviceCtx = "Battery ${deviceController.getBatteryPercentage()}%, " +
                    "Audio ${deviceController.getRingerModeName()}, " +
                    "Brightness ${deviceController.getScreenBrightnessPercent()}%, " +
                    "Volume ${deviceController.getVolumePercent()}%, " +
                    "Torch ${if (deviceController.isTorchEnabled()) "ON" else "OFF"}"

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

                withContext(Dispatchers.Main) {
                    try {
                        val actionFeedback = executeAction(
                            resolution.actionCommand,
                            resolution.targetName,
                            resolution.messageBody
                        )
                        if (!actionFeedback.isNullOrBlank()) {
                            finalResponse = actionFeedback
                        }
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

                    if (userProfileState.value.ttsEnabled && isTtsReady) {
                        VanieTtsUtils.speakExpressive(textToSpeech, finalResponse, "VANIE_CHAT_REPLY")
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

    private fun clearChatHistory() {
        chatMessages.clear()
        aiChatHistory.clear()
        VanieChatStorage.clearMessages(this)
        textToSpeech?.stop()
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

    private fun saveUserProfile(name: String, city: String, bio: String) {
        val updated = userProfileState.value.copy(name = name, city = city, bio = bio)
        userProfileState.value = updated
        VanieChatStorage.saveProfile(this, updated)
        selfLearningEngine.updateUserProfile(name = if (name == "Friend") "" else name, city = city, bio = bio)
        Toast.makeText(this, "Profile saved", Toast.LENGTH_SHORT).show()
    }

    private fun updateTtsEnabled(enabled: Boolean) {
        val updated = userProfileState.value.copy(ttsEnabled = enabled)
        userProfileState.value = updated
        VanieChatStorage.saveProfile(this, updated)
        if (!enabled) {
            textToSpeech?.stop()
        }
    }

    private fun updateTypingAnimEnabled(enabled: Boolean) {
        val updated = userProfileState.value.copy(typingAnimationEnabled = enabled)
        userProfileState.value = updated
        VanieChatStorage.saveProfile(this, updated)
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

    private fun startVoiceListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Speech recognition unavailable on this device", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            VanieVoiceService.isForegroundUiListening = true
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isVoiceListeningState.value = true
                        voicePartialTextState.value = ""
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        VanieVoiceService.isForegroundUiListening = false
                        isVoiceListeningState.value = false
                        voicePartialTextState.value = ""
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that, try again"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                            else -> "Voice input error ($error)"
                        }
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    }

                    override fun onResults(results: Bundle?) {
                        VanieVoiceService.isForegroundUiListening = false
                        isVoiceListeningState.value = false
                        voicePartialTextState.value = ""
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!spoken.isNullOrBlank()) {
                            handleUserMessage(spoken)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!partial.isNullOrBlank()) {
                            voicePartialTextState.value = partial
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
            }
            isVoiceListeningState.value = true
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            VanieVoiceService.isForegroundUiListening = false
            isVoiceListeningState.value = false
            Toast.makeText(this, "Could not start voice input: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopVoiceListening() {
        VanieVoiceService.isForegroundUiListening = false
        isVoiceListeningState.value = false
        voicePartialTextState.value = ""
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = textToSpeech?.setLanguage(Locale.US)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.setLanguage(Locale.getDefault())
            }
            isTtsReady = true
        }
    }

    override fun onDestroy() {
        VanieVoiceService.isForegroundUiListening = false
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
        try {
            when (action) {
                ActionCommand.TORCH_ON -> deviceController.setTorchMode(true)
                ActionCommand.TORCH_OFF -> deviceController.setTorchMode(false)
                ActionCommand.WIFI_ON, ActionCommand.WIFI_OFF -> deviceController.openWifiPanel()
                ActionCommand.INTERNET_PANEL -> deviceController.openInternetPanel()
                ActionCommand.HOTSPOT_SETTINGS -> deviceController.openHotspotSettings()
                ActionCommand.AIRPLANE_SETTINGS -> deviceController.openAirplaneSettings()
                ActionCommand.BLUETOOTH_ON -> return deviceController.setBluetoothMode(true)
                ActionCommand.BLUETOOTH_OFF -> return deviceController.setBluetoothMode(false)
                ActionCommand.DND_ON -> deviceController.setDoNotDisturb(true)
                ActionCommand.DND_OFF -> deviceController.setDoNotDisturb(false)
                ActionCommand.MODE_SILENT -> deviceController.setRingerMode(AudioManager.RINGER_MODE_SILENT)
                ActionCommand.MODE_VIBRATE -> deviceController.setRingerMode(AudioManager.RINGER_MODE_VIBRATE)
                ActionCommand.MODE_RING -> deviceController.setRingerMode(AudioManager.RINGER_MODE_NORMAL)
                ActionCommand.BRIGHTNESS -> {
                    val pct = targetName?.filter { it.isDigit() }?.toIntOrNull() ?: 75
                    deviceController.setScreenBrightness(pct)
                }
                ActionCommand.SET_VOLUME -> {
                    val pct = targetName?.filter { it.isDigit() }?.toIntOrNull() ?: 60
                    return deviceController.setVolumePercent(pct)
                }
                ActionCommand.LAUNCH_APP -> {
                    val appTarget = targetName ?: messageBody
                    if (!appTarget.isNullOrBlank()) deviceController.launchApp(appTarget)
                }
                ActionCommand.ALARM, ActionCommand.SET_ALARM -> {
                    val parts = targetName?.split(":")
                    val hour = parts?.getOrNull(0)?.trim()?.toIntOrNull() ?: 7
                    val minute = parts?.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
                    deviceController.setAlarm(hour, minute, "VANIE Alarm")
                }
                ActionCommand.CONFIRM_ALARM_AM -> {
                    val pendingHour = VanieAlarmState.pendingHour
                    if (pendingHour >= 0) {
                        val hour = if (pendingHour == 12) 0 else pendingHour % 12
                        val minute = VanieAlarmState.pendingMinute
                        VanieAlarmState.isWaitingForAmPm = false
                        deviceController.setAlarm(hour, minute, VanieAlarmState.pendingLabel)
                    }
                }
                ActionCommand.CONFIRM_ALARM_PM -> {
                    val pendingHour = VanieAlarmState.pendingHour
                    if (pendingHour >= 0) {
                        val hour = if (pendingHour == 12) 12 else (pendingHour % 12) + 12
                        val minute = VanieAlarmState.pendingMinute
                        VanieAlarmState.isWaitingForAmPm = false
                        deviceController.setAlarm(hour, minute, VanieAlarmState.pendingLabel)
                    }
                }
                ActionCommand.SET_TIMER -> {
                    val seconds = targetName?.filter { it.isDigit() }?.toIntOrNull() ?: 300
                    deviceController.setTimer(seconds, "VANIE Timer")
                }
                ActionCommand.START_STOPWATCH -> return VanieStopwatch.start()
                ActionCommand.PAUSE_STOPWATCH -> return VanieStopwatch.pause()
                ActionCommand.RESET_STOPWATCH -> return VanieStopwatch.reset()
                ActionCommand.ADD_TASK -> return VanieTaskManager.addTask(messageBody ?: targetName ?: "")
                ActionCommand.SHOW_TASKS -> return VanieTaskManager.getTasks()
                ActionCommand.CLEAR_TASKS -> return VanieTaskManager.clearTasks()
                ActionCommand.BATTERY, ActionCommand.GET_DETAILED_BATTERY -> {
                    return deviceController.getDetailedBatteryInfo()
                }
                ActionCommand.GET_NETWORK_INFO -> {
                    return deviceController.getNetworkAndPhoneInfo()
                }
                ActionCommand.NOTIFICATION_READ -> {
                    return VanieNotificationService.getUnreadNotificationsSummary()
                }
                ActionCommand.MAKE_CALL -> return telephonyController.makeCall(targetName)
                ActionCommand.SEND_SMS -> return telephonyController.sendSms(targetName, messageBody)
                ActionCommand.SEND_WHATSAPP -> return telephonyController.prepareWhatsAppDraft(targetName, messageBody)
                ActionCommand.SEND_WHATSAPP_CALL -> return telephonyController.makeWhatsAppCall(targetName)
                ActionCommand.CONFIRM_SEND_DRAFT -> return telephonyController.confirmAndSendPendingDraft()
                ActionCommand.CANCEL_DRAFT -> return telephonyController.cancelPendingDraft()
                ActionCommand.ANSWER_CALL -> callReceiver.answerCall(this)
                ActionCommand.REJECT_CALL -> callReceiver.cutCall(this)
                ActionCommand.LOCATION_INFO -> deviceController.openLocationSettings()
                ActionCommand.VOLUME_UP -> return deviceController.adjustVolume(true)
                ActionCommand.VOLUME_DOWN -> return deviceController.adjustVolume(false)
                ActionCommand.VOLUME_MUTE -> return deviceController.muteVolume()
                ActionCommand.OPEN_CAMERA -> deviceController.openCamera()
                ActionCommand.OPEN_GALLERY -> deviceController.openGallery()
                ActionCommand.OPEN_SETTINGS -> deviceController.openSettings()
                ActionCommand.OPEN_MAPS -> deviceController.openMaps()
                ActionCommand.OPEN_PLAYSTORE -> deviceController.openPlayStore()
                ActionCommand.OPEN_CALCULATOR -> deviceController.openCalculator()
                ActionCommand.QUICK_SETTINGS -> return deviceController.triggerAccessibilityAction("quick_settings").second
                ActionCommand.NOTIFICATIONS_PANEL -> return deviceController.triggerAccessibilityAction("notifications").second
                ActionCommand.TAKE_SCREENSHOT -> return deviceController.triggerAccessibilityAction("screenshot").second
                ActionCommand.LOCK_SCREEN -> return deviceController.triggerAccessibilityAction("lock_screen").second
                ActionCommand.GO_HOME -> return deviceController.triggerAccessibilityAction("home").second
                else -> {}
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }
}
