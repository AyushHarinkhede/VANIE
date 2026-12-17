package com.vanie.ai.util

import java.util.Calendar
import kotlin.random.Random

data class StarterSuggestion(
    val id: String,
    val category: String,
    val iconKey: String,
    val title: String
)

/**
 * Generates fresh, non-repeating, context-aware starter suggestions on every session,
 * New Chat, Clear Chat, or refresh action.
 */
object VanieSuggestionEngine {

    private val baseSuggestions = listOf(
        // Device Control & Live Step-by-Step Automation
        StarterSuggestion("dev_flashlight", "device", "bolt", "Turn on flashlight and check battery status"),
        StarterSuggestion("dev_focus", "device", "devices", "Activate focus mode: DND on, brightness 45%, mute media"),
        StarterSuggestion("dev_wifi", "device", "devices", "Check Wi-Fi & network signal status"),
        StarterSuggestion("dev_notif", "device", "notifications", "Check who messaged me recently"),
        StarterSuggestion("dev_sys_report", "device", "devices", "Run full device & architecture report"),
        StarterSuggestion("dev_bright_dnd", "device", "bolt", "Set brightness to 40% and turn on DND"),
        StarterSuggestion("dev_storage", "device", "devices", "Check free storage and RAM memory"),
        StarterSuggestion("dev_bg_voice", "device", "notifications", "Turn on background voice control"),

        // Live Utilities & Internet Knowledge
        StarterSuggestion("util_fx", "utility", "explore", "Convert 100 USD to INR right now"),
        StarterSuggestion("util_crypto", "utility", "explore", "Check live Bitcoin and Ethereum price in INR"),
        StarterSuggestion("util_speed", "utility", "bolt", "Test my internet speed right now"),
        StarterSuggestion("util_define", "utility", "psychology", "Define serendipity with an example"),
        StarterSuggestion("util_translate", "utility", "psychology", "Translate Good morning have a great day to Hindi"),
        StarterSuggestion("util_timer", "utility", "timer", "Set a 15 minute focus timer"),
        StarterSuggestion("util_task", "utility", "timer", "Show my pending tasks list"),
        StarterSuggestion("util_weather_in", "utility", "cloud", "Check today's weather & AQI in Delhi"),
        StarterSuggestion("util_live_news", "utility", "explore", "Top live India & world news headlines today"),
        StarterSuggestion("util_tech_news", "utility", "explore", "Summarize trending tech news from today"),
        StarterSuggestion("util_country", "utility", "explore", "Population, capital, and currency of Japan"),
        StarterSuggestion("util_world_time", "utility", "timer", "What is the current time in Tokyo right now?"),
        StarterSuggestion("util_iss", "utility", "explore", "Where is the International Space Station right now?"),

        // Learning & Ideas
        StarterSuggestion("learn_quantum", "learning", "psychology", "Explain quantum computing in simple words"),
        StarterSuggestion("learn_projects", "learning", "sparkles", "Unique and creative weekend project ideas"),
        StarterSuggestion("learn_python", "learning", "psychology", "Teach me 3 clever Python coding tricks"),
        StarterSuggestion("learn_ai", "learning", "sparkles", "How do large language models work locally?"),
        StarterSuggestion("learn_space", "learning", "explore", "Tell me 3 mind-blowing facts about black holes"),
        StarterSuggestion("learn_history", "learning", "explore", "Who invented the World Wide Web and how?"),

        // Creativity & Daily Life
        StarterSuggestion("life_focus", "lifestyle", "timer", "Build a distraction-free 2 hour study sprint"),
        StarterSuggestion("life_riddle", "fun", "sparkles", "Challenge me with a clever logic riddle"),
        StarterSuggestion("life_email", "productivity", "sparkles", "Draft a polite follow-up email for a meeting"),
        StarterSuggestion("life_hinglish", "productivity", "sparkles", "Mera aaj ka quick summary aur plan banao"),
        StarterSuggestion("life_fitness", "lifestyle", "bolt", "Suggest a 10 minute desk stretch routine"),
        StarterSuggestion("life_week_plan", "productivity", "timer", "Create a simple 3-step plan to organize my week"),
        StarterSuggestion("life_analogy", "learning", "psychology", "Explain a new idea using an everyday analogy"),
        StarterSuggestion("life_birthday", "creativity", "sparkles", "Write a warm birthday message for a close friend"),
        StarterSuggestion("life_breathing", "wellness", "timer", "Guide me through a calm 5-minute breathing reset"),
        StarterSuggestion("life_dinner", "lifestyle", "explore", "Suggest an easy dinner using common pantry ingredients"),
        StarterSuggestion("util_temperature", "utility", "explore", "Convert 25 degrees Celsius to Fahrenheit")
    )

    fun generateFreshSuggestions(
        count: Int = 4,
        excludeTitles: Set<String> = emptySet(),
        userCity: String = "",
        userAge: Int? = null,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
        seed: Long = System.nanoTime()
    ): List<StarterSuggestion> {
        val pool = baseSuggestions.toMutableList()

        // Inject contextual time-of-day suggestion
        val timePrompt = when (hourOfDay) {
            in 5..11 -> StarterSuggestion("ctx_morning", "lifestyle", "sparkles", "Give me a crisp morning focus plan for today")
            in 12..16 -> StarterSuggestion("ctx_afternoon", "lifestyle", "timer", "Suggest a quick afternoon productivity boost")
            in 17..20 -> StarterSuggestion("ctx_evening", "lifestyle", "explore", "Summarize trending tech news from today")
            else -> StarterSuggestion("ctx_night", "device", "bolt", "Dim brightness to 20% and switch to vibrate mode")
        }
        pool.add(timePrompt)

        // Inject user's Google/profile location if available
        val cleanCity = userCity.trim()
        if (cleanCity.isNotBlank()) {
            pool.add(
                StarterSuggestion(
                    "ctx_city_weather",
                    "utility",
                    "cloud",
                    "What is the weather and AQI in $cleanCity right now?"
                )
            )
        }

        // Inject age-tailored learning/career suggestion if available
        if (userAge != null && userAge in 10..99) {
            val agePrompt = when {
                userAge < 23 -> "Top high-growth tech skills to build at age $userAge"
                userAge < 35 -> "Smart career and deep-work habits for my ${userAge}s"
                else -> "Best daily wellness and productivity habits to stay sharp"
            }
            pool.add(StarterSuggestion("ctx_age", "learning", "psychology", agePrompt))
        }

        val rng = Random(seed)
        val freshCandidates = pool.filter { it.title !in excludeTitles }.ifEmpty { pool }

        // First pass: pick up to 1 per category for topical diversity
        val picked = mutableListOf<StarterSuggestion>()
        val usedCategories = mutableSetOf<String>()
        val shuffled = freshCandidates.shuffled(rng)

        for (item in shuffled) {
            if (picked.size >= count) break
            if (item.category !in usedCategories) {
                picked.add(item)
                usedCategories.add(item.category)
            }
        }

        // Second pass: fill remaining slots without duplicating titles
        val pickedTitles = picked.map { it.title }.toMutableSet()
        for (item in shuffled) {
            if (picked.size >= count) break
            if (item.title !in pickedTitles) {
                picked.add(item)
                pickedTitles.add(item.title)
            }
        }

        // Fallback if excludeTitles eliminated too many items
        if (picked.size < count) {
            for (item in pool.shuffled(rng)) {
                if (picked.size >= count) break
                if (item.title !in pickedTitles) {
                    picked.add(item)
                    pickedTitles.add(item.title)
                }
            }
        }

        return picked
    }
}
