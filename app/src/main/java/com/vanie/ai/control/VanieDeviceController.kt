package com.vanie.ai.control

import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.widget.Toast
import kotlin.math.roundToInt

class VanieDeviceController(private val context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private fun showToast(message: String, duration: Int = Toast.LENGTH_SHORT) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(appContext, message, duration).show()
        } else {
            mainHandler.post { Toast.makeText(appContext, message, duration).show() }
        }
    }

    fun setTorchMode(enabled: Boolean): Boolean {
        val cm = cameraManager ?: run {
            showToast("Camera service not available")
            return false
        }
        return try {
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId != null) {
                cm.setTorchMode(cameraId, enabled)
                showToast(if (enabled) "Torch Turned ON" else "Torch Turned OFF")
                true
            } else {
                showToast("No Camera Flash Available")
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            showToast("Torch Error: ${e.message}")
            false
        }
    }

    fun setBluetoothMode(enable: Boolean): String {
        return try {
            val adapter = BluetoothAdapter.getDefaultAdapter()
            if (adapter == null) {
                return "Bluetooth is not supported on this device."
            }
            if (enable) {
                if (!adapter.isEnabled) {
                    @Suppress("DEPRECATION")
                    adapter.enable()
                    "Bluetooth turned ON directly."
                } else {
                    "Bluetooth is already ON."
                }
            } else {
                if (adapter.isEnabled) {
                    @Suppress("DEPRECATION")
                    adapter.disable()
                    "Bluetooth turned OFF directly."
                } else {
                    "Bluetooth is already OFF."
                }
            }
        } catch (e: Exception) {
            openBluetoothSettings()
            "Opening Bluetooth settings..."
        }
    }

    fun openWifiSettings() {
        try {
            val intent = Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            showToast("Could not open Wi-Fi settings")
        }
    }

    fun openBluetoothSettings() {
        try {
            val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            showToast("Could not open Bluetooth settings")
        }
    }

    fun openLocationSettings() {
        try {
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            showToast("Could not open Location settings")
        }
    }

    fun setRingerMode(mode: Int): Boolean {
        val am = audioManager ?: return false
        return try {
            am.ringerMode = mode
            val modeName = when (mode) {
                AudioManager.RINGER_MODE_SILENT -> "Silent Mode"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate Mode"
                else -> "Normal Ringing Mode"
            }
            showToast("Audio set to $modeName")
            true
        } catch (e: Exception) {
            e.printStackTrace()
            showToast("Audio Permission required")
            false
        }
    }

    fun setDoNotDisturb(enable: Boolean): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val nm = notificationManager ?: return false
            if (!nm.isNotificationPolicyAccessGranted) {
                val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
                showToast("Grant DND Policy access to VANIE", Toast.LENGTH_LONG)
                return false
            }

            return try {
                val filter = if (enable) {
                    NotificationManager.INTERRUPTION_FILTER_NONE
                } else {
                    NotificationManager.INTERRUPTION_FILTER_ALL
                }
                nm.setInterruptionFilter(filter)
                showToast(if (enable) "DND Activated" else "DND Disabled")
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
        return false
    }

    fun setScreenBrightness(percent: Int): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.System.canWrite(context)) {
                val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
                showToast("Grant Write Settings permission to change brightness", Toast.LENGTH_LONG)
                return false
            }
        }

        return try {
            val brightnessVal = ((percent.coerceIn(0, 100) / 100f) * 255).roundToInt()
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, brightnessVal)
            showToast("Brightness set to $percent%")
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun launchApp(appNameQuery: String): Boolean {
        val pm = context.packageManager
        val cleanQuery = appNameQuery.lowercase().trim()

        val directPackages = when {
            cleanQuery.contains("youtube") -> listOf("com.google.android.youtube")
            cleanQuery.contains("whatsapp") -> listOf("com.whatsapp", "com.whatsapp.w4b")
            cleanQuery.contains("chrome") -> listOf("com.android.chrome")
            cleanQuery.contains("camera") -> listOf("com.google.android.GoogleCamera", "com.sec.android.app.camera", "com.android.camera2", "com.android.camera")
            cleanQuery.contains("photo") || cleanQuery.contains("gallery") -> listOf("com.google.android.apps.photos", "com.sec.android.gallery3d", "com.miui.gallery")
            cleanQuery.contains("map") -> listOf("com.google.android.apps.maps")
            cleanQuery.contains("gmail") || cleanQuery.contains("email") -> listOf("com.google.android.gm")
            cleanQuery.contains("setting") -> listOf("com.android.settings")
            cleanQuery.contains("store") || cleanQuery.contains("play") -> listOf("com.android.vending")
            cleanQuery.contains("clock") -> listOf("com.google.android.deskclock", "com.sec.android.app.clockpackage", "com.android.deskclock")
            cleanQuery.contains("calc") -> listOf("com.google.android.calculator", "com.sec.android.app.popupcalculator", "com.miui.calculator", "com.android.calculator2")
            else -> emptyList()
        }

        for (pkg in directPackages) {
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                context.startActivity(launchIntent)
                return true
            }
        }

        if (cleanQuery.contains("camera")) {
            try {
                val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(camIntent)
                return true
            } catch (ignored: Exception) {}
        }

        if (cleanQuery.contains("calc")) {
            try {
                val calcIntent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(calcIntent)
                return true
            } catch (ignored: Exception) {}
        }

        val packages = pm.getInstalledPackages(0)
        val matchedPkg = packages.firstOrNull { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@firstOrNull false
            val hasLaunch = pm.getLaunchIntentForPackage(pkgInfo.packageName) != null
            hasLaunch && (
                pkgInfo.packageName.contains(cleanQuery, ignoreCase = true) ||
                pm.getApplicationLabel(appInfo).toString().contains(cleanQuery, ignoreCase = true)
            )
        }?.packageName

        if (matchedPkg != null) {
            val launchIntent = pm.getLaunchIntentForPackage(matchedPkg)
            if (launchIntent != null) {
                launchIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                context.startActivity(launchIntent)
                return true
            }
        }
        showToast("Could not find app '$appNameQuery'")
        return false
    }

    fun setAlarm(hour: Int = 7, minute: Int = 0, message: String = "VANIE Alarm"): Boolean {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            showToast("Alarm set for ${String.format("%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))}")
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun setTimer(seconds: Int, message: String = "VANIE Timer"): Boolean {
        return try {
            val safeSeconds = seconds.coerceAtLeast(1)
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            showToast("Timer set for $safeSeconds seconds")
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun getDetailedBatteryInfo(): String {
        val iFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = context.registerReceiver(null, iFilter)
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level != -1 && scale != -1) (level * 100 / scale.toFloat()).roundToInt() else 50
        val isCharging = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
        val tempTenths = batteryStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempCelsius = tempTenths / 10f
        val tech = batteryStatus?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Li-ion"

        val healthStr = when (batteryStatus?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheated"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            else -> "Healthy"
        }

        return "Battery Level: ${batteryPct}%\nStatus: ${if (isCharging) "Charging ⚡" else "Discharging"}\nHealth: $healthStr\nTemperature: ${String.format("%.1f", tempCelsius)}°C ($tech)"
    }

    fun getNetworkAndPhoneInfo(): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

            val activeNetwork = cm?.activeNetwork
            val caps = cm?.getNetworkCapabilities(activeNetwork)

            val connectionType = when {
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi Network"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Cellular Mobile Data"
                else -> "No Active Internet"
            }

            val operatorName = tm?.networkOperatorName?.ifBlank { "Mobile Operator" } ?: "Mobile Operator"
            val simState = if (tm?.simState == TelephonyManager.SIM_STATE_READY) "Active SIM" else "No SIM / Disabled"

            "Connection: $connectionType\nOperator: $operatorName\nSIM Status: $simState"
        } catch (e: Exception) {
            "Network: Active\nOperator: Mobile Operator"
        }
    }

    fun getBatteryStatus(): String = getDetailedBatteryInfo()

    fun adjustVolume(increase: Boolean): String {
        val am = audioManager ?: return "Audio service not available"
        return try {
            val direction = if (increase) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            val currentVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val percent = if (maxVol > 0) (currentVol * 100) / maxVol else 50
            "Media volume adjusted to $percent%"
        } catch (e: Exception) {
            "Could not adjust volume"
        }
    }

    fun muteVolume(): String {
        val am = audioManager ?: return "Audio service not available"
        return try {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            "Media muted"
        } catch (e: Exception) {
            "Could not mute volume"
        }
    }

    fun openCamera(): Boolean = launchApp("camera")
    fun openGallery(): Boolean = launchApp("photos")
    fun openSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
    fun openMaps(): Boolean = launchApp("maps")
    fun openPlayStore(): Boolean = launchApp("store")
    fun openCalculator(): Boolean = launchApp("calculator")
}

