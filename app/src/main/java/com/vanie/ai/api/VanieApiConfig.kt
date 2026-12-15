package com.vanie.ai.api

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

enum class ApiProvider(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val requiresKey: Boolean = true
) {
    GEMINI(
        id = "gemini",
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.5-flash"
    ),
    OPENAI(
        id = "openai",
        displayName = "OpenAI (GPT)",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini"
    ),
    GROQ(
        id = "groq",
        displayName = "Groq (Llama)",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile"
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "google/gemini-2.0-flash-001"
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom OpenAI-Compatible",
        defaultBaseUrl = "",
        defaultModel = "gpt-4o-mini"
    );

    companion object {
        fun fromId(id: String?): ApiProvider {
            val clean = id?.lowercase()?.trim()
            return entries.firstOrNull { it.id == clean } ?: GEMINI
        }
    }
}

data class ApiSettingsSnapshot(
    val onlineAiEnabled: Boolean = true,
    val provider: String = ApiProvider.GEMINI.id,
    val apiKey: String = "",
    val model: String = ApiProvider.GEMINI.defaultModel,
    val customBaseUrl: String = "",
    val weatherApiEnabled: Boolean = true,
    val webFallbackEnabled: Boolean = true,
    val toolerApisEnabled: Boolean = true,
    val autoPersonalizeEnabled: Boolean = true,
    val selfLearningEnabled: Boolean = true,
    val systemPromptExtra: String = ""
) {
    fun effectiveModel(): String {
        val providerEnum = ApiProvider.fromId(provider)
        return model.trim().ifBlank { providerEnum.defaultModel }
    }

    fun effectiveBaseUrl(): String {
        val providerEnum = ApiProvider.fromId(provider)
        return customBaseUrl.trim().ifBlank { providerEnum.defaultBaseUrl }
    }

    fun maskedKey(): String {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return ""
        if (clean.length <= 8) return "••••••••"
        return "${clean.take(4)}••••${clean.takeLast(4)}"
    }
}

class VanieApiConfig(context: Context) {

    companion object {
        const val PREFS_NAME = "vanie_api_config"
        private const val KEY_ONLINE_AI_ENABLED = "online_ai_enabled"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_CUSTOM_BASE_URL = "custom_base_url"
        private const val KEY_WEATHER_API_ENABLED = "weather_api_enabled"
        private const val KEY_WEB_FALLBACK_ENABLED = "web_fallback_enabled"
        private const val KEY_TOOLER_APIS_ENABLED = "tooler_apis_enabled"
        private const val KEY_AUTO_PERSONALIZE_ENABLED = "auto_personalize_enabled"
        private const val KEY_SELF_LEARNING_ENABLED = "self_learning_enabled"
        private const val KEY_SYSTEM_PROMPT_EXTRA = "system_prompt_extra"
        private const val KEY_CLEAR_TOKEN = "__CLEAR__"
        private val gson = Gson()

        fun buildPublicConfigMap(snapshot: ApiSettingsSnapshot): Map<String, Any> {
            val providersMeta = ApiProvider.entries.map { p ->
                mapOf(
                    "id" to p.id,
                    "displayName" to p.displayName,
                    "defaultBaseUrl" to p.defaultBaseUrl,
                    "defaultModel" to p.defaultModel
                )
            }
            return mapOf(
                "onlineAiEnabled" to snapshot.onlineAiEnabled,
                "provider" to ApiProvider.fromId(snapshot.provider).id,
                "model" to snapshot.effectiveModel(),
                "customBaseUrl" to snapshot.customBaseUrl,
                "weatherApiEnabled" to snapshot.weatherApiEnabled,
                "webFallbackEnabled" to snapshot.webFallbackEnabled,
                "toolerApisEnabled" to snapshot.toolerApisEnabled,
                "autoPersonalizeEnabled" to snapshot.autoPersonalizeEnabled,
                "selfLearningEnabled" to snapshot.selfLearningEnabled,
                "systemPromptExtra" to snapshot.systemPromptExtra,
                "hasApiKey" to snapshot.apiKey.isNotBlank(),
                "maskedApiKey" to snapshot.maskedKey(),
                "providers" to providersMeta
            )
        }
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): ApiSettingsSnapshot {
        val providerId = ApiProvider.fromId(prefs.getString(KEY_PROVIDER, ApiProvider.GEMINI.id)).id
        val providerEnum = ApiProvider.fromId(providerId)
        return ApiSettingsSnapshot(
            onlineAiEnabled = prefs.getBoolean(KEY_ONLINE_AI_ENABLED, true),
            provider = providerId,
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            model = (prefs.getString(KEY_MODEL, providerEnum.defaultModel) ?: providerEnum.defaultModel)
                .ifBlank { providerEnum.defaultModel },
            customBaseUrl = prefs.getString(KEY_CUSTOM_BASE_URL, "") ?: "",
            weatherApiEnabled = prefs.getBoolean(KEY_WEATHER_API_ENABLED, true),
            webFallbackEnabled = prefs.getBoolean(KEY_WEB_FALLBACK_ENABLED, true),
            toolerApisEnabled = prefs.getBoolean(KEY_TOOLER_APIS_ENABLED, true),
            autoPersonalizeEnabled = prefs.getBoolean(KEY_AUTO_PERSONALIZE_ENABLED, true),
            selfLearningEnabled = prefs.getBoolean(KEY_SELF_LEARNING_ENABLED, true),
            systemPromptExtra = prefs.getString(KEY_SYSTEM_PROMPT_EXTRA, "") ?: ""
        )
    }

