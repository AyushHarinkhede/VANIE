package com.vanie.ai.control

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class AutomationSettingsSnapshot(
    val bgVoiceControlEnabled: Boolean = false,
    val autoAnnounceIncomingCalls: Boolean = false,
    val autoAnswerCalls: Boolean = false,
    val autoAnswerDelaySec: Int = 3,
    val autoAnswerSpeakerAndGreet: Boolean = true,
    val autoReplyMissedCalls: Boolean = false,
    val autoReplyMessages: Boolean = false,
    val autoReadMessages: Boolean = false,
    val autoReplyUseOnlineAi: Boolean = true,
    val stepByStepFeedbackEnabled: Boolean = true,
    val localControlApiEnabled: Boolean = false,
    val localControlPort: Int = 8765,
    val localApiToken: String = "",
    val callGreetingTemplate: String = "Hello, VANIE answered this call in hands-free mode. Please leave a message or call back shortly.",
    val busyReplyTemplate: String = "Sorry, I can't take your call right now. I'll get back to you shortly."
)

data class AutomationEventEntry(
    val timestamp: String,
    val category: String,
    val summary: String
)

/**
 * Persistent configuration and bounded audit log for autonomous device integration:
 * call auto-answer, missed-call auto-reply, notification auto-reply, and local system control API.
 */
