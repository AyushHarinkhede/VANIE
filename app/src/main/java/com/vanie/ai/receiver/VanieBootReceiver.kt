package com.vanie.ai.receiver

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.vanie.ai.control.VanieAutomationConfig
import com.vanie.ai.service.VanieVoiceService

/**
 * Restores Always-On Background Device Control after device reboot or app update
 * whenever Background Voice Control was enabled by the user.
 */
class VanieBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val appCtx = context.applicationContext
        val cfg = VanieAutomationConfig(appCtx).load()
        if (!cfg.bgVoiceControlEnabled && !VanieVoiceService.isVoiceEnabled(appCtx)) {
            return
        }

        val hasAudio = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasAudio) return

        try {
            VanieVoiceService.setVoiceEnabled(appCtx, true)
        } catch (e: Exception) {
            // Android 14+ restricts starting microphone FGS silently from BOOT_COMPLETED
            Log.w("VanieBootReceiver", "Deferred BG voice start until app launch: ${e.message}")
        }
    }
}
