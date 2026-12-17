package com.vanie.ai.control

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.vanie.ai.accessibility.VanieAccessibilityService
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.notification.VanieNotificationService
import com.vanie.ai.python.VaniePythonBridge
import com.vanie.ai.receiver.VanieCallReceiver
import com.vanie.ai.service.VanieFloatingBubbleService
import com.vanie.ai.service.VanieVoiceService
import com.vanie.ai.telephony.VanieTelephonyController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class SystemArchitectureReport(
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val is64Bit: Boolean,
    val androidVersion: String,
    val sdkInt: Int,
    val manufacturer: String,
    val model: String,
    val oemLayer: String,
    val ramTotalMb: Long,
    val ramAvailableMb: Long,
    val storageFreeGb: Long,
    val storageTotalGb: Long,
    val batteryPercent: Int,
    val ringerMode: String,
    val brightnessPercent: Int,
    val volumePercent: Int,
    val accessibilityConnected: Boolean,
    val notificationListenerConnected: Boolean,
    val bgVoiceServiceRunning: Boolean,
    val activeCallPhase: String,
    val unreadMessagesCount: Int,
    val writeSettingsGranted: Boolean,
    val dndPolicyGranted: Boolean,
    val callPhoneGranted: Boolean,
    val answerCallsGranted: Boolean,
    val sendSmsGranted: Boolean,
    val contactsGranted: Boolean,
    val automation: AutomationSettingsSnapshot
)

data class SystemApiCommandResult(
    val ok: Boolean,
    val action: String,
    val message: String
)

/**
 * Unified, architecture-independent System Control API layer that executes
 * hardware, app-automation, telephony, notification, and automation-policy commands
 * uniformly across ARM64, ARMv7, x86, x86_64, and OEM Android variants.
 */
