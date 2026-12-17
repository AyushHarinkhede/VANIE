package com.vanie.ai.python

import android.content.Context
import android.util.Log
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.nlp.NlpResult
import com.vanie.ai.nlp.VanieNlpEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class VaniePythonBridge(private val context: Context) {

    private var vanieEnginePy: PyObject? = null
    private val nlpFallbackEngine by lazy { VanieNlpEngine(context.applicationContext) }
    @Volatile
    private var isInitialized = false

    companion object {
        private val pythonInitLock = Any()

        fun ensurePythonStarted(context: Context) {
            synchronized(pythonInitLock) {
                if (!Python.isStarted()) {
                    Python.start(AndroidPlatform(context.applicationContext))
                }
            }
        }

        fun resolveExactActionTag(actionTag: String?): ActionCommand {
            return when (actionTag?.uppercase()?.trim()) {
                "GET_NETWORK_INFO" -> ActionCommand.GET_NETWORK_INFO
                "GET_DETAILED_BATTERY" -> ActionCommand.GET_DETAILED_BATTERY
                "SEND_WHATSAPP_CALL" -> ActionCommand.SEND_WHATSAPP_CALL
                "CONFIRM_SEND_DRAFT" -> ActionCommand.CONFIRM_SEND_DRAFT
                "CANCEL_DRAFT" -> ActionCommand.CANCEL_DRAFT
                "LOCATION_INFO" -> ActionCommand.LOCATION_INFO
                "TORCH_ON" -> ActionCommand.TORCH_ON
                "TORCH_OFF" -> ActionCommand.TORCH_OFF
                "WIFI_ON" -> ActionCommand.WIFI_ON
                "WIFI_OFF" -> ActionCommand.WIFI_OFF
                "INTERNET_PANEL" -> ActionCommand.INTERNET_PANEL
                "HOTSPOT_SETTINGS" -> ActionCommand.HOTSPOT_SETTINGS
                "AIRPLANE_SETTINGS" -> ActionCommand.AIRPLANE_SETTINGS
                "BLUETOOTH_ON" -> ActionCommand.BLUETOOTH_ON
                "BLUETOOTH_OFF" -> ActionCommand.BLUETOOTH_OFF
                "DND_ON" -> ActionCommand.DND_ON
                "DND_OFF" -> ActionCommand.DND_OFF
                "MODE_SILENT" -> ActionCommand.MODE_SILENT
                "MODE_VIBRATE" -> ActionCommand.MODE_VIBRATE
                "MODE_RING" -> ActionCommand.MODE_RING
                "MAKE_CALL", "CALL_CONTACT" -> ActionCommand.MAKE_CALL
                "CALLER_INFO" -> ActionCommand.CALLER_INFO
                "MUTE_CALL" -> ActionCommand.MUTE_CALL
                "UNMUTE_CALL" -> ActionCommand.UNMUTE_CALL
                "SEND_SMS" -> ActionCommand.SEND_SMS
                "SEND_WHATSAPP" -> ActionCommand.SEND_WHATSAPP
                "ANSWER_CALL" -> ActionCommand.ANSWER_CALL
                "REJECT_CALL" -> ActionCommand.REJECT_CALL
                "MESSAGE_SENDER_INFO" -> ActionCommand.MESSAGE_SENDER_INFO
                "DISMISS_NOTIFICATIONS" -> ActionCommand.DISMISS_NOTIFICATIONS
                "BRIGHTNESS", "SET_BRIGHTNESS" -> ActionCommand.BRIGHTNESS
                "SET_VOLUME" -> ActionCommand.SET_VOLUME
                "VOLUME_UP" -> ActionCommand.VOLUME_UP
                "VOLUME_DOWN" -> ActionCommand.VOLUME_DOWN
                "VOLUME_MUTE" -> ActionCommand.VOLUME_MUTE
                "ALARM", "SET_ALARM" -> ActionCommand.SET_ALARM
                "CONFIRM_ALARM_AM" -> ActionCommand.CONFIRM_ALARM_AM
                "CONFIRM_ALARM_PM" -> ActionCommand.CONFIRM_ALARM_PM
                "TIMER", "SET_TIMER" -> ActionCommand.SET_TIMER
                "START_STOPWATCH" -> ActionCommand.START_STOPWATCH
                "PAUSE_STOPWATCH" -> ActionCommand.PAUSE_STOPWATCH
                "RESET_STOPWATCH" -> ActionCommand.RESET_STOPWATCH
                "ADD_TASK" -> ActionCommand.ADD_TASK
                "SHOW_TASKS" -> ActionCommand.SHOW_TASKS
                "CLEAR_TASKS" -> ActionCommand.CLEAR_TASKS
                "BATTERY" -> ActionCommand.BATTERY
                "NOTIFICATION_READ" -> ActionCommand.NOTIFICATION_READ
                "LAUNCH_APP" -> ActionCommand.LAUNCH_APP
                "QUICK_SETTINGS" -> ActionCommand.QUICK_SETTINGS
                "NOTIFICATIONS_PANEL" -> ActionCommand.NOTIFICATIONS_PANEL
                "TAKE_SCREENSHOT" -> ActionCommand.TAKE_SCREENSHOT
                "LOCK_SCREEN" -> ActionCommand.LOCK_SCREEN
                "GO_HOME" -> ActionCommand.GO_HOME
                "GO_BACK" -> ActionCommand.GO_BACK
                "RECENTS" -> ActionCommand.RECENTS
                "POWER_DIALOG" -> ActionCommand.POWER_DIALOG
                "SPLIT_SCREEN" -> ActionCommand.SPLIT_SCREEN
                "SCROLL_DOWN" -> ActionCommand.SCROLL_DOWN
                "SCROLL_UP" -> ActionCommand.SCROLL_UP
                "SWIPE_LEFT" -> ActionCommand.SWIPE_LEFT
                "SWIPE_RIGHT" -> ActionCommand.SWIPE_RIGHT
                "TAP_TEXT" -> ActionCommand.TAP_TEXT
                "LONG_PRESS_TEXT" -> ActionCommand.LONG_PRESS_TEXT
                "SCROLL_TO_TAP" -> ActionCommand.SCROLL_TO_TAP
                "TYPE_TEXT" -> ActionCommand.TYPE_TEXT
                "READ_SCREEN" -> ActionCommand.READ_SCREEN
                "WAIT_MS" -> ActionCommand.WAIT_MS
                "MEDIA_PLAY_PAUSE" -> ActionCommand.MEDIA_PLAY_PAUSE
                "MEDIA_NEXT" -> ActionCommand.MEDIA_NEXT
                "MEDIA_PREVIOUS" -> ActionCommand.MEDIA_PREVIOUS
                "ROTATE_ON" -> ActionCommand.ROTATE_ON
                "ROTATE_OFF" -> ActionCommand.ROTATE_OFF
                "SPEAKER_ON" -> ActionCommand.SPEAKER_ON
                "SPEAKER_OFF" -> ActionCommand.SPEAKER_OFF
                "REPLY_NOTIFICATION" -> ActionCommand.REPLY_NOTIFICATION
                "AUTO_ANSWER_ON" -> ActionCommand.AUTO_ANSWER_ON
                "AUTO_ANSWER_OFF" -> ActionCommand.AUTO_ANSWER_OFF
                "AUTO_REPLY_ON" -> ActionCommand.AUTO_REPLY_ON
                "AUTO_REPLY_OFF" -> ActionCommand.AUTO_REPLY_OFF
                "AUTO_READ_MSG_ON" -> ActionCommand.AUTO_READ_MSG_ON
                "AUTO_READ_MSG_OFF" -> ActionCommand.AUTO_READ_MSG_OFF
                "CALL_AUTO_REPLY_ON" -> ActionCommand.CALL_AUTO_REPLY_ON
                "CALL_AUTO_REPLY_OFF" -> ActionCommand.CALL_AUTO_REPLY_OFF
                "BG_VOICE_ON" -> ActionCommand.BG_VOICE_ON
                "BG_VOICE_OFF" -> ActionCommand.BG_VOICE_OFF
                "LOCAL_API_ON" -> ActionCommand.LOCAL_API_ON
                "LOCAL_API_OFF" -> ActionCommand.LOCAL_API_OFF
                "SYSTEM_REPORT" -> ActionCommand.SYSTEM_REPORT
                "STORAGE_INFO" -> ActionCommand.STORAGE_INFO
                "LIST_INSTALLED_APPS" -> ActionCommand.LIST_INSTALLED_APPS
                "OPEN_URL" -> ActionCommand.OPEN_URL
                "WEB_SEARCH" -> ActionCommand.WEB_SEARCH
                "CLIPBOARD_COPY" -> ActionCommand.CLIPBOARD_COPY
                "CLIPBOARD_READ" -> ActionCommand.CLIPBOARD_READ
                "DEVICE_MODE_FOCUS" -> ActionCommand.DEVICE_MODE_FOCUS
                "DEVICE_MODE_SLEEP" -> ActionCommand.DEVICE_MODE_SLEEP
                "DEVICE_MODE_DRIVING" -> ActionCommand.DEVICE_MODE_DRIVING
                "DEVICE_MODE_MEETING" -> ActionCommand.DEVICE_MODE_MEETING
                "YOUTUBE_SEARCH" -> ActionCommand.YOUTUBE_SEARCH
                "NAVIGATE_MAPS" -> ActionCommand.NAVIGATE_MAPS
                "CHECK_APP_UPDATE" -> ActionCommand.CHECK_APP_UPDATE
                "INSTALL_APP_UPDATE" -> ActionCommand.INSTALL_APP_UPDATE
                "MOBILE_DATA_ON" -> ActionCommand.MOBILE_DATA_ON
                "MOBILE_DATA_OFF" -> ActionCommand.MOBILE_DATA_OFF
                "LOCATION_ON" -> ActionCommand.LOCATION_ON
                "LOCATION_OFF" -> ActionCommand.LOCATION_OFF
                "HOTSPOT_ON" -> ActionCommand.HOTSPOT_ON
                "HOTSPOT_OFF" -> ActionCommand.HOTSPOT_OFF
                "AIRPLANE_ON" -> ActionCommand.AIRPLANE_ON
                "AIRPLANE_OFF" -> ActionCommand.AIRPLANE_OFF
                "DARK_MODE_ON" -> ActionCommand.DARK_MODE_ON
                "DARK_MODE_OFF" -> ActionCommand.DARK_MODE_OFF
                "BATTERY_SAVER_ON" -> ActionCommand.BATTERY_SAVER_ON
                "BATTERY_SAVER_OFF" -> ActionCommand.BATTERY_SAVER_OFF
                "AUTO_BRIGHTNESS_ON" -> ActionCommand.AUTO_BRIGHTNESS_ON
                "AUTO_BRIGHTNESS_OFF" -> ActionCommand.AUTO_BRIGHTNESS_OFF
                "OPEN_DEVICE_SETTING" -> ActionCommand.OPEN_DEVICE_SETTING
                "TOGGLE_SCREEN_SWITCH" -> ActionCommand.TOGGLE_SCREEN_SWITCH
                "TAP_SCREEN_INDEX" -> ActionCommand.TAP_SCREEN_INDEX
                "APP_SEARCH_IN_SCREEN" -> ActionCommand.APP_SEARCH_IN_SCREEN
                "SUBMIT_SCREEN_INPUT" -> ActionCommand.SUBMIT_SCREEN_INPUT
                "CONFIRM_PENDING_ACTION" -> ActionCommand.CONFIRM_PENDING_ACTION
                "CANCEL_PENDING_ACTION" -> ActionCommand.CANCEL_PENDING_ACTION
                "SELECT_CONTACT_OPTION" -> ActionCommand.SELECT_CONTACT_OPTION
                "SUPPLY_DRAFT_BODY" -> ActionCommand.SUPPLY_DRAFT_BODY
                "FLOATING_BUBBLE_ON" -> ActionCommand.FLOATING_BUBBLE_ON
                "FLOATING_BUBBLE_OFF" -> ActionCommand.FLOATING_BUBBLE_OFF
                "OPEN_CAMERA" -> ActionCommand.OPEN_CAMERA
                "OPEN_GALLERY" -> ActionCommand.OPEN_GALLERY
                "OPEN_SETTINGS" -> ActionCommand.OPEN_SETTINGS
                "OPEN_MAPS" -> ActionCommand.OPEN_MAPS
                "OPEN_PLAYSTORE" -> ActionCommand.OPEN_PLAYSTORE
                "OPEN_CALCULATOR" -> ActionCommand.OPEN_CALCULATOR
                else -> ActionCommand.NONE
            }
        }
    }

    private suspend fun initPython() = withContext(Dispatchers.IO) {
        if (!isInitialized) {
            try {
                ensurePythonStarted(context)
                val py = Python.getInstance()
                val module = py.getModule("VANIE_ENHANCED")
                vanieEnginePy = module.get("vanie_engine")
                isInitialized = vanieEnginePy != null
                Log.d("VaniePythonBridge", "Python engine and VANIE_ENHANCED module initialized successfully.")
            } catch (e: Throwable) {
                Log.e("VaniePythonBridge", "Python Bridge init failed: ${e.message}", e)
                isInitialized = false
            }
        }
    }

    suspend fun processWithPython(input: String): NlpResult = withContext(Dispatchers.IO) {
        if (!isInitialized || vanieEnginePy == null) {
            initPython()
        }

        try {
            val pyResult = vanieEnginePy?.callAttr("generate_response", input)
            if (pyResult != null) {
                val responseText = pyResult.callAttr("get", "response")?.toString() ?: "I processed your request offline."
                val intentStr = pyResult.callAttr("get", "intent")?.toString() ?: "general"
                val actionTag = pyResult.callAttr("get", "action")?.toString() ?: ""
                val sentimentStr = pyResult.callAttr("get", "sentiment")?.toString() ?: "neutral"
                val intentConf = pyResult.callAttr("get", "intent_confidence")?.toDegreeFloat() ?: 0.9f
                val sentimentConf = pyResult.callAttr("get", "sentiment_confidence")?.toDegreeFloat() ?: 0.9f
                val pyTarget = pyResult.callAttr("get", "target_name")?.toString()?.takeIf { it.isNotBlank() && it != "None" }
                val pyMessage = pyResult.callAttr("get", "message_body")?.toString()?.takeIf { it.isNotBlank() && it != "None" }

                val actionCmd = mapActionTagToEnum(actionTag, intentStr, input)
                if (actionCmd == ActionCommand.NONE) {
                    val kotlinCheck = nlpFallbackEngine.processMessage(input)
                    if (kotlinCheck.actionCommand != ActionCommand.NONE) {
                        return@withContext kotlinCheck
                    }
                }
                val targetName = pyTarget ?: extractTargetName(input)
                val messageBody = pyMessage ?: extractMessageBody(input)

                NlpResult(
                    intent = intentStr,
                    confidence = intentConf,
                    sentiment = sentimentStr,
                    sentimentConfidence = sentimentConf,
                    responseText = responseText,
                    actionCommand = actionCmd,
                    targetName = targetName,
                    messageBody = messageBody
                )
            } else {
                fallbackResult(input)
            }
        } catch (e: Throwable) {
            Log.e("VaniePythonBridge", "Error executing python processWithPython: ${e.message}", e)
            fallbackResult(input)
        }
    }

    private fun PyObject.toDegreeFloat(): Float {
        return try {
            this.toFloat()
        } catch (e: Exception) {
            0.9f
        }
    }

    private fun mapActionTagToEnum(actionTag: String, intentStr: String, rawInput: String): ActionCommand {
        val exact = resolveExactActionTag(actionTag)
        if (exact != ActionCommand.NONE) return exact

        val lower = rawInput.lowercase()
        return when {
            lower == "send it" || lower == "bhej do" || lower == "confirm send" || lower == "yes send" || lower == "ha bhej do" -> ActionCommand.CONFIRM_SEND_DRAFT
            lower.contains("cancel draft") || lower == "mat bhejo" || lower == "dont send" -> ActionCommand.CANCEL_DRAFT
            lower.contains("torch off") || lower.contains("flashlight off") || lower.contains("flash off") || lower.contains("turn off flashlight") || lower.contains("लाइट बंद") || lower.contains("टॉर्च बंद") || intentStr == "torch_off" -> ActionCommand.TORCH_OFF
            lower.contains("torch on") || lower.contains("flashlight on") || lower.contains("flash on") || lower.contains("turn on flashlight") || lower.contains("लाइट चालू") || lower.contains("टॉर्च चालू") || intentStr == "torch_on" -> ActionCommand.TORCH_ON
            lower.contains("wifi on") || lower.contains("turn on wifi") || lower.contains("enable wifi") || lower.contains("वाईफाई चालू") -> ActionCommand.WIFI_ON
            lower.contains("wifi off") || lower.contains("turn off wifi") || lower.contains("disable wifi") || lower.contains("वाईफाई बंद") -> ActionCommand.WIFI_OFF
            lower.contains("dark mode on") || lower.contains("enable dark mode") -> ActionCommand.DARK_MODE_ON
            lower.contains("dark mode off") || lower.contains("disable dark mode") -> ActionCommand.DARK_MODE_OFF
            lower.contains("battery saver on") || lower.contains("enable battery saver") -> ActionCommand.BATTERY_SAVER_ON
            lower.contains("battery saver off") || lower.contains("disable battery saver") -> ActionCommand.BATTERY_SAVER_OFF
            lower.contains("auto brightness on") || lower.contains("enable auto brightness") -> ActionCommand.AUTO_BRIGHTNESS_ON
            lower.contains("auto brightness off") || lower.contains("disable auto brightness") -> ActionCommand.AUTO_BRIGHTNESS_OFF
            lower.contains("mobile data on") || lower.contains("data on") -> ActionCommand.MOBILE_DATA_ON
            lower.contains("mobile data off") || lower.contains("data off") -> ActionCommand.MOBILE_DATA_OFF
            lower.contains("hotspot on") || lower.contains("turn on hotspot") -> ActionCommand.HOTSPOT_ON
            lower.contains("hotspot off") || lower.contains("turn off hotspot") -> ActionCommand.HOTSPOT_OFF
            lower.contains("airplane mode on") || lower.contains("flight mode on") -> ActionCommand.AIRPLANE_ON
            lower.contains("airplane mode off") || lower.contains("flight mode off") -> ActionCommand.AIRPLANE_OFF
            lower.contains("hotspot") || lower.contains("tethering") -> ActionCommand.HOTSPOT_SETTINGS
            lower.contains("airplane mode") || lower.contains("flight mode") -> ActionCommand.AIRPLANE_SETTINGS
            lower.contains("quick settings") || lower.contains("control panel") -> ActionCommand.QUICK_SETTINGS
            lower.contains("screenshot") -> ActionCommand.TAKE_SCREENSHOT
            lower.contains("lock screen") || lower.contains("lock phone") -> ActionCommand.LOCK_SCREEN
            lower.contains("bluetooth on") || lower.contains("turn on bluetooth") || lower.contains("ब्लूटूथ चालू") -> ActionCommand.BLUETOOTH_ON
            lower.contains("bluetooth off") || lower.contains("turn off bluetooth") || lower.contains("ब्लूटूथ बंद") -> ActionCommand.BLUETOOTH_OFF
            lower.contains("dnd on") || lower.contains("do not disturb on") || lower.contains("डीएनडी चालू") -> ActionCommand.DND_ON
            lower.contains("dnd off") || lower.contains("do not disturb off") || lower.contains("डीएनडी बंद") -> ActionCommand.DND_OFF
            lower.contains("silent mode") || lower.contains("phone silent") || lower.contains("साइलेंट करो") -> ActionCommand.MODE_SILENT
            lower.contains("vibrate mode") || lower.contains("phone vibrate") || lower.contains("वाइब्रेट करो") -> ActionCommand.MODE_VIBRATE
            lower.contains("ring mode") || lower.contains("normal mode") || lower.contains("रिंगर ऑन") -> ActionCommand.MODE_RING
            lower.contains("volume up") || lower.contains("increase volume") || lower.contains("volume badhao") -> ActionCommand.VOLUME_UP
            lower.contains("volume down") || lower.contains("decrease volume") || lower.contains("volume kam") -> ActionCommand.VOLUME_DOWN
            lower.contains("kiska call") || lower.contains("whose call") || lower.contains("who is calling") || lower.contains("caller name") -> ActionCommand.CALLER_INFO
            lower.contains("unmute call") || lower.contains("unmute mic") -> ActionCommand.UNMUTE_CALL
            lower.contains("mute call") || lower.contains("silence call") || lower.contains("silence ringer") -> ActionCommand.MUTE_CALL
            lower.contains("kiska message") || lower.contains("whose message") || lower.contains("who messaged") -> ActionCommand.MESSAGE_SENDER_INFO
            lower.contains("dismiss notification") || lower.contains("clear notification") -> ActionCommand.DISMISS_NOTIFICATIONS
            lower.contains("update vanie") || lower.contains("update app") || lower.contains("install update") || lower.contains("download update") -> ActionCommand.INSTALL_APP_UPDATE
            lower.contains("check update") || lower.contains("check for update") -> ActionCommand.CHECK_APP_UPDATE
            lower.contains("mute") -> ActionCommand.VOLUME_MUTE
            lower.contains("network type") || lower.contains("sim info") || lower.contains("operator") -> ActionCommand.GET_NETWORK_INFO
            lower.contains("battery percentage") || lower.contains("kitni charge") || lower.contains("power status") -> ActionCommand.GET_DETAILED_BATTERY
            lower.contains("whatsapp call") || lower.contains("call on whatsapp") || lower.contains("whatsapp se call") -> ActionCommand.SEND_WHATSAPP_CALL
            lower.contains("open ") || lower.startsWith("launch ") || lower.contains("खोलो") || lower.contains("kholo") -> ActionCommand.LAUNCH_APP
            lower.contains("call ") || lower.contains("dial ") || lower.contains("कॉल करो") || lower.contains("फोन करो") || intentStr == "make_call" -> ActionCommand.MAKE_CALL
            lower.contains("text ") || lower.contains("sms ") || lower.contains("send text") || lower.contains("मैसेज करो") || intentStr == "send_sms" -> ActionCommand.SEND_SMS
            lower.contains("whatsapp ") || lower.contains("send whatsapp") || lower.contains("व्हाट्सएप करो") || intentStr == "send_whatsapp" -> ActionCommand.SEND_WHATSAPP
            lower.contains("pickup call") || lower.contains("pick call") || lower.contains("answer call") || lower.contains("कॉल उठाओ") || intentStr == "answer_call" -> ActionCommand.ANSWER_CALL
            lower.contains("cut call") || lower.contains("disconnect call") || lower.contains("hangup") || lower.contains("reject call") || lower.contains("कॉल काटो") || intentStr == "reject_call" -> ActionCommand.REJECT_CALL
            lower.contains("brightness") || lower.contains("screen light") || lower.contains("ब्राइटनेस") -> ActionCommand.BRIGHTNESS
            lower.contains("alarm") || lower.contains("अलार्म") -> ActionCommand.SET_ALARM
            lower.contains("timer") -> ActionCommand.SET_TIMER
            lower.contains("battery") || lower.contains("charge") || lower.contains("बैटरी") -> ActionCommand.BATTERY
            lower.contains("notification") || lower.contains("read messages") || lower.contains("unread") -> ActionCommand.NOTIFICATION_READ
            else -> ActionCommand.NONE
        }
    }

    private fun extractTargetName(input: String): String? {
        val lower = input.lowercase().trim()
        if (lower.startsWith("open ")) {
            return lower.removePrefix("open ").trim().takeIf { it.isNotBlank() }
        }
        if (lower.startsWith("launch ")) {
            return lower.removePrefix("launch ").trim().takeIf { it.isNotBlank() }
        }
        val parts = input.split(Regex("(?i)\\b(to|for|call|dial|whatsapp call|whatsapp|text|send|open|launch|on whatsapp|in whatsapp)\\b"), 2)
        if (parts.size > 1) {
            val candidate = parts[1].split(Regex("(?i)\\b(saying|message|that|text|ko)\\b"), 2)[0].trim()
            if (candidate.isNotBlank()) return candidate
        }
        return null
    }

    private fun extractMessageBody(input: String): String? {
        val parts = input.split(Regex("(?i)\\b(saying|message|that|text)\\b"), 2)
        return if (parts.size > 1 && parts[1].isNotBlank()) parts[1].trim() else null
    }

    fun inferActionCommand(input: String): ActionCommand {
        return nlpFallbackEngine.processMessage(input).actionCommand
    }

    private fun fallbackResult(input: String): NlpResult {
        return nlpFallbackEngine.processMessage(input)
    }
}