object VanieAlarmState {
    var pendingHour: Int = -1
    var pendingMinute: Int = 0
    var pendingLabel: String = "VANIE Alarm"
    var isWaitingForAmPm: Boolean = false
}

object VanieStopwatch {
    private var startTime = 0L
    private var isRunning = false
    private var elapsedTime = 0L

    fun start(): String {
        return if (!isRunning) {
            startTime = System.currentTimeMillis() - elapsedTime
            isRunning = true
            "⏱️ Stopwatch Started! 🚀"
        } else {
            "⏱️ Stopwatch is already running! Elapsed: ${getFormattedTime()}"
        }
    }

    fun pause(): String {
        return if (isRunning) {
            elapsedTime = System.currentTimeMillis() - startTime
            isRunning = false
            "⏸️ Stopwatch Paused at ${getFormattedTime()}"
        } else {
            "⏱️ Stopwatch is currently paused at ${getFormattedTime()}"
        }
    }

    fun reset(): String {
        startTime = 0L
        elapsedTime = 0L
        isRunning = false
        return "🔄 Stopwatch Reset to 00:00!"
    }

    fun getFormattedTime(): String {
        val total = if (isRunning) System.currentTimeMillis() - startTime else elapsedTime
        val seconds = (total / 1000) % 60
        val minutes = (total / (1000 * 60)) % 60
        val hours = total / (1000 * 3600)
        return if (hours > 0) {
            String.format("%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }
}

object VanieTaskManager {
    private val taskList = mutableListOf<String>()

    fun addTask(task: String): String {
        val cleanTask = task.trim()
        if (cleanTask.isNotEmpty()) {
            taskList.add(cleanTask)
            return "✅ Task Added: '$cleanTask' (Total Tasks: ${taskList.size})"
        }
        return "⚠️ Kripya task ka details batayein!"
    }

    fun getTasks(): String {
        if (taskList.isEmpty()) {
            return "📋 Aapke paas abhi koi pending task nahi hai!"
        }
        val sb = StringBuilder("📋 **Aapki Task List:**\n")
        taskList.forEachIndexed { i, t ->
            sb.append("${i + 1}. $t\n")
        }
        return sb.toString().trim()
    }

    fun clearTasks(): String {
        val count = taskList.size
        taskList.clear()
        return "🗑️ Sabhi $count tasks clear kar diye gaye hain!"
    }
}