class VanieSystemControlApi(
    private val context: Context,
    private val deviceController: VanieDeviceController = VanieDeviceController(context),
    private val telephonyController: VanieTelephonyController = VanieTelephonyController(context),
    private val automationConfig: VanieAutomationConfig = VanieAutomationConfig(context)
) {
    private val appContext = context.applicationContext
    private val gson = Gson()
    private val callReceiver = VanieCallReceiver()

    fun getSystemArchitectureReport(): SystemArchitectureReport {
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val primaryAbi = abis.firstOrNull() ?: "unknown"
        val is64Bit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Process.is64Bit()
        } else {
            primaryAbi.contains("64")
        }

        var ramTotalMb = 0L
        var ramAvailMb = 0L
        try {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            ramTotalMb = memInfo.totalMem / (1024L * 1024L)
            ramAvailMb = memInfo.availMem / (1024L * 1024L)
        } catch (_: Exception) {
        }

        var freeGb = 0L
        var totalGb = 0L
        try {
            val stat = StatFs(Environment.getDataDirectory().path)
            totalGb = stat.totalBytes / (1024L * 1024L * 1024L)
            freeGb = stat.availableBytes / (1024L * 1024L * 1024L)
        } catch (_: Exception) {
        }

        val writeSettings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.System.canWrite(appContext)
        } else true

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
        val dndGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            nm?.isNotificationPolicyAccessGranted == true
        } else true

        val answerCallsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            hasPerm(Manifest.permission.ANSWER_PHONE_CALLS)
        } else true

        return SystemArchitectureReport(
            primaryAbi = primaryAbi,
            supportedAbis = abis,
            is64Bit = is64Bit,
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            sdkInt = Build.VERSION.SDK_INT,
            manufacturer = Build.MANUFACTURER ?: "Unknown",
            model = Build.MODEL ?: "Android",
            oemLayer = detectOemUiLayer(Build.MANUFACTURER ?: "", Build.BRAND ?: ""),
            ramTotalMb = ramTotalMb,
            ramAvailableMb = ramAvailMb,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            batteryPercent = deviceController.getBatteryPercentage(),
            ringerMode = deviceController.getRingerModeName(),
            brightnessPercent = deviceController.getScreenBrightnessPercent(),
            volumePercent = deviceController.getVolumePercent(),
            accessibilityConnected = VanieAccessibilityService.isConnected(),
            notificationListenerConnected = VanieNotificationService.isConnected(),
            bgVoiceServiceRunning = VanieVoiceService.isServiceRunning,
            activeCallPhase = VanieCallReceiver.currentCallPhase.name,
            unreadMessagesCount = VanieNotificationService.getRecentMessagesSnapshot(20).size,
            writeSettingsGranted = writeSettings,
            dndPolicyGranted = dndGranted,
            callPhoneGranted = hasPerm(Manifest.permission.CALL_PHONE),
            answerCallsGranted = answerCallsGranted,
            sendSmsGranted = hasPerm(Manifest.permission.SEND_SMS),
            contactsGranted = hasPerm(Manifest.permission.READ_CONTACTS),
            automation = automationConfig.load()
        )
    }

    fun getSystemArchitectureJson(): String = gson.toJson(getSystemArchitectureReport())

    fun formatHumanReadableReport(): String {
        val r = getSystemArchitectureReport()
        val auto = r.automation
        val recent = automationConfig.getRecentEvents().takeLast(3)
        return buildString {
            append("**VANIE Device & System Control Report**\n")
            append("• **Architecture**: `${r.primaryAbi}` (${if (r.is64Bit) "64-bit" else "32-bit"}) | Supported: ${r.supportedAbis.joinToString(", ")}\n")
            append("• **Device / OS**: ${r.manufacturer} ${r.model} (${r.oemLayer}) — Android ${r.androidVersion} (API ${r.sdkInt})\n")
            append("• **Memory & Storage**: ${r.ramAvailableMb} / ${r.ramTotalMb} MB RAM free | ${r.storageFreeGb} / ${r.storageTotalGb} GB storage free\n")
            append("• **State**: Battery ${r.batteryPercent}% | Audio ${r.ringerMode} | Volume ${r.volumePercent}% | Brightness ${r.brightnessPercent}%\n")
            append("• **Control Bridges**: Accessibility ${onOff(r.accessibilityConnected)} | Notification Listener ${onOff(r.notificationListenerConnected)} | Write Settings ${onOff(r.writeSettingsGranted)}\n")
            append("• **Background Live Control**: ${if (r.bgVoiceServiceRunning) "ACTIVE" else "Standby"} (Setting: ${onOff(auto.bgVoiceControlEnabled)}) | Call State: ${r.activeCallPhase} | Tracked Messages: ${r.unreadMessagesCount}\n")
            append("• **Silent Call & Message Mode**: Auto-Announce Calls ${onOff(auto.autoAnnounceIncomingCalls)} | Auto-Read Msgs ${onOff(auto.autoReadMessages)} | Auto-Answer ${onOff(auto.autoAnswerCalls)} | Missed-Call Reply ${onOff(auto.autoReplyMissedCalls)}\n")
            append("• **System Control API**: ${if (auto.localControlApiEnabled) "Active on `http://127.0.0.1:${auto.localControlPort}`" else "Disabled"}")
            if (recent.isNotEmpty()) {
                append("\n\n**Recent Automation Activity:**")
                recent.reversed().forEach { ev ->
                    append("\n• [${ev.timestamp}] ${ev.summary}")
                }
            }
        }
    }

    fun executeJsonCommand(jsonBody: String): SystemApiCommandResult {
        return try {
            val obj = JsonParser.parseString(jsonBody).asJsonObject
            val actionTag = obj.get("action")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
            val target = obj.get("target")?.takeIf { !it.isJsonNull }?.asString?.trim()
            val message = obj.get("message")?.takeIf { !it.isJsonNull }?.asString?.trim()

            if (actionTag.equals("SYSTEM_REPORT", ignoreCase = true) || actionTag.equals("STATUS", ignoreCase = true)) {
                return SystemApiCommandResult(true, "SYSTEM_REPORT", formatHumanReadableReport())
            }

            val cmd = VaniePythonBridge.resolveExactActionTag(actionTag)
            if (cmd == ActionCommand.NONE) {
                return SystemApiCommandResult(false, actionTag, "Unsupported action tag: $actionTag")
            }

            val reply = executeAction(cmd, target, message) ?: "Executed $actionTag"
            automationConfig.recordEvent("system_api", "$actionTag -> $reply")
            SystemApiCommandResult(true, cmd.name, reply)
        } catch (e: Exception) {
            SystemApiCommandResult(false, "ERROR", "Invalid JSON command: ${e.message}")
        }
    }

    fun executeAction(
        action: ActionCommand,
        targetName: String?,
        messageBody: String?
    ): String? {
        return when (action) {
            ActionCommand.TORCH_ON -> if (deviceController.setTorchMode(true)) "Flashlight turned ON." else "Could not turn on flashlight."
            ActionCommand.TORCH_OFF -> if (deviceController.setTorchMode(false)) "Flashlight turned OFF." else "Could not turn off flashlight."
            ActionCommand.WIFI_ON -> deviceController.setWifiMode(true)
            ActionCommand.WIFI_OFF -> deviceController.setWifiMode(false)
            ActionCommand.MOBILE_DATA_ON -> deviceController.setMobileDataMode(true)
            ActionCommand.MOBILE_DATA_OFF -> deviceController.setMobileDataMode(false)
            ActionCommand.LOCATION_ON -> deviceController.setLocationMode(true)
            ActionCommand.LOCATION_OFF -> deviceController.setLocationMode(false)
            ActionCommand.HOTSPOT_ON -> deviceController.setHotspotMode(true)
            ActionCommand.HOTSPOT_OFF -> deviceController.setHotspotMode(false)
            ActionCommand.AIRPLANE_ON -> deviceController.setAirplaneMode(true)
            ActionCommand.AIRPLANE_OFF -> deviceController.setAirplaneMode(false)
            ActionCommand.DARK_MODE_ON -> deviceController.setDarkMode(true)
            ActionCommand.DARK_MODE_OFF -> deviceController.setDarkMode(false)
            ActionCommand.BATTERY_SAVER_ON -> deviceController.setBatterySaverMode(true)
            ActionCommand.BATTERY_SAVER_OFF -> deviceController.setBatterySaverMode(false)
            ActionCommand.AUTO_BRIGHTNESS_ON -> deviceController.setAutoBrightness(true).second
            ActionCommand.AUTO_BRIGHTNESS_OFF -> deviceController.setAutoBrightness(false).second
            ActionCommand.OPEN_DEVICE_SETTING -> deviceController.openDeviceSetting(targetName ?: messageBody ?: "")
            ActionCommand.TOGGLE_SCREEN_SWITCH -> deviceController.triggerAccessibilityAction("toggle_screen", targetName ?: messageBody, messageBody).second
            ActionCommand.TAP_SCREEN_INDEX -> deviceController.triggerAccessibilityAction("tap_index", targetName ?: messageBody).second
            ActionCommand.INTERNET_PANEL -> {
                deviceController.openInternetPanel()
                "Opened Internet & Mobile Data panel."
            }
            ActionCommand.HOTSPOT_SETTINGS -> {
                deviceController.openHotspotSettings()
                "Opened Hotspot & Tethering settings."
            }
            ActionCommand.AIRPLANE_SETTINGS -> {
                deviceController.openAirplaneSettings()
                "Opened Airplane Mode settings."
            }
            ActionCommand.BLUETOOTH_ON -> deviceController.setBluetoothMode(true)
            ActionCommand.BLUETOOTH_OFF -> deviceController.setBluetoothMode(false)
            ActionCommand.DND_ON -> if (deviceController.setDoNotDisturb(true)) "Do Not Disturb enabled." else "Grant DND policy permission to enable DND."
            ActionCommand.DND_OFF -> if (deviceController.setDoNotDisturb(false)) "Do Not Disturb disabled." else "Grant DND policy permission to disable DND."
            ActionCommand.MODE_SILENT -> if (deviceController.setRingerMode(AudioManager.RINGER_MODE_SILENT)) "Phone set to Silent mode." else "Grant DND policy permission for Silent mode."
            ActionCommand.MODE_VIBRATE -> {
                deviceController.setRingerMode(AudioManager.RINGER_MODE_VIBRATE)
                "Phone set to Vibrate mode."
            }
            ActionCommand.MODE_RING -> {
                deviceController.setRingerMode(AudioManager.RINGER_MODE_NORMAL)
                "Phone set to Ring mode."
            }
            ActionCommand.BRIGHTNESS -> {
                val pct = targetName?.filter { it.isDigit() }?.toIntOrNull() ?: 75
                if (deviceController.setScreenBrightness(pct)) "Screen brightness set to ${pct.coerceIn(0, 100)}%."
                else "Grant Write Settings permission to change brightness."
            }
            ActionCommand.SET_VOLUME -> {
                val pct = targetName?.filter { it.isDigit() }?.toIntOrNull() ?: 60
                deviceController.setVolumePercent(pct)
            }
            ActionCommand.VOLUME_UP -> deviceController.adjustVolume(true)
            ActionCommand.VOLUME_DOWN -> deviceController.adjustVolume(false)
            ActionCommand.VOLUME_MUTE -> deviceController.muteVolume()
            ActionCommand.ROTATE_ON -> deviceController.setAutoRotation(true).second
            ActionCommand.ROTATE_OFF -> deviceController.setAutoRotation(false).second
            ActionCommand.SPEAKER_ON -> telephonyController.setSpeakerphone(true)
            ActionCommand.SPEAKER_OFF -> telephonyController.setSpeakerphone(false)
            ActionCommand.MEDIA_PLAY_PAUSE -> deviceController.controlMediaPlayback(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ActionCommand.MEDIA_NEXT -> deviceController.controlMediaPlayback(KeyEvent.KEYCODE_MEDIA_NEXT)
            ActionCommand.MEDIA_PREVIOUS -> deviceController.controlMediaPlayback(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            ActionCommand.LAUNCH_APP -> {
                val appTarget = targetName ?: messageBody
                if (!appTarget.isNullOrBlank()) {
                    if (deviceController.launchApp(appTarget)) "Opened $appTarget."
                    else "Could not find installed app '$appTarget'."
                } else {
                    "Please specify which app to open."
                }
            }
            ActionCommand.YOUTUBE_SEARCH -> deviceController.playOnYouTube(targetName ?: messageBody ?: "")
            ActionCommand.NAVIGATE_MAPS -> deviceController.navigateWithMaps(targetName ?: messageBody ?: "")
            ActionCommand.ALARM, ActionCommand.SET_ALARM -> {
                val parts = targetName?.split(":")
                val hour = parts?.getOrNull(0)?.trim()?.toIntOrNull() ?: 7
                val minute = parts?.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
                deviceController.setAlarm(hour, minute, "VANIE Alarm")
                "Alarm configured for ${String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))}."
            }
            ActionCommand.CONFIRM_ALARM_AM -> {
                val pendingHour = VanieAlarmState.pendingHour
                if (pendingHour >= 0) {
                    val hour = if (pendingHour == 12) 0 else pendingHour % 12
                    val minute = VanieAlarmState.pendingMinute
                    VanieAlarmState.isWaitingForAmPm = false
                    deviceController.setAlarm(hour, minute, VanieAlarmState.pendingLabel)
                    "Alarm set for ${String.format(Locale.US, "%02d:%02d", hour, minute)} AM."
                } else {
                    "No pending alarm confirmation."
                }
            }
            ActionCommand.CONFIRM_ALARM_PM -> {
                val pendingHour = VanieAlarmState.pendingHour
                if (pendingHour >= 0) {
                    val hour = if (pendingHour == 12) 12 else (pendingHour % 12) + 12
                    val minute = VanieAlarmState.pendingMinute
                    VanieAlarmState.isWaitingForAmPm = false
                    deviceController.setAlarm(hour, minute, VanieAlarmState.pendingLabel)
                    "Alarm set for ${String.format(Locale.US, "%02d:%02d", hour, minute)} PM."
                } else {
                    "No pending alarm confirmation."
                }
            }
            ActionCommand.SET_TIMER -> {
                val seconds = targetName?.filter { it.isDigit() }?.toIntOrNull() ?: 300
                deviceController.setTimer(seconds, "VANIE Timer")
                "Timer set for $seconds seconds."
            }
            ActionCommand.START_STOPWATCH -> VanieStopwatch.start()
            ActionCommand.PAUSE_STOPWATCH -> VanieStopwatch.pause()
            ActionCommand.RESET_STOPWATCH -> VanieStopwatch.reset()
            ActionCommand.ADD_TASK -> VanieTaskManager.addTask(messageBody ?: targetName ?: "")
            ActionCommand.SHOW_TASKS -> VanieTaskManager.getTasks()
            ActionCommand.CLEAR_TASKS -> VanieTaskManager.clearTasks()
            ActionCommand.BATTERY, ActionCommand.GET_DETAILED_BATTERY -> deviceController.getDetailedBatteryInfo()
            ActionCommand.GET_NETWORK_INFO -> deviceController.getNetworkAndPhoneInfo()
            ActionCommand.NOTIFICATION_READ -> VanieNotificationService.readMessageForQuery(targetName)
            ActionCommand.MESSAGE_SENDER_INFO -> VanieNotificationService.getMessageSendersSummary()
            ActionCommand.DISMISS_NOTIFICATIONS -> VanieNotificationService.dismissNotifications(targetName)
            ActionCommand.REPLY_NOTIFICATION -> telephonyController.replyToRecentMessage(targetName, messageBody)
            ActionCommand.MAKE_CALL -> telephonyController.makeCall(targetName)
            ActionCommand.CALLER_INFO -> telephonyController.getCallerInfo()
            ActionCommand.MUTE_CALL -> telephonyController.muteOrSilenceCurrentCall()
            ActionCommand.UNMUTE_CALL -> telephonyController.unmuteCurrentCall()
            ActionCommand.SEND_SMS -> telephonyController.sendSms(targetName, messageBody)
            ActionCommand.SEND_WHATSAPP -> telephonyController.prepareWhatsAppDraft(targetName, messageBody)
            ActionCommand.SEND_WHATSAPP_CALL -> telephonyController.makeWhatsAppCall(targetName)
            ActionCommand.CONFIRM_SEND_DRAFT,
            ActionCommand.CONFIRM_PENDING_ACTION -> telephonyController.confirmPendingInteraction()
            ActionCommand.CANCEL_DRAFT,
            ActionCommand.CANCEL_PENDING_ACTION -> telephonyController.cancelPendingInteraction()
            ActionCommand.SELECT_CONTACT_OPTION -> telephonyController.selectCandidateFromPending(targetName ?: messageBody ?: "")
            ActionCommand.SUPPLY_DRAFT_BODY -> telephonyController.supplyPendingMessageBody(messageBody ?: targetName ?: "")
            ActionCommand.APP_SEARCH_IN_SCREEN -> deviceController.triggerAccessibilityAction("search_in_app", targetName ?: messageBody).second
            ActionCommand.SUBMIT_SCREEN_INPUT -> deviceController.triggerAccessibilityAction(targetName ?: "submit_input", messageBody).second
            ActionCommand.ANSWER_CALL -> {
                if (callReceiver.answerCall(appContext)) "Answering incoming call."
                else "Could not answer call — ensure Phone / Answer Calls or Accessibility permission is granted."
            }
            ActionCommand.REJECT_CALL -> {
                if (!messageBody.isNullOrBlank()) telephonyController.rejectCallAndSendBusyReply(messageBody)
                else if (callReceiver.cutCall(appContext)) "Call disconnected."
                else "Could not disconnect call."
            }
            ActionCommand.LOCATION_INFO -> {
                deviceController.openLocationSettings()
                "Opened Location & GPS settings."
            }
            ActionCommand.OPEN_CAMERA -> {
                deviceController.openCamera()
                "Opened Camera."
            }
            ActionCommand.OPEN_GALLERY -> {
                deviceController.openGallery()
                "Opened Gallery."
            }
            ActionCommand.OPEN_SETTINGS -> {
                deviceController.openSettings()
                "Opened System Settings."
            }
            ActionCommand.OPEN_MAPS -> {
                deviceController.openMaps()
                "Opened Maps."
            }
            ActionCommand.OPEN_PLAYSTORE -> {
                deviceController.openPlayStore()
                "Opened Play Store."
            }
            ActionCommand.OPEN_CALCULATOR -> {
                deviceController.openCalculator()
                "Opened Calculator."
            }
            ActionCommand.QUICK_SETTINGS -> deviceController.triggerAccessibilityAction("quick_settings").second
            ActionCommand.NOTIFICATIONS_PANEL -> deviceController.triggerAccessibilityAction("notifications").second
            ActionCommand.TAKE_SCREENSHOT -> deviceController.triggerAccessibilityAction("screenshot").second
            ActionCommand.LOCK_SCREEN -> deviceController.triggerAccessibilityAction("lock_screen").second
            ActionCommand.GO_HOME -> deviceController.triggerAccessibilityAction("home").second
            ActionCommand.GO_BACK -> deviceController.triggerAccessibilityAction("back").second
            ActionCommand.RECENTS -> deviceController.triggerAccessibilityAction("recents").second
            ActionCommand.POWER_DIALOG -> deviceController.triggerAccessibilityAction("power_dialog").second
            ActionCommand.SPLIT_SCREEN -> deviceController.triggerAccessibilityAction("split_screen").second
            ActionCommand.SCROLL_DOWN -> deviceController.triggerAccessibilityAction("scroll_down").second
            ActionCommand.SCROLL_UP -> deviceController.triggerAccessibilityAction("scroll_up").second
            ActionCommand.SWIPE_LEFT -> deviceController.triggerAccessibilityAction("swipe_left").second
            ActionCommand.SWIPE_RIGHT -> deviceController.triggerAccessibilityAction("swipe_right").second
            ActionCommand.TAP_TEXT -> deviceController.triggerAccessibilityAction("tap_text", targetName ?: messageBody).second
            ActionCommand.LONG_PRESS_TEXT -> deviceController.triggerAccessibilityAction("long_press_text", targetName ?: messageBody).second
            ActionCommand.SCROLL_TO_TAP -> deviceController.triggerAccessibilityAction("scroll_to_tap", targetName ?: messageBody).second
            ActionCommand.TYPE_TEXT -> deviceController.triggerAccessibilityAction("type_text", messageBody ?: targetName, targetName).second
            ActionCommand.READ_SCREEN -> deviceController.triggerAccessibilityAction("read_screen").second
            ActionCommand.WAIT_MS -> {
                val ms = targetName?.filter { it.isDigit() }?.toLongOrNull()?.coerceIn(100L, 10_000L) ?: 1000L
                "Pause step (${ms}ms) ready."
            }
            ActionCommand.AUTO_ANSWER_ON -> {
                automationConfig.update { it.copy(autoAnswerCalls = true) }
                "Incoming Call Auto-Answer enabled (picks up after ${automationConfig.load().autoAnswerDelaySec}s on speakerphone)."
            }
            ActionCommand.AUTO_ANSWER_OFF -> {
                automationConfig.update { it.copy(autoAnswerCalls = false) }
                "Incoming Call Auto-Answer disabled."
            }
            ActionCommand.CALL_AUTO_REPLY_ON -> {
                automationConfig.update { it.copy(autoReplyMissedCalls = true) }
                "Missed/Rejected Call Auto-Reply SMS enabled."
            }
            ActionCommand.CALL_AUTO_REPLY_OFF -> {
                automationConfig.update { it.copy(autoReplyMissedCalls = false) }
                "Missed/Rejected Call Auto-Reply disabled."
            }
            ActionCommand.AUTO_REPLY_ON -> {
                val notifOk = VanieNotificationService.isConnected()
                automationConfig.update { it.copy(autoReplyMessages = true) }
                if (notifOk) "Autonomous Message Auto-Reply enabled."
                else {
                    deviceController.openSpecialPermissionSetting("notification_listener")
                    "Auto-Reply enabled, but Notification Listener is OFF. Opened settings to grant permission."
                }
            }
            ActionCommand.AUTO_REPLY_OFF -> {
                automationConfig.update { it.copy(autoReplyMessages = false) }
                "Autonomous Message Auto-Reply disabled."
            }
            ActionCommand.AUTO_READ_MSG_ON -> {
                automationConfig.update { it.copy(autoReadMessages = true) }
                "Auto-Read Incoming Messages enabled."
            }
            ActionCommand.AUTO_READ_MSG_OFF -> {
                automationConfig.update { it.copy(autoReadMessages = false) }
                "Auto-Read Incoming Messages disabled."
            }
            ActionCommand.BG_VOICE_ON -> {
                automationConfig.update { it.copy(bgVoiceControlEnabled = true) }
                VanieVoiceService.setVoiceEnabled(appContext, true)
                "Always-On Background Voice Control enabled. Say 'VANIE ...' anytime, even during incoming calls."
            }
            ActionCommand.BG_VOICE_OFF -> {
                automationConfig.update { it.copy(bgVoiceControlEnabled = false) }
                VanieVoiceService.setVoiceEnabled(appContext, false)
                "Background Voice Control disabled."
            }
            ActionCommand.LOCAL_API_ON -> {
                val cfg = automationConfig.update { it.copy(localControlApiEnabled = true) }
                "System Control API enabled on `http://127.0.0.1:${cfg.localControlPort}` (Bearer token ready in Chat & System Controls)."
            }
            ActionCommand.LOCAL_API_OFF -> {
                automationConfig.update { it.copy(localControlApiEnabled = false) }
                "Local System Control API server stopped."
            }
            ActionCommand.STORAGE_INFO -> deviceController.getStorageAndMemorySummary()
            ActionCommand.LIST_INSTALLED_APPS -> {
                val apps = deviceController.getLaunchableAppsList(25)
                if (apps.isEmpty()) "Could not enumerate installed apps."
                else "**Installed Apps (${apps.size} shown):**\n" + apps.joinToString(", ") { it.first }
            }
            ActionCommand.OPEN_URL -> deviceController.openUrlOrSearch(targetName ?: messageBody.orEmpty(), asWebSearch = false)
            ActionCommand.WEB_SEARCH -> deviceController.openUrlOrSearch(targetName ?: messageBody.orEmpty(), asWebSearch = true)
            ActionCommand.CLIPBOARD_COPY -> deviceController.copyToClipboard(messageBody ?: targetName.orEmpty())
            ActionCommand.CLIPBOARD_READ -> deviceController.readClipboard()
            ActionCommand.DEVICE_MODE_FOCUS,
            ActionCommand.DEVICE_MODE_SLEEP,
            ActionCommand.DEVICE_MODE_DRIVING,
            ActionCommand.DEVICE_MODE_MEETING -> executeRoutineSynchronously(action)
            ActionCommand.SYSTEM_REPORT -> formatHumanReadableReport()
            ActionCommand.FLOATING_BUBBLE_ON -> {
                if (VanieFloatingBubbleService.canDrawOverlay(appContext)) {
                    VanieFloatingBubbleService.showBubble(appContext, autoStartVoice = true)
                    "Floating live VANIE bubble activated over your screen."
                } else {
                    deviceController.openSpecialPermissionSetting("overlay")
                    "Opened Display Over Other Apps permission. Allow VANIE so the floating live bubble works over any app."
                }
            }
            ActionCommand.FLOATING_BUBBLE_OFF -> {
                VanieFloatingBubbleService.hideBubble(appContext)
                "Floating live VANIE bubble closed."
            }
            ActionCommand.CHECK_APP_UPDATE,
            ActionCommand.INSTALL_APP_UPDATE -> "Open the VANIE Update panel in Menu to download and replace with the latest build."
            ActionCommand.NONE -> null
        }
    }

    private fun executeRoutineSynchronously(routine: ActionCommand): String {
        val steps = VanieLiveControlRunner.buildRoutineSteps(routine)
        if (steps.isEmpty()) return "Unsupported routine."
        val lines = mutableListOf<String>()
        var okCount = 0
        steps.forEachIndexed { idx, step ->
            val cmd = VaniePythonBridge.resolveExactActionTag(step.action)
            val detail = executeAction(cmd, step.target, step.message) ?: "Done"
            val failed = detail.startsWith("Could not", ignoreCase = true) || detail.startsWith("Grant ", ignoreCase = true)
            if (!failed) okCount++
            lines.add("${idx + 1}. [${if (failed) "Note" else "OK"}] $detail")
        }
        val title = when (routine) {
            ActionCommand.DEVICE_MODE_FOCUS -> "Focus Mode"
            ActionCommand.DEVICE_MODE_SLEEP -> "Sleep Mode"
            ActionCommand.DEVICE_MODE_DRIVING -> "Driving Mode"
            ActionCommand.DEVICE_MODE_MEETING -> "Meeting Mode"
            else -> "Device Routine"
        }
        automationConfig.recordEvent("routine", "$title ($okCount/${steps.size} steps)")
        return "**$title Activated ($okCount/${steps.size} steps):**\n${lines.joinToString("\n")}"
    }

    suspend fun executeStepPlan(
        steps: List<DeviceControlStep>,
        onStepProgress: ((LiveStepProgress) -> Unit)? = null
    ): String {
        val result = VanieLiveControlRunner.executePlan(
            steps = steps,
            stepExecutor = { step ->
                val cmd = VaniePythonBridge.resolveExactActionTag(step.action)
                if (cmd == ActionCommand.NONE) {
                    false to "Unsupported step action: ${step.action}"
                } else {
                    val reply = withContext(Dispatchers.IO) {
                        executeAction(cmd, step.target, step.message)
                    } ?: "Executed ${step.action}"
                    val failed = reply.startsWith("Could not", ignoreCase = true) ||
                        reply.startsWith("Grant ", ignoreCase = true) ||
                        reply.contains("not enabled", ignoreCase = true)
                    (!failed) to reply
                }
            },
            onStepProgress = onStepProgress
        )
        automationConfig.recordEvent("live_plan", "Ran ${steps.size}-step live control plan")
        return result
    }

    private fun hasPerm(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun onOff(enabled: Boolean): String = if (enabled) "ON" else "OFF"

    companion object {
        fun detectOemUiLayer(manufacturer: String, brand: String): String {
            val m = "${manufacturer.lowercase(Locale.US)} ${brand.lowercase(Locale.US)}"
            return when {
                m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> "Xiaomi HyperOS / MIUI"
                m.contains("samsung") -> "Samsung One UI"
                m.contains("oneplus") -> "OnePlus OxygenOS"
                m.contains("realme") -> "Realme UI"
                m.contains("oppo") -> "OPPO ColorOS"
                m.contains("vivo") || m.contains("iqoo") -> "Vivo Funtouch / OriginOS"
                m.contains("google") -> "Pixel / Stock Android"
                m.contains("motorola") -> "Motorola MyUX"
                m.contains("nothing") -> "Nothing OS"
                else -> "Android AOSP"
            }
        }
    }
}
