package com.vanie.ai.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.vanie.ai.MainActivity
import com.vanie.ai.R
import com.vanie.ai.api.ToolerApiSuite
import com.vanie.ai.api.VanieApiConfig
import com.vanie.ai.api.VanieOnlineApiClient
import com.vanie.ai.brain.VanieAgentOrchestrator
import com.vanie.ai.brain.VanieSelfLearningEngine
import com.vanie.ai.control.DeviceControlStep
import com.vanie.ai.control.VanieAutomationConfig
import com.vanie.ai.control.VanieDeviceController
import com.vanie.ai.control.VanieLiveControlRunner
import com.vanie.ai.control.VanieSystemControlApi
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.nlp.VanieNlpEngine
import com.vanie.ai.python.VaniePythonBridge
import com.vanie.ai.telephony.VanieContactMatcher
import com.vanie.ai.telephony.VaniePendingActionStore
import com.vanie.ai.telephony.VanieTelephonyController
import com.vanie.ai.util.VanieTtsUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class VanieVoiceService : Service(), RecognitionListener, TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "VanieVoiceService"
        private const val CHANNEL_ID = "VANIE_VOICE_SERVICE_CHANNEL"
        private const val NOTIFICATION_ID = 1001
        private const val PREFS_NAME = "VANIE_SETTINGS"
        private const val KEY_VOICE_ENABLED = "voice_wake_word_enabled"

        const val ACTION_CALL_STATE_CHANGED = "com.vanie.ai.action.BG_CALL_STATE_CHANGED"
        const val ACTION_STOP_SERVICE = "com.vanie.ai.action.BG_VOICE_STOP"
        const val EXTRA_IS_RINGING = "extra_is_ringing"
        const val EXTRA_IS_OFFHOOK = "extra_is_offhook"

        @Volatile
        var isForegroundUiListening = false
        @Volatile
        var isServiceRunning = false
        @Volatile
        var isCallRingingNow = false
        @Volatile
        var isCallActiveNow = false

        private val wakeWordRegex = Regex(
            "(?i)(?:\\b(?:hey|ok|okay|hi|hello)\\s+)?\\b(?:vanie|vani|vanni|vanee)\\b"
        )

        fun containsWakeWord(spoken: String): Boolean = wakeWordRegex.containsMatchIn(spoken)

        fun stripWakeWord(spoken: String): String {
            return wakeWordRegex.replace(spoken, " ")
                .replace(Regex("\\s+"), " ")
                .trim(' ', ',', '.', '?', '!')
        }

        fun setVoiceEnabled(context: Context, enabled: Boolean) {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putBoolean(KEY_VOICE_ENABLED, enabled).apply()
            val intent = Intent(appCtx, VanieVoiceService::class.java)
            if (enabled) {
                val hasAudioPermission = ContextCompat.checkSelfPermission(
                    appCtx,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

                if (hasAudioPermission) {
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            appCtx.startForegroundService(intent)
                        } else {
                            appCtx.startService(intent)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error starting voice service: ${e.message}", e)
                    }
                }
            } else {
                try {
                    appCtx.stopService(intent)
                } catch (e: Exception) {
                    Log.e(TAG, "Error stopping voice service: ${e.message}", e)
                }
            }
        }

        fun isVoiceEnabled(context: Context): Boolean {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val legacyEnabled = prefs.getBoolean(KEY_VOICE_ENABLED, false)
            val cfgEnabled = VanieAutomationConfig(context.applicationContext).load().bgVoiceControlEnabled
            return legacyEnabled || cfgEnabled
        }

        fun onCallStateChanged(context: Context, isRinging: Boolean, isOffhook: Boolean) {
            isCallRingingNow = isRinging
            isCallActiveNow = isOffhook
            val appCtx = context.applicationContext
            if (!isServiceRunning && !isVoiceEnabled(appCtx)) return
            val hasAudio = ContextCompat.checkSelfPermission(
                appCtx,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasAudio) return

            val intent = Intent(appCtx, VanieVoiceService::class.java).apply {
                action = ACTION_CALL_STATE_CHANGED
                putExtra(EXTRA_IS_RINGING, isRinging)
                putExtra(EXTRA_IS_OFFHOOK, isOffhook)
            }
            try {
                if (isServiceRunning) {
                    appCtx.startService(intent)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appCtx.startForegroundService(intent)
                } else {
                    appCtx.startService(intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not wake voice service on call state change: ${e.message}")
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    @Volatile
    private var isTtsReady = false
    @Volatile
    private var isTtsSpeaking = false

    private lateinit var nlpEngine: VanieNlpEngine
    private lateinit var deviceController: VanieDeviceController
    private lateinit var telephonyController: VanieTelephonyController
    private lateinit var automationConfig: VanieAutomationConfig
    private lateinit var systemControlApi: VanieSystemControlApi
    private lateinit var apiConfig: VanieApiConfig
    private lateinit var onlineApiClient: VanieOnlineApiClient
    private lateinit var agentOrchestrator: VanieAgentOrchestrator

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var isDestroyed = false
    @Volatile
    private var interactiveWindowUntilMs = 0L
    private var consecutiveHardErrors = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            VanieAutomationConfig(this).update { it.copy(bgVoiceControlEnabled = false) }
            getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_VOICE_ENABLED, false).apply()
            stopSelf()
            return START_NOT_STICKY
        }

        val hasAudioPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasAudioPermission || !isVoiceEnabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_CALL_STATE_CHANGED) {
            isCallRingingNow = intent.getBooleanExtra(EXTRA_IS_RINGING, isCallRingingNow)
            isCallActiveNow = intent.getBooleanExtra(EXTRA_IS_OFFHOOK, isCallActiveNow)
            if (!isCallRingingNow && !isCallActiveNow) {
                interactiveWindowUntilMs = 0L
            }
            consecutiveHardErrors = 0
            updateForegroundNotification(defaultStatusText())
            if ((isCallRingingNow || isCallActiveNow) && !isForegroundUiListening && !isTtsSpeaking) {
                scheduleRetryListening(120L)
            }
        }
        return START_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        try {
            val hasAudioPermission = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

            createNotificationChannel()
            val notification = buildForegroundNotification(defaultStatusText())

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (hasAudioPermission) {
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    Log.w(TAG, "RECORD_AUDIO permission missing; cannot start microphone foreground service.")
                    stopSelf()
                    return
                }
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }

            isServiceRunning = true
            nlpEngine = VanieNlpEngine(this)
            deviceController = VanieDeviceController(this)
            telephonyController = VanieTelephonyController(this)
            automationConfig = VanieAutomationConfig(this)
            systemControlApi = VanieSystemControlApi(this, deviceController, telephonyController, automationConfig)
            apiConfig = VanieApiConfig(this)
            onlineApiClient = VanieOnlineApiClient(this)
            agentOrchestrator = VanieAgentOrchestrator(
                onlineClient = onlineApiClient,
                toolerApis = ToolerApiSuite(this),
                learningEngine = VanieSelfLearningEngine(this)
            )

            try {
                tts = TextToSpeech(this, this)
            } catch (e: Exception) {
                Log.e(TAG, "TTS init error: ${e.message}", e)
            }

            if (hasAudioPermission && isVoiceEnabled(this)) {
                startListening()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in VanieVoiceService.onCreate: ${e.message}", e)
            isServiceRunning = false
            stopSelf()
        }
    }

    private fun defaultStatusText(): String {
        return when {
            isCallRingingNow -> "Call incoming — say 'VANIE' + pick / disconnect / mute / kiska call"
            isCallActiveNow -> "Live call — say 'VANIE' to switch modes, speaker, mute, or ask anything"
            else -> "BG Live Control active — say 'VANIE' + any command"
        }
    }

    private fun startListening() {
        if (isDestroyed || !isVoiceEnabled(this)) return
        if (isForegroundUiListening || isTtsSpeaking) {
            scheduleRetryListening(900L)
            return
        }

        val hasAudioPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasAudioPermission) return

        try {
            if (SpeechRecognizer.isRecognitionAvailable(this)) {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
                speechRecognizer?.setRecognitionListener(this)

                val silenceMs = if (isCallRingingNow || isCallActiveNow) 1100L else 1450L
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 750L)
                }
                speechRecognizer?.startListening(intent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "SpeechRecognizer startListening failed: ${e.message}", e)
            scheduleRetryListening(2500L)
        }
    }

    private fun scheduleRetryListening(delayMs: Long) {
        if (isDestroyed || !isVoiceEnabled(this)) return
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (!isDestroyed && isVoiceEnabled(this)) {
                startListening()
            }
        }, delayMs)
    }

    override fun onResults(results: Bundle?) {
        consecutiveHardErrors = 0
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        if (!matches.isNullOrEmpty()) {
            val spoken = matches.firstOrNull { containsWakeWord(it) } ?: matches[0]
            Log.d(TAG, "BG spoken text: $spoken")
            handleSpokenCommand(spoken)
        }
        val activeWindow = System.currentTimeMillis() < interactiveWindowUntilMs || VaniePendingActionStore.hasActive()
        if (isVoiceEnabled(this) && !isTtsSpeaking) {
            scheduleRetryListening(if (isCallRingingNow || activeWindow) 280L else 900L)
        }
    }

    private fun handleSpokenCommand(input: String) {
        val now = System.currentTimeMillis()
        val hasWake = containsWakeWord(input)
        val inFollowUpWindow = now < interactiveWindowUntilMs || VaniePendingActionStore.hasActive()
        if (!hasWake && !inFollowUpWindow) return

        val cleanCommand = if (hasWake) stripWakeWord(input) else input.trim()
        if (cleanCommand.isEmpty()) {
            interactiveWindowUntilMs = now + 18_000L
            updateForegroundNotification("Listening live... speak your command")
            speakOut("Yes, I am listening.")
            return
        }

        if (inFollowUpWindow && !hasWake && VanieContactMatcher.isRejectPhrase(cleanCommand) && !VaniePendingActionStore.hasActive()) {
            interactiveWindowUntilMs = 0L
            updateForegroundNotification(defaultStatusText())
            return
        }
        if (Regex("^(?:thanks|thank you|bye|bye bye|ab ho gaya|ok done|done)$", RegexOption.IGNORE_CASE).matches(cleanCommand)) {
            interactiveWindowUntilMs = 0L
            updateForegroundNotification(defaultStatusText())
            speakOut("Okay, reach out anytime.")
            return
        }

        // Keep live follow-up open for 18s after any "Hey VANIE" cue or pending call/message step
        interactiveWindowUntilMs = now + 18_000L

        serviceScope.launch {
            try {
                // 1. Compound step-by-step live device plan (offline instant)
                val compoundSteps = VanieLiveControlRunner.buildCompoundPlan(cleanCommand) { seg ->
                    nlpEngine.processMessage(seg)
                }
                if (compoundSteps != null) {
                    val report = systemControlApi.executeStepPlan(compoundSteps) { prog ->
                        updateForegroundNotification("Step ${prog.stepIndex}/${prog.totalSteps}: ${prog.currentLabel}")
                    }
                    updateForegroundNotification(defaultStatusText())
                    val spokenSummary = "Completed ${compoundSteps.size} live steps."
                    automationConfig.recordEvent("bg_live_plan", "$cleanCommand -> ${compoundSteps.size} steps")
                    speakOut(spokenSummary)
                    Log.d(TAG, report)
                    return@launch
                }

                // 2. Direct offline NLU device/call/message/pending command
                val offlineResult = nlpEngine.processMessage(cleanCommand)
                if (offlineResult.actionCommand != ActionCommand.NONE) {
                    val execFeedback = systemControlApi.executeAction(
                        offlineResult.actionCommand,
                        offlineResult.targetName,
                        offlineResult.messageBody
                    ) ?: offlineResult.responseText

                    automationConfig.recordEvent("bg_voice", "$cleanCommand -> $execFeedback")
                    updateForegroundNotification(defaultStatusText())

                    // Keep quiet when user asked VANIE to mute the incoming call ringer
                    if (offlineResult.actionCommand == ActionCommand.MUTE_CALL && isCallRingingNow) {
                        return@launch
                    }
                    speakOut(execFeedback)
                    return@launch
                }

                // 3. Fallback to AI Agent Orchestrator (supports online AI multi-step plans + tools)
                val settings = apiConfig.load()
                val hasNet = onlineApiClient.isNetworkAvailable()
                val deviceCtx = "Battery ${deviceController.getBatteryPercentage()}%, Audio ${deviceController.getRingerModeName()}"
                val resolution = agentOrchestrator.processQuery(
                    query = cleanCommand,
                    offlineNlp = offlineResult,
                    settings = settings,
                    hasInternet = hasNet,
                    history = emptyList(),
                    deviceContextSummary = deviceCtx,
                    nluActionResolver = { desc -> nlpEngine.processMessage(desc).actionCommand },
                    hasPendingDraftOrAlarm = VaniePendingActionStore.hasActive()
                )

                val replyToSpeak = if (resolution.plannedSteps.isNotEmpty()) {
                    val steps = resolution.plannedSteps.map {
                        DeviceControlStep(it.action, it.target, it.message)
                    }
                    systemControlApi.executeStepPlan(steps) { prog ->
                        updateForegroundNotification("Step ${prog.stepIndex}/${prog.totalSteps}: ${prog.currentLabel}")
                    }
                    updateForegroundNotification(defaultStatusText())
                    resolution.responseText.ifBlank { "Executed ${steps.size} live steps." }
                } else if (resolution.actionCommand != ActionCommand.NONE) {
                    systemControlApi.executeAction(
                        resolution.actionCommand,
                        resolution.targetName,
                        resolution.messageBody
                    ) ?: resolution.responseText
                } else {
                    resolution.responseText
                }

                automationConfig.recordEvent("bg_voice_ai", "$cleanCommand -> ${replyToSpeak.take(80)}")
                speakOut(replyToSpeak)
            } catch (e: Exception) {
                Log.e(TAG, "BG voice execution error: ${e.message}", e)
                updateForegroundNotification(defaultStatusText())
            }
        }
    }

    private fun speakOut(text: String) {
        val clean = VanieTtsUtils.cleanTextForTts(text)
        if (clean.isBlank() || !isTtsReady) return
        isTtsSpeaking = true
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
            VanieTtsUtils.speakExpressive(tts, clean, "VANIE_BG_SPEECH")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            try {
                val res = tts?.setLanguage(Locale.US)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale.getDefault()
                }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        isTtsSpeaking = true
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        isTtsSpeaking = false
                        scheduleRetryListening(350L)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        isTtsSpeaking = false
                        scheduleRetryListening(350L)
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.postDelayed({
                            if (tts?.isSpeaking != true) {
                                isTtsSpeaking = false
                                scheduleRetryListening(if (isCallRingingNow) 220L else 550L)
                            }
                        }, 220L)
                    }
                })
            } catch (e: Exception) {
                Log.e(TAG, "TTS setup error: ${e.message}", e)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "VANIE Background Live Control",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun updateForegroundNotification(statusText: String) {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIFICATION_ID, buildForegroundNotification(statusText))
        } catch (_: Exception) {
        }
    }

    private fun buildForegroundNotification(statusText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, VanieVoiceService::class.java).apply { action = ACTION_STOP_SERVICE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("VANIE Live Device Control")
            .setContentText(statusText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(statusText))
            .setSmallIcon(R.drawable.ic_vanie_notification)
            .setContentIntent(openAppIntent)
            .addAction(0, "Pause BG", stopIntent)
            .setOngoing(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onError(error: Int) {
        if (isDestroyed || !isVoiceEnabled(this)) return

        when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                Log.w(TAG, "Stopping voice service due to missing audio permission")
                stopSelf()
            }
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                consecutiveHardErrors = 0
                scheduleRetryListening(if (isCallRingingNow) 300L else 950L)
            }
            else -> {
                consecutiveHardErrors = (consecutiveHardErrors + 1).coerceAtMost(6)
                val backoffMs = (1800L * consecutiveHardErrors).coerceAtMost(12_000L)
                scheduleRetryListening(backoffMs)
            }
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onPartialResults(partialResults: Bundle?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    override fun onDestroy() {
        isDestroyed = true
        isServiceRunning = false
        isTtsSpeaking = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.e(TAG, "Error destroying speechRecognizer: ${e.message}", e)
        }
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down TTS: ${e.message}", e)
        }
        serviceScope.cancel()
        super.onDestroy()
    }
}
