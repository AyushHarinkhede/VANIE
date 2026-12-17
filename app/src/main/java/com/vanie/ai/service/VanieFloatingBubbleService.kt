package com.vanie.ai.service

import android.Manifest
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.vanie.ai.MainActivity
import com.vanie.ai.R
import com.vanie.ai.api.ChatHistoryTurn
import com.vanie.ai.api.ToolerApiSuite
import com.vanie.ai.api.VanieApiConfig
import com.vanie.ai.api.VanieOnlineApiClient
import com.vanie.ai.brain.VanieAgentOrchestrator
import com.vanie.ai.brain.VanieOfflineChatEngine
import com.vanie.ai.brain.VanieSelfLearningEngine
import com.vanie.ai.control.DeviceControlStep
import com.vanie.ai.control.VanieAutomationConfig
import com.vanie.ai.control.VanieDeviceController
import com.vanie.ai.control.VanieLiveControlRunner
import com.vanie.ai.control.VanieSystemControlApi
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.nlp.VanieNlpEngine
import com.vanie.ai.nlp.VanieQueryUnderstanding
import com.vanie.ai.python.VaniePythonBridge
import com.vanie.ai.receiver.VanieCallReceiver
import com.vanie.ai.telephony.PendingActionKind
import com.vanie.ai.telephony.VaniePendingActionStore
import com.vanie.ai.telephony.VanieTelephonyController
import com.vanie.ai.util.VanieChatStorage
import com.vanie.ai.util.VanieResponseFormatter
import com.vanie.ai.util.VanieTtsUtils
import com.vanie.ai.util.VanieVoiceTranscriptProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

private enum class BubblePhase {
    LISTENING,
    SPEAKING,
    THINKING,
    IDLE
}

/**
 * Floating overlay bubble foreground service that keeps VANIE's continuous voice
 * control alive when the app moves into background RAM, letting the user control
 * any open app, confirm calls/messages, and toggle system controls over every screen.
 */
