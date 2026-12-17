package com.vanie.ai.control

import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.nlp.NlpResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class DeviceControlStep(
    val action: String,
    val target: String? = null,
    val message: String? = null,
    val delayAfterMs: Long = 380L
)

data class LiveStepProgress(
    val active: Boolean = false,
    val stepIndex: Int = 0,
    val totalSteps: Int = 0,
    val currentLabel: String = "",
    val lastDetail: String = ""
)

data class StepExecutionRecord(
    val stepNumber: Int,
    val totalSteps: Int,
    val action: String,
    val ok: Boolean,
    val detail: String
)

/**
 * Shared live telemetry flow for multi-step background & foreground device execution.
 */
object VanieLiveControlBus {
    private val _progress = MutableStateFlow(LiveStepProgress())
    val progress: StateFlow<LiveStepProgress> = _progress.asStateFlow()

    fun publish(state: LiveStepProgress) {
        _progress.value = state
    }

    fun clear() {
        _progress.value = LiveStepProgress(active = false)
    }
}

/**
 * Executes sequential step-by-step device control plans (both offline compound commands,
 * smart device routines, and AI-planned multi-step workflows) in foreground or background.
 */
object VanieLiveControlRunner {

    private val messagingOrLiteralLeadRegex = Regex(
        "(?i)^\\s*(?:send\\s+(?:whatsapp|sms|text|message)|whatsapp\\s+(?:karo|bhejo|to)|" +
            "sms\\s+(?:karo|bhejo)|reply\\s+(?:to|with|saying)|add\\s+task|remind\\s+me|" +
            "type\\s+|enter\\s+text|copy\\s+|remember\\s+|when\\s+i\\s+say|whenever\\s+i\\s+say)\\b"
    )

    private val strictSequentialSplitter = Regex(
        "(?i)\\s*(?:,|;|\\bthen\\b|\\band\\s+then\\b|\\bfir\\b|\\bphir\\b|\\buske\\s+baad\\b)\\s*"
    )

    private val softConjunctionSplitter = Regex(
        "(?i)\\s*(?:,|;|\\band\\b|\\baur\\b|\\bthen\\b|\\bfir\\b|\\bphir\\b|\\buske\\s+baad\\b)\\s*"
    )

    fun splitCompoundCommandSegments(rawQuery: String): List<String> {
        val clean = rawQuery.trim()
        if (clean.isBlank()) return emptyList()

        val splitter = if (messagingOrLiteralLeadRegex.containsMatchIn(clean)) {
            strictSequentialSplitter
        } else {
            softConjunctionSplitter
        }
        return clean.split(splitter)
            .map { it.trim().trimEnd('.', '!') }
            .filter { it.length >= 2 }
    }

    fun buildCompoundPlan(
        rawQuery: String,
        resolver: (String) -> NlpResult
    ): List<DeviceControlStep>? {
        val segments = splitCompoundCommandSegments(rawQuery)
        if (segments.size < 2) return null

        val resolvedSteps = mutableListOf<DeviceControlStep>()
        for (seg in segments) {
            val res = resolver(seg)
            if (res.actionCommand == ActionCommand.NONE) {
                return null
            }
            val delayMs = when (res.actionCommand) {
                ActionCommand.LAUNCH_APP,
                ActionCommand.OPEN_CAMERA,
                ActionCommand.OPEN_GALLERY,
                ActionCommand.OPEN_SETTINGS,
                ActionCommand.OPEN_MAPS,
                ActionCommand.OPEN_PLAYSTORE,
                ActionCommand.OPEN_CALCULATOR,
                ActionCommand.OPEN_DEVICE_SETTING,
                ActionCommand.YOUTUBE_SEARCH,
                ActionCommand.NAVIGATE_MAPS -> 950L
                ActionCommand.SCROLL_DOWN,
                ActionCommand.SCROLL_UP,
                ActionCommand.SWIPE_LEFT,
                ActionCommand.SWIPE_RIGHT,
                ActionCommand.TAP_TEXT,
                ActionCommand.SCROLL_TO_TAP,
                ActionCommand.TYPE_TEXT,
                ActionCommand.APP_SEARCH_IN_SCREEN,
                ActionCommand.TAP_SCREEN_INDEX,
                ActionCommand.TOGGLE_SCREEN_SWITCH,
                ActionCommand.SUBMIT_SCREEN_INPUT -> 580L
                else -> 300L
            }
            resolvedSteps.add(
                DeviceControlStep(
                    action = res.actionCommand.name,
                    target = res.targetName,
                    message = res.messageBody,
                    delayAfterMs = delayMs
                )
            )
        }
        return resolvedSteps.takeIf { it.size >= 2 }
    }

