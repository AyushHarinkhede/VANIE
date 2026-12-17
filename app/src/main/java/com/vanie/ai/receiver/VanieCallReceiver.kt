package com.vanie.ai.receiver

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import com.vanie.ai.accessibility.VanieAccessibilityService
import com.vanie.ai.control.VanieAutomationConfig
import com.vanie.ai.service.VanieVoiceService
import com.vanie.ai.telephony.VanieTelephonyController
import com.vanie.ai.util.VanieTtsUtils
import java.util.Locale

enum class CallPhase {
    IDLE,
    RINGING,
    OFFHOOK
}

data class LiveCallStateSnapshot(
    val phase: CallPhase,
    val callerName: String?,
    val callerNumber: String?,
    val ringerSilenced: Boolean,
    val micMuted: Boolean,
    val ringStartTimeMs: Long,
    val callStartTimeMs: Long
)

class VanieCallReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "VanieCallReceiver"
        private var tts: TextToSpeech? = null
        @Volatile
        private var isTtsReady = false
        private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
        private var pendingAutoAnswerRunnable: Runnable? = null
        private var pendingAnnounceRunnable: Runnable? = null

        @Volatile
        var currentCallPhase: CallPhase = CallPhase.IDLE
        @Volatile
        var lastCallerNumber: String? = null
        @Volatile
        var lastCallerName: String? = null
        @Volatile
        var previousCallerNumber: String? = null
        @Volatile
        var previousCallerName: String? = null
        @Volatile
        var isRingerSilenced: Boolean = false
        @Volatile
        var isMicMuted: Boolean = false
        @Volatile
        var ringStartTimeMs: Long = 0L
        @Volatile
        var callStartTimeMs: Long = 0L
        @Volatile
        private var wasRinging: Boolean = false
        @Volatile
        private var wasAnswered: Boolean = false
        @Volatile
        private var announcedCurrentCall: Boolean = false
        @Volatile
        private var ringStreamMutedByVanie: Boolean = false
        @Volatile
        private var lastMissedReplyNumber: String? = null
        @Volatile
        private var lastMissedReplyAtMs: Long = 0L

        fun getLiveCallSnapshot(): LiveCallStateSnapshot {
            return LiveCallStateSnapshot(
                phase = currentCallPhase,
                callerName = lastCallerName ?: previousCallerName,
                callerNumber = lastCallerNumber ?: previousCallerNumber,
                ringerSilenced = isRingerSilenced,
                micMuted = isMicMuted,
                ringStartTimeMs = ringStartTimeMs,
                callStartTimeMs = callStartTimeMs
            )
        }

        fun shouldAnnounceIncomingCall(
            autoAnnounceEnabled: Boolean,
            alreadyAnnounced: Boolean,
            isRingerMutedOrSilent: Boolean,
            isRingerSilencedByUser: Boolean
        ): Boolean {
            return autoAnnounceEnabled &&
                !alreadyAnnounced &&
                !isRingerMutedOrSilent &&
                !isRingerSilencedByUser
        }

        fun isDeviceRingerQuiet(context: Context): Boolean {
            return try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                val ringerModeQuiet = am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL
                val zeroRingVol = am != null && am.getStreamVolume(AudioManager.STREAM_RING) <= 0
                val dndActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && nm != null) {
                    nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                } else false
                ringerModeQuiet || zeroRingVol || dndActive
            } catch (_: Exception) {
                false
            }
        }

        fun getCallerInfoSummary(): String {
            return when (currentCallPhase) {
                CallPhase.RINGING -> {
                    val who = lastCallerName?.takeIf { it.isNotBlank() }
                        ?: lastCallerNumber?.takeIf { it.isNotBlank() }
                        ?: "an unknown number"
                    val numSuffix = if (!lastCallerName.isNullOrBlank() &&
                        !lastCallerNumber.isNullOrBlank() &&
                        lastCallerName != lastCallerNumber
                    ) " ($lastCallerNumber)" else ""
                    "Incoming call is from $who$numSuffix."
                }
                CallPhase.OFFHOOK -> {
                    val who = lastCallerName?.takeIf { it.isNotBlank() }
                        ?: lastCallerNumber?.takeIf { it.isNotBlank() }
                        ?: "a caller"
                    "You are currently on a call with $who."
                }
                CallPhase.IDLE -> {
                    val recent = lastCallerName ?: previousCallerName ?: lastCallerNumber ?: previousCallerNumber
                    if (!recent.isNullOrBlank()) {
                        "No active incoming call right now. Last caller was $recent."
                    } else {
                        "No active or recent incoming call recorded."
                    }
                }
            }
        }

        fun stopAnyCallAnnouncement() {
            cancelPendingAnnounce()
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
        }

        private fun cancelPendingAnnounce() {
            pendingAnnounceRunnable?.let {
                mainHandler.removeCallbacks(it)
                pendingAnnounceRunnable = null
            }
        }

        private fun ensureTtsAndSpeak(context: Context, message: String, utteranceId: String) {
            val clean = VanieTtsUtils.cleanTextForTts(message)
            if (clean.isBlank()) return

            val currentTts = tts
            if (currentTts != null && isTtsReady) {
                VanieTtsUtils.speakExpressive(currentTts, clean, utteranceId)
                return
            }

            try {
                tts = TextToSpeech(context.applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        isTtsReady = true
                        try {
                            tts?.language = Locale.US
                        } catch (_: Exception) {
                        }
                        VanieTtsUtils.speakExpressive(tts, clean, utteranceId)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "TTS creation error: ${e.message}", e)
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        try {
            if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
            @Suppress("DEPRECATION")
            val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

            val appCtx = context.applicationContext
            val automationCfg = VanieAutomationConfig(appCtx)
            val settings = automationCfg.load()

            when (state) {
                TelephonyManager.EXTRA_STATE_RINGING -> {
                    val isFreshRing = currentCallPhase != CallPhase.RINGING
                    currentCallPhase = CallPhase.RINGING
                    wasRinging = true
                    wasAnswered = false

                    if (isFreshRing) {
                        previousCallerNumber = lastCallerNumber ?: previousCallerNumber
                        previousCallerName = lastCallerName ?: previousCallerName
                        lastCallerNumber = null
                        lastCallerName = null
                        isRingerSilenced = false
                        isMicMuted = false
                        announcedCurrentCall = false
                        ringStartTimeMs = System.currentTimeMillis()
                    }

                    if (!incomingNumber.isNullOrBlank()) {
                        lastCallerNumber = incomingNumber
                        val resolved = VanieTelephonyController(appCtx).resolvePhoneNumber(incomingNumber) ?: incomingNumber
                        lastCallerName = resolved
                    } else if (lastCallerName == null) {
                        lastCallerName = "Unknown Caller"
                    }

                    val displayCaller = lastCallerName ?: lastCallerNumber ?: "Unknown Caller"
                    Log.d(TAG, "Incoming call ringing (silent-first): $displayCaller ($incomingNumber)")

                    // Immediately alert background voice listener so user can say "VANIE pick/disconnect/mute/kiska call hai"
                    VanieVoiceService.onCallStateChanged(appCtx, isRinging = true, isOffhook = false)

                    // Only announce caller automatically if user explicitly opted in AND phone is not muted/silent AND once per call
                    if (shouldAnnounceIncomingCall(
                            autoAnnounceEnabled = settings.autoAnnounceIncomingCalls,
                            alreadyAnnounced = announcedCurrentCall,
                            isRingerMutedOrSilent = isDeviceRingerQuiet(appCtx),
                            isRingerSilencedByUser = isRingerSilenced
                        )
                    ) {
                        cancelPendingAnnounce()
                        val delayWaitMs = if (incomingNumber.isNullOrBlank()) 550L else 120L
                        val announceTask = Runnable {
                            if (currentCallPhase != CallPhase.RINGING) return@Runnable
                            if (!shouldAnnounceIncomingCall(
                                    autoAnnounceEnabled = settings.autoAnnounceIncomingCalls,
                                    alreadyAnnounced = announcedCurrentCall,
                                    isRingerMutedOrSilent = isDeviceRingerQuiet(appCtx),
                                    isRingerSilencedByUser = isRingerSilenced
                                )
                            ) return@Runnable
                            announcedCurrentCall = true
                            val callerNow = lastCallerName ?: lastCallerNumber ?: "Unknown Caller"
                            ensureTtsAndSpeak(appCtx, "Incoming call from $callerNow.", "VANIE_CALL_ID")
                        }
                        pendingAnnounceRunnable = announceTask
                        mainHandler.postDelayed(announceTask, delayWaitMs)
                    }

                    if (settings.autoAnswerCalls && isFreshRing) {
                        cancelPendingAutoAnswer()
                        val delayMs = (settings.autoAnswerDelaySec * 1000L).coerceIn(1000L, 15000L)
                        val runnable = Runnable {
                            if (!wasRinging || wasAnswered || currentCallPhase != CallPhase.RINGING) return@Runnable
                            val answered = answerCall(appCtx)
                            if (answered) {
                                wasAnswered = true
                                val answeredCaller = lastCallerName ?: lastCallerNumber ?: "Unknown Caller"
                                automationCfg.recordEvent(
                                    category = "auto_answer",
                                    summary = "Auto-answered incoming call from $answeredCaller"
                                )
                                if (settings.autoAnswerSpeakerAndGreet) {
                                    mainHandler.postDelayed({
                                        try {
                                            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                                            @Suppress("DEPRECATION")
                                            am?.isSpeakerphoneOn = true
                                        } catch (_: Exception) {
                                        }
                                        ensureTtsAndSpeak(
                                            appCtx,
                                            settings.callGreetingTemplate,
                                            "VANIE_CALL_GREET"
                                        )
                                    }, 650L)
                                }
                            }
                        }
                        pendingAutoAnswerRunnable = runnable
                        mainHandler.postDelayed(runnable, delayMs)
                    }
                }

                TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                    currentCallPhase = CallPhase.OFFHOOK
                    wasAnswered = true
                    callStartTimeMs = System.currentTimeMillis()
                    cancelPendingAutoAnswer()
                    stopAnyCallAnnouncement()
                    VanieVoiceService.onCallStateChanged(appCtx, isRinging = false, isOffhook = true)
                }

                TelephonyManager.EXTRA_STATE_IDLE -> {
                    currentCallPhase = CallPhase.IDLE
                    cancelPendingAutoAnswer()
                    stopAnyCallAnnouncement()
                    restoreRingStreamIfMutedByVanie(appCtx)
                    val missedOrRejected = wasRinging && !wasAnswered
                    wasRinging = false
                    wasAnswered = false
                    isRingerSilenced = false
                    isMicMuted = false
                    announcedCurrentCall = false

                    val callerNum = lastCallerNumber
                    val callerLabel = lastCallerName
                    if (!callerLabel.isNullOrBlank() || !callerNum.isNullOrBlank()) {
                        previousCallerName = callerLabel ?: previousCallerName
                        previousCallerNumber = callerNum ?: previousCallerNumber
                    }

                    VanieVoiceService.onCallStateChanged(appCtx, isRinging = false, isOffhook = false)

                    if (missedOrRejected && settings.autoReplyMissedCalls && !callerNum.isNullOrBlank()) {
                        val now = System.currentTimeMillis()
                        val sameRecent = callerNum == lastMissedReplyNumber && (now - lastMissedReplyAtMs) < 60_000L
                        if (!sameRecent) {
                            lastMissedReplyNumber = callerNum
                            lastMissedReplyAtMs = now
                            val resultMsg = VanieTelephonyController(appCtx)
                                .sendSmsDirect(callerNum, callerLabel ?: callerNum, settings.busyReplyTemplate)
                            automationCfg.recordEvent(
                                category = "call_auto_reply",
                                summary = "Missed/rejected call auto-reply to ${callerLabel ?: callerNum}: $resultMsg"
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error processing phone state broadcast: ${e.message}", e)
        }
    }

    private fun cancelPendingAutoAnswer() {
        pendingAutoAnswerRunnable?.let {
            mainHandler.removeCallbacks(it)
            pendingAutoAnswerRunnable = null
        }
    }

    private fun restoreRingStreamIfMutedByVanie(context: Context) {
        if (!ringStreamMutedByVanie) return
        ringStreamMutedByVanie = false
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_UNMUTE, 0)
        } catch (_: Exception) {
        }
    }

    fun answerCall(context: Context): Boolean {
        stopAnyCallAnnouncement()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            try {
                @Suppress("DEPRECATION")
                telecomManager?.acceptRingingCall()
                return true
            } catch (e: SecurityException) {
                Log.e(TAG, "Permission required to accept ringing call: ${e.message}")
            } catch (e: Exception) {
                Log.e(TAG, "Error accepting ringing call: ${e.message}")
            }
        }
        return VanieAccessibilityService.clickIncomingCallAnswerButton()
    }

    fun cutCall(context: Context): Boolean {
        stopAnyCallAnnouncement()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            try {
                @Suppress("DEPRECATION")
                if (telecomManager?.endCall() == true) {
                    return true
                }
            } catch (e: SecurityException) {
                Log.e(TAG, "Permission required to end call: ${e.message}")
            } catch (e: Exception) {
                Log.e(TAG, "Error ending call: ${e.message}")
            }
        }
        return VanieAccessibilityService.clickIncomingCallDeclineButton()
    }

    fun silenceCallRinger(context: Context): Boolean {
        stopAnyCallAnnouncement()
        isRingerSilenced = true
        var silenced = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                @Suppress("DEPRECATION")
                telecomManager?.silenceRinger()
                silenced = true
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }
        if (!silenced) {
            try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am != null) {
                    am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0)
                    ringStreamMutedByVanie = true
                    silenced = true
                }
            } catch (_: Exception) {
            }
        }
        return silenced
    }

    fun muteActiveCallMic(context: Context, mute: Boolean): Boolean {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
            am.isMicrophoneMute = mute
            isMicMuted = mute
            true
        } catch (_: Exception) {
            VanieAccessibilityService.clickCallMuteButton()
        }
    }
}