class VanieFloatingBubbleService : Service(), TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "VanieFloatingBubble"
        private const val CHANNEL_ID = "VANIE_BUBBLE_OVERLAY_CHANNEL"
        private const val NOTIFICATION_ID = 1002

        const val ACTION_SHOW_BUBBLE = "com.vanie.ai.action.SHOW_LIVE_BUBBLE"
        const val ACTION_HIDE_BUBBLE = "com.vanie.ai.action.HIDE_LIVE_BUBBLE"
        const val EXTRA_AUTO_START_VOICE = "extra_auto_start_voice"

        @Volatile
        var isBubbleRunning = false

        @Volatile
        private var sessionContinuousVoiceActive = false

        fun canDrawOverlay(context: Context): Boolean {
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
        }

        fun wasVoiceSessionActive(): Boolean = sessionContinuousVoiceActive

        fun showBubble(context: Context, autoStartVoice: Boolean = true) {
            val appCtx = context.applicationContext
            if (!canDrawOverlay(appCtx)) return
            val hasAudio = ContextCompat.checkSelfPermission(
                appCtx,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasAudio) return

            sessionContinuousVoiceActive = autoStartVoice
            val intent = Intent(appCtx, VanieFloatingBubbleService::class.java).apply {
                action = ACTION_SHOW_BUBBLE
                putExtra(EXTRA_AUTO_START_VOICE, autoStartVoice)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appCtx.startForegroundService(intent)
                } else {
                    appCtx.startService(intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start floating bubble: ${e.message}")
            }
        }

        fun hideBubble(context: Context) {
            val appCtx = context.applicationContext
            isBubbleRunning = false
            try {
                appCtx.stopService(Intent(appCtx, VanieFloatingBubbleService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bubbleHistory = mutableListOf<ChatHistoryTurn>()

    private var windowManager: WindowManager? = null
    private var rootContainer: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var orbView: FloatingBubbleOrbView? = null
    private var statusCard: LinearLayout? = null
    private var captionTitleView: TextView? = null
    private var captionBodyView: TextView? = null
    private var toggleMicBtnView: TextView? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    @Volatile
    private var isTtsReady = false
    @Volatile
    private var isDestroyed = false
    @Volatile
    private var closeAfterSpeech = false
    @Volatile
    private var pauseAutoListenAfterCall = false
    @Volatile
    private var currentPhase = BubblePhase.IDLE

    private var lastPartialAtMs = 0L
    private var accumulatedDraft = ""
    private var rmsLevel = 0.1f
    private var hardErrors = 0

    private lateinit var pythonBridge: VaniePythonBridge
    private lateinit var nlpEngine: VanieNlpEngine
    private lateinit var deviceController: VanieDeviceController
    private lateinit var telephonyController: VanieTelephonyController
    private lateinit var automationConfig: VanieAutomationConfig
    private lateinit var systemControlApi: VanieSystemControlApi
    private lateinit var apiConfig: VanieApiConfig
    private lateinit var onlineApiClient: VanieOnlineApiClient
    private lateinit var selfLearningEngine: VanieSelfLearningEngine
    private lateinit var agentOrchestrator: VanieAgentOrchestrator

    private val restartListenRunnable = Runnable {
        if (!isDestroyed && sessionContinuousVoiceActive && currentPhase == BubblePhase.IDLE) {
            startBubbleListening()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val hasAudio = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!canDrawOverlay(this) || !hasAudio) {
            stopSelf()
            return
        }

        createNotificationChannel()
        val notif = buildNotification("Floating Live Control active")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }

        isBubbleRunning = true
        VanieVoiceService.isForegroundUiListening = true

        pythonBridge = VaniePythonBridge(this)
        nlpEngine = VanieNlpEngine(this)
        deviceController = VanieDeviceController(this)
        telephonyController = VanieTelephonyController(this)
        automationConfig = VanieAutomationConfig(this)
        systemControlApi = VanieSystemControlApi(this, deviceController, telephonyController, automationConfig)
        apiConfig = VanieApiConfig(this)
        onlineApiClient = VanieOnlineApiClient(this)
        selfLearningEngine = VanieSelfLearningEngine(this)
        agentOrchestrator = VanieAgentOrchestrator(onlineApiClient, ToolerApiSuite(this), selfLearningEngine)
        textToSpeech = TextToSpeech(this, this)

        createOverlayView()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HIDE_BUBBLE) {
            sessionContinuousVoiceActive = false
            stopSelf()
            return START_NOT_STICKY
        }
        val autoVoice = intent?.getBooleanExtra(EXTRA_AUTO_START_VOICE, true) ?: true
        sessionContinuousVoiceActive = autoVoice
        if (autoVoice && currentPhase == BubblePhase.IDLE) {
            mainHandler.postDelayed({ startBubbleListening() }, 240L)
        } else {
            updatePhaseUi(BubblePhase.IDLE, "Tap orb to talk")
        }
        return START_NOT_STICKY
    }

    private fun createOverlayView() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(160)
        }
        layoutParams = lp

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val orb = FloatingBubbleOrbView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(58))
        }

        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#E60B0F1E"))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.parseColor("#66818CF8"))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(dp(224), FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            }
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleView = TextView(this).apply {
            text = "VANIE Live"
            setTextColor(Color.parseColor("#A5B4FC"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val micAction = TextView(this).apply {
            text = "Pause"
            setTextColor(Color.parseColor("#FDA4AF"))
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(2), dp(6), dp(2))
            setOnClickListener {
                if (sessionContinuousVoiceActive) {
                    sessionContinuousVoiceActive = false
                    stopListeningOnly()
                    stopSpeakingOnly()
                    updatePhaseUi(BubblePhase.IDLE, "Voice paused")
                } else {
                    sessionContinuousVoiceActive = true
                    startBubbleListening()
                }
            }
        }

        val openBtn = TextView(this).apply {
            text = "Open"
            setTextColor(Color.parseColor("#7DD3FC"))
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(2), dp(6), dp(2))
            setOnClickListener {
                val appIntent = Intent(this@VanieFloatingBubbleService, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(appIntent)
            }
        }

        val closeBtn = TextView(this).apply {
            text = "×"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), 0, dp(2), 0)
            setOnClickListener {
                sessionContinuousVoiceActive = false
                stopSelf()
            }
        }

        headerRow.addView(titleView)
        headerRow.addView(micAction)
        headerRow.addView(openBtn)
        headerRow.addView(closeBtn)

        val bodyView = TextView(this).apply {
            text = "Listening..."
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        }

        card.addView(headerRow)
        card.addView(bodyView)

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        orb.setOnTouchListener { _, event ->
            val p = layoutParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = p.x
                    startY = p.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    if (moved) {
                        p.x = (startX + dx).coerceAtLeast(0)
                        p.y = (startY + dy).coerceAtLeast(dp(24))
                        try {
                            wm.updateViewLayout(container, p)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (statusCard?.visibility == View.VISIBLE && sessionContinuousVoiceActive) {
                            statusCard?.visibility = View.GONE
                        } else {
                            statusCard?.visibility = View.VISIBLE
                            if (!sessionContinuousVoiceActive && currentPhase == BubblePhase.IDLE) {
                                sessionContinuousVoiceActive = true
                                startBubbleListening()
                            }
                        }
                    }
                    true
                }
                else -> false
            }
        }

        container.addView(orb)
        container.addView(card)

        rootContainer = container
        orbView = orb
        statusCard = card
        captionTitleView = titleView
        captionBodyView = bodyView
        toggleMicBtnView = micAction

        try {
            wm.addView(container, lp)
        } catch (e: Exception) {
            Log.e(TAG, "Failed attaching overlay view: ${e.message}", e)
            stopSelf()
        }
    }

    private fun updatePhaseUi(phase: BubblePhase, captionText: String? = null) {
        mainHandler.post {
            currentPhase = phase
            orbView?.setPhase(phase, rmsLevel)
            captionTitleView?.text = when (phase) {
                BubblePhase.LISTENING -> "Listening"
                BubblePhase.SPEAKING -> "VANIE Speaking"
                BubblePhase.THINKING -> "Working..."
                BubblePhase.IDLE -> "VANIE Standby"
            }
            captionTitleView?.setTextColor(
                when (phase) {
                    BubblePhase.LISTENING -> Color.parseColor("#FDA4AF")
                    BubblePhase.SPEAKING -> Color.parseColor("#67E8F9")
                    BubblePhase.THINKING -> Color.parseColor("#C4B5FD")
                    BubblePhase.IDLE -> Color.parseColor("#94A3B8")
                }
            )
            toggleMicBtnView?.text = if (sessionContinuousVoiceActive) "Pause" else "Listen"
            if (captionText != null) {
                captionBodyView?.text = captionText
            }
        }
    }

    private fun stopListeningOnly() {
        mainHandler.removeCallbacks(restartListenRunnable)
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (_: Exception) {
        }
    }

    private fun stopSpeakingOnly() {
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
        }
    }

    private fun startBubbleListening() {
        if (isDestroyed || !sessionContinuousVoiceActive) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updatePhaseUi(BubblePhase.IDLE, "Speech recognition unavailable")
            return
        }
        mainHandler.post {
            if (isDestroyed || !sessionContinuousVoiceActive) return@post
            try {
                mainHandler.removeCallbacks(restartListenRunnable)
                stopSpeakingOnly()
                lastPartialAtMs = 0L
                accumulatedDraft = ""
                rmsLevel = 0.14f
                VanieVoiceService.isForegroundUiListening = true
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            hardErrors = 0
                            updatePhaseUi(BubblePhase.LISTENING, "")
                        }

                        override fun onBeginningOfSpeech() {}

                        override fun onRmsChanged(rmsdB: Float) {
                            val (norm, _) = VanieVoiceTranscriptProcessor.normalizeRmsDb(rmsdB)
                            rmsLevel = VanieVoiceTranscriptProcessor.smoothLevel(rmsLevel, norm)
                            orbView?.setPhase(BubblePhase.LISTENING, rmsLevel)
                        }

                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}

                        override fun onPartialResults(partialResults: Bundle?) {
                            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                            if (!partial.isNullOrBlank()) {
                                val now = System.currentTimeMillis()
                                val gap = if (lastPartialAtMs == 0L) 0L else (now - lastPartialAtMs).coerceAtLeast(0L)
                                lastPartialAtMs = now
                                accumulatedDraft = VanieVoiceTranscriptProcessor.mergePauseAwarePartial(
                                    accumulatedDraft,
                                    partial,
                                    gap
                                )
                                captionBodyView?.text = accumulatedDraft
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            val raw = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                            val gap = if (lastPartialAtMs == 0L) 0L else (System.currentTimeMillis() - lastPartialAtMs)
                            val merged = VanieVoiceTranscriptProcessor.mergePauseAwarePartial(accumulatedDraft, raw, gap)
                            val spoken = VanieVoiceTranscriptProcessor.finalizeSpokenSentence(merged.ifBlank { raw })
                            accumulatedDraft = ""
                            lastPartialAtMs = 0L
                            rmsLevel = 0.1f
                            if (spoken.isNotBlank()) {
                                handleBubbleCommand(spoken)
                            } else if (sessionContinuousVoiceActive) {
                                updatePhaseUi(BubblePhase.IDLE, "")
                                mainHandler.postDelayed(restartListenRunnable, 300L)
                            }
                        }

                        override fun onError(error: Int) {
                            val buffered = accumulatedDraft
                            accumulatedDraft = ""
                            lastPartialAtMs = 0L
                            rmsLevel = 0.1f
                            try {
                                speechRecognizer?.destroy()
                                speechRecognizer = null
                            } catch (_: Exception) {
                            }

                            if (buffered.isNotBlank() &&
                                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                            ) {
                                val recovered = VanieVoiceTranscriptProcessor.finalizeSpokenSentence(buffered)
                                if (recovered.isNotBlank()) {
                                    handleBubbleCommand(recovered)
                                    return
                                }
                            }

                            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                                sessionContinuousVoiceActive = false
                                updatePhaseUi(BubblePhase.IDLE, "Mic permission required")
                                return
                            }

                            if (sessionContinuousVoiceActive) {
                                currentPhase = BubblePhase.IDLE
                                val isTimeout = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                                if (isTimeout) {
                                    mainHandler.postDelayed(restartListenRunnable, 420L)
                                } else {
                                    hardErrors++
                                    if (hardErrors <= 6) {
                                        mainHandler.postDelayed(restartListenRunnable, 850L)
                                    } else {
                                        sessionContinuousVoiceActive = false
                                        updatePhaseUi(BubblePhase.IDLE, "Tap orb to retry")
                                    }
                                }
                            } else {
                                updatePhaseUi(BubblePhase.IDLE, "Tap orb to talk")
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }

                val recIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1900L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1300L)
                }
                speechRecognizer?.startListening(recIntent)
            } catch (e: Exception) {
                updatePhaseUi(BubblePhase.IDLE, "Tap orb to listen")
                if (sessionContinuousVoiceActive) {
                    mainHandler.postDelayed(restartListenRunnable, 850L)
                }
            }
        }
    }

    private fun handleBubbleCommand(query: String) {
        if (VanieVoiceTranscriptProcessor.isVoiceExitCommand(query)) {
            sessionContinuousVoiceActive = false
            closeAfterSpeech = true
            val lang = VanieQueryUnderstanding.detectLanguage(query)
            val profile = VanieChatStorage.loadProfile(this)
            val bye = VanieResponseFormatter.sanitizeResponse(
                VanieOfflineChatEngine.generateVoiceClosingGreeting(lang, profile.name)
            ).ifBlank { "Take care. Closing live bubble." }
            speakBubbleReply(bye)
            return
        }

        updatePhaseUi(BubblePhase.THINKING, query)

        serviceScope.launch {
            try {
                val pyResult = pythonBridge.processWithPython(query)
                val settings = apiConfig.load()
                val hasInternet = onlineApiClient.isNetworkAvailable()
                val historyCopy = synchronized(bubbleHistory) { bubbleHistory.toList() }
                val deviceCtx = "Battery ${deviceController.getBatteryPercentage()}%, Audio ${deviceController.getRingerModeName()}"

                val quickAnalysis = VanieQueryUnderstanding.analyze(
                    rawQuery = query,
                    history = historyCopy,
                    userName = VanieChatStorage.loadProfile(this@VanieFloatingBubbleService).name,
                    hasPendingDraftOrAlarm = telephonyController.hasPendingDraft()
                )

                val compoundSteps = if (!quickAnalysis.isInformationalQuestion) {
                    VanieLiveControlRunner.buildCompoundPlan(query) { seg -> nlpEngine.processMessage(seg) }
                } else null

                if (compoundSteps != null) {
                    val report = systemControlApi.executeStepPlan(compoundSteps)
                    val reply = VanieResponseFormatter.sanitizeResponse(report).ifBlank { "Steps completed." }
                    speakBubbleReply("Completed ${compoundSteps.size} live steps.", displayText = reply)
                    return@launch
                }

                val pendingBefore = VaniePendingActionStore.getActive()
                val resolution = agentOrchestrator.processQuery(
                    query = query,
                    offlineNlp = pyResult,
                    settings = settings,
                    hasInternet = hasInternet,
                    history = historyCopy,
                    deviceContextSummary = deviceCtx,
                    nluActionResolver = { desc -> pythonBridge.inferActionCommand(desc) },
                    hasPendingDraftOrAlarm = VanieAlarmStateCompat.hasPending(telephonyController)
                )

                var finalReply = resolution.responseText
                if (resolution.plannedSteps.isNotEmpty()) {
                    val steps = resolution.plannedSteps.map { DeviceControlStep(it.action, it.target, it.message, it.delayAfterMs) }
                    val stepReport = systemControlApi.executeStepPlan(steps)
                    finalReply = listOf(resolution.responseText, stepReport).filter { it.isNotBlank() }.joinToString("\n")
                } else {
                    if (resolution.actionCommand == ActionCommand.CONFIRM_PENDING_ACTION &&
                        pendingBefore?.kind == PendingActionKind.CALL
                    ) {
                        pauseAutoListenAfterCall = true
                    }
                    val feedback = systemControlApi.executeAction(
                        resolution.actionCommand,
                        resolution.targetName,
                        resolution.messageBody
                    )
                    if (!feedback.isNullOrBlank()) {
                        finalReply = feedback
                    }
                }

                finalReply = VanieResponseFormatter.sanitizeResponse(finalReply).ifBlank { "Done." }
                synchronized(bubbleHistory) {
                    bubbleHistory.add(ChatHistoryTurn("user", query))
                    bubbleHistory.add(ChatHistoryTurn("assistant", finalReply))
                    while (bubbleHistory.size > 10) bubbleHistory.removeAt(0)
                }

                withContext(Dispatchers.Main) {
                    if (resolution.actionCommand == ActionCommand.FLOATING_BUBBLE_OFF) {
                        sessionContinuousVoiceActive = false
                        stopSelf()
                        return@withContext
                    }
                    val quietMute = resolution.actionCommand == ActionCommand.MUTE_CALL &&
                        VanieCallReceiver.currentCallPhase == com.vanie.ai.receiver.CallPhase.RINGING
                    if (quietMute) {
                        updatePhaseUi(BubblePhase.IDLE, finalReply)
                        scheduleResumeOrPauseAfterTurn()
                    } else {
                        speakBubbleReply(finalReply)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Bubble command error: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    updatePhaseUi(BubblePhase.IDLE, "Ready")
                    scheduleResumeOrPauseAfterTurn()
                }
            }
        }
    }

    private fun speakBubbleReply(reply: String, displayText: String = reply) {
        val cleanTts = VanieTtsUtils.cleanTextForTts(reply)
        if (!isTtsReady || cleanTts.isBlank()) {
            updatePhaseUi(BubblePhase.IDLE, displayText)
            if (closeAfterSpeech) {
                stopSelf()
            } else {
                scheduleResumeOrPauseAfterTurn()
            }
            return
        }
        mainHandler.post {
            rmsLevel = 0.56f
            updatePhaseUi(BubblePhase.SPEAKING, displayText)
            VanieTtsUtils.speakExpressive(
                tts = textToSpeech,
                text = cleanTts,
                utteranceId = "VANIE_BUBBLE_REPLY",
                speechSpeed = VanieChatStorage.loadProfile(this).speechRate
            )
        }
    }

    private fun scheduleResumeOrPauseAfterTurn() {
        if (pauseAutoListenAfterCall) {
            pauseAutoListenAfterCall = false
            sessionContinuousVoiceActive = false
            updatePhaseUi(BubblePhase.IDLE, "Call connecting — tap orb anytime")
            return
        }
        if (sessionContinuousVoiceActive && !isDestroyed) {
            mainHandler.postDelayed(restartListenRunnable, 340L)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            try {
                val res = textToSpeech?.setLanguage(Locale.US)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    textToSpeech?.language = Locale.getDefault()
                }
                textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        if (utteranceId != null && utteranceId.startsWith("VANIE_BUBBLE_REPLY")) {
                            rmsLevel = if (utteranceId.endsWith("_pause")) 0.22f else 0.56f
                            mainHandler.post { updatePhaseUi(BubblePhase.SPEAKING) }
                        }
                    }

                    override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                        if (utteranceId != null && utteranceId.startsWith("VANIE_BUBBLE_REPLY")) {
                            val wordBoost = ((end - start).coerceIn(1, 10) / 10f) * 0.42f
                            val wave = abs(sin((start + frame) * 0.65)).toFloat() * 0.46f
                            rmsLevel = VanieVoiceTranscriptProcessor.smoothLevel(rmsLevel, (0.34f + wordBoost + wave).coerceIn(0.32f, 0.96f))
                            mainHandler.post { orbView?.setPhase(BubblePhase.SPEAKING, rmsLevel) }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { finishBubbleSpeechTurn() }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post { finishBubbleSpeechTurn() }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId != null && utteranceId.startsWith("VANIE_BUBBLE_REPLY")) {
                            mainHandler.postDelayed({ finishBubbleSpeechTurn() }, 320L)
                        }
                    }
                })
            } catch (_: Exception) {
            }
        }
    }

    private fun finishBubbleSpeechTurn() {
        if (textToSpeech?.isSpeaking == true) return
        rmsLevel = 0.1f
        if (closeAfterSpeech) {
            closeAfterSpeech = false
            sessionContinuousVoiceActive = false
            stopSelf()
            return
        }
        updatePhaseUi(BubblePhase.IDLE)
        scheduleResumeOrPauseAfterTurn()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "VANIE Floating Voice Bubble", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val closeBubble = PendingIntent.getService(
            this,
            3,
            Intent(this, VanieFloatingBubbleService::class.java).apply { action = ACTION_HIDE_BUBBLE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("VANIE Floating Live Control")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_vanie_notification)
            .setContentIntent(openApp)
            .addAction(0, "Close Bubble", closeBubble)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        isDestroyed = true
        isBubbleRunning = false
        VanieVoiceService.isForegroundUiListening = false
        mainHandler.removeCallbacksAndMessages(null)
        stopListeningOnly()
        try {
            rootContainer?.let { windowManager?.removeViewImmediate(it) }
        } catch (_: Exception) {
        }
        rootContainer = null
        try {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        } catch (_: Exception) {
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private object VanieAlarmStateCompat {
        fun hasPending(tc: VanieTelephonyController): Boolean =
            com.vanie.ai.control.VanieAlarmState.isWaitingForAmPm || tc.hasPendingDraft()
    }

    private class FloatingBubbleOrbView(context: Context) : View(context) {
        private var animPhase = 0f
        private var phase = BubblePhase.IDLE
        private var level = 0.2f

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = Color.WHITE
        }

        private val animator = ValueAnimator.ofFloat(0f, (Math.PI * 2.0).toFloat()).apply {
            duration = 1100L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                animPhase = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        fun setPhase(nextPhase: BubblePhase, energyLevel: Float) {
            phase = nextPhase
            level = energyLevel.coerceIn(0.1f, 1f)
            invalidate()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width * 0.5f
            val cy = height * 0.5f
            val radius = (minOf(width, height) * 0.38f)

            val (c1, c2, ringColor) = when (phase) {
                BubblePhase.LISTENING -> Triple(
                    Color.parseColor("#F43F5E"),
                    Color.parseColor("#9333EA"),
                    Color.parseColor("#FB7185")
                )
                BubblePhase.SPEAKING -> Triple(
                    Color.parseColor("#06B6D4"),
                    Color.parseColor("#6366F1"),
                    Color.parseColor("#22D3EE")
                )
                BubblePhase.THINKING -> Triple(
                    Color.parseColor("#6366F1"),
                    Color.parseColor("#A855F7"),
                    Color.parseColor("#C084FC")
                )
                BubblePhase.IDLE -> Triple(
                    Color.parseColor("#1E293B"),
                    Color.parseColor("#3B3F8C"),
                    Color.parseColor("#818CF8")
                )
            }

            // Animated outer pulse ring
            val pulseFrac = (animPhase / (Math.PI * 2.0).toFloat())
            ringPaint.color = ringColor
            ringPaint.strokeWidth = 2.5f * resources.displayMetrics.density
            ringPaint.alpha = (((1f - pulseFrac) * if (phase == BubblePhase.IDLE) 90f else 190f)).toInt().coerceIn(0, 255)
            val ringRadius = radius + (radius * 0.34f * pulseFrac * (0.5f + level * 0.6f))
            canvas.drawCircle(cx, cy, ringRadius, ringPaint)

            // Gradient glass orb core
            bgPaint.shader = LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius, c1, c2, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, radius, bgPaint)

            ringPaint.shader = null
            ringPaint.color = Color.argb(110, 255, 255, 255)
            ringPaint.strokeWidth = 1.2f * resources.displayMetrics.density
            canvas.drawCircle(cx, cy, radius, ringPaint)

            // 5 vertical live equalizer bars inside orb
            val bars = 5
            val gap = radius * 0.28f
            val totalW = (bars - 1) * gap
            val startX = cx - totalW * 0.5f
            barPaint.strokeWidth = 2.4f * resources.displayMetrics.density
            val activeAmp = if (phase == BubblePhase.IDLE) 0.25f else (0.30f + level * 0.70f)
            for (i in 0 until bars) {
                val hFrac = (0.28f + 0.72f * activeAmp * abs(sin(animPhase * 1.4f + i * 0.78f))).coerceIn(0.22f, 1f)
                val halfH = radius * 0.46f * hFrac
                val bx = startX + i * gap
                canvas.drawLine(bx, cy - halfH, bx, cy + halfH, barPaint)
            }
        }
    }
}
