package com.vanie.ai

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.vanie.ai.control.VanieAlarmState
import com.vanie.ai.control.VanieStopwatch
import com.vanie.ai.control.VanieTaskManager
import com.vanie.ai.util.VanieTtsUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

class VanieCoreUnitTest {

    @Test
    fun ttsCleanerStripsEmojisAndMarkdownWhilePreservingSpeech() {
        val raw = "🤖 **Flashlight** turned ON! 🔦 लाइट चालू"
        val cleaned = VanieTtsUtils.cleanTextForTts(raw)
        assertFalse(cleaned.contains("🤖"))
        assertFalse(cleaned.contains("🔦"))
        assertFalse(cleaned.contains("**"))
        assertTrue(cleaned.contains("Flashlight turned ON!"))
        assertTrue(cleaned.contains("लाइट चालू"))
    }

    @Test
    fun taskManagerAndStopwatchManageStateCleanly() {
        VanieTaskManager.clearTasks()
        assertTrue(VanieTaskManager.getTasks().contains("koi pending task nahi"))

        val added = VanieTaskManager.addTask("Buy milk")
        assertTrue(added.contains("Buy milk"))
        assertTrue(VanieTaskManager.getTasks().contains("1. Buy milk"))
        VanieTaskManager.clearTasks()

        assertTrue(VanieStopwatch.reset().contains("00:00"))
        assertTrue(VanieStopwatch.start().contains("Started"))
        assertTrue(VanieStopwatch.pause().contains("Paused"))
        VanieStopwatch.reset()

        VanieAlarmState.pendingHour = 6
        VanieAlarmState.pendingMinute = 30
        assertEquals(6, VanieAlarmState.pendingHour)
        assertEquals(30, VanieAlarmState.pendingMinute)
    }

    @Test
    fun datasetJsonAndMathPatternAvoidFalsePositives() {
        val candidates = listOf(
            File("src/main/assets/vanie_dataset.json"),
            File("app/src/main/assets/vanie_dataset.json")
        )
        val datasetFile = candidates.firstOrNull { it.exists() }
        assertTrue("vanie_dataset.json should exist", datasetFile != null)

        val json = Gson().fromJson(datasetFile!!.readText(Charsets.UTF_8), JsonObject::class.java)
        val intents = json.getAsJsonObject("intents")
        val mathRegex = Pattern.compile(
            intents.get("math").asString,
            Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        )

        assertFalse("Hyphenated word wi-fi must not match math", mathRegex.matcher("turn on wi-fi").find())
        assertFalse("Hyphenated word e-mail must not match math", mathRegex.matcher("check my e-mail").find())
        assertTrue("Arithmetic expression must match math", mathRegex.matcher("calculate 25 * 4").find())

        val torchHindi = Pattern.compile(
            intents.get("torch_on").asString,
            Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE or Pattern.UNICODE_CHARACTER_CLASS
        )
        assertTrue("Hindi torch_on phrase must match", torchHindi.matcher("लाइट चालू").find())
    }
}