    fun buildRoutineSteps(routine: ActionCommand): List<DeviceControlStep> {
        return when (routine) {
            ActionCommand.DEVICE_MODE_FOCUS -> listOf(
                DeviceControlStep("DND_ON", delayAfterMs = 260L),
                DeviceControlStep("BRIGHTNESS", target = "45", delayAfterMs = 260L),
                DeviceControlStep("VOLUME_MUTE", delayAfterMs = 220L)
            )
            ActionCommand.DEVICE_MODE_SLEEP -> listOf(
                DeviceControlStep("BRIGHTNESS", target = "15", delayAfterMs = 260L),
                DeviceControlStep("DND_ON", delayAfterMs = 260L),
                DeviceControlStep("MODE_VIBRATE", delayAfterMs = 240L),
                DeviceControlStep("VOLUME_MUTE", delayAfterMs = 220L)
            )
            ActionCommand.DEVICE_MODE_DRIVING -> listOf(
                DeviceControlStep("MODE_RING", delayAfterMs = 240L),
                DeviceControlStep("BRIGHTNESS", target = "85", delayAfterMs = 240L),
                DeviceControlStep("SPEAKER_ON", delayAfterMs = 240L),
                DeviceControlStep("CALL_AUTO_REPLY_ON", delayAfterMs = 220L)
            )
            ActionCommand.DEVICE_MODE_MEETING -> listOf(
                DeviceControlStep("MODE_VIBRATE", delayAfterMs = 240L),
                DeviceControlStep("DND_ON", delayAfterMs = 260L),
                DeviceControlStep("VOLUME_MUTE", delayAfterMs = 240L),
                DeviceControlStep("BRIGHTNESS", target = "35", delayAfterMs = 220L)
            )
            else -> emptyList()
        }
    }

    suspend fun executePlan(
        steps: List<DeviceControlStep>,
        stepExecutor: suspend (DeviceControlStep) -> Pair<Boolean, String>,
        onStepProgress: ((LiveStepProgress) -> Unit)? = null
    ): String {
        if (steps.isEmpty()) return "No executable device steps provided."
        val safeSteps = steps.take(10)
        val total = safeSteps.size
        val records = mutableListOf<StepExecutionRecord>()

        try {
            safeSteps.forEachIndexed { idx, step ->
                val stepNum = idx + 1
                val cleanAction = step.action.uppercase(Locale.US).trim()
                val label = formatStepLabel(cleanAction, step.target, step.message)
                val runningProgress = LiveStepProgress(
                    active = true,
                    stepIndex = stepNum,
                    totalSteps = total,
                    currentLabel = label,
                    lastDetail = "Running step $stepNum/$total..."
                )
                VanieLiveControlBus.publish(runningProgress)
                onStepProgress?.invoke(runningProgress)

                if (cleanAction == "WAIT_MS" || cleanAction == "WAIT" || cleanAction == "DELAY") {
                    val waitMs = step.target?.filter { it.isDigit() }?.toLongOrNull()?.coerceIn(150L, 10_000L) ?: 1000L
                    delay(waitMs)
                    records.add(
                        StepExecutionRecord(
                            stepNumber = stepNum,
                            totalSteps = total,
                            action = cleanAction,
                            ok = true,
                            detail = "Waited ${waitMs}ms."
                        )
                    )
                } else {
                    val (ok, detail) = try {
                        stepExecutor(step)
                    } catch (e: Exception) {
                        false to "Step error: ${e.message}"
                    }
                    records.add(
                        StepExecutionRecord(
                            stepNumber = stepNum,
                            totalSteps = total,
                            action = cleanAction,
                            ok = ok,
                            detail = detail
                        )
                    )
                    val updatedProgress = LiveStepProgress(
                        active = true,
                        stepIndex = stepNum,
                        totalSteps = total,
                        currentLabel = label,
                        lastDetail = detail
                    )
                    VanieLiveControlBus.publish(updatedProgress)
                    onStepProgress?.invoke(updatedProgress)

                    if (idx < safeSteps.lastIndex) {
                        delay(step.delayAfterMs.coerceIn(120L, 4000L))
                    }
                }
            }
        } finally {
            VanieLiveControlBus.clear()
        }

        val okCount = records.count { it.ok }
        return buildString {
            append("**Live Step-by-Step Control ($okCount/$total completed):**")
            records.forEach { rec ->
                val badge = if (rec.ok) "OK" else "Note"
                append("\n${rec.stepNumber}. [$badge] ${rec.detail}")
            }
        }
    }

    fun formatStepLabel(action: String, target: String?, message: String?): String {
        val extra = target?.takeIf { it.isNotBlank() } ?: message?.takeIf { it.isNotBlank() }
        val pretty = action.lowercase(Locale.US).replace('_', ' ')
            .replaceFirstChar { it.uppercase() }
        return if (!extra.isNullOrBlank()) "$pretty ($extra)" else pretty
    }
}
