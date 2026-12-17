package com.vanie.ai.control

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.KeyEvent
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.vanie.ai.accessibility.VanieAccessibilityService
import com.vanie.ai.notification.VanieNotificationService
import kotlin.math.roundToInt

class VanieDeviceController(private val context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    @Volatile
    private var torchEnabledState = false

    init {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                cameraManager?.registerTorchCallback(object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        torchEnabledState = enabled
                    }
                }, mainHandler)
            }
        } catch (_: Exception) {
        }
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun showToast(message: String, duration: Int = Toast.LENGTH_SHORT) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(appContext, message, duration).show()
        } else {
            mainHandler.post { Toast.makeText(appContext, message, duration).show() }
        }
    }

    fun isTorchEnabled(): Boolean = torchEnabledState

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
                torchEnabledState = enabled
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

    fun isBluetoothEnabled(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
                return false
            }
            @Suppress("DEPRECATION")
            BluetoothAdapter.getDefaultAdapter()?.isEnabled == true
        } catch (_: Exception) {
            false
        }
    }

    fun setBluetoothMode(enable: Boolean): String {
        return try {
            val adapter = BluetoothAdapter.getDefaultAdapter()
            val canDirect = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || hasPermission(Manifest.permission.BLUETOOTH_CONNECT))
            if (canDirect && adapter != null) {
                if (enable && adapter.isEnabled) return "Bluetooth is already ON."
                if (!enable && !adapter.isEnabled) return "Bluetooth is already OFF."
                @Suppress("DEPRECATION")
                val changed = if (enable) adapter.enable() else adapter.disable()
                if (changed) {
                    return if (enable) "Bluetooth turned ON directly." else "Bluetooth turned OFF directly."
                }
            }
            toggleSystemSettingLive(
                displayName = "Bluetooth",
                quickTileAliases = listOf("Bluetooth", "BT"),
                settingsAliases = listOf("Use Bluetooth", "Bluetooth"),
                desiredState = enable,
                openFallback = { openBluetoothSettings() },
                fallbackLabel = "Bluetooth settings"
            )
        } catch (_: Exception) {
            openBluetoothSettings()
            "Opened Bluetooth settings."
        }
    }

    fun setWifiMode(enable: Boolean): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            try {
                val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                if (wifiManager != null) {
                    @Suppress("DEPRECATION")
                    if (wifiManager.setWifiEnabled(enable)) {
                        return if (enable) "Wi-Fi turned ON directly." else "Wi-Fi turned OFF directly."
                    }
                }
            } catch (_: Exception) {
            }
        }
        return toggleSystemSettingLive(
            displayName = "Wi-Fi",
            quickTileAliases = listOf("Wi-Fi", "WiFi", "WLAN"),
            settingsAliases = listOf("Wi-Fi", "WiFi", "Use Wi-Fi"),
            desiredState = enable,
            openFallback = { openWifiPanel() },
            fallbackLabel = "Wi-Fi panel"
        )
    }

    fun setMobileDataMode(enable: Boolean): String = toggleSystemSettingLive(
        displayName = "Mobile Data",
        quickTileAliases = listOf("Mobile data", "Cellular data", "Data connection", "Mobile network"),
        settingsAliases = listOf("Mobile data", "Cellular data", "SIM", "Use SIM"),
        desiredState = enable,
        openFallback = { openInternetPanel() },
        fallbackLabel = "Internet & Mobile Data panel"
    )

    fun setLocationMode(enable: Boolean): String = toggleSystemSettingLive(
        displayName = "Location",
        quickTileAliases = listOf("Location", "GPS"),
        settingsAliases = listOf("Use location", "Location"),
        desiredState = enable,
        openFallback = { openLocationSettings() },
        fallbackLabel = "Location & GPS settings"
    )

    fun setHotspotMode(enable: Boolean): String = toggleSystemSettingLive(
        displayName = "Hotspot",
        quickTileAliases = listOf("Hotspot", "Mobile Hotspot", "Personal hotspot", "Wi-Fi hotspot"),
        settingsAliases = listOf("Use Wi-Fi hotspot", "Wi-Fi hotspot", "Mobile Hotspot", "Portable hotspot"),
        desiredState = enable,
        openFallback = { openHotspotSettings() },
        fallbackLabel = "Hotspot & Tethering settings"
    )

    fun setAirplaneMode(enable: Boolean): String = toggleSystemSettingLive(
        displayName = "Airplane Mode",
        quickTileAliases = listOf("Airplane mode", "Flight mode"),
        settingsAliases = listOf("Airplane mode", "Flight mode"),
        desiredState = enable,
        openFallback = { openAirplaneSettings() },
        fallbackLabel = "Airplane Mode settings"
    )

    fun setDarkMode(enable: Boolean): String = toggleSystemSettingLive(
        displayName = "Dark Mode",
        quickTileAliases = listOf("Dark theme", "Dark mode", "Night mode"),
        settingsAliases = listOf("Dark theme", "Dark mode", "Use Dark theme", "Dark appearance"),
        desiredState = enable,
        openFallback = { openDeviceSetting("display") },
        fallbackLabel = "Display settings"
    )

    fun setBatterySaverMode(enable: Boolean): String = toggleSystemSettingLive(
        displayName = "Battery Saver",
        quickTileAliases = listOf("Battery Saver", "Power saving", "Power saving mode", "Battery saver"),
        settingsAliases = listOf("Use Battery Saver", "Battery Saver", "Power saving", "Turn on now"),
        desiredState = enable,
        openFallback = { openDeviceSetting("battery_saver") },
        fallbackLabel = "Battery Saver settings"
    )

    fun setAutoBrightness(enabled: Boolean): Pair<Boolean, String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(appContext)) {
            openSpecialPermissionSetting("write_settings")
            return false to "Grant Write Settings permission to change Auto-Brightness."
        }
        return try {
            Settings.System.putInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (enabled) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            true to if (enabled) "Auto-Brightness enabled." else "Auto-Brightness disabled (manual mode)."
        } catch (e: Exception) {
            false to "Could not change Auto-Brightness: ${e.message}"
        }
    }

    private fun toggleSystemSettingLive(
        displayName: String,
        quickTileAliases: List<String>,
        settingsAliases: List<String>,
        desiredState: Boolean,
        openFallback: () -> Unit,
        fallbackLabel: String
    ): String {
        if (VanieAccessibilityService.isConnected()) {
            val qsResult = VanieAccessibilityService.openAndToggleQuickSettingTile(
                tileDisplayName = displayName,
                aliases = quickTileAliases,
                desiredState = desiredState
            )
            if (qsResult.first) {
                return qsResult.second
            }
            openFallback()
            try {
                Thread.sleep(620L)
            } catch (_: InterruptedException) {
                return "Opened $fallbackLabel."
            }
            val screenResult = VanieAccessibilityService.scrollToAndToggle(
                targetText = displayName,
                desiredState = desiredState,
                maxScrolls = 3,
                aliases = settingsAliases
            )
            if (screenResult.first) {
                return screenResult.second
            }
            return "Opened $fallbackLabel (tap '$displayName' if restricted by OEM policy)."
        }
        openFallback()
        return "Opened $fallbackLabel to ${if (desiredState) "enable" else "disable"} $displayName (enable VANIE Accessibility Service for automatic one-tap control)."
    }

    fun isWifiEnabled(): Boolean {
        return try {
            val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiManager?.isWifiEnabled == true
        } catch (_: Exception) {
            false
        }
    }

    fun openWifiPanel(): Boolean {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_WIFI)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            true
        } catch (e: Exception) {
            openWifiSettings()
            false
        }
    }

    fun openInternetPanel(): Boolean {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_WIRELESS_SETTINGS)
            }.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            true
        } catch (e: Exception) {
            openWifiSettings()
            false
        }
    }

    fun openVolumePanel(): Boolean {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_VOLUME)
            } else {
                Intent(Settings.ACTION_SOUND_SETTINGS)
            }.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun openHotspotSettings(): Boolean {
        return try {
            val tetherIntent = Intent().apply {
                setClassName("com.android.settings", "com.android.settings.TetherSettings")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(tetherIntent)
            true
        } catch (e: Exception) {
            try {
                appContext.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun openAirplaneSettings(): Boolean {
        return try {
            appContext.startActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            })
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openWifiSettings() {
        try {
            val intent = Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
        } catch (e: Exception) {
            showToast("Could not open Wi-Fi settings")
        }
    }

    fun openBluetoothSettings() {
        try {
            val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
        } catch (e: Exception) {
            showToast("Could not open Bluetooth settings")
        }
    }

    fun openLocationSettings() {
        try {
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
        } catch (e: Exception) {
            showToast("Could not open Location settings")
        }
    }

    fun getRingerModeName(): String {
        return when (audioManager?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "SILENT"
            AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
            else -> "NORMAL"
        }
    }

    fun setRingerMode(mode: Int): Boolean {
        val am = audioManager ?: return false
        if (mode == AudioManager.RINGER_MODE_SILENT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (notificationManager?.isNotificationPolicyAccessGranted == false) {
                openSpecialPermissionSetting("dnd")
                showToast("Grant DND Policy access for Silent mode", Toast.LENGTH_LONG)
                return false
            }
        }
        return try {
            am.ringerMode = mode
            val modeName = when (mode) {
                AudioManager.RINGER_MODE_SILENT -> "Silent Mode"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate Mode"
                else -> "Normal Ringing Mode"
            }
            showToast("Audio set to $modeName")
            true
        } catch (e: SecurityException) {
            openSpecialPermissionSetting("dnd")
            showToast("Grant DND Policy access for audio mode", Toast.LENGTH_LONG)
            false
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
                openSpecialPermissionSetting("dnd")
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

    fun getScreenBrightnessPercent(): Int {
        return try {
            val raw = Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            ((raw * 100f) / 255f).roundToInt().coerceIn(0, 100)
        } catch (_: Exception) {
            50
        }
    }

    fun setScreenBrightness(percent: Int): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.System.canWrite(appContext)) {
                openSpecialPermissionSetting("write_settings")
                showToast("Grant Write Settings permission to change brightness", Toast.LENGTH_LONG)
                return false
            }
        }

        return try {
            val safePct = percent.coerceIn(0, 100)
            Settings.System.putInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val brightnessVal = ((safePct / 100f) * 255f).roundToInt().coerceIn(0, 255)
            Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, brightnessVal)
            showToast("Brightness set to $safePct%")
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun launchApp(appNameQuery: String): Boolean {
        val pm = appContext.packageManager
        val rawQuery = appNameQuery.lowercase().trim()
        val stripped = rawQuery
            .replace(Regex("\\b(open|launch|start|kholo|khol|chalu|karo|app|application|ko|please)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val cleanQuery = stripped.ifBlank { rawQuery }
        if (cleanQuery.isBlank()) return false

        val directPackages = when {
            cleanQuery.contains("youtube") -> listOf("com.google.android.youtube")
            cleanQuery.contains("whatsapp") -> listOf("com.whatsapp", "com.whatsapp.w4b")
            cleanQuery.contains("instagram") || cleanQuery == "insta" -> listOf("com.instagram.android")
            cleanQuery.contains("facebook") || cleanQuery == "fb" -> listOf("com.facebook.katana", "com.facebook.lite")
            cleanQuery.contains("telegram") -> listOf("org.telegram.messenger")
            cleanQuery.contains("spotify") -> listOf("com.spotify.music")
            cleanQuery.contains("chrome") -> listOf("com.android.chrome")
            cleanQuery.contains("camera") -> listOf("com.google.android.GoogleCamera", "com.sec.android.app.camera", "com.android.camera2", "com.android.camera")
            cleanQuery.contains("photo") || cleanQuery.contains("gallery") -> listOf("com.google.android.apps.photos", "com.sec.android.gallery3d", "com.miui.gallery")
            cleanQuery.contains("map") -> listOf("com.google.android.apps.maps")
            cleanQuery.contains("gmail") || cleanQuery.contains("email") -> listOf("com.google.android.gm")
            cleanQuery.contains("setting") -> listOf("com.android.settings")
            cleanQuery.contains("store") || cleanQuery.contains("play") -> listOf("com.android.vending")
            cleanQuery.contains("clock") -> listOf("com.google.android.deskclock", "com.sec.android.app.clockpackage", "com.android.deskclock")
            cleanQuery.contains("calc") -> listOf("com.google.android.calculator", "com.sec.android.app.popupcalculator", "com.miui.calculator", "com.android.calculator2")
            cleanQuery.contains("calendar") -> listOf("com.google.android.calendar", "com.android.calendar")
            cleanQuery.contains("contact") -> listOf("com.google.android.contacts", "com.android.contacts")
            cleanQuery.contains("phone") || cleanQuery.contains("dialer") -> listOf("com.google.android.dialer", "com.android.dialer")
            cleanQuery.contains("message") || cleanQuery == "sms" -> listOf("com.google.android.apps.messaging", "com.android.mms")
            cleanQuery.contains("files") || cleanQuery.contains("file manager") -> listOf("com.google.android.apps.nbu.files", "com.google.android.documentsui")
            cleanQuery.contains("paytm") -> listOf("net.one97.paytm")
            cleanQuery.contains("phonepe") -> listOf("com.phonepe.app")
            cleanQuery.contains("gpay") || cleanQuery.contains("google pay") -> listOf("com.google.android.apps.nbu.paisa.user")
            cleanQuery.contains("netflix") -> listOf("com.netflix.mediaclient")
            cleanQuery.contains("amazon") -> listOf("in.amazon.mShop.android.shopping", "com.amazon.mShop.android.shopping")
            cleanQuery.contains("flipkart") -> listOf("com.flipkart.android")
            else -> emptyList()
        }

        for (pkg in directPackages) {
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                appContext.startActivity(launchIntent)
                return true
            }
        }

        if (cleanQuery.contains("camera")) {
            try {
                val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                appContext.startActivity(camIntent)
                return true
            } catch (_: Exception) {}
        }

        if (cleanQuery.contains("calc")) {
            try {
                val calcIntent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                appContext.startActivity(calcIntent)
                return true
            } catch (_: Exception) {}
        }

        // Fast launcher query across all launcher-enabled activities
        try {
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivities(launcherIntent, 0)
            val exactMatch = resolveInfos.firstOrNull {
                it.loadLabel(pm).toString().equals(cleanQuery, ignoreCase = true)
            }
            val partialMatch = exactMatch ?: resolveInfos.firstOrNull {
                val label = it.loadLabel(pm).toString()
                label.contains(cleanQuery, ignoreCase = true) ||
                    it.activityInfo.packageName.contains(cleanQuery, ignoreCase = true)
            }
            val pkg = partialMatch?.activityInfo?.packageName
            if (pkg != null) {
                val launchIntent = pm.getLaunchIntentForPackage(pkg)
                if (launchIntent != null) {
                    launchIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    appContext.startActivity(launchIntent)
                    return true
                }
            }
        } catch (_: Exception) {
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
                appContext.startActivity(launchIntent)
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

        return "Battery Level: ${batteryPct}%\nStatus: ${if (isCharging) "Charging" else "Discharging"}\nHealth: $healthStr\nTemperature: ${String.format("%.1f", tempCelsius)}°C ($tech)"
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

    fun getBatteryPercentage(): Int {
        val iFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = appContext.registerReceiver(null, iFilter)
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level != -1 && scale > 0) (level * 100 / scale.toFloat()).roundToInt() else 50
    }

    fun getBatteryStatus(): String = getDetailedBatteryInfo()

    fun getVolumePercent(): Int {
        val am = audioManager ?: return 50
        return try {
            val currentVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            ((currentVol * 100f) / maxVol).roundToInt().coerceIn(0, 100)
        } catch (_: Exception) {
            50
        }
    }

    fun setVolumePercent(percent: Int): String {
        val am = audioManager ?: return "Audio service not available"
        return try {
            val safePct = percent.coerceIn(0, 100)
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val targetVol = ((safePct / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, AudioManager.FLAG_SHOW_UI)
            val actualPct = ((targetVol * 100f) / maxVol).roundToInt()
            "Media volume set to $actualPct%"
        } catch (e: Exception) {
            "Could not set volume: ${e.message}"
        }
    }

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

    fun isInternetAvailable(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val activeNetwork = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            false
        }
    }

    fun getPermissionStatusJson(): String {
        val writeSettings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.System.canWrite(appContext)
        } else {
            true
        }
        val dndAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            notificationManager?.isNotificationPolicyAccessGranted == true
        } else {
            true
        }
        val bluetoothConnect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            true
        }
        val postNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val answerCalls = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            hasPermission(Manifest.permission.ANSWER_PHONE_CALLS)
        } else {
            true
        }

        val payload = mapOf(
            "recordAudio" to hasPermission(Manifest.permission.RECORD_AUDIO),
            "callPhone" to hasPermission(Manifest.permission.CALL_PHONE),
            "readContacts" to hasPermission(Manifest.permission.READ_CONTACTS),
            "sendSms" to hasPermission(Manifest.permission.SEND_SMS),
            "readPhoneState" to hasPermission(Manifest.permission.READ_PHONE_STATE),
            "readCallLog" to hasPermission(Manifest.permission.READ_CALL_LOG),
            "bluetoothConnect" to bluetoothConnect,
            "postNotifications" to postNotifications,
            "answerPhoneCalls" to answerCalls,
            "writeSettings" to writeSettings,
            "dndPolicy" to dndAccess,
            "accessibility" to VanieAccessibilityService.isConnected(),
            "notificationListener" to VanieNotificationService.isConnected(),
            "torch" to isTorchEnabled(),
            "wifi" to isWifiEnabled(),
            "bluetooth" to isBluetoothEnabled(),
            "ringerMode" to getRingerModeName(),
            "brightnessPercent" to getScreenBrightnessPercent(),
            "volumePercent" to getVolumePercent(),
            "batteryPercent" to getBatteryPercentage(),
            "internetConnected" to isInternetAvailable()
        )
        return Gson().toJson(payload)
    }

    fun openSpecialPermissionSetting(type: String): Boolean {
        return try {
            val intent = when (type.lowercase().trim()) {
                "write_settings" -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = Uri.parse("package:${appContext.packageName}")
                }
                "app_info", "app_details", "restricted_settings" ->
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${appContext.packageName}")
                    }
                "dnd", "notification_policy" -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                "notification_listener", "notifications" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                "overlay", "bubble", "draw_over_apps" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                        data = Uri.parse("package:${appContext.packageName}")
                    }
                } else {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${appContext.packageName}")
                    }
                }
                else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${appContext.packageName}")
                }
            }.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            true
        } catch (e: Exception) {
            openSettings()
        }
    }

    fun triggerAccessibilityAction(
        action: String,
        argument: String? = null,
        secondaryArgument: String? = null
    ): Pair<Boolean, String> {
        if (!VanieAccessibilityService.isConnected()) {
            openSpecialPermissionSetting("accessibility")
            return false to "VANIE Accessibility Service is OFF. Opened Accessibility Settings — enable it for full offline app & screen control."
        }
        return when (action.lowercase().trim()) {
            "quick_settings" -> VanieAccessibilityService.openQuickSettings() to "Opened Quick Settings panel."
            "notifications" -> VanieAccessibilityService.openNotifications() to "Opened Notification shade."
            "screenshot" -> {
                val ok = VanieAccessibilityService.takeScreenshotAction()
                ok to if (ok) "Captured screenshot." else "Screenshot requires Android 9+."
            }
            "lock_screen" -> {
                val ok = VanieAccessibilityService.lockScreenAction()
                ok to if (ok) "Locking screen..." else "Screen lock requires Android 9+."
            }
            "home" -> VanieAccessibilityService.performHome() to "Navigated to Home screen."
            "recents" -> VanieAccessibilityService.performRecents() to "Opened Recent apps."
            "back" -> VanieAccessibilityService.performBack() to "Navigated Back."
            "power_dialog" -> VanieAccessibilityService.openPowerDialog() to "Opened Power menu."
            "scroll_down" -> {
                val ok = VanieAccessibilityService.scrollScreen(forward = true)
                ok to if (ok) "Scrolled down." else "No scrollable area found on current screen."
            }
            "scroll_up" -> {
                val ok = VanieAccessibilityService.scrollScreen(forward = false)
                ok to if (ok) "Scrolled up." else "No scrollable area found on current screen."
            }
            "read_screen" -> {
                val snapshot = VanieAccessibilityService.inspectInteractiveNodes(limit = 16)
                val controlsBlock = if (snapshot.nodes.isNotEmpty()) {
                    val items = snapshot.nodes.joinToString("\n") { n ->
                        val stateTag = if (n.stateLabel.isNotBlank()) " [${n.stateLabel}]" else ""
                        "${n.index}. [${n.role}] ${n.label}$stateTag"
                    }
                    "\n\n**Interactive Controls (say 'tap item N' or 'toggle <name>'):**\n$items"
                } else ""
                true to "${snapshot.summaryText}$controlsBlock"
            }
            "tap_index" -> {
                val idx = argument?.filter { it.isDigit() }?.toIntOrNull() ?: 0
                if (idx <= 0) return false to "Please specify a valid screen item number."
                val ok = VanieAccessibilityService.tapNodeByIndex(idx)
                ok to if (ok) "Tapped item #$idx." else "Could not find interactive item #$idx on screen."
            }
            "toggle_screen" -> {
                val target = argument?.trim().orEmpty()
                if (target.isBlank()) return false to "Please specify which switch or option to toggle."
                val desired = when (secondaryArgument?.lowercase()?.trim()) {
                    "on", "true", "enable" -> true
                    "off", "false", "disable" -> false
                    else -> null
                }
                VanieAccessibilityService.scrollToAndToggle(target, desiredState = desired)
            }
            "tap_text" -> {
                val target = argument?.trim().orEmpty()
                if (target.isBlank()) return false to "Please specify which button or text to tap."
                val ok = VanieAccessibilityService.tapNodeByText(target)
                ok to if (ok) "Tapped '$target'." else "Could not find '$target' on the current screen."
            }
            "type_text" -> {
                val text = argument?.trim().orEmpty()
                if (text.isBlank()) return false to "Please specify text to type."
                val fieldHint = secondaryArgument?.trim()?.takeIf { it.isNotBlank() && it != text }
                val ok = VanieAccessibilityService.typeTextOnScreen(text = text, fieldHint = fieldHint)
                ok to if (ok) {
                    if (fieldHint != null) "Typed text into '$fieldHint'." else "Typed text into active input field."
                } else {
                    "No matching editable input field found on the current screen."
                }
            }
            "long_press_text" -> {
                val target = argument?.trim().orEmpty()
                if (target.isBlank()) return false to "Please specify which element to long-press."
                val ok = VanieAccessibilityService.tapNodeByText(target, longPress = true)
                ok to if (ok) "Long-pressed '$target'." else "Could not find '$target' on screen."
            }
            "scroll_to_tap" -> {
                val target = argument?.trim().orEmpty()
                if (target.isBlank()) return false to "Please specify which text to scroll to and tap."
                val ok = VanieAccessibilityService.scrollToTextAndTap(target)
                ok to if (ok) "Found and tapped '$target'." else "Could not locate '$target' after scrolling."
            }
            "swipe_left" -> VanieAccessibilityService.swipeDirection("left") to "Swiped left."
            "swipe_right" -> VanieAccessibilityService.swipeDirection("right") to "Swiped right."
            "search_in_app" -> VanieAccessibilityService.searchInCurrentApp(argument.orEmpty())
            "submit_input" -> VanieAccessibilityService.performEditorAction("submit")
            "clear_input" -> VanieAccessibilityService.performEditorAction("clear_input")
            "scroll_top" -> VanieAccessibilityService.performEditorAction("scroll_top")
            "split_screen" -> {
                val ok = VanieAccessibilityService.toggleSplitScreen()
                ok to if (ok) "Toggled split-screen mode." else "Split screen is unsupported or unavailable here."
            }
            else -> false to "Unknown accessibility action: $action"
        }
    }

    fun getStorageAndMemorySummary(): String {
        return try {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val ramAvail = memInfo.availMem / (1024L * 1024L)
            val ramTotal = memInfo.totalMem / (1024L * 1024L)
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
            val totalGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)
            "**Device Storage & Memory:**\n" +
                "• RAM Available: **$ramAvail MB** / $ramTotal MB\n" +
                "• Storage Free: **${String.format(java.util.Locale.US, "%.1f", freeGb)} GB** / ${String.format(java.util.Locale.US, "%.1f", totalGb)} GB"
        } catch (e: Exception) {
            "Could not read storage & memory info: ${e.message}"
        }
    }

    fun getLaunchableAppsList(limit: Int = 40): List<Pair<String, String>> {
        return try {
            val pm = appContext.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            pm.queryIntentActivities(launcherIntent, 0)
                .mapNotNull { info ->
                    val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                    val pkg = info.activityInfo?.packageName?.trim().orEmpty()
                    if (label.isNotBlank() && pkg.isNotBlank()) label to pkg else null
                }
                .distinctBy { it.second }
                .sortedBy { it.first.lowercase() }
                .take(limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun openUrlOrSearch(rawUrlOrQuery: String, asWebSearch: Boolean): String {
        val clean = rawUrlOrQuery.trim()
        if (clean.isBlank()) return "Please specify a website or search query."
        val targetUri = if (!asWebSearch && (clean.startsWith("http://") || clean.startsWith("https://") || clean.contains(".") && !clean.contains(" "))) {
            val withScheme = if (clean.startsWith("http")) clean else "https://$clean"
            Uri.parse(withScheme)
        } else {
            val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
            Uri.parse("https://www.google.com/search?q=$encoded")
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, targetUri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(intent)
            if (asWebSearch) "Opened web search for '$clean'." else "Opening $targetUri..."
        } catch (e: Exception) {
            "Could not open browser: ${e.message}"
        }
    }

    fun copyToClipboard(text: String): String {
        val clean = text.trim()
        if (clean.isBlank()) return "Please provide text to copy to clipboard."
        return try {
            val cb = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return "Clipboard unavailable."
            cb.setPrimaryClip(ClipData.newPlainText("VANIE", clean))
            "Copied to clipboard: \"${clean.take(60)}\""
        } catch (e: Exception) {
            "Could not copy to clipboard: ${e.message}"
        }
    }

    fun readClipboard(): String {
        return try {
            val cb = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return "Clipboard unavailable."
            val text = cb.primaryClip?.getItemAt(0)?.coerceToText(appContext)?.toString()?.trim()
            if (text.isNullOrBlank()) "Clipboard is currently empty."
            else "**Clipboard Content:**\n$text"
        } catch (e: Exception) {
            "Could not read clipboard: ${e.message}"
        }
    }

    fun controlMediaPlayback(keyCode: Int): String {
        val am = audioManager ?: return "Audio service not available."
        return try {
            val now = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now + 20L, KeyEvent.ACTION_UP, keyCode, 0))
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "Toggled media play/pause."
                KeyEvent.KEYCODE_MEDIA_NEXT -> "Skipped to next track."
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Switched to previous track."
                else -> "Sent media command."
            }
        } catch (e: Exception) {
            "Could not control media playback: ${e.message}"
        }
    }

    fun setAutoRotation(enabled: Boolean): Pair<Boolean, String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(appContext)) {
            openSpecialPermissionSetting("write_settings")
            return false to "Grant Write Settings permission to toggle Auto-Rotate."
        }
        return try {
            Settings.System.putInt(
                appContext.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (enabled) 1 else 0
            )
            true to if (enabled) "Auto-Rotate enabled." else "Auto-Rotate disabled."
        } catch (e: Exception) {
            false to "Could not update rotation setting: ${e.message}"
        }
    }

    fun playOnYouTube(query: String): String {
        val clean = query.trim().ifBlank { "music" }
        return try {
            val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage("com.google.android.youtube")
                putExtra("query", clean)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(searchIntent)
            "Searching YouTube for '$clean'..."
        } catch (_: Exception) {
            try {
                val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
                val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                appContext.startActivity(webIntent)
                "Opened YouTube search for '$clean'."
            } catch (e: Exception) {
                "Could not open YouTube: ${e.message}"
            }
        }
    }

    fun navigateWithMaps(destination: String): String {
        val clean = destination.trim()
        if (clean.isBlank()) {
            openMaps()
            return "Opening Maps..."
        }
        return try {
            val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
            val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")).apply {
                setPackage("com.google.android.apps.maps")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(navIntent)
            "Starting Maps navigation to $clean..."
        } catch (_: Exception) {
            try {
                val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
                val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                appContext.startActivity(geoIntent)
                "Opened Maps for $clean."
            } catch (e: Exception) {
                "Could not start navigation: ${e.message}"
            }
        }
    }

    fun openCamera(): Boolean = launchApp("camera")
    fun openGallery(): Boolean = launchApp("photos")
    fun openSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
            appContext.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun openDeviceSetting(settingQuery: String): String {
        val clean = settingQuery.lowercase().trim()
        if (clean.contains("hotspot") || clean.contains("tethering")) {
            return if (openHotspotSettings()) "Opened Hotspot & Tethering settings." else "Could not open Hotspot settings."
        }
        val settingsTable = listOf(
            listOf("wifi", "wi-fi", "wlan") to ("Wi-Fi Settings" to Settings.ACTION_WIFI_SETTINGS),
            listOf("bluetooth", "bt") to ("Bluetooth Settings" to Settings.ACTION_BLUETOOTH_SETTINGS),
            listOf("mobile data", "cellular", "network", "sim") to ("Network & SIM Settings" to Settings.ACTION_WIRELESS_SETTINGS),
            listOf("data usage") to ("Data Usage Settings" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Settings.ACTION_DATA_USAGE_SETTINGS else Settings.ACTION_WIRELESS_SETTINGS),
            listOf("airplane", "flight") to ("Airplane Mode Settings" to Settings.ACTION_AIRPLANE_MODE_SETTINGS),
            listOf("nfc") to ("NFC Settings" to Settings.ACTION_NFC_SETTINGS),
            listOf("vpn") to ("VPN Settings" to Settings.ACTION_VPN_SETTINGS),
            listOf("cast", "wireless display", "screen cast") to ("Cast & Display Settings" to Settings.ACTION_CAST_SETTINGS),
            listOf("night light", "eye comfort", "blue light") to ("Night Light Settings" to Settings.ACTION_NIGHT_DISPLAY_SETTINGS),
            listOf("display", "screen", "dark mode", "dark theme") to ("Display Settings" to Settings.ACTION_DISPLAY_SETTINGS),
            listOf("sound", "volume", "ringtone", "audio") to ("Sound & Vibration Settings" to Settings.ACTION_SOUND_SETTINGS),
            listOf("battery saver", "battery_saver", "power saving") to ("Battery Saver Settings" to Settings.ACTION_BATTERY_SAVER_SETTINGS),
            listOf("battery", "power", "charging") to ("Battery Settings" to Intent.ACTION_POWER_USAGE_SUMMARY),
            listOf("default apps") to ("Default Apps Settings" to Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            listOf("apps", "app manager", "application") to ("Apps Settings" to Settings.ACTION_APPLICATION_SETTINGS),
            listOf("notification") to ("Notification Settings" to "android.settings.NOTIFICATION_SETTINGS"),
            listOf("storage") to ("Storage Settings" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            listOf("privacy") to ("Privacy Settings" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.ACTION_PRIVACY_SETTINGS else Settings.ACTION_SECURITY_SETTINGS),
            listOf("security", "biometric", "fingerprint") to ("Security & Biometrics Settings" to Settings.ACTION_SECURITY_SETTINGS),
            listOf("location", "gps") to ("Location Settings" to Settings.ACTION_LOCATION_SOURCE_SETTINGS),
            listOf("accessibility") to ("Accessibility Settings" to Settings.ACTION_ACCESSIBILITY_SETTINGS),
            listOf("developer") to ("Developer Options" to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            listOf("about phone", "device info", "system update") to ("Device Info & Update" to Settings.ACTION_DEVICE_INFO_SETTINGS),
            listOf("date", "time") to ("Date & Time Settings" to Settings.ACTION_DATE_SETTINGS),
            listOf("language", "locale") to ("Language Settings" to Settings.ACTION_LOCALE_SETTINGS),
            listOf("keyboard", "input") to ("Keyboard & Input Settings" to Settings.ACTION_INPUT_METHOD_SETTINGS),
            listOf("account", "sync") to ("Accounts & Sync Settings" to Settings.ACTION_SYNC_SETTINGS)
        )
        val match = settingsTable.firstOrNull { (keys, _) -> keys.any { clean.contains(it) } }
        val (label, action) = match?.second ?: ("System Settings" to Settings.ACTION_SETTINGS)
        return try {
            appContext.startActivity(Intent(action).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
            "Opened $label."
        } catch (_: Exception) {
            openSettings()
            "Opened System Settings (direct $label screen is restricted by this ROM)."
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
            "Stopwatch Started."
        } else {
            "Stopwatch is already running. Elapsed: ${getFormattedTime()}"
        }
    }

    fun pause(): String {
        return if (isRunning) {
            elapsedTime = System.currentTimeMillis() - startTime
            isRunning = false
            "Stopwatch Paused at ${getFormattedTime()}"
        } else {
            "Stopwatch is paused at ${getFormattedTime()}"
        }
    }

    fun reset(): String {
        startTime = 0L
        elapsedTime = 0L
        isRunning = false
        return "Stopwatch Reset to 00:00."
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
    private const val PREFS_NAME = "vanie_tasks_prefs"
    private const val KEY_TASKS = "tasks_json"
    private val taskList = mutableListOf<String>()
    private val gson = Gson()
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        loadFromPrefs()
    }

    private fun loadFromPrefs() {
        val raw = prefs?.getString(KEY_TASKS, null) ?: return
        try {
            val type = object : TypeToken<List<String>>() {}.type
            val saved: List<String>? = gson.fromJson(raw, type)
            if (saved != null) {
                taskList.clear()
                taskList.addAll(saved)
            }
        } catch (_: Exception) {
        }
    }

    private fun saveToPrefs() {
        try {
            prefs?.edit()?.putString(KEY_TASKS, gson.toJson(taskList))?.apply()
        } catch (_: Exception) {
        }
    }

    fun addTask(task: String): String {
        val cleanTask = task.trim()
        if (cleanTask.isNotEmpty()) {
            taskList.add(cleanTask)
            saveToPrefs()
            return "Task Added: '$cleanTask' (Total Tasks: ${taskList.size})"
        }
        return "Kripya task ka details batayein."
    }

    fun getTaskListSnapshot(): List<String> = taskList.toList()

    fun getTasks(): String {
        if (taskList.isEmpty()) {
            return "Aapke paas abhi koi pending task nahi hai."
        }
        val sb = StringBuilder("**Aapki Task List:**\n")
        taskList.forEachIndexed { i, t ->
            sb.append("${i + 1}. $t\n")
        }
        return sb.toString().trim()
    }

    fun clearTasks(): String {
        val count = taskList.size
        taskList.clear()
        saveToPrefs()
        return "Sabhi $count tasks clear kar diye gaye hain."
    }
}

