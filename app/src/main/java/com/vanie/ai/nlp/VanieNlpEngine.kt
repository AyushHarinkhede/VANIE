package com.vanie.ai.nlp

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.InputStreamReader
import java.util.regex.Pattern
import kotlin.math.min
import kotlin.random.Random
import com.vanie.ai.brain.OfflineChatTopic
import com.vanie.ai.brain.VanieOfflineChatEngine
import com.vanie.ai.control.VanieAlarmState
import com.vanie.ai.control.VanieStopwatch
import com.vanie.ai.control.VanieTaskManager
import com.vanie.ai.telephony.PendingStep
import com.vanie.ai.telephony.VanieContactMatcher
import com.vanie.ai.telephony.VaniePendingActionStore

data class NlpResult(
    val intent: String,
    val confidence: Float,
    val sentiment: String,
    val sentimentConfidence: Float,
    val responseText: String,
    val actionCommand: ActionCommand = ActionCommand.NONE,
    val targetName: String? = null,
    val messageBody: String? = null
)

enum class ActionCommand {
    NONE,
    TORCH_ON,
    TORCH_OFF,
    WIFI_ON,
    WIFI_OFF,
    INTERNET_PANEL,
    HOTSPOT_SETTINGS,
    AIRPLANE_SETTINGS,
    BLUETOOTH_ON,
    BLUETOOTH_OFF,
    DND_ON,
    DND_OFF,
    MODE_SILENT,
    MODE_VIBRATE,
    MODE_RING,
    MAKE_CALL,
    CALLER_INFO,
    MUTE_CALL,
    UNMUTE_CALL,
    SEND_SMS,
    SEND_WHATSAPP,
    SEND_WHATSAPP_CALL,
    CONFIRM_SEND_DRAFT,
    CANCEL_DRAFT,
    ANSWER_CALL,
    REJECT_CALL,
    BRIGHTNESS,
    ALARM,
    BATTERY,
    GET_DETAILED_BATTERY,
    GET_NETWORK_INFO,
    LOCATION_INFO,
    NOTIFICATION_READ,
    MESSAGE_SENDER_INFO,
    DISMISS_NOTIFICATIONS,
    LAUNCH_APP,
    VOLUME_UP,
    VOLUME_DOWN,
    VOLUME_MUTE,
    SET_VOLUME,
    OPEN_CAMERA,
    OPEN_GALLERY,
    OPEN_SETTINGS,
    OPEN_MAPS,
    OPEN_PLAYSTORE,
    OPEN_CALCULATOR,
    SET_ALARM,
    CONFIRM_ALARM_AM,
    CONFIRM_ALARM_PM,
    SET_TIMER,
    START_STOPWATCH,
    PAUSE_STOPWATCH,
    RESET_STOPWATCH,
    ADD_TASK,
    SHOW_TASKS,
    CLEAR_TASKS,
    QUICK_SETTINGS,
    NOTIFICATIONS_PANEL,
    TAKE_SCREENSHOT,
    LOCK_SCREEN,
    GO_HOME,
    GO_BACK,
    RECENTS,
    POWER_DIALOG,
    SPLIT_SCREEN,
    SCROLL_DOWN,
    SCROLL_UP,
    SWIPE_LEFT,
    SWIPE_RIGHT,
    TAP_TEXT,
    LONG_PRESS_TEXT,
    SCROLL_TO_TAP,
    TYPE_TEXT,
    READ_SCREEN,
    WAIT_MS,
    MEDIA_PLAY_PAUSE,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,
    ROTATE_ON,
    ROTATE_OFF,
    SPEAKER_ON,
    SPEAKER_OFF,
    REPLY_NOTIFICATION,
    AUTO_ANSWER_ON,
    AUTO_ANSWER_OFF,
    AUTO_REPLY_ON,
    AUTO_REPLY_OFF,
    AUTO_READ_MSG_ON,
    AUTO_READ_MSG_OFF,
    CALL_AUTO_REPLY_ON,
    CALL_AUTO_REPLY_OFF,
    BG_VOICE_ON,
    BG_VOICE_OFF,
    LOCAL_API_ON,
    LOCAL_API_OFF,
    SYSTEM_REPORT,
    STORAGE_INFO,
    LIST_INSTALLED_APPS,
    OPEN_URL,
    WEB_SEARCH,
    CLIPBOARD_COPY,
    CLIPBOARD_READ,
    DEVICE_MODE_FOCUS,
    DEVICE_MODE_SLEEP,
    DEVICE_MODE_DRIVING,
    DEVICE_MODE_MEETING,
    YOUTUBE_SEARCH,
    NAVIGATE_MAPS,
    CHECK_APP_UPDATE,
    INSTALL_APP_UPDATE,
    MOBILE_DATA_ON,
    MOBILE_DATA_OFF,
    LOCATION_ON,
    LOCATION_OFF,
    HOTSPOT_ON,
    HOTSPOT_OFF,
    AIRPLANE_ON,
    AIRPLANE_OFF,
    DARK_MODE_ON,
    DARK_MODE_OFF,
    BATTERY_SAVER_ON,
    BATTERY_SAVER_OFF,
    AUTO_BRIGHTNESS_ON,
    AUTO_BRIGHTNESS_OFF,
    OPEN_DEVICE_SETTING,
    TOGGLE_SCREEN_SWITCH,
    TAP_SCREEN_INDEX,
    APP_SEARCH_IN_SCREEN,
    SUBMIT_SCREEN_INPUT,
    CONFIRM_PENDING_ACTION,
    CANCEL_PENDING_ACTION,
    SELECT_CONTACT_OPTION,
    SUPPLY_DRAFT_BODY,
    FLOATING_BUBBLE_ON,
    FLOATING_BUBBLE_OFF
}

class VanieNlpEngine(private val context: Context) {

    var activePersona: String = "default"
    private val intentPatterns = mutableMapOf<String, Pattern>()
    private val positiveWords = mutableMapOf<String, Int>()
    private val negativeWords = mutableMapOf<String, Int>()
    private val jokes = mutableListOf<String>()
    private val riddles = mutableListOf<Pair<String, String>>()
    private val quotes = mutableListOf<String>()
    private val facts = mutableListOf<String>()

    init {
        loadDataset()
    }

