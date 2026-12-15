package com.vanie.ai

import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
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
import com.vanie.ai.telephony.VanieTelephonyController
import com.vanie.ai.ui.screens.ChatMessage
import com.vanie.ai.ui.screens.ChatScreen
import com.vanie.ai.ui.theme.VANIETheme
import com.vanie.ai.util.VanieHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var pythonBridge: VaniePythonBridge
    private lateinit var deviceController: VanieDeviceController
    private lateinit var telephonyController: VanieTelephonyController
    private lateinit var apiConfig: VanieApiConfig
    private lateinit var onlineApiClient: VanieOnlineApiClient
    private lateinit var toolerApiSuite: ToolerApiSuite
    private lateinit var selfLearningEngine: VanieSelfLearningEngine
    private lateinit var agentOrchestrator: VanieAgentOrchestrator
    private val callReceiver = VanieCallReceiver()

    private val aiChatHistory = mutableListOf<ChatHistoryTurn>()
    private val chatMessages = mutableStateListOf(
        ChatMessage(
            id = "vanie_welcome",
            sender = "vanie",
            text = "Hello! I'm VANIE. Ask me anything.",
            animateTyping = false
        )
    )
    private val isThinkingState = mutableStateOf(false)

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

        setContent {
            VANIETheme {
                ChatScreen(
                    messages = chatMessages,
                    isThinking = isThinkingState.value,
                    onSendMessage = { query -> handleUserMessage(query) }
                )
            }
        }
    }

    private fun handleUserMessage(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty() || isThinkingState.value) return

        chatMessages.add(
            ChatMessage(
                sender = "user",
                text = query
            )
        )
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

                val resolution = agentOrchestrator.processQuery(
                    query = query,
                    offlineNlp = pyResult,
                    settings = settings,
                    hasInternet = hasInternet,
                    history = historyCopy,
                    deviceContextSummary = deviceCtx,
                    nluActionResolver = { desc -> pythonBridge.inferActionCommand(desc) }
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
                            animateTyping = true
                        )
                    )
                    VanieHaptics.performDoubleTick(this@MainActivity)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    isThinkingState.value = false
                    chatMessages.add(
                        ChatMessage(
                            sender = "vanie",
                            text = "I processed your command offline.",
                            animateTyping = true
                        )
                    )
                }
            }
        }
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