    fun save(snapshot: ApiSettingsSnapshot) {
        val cleanProvider = ApiProvider.fromId(snapshot.provider)
        prefs.edit()
            .putBoolean(KEY_ONLINE_AI_ENABLED, snapshot.onlineAiEnabled)
            .putString(KEY_PROVIDER, cleanProvider.id)
            .putString(KEY_API_KEY, snapshot.apiKey.trim())
            .putString(KEY_MODEL, snapshot.model.trim().ifBlank { cleanProvider.defaultModel })
            .putString(KEY_CUSTOM_BASE_URL, snapshot.customBaseUrl.trim())
            .putBoolean(KEY_WEATHER_API_ENABLED, snapshot.weatherApiEnabled)
            .putBoolean(KEY_WEB_FALLBACK_ENABLED, snapshot.webFallbackEnabled)
            .putBoolean(KEY_TOOLER_APIS_ENABLED, snapshot.toolerApisEnabled)
            .putBoolean(KEY_AUTO_PERSONALIZE_ENABLED, snapshot.autoPersonalizeEnabled)
            .putBoolean(KEY_SELF_LEARNING_ENABLED, snapshot.selfLearningEnabled)
            .putString(KEY_SYSTEM_PROMPT_EXTRA, snapshot.systemPromptExtra.trim())
            .apply()
    }

    fun updateFromJson(jsonStr: String): ApiSettingsSnapshot {
        val existing = load()
        val mapType = object : TypeToken<Map<String, Any?>>() {}.type
        val incoming: Map<String, Any?> = gson.fromJson(jsonStr, mapType) ?: emptyMap()

        val providerEnum = ApiProvider.fromId(incoming["provider"] as? String ?: existing.provider)
        val rawKeyInput = (incoming["apiKey"] as? String)?.trim()
        val clearKey = (incoming["clearApiKey"] as? Boolean) == true || rawKeyInput == KEY_CLEAR_TOKEN
        val resolvedKey = when {
            clearKey -> ""
            !rawKeyInput.isNullOrEmpty() && !rawKeyInput.contains("••••") -> rawKeyInput
            else -> existing.apiKey
        }

        val rawModel = (incoming["model"] as? String)?.trim()
        val resolvedModel = when {
            !rawModel.isNullOrEmpty() -> rawModel
            providerEnum.id != existing.provider -> providerEnum.defaultModel
            else -> existing.model
        }

        val updated = ApiSettingsSnapshot(
            onlineAiEnabled = (incoming["onlineAiEnabled"] as? Boolean) ?: existing.onlineAiEnabled,
            provider = providerEnum.id,
            apiKey = resolvedKey,
            model = resolvedModel,
            customBaseUrl = (incoming["customBaseUrl"] as? String)?.trim() ?: existing.customBaseUrl,
            weatherApiEnabled = (incoming["weatherApiEnabled"] as? Boolean) ?: existing.weatherApiEnabled,
            webFallbackEnabled = (incoming["webFallbackEnabled"] as? Boolean) ?: existing.webFallbackEnabled,
            toolerApisEnabled = (incoming["toolerApisEnabled"] as? Boolean) ?: existing.toolerApisEnabled,
            autoPersonalizeEnabled = (incoming["autoPersonalizeEnabled"] as? Boolean) ?: existing.autoPersonalizeEnabled,
            selfLearningEnabled = (incoming["selfLearningEnabled"] as? Boolean) ?: existing.selfLearningEnabled,
            systemPromptExtra = (incoming["systemPromptExtra"] as? String)?.trim() ?: existing.systemPromptExtra
        )
        save(updated)
        return updated
    }

    fun getPublicConfigJson(): String {
        return gson.toJson(buildPublicConfigMap(load()))
    }
}
