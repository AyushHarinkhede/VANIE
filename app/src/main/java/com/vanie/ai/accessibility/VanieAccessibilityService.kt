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

data class InteractiveScreenNode(
    val index: Int,
    val label: String,
    val role: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val centerX: Int,
    val centerY: Int,
    val stateLabel: String = ""
)

data class ScreenInspectionSnapshot(
    val connected: Boolean,
    val foregroundPackage: String,
    val summaryText: String,
    val nodes: List<InteractiveScreenNode>
)

class VanieAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "VanieAccessibility"
        @Volatile
        var instance: VanieAccessibilityService? = null
        var pendingWhatsAppMessage: String? = null
        var isAutomationQueued = false

        fun isConnected(): Boolean = instance != null

        fun currentForegroundPackage(): String {
            return instance?.rootInActiveWindow?.packageName?.toString().orEmpty()
        }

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

        fun toggleSplitScreen(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
            return instance?.performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN) ?: false
        }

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
            return service.performSwipeDirection(if (forward) "down" else "up")
        }

        fun swipeDirection(direction: String): Boolean {
            val service = instance ?: return false
            return service.performSwipeDirection(direction)
        }

        fun tapByCoordinates(x: Float, y: Float): Boolean {
            val service = instance ?: return false
            return service.performTapGesture(x, y)
        }

        fun tapNodeByText(targetText: String, longPress: Boolean = false): Boolean {
            val service = instance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val query = targetText.trim().lowercase()
            if (query.isBlank()) return false

            if (!longPress && Regex("^(?:item|option|number|no\\.?\\s*)?[1-9][0-9]?$|^(?:first|second|third|fourth|fifth|pehla|pahla|dusra|doosra|tisra|teesra)$").matches(query)) {
                val idx = resolveSpokenItemIndex(query)
                if (idx != null && tapNodeByIndex(idx)) return true
            }

            val candidates = mutableListOf<AccessibilityNodeInfo>()
            collectAllNodes(root, candidates)

            val partial = findBestMatchingNode(candidates, query) ?: return false

            val targetAction = if (longPress) {
                AccessibilityNodeInfo.ACTION_LONG_CLICK
            } else {
                AccessibilityNodeInfo.ACTION_CLICK
            }
            var actionNode: AccessibilityNodeInfo? = partial
            while (actionNode != null && (if (longPress) !actionNode.isLongClickable else !actionNode.isClickable)) {
                actionNode = actionNode.parent
            }
            if (actionNode != null && actionNode.performAction(targetAction)) {
                return true
            }

            if (!longPress) {
                val bounds = Rect()
                partial.getBoundsInScreen(bounds)
                if (!bounds.isEmpty) {
                    return service.performTapGesture(bounds.centerX().toFloat(), bounds.centerY().toFloat())
                }
            }
            return false
        }

        fun tapNodeByIndex(indexOneBased: Int): Boolean {
            if (indexOneBased <= 0) return false
            val snapshot = inspectInteractiveNodes(limit = 45)
            val node = snapshot.nodes.firstOrNull { it.index == indexOneBased } ?: return false
            return tapByCoordinates(node.centerX.toFloat(), node.centerY.toFloat())
        }

        fun resolveSpokenItemIndex(rawTarget: String): Int? {
            val clean = rawTarget.trim().lowercase()
            val num = Regex("\\b([1-9][0-9]?)\\b").find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (num != null && num > 0) return num
            return when {
                Regex("\\b(first|1st|pehla|pahla|pehli)\\b").containsMatchIn(clean) -> 1
                Regex("\\b(second|2nd|dusra|doosra|dusri)\\b").containsMatchIn(clean) -> 2
                Regex("\\b(third|3rd|tisra|teesra|tisri)\\b").containsMatchIn(clean) -> 3
                Regex("\\b(fourth|4th|chautha|chauthi)\\b").containsMatchIn(clean) -> 4
                Regex("\\b(fifth|5th|panchva|panchwa|panchvi)\\b").containsMatchIn(clean) -> 5
                else -> null
            }
        }

        fun searchInCurrentApp(query: String): Pair<Boolean, String> {
            val clean = query.trim()
            if (clean.isBlank()) return false to "Please specify what to search inside the app."
            val service = instance ?: return false to "VANIE Accessibility Service is not enabled."
            var root = service.rootInActiveWindow ?: return false to "No active app window detected."

            var searchInput = findEditableFieldByHint(root, "search")
                ?: root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
                ?: findFirstEditableNode(root)

            if (searchInput == null) {
                // Tap Search/Explore icon or bar inside any open app, then wait for input field to open
                val openedSearch = tapNodeByText("search") ||
                    tapNodeByText("search or type") ||
                    tapNodeByText("find") ||
                    tapNodeByText("explore")
                if (openedSearch) {
                    try {
                        Thread.sleep(460L)
                    } catch (_: InterruptedException) {
                        return false to "Search interrupted."
                    }
                    root = service.rootInActiveWindow ?: root
                    searchInput = findEditableFieldByHint(root, "search")
                        ?: root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
                        ?: findFirstEditableNode(root)
                }
            }

            if (searchInput == null) {
                return false to "No search bar found on the current screen."
            }

            searchInput.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, clean)
            }
            val typed = searchInput.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (!typed) {
                return false to "Could not enter '$clean' into the search box."
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                searchInput.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }
            // Fallback submit if an explicit Search / Go button exists next to the input
            tapNodeByText("search")
            return true to "Searched for '$clean' in the current app."
        }

        fun performEditorAction(op: String): Pair<Boolean, String> {
            val service = instance ?: return false to "VANIE Accessibility Service is not enabled."
            val root = service.rootInActiveWindow ?: return false to "No active screen detected."
            return when (op.lowercase().trim()) {
                "clear", "clear_input" -> {
                    val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
                        ?: findFirstEditableNode(root)
                        ?: return false to "No editable input field found to clear."
                    val args = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                    }
                    val ok = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    ok to if (ok) "Cleared active text field." else "Could not clear text field."
                }
                "scroll_top" -> {
                    var moved = false
                    repeat(4) {
                        if (scrollScreen(forward = false)) moved = true else return@repeat
                        try {
                            Thread.sleep(240L)
                        } catch (_: InterruptedException) {
                            return moved to "Scrolled up."
                        }
                    }
                    moved to if (moved) "Scrolled back to top." else "Already at top or not scrollable."
                }
                else -> {
                    val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
                        ?: findFirstEditableNode(root)
                    if (field != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                        field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    ) {
                        return true to "Submitted input."
                    }
                    val tapped = tapNodeByText("send") || tapNodeByText("submit") || tapNodeByText("search") || tapNodeByText("done") || tapNodeByText("next")
                    tapped to if (tapped) "Submitted current screen action." else "No submit or send control found on screen."
                }
            }
        }

        fun toggleSwitchByLabel(
            targetText: String,
            desiredState: Boolean? = null,
            aliases: List<String> = emptyList()
        ): Pair<Boolean, String> {
            val queries = (listOf(targetText) + aliases)
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .distinct()
            if (queries.isEmpty()) return Pair(false, "No toggle name specified.")
            val service = instance ?: return Pair(false, "VANIE Accessibility Service is not enabled.")
            val root = service.rootInActiveWindow ?: return Pair(false, "No active screen detected.")
            val displayHeight = service.resources.displayMetrics.heightPixels.coerceAtLeast(1)

            val allNodes = mutableListOf<AccessibilityNodeInfo>()
            collectAllNodes(root, allNodes)

            for (query in queries) {
                val labelNode = findBestMatchingNode(allNodes, query) ?: continue
                val labelName = (labelNode.text?.toString()?.takeIf { it.isNotBlank() }
                    ?: labelNode.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                    ?: targetText).trim().take(60)
                val controlNode = findAssociatedToggleControl(labelNode, displayHeight) ?: labelNode
                val currentState = readNodeToggleState(controlNode) ?: readNodeToggleState(labelNode)

                if (desiredState != null && currentState != null && currentState == desiredState) {
                    val stateWord = if (desiredState) "ON" else "OFF"
                    return Pair(true, "$labelName is already $stateWord.")
                }

                val clicked = performClickOrTap(service, controlNode) ||
                    (controlNode !== labelNode && performClickOrTap(service, labelNode))
                if (clicked) {
                    val resultWord = when {
                        desiredState != null -> if (desiredState) "ON" else "OFF"
                        currentState != null -> if (!currentState) "ON" else "OFF"
                        else -> "toggled"
                    }
                    return Pair(true, "$labelName set to $resultWord.")
                }
            }
            return Pair(false, "Could not find toggle '$targetText' on the current screen.")
        }

        fun scrollToAndToggle(
            targetText: String,
            desiredState: Boolean? = null,
            maxScrolls: Int = 4,
            aliases: List<String> = emptyList()
        ): Pair<Boolean, String> {
            val firstTry = toggleSwitchByLabel(targetText, desiredState, aliases)
            if (firstTry.first) return firstTry
            repeat(maxScrolls.coerceIn(1, 8)) {
                if (!scrollScreen(forward = true)) return firstTry
                try {
                    Thread.sleep(360L)
                } catch (_: InterruptedException) {
                    return firstTry
                }
                val attempt = toggleSwitchByLabel(targetText, desiredState, aliases)
                if (attempt.first) return attempt
            }
            return Pair(false, "Could not find toggle '$targetText' after scrolling.")
        }

        fun openAndToggleQuickSettingTile(
            tileDisplayName: String,
            aliases: List<String>,
            desiredState: Boolean? = null
        ): Pair<Boolean, String> {
            val service = instance ?: return Pair(
                false,
                "Enable VANIE Accessibility Service in Settings so VANIE can toggle $tileDisplayName directly."
            )
            val prevPkg = currentForegroundPackage()
            val opened = service.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            if (!opened) {
                return Pair(false, "Could not open Quick Settings for $tileDisplayName.")
            }
            try {
                Thread.sleep(560L)
                var result = toggleSwitchByLabel(tileDisplayName, desiredState, aliases)
                if (!result.first) {
                    service.performSwipeDirection("left")
                    Thread.sleep(420L)
                    result = toggleSwitchByLabel(tileDisplayName, desiredState, aliases)
                }
                if (!result.first) {
                    service.performSwipeDirection("up")
                    Thread.sleep(420L)
                    result = toggleSwitchByLabel(tileDisplayName, desiredState, aliases)
                }
                if (result.first) {
                    Thread.sleep(240L)
                    val curPkg = currentForegroundPackage()
                    if (curPkg != prevPkg || curPkg.contains("systemui")) {
                        service.performGlobalAction(GLOBAL_ACTION_BACK)
                    }
                }
                return result
            } catch (_: InterruptedException) {
                return Pair(false, "Quick Settings toggle interrupted.")
            }
        }

        fun scrollToTextAndTap(targetText: String, maxScrolls: Int = 4): Boolean {
            if (targetText.isBlank()) return false
            if (tapNodeByText(targetText)) return true
            repeat(maxScrolls.coerceIn(1, 8)) {
                if (!scrollScreen(forward = true)) return false
                try {
                    Thread.sleep(360L)
                } catch (_: InterruptedException) {
                    return false
                }
                if (tapNodeByText(targetText)) return true
            }
            return false
        }

        fun typeTextOnScreen(text: String, submitIme: Boolean = false, fieldHint: String? = null): Boolean {
            val service = instance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val targetField = findEditableFieldByHint(root, fieldHint)
                ?: root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
                ?: findFirstEditableNode(root)
                ?: return false

            targetField.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            val typed = targetField.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (typed && submitIme && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                targetField.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }
            return typed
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
                val baseLabel = if (txt.length >= 2) txt else desc
                if (baseLabel.length >= 2) {
                    val state = readNodeToggleState(node)
                    val formatted = if (state != null) {
                        "$baseLabel [${if (state) "ON" else "OFF"}]"
                    } else {
                        baseLabel
                    }
                    lines.add(formatted)
                }
                if (lines.size >= 18) break
            }
            return if (lines.isEmpty()) {
                "No readable text elements detected on the current screen."
            } else {
                "**Current Screen Text:**\n• ${lines.joinToString("\n• ")}"
            }
        }

        fun inspectInteractiveNodes(limit: Int = 28): ScreenInspectionSnapshot {
            val service = instance ?: return ScreenInspectionSnapshot(
                connected = false,
                foregroundPackage = "",
                summaryText = "VANIE Accessibility Service is not enabled.",
                nodes = emptyList()
            )
            val root = service.rootInActiveWindow ?: return ScreenInspectionSnapshot(
                connected = true,
                foregroundPackage = "",
                summaryText = "No active window detected.",
                nodes = emptyList()
            )
            val pkg = root.packageName?.toString().orEmpty()
            val rawNodes = mutableListOf<AccessibilityNodeInfo>()
            collectAllNodes(root, rawNodes)

            val parsed = mutableListOf<InteractiveScreenNode>()
            val seen = HashSet<String>()
            val bounds = Rect()
            for (node in rawNodes) {
                val txt = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val label = txt.ifBlank { desc }
                val isInteractive = node.isClickable || node.isEditable || node.isScrollable || label.isNotBlank()
                if (!isInteractive || (label.isBlank() && !node.isEditable)) continue

                node.getBoundsInScreen(bounds)
                if (bounds.isEmpty) continue

                val key = "${label.lowercase()}|${bounds.centerX()}|${bounds.centerY()}"
                if (!seen.add(key)) continue

                val toggleState = readNodeToggleState(node)
                val stateLabel = when {
                    toggleState == true -> "ON"
                    toggleState == false -> "OFF"
                    node.isCheckable -> if (node.isChecked) "ON" else "OFF"
                    else -> ""
                }
                val role = when {
                    node.isEditable -> "input"
                    node.isCheckable || toggleState != null -> "toggle"
                    node.isClickable -> "button"
                    node.isScrollable -> "scrollable"
                    else -> "text"
                }
                parsed.add(
                    InteractiveScreenNode(
                        index = parsed.size + 1,
                        label = label.ifBlank { "(editable field)" }.take(80),
                        role = role,
                        clickable = node.isClickable,
                        editable = node.isEditable,
                        scrollable = node.isScrollable,
                        centerX = bounds.centerX(),
                        centerY = bounds.centerY(),
                        stateLabel = stateLabel
                    )
                )
                if (parsed.size >= limit) break
            }
            return ScreenInspectionSnapshot(
                connected = true,
                foregroundPackage = pkg,
                summaryText = readVisibleScreenText(),
                nodes = parsed
            )
        }

        fun clickIncomingCallAnswerButton(): Boolean {
            val service = instance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val pkg = root.packageName?.toString()?.lowercase() ?: ""
            if (!isCallUiPackage(pkg)) {
                return false
            }
            for (label in listOf("answer", "accept", "pick up", "receive")) {
                if (tapNodeByText(label)) return true
            }
            return false
        }

        fun clickIncomingCallDeclineButton(): Boolean {
            val service = instance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val pkg = root.packageName?.toString()?.lowercase() ?: ""
            if (!isCallUiPackage(pkg)) {
                return false
            }
            for (label in listOf("decline", "reject", "dismiss", "end call", "end", "hang up")) {
                if (tapNodeByText(label)) return true
            }
            return false
        }

        fun clickCallMuteButton(): Boolean {
            val service = instance ?: return false
            val root = service.rootInActiveWindow ?: return false
            val pkg = root.packageName?.toString()?.lowercase() ?: ""
            if (!isCallUiPackage(pkg)) {
                return false
            }
            for (label in listOf("mute", "silence")) {
                if (tapNodeByText(label)) return true
            }
            return false
        }

        private fun isCallUiPackage(pkg: String): Boolean {
            return pkg.contains("dialer") ||
                pkg.contains("incallui") ||
                pkg.contains("telecom") ||
                pkg.contains("phone") ||
                pkg.contains("call")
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

        private fun findEditableFieldByHint(root: AccessibilityNodeInfo, fieldHint: String?): AccessibilityNodeInfo? {
            val cleanHint = fieldHint?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
            val allNodes = mutableListOf<AccessibilityNodeInfo>()
            collectAllNodes(root, allNodes)
            val editables = allNodes.filter { it.isEditable }
            if (editables.isEmpty()) return null

            editables.firstOrNull { node ->
                val hintTxt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString()?.lowercase().orEmpty()
                } else ""
                val txt = node.text?.toString()?.lowercase().orEmpty()
                val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
                hintTxt.contains(cleanHint) || txt.contains(cleanHint) || desc.contains(cleanHint)
            }?.let { return it }

            val labelNode = findBestMatchingNode(allNodes, cleanHint) ?: return null
            val labelRect = Rect()
            labelNode.getBoundsInScreen(labelRect)
            return editables.minByOrNull { ed ->
                val edRect = Rect()
                ed.getBoundsInScreen(edRect)
                kotlin.math.abs(edRect.centerY() - labelRect.centerY()) +
                    kotlin.math.abs(edRect.centerX() - labelRect.centerX()) / 4
            }
        }

        private fun findBestMatchingNode(nodes: List<AccessibilityNodeInfo>, queryLower: String): AccessibilityNodeInfo? {
            val exact = nodes.firstOrNull { node ->
                val t = node.text?.toString()?.trim()?.lowercase().orEmpty()
                val d = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                t == queryLower || d == queryLower
            }
            if (exact != null) return exact

            val wordRegex = Regex("\\b${Regex.escape(queryLower)}\\b")
            return nodes.firstOrNull { node ->
                val t = node.text?.toString()?.trim()?.lowercase().orEmpty()
                val d = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                wordRegex.containsMatchIn(t) || wordRegex.containsMatchIn(d)
            } ?: nodes.firstOrNull { node ->
                val t = node.text?.toString()?.trim()?.lowercase().orEmpty()
                val d = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                t.contains(queryLower) || d.contains(queryLower)
            }
        }

        private fun findAssociatedToggleControl(labelNode: AccessibilityNodeInfo, displayHeight: Int): AccessibilityNodeInfo? {
            if (labelNode.isCheckable) return labelNode
            val directKids = mutableListOf<AccessibilityNodeInfo>()
            collectAllNodes(labelNode, directKids)
            directKids.firstOrNull { it.isCheckable }?.let { return it }

            val labelBounds = Rect()
            labelNode.getBoundsInScreen(labelBounds)
            var container: AccessibilityNodeInfo? = labelNode.parent
            var steps = 0
            while (container != null && steps < 4) {
                val rowBounds = Rect()
                container.getBoundsInScreen(rowBounds)
                if (!rowBounds.isEmpty && rowBounds.height() <= (displayHeight * 0.28f).toInt()) {
                    val rowNodes = mutableListOf<AccessibilityNodeInfo>()
                    collectAllNodes(container, rowNodes)
                    val alignedToggle = rowNodes.filter { it.isCheckable }.minByOrNull { sw ->
                        val swBounds = Rect()
                        sw.getBoundsInScreen(swBounds)
                        kotlin.math.abs(swBounds.centerY() - labelBounds.centerY())
                    }
                    if (alignedToggle != null) return alignedToggle
                }
                container = container.parent
                steps++
            }
            return null
        }

        private fun readNodeToggleState(node: AccessibilityNodeInfo): Boolean? {
            if (node.isCheckable) return node.isChecked
            val stateDesc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                node.stateDescription?.toString()?.trim()?.lowercase().orEmpty()
            } else ""
            if (stateDesc.isNotBlank()) {
                if (Regex("\\b(on|enabled|active|activated|connected|true|yes)\\b").containsMatchIn(stateDesc)) return true
                if (Regex("\\b(off|disabled|inactive|disconnected|false|no)\\b").containsMatchIn(stateDesc)) return false
            }
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            if (desc.isNotBlank()) {
                if (Regex("(?:,\\s*|\\bturned\\s+|\\bstate\\s*:?\\s*)(on|enabled|activated)\\b").containsMatchIn(desc)) return true
                if (Regex("(?:,\\s*|\\bturned\\s+|\\bstate\\s*:?\\s*)(off|disabled|deactivated)\\b").containsMatchIn(desc)) return false
            }
            return null
        }

        private fun performClickOrTap(service: VanieAccessibilityService, node: AccessibilityNodeInfo): Boolean {
            var clickableNode: AccessibilityNodeInfo? = node
            while (clickableNode != null && !clickableNode.isClickable) {
                clickableNode = clickableNode.parent
            }
            if (clickableNode != null && clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            return !bounds.isEmpty && service.performTapGesture(bounds.centerX().toFloat(), bounds.centerY().toFloat())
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

    private fun performSwipeDirection(direction: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        return try {
            val dm = resources.displayMetrics
            val cx = dm.widthPixels / 2f
            val cy = dm.heightPixels / 2f
            val path = Path()
            when (direction.lowercase().trim()) {
                "up" -> {
                    path.moveTo(cx, dm.heightPixels * 0.28f)
                    path.lineTo(cx, dm.heightPixels * 0.74f)
                }
                "left" -> {
                    path.moveTo(dm.widthPixels * 0.84f, cy)
                    path.lineTo(dm.widthPixels * 0.16f, cy)
                }
                "right" -> {
                    path.moveTo(dm.widthPixels * 0.16f, cy)
                    path.lineTo(dm.widthPixels * 0.84f, cy)
                }
                else -> {
                    path.moveTo(cx, dm.heightPixels * 0.72f)
                    path.lineTo(cx, dm.heightPixels * 0.26f)
                }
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
