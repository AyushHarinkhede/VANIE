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
    ANTHROPIC(
        id = "anthropic",
        displayName = "Anthropic (Claude)",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultModel = "claude-3-5-haiku-latest"
    ),
    PERPLEXITY(
        id = "perplexity",
        displayName = "Perplexity (Live Web)",
        defaultBaseUrl = "https://api.perplexity.ai",
        defaultModel = "sonar"
    ),
    DEEPSEEK(
        id = "deepseek",
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat"
    ),
    MISTRAL(
        id = "mistral",
        displayName = "Mistral AI",
        defaultBaseUrl = "https://api.mistral.ai/v1",
        defaultModel = "mistral-small-latest"
    ),
    CEREBRAS(
        id = "cerebras",
        displayName = "Cerebras (Fast Llama)",
        defaultBaseUrl = "https://api.cerebras.ai/v1",
        defaultModel = "llama-3.3-70b"
    ),
    XAI(
        id = "xai",
        displayName = "xAI (Grok)",
        defaultBaseUrl = "https://api.x.ai/v1",
        defaultModel = "grok-3-mini"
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

enum class WebSearchProvider(
    val id: String,
    val displayName: String,
    val description: String,
    val requiresKey: Boolean
) {
    AUTO_FREE(
        id = "auto_free",
        displayName = "Free Multi-Source Web",
        description = "No key needed: News, Wiki, Wikidata, Weather, Crypto, Books & APIs",
        requiresKey = false
    ),
    TAVILY(
        id = "tavily",
        displayName = "Tavily AI Search",
        description = "AI-ready deep web search + free API fallback",
        requiresKey = true
    ),
    SERPER(
        id = "serper",
        displayName = "Serper (Google Search)",
        description = "Live Google Search results + free API fallback",
        requiresKey = true
    ),
    BRAVE(
        id = "brave",
        displayName = "Brave Web Search",
        description = "Live Brave web index + free API fallback",
        requiresKey = true
    );

    companion object {
        fun fromId(id: String?): WebSearchProvider {
            val clean = id?.lowercase()?.trim()
            return entries.firstOrNull { it.id == clean } ?: AUTO_FREE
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
    val systemPromptExtra: String = "",
    val liveWebGroundingEnabled: Boolean = true,
    val webSearchProvider: String = WebSearchProvider.AUTO_FREE.id,
    val webSearchApiKey: String = ""
) {
    fun effectiveModel(): String {
        val providerEnum = ApiProvider.fromId(provider)
        return model.trim().ifBlank { providerEnum.defaultModel }
    }

    fun effectiveBaseUrl(): String {
        val providerEnum = ApiProvider.fromId(provider)
        return if (providerEnum == ApiProvider.CUSTOM) customBaseUrl.trim() else providerEnum.defaultBaseUrl
    }

    fun effectiveWebSearchProvider(): WebSearchProvider {
        return WebSearchProvider.fromId(webSearchProvider)
    }

    fun maskedKey(): String = maskSecretKey(apiKey)

    fun maskedWebSearchKey(): String = maskSecretKey(webSearchApiKey)

    companion object {
        fun maskSecretKey(raw: String): String {
            val clean = raw.trim()
            if (clean.isEmpty()) return ""
            if (clean.length <= 8) return "••••••••"
            return "${clean.take(4)}••••${clean.takeLast(4)}"
        }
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
        private const val KEY_LIVE_WEB_GROUNDING = "live_web_grounding_enabled"
        private const val KEY_WEB_SEARCH_PROVIDER = "web_search_provider"
        private const val KEY_WEB_SEARCH_API_KEY = "web_search_api_key"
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
            val searchProvidersMeta = WebSearchProvider.entries.map { s ->
                mapOf(
                    "id" to s.id,
                    "displayName" to s.displayName,
                    "description" to s.description,
                    "requiresKey" to s.requiresKey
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
                "liveWebGroundingEnabled" to snapshot.liveWebGroundingEnabled,
                "webSearchProvider" to snapshot.effectiveWebSearchProvider().id,
                "hasApiKey" to snapshot.apiKey.isNotBlank(),
                "maskedApiKey" to snapshot.maskedKey(),
                "hasWebSearchKey" to snapshot.webSearchApiKey.isNotBlank(),
                "maskedWebSearchKey" to snapshot.maskedWebSearchKey(),
                "providers" to providersMeta,
                "webSearchProviders" to searchProvidersMeta
            )
        }
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): ApiSettingsSnapshot {
        val providerId = ApiProvider.fromId(prefs.getString(KEY_PROVIDER, ApiProvider.GEMINI.id)).id
        val providerEnum = ApiProvider.fromId(providerId)
        val searchProviderId = WebSearchProvider.fromId(
            prefs.getString(KEY_WEB_SEARCH_PROVIDER, WebSearchProvider.AUTO_FREE.id)
        ).id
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
            systemPromptExtra = prefs.getString(KEY_SYSTEM_PROMPT_EXTRA, "") ?: "",
            liveWebGroundingEnabled = prefs.getBoolean(KEY_LIVE_WEB_GROUNDING, true),
            webSearchProvider = searchProviderId,
            webSearchApiKey = prefs.getString(KEY_WEB_SEARCH_API_KEY, "") ?: ""
        )
    }

    fun save(snapshot: ApiSettingsSnapshot) {
        val cleanProvider = ApiProvider.fromId(snapshot.provider)
        val cleanSearchProvider = WebSearchProvider.fromId(snapshot.webSearchProvider)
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
            .putBoolean(KEY_LIVE_WEB_GROUNDING, snapshot.liveWebGroundingEnabled)
            .putString(KEY_WEB_SEARCH_PROVIDER, cleanSearchProvider.id)
            .putString(KEY_WEB_SEARCH_API_KEY, snapshot.webSearchApiKey.trim())
            .apply()
    }

    fun updateFromJson(jsonStr: String): ApiSettingsSnapshot {
        val existing = load()
        val mapType = object : TypeToken<Map<String, Any?>>() {}.type
        val incoming: Map<String, Any?> = gson.fromJson(jsonStr, mapType) ?: emptyMap()

        val providerEnum = ApiProvider.fromId(incoming["provider"] as? String ?: existing.provider)
        val resolvedKey = resolveIncomingSecret(
            rawInput = (incoming["apiKey"] as? String)?.trim(),
            clearRequested = (incoming["clearApiKey"] as? Boolean) == true,
            existing = existing.apiKey
        )
        val searchProviderEnum = WebSearchProvider.fromId(
            incoming["webSearchProvider"] as? String ?: existing.webSearchProvider
        )
        val resolvedSearchKey = resolveIncomingSecret(
            rawInput = (incoming["webSearchApiKey"] as? String)?.trim(),
            clearRequested = (incoming["clearWebSearchApiKey"] as? Boolean) == true,
            existing = existing.webSearchApiKey
        )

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
            systemPromptExtra = (incoming["systemPromptExtra"] as? String)?.trim() ?: existing.systemPromptExtra,
            liveWebGroundingEnabled = (incoming["liveWebGroundingEnabled"] as? Boolean) ?: existing.liveWebGroundingEnabled,
            webSearchProvider = searchProviderEnum.id,
            webSearchApiKey = resolvedSearchKey
        )
        save(updated)
        return updated
    }

    private fun resolveIncomingSecret(
        rawInput: String?,
        clearRequested: Boolean,
        existing: String
    ): String {
        return when {
            clearRequested || rawInput == KEY_CLEAR_TOKEN -> ""
            !rawInput.isNullOrEmpty() && !rawInput.contains("••••") -> rawInput
            else -> existing
        }
    }

    fun getPublicConfigJson(): String {
        return gson.toJson(buildPublicConfigMap(load()))
    }
}