class VanieAutomationConfig(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun load(): AutomationSettingsSnapshot {
        var token = prefs.getString(KEY_LOCAL_TOKEN, "") ?: ""
        if (token.isBlank()) {
            token = UUID.randomUUID().toString().replace("-", "").take(24)
            prefs.edit().putString(KEY_LOCAL_TOKEN, token).apply()
        }
        return AutomationSettingsSnapshot(
            bgVoiceControlEnabled = prefs.getBoolean(KEY_BG_VOICE_CONTROL, false),
            autoAnnounceIncomingCalls = prefs.getBoolean(KEY_AUTO_ANNOUNCE_CALLS, false),
            autoAnswerCalls = prefs.getBoolean(KEY_AUTO_ANSWER, false),
            autoAnswerDelaySec = prefs.getInt(KEY_AUTO_ANSWER_DELAY, 3).coerceIn(1, 15),
            autoAnswerSpeakerAndGreet = prefs.getBoolean(KEY_AUTO_ANSWER_SPEAKER, true),
            autoReplyMissedCalls = prefs.getBoolean(KEY_AUTO_REPLY_MISSED, false),
            autoReplyMessages = prefs.getBoolean(KEY_AUTO_REPLY_MSG, false),
            autoReadMessages = prefs.getBoolean(KEY_AUTO_READ_MSG, false),
            autoReplyUseOnlineAi = prefs.getBoolean(KEY_AUTO_REPLY_ONLINE_AI, true),
            stepByStepFeedbackEnabled = prefs.getBoolean(KEY_STEP_FEEDBACK, true),
            localControlApiEnabled = prefs.getBoolean(KEY_LOCAL_API_ENABLED, false),
            localControlPort = prefs.getInt(KEY_LOCAL_API_PORT, 8765).coerceIn(1025, 65535),
            localApiToken = token,
            callGreetingTemplate = prefs.getString(KEY_CALL_GREETING, null)?.takeIf { it.isNotBlank() }
                ?: "Hello, VANIE answered this call in hands-free mode. Please leave a message or call back shortly.",
            busyReplyTemplate = prefs.getString(KEY_BUSY_REPLY, null)?.takeIf { it.isNotBlank() }
                ?: "Sorry, I can't take your call right now. I'll get back to you shortly."
        )
    }

    fun save(snapshot: AutomationSettingsSnapshot) {
        val safeToken = snapshot.localApiToken.ifBlank {
            UUID.randomUUID().toString().replace("-", "").take(24)
        }
        prefs.edit()
            .putBoolean(KEY_BG_VOICE_CONTROL, snapshot.bgVoiceControlEnabled)
            .putBoolean(KEY_AUTO_ANNOUNCE_CALLS, snapshot.autoAnnounceIncomingCalls)
            .putBoolean(KEY_AUTO_ANSWER, snapshot.autoAnswerCalls)
            .putInt(KEY_AUTO_ANSWER_DELAY, snapshot.autoAnswerDelaySec.coerceIn(1, 15))
            .putBoolean(KEY_AUTO_ANSWER_SPEAKER, snapshot.autoAnswerSpeakerAndGreet)
            .putBoolean(KEY_AUTO_REPLY_MISSED, snapshot.autoReplyMissedCalls)
            .putBoolean(KEY_AUTO_REPLY_MSG, snapshot.autoReplyMessages)
            .putBoolean(KEY_AUTO_READ_MSG, snapshot.autoReadMessages)
            .putBoolean(KEY_AUTO_REPLY_ONLINE_AI, snapshot.autoReplyUseOnlineAi)
            .putBoolean(KEY_STEP_FEEDBACK, snapshot.stepByStepFeedbackEnabled)
            .putBoolean(KEY_LOCAL_API_ENABLED, snapshot.localControlApiEnabled)
            .putInt(KEY_LOCAL_API_PORT, snapshot.localControlPort.coerceIn(1025, 65535))
            .putString(KEY_LOCAL_TOKEN, safeToken)
            .putString(KEY_CALL_GREETING, snapshot.callGreetingTemplate.trim())
            .putString(KEY_BUSY_REPLY, snapshot.busyReplyTemplate.trim())
            .apply()
    }

    fun update(transform: (AutomationSettingsSnapshot) -> AutomationSettingsSnapshot): AutomationSettingsSnapshot {
        val updated = transform(load())
        save(updated)
        return updated
    }

    fun recordEvent(category: String, summary: String) {
        try {
            val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            val list = getRecentEvents().toMutableList()
            list.add(AutomationEventEntry(stamp, category, summary.take(180)))
            while (list.size > 20) list.removeAt(0)
            prefs.edit().putString(KEY_EVENTS_LOG, gson.toJson(list)).apply()
        } catch (_: Exception) {
        }
    }

    fun getRecentEvents(): List<AutomationEventEntry> {
        return try {
            val raw = prefs.getString(KEY_EVENTS_LOG, null) ?: return emptyList()
            val type = object : TypeToken<List<AutomationEventEntry>>() {}.type
            gson.fromJson(raw, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val PREFS_NAME = "vanie_automation_config"
        private const val KEY_BG_VOICE_CONTROL = "bg_voice_control_enabled"
        private const val KEY_AUTO_ANNOUNCE_CALLS = "auto_announce_incoming_calls"
        private const val KEY_AUTO_ANSWER = "auto_answer_calls"
        private const val KEY_AUTO_ANSWER_DELAY = "auto_answer_delay_sec"
        private const val KEY_AUTO_ANSWER_SPEAKER = "auto_answer_speaker_greet"
        private const val KEY_AUTO_REPLY_MISSED = "auto_reply_missed_calls"
        private const val KEY_AUTO_REPLY_MSG = "auto_reply_messages"
        private const val KEY_AUTO_READ_MSG = "auto_read_messages"
        private const val KEY_AUTO_REPLY_ONLINE_AI = "auto_reply_online_ai"
        private const val KEY_STEP_FEEDBACK = "step_by_step_feedback_enabled"
        private const val KEY_LOCAL_API_ENABLED = "local_control_api_enabled"
        private const val KEY_LOCAL_API_PORT = "local_control_api_port"
        private const val KEY_LOCAL_TOKEN = "local_control_api_token"
        private const val KEY_CALL_GREETING = "call_greeting_template"
        private const val KEY_BUSY_REPLY = "busy_reply_template"
        private const val KEY_EVENTS_LOG = "automation_events_log"
    }
}
