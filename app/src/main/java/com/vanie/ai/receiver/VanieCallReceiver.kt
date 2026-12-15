package com.vanie.ai.receiver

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
import com.vanie.ai.telephony.VanieTelephonyController
import com.vanie.ai.util.VanieTtsUtils
import java.util.Locale

class VanieCallReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "VanieCallReceiver"
        private var tts: TextToSpeech? = null
        @Volatile
        private var isTtsReady = false
        private val mainHandler = Handler(Looper.getMainLooper())
        private var pendingAutoAnswerRunnable: Runnable? = null

        @Volatile
        var lastCallerNumber: String? = null
        @Volatile
        var lastCallerName: String? = null
        @Volatile
        private var wasRinging: Boolean = false
        @Volatile
        private var wasAnswered: Boolean = false
        @Volatile
        private var lastMissedReplyNumber: String? = null
        @Volatile
        private var lastMissedReplyAtMs: Long = 0L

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
                    wasRinging = true
                    wasAnswered = false

                    val resolvedName = if (!incomingNumber.isNullOrBlank()) {
                        lastCallerNumber = incomingNumber
                        VanieTelephonyController(appCtx).resolvePhoneNumber(incomingNumber) ?: incomingNumber
                    } else {
                        lastCallerName ?: "Unknown Caller"
                    }
                    lastCallerName = resolvedName

                    Log.d(TAG, "Incoming call ringing: $resolvedName ($incomingNumber)")
                    ensureTtsAndSpeak(
                        appCtx,
                        "Incoming call from $resolvedName.",
                        "VANIE_CALL_ID"
                    )

                    if (settings.autoAnswerCalls) {
                        cancelPendingAutoAnswer()
                        val delayMs = (settings.autoAnswerDelaySec * 1000L).coerceIn(1000L, 15000L)
                        val runnable = Runnable {
                            if (!wasRinging || wasAnswered) return@Runnable
                            val answered = answerCall(appCtx)
                            if (answered) {
                                wasAnswered = true
                                automationCfg.recordEvent(
                                    category = "auto_answer",
                                    summary = "Auto-answered incoming call from $resolvedName"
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
                    wasAnswered = true
                    cancelPendingAutoAnswer()
                }

                TelephonyManager.EXTRA_STATE_IDLE -> {
                    cancelPendingAutoAnswer()
                    val missedOrRejected = wasRinging && !wasAnswered
                    wasRinging = false
                    wasAnswered = false

                    val callerNum = lastCallerNumber
                    if (missedOrRejected && settings.autoReplyMissedCalls && !callerNum.isNullOrBlank()) {
                        val now = System.currentTimeMillis()
                        val sameRecent = callerNum == lastMissedReplyNumber && (now - lastMissedReplyAtMs) < 60_000L
                        if (!sameRecent) {
                            lastMissedReplyNumber = callerNum
                            lastMissedReplyAtMs = now
                            val resultMsg = VanieTelephonyController(appCtx)
                                .sendSms(callerNum, settings.busyReplyTemplate)
                            automationCfg.recordEvent(
                                category = "call_auto_reply",
                                summary = "Missed/rejected call auto-reply to ${lastCallerName ?: callerNum}: $resultMsg"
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
        pendingAutoAnswerRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingAutoAnswerRunnable = null
    }

    fun answerCall(context: Context): Boolean {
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
        // Fallback across OEM dialers via Accessibility click
        return VanieAccessibilityService.clickIncomingCallAnswerButton()
    }

    fun cutCall(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            return try {
                @Suppress("DEPRECATION")
                telecomManager?.endCall() ?: false
            } catch (e: SecurityException) {
                Log.e(TAG, "Permission required to end call: ${e.message}")
                false
            } catch (e: Exception) {
                Log.e(TAG, "Error ending call: ${e.message}")
                false
            }
        }
        return false
    }
}
