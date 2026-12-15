package com.vanie.ai

import android.app.Application
import android.util.Log
import com.vanie.ai.python.VaniePythonBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VanieApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Pre-warm Chaquopy Python off the main thread so app startup never blocks or ANRs
        appScope.launch {
            try {
                VaniePythonBridge.ensurePythonStarted(this@VanieApplication)
                Log.d(TAG, "Chaquopy Python engine pre-warmed asynchronously.")
            } catch (e: Throwable) {
                Log.e(TAG, "Chaquopy async pre-warm exception: ${e.message}", e)
            }
        }
    }

    companion object {
        private const val TAG = "VanieApplication"
    }
}