    private fun loadDataset() {
        try {
            val jsonObject = context.assets.open("vanie_dataset.json").use { inputStream ->
                InputStreamReader(inputStream, "UTF-8").use { reader ->
                    Gson().fromJson(reader, JsonObject::class.java)
                }
            } ?: return

            if (jsonObject.has("intents")) {
                val intentsObj = jsonObject.getAsJsonObject("intents")
                intentsObj.entrySet().forEach { (intentKey, patternElement) ->
                    intentPatterns[intentKey] = Pattern.compile(
                        patternElement.asString,
                        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE or Pattern.UNICODE_CHARACTER_CLASS
                    )
                }
            }

            if (jsonObject.has("jokes")) {
                jsonObject.getAsJsonArray("jokes").forEach { item ->
                    val obj = item.asJsonObject
                    if (obj.has("joke")) jokes.add(obj.get("joke").asString)
                }
            }

            if (jsonObject.has("riddles")) {
                jsonObject.getAsJsonArray("riddles").forEach { item ->
                    val obj = item.asJsonObject
                    if (obj.has("riddle") && obj.has("answer")) {
                        riddles.add(Pair(obj.get("riddle").asString, obj.get("answer").asString))
                    }
                }
            }

            if (jsonObject.has("quotes")) {
                jsonObject.getAsJsonArray("quotes").forEach { quotes.add(it.asString) }
            }

            if (jsonObject.has("facts")) {
                jsonObject.getAsJsonArray("facts").forEach { facts.add(it.asString) }
            }

            if (jsonObject.has("sentiment")) {
                val sentObj = jsonObject.getAsJsonObject("sentiment")
                if (sentObj.has("positive")) {
                    sentObj.getAsJsonObject("positive").entrySet().forEach { (word, weight) ->
                        positiveWords[word.lowercase()] = weight.asInt
                    }
                }
                if (sentObj.has("negative")) {
                    sentObj.getAsJsonObject("negative").entrySet().forEach { (word, weight) ->
                        negativeWords[word.lowercase()] = weight.asInt
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun processMessage(input: String): NlpResult {
        val cleanInput = input.trim()
        if (cleanInput.isEmpty()) {
            return NlpResult(
                intent = "general",
                confidence = 0f,
                sentiment = "neutral",
                sentimentConfidence = 0.5f,
                responseText = "Please enter a message or command."
            )
        }

        val lower = cleanInput.lowercase()
        var bestIntent = "general"

        // 0. Pending Call / Message Confirmation, Contact Disambiguation & Draft Body Capture
        val activePending = VaniePendingActionStore.getActive()
        if (activePending != null) {
            if (VanieContactMatcher.isRejectPhrase(cleanInput)) {
                return NlpResult(
                    intent = "cancel_pending_action",
                    confidence = 1.0f,
                    sentiment = "neutral",
                    sentimentConfidence = 0.9f,
                    responseText = "Cancelling pending action...",
                    actionCommand = ActionCommand.CANCEL_PENDING_ACTION
                )
            }
            if (activePending.step == PendingStep.AWAITING_FINAL_CONFIRM &&
                VanieContactMatcher.isConfirmPhrase(cleanInput)
            ) {
                return NlpResult(
                    intent = "confirm_pending_action",
                    confidence = 1.0f,
                    sentiment = "positive",
                    sentimentConfidence = 0.95f,
                    responseText = "Confirmed. Executing now...",
                    actionCommand = ActionCommand.CONFIRM_PENDING_ACTION
                )
            }
            if (activePending.step == PendingStep.AWAITING_CONTACT_CHOICE) {
                val chosen = VanieContactMatcher.parseSpokenCandidateChoice(cleanInput, activePending.candidates)
                if (chosen != null || Regex("^(?:option|number|no\\.?\\s*)?[1-9]$").matches(lower) ||
                    cleanInput.length <= 42 && !lower.startsWith("what ") && !lower.startsWith("who ")
                ) {
                    return NlpResult(
                        intent = "select_contact_option",
                        confidence = 0.98f,
                        sentiment = "neutral",
                        sentimentConfidence = 0.9f,
                        responseText = "Selecting contact...",
                        actionCommand = ActionCommand.SELECT_CONTACT_OPTION,
                        targetName = cleanInput
                    )
                }
            }
            if (activePending.step == PendingStep.AWAITING_MESSAGE_BODY) {
                return NlpResult(
                    intent = "supply_draft_body",
                    confidence = 0.98f,
                    sentiment = "neutral",
                    sentimentConfidence = 0.9f,
                    responseText = "Preparing message text...",
                    actionCommand = ActionCommand.SUPPLY_DRAFT_BODY,
                    targetName = activePending.selectedContact?.name,
                    messageBody = cleanInput
                )
            }
        }

        // 1. Math Calculation Check
        val mathMatch = Regex("(\\d+\\.?\\d*)\\s*([+\\-*/])\\s*(\\d+\\.?\\d*)").find(cleanInput)
        if (mathMatch != null) {
            val num1 = mathMatch.groupValues[1].toDoubleOrNull() ?: 0.0
            val op = mathMatch.groupValues[2]
            val num2 = mathMatch.groupValues[3].toDoubleOrNull() ?: 0.0
            val calcResult = when (op) {
                "+" -> num1 + num2
                "-" -> num1 - num2
                "*" -> num1 * num2
                "/" -> if (num2 != 0.0) num1 / num2 else Double.NaN
                else -> 0.0
            }
            val resText = if (calcResult.isNaN()) "Cannot divide by zero!" else "Result: $num1 $op $num2 = $calcResult"
            return NlpResult(
                intent = "math",
                confidence = 1.0f,
                sentiment = "neutral",
                sentimentConfidence = 0.9f,
                responseText = resText,
                actionCommand = ActionCommand.NONE
            )
        }

        // 2. Draft Send Confirmation / Cancellation Check
        if (lower == "send it" || lower == "bhej do" || lower == "confirm send" || lower == "yes send" || lower == "ha bhej do" || lower == "haan bhej do" || lower == "send") {
            return NlpResult(
                intent = "confirm_send",
                confidence = 1.0f,
                sentiment = "positive",
                sentimentConfidence = 0.9f,
                responseText = "Sending queued draft message...",
                actionCommand = ActionCommand.CONFIRM_SEND_DRAFT
            )
        }
        if (lower.contains("cancel draft") || lower == "mat bhejo" || lower == "cancel message" || lower == "dont send") {
            return NlpResult(
                intent = "cancel_draft",
                confidence = 1.0f,
                sentiment = "neutral",
                sentimentConfidence = 0.9f,
                responseText = "Cancelling draft message...",
                actionCommand = ActionCommand.CANCEL_DRAFT
            )
        }

        val isQuestion = Regex("(?i)^(?:who|who's|what|what's|why|how|when|where|which|explain|define)\\b").containsMatchIn(cleanInput) ||
            Regex("(?i)\\b(?:kaun hai|kya hai|kya hota|kyun|kaise|ke baare mein|full form|matlab)\\b").containsMatchIn(lower) ||
            cleanInput.endsWith("?")

        // 3. Multi-Variation Natural Language Intent Matcher
        when {
            // Brightness vs Auto-Brightness vs Torch / Flashlight variations
            !isQuestion && Regex("\\b(auto brightness|adaptive brightness).*\\b(on|enable|start|chalu)\\b|\\b(turn on|enable)\\s+(?:auto|adaptive)\\s+brightness\\b").containsMatchIn(lower) -> bestIntent = "auto_brightness_on"
            !isQuestion && Regex("\\b(auto brightness|adaptive brightness).*\\b(off|disable|stop|band)\\b|\\b(turn off|disable)\\s+(?:auto|adaptive)\\s+brightness\\b").containsMatchIn(lower) -> bestIntent = "auto_brightness_off"
            lower.contains("brightness") || lower.contains("screen light") || lower.contains("brighten") -> bestIntent = "brightness"

            lower.contains("torch off") || lower.contains("flashlight off") || lower.contains("flash off") ||
            lower.contains("light off") || lower.contains("turn off torch") || lower.contains("turn off flashlight") ||
            lower.contains("disable torch") || lower.contains("batti bujha") || lower.contains("batti off") ||
            lower.contains("torch band") || lower.contains("light band") || lower.contains("flash band") -> bestIntent = "torch_off"

            lower.contains("torch on") || lower.contains("flashlight on") || lower.contains("flash on") ||
            lower.contains("light on") || lower.contains("turn on torch") || lower.contains("turn on flashlight") ||
            lower.contains("enable torch") || lower.contains("light up") || lower.contains("batti jalao") ||
            lower.contains("batti on") || lower.contains("torch chalu") || lower.contains("light chalu") ||
            lower.contains("flash chalu") || lower.contains("light start") -> bestIntent = "torch_on"

            // Dark Mode & Battery Saver
            !isQuestion && Regex("\\b(?:dark mode|dark theme)\\b.*\\b(on|enable|start|chalu)\\b|\\b(?:turn on|enable|switch on|set)\\s+(?:dark mode|dark theme)\\b").containsMatchIn(lower) -> bestIntent = "dark_mode_on"
            !isQuestion && Regex("\\b(?:dark mode|dark theme|night mode)\\b.*\\b(off|disable|stop|band)\\b|\\b(?:turn off|disable|switch off)\\s+(?:dark mode|dark theme|night mode)\\b").containsMatchIn(lower) -> bestIntent = "dark_mode_off"
            !isQuestion && Regex("\\b(?:battery saver|power saving|power saver|low power mode)\\b.*\\b(on|enable|start|chalu)\\b|\\b(?:turn on|enable|switch on)\\s+(?:battery saver|power saving|power saver)\\b").containsMatchIn(lower) -> bestIntent = "battery_saver_on"
            !isQuestion && Regex("\\b(?:battery saver|power saving|power saver|low power mode)\\b.*\\b(off|disable|stop|band)\\b|\\b(?:turn off|disable|switch off)\\s+(?:battery saver|power saving|power saver)\\b").containsMatchIn(lower) -> bestIntent = "battery_saver_off"

            // WiFi, Mobile Data, Hotspot, Airplane & Location Toggles/Panels
            !isQuestion && Regex("\\b(?:hotspot|tethering)\\b.*\\b(on|enable|start|chalu)\\b|\\b(?:turn on|enable|switch on)\\s+(?:mobile\\s+)?hotspot\\b").containsMatchIn(lower) -> bestIntent = "hotspot_on"
            !isQuestion && Regex("\\b(?:hotspot|tethering)\\b.*\\b(off|disable|stop|band)\\b|\\b(?:turn off|disable|switch off)\\s+(?:mobile\\s+)?hotspot\\b").containsMatchIn(lower) -> bestIntent = "hotspot_off"
            lower.contains("hotspot") || lower.contains("tethering") -> bestIntent = "hotspot_settings"

            !isQuestion && Regex("\\b(?:airplane mode|flight mode|aeroplane mode)\\b.*\\b(on|enable|start|chalu)\\b|\\b(?:turn on|enable|switch on)\\s+(?:airplane|flight|aeroplane)\\s+mode\\b").containsMatchIn(lower) -> bestIntent = "airplane_on"
            !isQuestion && Regex("\\b(?:airplane mode|flight mode|aeroplane mode)\\b.*\\b(off|disable|stop|band)\\b|\\b(?:turn off|disable|switch off)\\s+(?:airplane|flight|aeroplane)\\s+mode\\b").containsMatchIn(lower) -> bestIntent = "airplane_off"
            lower.contains("airplane mode") || lower.contains("flight mode") || lower.contains("aeroplane mode") -> bestIntent = "airplane_settings"

            !isQuestion && Regex("\\b(?:mobile data|cellular data|data|net|internet)\\b.*\\b(on|enable|start|chalu)\\b|\\b(?:turn on|enable|switch on)\\s+(?:mobile\\s+|cellular\\s+)?data\\b").containsMatchIn(lower) -> bestIntent = "mobile_data_on"
            !isQuestion && Regex("\\b(?:mobile data|cellular data|data|net|internet)\\b.*\\b(off|disable|stop|band)\\b|\\b(?:turn off|disable|switch off)\\s+(?:mobile\\s+|cellular\\s+)?data\\b").containsMatchIn(lower) -> bestIntent = "mobile_data_off"
            lower.contains("internet panel") -> bestIntent = "internet_panel"

            !isQuestion && Regex("\\b(?:location|gps)\\b.*\\b(on|enable|start|chalu)\\b|\\b(?:turn on|enable|switch on)\\s+(?:location|gps)\\b").containsMatchIn(lower) -> bestIntent = "location_on"
            !isQuestion && Regex("\\b(?:location|gps)\\b.*\\b(off|disable|stop|band)\\b|\\b(?:turn off|disable|switch off)\\s+(?:location|gps)\\b").containsMatchIn(lower) -> bestIntent = "location_off"

            lower.contains("wifi on") || lower.contains("turn on wifi") || lower.contains("enable wifi") ||
            lower.contains("wifi chalu") || lower.contains("wifi start") || lower.contains("connect wifi") -> bestIntent = "wifi_on"

            lower.contains("wifi off") || lower.contains("turn off wifi") || lower.contains("disable wifi") ||
            lower.contains("wifi band") -> bestIntent = "wifi_off"

            // Open Specific Android Device Settings Screens
            !isQuestion && Regex("^(?:open|show|go to)\\s+(?:the\\s+)?(wifi|bluetooth|network|sim|mobile data|cellular|data usage|hotspot|airplane|nfc|vpn|cast|wireless display|display|screen|night light|eye comfort|sound|volume|ringtone|battery|power|apps|app manager|default apps|notification|storage|security|privacy|location|gps|accessibility|developer|developer options|about phone|device info|date|time|language|keyboard|biometric|fingerprint|accounts|sync|system update)(?:\\s+settings|\\s+options|\\s+menu)?$").containsMatchIn(lower) -> bestIntent = "open_device_setting"

            // System Control Panel / Accessibility Actions
            lower.contains("quick settings") || lower.contains("control panel") || lower.contains("control center") -> bestIntent = "quick_settings"
            lower.contains("notification panel") || lower.contains("open notification") || lower.contains("notification shade") -> bestIntent = "notifications_panel"
            lower.contains("screenshot") || lower.contains("screen capture") -> bestIntent = "take_screenshot"
            lower.contains("lock screen") || lower.contains("lock phone") || lower.contains("screen lock") -> bestIntent = "lock_screen"
            lower == "go home" || lower == "home screen" -> bestIntent = "go_home"
            lower == "go back" || lower == "back jao" || lower == "navigate back" -> bestIntent = "go_back"
            lower.contains("recent apps") || lower == "recents" || lower.contains("app switcher") -> bestIntent = "recents"
            lower.contains("power menu") || lower.contains("power dialog") -> bestIntent = "power_dialog"
            lower.contains("split screen") || lower.contains("split window") -> bestIntent = "split_screen"
            lower.contains("scroll down") || lower.contains("niche scroll") -> bestIntent = "scroll_down"
            lower.contains("scroll up") || lower.contains("upar scroll") -> bestIntent = "scroll_up"
            lower.contains("swipe left") || lower.contains("left swipe") -> bestIntent = "swipe_left"
            lower.contains("swipe right") || lower.contains("right swipe") -> bestIntent = "swipe_right"
            lower.contains("read screen") || lower.contains("inspect screen") || lower.contains("screen padho") ||
                lower.contains("screen par kya hai") || lower.contains("what is on screen") || lower.contains("kya options hain") -> bestIntent = "read_screen"
            !isQuestion && Regex("^(?:tap|click|press|select|choose|open)\\s+(?:item|option|number|no\\.?)?\\s*#?\\d+$|^(?:tap|click|press|select|choose)\\s+(?:the\\s+)?(?:first|second|third|fourth|fifth|1st|2nd|3rd|4th|5th|pehla|pahla|dusra|doosra|tisra|teesra|chautha|panchva)(?:\\s+(?:option|item|button|one|wala))?$").containsMatchIn(lower) -> bestIntent = "tap_screen_index"
            !isQuestion && !lower.startsWith("search web ") && !lower.startsWith("google search ") &&
                (lower.startsWith("search inside ") || lower.startsWith("search in app ") || lower.startsWith("in app search ") ||
                    lower.startsWith("search for ") || lower.startsWith("search ") || lower.endsWith(" search karo")) -> bestIntent = "app_search_in_screen"
            !isQuestion && Regex("^(?:press enter|hit enter|submit|submit karo)$").matches(lower) -> bestIntent = "submit_screen_input"
            !isQuestion && Regex("^(?:clear text|clear input|clear box|clear search)$").matches(lower) -> bestIntent = "clear_screen_input"
            !isQuestion && Regex("^(?:scroll to top|go to top|upar jao|top par jao)$").matches(lower) -> bestIntent = "scroll_screen_top"
            !isQuestion && Regex("\\b(?:floating bubble|live bubble|hover bubble|screen bubble|bubble)\\b.*\\b(on|enable|start|show|chalu)\\b|\\b(?:show|open|start|enable)\\s+(?:floating|live)?\\s*bubble\\b").containsMatchIn(lower) -> bestIntent = "floating_bubble_on"
            !isQuestion && Regex("\\b(?:floating bubble|live bubble|hover bubble|screen bubble|bubble)\\b.*\\b(off|disable|stop|close|hide|band)\\b|\\b(?:close|hide|stop|disable)\\s+(?:floating|live)?\\s*bubble\\b").containsMatchIn(lower) -> bestIntent = "floating_bubble_off"
            !isQuestion && (lower.startsWith("scroll to ") || lower.contains("scroll and tap ")) -> bestIntent = "scroll_to_tap"
            !isQuestion && (lower.startsWith("long press ") || lower.startsWith("hold ")) -> bestIntent = "long_press_text"
            !isQuestion && (lower.startsWith("tap ") || lower.startsWith("click ") || lower.startsWith("press ")) -> bestIntent = "tap_text"
            !isQuestion && (lower.startsWith("type ") || lower.startsWith("enter text ")) -> bestIntent = "type_text"
            !isQuestion && (lower.startsWith("toggle ") ||
                Regex("\\b(?:toggle|switch)\\b").containsMatchIn(lower) ||
                Regex("^(?:turn on|turn off|switch on|switch off|enable|disable)\\s+.+(?:\\b(?:switch|toggle|option|setting)\\b|on screen)$").containsMatchIn(lower)
            ) -> bestIntent = "toggle_screen_switch"

            // Smart Multi-Step Device Routines
            !isQuestion && Regex("\\b(focus mode|study mode|deep work mode)\\b").containsMatchIn(lower) -> bestIntent = "device_mode_focus"
            !isQuestion && Regex("\\b(sleep mode|night mode|bedtime mode)\\b").containsMatchIn(lower) -> bestIntent = "device_mode_sleep"
            !isQuestion && Regex("\\b(driving mode|car mode|drive mode)\\b").containsMatchIn(lower) -> bestIntent = "device_mode_driving"
            !isQuestion && Regex("\\b(meeting mode|office mode|class mode)\\b").containsMatchIn(lower) -> bestIntent = "device_mode_meeting"

            // Background Live Voice Control & System Utilities
            !isQuestion && Regex("\\b(background voice|bg voice|background control|always on voice|bg listening|background listening).*\\b(on|enable|start|chalu)\\b").containsMatchIn(lower) -> bestIntent = "bg_voice_on"
            !isQuestion && Regex("\\b(background voice|bg voice|background control|always on voice|bg listening|background listening).*\\b(off|disable|stop|band)\\b").containsMatchIn(lower) -> bestIntent = "bg_voice_off"
            Regex("\\b(storage info|storage status|free space|free storage|ram info|memory info|kitni space|kitna storage)\\b").containsMatchIn(lower) -> bestIntent = "storage_info"
            Regex("\\b(installed apps|list apps|show apps|all apps|kaunse apps)\\b").containsMatchIn(lower) -> bestIntent = "list_installed_apps"
            Regex("\\b(read clipboard|clipboard content|what is copied|clipboard me kya)\\b").containsMatchIn(lower) -> bestIntent = "clipboard_read"
            !isQuestion && (lower.startsWith("copy ") || lower.startsWith("copy to clipboard ")) -> bestIntent = "clipboard_copy"
            !isQuestion && (lower.startsWith("open url ") || lower.startsWith("open website ") || lower.startsWith("browse ")) -> bestIntent = "open_url"
            !isQuestion && (lower.startsWith("search web ") || lower.startsWith("google search ")) -> bestIntent = "web_search"

            // Live Call Identity & Call Controls (must precede generic mute/make_call)
            Regex("\\b(kiska call|kon call|kaun call|whose call|who is calling|who'?s calling|caller name|caller info|kiska phone hai|kiska phone aa)\\b").containsMatchIn(lower) -> bestIntent = "caller_info"
            Regex("\\b(unmute call|unmute mic|mic unmute|unmute microphone)\\b").containsMatchIn(lower) -> bestIntent = "unmute_call"
            Regex("\\b(mute call|call mute|silence call|silence ringer|mute ringer|mute mic|call mic mute)\\b").containsMatchIn(lower) -> bestIntent = "mute_call"
            Regex("\\b(answer call|pick call|pickup call|pick up call|receive call|call uthao|uthao call)\\b").containsMatchIn(lower) -> bestIntent = "answer_call"
            Regex("\\b(cut call|disconnect call|reject call|end call|hang up|hangup|call kato|call kaato|phone kato|call band)\\b").containsMatchIn(lower) -> bestIntent = "reject_call"

            // Live Message / Notification Identity, Read, Dismiss & Reply
            Regex("\\b(kiska message|kon message|kaun message|whose message|who messaged|who texted|any new message|kiska msg)\\b").containsMatchIn(lower) -> bestIntent = "message_sender_info"
            Regex("\\b(dismiss notification|clear notification|clear all notification|dismiss all notification|notification hatao)\\b").containsMatchIn(lower) -> bestIntent = "dismiss_notifications"

            // Media, Rotation & Speakerphone
            !isQuestion && Regex("\\b(pause music|pause song|play music|play song|resume music|gaana roko|gaana chalao|play pause)\\b").containsMatchIn(lower) -> bestIntent = "media_play_pause"
            !isQuestion && Regex("\\b(next song|next track|skip song|skip track|agla gaana)\\b").containsMatchIn(lower) -> bestIntent = "media_next"
            !isQuestion && Regex("\\b(previous song|previous track|last song|pichla gaana)\\b").containsMatchIn(lower) -> bestIntent = "media_previous"
            lower.contains("auto rotate on") || lower.contains("rotation on") || lower.contains("rotate on") -> bestIntent = "rotate_on"
            lower.contains("auto rotate off") || lower.contains("rotation off") || lower.contains("rotate off") -> bestIntent = "rotate_off"
            lower.contains("speaker off") || lower.contains("speakerphone off") || lower.contains("loudspeaker off") ||
                lower.contains("off speaker") || lower.contains("speaker band") || lower.contains("speaker hatao") -> bestIntent = "speaker_off"
            lower.contains("speaker on") || lower.contains("speakerphone on") || lower.contains("loudspeaker on") ||
                lower.contains("put on speaker") || lower.contains("put call on speaker") || lower.contains("on speaker") ||
                lower.contains("speaker lagao") || lower.contains("speaker chalu") -> bestIntent = "speaker_on"

            // Autonomous Call & Message Modes + Local System API
            !isQuestion && Regex("\\b(auto answer|auto pickup|khudse call utha|auto call pickup).*\\b(on|enable|start|chalu)\\b").containsMatchIn(lower) -> bestIntent = "auto_answer_on"
            !isQuestion && Regex("\\b(auto answer|auto pickup|khudse call utha|auto call pickup).*\\b(off|disable|stop|band)\\b").containsMatchIn(lower) -> bestIntent = "auto_answer_off"
            !isQuestion && Regex("\\b(missed call reply|call auto reply|call reply).*\\b(on|enable|start|chalu)\\b").containsMatchIn(lower) -> bestIntent = "call_auto_reply_on"
            !isQuestion && Regex("\\b(missed call reply|call auto reply|call reply).*\\b(off|disable|stop|band)\\b").containsMatchIn(lower) -> bestIntent = "call_auto_reply_off"
            !isQuestion && Regex("\\b(auto reply|auto message reply|khudse reply).*\\b(on|enable|start|chalu)\\b").containsMatchIn(lower) -> bestIntent = "auto_reply_on"
            !isQuestion && Regex("\\b(auto reply|auto message reply|khudse reply).*\\b(off|disable|stop|band)\\b").containsMatchIn(lower) -> bestIntent = "auto_reply_off"
            !isQuestion && Regex("\\b(auto read message|auto read notification|read incoming).*\\b(on|enable|start|chalu)\\b").containsMatchIn(lower) -> bestIntent = "auto_read_msg_on"
            !isQuestion && Regex("\\b(auto read message|auto read notification|read incoming).*\\b(off|disable|stop|band)\\b").containsMatchIn(lower) -> bestIntent = "auto_read_msg_off"
            !isQuestion && Regex("\\b(system api|control api|local api|control server).*\\b(on|enable|start|chalu)\\b").containsMatchIn(lower) -> bestIntent = "local_api_on"
            !isQuestion && Regex("\\b(system api|control api|local api|control server).*\\b(off|disable|stop|band)\\b").containsMatchIn(lower) -> bestIntent = "local_api_off"
            Regex("\\b(system report|device report|device architecture|system architecture|automation status|control status|device status)\\b").containsMatchIn(lower) -> bestIntent = "system_report"
            !isQuestion && (Regex("\\b(?:update\\s+(?:vanie|the\\s+app|app)|(?:vanie|app)\\s+update\\s+karo|install\\s+(?:vanie\\s+|app\\s+)?update|download\\s+(?:vanie\\s+|app\\s+)?update|replace\\s+latest\\s+apk)\\b").containsMatchIn(lower) || lower == "update app" || lower == "install update") -> bestIntent = "install_app_update"
            Regex("\\b(?:check\\s+(?:for\\s+)?(?:vanie\\s+|app\\s+)?updates?|updates?\\s+for\\s+(?:vanie|app)|(?:vanie|app)\\s+update\\s+(?:check|available|hai|aaya)|naya\\s+(?:vanie|app)\\s+update)\\b").containsMatchIn(lower) || lower == "check update" || lower == "check updates" || lower == "update check" -> bestIntent = "check_app_update"

            // Reply to incoming notification ("reply to Rahul saying I am busy")
            !isQuestion && (lower.startsWith("reply ") || lower.contains("reply to ") || lower.contains("message ka reply")) -> bestIntent = "reply_notification"

            // Deep Links (YouTube Search & Maps Navigation)
            !isQuestion && ((lower.contains("youtube") && (lower.contains("play ") || lower.contains("search ") || lower.contains("chalao"))) || lower.contains("on youtube")) -> bestIntent = "youtube_search"
            !isQuestion && (lower.startsWith("navigate to ") || lower.startsWith("directions to ") || lower.contains("rasta dikhao")) -> bestIntent = "navigate_maps"

            // Volume Controls
            (lower.contains("volume") || lower.contains("sound")) && Regex("\\d+").containsMatchIn(lower) -> bestIntent = "set_volume"
            lower.contains("volume up") || lower.contains("increase volume") || lower.contains("awaaz badhao") || lower.contains("volume badhao") -> bestIntent = "volume_up"
            lower.contains("volume down") || lower.contains("decrease volume") || lower.contains("awaaz kam") || lower.contains("volume kam") -> bestIntent = "volume_down"
            Regex("\\bmute\\b").containsMatchIn(lower) -> bestIntent = "volume_mute"

            // Bluetooth ON variations
            lower.contains("bluetooth on") || lower.contains("turn on bluetooth") || lower.contains("enable bluetooth") ||
            lower.contains("bt on") || lower.contains("bluetooth chalu") || lower.contains("bluetooth start") -> bestIntent = "bluetooth_on"

            // Bluetooth OFF variations
            lower.contains("bluetooth off") || lower.contains("turn off bluetooth") || lower.contains("disable bluetooth") ||
            lower.contains("bt off") || lower.contains("bluetooth band") || lower.contains("bluetooth stop") -> bestIntent = "bluetooth_off"

            // GPS / Location variations
            !isQuestion && (lower.contains("my location") || lower.contains("track location") ||
            lower.contains("gps on") || lower.contains("open location") || lower.contains("gps settings")) -> bestIntent = "location_info"

            // Sound Modes & DND (with synonyms like quiet mode, shh mode, do not disturb)
            lower.contains("silent mode") || lower.contains("phone silent") || lower.contains("silent chalu") ||
            lower.contains("mute phone") || lower.contains("silent karo") || lower.contains("make silent") ||
            lower.contains("shh mode") || lower.contains("quiet mode") || lower.contains("silent par") -> bestIntent = "mode_silent"

            lower.contains("vibrate mode") || lower.contains("vibration mode") || lower.contains("vibrate chalu") ||
            lower.contains("vibration on") || lower.contains("vibrate karo") -> bestIntent = "mode_vibrate"

            lower.contains("ring mode") || lower.contains("normal mode") || lower.contains("ringer on") ||
            lower.contains("unmute phone") || lower.contains("ring chalu") || lower.contains("ringing mode") -> bestIntent = "mode_ring"

            lower.contains("dnd on") || lower.contains("do not disturb on") || lower.contains("dnd chalu") ||
            lower.contains("dnd enable") || lower.contains("do not disturb") || lower.contains("disturb mat karo") -> bestIntent = "dnd_on"

            lower.contains("dnd off") || lower.contains("do not disturb off") || lower.contains("dnd band") ||
            lower.contains("dnd disable") -> bestIntent = "dnd_off"

            // Network & Phone Info queries
            lower.contains("network type") || lower.contains("network info") || lower.contains("sim info") ||
            lower.contains("operator") || lower.contains("carrier") -> bestIntent = "get_network_info"

            // Battery Detailed Info queries
            lower.contains("battery percentage") || lower.contains("charge percent") || lower.contains("kitni charge") ||
            lower.contains("battery status") || lower.contains("battery info") || lower.contains("power status") -> bestIntent = "get_detailed_battery"

            // Answer / Reject Incoming Calls (covered above as well)
            lower.contains("answer call") || lower.contains("pickup call") || lower.contains("pick call") || lower.contains("call uthao") -> bestIntent = "answer_call"
            lower.contains("cut call") || lower.contains("disconnect call") || lower.contains("reject call") || lower.contains("end call") || lower.contains("call kato") -> bestIntent = "reject_call"

            // WhatsApp Voice Call vs Normal Cellular Call
            !isQuestion && (lower.contains("whatsapp call") || lower.contains("call on whatsapp") || lower.contains("whatsapp se call") ||
            (lower.contains("call ") && lower.contains("whatsapp"))) -> bestIntent = "send_whatsapp_call"

            !isQuestion && (Regex("^\\s*(?:please\\s+)?(?:call|dial)\\s+\\w+").containsMatchIn(lower) || lower.contains("phone karo") ||
                lower.contains("phone lagao") || lower.contains("call karo") ||
                lower.contains("call lagaao") || lower.contains("call lagao") || lower.contains("milaao")) -> bestIntent = "make_call"

            !isQuestion && (lower.contains("send whatsapp") || lower.contains("whatsapp karo") ||
                lower.contains("message on whatsapp") || lower.contains("whatsapp bhejo") ||
                Regex("^\\s*(?:please\\s+)?whatsapp\\s+(?:to\\s+)?\\w+").containsMatchIn(lower)) -> bestIntent = "send_whatsapp"
            !isQuestion && (Regex("^\\s*(?:send\\s+)?(?:text|sms)\\s+").containsMatchIn(lower) ||
                Regex("^\\s*(?:please\\s+)?(?:send\\s+)?message\\s+(?:to\\s+)?\\w+").containsMatchIn(lower) ||
                lower.contains("sms bhejo") || lower.contains("message karo")) -> bestIntent = "send_sms"

            // App Launcher ("open <app>", "launch <app>", "<app> kholo")
            !isQuestion && (lower.startsWith("open ") || lower.startsWith("launch ") || lower.contains("kholo") || lower.contains("खोलो")) -> bestIntent = "launch_app"

            // Status & Info
            !isQuestion && (lower.contains("battery") || lower.contains("kitni battery")) -> bestIntent = "battery"
            lower.contains("unread notification") || lower.contains("read notification") || lower.contains("read message") || lower.contains("message padho") -> bestIntent = "notification_read"

            // AM / PM Confirmation State
            VanieAlarmState.isWaitingForAmPm && (Regex("\\b(am|subah|morning)\\b").containsMatchIn(lower)) -> bestIntent = "confirm_alarm_am"
            VanieAlarmState.isWaitingForAmPm && (Regex("\\b(pm|shaam|raat|evening|night|dopahar)\\b").containsMatchIn(lower)) -> bestIntent = "confirm_alarm_pm"

            // Alarm, Timer, Stopwatch, Task intents
            !isQuestion && (lower.contains("alarm") || lower.contains("अलार्म") || (lower.contains("baje") && lower.contains("laga"))) -> bestIntent = "set_alarm"
            !isQuestion && (lower.contains("timer") || lower.contains("टाइमर")) -> bestIntent = "set_timer"
            !isQuestion && (lower.contains("stopwatch") || lower.contains("स्टॉपवॉच")) -> bestIntent = "stopwatch"
            !isQuestion && (lower.contains("add task") || lower.contains("show task") || lower.contains("clear task") || lower.contains("remind me") || lower.contains("yaad dilana")) -> bestIntent = "task"

            // Conversational & Fun (strict word boundaries — NEVER substring match "hi" inside "which"/"history"!)
            Regex("^\\s*(?:h+i+|h+e+l+o+|h+e+y+|hlo|hlw|namaste|namaskar)(?:\\s+vanie)?[!.,?\\s]*$").matches(lower) -> bestIntent = "greeting"
            Regex("\\b(who are you|tum kaun ho|aap kaun ho|what is vanie|who made you|tumhe kisne banaya|aayush harinkhede|ayush harinkhede)\\b").containsMatchIn(lower) -> bestIntent = "vanie"
            !isQuestion && Regex("\\b(joke|chutkula|majak|hansaao|hasao)\\b").containsMatchIn(lower) -> bestIntent = "joke"
            !isQuestion && Regex("\\b(riddle|paheli)\\b").containsMatchIn(lower) -> bestIntent = "riddle"
            !isQuestion && Regex("\\b(quote|motivation|motivate|suvichar)\\b").containsMatchIn(lower) -> bestIntent = "motivation"
            !isQuestion && Regex("\\b(fun fact|interesting fact|fact batao|amazing fact)\\b").containsMatchIn(lower) -> bestIntent = "fact"
            Regex("^\\s*(?:thanks|thank you|thanku|thx|dhanyawad|shukriya)[!.,?\\s]*$").matches(lower) -> bestIntent = "thanks"
            Regex("^\\s*(?:bye|byee|goodbye|alvida|see you)[!.,?\\s]*$").matches(lower) -> bestIntent = "bye"
            !isQuestion && VanieOfflineChatEngine.detectTopic(cleanInput) != null -> bestIntent = "daily_chat"
        }

        var actionCommand = ActionCommand.NONE
        var targetName: String? = null
        var messageBody: String? = null
        var responseText: String

        when (bestIntent) {
            "torch_on" -> {
                actionCommand = ActionCommand.TORCH_ON
                responseText = "Flashlight turned ON!"
            }
            "torch_off" -> {
                actionCommand = ActionCommand.TORCH_OFF
                responseText = "Flashlight turned OFF!"
            }
            "wifi_on" -> {
                actionCommand = ActionCommand.WIFI_ON
                responseText = "Opening Wi-Fi settings..."
            }
            "wifi_off" -> {
                actionCommand = ActionCommand.WIFI_OFF
                responseText = "Opening Wi-Fi quick panel..."
            }
            "internet_panel" -> {
                actionCommand = ActionCommand.INTERNET_PANEL
                responseText = "Opening Internet & Mobile Data panel..."
            }
            "auto_brightness_on" -> {
                actionCommand = ActionCommand.AUTO_BRIGHTNESS_ON
                responseText = "Enabling Auto-Brightness..."
            }
            "auto_brightness_off" -> {
                actionCommand = ActionCommand.AUTO_BRIGHTNESS_OFF
                responseText = "Switching to Manual Brightness..."
            }
            "dark_mode_on" -> {
                actionCommand = ActionCommand.DARK_MODE_ON
                responseText = "Enabling Dark Mode..."
            }
            "dark_mode_off" -> {
                actionCommand = ActionCommand.DARK_MODE_OFF
                responseText = "Disabling Dark Mode..."
            }
            "battery_saver_on" -> {
                actionCommand = ActionCommand.BATTERY_SAVER_ON
                responseText = "Enabling Battery Saver..."
            }
            "battery_saver_off" -> {
                actionCommand = ActionCommand.BATTERY_SAVER_OFF
                responseText = "Disabling Battery Saver..."
            }
            "mobile_data_on" -> {
                actionCommand = ActionCommand.MOBILE_DATA_ON
                responseText = "Enabling Mobile Data..."
            }
            "mobile_data_off" -> {
                actionCommand = ActionCommand.MOBILE_DATA_OFF
                responseText = "Disabling Mobile Data..."
            }
            "location_on" -> {
                actionCommand = ActionCommand.LOCATION_ON
                responseText = "Enabling Location..."
            }
            "location_off" -> {
                actionCommand = ActionCommand.LOCATION_OFF
                responseText = "Disabling Location..."
            }
            "hotspot_on" -> {
                actionCommand = ActionCommand.HOTSPOT_ON
                responseText = "Enabling Hotspot..."
            }
            "hotspot_off" -> {
                actionCommand = ActionCommand.HOTSPOT_OFF
                responseText = "Disabling Hotspot..."
            }
            "airplane_on" -> {
                actionCommand = ActionCommand.AIRPLANE_ON
                responseText = "Enabling Airplane Mode..."
            }
            "airplane_off" -> {
                actionCommand = ActionCommand.AIRPLANE_OFF
                responseText = "Disabling Airplane Mode..."
            }
            "open_device_setting" -> {
                actionCommand = ActionCommand.OPEN_DEVICE_SETTING
                val settingLabel = cleanInput
                    .replace(Regex("(?i)^(?:open|show|go to)\\s+(?:the\\s+)?"), "")
                    .replace(Regex("(?i)\\s+(?:settings|options|menu)$"), "")
                    .trim()
                targetName = settingLabel
                responseText = "Opening ${settingLabel.ifBlank { "system" }} settings..."
            }
            "hotspot_settings" -> {
                actionCommand = ActionCommand.HOTSPOT_SETTINGS
                responseText = "Opening Hotspot & Tethering settings..."
            }
            "airplane_settings" -> {
                actionCommand = ActionCommand.AIRPLANE_SETTINGS
                responseText = "Opening Airplane Mode settings..."
            }
            "quick_settings" -> {
                actionCommand = ActionCommand.QUICK_SETTINGS
                responseText = "Opening Quick Settings control panel..."
            }
            "notifications_panel" -> {
                actionCommand = ActionCommand.NOTIFICATIONS_PANEL
                responseText = "Opening Notification shade..."
            }
            "take_screenshot" -> {
                actionCommand = ActionCommand.TAKE_SCREENSHOT
                responseText = "Capturing screenshot..."
            }
            "lock_screen" -> {
                actionCommand = ActionCommand.LOCK_SCREEN
                responseText = "Locking device screen..."
            }
            "go_home" -> {
                actionCommand = ActionCommand.GO_HOME
                responseText = "Going to Home screen..."
            }
            "go_back" -> {
                actionCommand = ActionCommand.GO_BACK
                responseText = "Navigating back..."
            }
            "recents" -> {
                actionCommand = ActionCommand.RECENTS
                responseText = "Opening recent apps..."
            }
            "power_dialog" -> {
                actionCommand = ActionCommand.POWER_DIALOG
                responseText = "Opening power menu..."
            }
            "split_screen" -> {
                actionCommand = ActionCommand.SPLIT_SCREEN
                responseText = "Toggling split-screen..."
            }
            "scroll_down" -> {
                actionCommand = ActionCommand.SCROLL_DOWN
                responseText = "Scrolling down..."
            }
            "scroll_up" -> {
                actionCommand = ActionCommand.SCROLL_UP
                responseText = "Scrolling up..."
            }
            "swipe_left" -> {
                actionCommand = ActionCommand.SWIPE_LEFT
                responseText = "Swiping left..."
            }
            "swipe_right" -> {
                actionCommand = ActionCommand.SWIPE_RIGHT
                responseText = "Swiping right..."
            }
            "scroll_to_tap" -> {
                actionCommand = ActionCommand.SCROLL_TO_TAP
                targetName = cleanInput.replace(Regex("(?i)^(?:scroll to|scroll and tap)\\s+"), "").trim()
                responseText = "Scrolling to tap ${targetName.ifBlank { "element" }}..."
            }
            "long_press_text" -> {
                actionCommand = ActionCommand.LONG_PRESS_TEXT
                targetName = cleanInput.replace(Regex("(?i)^(?:long press|hold)\\s+(?:on\\s+)?"), "").trim()
                responseText = "Long pressing ${targetName.ifBlank { "element" }}..."
            }
            "read_screen" -> {
                actionCommand = ActionCommand.READ_SCREEN
                responseText = "Reading screen content..."
            }
            "device_mode_focus" -> {
                actionCommand = ActionCommand.DEVICE_MODE_FOCUS
                responseText = "Activating Focus Mode..."
            }
            "device_mode_sleep" -> {
                actionCommand = ActionCommand.DEVICE_MODE_SLEEP
                responseText = "Activating Sleep Mode..."
            }
            "device_mode_driving" -> {
                actionCommand = ActionCommand.DEVICE_MODE_DRIVING
                responseText = "Activating Driving Mode..."
            }
            "device_mode_meeting" -> {
                actionCommand = ActionCommand.DEVICE_MODE_MEETING
                responseText = "Activating Meeting Mode..."
            }
            "bg_voice_on" -> {
                actionCommand = ActionCommand.BG_VOICE_ON
                responseText = "Enabling Background Live Voice Control..."
            }
            "bg_voice_off" -> {
                actionCommand = ActionCommand.BG_VOICE_OFF
                responseText = "Disabling Background Live Voice Control..."
            }
            "storage_info" -> {
                actionCommand = ActionCommand.STORAGE_INFO
                responseText = "Checking storage and RAM..."
            }
            "list_installed_apps" -> {
                actionCommand = ActionCommand.LIST_INSTALLED_APPS
                responseText = "Listing installed apps..."
            }
            "clipboard_read" -> {
                actionCommand = ActionCommand.CLIPBOARD_READ
                responseText = "Reading clipboard..."
            }
            "clipboard_copy" -> {
                actionCommand = ActionCommand.CLIPBOARD_COPY
                messageBody = cleanInput.replace(Regex("(?i)^(?:copy to clipboard|copy)\\s+"), "").trim()
                targetName = messageBody
                responseText = "Copying to clipboard..."
            }
            "open_url" -> {
                actionCommand = ActionCommand.OPEN_URL
                targetName = cleanInput.replace(Regex("(?i)^(?:open url|open website|browse)\\s+"), "").trim()
                responseText = "Opening link..."
            }
            "web_search" -> {
                actionCommand = ActionCommand.WEB_SEARCH
                targetName = cleanInput.replace(Regex("(?i)^(?:search web|google search)\\s+"), "").trim()
                responseText = "Opening web search..."
            }
            "caller_info" -> {
                actionCommand = ActionCommand.CALLER_INFO
                responseText = "Checking caller info..."
            }
            "mute_call" -> {
                actionCommand = ActionCommand.MUTE_CALL
                responseText = "Muting call..."
            }
            "unmute_call" -> {
                actionCommand = ActionCommand.UNMUTE_CALL
                responseText = "Unmuting call..."
            }
            "message_sender_info" -> {
                actionCommand = ActionCommand.MESSAGE_SENDER_INFO
                responseText = "Checking recent message senders..."
            }
            "dismiss_notifications" -> {
                actionCommand = ActionCommand.DISMISS_NOTIFICATIONS
                targetName = "all"
                responseText = "Clearing notifications..."
            }
            "tap_screen_index" -> {
                actionCommand = ActionCommand.TAP_SCREEN_INDEX
                val resolvedIdx = parseSpokenIndexToken(cleanInput)
                targetName = resolvedIdx.toString()
                responseText = "Tapping screen item $targetName..."
            }
            "app_search_in_screen" -> {
                actionCommand = ActionCommand.APP_SEARCH_IN_SCREEN
                val searchQuery = cleanInput
                    .replace(Regex("(?i)^(?:please\\s+)?(?:search inside|search in app|in app search|search for|search)\\s+"), "")
                    .replace(Regex("(?i)\\s+search karo$"), "")
                    .trim()
                    .ifBlank { cleanInput }
                targetName = searchQuery
                responseText = "Searching '$searchQuery' in app..."
            }
            "submit_screen_input" -> {
                actionCommand = ActionCommand.SUBMIT_SCREEN_INPUT
                targetName = "submit_input"
                responseText = "Submitting input..."
            }
            "clear_screen_input" -> {
                actionCommand = ActionCommand.SUBMIT_SCREEN_INPUT
                targetName = "clear_input"
                responseText = "Clearing text input..."
            }
            "scroll_screen_top" -> {
                actionCommand = ActionCommand.SUBMIT_SCREEN_INPUT
                targetName = "scroll_top"
                responseText = "Scrolling to top..."
            }
            "floating_bubble_on" -> {
                actionCommand = ActionCommand.FLOATING_BUBBLE_ON
                responseText = "Enabling floating live VANIE bubble..."
            }
            "floating_bubble_off" -> {
                actionCommand = ActionCommand.FLOATING_BUBBLE_OFF
                responseText = "Closing floating VANIE bubble..."
            }
            "toggle_screen_switch" -> {
                actionCommand = ActionCommand.TOGGLE_SCREEN_SWITCH
                val desiredWord = when {
                    Regex("\\b(on|enable|start|chalu)\\b").containsMatchIn(lower) -> "on"
                    Regex("\\b(off|disable|stop|band)\\b").containsMatchIn(lower) -> "off"
                    else -> null
                }
                val switchLabel = cleanInput
                    .replace(Regex("(?i)^(?:toggle|switch\\s+on|switch\\s+off|switch|turn\\s+on|turn\\s+off|enable|disable)\\s+(?:the\\s+)?"), "")
                    .replace(Regex("(?i)\\b(?:switch|toggle|option|setting|on screen|on|off|chalu|band|karo)\\b"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                val resolvedLabel = switchLabel.ifBlank { cleanInput }
                targetName = resolvedLabel
                messageBody = desiredWord
                responseText = "Toggling $resolvedLabel..."
            }
            "tap_text" -> {
                actionCommand = ActionCommand.TAP_TEXT
                targetName = cleanInput.replace(Regex("(?i)^(?:tap|click|press)\\s+(?:on\\s+|the\\s+)?"), "").trim()
                responseText = "Tapping ${targetName.ifBlank { "element" }}..."
            }
            "type_text" -> {
                actionCommand = ActionCommand.TYPE_TEXT
                val stripped = cleanInput.replace(Regex("(?i)^(?:type|enter text)\\s+"), "").trim()
                val fieldMatch = Regex("(?i)^(.+?)\\s+(?:in|into|inside)\\s+(?:the\\s+)?(.+?)(?:\\s+(?:field|box|input|bar))?$").find(stripped)
                if (fieldMatch != null && fieldMatch.groupValues[1].isNotBlank() && fieldMatch.groupValues[2].isNotBlank()) {
                    messageBody = fieldMatch.groupValues[1].trim()
                    targetName = fieldMatch.groupValues[2].trim()
                } else {
                    messageBody = stripped
                    targetName = null
                }
                responseText = "Typing text..."
            }
            "media_play_pause" -> {
                actionCommand = ActionCommand.MEDIA_PLAY_PAUSE
                responseText = "Toggling media playback..."
            }
            "media_next" -> {
                actionCommand = ActionCommand.MEDIA_NEXT
                responseText = "Skipping to next track..."
            }
            "media_previous" -> {
                actionCommand = ActionCommand.MEDIA_PREVIOUS
                responseText = "Going to previous track..."
            }
            "rotate_on" -> {
                actionCommand = ActionCommand.ROTATE_ON
                responseText = "Enabling Auto-Rotate..."
            }
            "rotate_off" -> {
                actionCommand = ActionCommand.ROTATE_OFF
                responseText = "Disabling Auto-Rotate..."
            }
            "speaker_on" -> {
                actionCommand = ActionCommand.SPEAKER_ON
                responseText = "Enabling speakerphone..."
            }
            "speaker_off" -> {
                actionCommand = ActionCommand.SPEAKER_OFF
                responseText = "Disabling speakerphone..."
            }
            "auto_answer_on" -> {
                actionCommand = ActionCommand.AUTO_ANSWER_ON
                responseText = "Enabling incoming call auto-answer..."
            }
            "auto_answer_off" -> {
                actionCommand = ActionCommand.AUTO_ANSWER_OFF
                responseText = "Disabling incoming call auto-answer..."
            }
            "call_auto_reply_on" -> {
                actionCommand = ActionCommand.CALL_AUTO_REPLY_ON
                responseText = "Enabling missed call auto-reply..."
            }
            "call_auto_reply_off" -> {
                actionCommand = ActionCommand.CALL_AUTO_REPLY_OFF
                responseText = "Disabling missed call auto-reply..."
            }
            "auto_reply_on" -> {
                actionCommand = ActionCommand.AUTO_REPLY_ON
                responseText = "Enabling autonomous message auto-reply..."
            }
            "auto_reply_off" -> {
                actionCommand = ActionCommand.AUTO_REPLY_OFF
                responseText = "Disabling autonomous message auto-reply..."
            }
            "auto_read_msg_on" -> {
                actionCommand = ActionCommand.AUTO_READ_MSG_ON
                responseText = "Enabling auto-read for incoming messages..."
            }
            "auto_read_msg_off" -> {
                actionCommand = ActionCommand.AUTO_READ_MSG_OFF
                responseText = "Disabling auto-read for incoming messages..."
            }
            "local_api_on" -> {
                actionCommand = ActionCommand.LOCAL_API_ON
                responseText = "Starting System Control API server..."
            }
            "local_api_off" -> {
                actionCommand = ActionCommand.LOCAL_API_OFF
                responseText = "Stopping System Control API server..."
            }
            "system_report" -> {
                actionCommand = ActionCommand.SYSTEM_REPORT
                responseText = "Collecting device architecture & system control report..."
            }
            "check_app_update" -> {
                actionCommand = ActionCommand.CHECK_APP_UPDATE
                responseText = "Checking GitHub for the latest VANIE APK..."
            }
            "install_app_update" -> {
                actionCommand = ActionCommand.INSTALL_APP_UPDATE
                responseText = "Starting latest VANIE APK update..."
            }
            "reply_notification" -> {
                actionCommand = ActionCommand.REPLY_NOTIFICATION
                val m = Regex("(?i)reply\\s+(?:to\\s+)?(.+?)\\s+(?:saying|that|message|ki)\\s+(.+)$").find(cleanInput)
                if (m != null) {
                    targetName = m.groupValues[1].trim()
                    messageBody = m.groupValues[2].trim()
                } else {
                    targetName = "latest"
                    messageBody = cleanInput.replace(Regex("(?i)^reply\\s+(?:with\\s+|saying\\s+)?"), "").trim()
                }
                responseText = "Sending reply..."
            }
            "youtube_search" -> {
                actionCommand = ActionCommand.YOUTUBE_SEARCH
                targetName = cleanInput
                    .replace(Regex("(?i)\\b(play|search|on youtube|youtube par|youtube pe|youtube|chalao|video)\\b"), " ")
                    .replace(Regex("\\s+"), " ").trim()
                responseText = "Opening YouTube..."
            }
            "navigate_maps" -> {
                actionCommand = ActionCommand.NAVIGATE_MAPS
                targetName = cleanInput
                    .replace(Regex("(?i)^(navigate to|directions to|rasta dikhao)\\s*"), "")
                    .trim()
                responseText = "Opening Maps navigation..."
            }
            "answer_call" -> {
                actionCommand = ActionCommand.ANSWER_CALL
                responseText = "Answering incoming call..."
            }
            "reject_call" -> {
                actionCommand = ActionCommand.REJECT_CALL
                responseText = "Ending/rejecting call..."
            }
            "bluetooth_on" -> {
                actionCommand = ActionCommand.BLUETOOTH_ON
                responseText = "Opening Bluetooth controls..."
            }
            "bluetooth_off" -> {
                actionCommand = ActionCommand.BLUETOOTH_OFF
                responseText = "Opening Bluetooth controls..."
            }
            "dnd_on" -> {
                actionCommand = ActionCommand.DND_ON
                responseText = "Do Not Disturb (DND) activated."
            }
            "dnd_off" -> {
                actionCommand = ActionCommand.DND_OFF
                responseText = "Do Not Disturb (DND) disabled."
            }
            "mode_silent" -> {
                actionCommand = ActionCommand.MODE_SILENT
                responseText = "Phone set to Silent Mode."
            }
            "mode_vibrate" -> {
                actionCommand = ActionCommand.MODE_VIBRATE
                responseText = "Phone set to Vibrate Mode."
            }
            "mode_ring" -> {
                actionCommand = ActionCommand.MODE_RING
                responseText = "Phone set to Normal Ringing Mode."
            }
            "volume_up" -> {
                actionCommand = ActionCommand.VOLUME_UP
                responseText = "Increasing volume..."
            }
            "volume_down" -> {
                actionCommand = ActionCommand.VOLUME_DOWN
                responseText = "Decreasing volume..."
            }
            "volume_mute" -> {
                actionCommand = ActionCommand.VOLUME_MUTE
                responseText = "Muting media volume..."
            }
            "set_volume" -> {
                actionCommand = ActionCommand.SET_VOLUME
                val num = Regex("\\d+").find(cleanInput)?.value
                targetName = num ?: "60"
                responseText = "Setting media volume to ${targetName}%..."
            }
            "open_camera" -> {
                actionCommand = ActionCommand.OPEN_CAMERA
                responseText = "Opening Camera..."
            }
            "open_gallery" -> {
                actionCommand = ActionCommand.OPEN_GALLERY
                responseText = "Opening Gallery..."
            }
            "open_settings" -> {
                actionCommand = ActionCommand.OPEN_SETTINGS
                responseText = "Opening System Settings..."
            }
            "open_maps" -> {
                actionCommand = ActionCommand.OPEN_MAPS
                responseText = "Opening Maps & Navigation..."
            }
            "open_playstore" -> {
                actionCommand = ActionCommand.OPEN_PLAYSTORE
                responseText = "Opening Play Store..."
            }
            "open_calculator" -> {
                actionCommand = ActionCommand.OPEN_CALCULATOR
                responseText = "Opening Calculator..."
            }
            "battery" -> {
                actionCommand = ActionCommand.BATTERY
                responseText = "Fetching battery status..."
            }
            "notification_read" -> {
                actionCommand = ActionCommand.NOTIFICATION_READ
                val fromMatch = Regex("(?i)(?:from|of|by)\\s+([a-zA-Z0-9\\s]+)$").find(cleanInput)
                targetName = fromMatch?.groupValues?.get(1)?.trim()
                responseText = "Reading unread notifications..."
            }
            "brightness" -> {
                actionCommand = ActionCommand.BRIGHTNESS
                val num = Regex("\\d+").find(cleanInput)?.value
                targetName = num ?: "75"
                responseText = "Setting screen brightness to ${targetName}%..."
            }
            "confirm_alarm_am" -> {
                actionCommand = ActionCommand.CONFIRM_ALARM_AM
                responseText = "⏰ Subah (AM) ka alarm set kar diya gaya hai!"
            }
            "confirm_alarm_pm" -> {
                actionCommand = ActionCommand.CONFIRM_ALARM_PM
                responseText = "⏰ Shaam/Raat (PM) ka alarm set kar diya gaya hai!"
            }
            "set_alarm" -> {
                val digits = Regex("(\\d{1,2})(?::(\\d{2}))?").find(cleanInput)
                if (digits != null) {
                    val rawHour = digits.groupValues[1].toIntOrNull() ?: 7
                    val min = digits.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
                    val hasAm = lower.contains("am") || lower.contains("subah") || lower.contains("morning")
                    val hasPm = lower.contains("pm") || lower.contains("shaam") || lower.contains("raat") || lower.contains("dopahar") || lower.contains("evening") || lower.contains("night")

                    if (hasAm) {
                        val h = if (rawHour == 12) 0 else rawHour
                        actionCommand = ActionCommand.SET_ALARM
                        targetName = "$h:$min"
                        responseText = "⏰ Alarm set for ${String.format("%02d:%02d", h, min)} (AM)!"
                        VanieAlarmState.isWaitingForAmPm = false
                    } else if (hasPm) {
                        val h = if (rawHour == 12) 12 else (rawHour % 12) + 12
                        actionCommand = ActionCommand.SET_ALARM
                        targetName = "$h:$min"
                        responseText = "⏰ Alarm set for ${String.format("%02d:%02d", h, min)} (PM)!"
                        VanieAlarmState.isWaitingForAmPm = false
                    } else {
                        VanieAlarmState.pendingHour = rawHour
                        VanieAlarmState.pendingMinute = min
                        VanieAlarmState.isWaitingForAmPm = true
                        actionCommand = ActionCommand.NONE
                        responseText = "⏰ Aapko $rawHour:${String.format("%02d", min)} ka alarm subah (AM) ka lagana hai ya shaam/raat (PM) ka?"
                    }
                } else {
                    actionCommand = ActionCommand.SET_ALARM
                    targetName = "7:0"
                    responseText = "⏰ Default alarm set for 7:00 AM!"
                }
            }
            "set_timer" -> {
                actionCommand = ActionCommand.SET_TIMER
                val num = Regex("\\d+").find(cleanInput)?.value?.toIntOrNull() ?: 60
                val isMin = lower.contains("min") || lower.contains("minute") || lower.contains("मिनट")
                val totalSec = if (isMin) num * 60 else num
                targetName = totalSec.toString()
                responseText = "⏱️ Timer set for $totalSec seconds!"
            }
            "stopwatch" -> {
                when {
                    lower.contains("pause") || lower.contains("rok") || lower.contains("stop") -> {
                        actionCommand = ActionCommand.PAUSE_STOPWATCH
                        responseText = VanieStopwatch.pause()
                    }
                    lower.contains("reset") || lower.contains("clear") -> {
                        actionCommand = ActionCommand.RESET_STOPWATCH
                        responseText = VanieStopwatch.reset()
                    }
                    else -> {
                        actionCommand = ActionCommand.START_STOPWATCH
                        responseText = VanieStopwatch.start()
                    }
                }
            }
            "task" -> {
                when {
                    lower.contains("show") || lower.contains("list") || lower.contains("dekh") || lower.contains("batao") -> {
                        actionCommand = ActionCommand.SHOW_TASKS
                        responseText = VanieTaskManager.getTasks()
                    }
                    lower.contains("clear") || lower.contains("delete") || lower.contains("hatao") -> {
                        actionCommand = ActionCommand.CLEAR_TASKS
                        responseText = VanieTaskManager.clearTasks()
                    }
                    else -> {
                        actionCommand = ActionCommand.ADD_TASK
                        val taskText = cleanInput.replace(Regex("(?i)(add|task|remind me to|remind|yaad dilana|to do)"), "").trim()
                        val addedTask = taskText.ifEmpty { cleanInput }
                        targetName = addedTask
                        responseText = VanieTaskManager.addTask(addedTask)
                    }
                }
            }
            "launch_app" -> {
                actionCommand = ActionCommand.LAUNCH_APP
                val extractedApp = extractAppName(cleanInput)
                targetName = extractedApp
                responseText = "Opening $extractedApp..."
            }
            "make_call" -> {
                actionCommand = ActionCommand.MAKE_CALL
                targetName = extractContactName(cleanInput, listOf("call", "dial", "phone karo", "call lagaao", "milaao"))
                responseText = if (targetName != null) "Calling $targetName..." else "Preparing to call..."
            }
            "send_sms" -> {
                actionCommand = ActionCommand.SEND_SMS
                val extracted = extractContactAndMessage(cleanInput)
                targetName = extracted.first
                messageBody = extracted.second
                responseText = "Preparing SMS for ${targetName ?: "contact"}..."
            }
            "send_whatsapp" -> {
                actionCommand = ActionCommand.SEND_WHATSAPP
                val extracted = extractContactAndMessage(cleanInput)
                targetName = extracted.first
                messageBody = extracted.second
                responseText = "Launching WhatsApp for ${targetName ?: "contact"}..."
            }
            "location_info" -> {
                actionCommand = ActionCommand.LOCATION_INFO
                responseText = "Opening Location & GPS settings..."
            }
            "get_network_info" -> {
                actionCommand = ActionCommand.GET_NETWORK_INFO
                responseText = "Fetching network and SIM info..."
            }
            "get_detailed_battery" -> {
                actionCommand = ActionCommand.GET_DETAILED_BATTERY
                responseText = "Fetching detailed battery metrics..."
            }
            "send_whatsapp_call" -> {
                actionCommand = ActionCommand.SEND_WHATSAPP_CALL
                targetName = extractContactName(cleanInput, listOf("whatsapp call", "call on whatsapp", "whatsapp se call", "whatsapp", "call"))
                responseText = if (targetName != null) "Initiating WhatsApp call to $targetName..." else "Preparing WhatsApp call..."
            }
            "joke" -> {
                val lang = if (activePersona == "hinglish") DetectedLanguage.HINGLISH else VanieQueryUnderstanding.detectLanguage(cleanInput)
                responseText = VanieOfflineChatEngine.generateReply(OfflineChatTopic.JOKE, lang)
            }
            "riddle" -> {
                val lang = if (activePersona == "hinglish") DetectedLanguage.HINGLISH else VanieQueryUnderstanding.detectLanguage(cleanInput)
                responseText = VanieOfflineChatEngine.generateReply(OfflineChatTopic.RIDDLE, lang)
            }
            "motivation" -> {
                val lang = if (activePersona == "hinglish") DetectedLanguage.HINGLISH else VanieQueryUnderstanding.detectLanguage(cleanInput)
                responseText = VanieOfflineChatEngine.generateReply(OfflineChatTopic.QUOTE, lang)
            }
            "fact" -> {
                val lang = if (activePersona == "hinglish") DetectedLanguage.HINGLISH else VanieQueryUnderstanding.detectLanguage(cleanInput)
                responseText = VanieOfflineChatEngine.generateReply(OfflineChatTopic.FACT, lang)
            }
            "greeting" -> {
                val lang = if (activePersona == "hinglish") DetectedLanguage.HINGLISH else VanieQueryUnderstanding.detectLanguage(cleanInput)
                responseText = VanieOfflineChatEngine.generateReply(OfflineChatTopic.GREETING, lang)
            }
            "vanie" -> {
                responseText = "I am **VANIE** (Virtual Agent of Neural Integrated Engine), designed and built by **Aayush Harinkhede**. I help with device controls, calls, messages, utilities, and answering questions."
            }
            "thanks" -> {
                val lang = if (activePersona == "hinglish") DetectedLanguage.HINGLISH else VanieQueryUnderstanding.detectLanguage(cleanInput)
                responseText = VanieOfflineChatEngine.generateReply(OfflineChatTopic.THANKS, lang)
            }
            "bye" -> {
                val lang = if (activePersona == "hinglish") DetectedLanguage.HINGLISH else VanieQueryUnderstanding.detectLanguage(cleanInput)
                responseText = VanieOfflineChatEngine.generateReply(OfflineChatTopic.FAREWELL, lang)
            }
            "daily_chat" -> {
                val lang = if (activePersona == "hinglish") DetectedLanguage.HINGLISH else VanieQueryUnderstanding.detectLanguage(cleanInput)
                val topic = VanieOfflineChatEngine.detectTopic(cleanInput) ?: OfflineChatTopic.CASUAL_FALLBACK
                responseText = VanieOfflineChatEngine.generateReply(topic, lang)
            }
            else -> {
                val lang = if (activePersona == "hinglish") DetectedLanguage.HINGLISH else VanieQueryUnderstanding.detectLanguage(cleanInput)
                responseText = VanieOfflineChatEngine.generateReply(OfflineChatTopic.CASUAL_FALLBACK, lang)
            }
        }

        if (activePersona == "cyberpunk") {
            responseText = "[NPU MATRIX]: $responseText"
        } else if (activePersona == "hinglish" && bestIntent !in setOf("greeting", "thanks", "bye", "daily_chat", "joke", "riddle", "motivation", "fact")) {
            responseText = "Haan ji! $responseText"
        }

        val sentimentResult = calculateSentiment(cleanInput)
        return NlpResult(
            intent = bestIntent,
            confidence = 0.95f,
            sentiment = sentimentResult.first,
            sentimentConfidence = sentimentResult.second,
            responseText = responseText,
            actionCommand = actionCommand,
            targetName = targetName,
            messageBody = messageBody
        )
    }

    private fun calculateSentiment(text: String): Pair<String, Float> {
        val words = text.lowercase().split("\\s+".toRegex())
        var score = 0
        var matches = 0

        for (w in words) {
            if (positiveWords.containsKey(w)) {
                score += positiveWords[w] ?: 1
                matches++
            } else if (negativeWords.containsKey(w)) {
                score -= negativeWords[w] ?: 1
                matches++
            }
        }

        if (matches == 0) return Pair("neutral", 0.5f)
        val conf = min(1.0f, matches.toFloat() / words.size.coerceAtLeast(1))
        return when {
            score > 0 -> Pair("positive", conf)
            score < 0 -> Pair("negative", conf)
            else -> Pair("neutral", conf)
        }
    }

    private fun extractAppName(input: String): String {
        var clean = input.lowercase()
        val removeWords = listOf("open", "launch", "chalao", "kholo", "start", "app", "please")
        for (w in removeWords) {
            clean = clean.replace(w, "").trim()
        }
        return if (clean.isNotBlank()) clean else "application"
    }

    private fun extractContactName(input: String, keywords: List<String>): String? {
        var clean = input
        for (kw in keywords) {
            clean = clean.replace(Regex("(?i)\\b" + Regex.escape(kw) + "\\b"), "")
        }
        clean = clean.replace(Regex("(?i)\\b(to|for|person|naam|name|ko|call|on whatsapp|in whatsapp)\\b"), "").trim()
        return if (clean.isNotBlank()) clean else null
    }

    private fun parseSpokenIndexToken(input: String): Int {
        val low = input.lowercase()
        val d = Regex("\\b([1-9][0-9]?)\\b").find(low)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (d != null && d > 0) return d
        return when {
            Regex("\\b(first|1st|pehla|pahla)\\b").containsMatchIn(low) -> 1
            Regex("\\b(second|2nd|dusra|doosra)\\b").containsMatchIn(low) -> 2
            Regex("\\b(third|3rd|tisra|teesra)\\b").containsMatchIn(low) -> 3
            Regex("\\b(fourth|4th|chautha)\\b").containsMatchIn(low) -> 4
            Regex("\\b(fifth|5th|panchva|panchwa)\\b").containsMatchIn(low) -> 5
            else -> 1
        }
    }

    private fun extractContactAndMessage(input: String): Pair<String?, String?> {
        val parts = input.split(Regex("(?i)\\b(message|text|bolna|saying|that|ko)\\b"), 2)
        val contactPart = extractContactName(parts[0], listOf("whatsapp", "sms", "text", "send", "message karo", "whatsapp karo"))
        val msgPart = if (parts.size > 1 && parts[1].isNotBlank()) parts[1].trim() else null
        return Pair(contactPart, msgPart)
    }
}
