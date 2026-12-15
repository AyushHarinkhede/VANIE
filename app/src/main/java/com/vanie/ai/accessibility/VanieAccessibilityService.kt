package com.vanie.ai.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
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

        fun openPowerDialog(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG) ?: false

        fun scrollScreen(forward: Boolean): Boolean {
            val service = instance ?: return false
            val root = service.rootInActiveWindow
            if (root != null) {
                val scrollable = findFirstScrollableNode(root)
                if (scrollable != null) {
                    val action = if (forward) {
                        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    } else {
                        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                    }
                    if (scrollable.performAction(action)) return true
                }
            }
            return service.performSwipeGesture(forward)
        }

        fun tapNodeByText(targetText: String): Boolean {
            val service = instance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val query = targetText.trim().lowercase()
            if (query.isBlank()) return false

            val candidates = mutableListOf<AccessibilityNodeInfo>()
            collectAllNodes(root, candidates)

            val exact = candidates.firstOrNull { node ->
                val t = node.text?.toString()?.trim()?.lowercase() ?: ""
                val d = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
                t == query || d == query
            }
            val partial = exact ?: candidates.firstOrNull { node ->
                val t = node.text?.toString()?.trim()?.lowercase() ?: ""
                val d = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
                t.contains(query) || d.contains(query)
            } ?: return false

            var clickableNode: AccessibilityNodeInfo? = partial
            while (clickableNode != null && !clickableNode.isClickable) {
                clickableNode = clickableNode.parent
            }
            if (clickableNode != null && clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }

            // Fallback to coordinate tap gesture on node bounds (works for custom/Flutter/WebView nodes)
            val bounds = Rect()
            partial.getBoundsInScreen(bounds)
            if (!bounds.isEmpty) {
                return service.performTapGesture(bounds.centerX().toFloat(), bounds.centerY().toFloat())
            }
            return false
        }

        fun typeTextOnScreen(text: String): Boolean {
            val service = instance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            val targetField = focused ?: findFirstEditableNode(root) ?: return false

            targetField.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            return targetField.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }

        fun readVisibleScreenText(): String {
            val service = instance ?: return "VANIE Accessibility Service is not enabled."
            val root = service.rootInActiveWindow ?: return "No active screen content available."
            val nodes = mutableListOf<AccessibilityNodeInfo>()
            collectAllNodes(root, nodes)

            val lines = LinkedHashSet<String>()
            for (node in nodes) {
                val txt = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                if (txt.isNotBlank() && txt.length >= 2) lines.add(txt)
                else if (desc.isNotBlank() && desc.length >= 2) lines.add(desc)
                if (lines.size >= 14) break
            }
            return if (lines.isEmpty()) {
                "No readable text elements detected on the current screen."
            } else {
                "**Current Screen Text:**\n• ${lines.joinToString("\n• ")}"
            }
        }

        fun clickIncomingCallAnswerButton(): Boolean {
            val service = instance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val pkg = root.packageName?.toString()?.lowercase() ?: ""
            if (!pkg.contains("dialer") && !pkg.contains("incallui") && !pkg.contains("telecom") && !pkg.contains("phone")) {
                return false
            }
            for (label in listOf("answer", "accept", "pick up")) {
                if (tapNodeByText(label)) return true
            }
            return false
        }

        private fun collectAllNodes(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
            out.add(node)
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                collectAllNodes(child, out)
            }
        }

        private fun findFirstScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.isScrollable) return node
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findFirstScrollableNode(child)
                if (found != null) return found
            }
            return null
        }

        private fun findFirstEditableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.isEditable) return node
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findFirstEditableNode(child)
                if (found != null) return found
            }
            return null
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !isAutomationQueued) return

        val pkg = event.packageName?.toString() ?: return
        val rootNode = rootInActiveWindow ?: return
        when (pkg) {
            "com.whatsapp", "com.whatsapp.w4b" -> handleWhatsAppAutomation(rootNode, pkg)
            "org.telegram.messenger" -> handleTelegramAutomation(rootNode)
        }
    }

    private fun handleWhatsAppAutomation(rootNode: AccessibilityNodeInfo, pkg: String) {
        val textToInsert = pendingWhatsAppMessage ?: return

        val entryIds = listOf("$pkg:id/entry", "com.whatsapp:id/entry")
        var inputField: AccessibilityNodeInfo? = null
        for (id in entryIds) {
            val found = rootNode.findAccessibilityNodeInfosByViewId(id)
            if (!found.isNullOrEmpty()) {
                inputField = found[0]
                break
            }
        }
        inputField = inputField ?: findFirstEditableNode(rootNode) ?: return

        val currentText = inputField.text?.toString()
        if (currentText != textToInsert) {
            val arguments = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToInsert)
            }
            inputField.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
        }

        val sendIds = listOf("$pkg:id/send", "com.whatsapp:id/send")
        for (id in sendIds) {
            val sendNodes = rootNode.findAccessibilityNodeInfosByViewId(id)
            if (!sendNodes.isNullOrEmpty()) {
                if (sendNodes[0].performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    Log.d(TAG, "WhatsApp message sent automatically via VANIE Accessibility Service!")
                    isAutomationQueued = false
                    pendingWhatsAppMessage = null
                    return
                }
            }
        }
    }

    private fun handleTelegramAutomation(rootNode: AccessibilityNodeInfo) {
        val textToInsert = pendingWhatsAppMessage ?: return
        val inputField = findFirstEditableNode(rootNode) ?: return
        if (inputField.text?.toString() != textToInsert) {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToInsert)
            }
            inputField.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
        if (tapNodeByText("Send")) {
            isAutomationQueued = false
            pendingWhatsAppMessage = null
        }
    }

    private fun performTapGesture(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        return try {
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        } catch (_: Exception) {
            false
        }
    }

    private fun performSwipeGesture(scrollDownContent: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        return try {
            val dm = resources.displayMetrics
            val cx = dm.widthPixels / 2f
            val startY = if (scrollDownContent) dm.heightPixels * 0.72f else dm.heightPixels * 0.28f
            val endY = if (scrollDownContent) dm.heightPixels * 0.26f else dm.heightPixels * 0.74f
            val path = Path().apply {
                moveTo(cx, startY)
                lineTo(cx, endY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 260L)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        } catch (_: Exception) {
            false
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
