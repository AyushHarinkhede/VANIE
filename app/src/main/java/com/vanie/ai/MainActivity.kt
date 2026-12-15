package com.vanie.ai

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import com.vanie.ai.api.ApiProvider
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.api.ChatHistoryTurn
import com.vanie.ai.api.ToolerApiSuite
import com.vanie.ai.api.VanieApiConfig
import com.vanie.ai.api.VanieOnlineApiClient
import com.vanie.ai.brain.VanieAgentOrchestrator
import com.vanie.ai.brain.VanieSelfLearningEngine
import com.vanie.ai.control.VanieDeviceController
import com.vanie.ai.control.VanieStopwatch
import com.vanie.ai.control.VanieTaskManager
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.notification.VanieNotificationService
import com.vanie.ai.python.VaniePythonBridge
import com.vanie.ai.receiver.VanieCallReceiver
import com.vanie.ai.service.VanieVoiceService
import com.vanie.ai.telephony.VanieTelephonyController
import com.vanie.ai.update.VanieAppUpdater
import com.vanie.ai.util.VanieTtsUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var webView: WebView
    private var uploadMessage: ValueCallback<Array<Uri>>? = null
    private val FILECHOOSER_RESULTCODE = 1
    private val PERMISSION_REQUEST_CODE = 100
    private var isIncognitoActive = false

    private lateinit var pythonBridge: VaniePythonBridge
    private lateinit var deviceController: VanieDeviceController
    private lateinit var telephonyController: VanieTelephonyController
    private lateinit var apiConfig: VanieApiConfig
    private lateinit var onlineApiClient: VanieOnlineApiClient
    private lateinit var toolerApiSuite: ToolerApiSuite
    private lateinit var selfLearningEngine: VanieSelfLearningEngine
    private lateinit var agentOrchestrator: VanieAgentOrchestrator
    private lateinit var appUpdater: VanieAppUpdater
    private val aiChatHistory = mutableListOf<ChatHistoryTurn>()
    private val callReceiver = VanieCallReceiver()

    private var textToSpeech: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isTtsReady = false

    private fun getRequiredPermissions(): Array<String> {
        val list = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CAMERA,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.VIBRATE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            list.add(Manifest.permission.ANSWER_PHONE_CALLS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return list.toTypedArray()
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Hardware Acceleration for maximum 120Hz-165Hz performance
        window.setFlags(
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        )

        setContentView(R.layout.activity_main)

        // Enable edge-to-edge transparent status bar and navigation bar
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            val win: Window = window
            win.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            val uiOptions = (View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
            win.decorView.systemUiVisibility = uiOptions
            win.statusBarColor = Color.TRANSPARENT
            win.navigationBarColor = Color.TRANSPARENT
        }

        enableHighRefreshRate()

        VanieTaskManager.init(this)
        apiConfig = VanieApiConfig(this)
        onlineApiClient = VanieOnlineApiClient(this)
        toolerApiSuite = ToolerApiSuite(this)
        selfLearningEngine = VanieSelfLearningEngine(this)
        agentOrchestrator = VanieAgentOrchestrator(onlineApiClient, toolerApiSuite, selfLearningEngine)
        appUpdater = VanieAppUpdater(this, this)
        appUpdater.onStateChanged = { stateJson ->
            if (::webView.isInitialized) {
                webView.evaluateJavascript("if(window.onVanieUpdateState) window.onVanieUpdateState($stateJson);", null)
            }
        }
        pythonBridge = VaniePythonBridge(this)
        deviceController = VanieDeviceController(this)
        telephonyController = VanieTelephonyController(this)
        textToSpeech = TextToSpeech(this, this)

        requestRequiredPermissions()
        if (VanieVoiceService.isVoiceEnabled(this)) {
            startVoiceService()
        }

        setupBackNavigation()

        try {
            webView = findViewById(R.id.webView)
        } catch (e: Throwable) {
            Toast.makeText(this, "WebView initialization failed on this device.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        webView.isSoundEffectsEnabled = false
        webView.isHapticFeedbackEnabled = false

        // Enable Hardware Accelerated GPU rendering layer
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webView.scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
        webView.overScrollMode = View.OVER_SCROLL_NEVER

        // Optimized WebSettings for high FPS JS rendering & data persistence
        val webSettings = webView.settings
        webSettings.javaScriptEnabled = true
        webSettings.domStorageEnabled = true
        webSettings.databaseEnabled = true
        webSettings.allowFileAccess = true
        webSettings.allowContentAccess = true
        webSettings.allowFileAccessFromFileURLs = true
        webSettings.allowUniversalAccessFromFileURLs = true
        try {
            val dbPath = applicationContext.getDir("databases", Context.MODE_PRIVATE).path
            webSettings.databasePath = dbPath
        } catch (ignored: Exception) {}
        webSettings.loadWithOverviewMode = true
        webSettings.useWideViewPort = true
        webSettings.cacheMode = WebSettings.LOAD_DEFAULT

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            webSettings.offscreenPreRaster = true
        }

        // Handle external URLs
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return handleUrlNavigation(url)
            }

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                return handleUrlNavigation(url ?: return false)
            }

            private fun handleUrlNavigation(url: String): Boolean {
                if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("mailto:") || url.startsWith("tel:")) {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        startActivity(intent)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    return true
                }
                return false
            }
        }

        // Handle FileChooser & Permissions
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                uploadMessage?.onReceiveValue(null)
                uploadMessage = filePathCallback

                val intent = fileChooserParams?.createIntent()
                try {
                    if (intent != null) {
                        startActivityForResult(intent, FILECHOOSER_RESULTCODE)
                    }
                } catch (e: ActivityNotFoundException) {
                    uploadMessage = null
                    return false
                }
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (isIncognitoActive) {
                    runOnUiThread {
                        try {
                            request?.deny()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                    return
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    super.onPermissionRequest(request)
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                if (isIncognitoActive) {
                    callback?.invoke(origin, false, false)
                    return
                }
                super.onGeolocationPermissionsShowPrompt(origin, callback)
            }
        }

        // Register custom JavaScript interface for VANIE AI & Mr.NodeMan UI
        webView.addJavascriptInterface(AndroidInterface(), "AndroidApp")

        // Load the local HTML file from assets
        webView.loadUrl("file:///android_asset/index.html")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = textToSpeech?.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.setLanguage(Locale.getDefault())
            }
            textToSpeech?.setPitch(1.0f)
            textToSpeech?.setSpeechRate(1.0f)
            isTtsReady = true
        }
    }

    private fun enableHighRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val window = window
                val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    display
                } else {
                    @Suppress("DEPRECATION")
                    windowManager.defaultDisplay
                }
                if (display != null) {
                    val supportedModes = display.supportedModes
                    var maxMode = display.mode
                    var maxRate = maxMode.refreshRate
                    for (mode in supportedModes) {
                        if (mode.refreshRate > maxRate) {
                            maxRate = mode.refreshRate
                            maxMode = mode
                        }
                    }
                    val params = window.attributes
                    params.preferredDisplayModeId = maxMode.modeId
                    window.attributes = params
                }
            } catch (ignored: Exception) {}
        }
    }

    private fun requestRequiredPermissions() {
        val permissionsToRequest = getRequiredPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (permissionsToRequest.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, permissionsToRequest.toTypedArray(), PERMISSION_REQUEST_CODE)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_REQUEST_CODE) {
            val audioIndex = permissions.indexOf(Manifest.permission.RECORD_AUDIO)
            if (audioIndex != -1 && grantResults.getOrNull(audioIndex) == PackageManager.PERMISSION_GRANTED) {
                if (VanieVoiceService.isVoiceEnabled(this)) {
                    startVoiceService()
                }
            }
        }
    }

    private fun startVoiceService() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        try {
            val serviceIntent = Intent(this, VanieVoiceService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == FILECHOOSER_RESULTCODE) {
            if (uploadMessage == null) return
            var results: Array<Uri>? = null
            if (resultCode == RESULT_OK && data != null) {
                val dataString = data.dataString
                val clipData = data.clipData
                if (clipData != null) {
                    results = Array(clipData.itemCount) { i -> clipData.getItemAt(i).uri }
                }
                if (dataString != null) {
                    results = arrayOf(Uri.parse(dataString))
                }
            }
            uploadMessage?.onReceiveValue(results)
            uploadMessage = null
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::webView.isInitialized) {
                    webView.evaluateJavascript(
                        "(function(){ return typeof window.handleSystemBack === 'function' ? Boolean(window.handleSystemBack()) : false; })();"
                    ) { result ->
                        if (result != "true") {
                            if (webView.canGoBack()) {
                                webView.goBack()
                            } else {
                                isEnabled = false
                                onBackPressedDispatcher.onBackPressed()
                            }
                        }
                    }
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (::appUpdater.isInitialized) {
            appUpdater.onHostResume()
        }
    }

    override fun onDestroy() {
        if (::appUpdater.isInitialized) {
            appUpdater.dispose()
        }
        VanieVoiceService.isForegroundUiListening = false
        if (textToSpeech != null) {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
        if (speechRecognizer != null) {
            speechRecognizer?.destroy()
        }
        super.onDestroy()
    }

    // Native Interface exposing operations to JavaScript
    inner class AndroidInterface {

        // ── Ultra-crisp Native Haptic Feedback ──
        @JavascriptInterface
        fun performHaptic(type: String?) {
            runOnUiThread {
                try {
                    val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    if (vibrator == null || !vibrator.hasVibrator()) return@runOnUiThread

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        var effectId = -1
                        when (type?.lowercase()) {
                            "light", "tap", "selection" -> effectId = VibrationEffect.EFFECT_CLICK
                            "medium", "impact", "navigation" -> effectId = VibrationEffect.EFFECT_DOUBLE_CLICK
                            "heavy", "modal", "button" -> effectId = VibrationEffect.EFFECT_HEAVY_CLICK
                            "tick", "clock", "countdown" -> effectId = VibrationEffect.EFFECT_TICK
                        }

                        if (effectId != -1) {
                            try {
                                vibrator.vibrate(VibrationEffect.createPredefined(effectId))
                                return@runOnUiThread
                            } catch (ignored: Exception) {}
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        when (type?.lowercase()) {
                            "success" -> vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 15, 35, 20), intArrayOf(0, 200, 0, 255), -1))
                            "error", "delete", "danger" -> vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 25, 35, 25, 35, 40), intArrayOf(0, 220, 0, 220, 0, 255), -1))
                            "heavy", "modal", "button" -> vibrator.vibrate(VibrationEffect.createOneShot(26, VibrationEffect.DEFAULT_AMPLITUDE))
                            "medium", "impact", "navigation" -> vibrator.vibrate(VibrationEffect.createOneShot(16, 200))
                            "tick", "clock" -> vibrator.vibrate(VibrationEffect.createOneShot(8, 140))
                            else -> vibrator.vibrate(VibrationEffect.createOneShot(12, 180))
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        when (type?.lowercase()) {
                            "success" -> vibrator.vibrate(longArrayOf(0, 15, 35, 20), -1)
                            "error", "delete" -> vibrator.vibrate(longArrayOf(0, 25, 35, 25, 35, 40), -1)
                            "heavy", "modal" -> vibrator.vibrate(25)
                            "medium", "navigation" -> vibrator.vibrate(16)
                            "tick" -> vibrator.vibrate(8)
                            else -> vibrator.vibrate(12)
                        }
                    }
                } catch (e: Exception) {
                    try {
                        webView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
                    } catch (ignored: Exception) {}
                }
            }
        }

        // ── VANIE Autonomous Offline-First + Self-Learning + Tooler Multi-API Bridge ──
        @JavascriptInterface
        fun processAI(query: String) {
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

                    // Execute corresponding hardware or telephony actions on UI thread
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

                        // Speak out loud via TTS (strip emojis/markdown symbols first)
                        if (isTtsReady) {
                            try {
                                val cleanSpeech = VanieTtsUtils.cleanTextForTts(finalResponse)
                                if (cleanSpeech.isNotBlank()) {
                                    textToSpeech?.speak(cleanSpeech, TextToSpeech.QUEUE_FLUSH, null, "VanieResponse")
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }

                        // Dispatch JSON back to WebView
                        val json = JsonObject()
                        json.addProperty("responseText", finalResponse)
                        json.addProperty("intent", resolution.intent)
                        json.addProperty("confidence", resolution.confidence)
                        json.addProperty("actionCommand", resolution.actionCommand.name)
                        json.addProperty("source", resolution.sourceTag)
                        json.addProperty("apiUsed", resolution.apiUsed)
                        json.addProperty("query", query)

                        val jsonString = Gson().toJson(json)
                        webView.evaluateJavascript("window.onVanieAIResponse($jsonString);", null)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        val fallback = "I processed your command offline with zero latency."
                        val json = JsonObject()
                        json.addProperty("responseText", fallback)
                        json.addProperty("source", "offline_npu")
                        val jsonString = Gson().toJson(json)
                        webView.evaluateJavascript("window.onVanieAIResponse($jsonString);", null)
                    }
                }
            }
        }

        @JavascriptInterface
        fun speakText(text: String?) {
            if (!text.isNullOrBlank() && isTtsReady) {
                runOnUiThread {
                    try {
                        val cleanSpeech = VanieTtsUtils.cleanTextForTts(text)
                        if (cleanSpeech.isNotBlank()) {
                            textToSpeech?.speak(cleanSpeech, TextToSpeech.QUEUE_FLUSH, null, "VanieManualSpeak")
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        }

        @JavascriptInterface
        fun stopSpeaking() {
            runOnUiThread {
                try {
                    textToSpeech?.stop()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        @JavascriptInterface
        fun startVoiceListening() {
            runOnUiThread {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(this@MainActivity, "Microphone permission required for voice input", Toast.LENGTH_SHORT).show()
                    notifyVoiceErrorToWeb("Microphone permission required")
                    requestRequiredPermissions()
                    return@runOnUiThread
                }
                try {
                    if (SpeechRecognizer.isRecognitionAvailable(this@MainActivity)) {
                        VanieVoiceService.isForegroundUiListening = true
                        speechRecognizer?.destroy()
                        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this@MainActivity)
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        }
                        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                            override fun onReadyForSpeech(params: Bundle?) {}
                            override fun onBeginningOfSpeech() {}
                            override fun onRmsChanged(rmsdB: Float) {}
                            override fun onBufferReceived(buffer: ByteArray?) {}
                            override fun onEndOfSpeech() {}
                            override fun onError(error: Int) {
                                VanieVoiceService.isForegroundUiListening = false
                                val errMsg = when (error) {
                                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Voice timeout, please try again"
                                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Microphone busy, please retry"
                                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                                    else -> "Voice recognition unavailable ($error)"
                                }
                                runOnUiThread {
                                    Toast.makeText(this@MainActivity, errMsg, Toast.LENGTH_SHORT).show()
                                    notifyVoiceErrorToWeb(errMsg)
                                }
                            }
                            override fun onResults(results: Bundle?) {
                                VanieVoiceService.isForegroundUiListening = false
                                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                if (!matches.isNullOrEmpty()) {
                                    val recognized = matches[0]
                                    runOnUiThread {
                                        val jsonEscaped = Gson().toJson(recognized)
                                        webView.evaluateJavascript("window.handleVoiceResult($jsonEscaped);", null)
                                    }
                                } else {
                                    notifyVoiceErrorToWeb("No speech recognized")
                                }
                            }
                            override fun onPartialResults(partialResults: Bundle?) {
                                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                if (!matches.isNullOrEmpty()) {
                                    val partial = Gson().toJson(matches[0])
                                    runOnUiThread {
                                        webView.evaluateJavascript("if(window.onVoicePartialResult) window.onVoicePartialResult($partial);", null)
                                    }
                                }
                            }
                            override fun onEvent(eventType: Int, params: Bundle?) {}
                        })
                        speechRecognizer?.startListening(intent)
                    } else {
                        val msg = "Speech recognition not available on this device"
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                        notifyVoiceErrorToWeb(msg)
                    }
                } catch (e: Exception) {
                    VanieVoiceService.isForegroundUiListening = false
                    e.printStackTrace()
                    val msg = "Speech recognition error: ${e.message}"
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    notifyVoiceErrorToWeb(msg)
                }
            }
        }

        @JavascriptInterface
        fun stopVoiceListening() {
            runOnUiThread {
                VanieVoiceService.isForegroundUiListening = false
                try {
                    speechRecognizer?.stopListening()
                    speechRecognizer?.cancel()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        @JavascriptInterface
        fun setVoiceWakeWordEnabled(enabled: Boolean): Boolean {
            VanieVoiceService.setVoiceEnabled(this@MainActivity, enabled)
            return VanieVoiceService.isVoiceEnabled(this@MainActivity)
        }

        @JavascriptInterface
        fun isVoiceWakeWordEnabled(): Boolean {
            return VanieVoiceService.isVoiceEnabled(this@MainActivity)
        }

        // ── Hardware Controls ──
        @JavascriptInterface
        fun toggleTorch(enable: Boolean): Boolean {
            return deviceController.setTorchMode(enable)
        }

        @JavascriptInterface
        fun setBrightness(percent: Int): Boolean {
            return deviceController.setScreenBrightness(percent)
        }

        @JavascriptInterface
        fun getBatteryLevel(): String {
            return deviceController.getDetailedBatteryInfo()
        }

        @JavascriptInterface
        fun setAudioMode(mode: String): Boolean {
            return when (mode.lowercase()) {
                "silent" -> deviceController.setRingerMode(AudioManager.RINGER_MODE_SILENT)
                "vibrate" -> deviceController.setRingerMode(AudioManager.RINGER_MODE_VIBRATE)
                "dnd" -> deviceController.setDoNotDisturb(true)
                else -> {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && nm?.isNotificationPolicyAccessGranted == true) {
                        deviceController.setDoNotDisturb(false)
                    }
                    deviceController.setRingerMode(AudioManager.RINGER_MODE_NORMAL)
                }
            }
        }

        @JavascriptInterface
        fun openWifiSettings() {
            deviceController.openWifiSettings()
        }

        @JavascriptInterface
        fun openBluetoothSettings() {
            deviceController.openBluetoothSettings()
        }

        @JavascriptInterface
        fun launchApp(appName: String): Boolean {
            return deviceController.launchApp(appName)
        }

        @JavascriptInterface
        fun setAlarm(hour: Int, min: Int, label: String?): Boolean {
            return deviceController.setAlarm(hour, min, label ?: "VANIE Alarm")
        }

        @JavascriptInterface
        fun setTimer(seconds: Int, label: String?): Boolean {
            return deviceController.setTimer(seconds, label ?: "VANIE Timer")
        }

        @JavascriptInterface
        fun makePhoneCall(contactOrNumber: String?): String {
            return telephonyController.makeCall(contactOrNumber)
        }

        @JavascriptInterface
        fun sendSms(number: String, message: String): String {
            return telephonyController.sendSms(number, message)
        }

        @JavascriptInterface
        fun sendWhatsAppMessage(contact: String, message: String): String {
            return telephonyController.prepareWhatsAppDraft(contact, message)
        }

        // ── Extended Control Center, Permissions & Online API Bridges ──
        @JavascriptInterface
        fun setVolume(percent: Int): String {
            return deviceController.setVolumePercent(percent)
        }

        @JavascriptInterface
        fun getVolume(): Int {
            return deviceController.getVolumePercent()
        }

        @JavascriptInterface
        fun getBrightness(): Int {
            return deviceController.getScreenBrightnessPercent()
        }

        @JavascriptInterface
        fun toggleBluetooth(enable: Boolean): String {
            return deviceController.setBluetoothMode(enable)
        }

        @JavascriptInterface
        fun openWifiPanel(): Boolean {
            return deviceController.openWifiPanel()
        }

        @JavascriptInterface
        fun openInternetPanel(): Boolean {
            return deviceController.openInternetPanel()
        }

        @JavascriptInterface
        fun openVolumePanel(): Boolean {
            return deviceController.openVolumePanel()
        }

        @JavascriptInterface
        fun openHotspotSettings(): Boolean {
            return deviceController.openHotspotSettings()
        }

        @JavascriptInterface
        fun openAirplaneSettings(): Boolean {
            return deviceController.openAirplaneSettings()
        }

        @JavascriptInterface
        fun openLocationSettings() {
            deviceController.openLocationSettings()
        }

        @JavascriptInterface
        fun getPermissionStatus(): String {
            return deviceController.getPermissionStatusJson()
        }

        @JavascriptInterface
        fun openSpecialPermission(type: String): Boolean {
            return deviceController.openSpecialPermissionSetting(type)
        }

        @JavascriptInterface
        fun requestAllRuntimePermissions() {
            runOnUiThread {
                requestRequiredPermissions()
            }
        }

        @JavascriptInterface
        fun triggerAccessibilityAction(action: String): String {
            return deviceController.triggerAccessibilityAction(action).second
        }

        @JavascriptInterface
        fun getApiConfig(): String {
            return apiConfig.getPublicConfigJson()
        }

        @JavascriptInterface
        fun saveApiConfig(jsonConfig: String): String {
            apiConfig.updateFromJson(jsonConfig)
            return apiConfig.getPublicConfigJson()
        }

        @JavascriptInterface
        fun testApiConnection(jsonOverride: String?) {
            lifecycleScope.launch(Dispatchers.IO) {
                val snapshot = try {
                    val saved = apiConfig.load()
                    if (!jsonOverride.isNullOrBlank()) {
                        val mapType = object : TypeToken<Map<String, Any?>>() {}.type
                        val incoming: Map<String, Any?> = Gson().fromJson(jsonOverride, mapType) ?: emptyMap()
                        val rawKey = (incoming["apiKey"] as? String)?.trim()
                        val resolvedKey = if (!rawKey.isNullOrEmpty() && !rawKey.contains("••••")) rawKey else saved.apiKey
                        val pId = (incoming["provider"] as? String) ?: saved.provider
                        val prov = ApiProvider.fromId(pId)
                        ApiSettingsSnapshot(
                            onlineAiEnabled = (incoming["onlineAiEnabled"] as? Boolean) ?: saved.onlineAiEnabled,
                            provider = prov.id,
                            apiKey = resolvedKey,
                            model = (incoming["model"] as? String)?.trim()?.ifBlank { prov.defaultModel } ?: saved.effectiveModel(),
                            customBaseUrl = (incoming["customBaseUrl"] as? String)?.trim() ?: saved.customBaseUrl,
                            weatherApiEnabled = (incoming["weatherApiEnabled"] as? Boolean) ?: saved.weatherApiEnabled,
                            webFallbackEnabled = (incoming["webFallbackEnabled"] as? Boolean) ?: saved.webFallbackEnabled,
                            toolerApisEnabled = (incoming["toolerApisEnabled"] as? Boolean) ?: saved.toolerApisEnabled,
                            autoPersonalizeEnabled = (incoming["autoPersonalizeEnabled"] as? Boolean) ?: saved.autoPersonalizeEnabled,
                            selfLearningEnabled = (incoming["selfLearningEnabled"] as? Boolean) ?: saved.selfLearningEnabled,
                            systemPromptExtra = (incoming["systemPromptExtra"] as? String)?.trim() ?: saved.systemPromptExtra
                        )
                    } else {
                        saved
                    }
                } catch (_: Exception) {
                    apiConfig.load()
                }

                val testRes = onlineApiClient.testApiConnection(snapshot)
                val jsonString = Gson().toJson(testRes)
                withContext(Dispatchers.Main) {
                    webView.evaluateJavascript("if(window.onVanieApiTestResult) window.onVanieApiTestResult($jsonString);", null)
                }
            }
        }

        // ── Self-Learning Brain & Feedback Bridges ──
        @JavascriptInterface
        fun submitAiFeedback(apiUsed: String?, positive: Boolean, query: String?): String {
            selfLearningEngine.recordUserFeedback(apiUsed ?: "general", positive, query)
            return selfLearningEngine.getBrainStatusJson()
        }

        @JavascriptInterface
        fun getBrainStatus(): String {
            return selfLearningEngine.getBrainStatusJson()
        }

        @JavascriptInterface
        fun teachVanie(instruction: String?): String {
            val clean = instruction?.trim().orEmpty()
            if (clean.isBlank()) return "Please type a fact or rule for VANIE to learn."
            val handled = selfLearningEngine.tryHandleExplicitTeaching(clean) { desc ->
                pythonBridge.inferActionCommand(desc)
            }
            if (handled != null) return handled
            selfLearningEngine.learnSuccessfulAnswer(clean, "Learned user instruction: $clean", "learned_memory")
            return "🧠 Seekh liya! Stored '$clean' in VANIE memory."
        }

        @JavascriptInterface
        fun resetLearnedMemory(): String {
            return selfLearningEngine.resetMemory()
        }

        // ── In-App Self-Updater Bridge ──
        @JavascriptInterface
        fun getAppUpdateStatus(): String {
            return appUpdater.getStatusJson()
        }

        @JavascriptInterface
        fun checkAppUpdate() {
            appUpdater.checkForUpdate(autoDownloadIfAvailable = false)
        }

        @JavascriptInterface
        fun startAppUpdate() {
            appUpdater.startUpdate()
        }

        @JavascriptInterface
        fun installDownloadedUpdate(): Boolean {
            return appUpdater.installDownloadedUpdate()
        }

        @JavascriptInterface
        fun cancelAppUpdate(): Boolean {
            return appUpdater.cancelUpdate()
        }

        // ── Native Persistent Flash Disk Key-Value Storage ──
        @JavascriptInterface
        fun saveData(key: String?, value: String?): Boolean {
            if (key == null) return false
            return try {
                val prefs: SharedPreferences = getSharedPreferences("vanie_native_store", Context.MODE_PRIVATE)
                val committed = prefs.edit().putString(key, value).commit()
                try {
                    val storeDir = File(filesDir, "vanie_data")
                    if (!storeDir.exists()) storeDir.mkdirs()
                    val file = File(storeDir, "store_" + kotlin.math.abs(key.hashCode().toLong()) + ".dat")
                    if (value != null) {
                        file.writeText(value, StandardCharsets.UTF_8)
                    } else if (file.exists()) {
                        file.delete()
                    }
                } catch (ignored: Exception) {}
                committed
            } catch (e: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun loadData(key: String?): String? {
            if (key == null) return null
            return try {
                val prefs: SharedPreferences = getSharedPreferences("vanie_native_store", Context.MODE_PRIVATE)
                val value = prefs.getString(key, null)
                if (value != null) return value

                val storeDir = File(filesDir, "vanie_data")
                val file = File(storeDir, "store_" + kotlin.math.abs(key.hashCode().toLong()) + ".dat")
                if (file.exists()) {
                    return file.readText(StandardCharsets.UTF_8)
                }
                null
            } catch (e: Exception) {
                null
            }
        }

        @JavascriptInterface
        fun getData(key: String?): String? {
            return loadData(key)
        }

        @JavascriptInterface
        fun saveAppDatabase(json: String?): Boolean {
            return saveData("_mnm_master_db_snapshot", json)
        }

        @JavascriptInterface
        fun loadAppDatabase(): String? {
            return loadData("_mnm_master_db_snapshot")
        }

        // ── Direct File Exporter ──
        @JavascriptInterface
        fun exportFile(filename: String, base64Data: String, mimeType: String) {
            val safeName = File(filename).name.ifBlank { "vanie_export" }
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val bytes = Base64.decode(base64Data, Base64.DEFAULT)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        }
                        val resolver: ContentResolver = contentResolver
                        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        if (uri != null) {
                            resolver.openOutputStream(uri)?.use { os ->
                                os.write(bytes)
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(this@MainActivity, "File saved to Downloads: $safeName", Toast.LENGTH_LONG).show()
                                }
                                return@launch
                            }
                        }
                    } else {
                        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        if (!dir.exists()) dir.mkdirs()
                        val file = File(dir, safeName)
                        FileOutputStream(file).use { fos ->
                            fos.write(bytes)
                            withContext(Dispatchers.Main) {
                                Toast.makeText(this@MainActivity, "File saved to Downloads: $safeName", Toast.LENGTH_LONG).show()
                            }
                            return@launch
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                // Fallback share intent
                withContext(Dispatchers.Main) {
                    triggerShareIntent(safeName, base64Data, mimeType)
                }
            }
        }

        @JavascriptInterface
        fun openExternalUrl(url: String) {
            runOnUiThread {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    startActivity(intent)
                } catch (e: Exception) {
                    e.printStackTrace()
                    Toast.makeText(this@MainActivity, "Could not open link: $url", Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun setScreenCaptureProtection(enable: Boolean) {
            runOnUiThread {
                try {
                    isIncognitoActive = enable
                    if (enable) {
                        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        @JavascriptInterface
        fun isScreenCaptureProtected(): Boolean {
            return try {
                (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
            } catch (e: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun exitApp() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    finishAndRemoveTask()
                } else {
                    finish()
                }
            }
        }
    }

    private fun notifyVoiceErrorToWeb(message: String) {
        if (::webView.isInitialized) {
            val escaped = Gson().toJson(message)
            webView.evaluateJavascript("if(window.onVoiceError) window.onVoiceError($escaped);", null)
        }
    }

    private fun triggerShareIntent(filename: String, base64Data: String, mimeType: String) {
        try {
            val bytes = Base64.decode(base64Data, Base64.DEFAULT)
            val tempDir = File(cacheDir, "shared_exports")
            if (!tempDir.exists()) tempDir.mkdirs()
            val tempFile = File(tempDir, File(filename).name.ifBlank { "vanie_export" })
            FileOutputStream(tempFile).use { it.write(bytes) }

            val contentUri = FileProvider.getUriForFile(this, "$packageName.provider", tempFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Save or share $filename"))
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Export ready: $filename", Toast.LENGTH_SHORT).show()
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
                    val pendingHour = com.vanie.ai.control.VanieAlarmState.pendingHour
                    if (pendingHour >= 0) {
                        val hour = if (pendingHour == 12) 0 else pendingHour % 12
                        val minute = com.vanie.ai.control.VanieAlarmState.pendingMinute
                        com.vanie.ai.control.VanieAlarmState.isWaitingForAmPm = false
                        deviceController.setAlarm(hour, minute, com.vanie.ai.control.VanieAlarmState.pendingLabel)
                    }
                }
                ActionCommand.CONFIRM_ALARM_PM -> {
                    val pendingHour = com.vanie.ai.control.VanieAlarmState.pendingHour
                    if (pendingHour >= 0) {
                        val hour = if (pendingHour == 12) 12 else (pendingHour % 12) + 12
                        val minute = com.vanie.ai.control.VanieAlarmState.pendingMinute
                        com.vanie.ai.control.VanieAlarmState.isWaitingForAmPm = false
                        deviceController.setAlarm(hour, minute, com.vanie.ai.control.VanieAlarmState.pendingLabel)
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