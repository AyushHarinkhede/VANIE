package com.vanie.ai.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class VanieAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "VanieAccessibility"
        @Volatile
        var instance: VanieAccessibilityService? = null
        var pendingWhatsAppMessage: String? = null
        var isAutomationQueued = false

        fun isConnected(): Boolean = instance != null

        fun openQuickSettings(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS) ?: false

        fun openNotifications(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) ?: false

        fun takeScreenshotAction(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            return instance?.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) ?: false
        }

        fun lockScreenAction(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            return instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) ?: false
        }

        fun performHome(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_HOME) ?: false

        fun performRecents(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_RECENTS) ?: false

        fun performBack(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_BACK) ?: false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !isAutomationQueued) return

        val pkg = event.packageName?.toString()
        if (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") {
            val rootNode = rootInActiveWindow ?: return
            handleWhatsAppAutomation(rootNode)
        }
    }

    private fun handleWhatsAppAutomation(rootNode: AccessibilityNodeInfo) {
        val textToInsert = pendingWhatsAppMessage ?: return

        // 1. Find Chat Entry Field (WhatsApp / WhatsApp Business)
        val inputNodes = rootNode.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
        if (!inputNodes.isNullOrEmpty()) {
            val inputField = inputNodes[0]
            val currentText = inputField.text?.toString()
            if (currentText != textToInsert) {
                val arguments = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToInsert)
                }
                inputField.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
            }

            // 2. Find and Click Send Button (once visible after text insertion)
            val sendNodes = rootNode.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send")
            if (!sendNodes.isNullOrEmpty()) {
                val clicked = sendNodes[0].performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    Log.d(TAG, "WhatsApp message sent automatically via VANIE Accessibility Service!")
                    isAutomationQueued = false
                    pendingWhatsAppMessage = null
                }
            }
        }
    }

    override fun onInterrupt() {
        Log.d(TAG, "VanieAccessibilityService Interrupted")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "VanieAccessibilityService Connected!")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }
}
