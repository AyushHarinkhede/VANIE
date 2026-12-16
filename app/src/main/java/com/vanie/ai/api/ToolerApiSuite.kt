package com.vanie.ai.api

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.vanie.ai.nlp.KnowledgeIntent
import com.vanie.ai.nlp.VanieQueryUnderstanding
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Unified result produced by VANIE's zero-key Tooler & Online API integrations.
 */
data class ToolApiResult(
    val success: Boolean,
    val apiId: String,
    val apiLabel: String,
    val reply: String,
    val sourceTag: String,
    val rawContextForLlm: String = "",
    val latencyMs: Long = 0L,
    val error: String? = null
)

interface FxRateCacheStore {
    fun getRatesJson(): String?
    fun saveRatesJson(json: String, updatedAt: String)
    fun getUpdatedAt(): String?
}

class SharedPrefsFxCache(context: Context) : FxRateCacheStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("vanie_fx_cache", Context.MODE_PRIVATE)

    override fun getRatesJson(): String? = prefs.getString("rates_json", null)
    override fun getUpdatedAt(): String? = prefs.getString("updated_at", null)
    override fun saveRatesJson(json: String, updatedAt: String) {
        prefs.edit()
            .putString("rates_json", json)
            .putString("updated_at", updatedAt)
            .apply()
    }
}

class InMemoryFxCache : FxRateCacheStore {
    private var rates: String? = null
    private var updated: String? = null
    override fun getRatesJson(): String? = rates
    override fun getUpdatedAt(): String? = updated
    override fun saveRatesJson(json: String, updatedAt: String) {
        rates = json
        updated = updatedAt
    }
}

/**
 * Incorporates all live online APIs from Tooler alongside additional zero-key APIs:
 * - Weather + Air Quality + IP Auto-Location (Open-Meteo Forecast, Open-Meteo AQI, Wttr.in, ipwho.is, freeipapi.com)
 * - Currency Exchange Rates with local offline fallback (open.er-api.com)
 * - Public IP & Geo Diagnostics (ipwho.is, freeipapi.com)
 * - Network Speed & Ping Diagnostics (Cloudflare 1.1.1.1 trace + __down, Google DNS)
 * - DNS & Website Metadata Analyzer (dns.google, api.microlink.io)
 * - Product Barcode & ISBN Book Lookup (OpenFoodFacts, OpenBeautyFacts, OpenProductsFacts, UPCitemdb, OpenLibrary)
 * - English Dictionary & Phonetics (api.dictionaryapi.dev)
 * - Live Internet Radio Station Finder (radio-browser.info + curated Tooler stations)
 * - Device Specs & Knowledge Search (Wikipedia Search/REST + DuckDuckGo)
 */
class ToolerApiSuite(
    private val transport: HttpTransport = VanieOnlineApiClient.defaultHttpTransport,
    private val fxCache: FxRateCacheStore = InMemoryFxCache()
) {
    constructor(context: Context) : this(
        transport = VanieOnlineApiClient.defaultHttpTransport,
        fxCache = SharedPrefsFxCache(context)
    )

    val extended: VanieExtendedApis = VanieExtendedApis(transport)

    fun detectAutoLocationCity(): ToolApiResult {
        val start = System.currentTimeMillis()
        val ipWhoResp = transport.execute("https://ipwho.is/", "GET", jsonHeaders, null)
        if (ipWhoResp.statusCode in 200..299) {
            val parsed = parseIpWhoResponse(ipWhoResp.body)
            if (parsed != null) {
                return ToolApiResult(
                    success = true,
                    apiId = "ip_geo",
                    apiLabel = "ipwho.is Geo API",
                    reply = parsed.summaryText,
                    sourceTag = "ip_api",
                    rawContextForLlm = parsed.summaryText,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        }

        val freeIpResp = transport.execute("https://freeipapi.com/api/json", "GET", jsonHeaders, null)
        if (freeIpResp.statusCode in 200..299) {
            val parsed = parseFreeIpApiResponse(freeIpResp.body)
            if (parsed != null) {
                return ToolApiResult(
                    success = true,
                    apiId = "ip_geo",
                    apiLabel = "FreeIPAPI Geo",
                    reply = parsed,
                    sourceTag = "ip_api",
                    rawContextForLlm = parsed,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        }

        return ToolApiResult(
            success = false,
            apiId = "ip_geo",
            apiLabel = "IP Geo API",
            reply = "",
            sourceTag = "ip_api",
            latencyMs = System.currentTimeMillis() - start,
            error = "Could not resolve public IP or location."
        )
    }

    fun fetchWeatherAndAqi(cityHint: String, preferredCity: String? = null, includeAqiFocus: Boolean = false): ToolApiResult {
        val start = System.currentTimeMillis()
        var targetCity = extractCityFromWeatherOrAqi(cityHint)
        var lat: Double? = null
        var lon: Double? = null
        var displayLabel = ""

        if (targetCity.isBlank() && !preferredCity.isNullOrBlank()) {
            targetCity = preferredCity.trim()
        }

        if (targetCity.isNotBlank()) {
            val encoded = URLEncoder.encode(targetCity, "UTF-8")
            val geoResp = transport.execute(
                "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json",
                "GET",
                jsonHeaders,
                null
            )
            if (geoResp.statusCode in 200..299) {
                val geo = VanieOnlineApiClient.parseGeocodingResult(geoResp.body)
                if (geo != null) {
                    lat = geo.lat
                    lon = geo.lon
                    displayLabel = geo.displayName
                }
            }
        }

        // If no city matched or none provided, auto-locate via ipwho.is (like Tooler)
        if (lat == null || lon == null) {
            val ipResp = transport.execute("https://ipwho.is/", "GET", jsonHeaders, null)
            if (ipResp.statusCode in 200..299) {
                val parsed = parseIpWhoResponse(ipResp.body)
                if (parsed != null && parsed.lat != null && parsed.lon != null) {
                    lat = parsed.lat
                    lon = parsed.lon
                    displayLabel = listOfNotNull(parsed.city, parsed.country).joinToString(", ")
                }
            }
        }

        if (lat == null || lon == null) {
            lat = 28.6139
            lon = 77.2090
            displayLabel = "New Delhi, India"
        }

        val forecastUrl =
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m,surface_pressure" +
                "&daily=temperature_2m_max,temperature_2m_min,uv_index_max,precipitation_probability_max&forecast_days=2&timezone=auto"
        val aqiUrl =
            "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon" +
                "&current=us_aqi,pm2_5,pm10,ozone"

        val weatherResp = transport.execute(forecastUrl, "GET", jsonHeaders, null)
        val aqiResp = transport.execute(aqiUrl, "GET", jsonHeaders, null)

        val weatherParsed = if (weatherResp.statusCode in 200..299) {
            parseRichOpenMeteoWeather(weatherResp.body)
        } else null

        val aqiParsed = if (aqiResp.statusCode in 200..299) {
            parseOpenMeteoAqi(aqiResp.body)
        } else null

        if (weatherParsed != null || aqiParsed != null) {
            val combined = buildString {
                if (includeAqiFocus && aqiParsed != null) {
                    append("**Air Quality ($displayLabel):**\n$aqiParsed")
                    if (weatherParsed != null) append("\n\n**Weather:**\n$weatherParsed")
                } else {
                    if (weatherParsed != null) append("**Live Weather ($displayLabel):**\n$weatherParsed")
                    if (aqiParsed != null) append("\n**Air Quality:** $aqiParsed")
                }
            }
            return ToolApiResult(
                success = true,
                apiId = if (includeAqiFocus) "air_quality" else "weather_aqi",
                apiLabel = "Open-Meteo Weather + AQI",
                reply = combined.trim(),
                sourceTag = "weather_api",
                rawContextForLlm = combined.trim(),
                latencyMs = System.currentTimeMillis() - start
            )
        }

        // Wttr.in backup (just like Tooler's weather_telemetry_service)
        val wttrResp = transport.execute("https://wttr.in/$lat,$lon?format=j1", "GET", jsonHeaders, null)
        if (wttrResp.statusCode in 200..299) {
            val wttrText = parseWttrFallback(wttrResp.body, displayLabel)
            if (wttrText != null) {
                return ToolApiResult(
                    success = true,
                    apiId = "weather_aqi",
                    apiLabel = "Wttr.in Station Feed",
                    reply = wttrText,
                    sourceTag = "weather_api",
                    rawContextForLlm = wttrText,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        }

        return ToolApiResult(
            success = false,
            apiId = "weather_aqi",
            apiLabel = "Open-Meteo Weather + AQI",
            reply = "",
            sourceTag = "weather_api",
            latencyMs = System.currentTimeMillis() - start,
            error = "Weather API unreachable right now."
        )
    }

    fun fetchCurrencyConversion(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val parsedReq = parseCurrencyQuery(query)
        val fxResp = transport.execute("https://open.er-api.com/v6/latest/USD", "GET", jsonHeaders, null)

        var ratesMap: Map<String, Double>? = null
        var fromCache = false
        if (fxResp.statusCode in 200..299) {
            val fresh = parseExchangeRatesJson(fxResp.body)
            if (!fresh.isNullOrEmpty()) {
                ratesMap = fresh
                fxCache.saveRatesJson(gson.toJson(fresh), java.text.SimpleDateFormat("dd MMM HH:mm", Locale.US).format(java.util.Date()))
            }
        }

        if (ratesMap == null) {
            val cachedJson = fxCache.getRatesJson()
            if (!cachedJson.isNullOrBlank()) {
                try {
                    val type = object : TypeToken<Map<String, Double>>() {}.type
                    ratesMap = gson.fromJson(cachedJson, type)
                    fromCache = true
                } catch (_: Exception) {
                }
            }
        }

        if (ratesMap.isNullOrEmpty()) {
            return ToolApiResult(
                success = false,
                apiId = "currency_fx",
                apiLabel = "Open Exchange Rates API",
                reply = "",
                sourceTag = "currency_api",
                latencyMs = System.currentTimeMillis() - start,
                error = "Could not fetch live currency rates."
            )
        }

        val fromRate = ratesMap[parsedReq.fromCode]
        val toRate = ratesMap[parsedReq.toCode]
        if (fromRate == null || toRate == null || fromRate <= 0.0) {
            return ToolApiResult(
                success = false,
                apiId = "currency_fx",
                apiLabel = "Open Exchange Rates API",
                reply = "",
                sourceTag = "currency_api",
                latencyMs = System.currentTimeMillis() - start,
                error = "Unsupported currency code (${parsedReq.fromCode} -> ${parsedReq.toCode})."
            )
        }

        val converted = (parsedReq.amount / fromRate) * toRate
        val formattedOut = String.format(Locale.US, "%,.2f", converted)
        val unitRate = String.format(Locale.US, "%.4f", toRate / fromRate)
        val cacheNote = if (fromCache) " (cached ${fxCache.getUpdatedAt() ?: "offline"})" else " (Live FX)"
        val text = "**Currency Exchange$cacheNote:**\n" +
            "**${formatAmount(parsedReq.amount)} ${parsedReq.fromCode} = $formattedOut ${parsedReq.toCode}**\n" +
            "Rate: 1 ${parsedReq.fromCode} = $unitRate ${parsedReq.toCode}"

        return ToolApiResult(
            success = true,
            apiId = "currency_fx",
            apiLabel = "Open Exchange Rates API",
            reply = text,
            sourceTag = "currency_api",
            rawContextForLlm = text,
            latencyMs = System.currentTimeMillis() - start
        )
    }

    fun runNetworkSpeedTest(): ToolApiResult {
        val start = System.currentTimeMillis()
        // 1. Ping Cloudflare edge
        val tPingStart = System.nanoTime()
        val traceResp = transport.execute("https://1.1.1.1/cdn-cgi/trace", "GET", emptyMap(), null)
        val pingMs = ((System.nanoTime() - tPingStart) / 1_000_000.0).roundToInt()

        // 2. Measure 2MB Cloudflare speed download burst (fast, reliable inside chat)
        val tDlStart = System.nanoTime()
        val dlResp = transport.execute("https://speed.cloudflare.com/__down?bytes=2000000", "GET", emptyMap(), null)
        val dlNs = (System.nanoTime() - tDlStart).coerceAtLeast(1L)

        if (traceResp.statusCode !in 200..299 && dlResp.statusCode !in 200..299) {
            return ToolApiResult(
                success = false,
                apiId = "net_speed",
                apiLabel = "Cloudflare Speed API",
                reply = "",
                sourceTag = "speed_api",
                latencyMs = System.currentTimeMillis() - start,
                error = "Speed test endpoints unreachable (offline?)."
            )
        }

        val bytesReceived = dlResp.body.toByteArray(Charsets.UTF_8).size
        val seconds = dlNs / 1_000_000_000.0
        val mbps = if (bytesReceived > 0 && seconds > 0) (bytesReceived * 8.0) / (seconds * 1_000_000.0) else 0.0
        val colo = Regex("colo=([A-Z]+)").find(traceResp.body)?.groupValues?.getOrNull(1) ?: "Edge"
        val ipLine = Regex("ip=([^\r\n]+)").find(traceResp.body)?.groupValues?.getOrNull(1) ?: ""

        val quality = when {
            mbps >= 50 -> "Ultra Fast"
            mbps >= 15 -> "Fast & Smooth"
            mbps >= 5 -> "Good"
            else -> "Moderate / Slow"
        }

        val reply = buildString {
            append("**Live Internet Speed Diagnostics:**\n")
            append("• Download: **${String.format(Locale.US, "%.2f", mbps)} Mbps** ($quality)\n")
            append("• Cloudflare Ping: **${pingMs} ms** (Node: $colo)")
            if (ipLine.isNotBlank()) append("\n• Public Edge IP: `$ipLine`")
        }

        return ToolApiResult(
            success = true,
            apiId = "net_speed",
            apiLabel = "Cloudflare Speed API",
            reply = reply,
            sourceTag = "speed_api",
            rawContextForLlm = reply,
            latencyMs = System.currentTimeMillis() - start
        )
    }

    fun lookupDnsAndWebsite(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val host = extractDomainOrUrl(query) ?: return ToolApiResult(
            success = false,
            apiId = "dns_web",
            apiLabel = "Google DNS + Microlink",
            reply = "",
            sourceTag = "dns_api",
            error = "No domain found in query."
        )

        val cleanDomain = host.removePrefix("https://").removePrefix("http://").substringBefore("/").trim()
        val dnsResp = transport.execute(
            "https://dns.google/resolve?name=${URLEncoder.encode(cleanDomain, "UTF-8")}&type=A",
            "GET",
            jsonHeaders,
            null
        )
        val dnsIps = if (dnsResp.statusCode in 200..299) parseGoogleDnsIps(dnsResp.body) else emptyList()

        val microResp = transport.execute(
            "https://api.microlink.io/?url=${URLEncoder.encode("https://$cleanDomain", "UTF-8")}",
            "GET",
            jsonHeaders,
            null
        )
        val siteMeta = if (microResp.statusCode in 200..299) parseMicrolinkMeta(microResp.body) else null

        if (dnsIps.isEmpty() && siteMeta == null) {
            return ToolApiResult(
                success = false,
                apiId = "dns_web",
                apiLabel = "Google DNS + Microlink",
                reply = "",
                sourceTag = "dns_api",
                latencyMs = System.currentTimeMillis() - start,
                error = "Could not resolve domain '$cleanDomain'."
            )
        }

        val reply = buildString {
            append("**Domain & Website Analysis (`$cleanDomain`):**\n")
            if (dnsIps.isNotEmpty()) {
                append("• DNS A Records: `${dnsIps.joinToString(", ")}`\n")
            }
            if (siteMeta != null) {
                if (siteMeta.title.isNotBlank()) append("• Title: **${siteMeta.title}**\n")
                if (siteMeta.description.isNotBlank()) append("• Summary: ${siteMeta.description.take(220)}")
            }
        }.trim()

        return ToolApiResult(
            success = true,
            apiId = "dns_web",
            apiLabel = "Google DNS + Microlink",
            reply = reply,
            sourceTag = "dns_api",
            rawContextForLlm = reply,
            latencyMs = System.currentTimeMillis() - start
        )
    }

    fun lookupBarcodeOrIsbn(code: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val cleanCode = code.replace(Regex("[^0-9Xx]"), "").uppercase(Locale.US)
        if (cleanCode.length !in 8..14) {
            return ToolApiResult(false, "barcode_book", "Product/ISBN API", "", "product_api", error = "Invalid barcode/ISBN.")
        }

        // Bookland ISBN-13 / ISBN-10 -> OpenLibrary API
        if (cleanCode.length == 10 || cleanCode.startsWith("978") || cleanCode.startsWith("979")) {
            val isbnKey = "ISBN:$cleanCode"
            val libResp = transport.execute(
                "https://openlibrary.org/api/books?bibkeys=${URLEncoder.encode(isbnKey, "UTF-8")}&format=json&jscmd=data",
                "GET",
                jsonHeaders,
                null
            )
            if (libResp.statusCode in 200..299) {
                val book = parseOpenLibraryBook(libResp.body, isbnKey)
                if (book != null) {
                    return ToolApiResult(
                        success = true,
                        apiId = "barcode_book",
                        apiLabel = "OpenLibrary Books API",
                        reply = book,
                        sourceTag = "product_api",
                        rawContextForLlm = book,
                        latencyMs = System.currentTimeMillis() - start
                    )
                }
            }
        }

        // OpenFoodFacts / OpenBeautyFacts / OpenProductsFacts (from Tooler qr_api_service.dart)
        val hosts = listOf(
            "world.openfoodfacts.org" to "OpenFoodFacts v2",
            "world.openbeautyfacts.org" to "OpenBeautyFacts v2",
            "world.openproductsfacts.org" to "OpenProductsFacts v2"
        )
        for ((host, label) in hosts) {
            val resp = transport.execute(
                "https://$host/api/v2/product/${URLEncoder.encode(cleanCode, "UTF-8")}.json",
                "GET",
                mapOf("User-Agent" to "VANIE-AI/2.0", "Accept" to "application/json"),
                null
            )
            if (resp.statusCode in 200..299) {
                val parsed = parseOpenFoodProduct(resp.body, cleanCode, label)
                if (parsed != null) {
                    return ToolApiResult(
                        success = true,
                        apiId = "barcode_book",
                        apiLabel = label,
                        reply = parsed,
                        sourceTag = "product_api",
                        rawContextForLlm = parsed,
                        latencyMs = System.currentTimeMillis() - start
                    )
                }
            }
        }

        // UPCitemdb trial API fallback
        val upcResp = transport.execute(
            "https://api.upcitemdb.com/prod/trial/lookup?upc=${URLEncoder.encode(cleanCode, "UTF-8")}",
            "GET",
            jsonHeaders,
            null
        )
        if (upcResp.statusCode in 200..299) {
            val parsed = parseUpcItemDbProduct(upcResp.body, cleanCode)
            if (parsed != null) {
                return ToolApiResult(
                    success = true,
                    apiId = "barcode_book",
                    apiLabel = "UPCitemdb API",
                    reply = parsed,
                    sourceTag = "product_api",
                    rawContextForLlm = parsed,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        }

        return ToolApiResult(
            success = false,
            apiId = "barcode_book",
            apiLabel = "Product/ISBN API",
            reply = "",
            sourceTag = "product_api",
            latencyMs = System.currentTimeMillis() - start,
            error = "No product/book record found for code $cleanCode."
        )
    }

    fun searchFoodNutrition(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val item = query.lowercase(Locale.US)
            .replace(Regex("\\b(calories|calorie|nutrition|nutritional|protein|carbs|sugar|fat|facts|info|in|of|for|how many|kitni|me|mein)\\b"), " ")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (item.length < 2) {
            return ToolApiResult(false, "food_nutrition", "OpenFoodFacts Search", "", "product_api", error = "No food item detected.")
        }
        val url = "https://world.openfoodfacts.org/cgi/search.pl?search_terms=${URLEncoder.encode(item, "UTF-8")}" +
            "&search_simple=1&action=process&json=1&page_size=3"
        val resp = transport.execute(
            url,
            "GET",
            mapOf("User-Agent" to "VANIE-AI/3.4", "Accept" to "application/json"),
            null
        )
        if (resp.statusCode in 200..299) {
            val parsed = parseOpenFoodSearch(resp.body, item)
            if (!parsed.isNullOrBlank()) {
                return ToolApiResult(
                    success = true,
                    apiId = "food_nutrition",
                    apiLabel = "OpenFoodFacts Nutrition API",
                    reply = parsed,
                    sourceTag = "product_api",
                    rawContextForLlm = parsed,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        }
        return ToolApiResult(
            success = false,
            apiId = "food_nutrition",
            apiLabel = "OpenFoodFacts Nutrition API",
            reply = "",
            sourceTag = "product_api",
            latencyMs = System.currentTimeMillis() - start,
            error = "No nutrition facts found for '$item'."
        )
    }

    fun lookupDictionaryDefinition(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val word = extractDictionaryWord(query)
        if (word.isBlank()) {
            return ToolApiResult(false, "dictionary", "Dictionary API", "", "dict_api", error = "No target word.")
        }

        val resp = transport.execute(
            "https://api.dictionaryapi.dev/api/v2/entries/en/${URLEncoder.encode(word, "UTF-8")}",
            "GET",
            jsonHeaders,
            null
        )
        if (resp.statusCode in 200..299) {
            val parsed = parseDictionaryEntry(resp.body)
            if (parsed != null) {
                return ToolApiResult(
                    success = true,
                    apiId = "dictionary",
                    apiLabel = "Free Dictionary API",
                    reply = parsed,
                    sourceTag = "dict_api",
                    rawContextForLlm = parsed,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        }

        return ToolApiResult(
            success = false,
            apiId = "dictionary",
            apiLabel = "Free Dictionary API",
            reply = "",
            sourceTag = "dict_api",
            latencyMs = System.currentTimeMillis() - start,
            error = "No dictionary entry found for '$word'."
        )
    }

    fun searchRadioStations(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val tag = query.lowercase()
            .replace(Regex("\\b(play|radio|fm|station|music|tune|sunao|chalao|live|search|channel)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "lofi" }

        val url = "https://de1.api.radio-browser.info/json/stations/byname/${URLEncoder.encode(tag, "UTF-8")}?limit=5&hidebroken=true"
        val resp = transport.execute(url, "GET", jsonHeaders, null)
        if (resp.statusCode in 200..299) {
            val parsed = parseRadioStations(resp.body, tag)
            if (parsed != null) {
                return ToolApiResult(
                    success = true,
                    apiId = "radio_stations",
                    apiLabel = "Radio-Browser API",
                    reply = parsed,
                    sourceTag = "radio_api",
                    rawContextForLlm = parsed,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        }

        val curated = """
            **Curated Live FM / Internet Radio Stations:**
            • **BBC World Service** — News & Global Talk
            • **SomaFM Groove Salad** — Ambient / Chill Beats
            • **Nightride FM** — Synthwave / Focus
            • **Radio Paradise** — Eclectic Rock & Indie
        """.trimIndent()
        return ToolApiResult(
            success = true,
            apiId = "radio_stations",
            apiLabel = "Tooler Radio Directory",
            reply = curated,
            sourceTag = "radio_api",
            rawContextForLlm = curated,
            latencyMs = System.currentTimeMillis() - start
        )
    }

    fun searchSmartKnowledge(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val analysis = VanieQueryUnderstanding.analyze(query)

        if (!analysis.isSearchableKnowledgeQuery && !analysis.isInformationalQuestion) {
            return ToolApiResult(
                success = false,
                apiId = "wiki_specs",
                apiLabel = "Knowledge Graph + Wikipedia",
                reply = "",
                sourceTag = "web_api",
                latencyMs = System.currentTimeMillis() - start,
                error = "Query is conversational or lacks a clear search topic."
            )
        }

        // 1. Structured factual lookup via Wikidata for role/officeholder, founder, or capital questions
        if (analysis.knowledgeIntent in setOf(
                KnowledgeIntent.WHO_OFFICEHOLDER,
                KnowledgeIntent.WHO_FOUNDER,
                KnowledgeIntent.CAPITAL_OF
            )
        ) {
            val wikidataAns = resolveFactViaWikidata(
                searchTopic = analysis.searchTopic.ifBlank { query },
                targetEntity = analysis.targetEntity,
                intent = analysis.knowledgeIntent
            )
            if (wikidataAns != null) {
                return ToolApiResult(
                    success = true,
                    apiId = "wikidata_fact",
                    apiLabel = "Wikidata + Wikipedia",
                    reply = wikidataAns,
                    sourceTag = "web_api",
                    rawContextForLlm = wikidataAns,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        }

        // 2. Multi-candidate relevance-scored Wikipedia search (rejecting disambiguations and off-topic hits)
        return searchWikipediaTopic(analysis.searchTopic.ifBlank { query })
    }

    private fun resolveFactViaWikidata(
        searchTopic: String,
        targetEntity: String,
        intent: KnowledgeIntent
    ): String? {
        val primaryTarget = when (intent) {
            KnowledgeIntent.CAPITAL_OF, KnowledgeIntent.WHO_FOUNDER -> targetEntity.ifBlank { searchTopic }
            KnowledgeIntent.WHO_OFFICEHOLDER -> searchTopic
            else -> searchTopic
        }.trim()
        if (primaryTarget.isBlank()) return null

        val lookupTargets = buildList {
            add(primaryTarget)
            if (intent == KnowledgeIntent.WHO_OFFICEHOLDER &&
                targetEntity.isNotBlank() &&
                !targetEntity.equals(primaryTarget, ignoreCase = true)
            ) {
                add(targetEntity.trim())
            }
        }

        val topicLower = searchTopic.lowercase(Locale.US)
        val propertyPriority = when (intent) {
            KnowledgeIntent.WHO_OFFICEHOLDER -> when {
                topicLower.contains("ceo") || topicLower.contains("chief executive") -> listOf("P169", "P1308", "P6", "P35", "P1037")
                topicLower.contains("president") -> listOf("P1308", "P35", "P6", "P169", "P1037")
                else -> listOf("P1308", "P169", "P6", "P35", "P1037")
            }
            KnowledgeIntent.WHO_FOUNDER -> listOf("P112", "P170", "P50", "P61")
            KnowledgeIntent.CAPITAL_OF -> listOf("P36")
            else -> emptyList()
        }

        for (lookupTarget in lookupTargets) {
            val searchUrl = "https://www.wikidata.org/w/api.php?action=wbsearchentities" +
                "&search=${URLEncoder.encode(lookupTarget, "UTF-8")}&language=en&format=json&limit=3"
            val searchResp = transport.execute(searchUrl, "GET", jsonHeaders, null)
            if (searchResp.statusCode !in 200..299) continue

            val candidateIds = parseWikidataSearchIds(searchResp.body)
            if (candidateIds.isEmpty()) continue

            for (qid in candidateIds) {
                val entityUrl = "https://www.wikidata.org/w/api.php?action=wbgetentities" +
                    "&ids=${URLEncoder.encode(qid, "UTF-8")}&props=claims|labels|descriptions&languages=en&format=json"
                val entityResp = transport.execute(entityUrl, "GET", jsonHeaders, null)
                if (entityResp.statusCode !in 200..299) continue

                val targetQids = extractWikidataClaimEntityIds(entityResp.body, qid, propertyPriority)
                if (targetQids.isEmpty()) continue

                val answerQid = targetQids.first()
                val labelUrl = "https://www.wikidata.org/w/api.php?action=wbgetentities" +
                    "&ids=${URLEncoder.encode(answerQid, "UTF-8")}&props=labels|descriptions&languages=en&format=json"
                val labelResp = transport.execute(labelUrl, "GET", jsonHeaders, null)
                if (labelResp.statusCode !in 200..299) continue

                val resolved = parseWikidataEntityLabelAndDesc(labelResp.body, answerQid) ?: continue
                val (answerName, answerDesc) = resolved

                // Optionally enrich with a brief Wikipedia sentence on the resolved entity
                val slug = URLEncoder.encode(answerName.replace(" ", "_"), "UTF-8").replace("+", "%20")
                val sumResp = transport.execute(
                    "https://en.wikipedia.org/api/rest_v1/page/summary/$slug",
                    "GET",
                    jsonHeaders,
                    null
                )
                val extraSummary = if (sumResp.statusCode in 200..299) {
                    VanieOnlineApiClient.parseWikipediaSummary(sumResp.body)
                } else null

                return buildString {
                    when (intent) {
                        KnowledgeIntent.WHO_OFFICEHOLDER -> append("**$answerName** is the current $searchTopic.")
                        KnowledgeIntent.CAPITAL_OF -> append("The capital of $lookupTarget is **$answerName**.")
                        KnowledgeIntent.WHO_FOUNDER -> append("**$answerName** is associated with creating/founding $lookupTarget.")
                        else -> append("**$answerName**")
                    }
                    if (!extraSummary.isNullOrBlank()) {
                        val trimmedExtra = VanieOnlineApiClient.trimAtSentenceBoundary(extraSummary, 360)
                        append("\n$trimmedExtra")
                    } else if (answerDesc.isNotBlank()) {
                        append("\n${answerDesc.replaceFirstChar { it.uppercase() }}.")
                    }
                }.trim()
            }
        }
        return null
    }

    fun searchWikipediaTopic(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val topic = VanieOnlineApiClient.cleanTopicForWiki(query).ifBlank { query.trim() }
        if (topic.length < 2) {
            return ToolApiResult(
                success = false,
                apiId = "wiki_specs",
                apiLabel = "Wikipedia API",
                reply = "",
                sourceTag = "web_api",
                latencyMs = System.currentTimeMillis() - start,
                error = "Topic too short for reliable search."
            )
        }

        val searchUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search" +
            "&srsearch=${URLEncoder.encode(topic, "UTF-8")}&utf8=&format=json&srlimit=5"
        val searchResp = transport.execute(searchUrl, "GET", jsonHeaders, null)

        val candidates = if (searchResp.statusCode in 200..299) {
            parseWikiSearchRankedTitles(searchResp.body, topic)
        } else {
            listOf(topic)
        }

        for (resolvedTitle in candidates) {
            val slug = URLEncoder.encode(resolvedTitle.replace(" ", "_"), "UTF-8").replace("+", "%20")
            val sumResp = transport.execute(
                "https://en.wikipedia.org/api/rest_v1/page/summary/$slug",
                "GET",
                jsonHeaders,
                null
            )
            if (sumResp.statusCode in 200..299) {
                val summary = VanieOnlineApiClient.parseWikipediaSummary(sumResp.body)
                if (!summary.isNullOrBlank()) {
                    val reply = "**$resolvedTitle**\n$summary"
                    return ToolApiResult(
                        success = true,
                        apiId = "wiki_specs",
                        apiLabel = "Wikipedia Knowledge API",
                        reply = reply,
                        sourceTag = "web_api",
                        rawContextForLlm = reply,
                        latencyMs = System.currentTimeMillis() - start
                    )
                }
            }
        }

        return ToolApiResult(
            success = false,
            apiId = "wiki_specs",
            apiLabel = "Wikipedia API",
            reply = "",
            sourceTag = "web_api",
            latencyMs = System.currentTimeMillis() - start,
            error = "No relevant Wikipedia summary found for '$topic'."
        )
    }

    fun fetchTechHeadlines(query: String = ""): ToolApiResult {
        val start = System.currentTimeMillis()
        val cleanTopic = query.lowercase(Locale.US)
            .replace(Regex("\\b(trending|latest|today|todays|today's|tech|technology|news|headlines|summarize|summary|from|top|batao|khabar)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val url = if (cleanTopic.length >= 3) {
            "https://hn.algolia.com/api/v1/search?query=${URLEncoder.encode(cleanTopic, "UTF-8")}&tags=story&hitsPerPage=5"
        } else {
            "https://hn.algolia.com/api/v1/search?tags=front_page&hitsPerPage=5"
        }
        val resp = transport.execute(url, "GET", jsonHeaders, null)
        if (resp.statusCode in 200..299) {
            val formatted = parseHackerNewsHeadlines(resp.body)
            if (!formatted.isNullOrBlank()) {
                return ToolApiResult(
                    success = true,
                    apiId = "tech_news",
                    apiLabel = "HackerNews Live Feed",
                    reply = formatted,
                    sourceTag = "news_api",
                    rawContextForLlm = formatted,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        }
        return ToolApiResult(
            success = false,
            apiId = "tech_news",
            apiLabel = "HackerNews Live Feed",
            reply = "",
            sourceTag = "news_api",
            latencyMs = System.currentTimeMillis() - start,
            error = "Could not fetch live tech headlines."
        )
    }

    companion object {
        private val gson = Gson()
        private val jsonHeaders = mapOf(
            "Accept" to "application/json",
            "User-Agent" to "VANIE-AI/2.0 (Tooler-Integration)"
        )

        data class IpWhoParsed(
            val ip: String,
            val city: String?,
            val region: String?,
            val country: String?,
            val isp: String?,
            val timezone: String?,
            val lat: Double?,
            val lon: Double?,
            val summaryText: String
        )

        fun parseIpWhoResponse(jsonStr: String): IpWhoParsed? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                if (obj.has("success") && !obj.get("success").asBoolean) return null
                val ip = obj.get("ip")?.asString ?: return null
                val city = obj.get("city")?.takeIf { !it.isJsonNull }?.asString
                val region = obj.get("region")?.takeIf { !it.isJsonNull }?.asString
                val country = obj.get("country")?.takeIf { !it.isJsonNull }?.asString
                val isp = obj.getAsJsonObject("connection")?.get("isp")?.takeIf { !it.isJsonNull }?.asString
                val tz = obj.getAsJsonObject("timezone")?.get("id")?.takeIf { !it.isJsonNull }?.asString
                val lat = obj.get("latitude")?.takeIf { !it.isJsonNull }?.asDouble
                val lon = obj.get("longitude")?.takeIf { !it.isJsonNull }?.asDouble
                val loc = listOfNotNull(city, region, country).filter { it.isNotBlank() }.joinToString(", ")
                val text = buildString {
                    append("**Public IP & Geo Telemetry:**\n")
                    append("• IP Address: `$ip`\n")
                    if (loc.isNotBlank()) append("• Location: **$loc**\n")
                    if (!isp.isNullOrBlank()) append("• ISP: $isp\n")
                    if (!tz.isNullOrBlank()) append("• Timezone: $tz")
                }.trim()
                IpWhoParsed(ip, city, region, country, isp, tz, lat, lon, text)
            } catch (_: Exception) {
                null
            }
        }

        fun parseFreeIpApiResponse(jsonStr: String): String? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val ip = obj.get("ipAddress")?.asString ?: return null
                val city = obj.get("cityName")?.asString ?: ""
                val country = obj.get("countryName")?.asString ?: ""
                "Public IP: `$ip` | Location: $city, $country"
            } catch (_: Exception) {
                null
            }
        }

        fun extractCityFromWeatherOrAqi(query: String): String {
            return query.lowercase(Locale.US)
                .replace(Regex("\\b(what|is|the|how|mausam|weather|forecast|temperature|temp|climate|aqi|air|quality|pollution|pm25|pm2\\.5|pm10|today|aaj|ka|ki|ke|mein|me|in|at|for|of|batao|bata|tell|kaisa|hai|check|live|right|now)\\b"), " ")
                .replace(Regex("[^a-zA-Z\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun parseRichOpenMeteoWeather(jsonStr: String): String? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val curr = obj.getAsJsonObject("current") ?: return null
                val temp = curr.get("temperature_2m")?.asDouble ?: return null
                val feels = curr.get("apparent_temperature")?.asDouble ?: temp
                val hum = curr.get("relative_humidity_2m")?.asInt ?: 0
                val wind = curr.get("wind_speed_10m")?.asDouble ?: 0.0
                val wmo = curr.get("weather_code")?.asInt ?: 0
                val pressure = curr.get("surface_pressure")?.asDouble
                val daily = obj.getAsJsonObject("daily")
                val uvMax = daily?.getAsJsonArray("uv_index_max")?.firstOrNull()?.asDouble
                val rainProb = daily?.getAsJsonArray("precipitation_probability_max")?.firstOrNull()?.asInt

                buildString {
                    append("${VanieOnlineApiClient.describeWmoCode(wmo)}, **${temp.roundToInt()}°C** ")
                    append("(feels like ${feels.roundToInt()}°C), Humidity **$hum%**, Wind **${wind.roundToInt()} km/h**")
                    if (pressure != null) append(", Pressure ${pressure.roundToInt()} hPa")
                    if (uvMax != null) append(", UV Max ${String.format(Locale.US, "%.1f", uvMax)}")
                    if (rainProb != null) append(", Rain Prob $rainProb%")
                }
            } catch (_: Exception) {
                null
            }
        }

        fun parseOpenMeteoAqi(jsonStr: String): String? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val curr = obj.getAsJsonObject("current") ?: return null
                val usAqi = curr.get("us_aqi")?.takeIf { !it.isJsonNull }?.asInt ?: return null
                val pm25 = curr.get("pm2_5")?.takeIf { !it.isJsonNull }?.asDouble
                val pm10 = curr.get("pm10")?.takeIf { !it.isJsonNull }?.asDouble
                val status = when {
                    usAqi <= 50 -> "Good"
                    usAqi <= 100 -> "Moderate"
                    usAqi <= 150 -> "Unhealthy - Sensitive"
                    usAqi <= 200 -> "Unhealthy"
                    else -> "Hazardous"
                }
                buildString {
                    append("US AQI **$usAqi** ($status)")
                    if (pm25 != null) append(" • PM2.5: ${String.format(Locale.US, "%.1f", pm25)}")
                    if (pm10 != null) append(" • PM10: ${String.format(Locale.US, "%.1f", pm10)}")
                }
            } catch (_: Exception) {
                null
            }
        }

        fun parseWttrFallback(jsonStr: String, label: String): String? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val curr = obj.getAsJsonArray("current_condition")?.firstOrNull()?.asJsonObject ?: return null
                val temp = curr.get("temp_C")?.asString ?: return null
                val hum = curr.get("humidity")?.asString ?: "?"
                val desc = curr.getAsJsonArray("weatherDesc")?.firstOrNull()?.asJsonObject?.get("value")?.asString ?: "Clear"
                "Weather ($label): $desc, ${temp}°C, Humidity ${hum}%"
            } catch (_: Exception) {
                null
            }
        }

        data class CurrencyRequest(val amount: Double, val fromCode: String, val toCode: String)

        private val currencyAliases = mapOf(
            "dollar" to "USD", "dollars" to "USD", "usd" to "USD", "us" to "USD",
            "rupee" to "INR", "rupees" to "INR", "rupay" to "INR", "inr" to "INR", "rs" to "INR",
            "euro" to "EUR", "euros" to "EUR", "eur" to "EUR",
            "pound" to "GBP", "pounds" to "GBP", "gbp" to "GBP",
            "yen" to "JPY", "jpy" to "JPY",
            "dirham" to "AED", "aed" to "AED",
            "riyal" to "SAR", "sar" to "SAR",
            "cad" to "CAD", "aud" to "AUD", "sgd" to "SGD", "cny" to "CNY", "yuan" to "CNY",
            "chf" to "CHF", "krw" to "KRW", "rub" to "RUB", "btc" to "BTC"
        )

        fun parseCurrencyQuery(query: String): CurrencyRequest {
            val amountMatch = Regex("(\\d+(?:\\.\\d+)?)").find(query)
            val amount = amountMatch?.value?.toDoubleOrNull() ?: 1.0

            val tokens = query.lowercase(Locale.US).split(Regex("[^a-z]+")).filter { it.isNotBlank() }
            val detected = mutableListOf<String>()
            for (t in tokens) {
                val code = currencyAliases[t] ?: t.uppercase(Locale.US).takeIf { it.length == 3 && it in setOf("USD", "INR", "EUR", "GBP", "JPY", "AUD", "CAD", "AED", "SGD", "CNY", "CHF", "SAR") }
                if (code != null && !detected.contains(code)) {
                    detected.add(code)
                }
            }

            val fromCode = detected.getOrNull(0) ?: "USD"
            val toCode = detected.getOrNull(1) ?: if (fromCode == "INR") "USD" else "INR"
            return CurrencyRequest(amount, fromCode, toCode)
        }

        fun parseExchangeRatesJson(jsonStr: String): Map<String, Double>? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val ratesObj = obj.getAsJsonObject("rates") ?: return null
                val map = mutableMapOf<String, Double>()
                ratesObj.entrySet().forEach { (k, v) ->
                    if (v.isJsonPrimitive && v.asJsonPrimitive.isNumber) {
                        map[k.uppercase(Locale.US)] = v.asDouble
                    }
                }
                map
            } catch (_: Exception) {
                null
            }
        }

        private fun formatAmount(v: Double): String {
            return if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.2f", v)
        }

        fun extractDomainOrUrl(query: String): String? {
            val match = Regex("(?i)(?:https?://)?([a-z0-9-]+(?:\\.[a-z0-9-]+)+)").find(query)
            return match?.groupValues?.getOrNull(1)
        }

        fun parseGoogleDnsIps(jsonStr: String): List<String> {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val answers = obj.getAsJsonArray("Answer") ?: return emptyList()
                answers.mapNotNull { el ->
                    el.asJsonObject.get("data")?.takeIf { !it.isJsonNull }?.asString
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        data class SiteMeta(val title: String, val description: String)

        fun parseMicrolinkMeta(jsonStr: String): SiteMeta? {
            return try {
                val data = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonObject("data") ?: return null
                val title = data.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
                val desc = data.get("description")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
                if (title.isBlank() && desc.isBlank()) return null
                SiteMeta(title, desc)
            } catch (_: Exception) {
                null
            }
        }

        fun parseOpenLibraryBook(jsonStr: String, key: String): String? {
            return try {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                val book = root.getAsJsonObject(key) ?: return null
                val title = book.get("title")?.asString ?: return null
                val authors = book.getAsJsonArray("authors")
                    ?.mapNotNull { it.asJsonObject.get("name")?.asString }
                    ?.joinToString(", ") ?: ""
                val pages = book.get("number_of_pages")?.takeIf { !it.isJsonNull }?.asInt
                buildString {
                    append("**Book Found ($key):**\n**$title**")
                    if (authors.isNotBlank()) append(" by $authors")
                    if (pages != null) append(" ($pages pages)")
                }
            } catch (_: Exception) {
                null
            }
        }

        fun parseOpenFoodProduct(jsonStr: String, barcode: String, sourceLabel: String): String? {
            return try {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                if (root.get("status")?.asInt != 1) return null
                val prod = root.getAsJsonObject("product") ?: return null
                val name = prod.get("product_name")?.takeIf { !it.isJsonNull }?.asString
                    ?: prod.get("generic_name")?.takeIf { !it.isJsonNull }?.asString
                    ?: return null
                val brand = prod.get("brands")?.takeIf { !it.isJsonNull }?.asString ?: ""
                val qty = prod.get("quantity")?.takeIf { !it.isJsonNull }?.asString ?: ""
                val grade = prod.get("nutriscore_grade")?.takeIf { !it.isJsonNull }?.asString?.uppercase(Locale.US) ?: ""
                buildString {
                    append("**Product ($barcode via $sourceLabel):**\n")
                    append("**${if (brand.isNotBlank()) "$brand — " else ""}$name**")
                    if (qty.isNotBlank()) append(" ($qty)")
                    if (grade.isNotBlank()) append("\nNutri-Score: **$grade**")
                }
            } catch (_: Exception) {
                null
            }
        }

        fun parseOpenFoodSearch(jsonStr: String, query: String): String? {
            return try {
                val products = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonArray("products") ?: return null
                val lines = mutableListOf<String>()
                for (el in products) {
                    val prod = el.asJsonObject
                    val name = prod.get("product_name")?.takeIf { !it.isJsonNull }?.asString?.trim()
                        ?: prod.get("generic_name")?.takeIf { !it.isJsonNull }?.asString?.trim()
                        ?: continue
                    if (name.isBlank()) continue
                    val brand = prod.get("brands")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val nutriments = prod.getAsJsonObject("nutriments")
                    val kcal = nutriments?.get("energy-kcal_100g")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asDouble
                    val protein = nutriments?.get("proteins_100g")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asDouble
                    val carbs = nutriments?.get("carbohydrates_100g")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asDouble
                    val title = if (brand.isNotBlank()) "$brand — $name" else name
                    val macros = listOfNotNull(
                        kcal?.let { "${it.roundToInt()} kcal" },
                        protein?.let { "${String.format(Locale.US, "%.1f", it)}g protein" },
                        carbs?.let { "${String.format(Locale.US, "%.1f", it)}g carbs" }
                    ).joinToString(" • ")
                    lines.add("• **$title**${if (macros.isNotBlank()) " ($macros per 100g)" else ""}")
                    if (lines.size >= 3) break
                }
                if (lines.isEmpty()) null else "**Nutrition Info ($query):**\n${lines.joinToString("\n")}"
            } catch (_: Exception) {
                null
            }
        }

        fun parseUpcItemDbProduct(jsonStr: String, barcode: String): String? {
            return try {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                val item = root.getAsJsonArray("items")?.firstOrNull()?.asJsonObject ?: return null
                val title = item.get("title")?.takeIf { !it.isJsonNull }?.asString ?: return null
                val brand = item.get("brand")?.takeIf { !it.isJsonNull }?.asString ?: ""
                "**Product ($barcode):** **${if (brand.isNotBlank()) "$brand — " else ""}$title**"
            } catch (_: Exception) {
                null
            }
        }

        fun extractDictionaryWord(query: String): String {
            val cleaned = query.lowercase(Locale.US)
                .replace(Regex("\\b(define|meaning|definition|of|what|does|mean|means|dictionary|ka|matlab|kya|hota|hai|word|english)\\b"), " ")
                .replace(Regex("[^a-zA-Z\\s-]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return cleaned.split(" ").firstOrNull().orEmpty()
        }

        fun parseDictionaryEntry(jsonStr: String): String? {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonArray
                val first = arr.firstOrNull()?.asJsonObject ?: return null
                val word = first.get("word")?.asString ?: return null
                val phonetic = first.get("phonetic")?.takeIf { !it.isJsonNull }?.asString ?: ""
                val meanings = first.getAsJsonArray("meanings") ?: return null
                if (meanings.size() == 0) return null

                val meaningLines = mutableListOf<String>()
                val collectedSyns = mutableListOf<String>()
                for (mEl in meanings) {
                    val mObj = mEl.asJsonObject
                    val pos = mObj.get("partOfSpeech")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                    val defObj = mObj.getAsJsonArray("definitions")?.firstOrNull()?.asJsonObject ?: continue
                    val def = defObj.get("definition")?.takeIf { !it.isJsonNull }?.asString ?: continue
                    val example = defObj.get("example")?.takeIf { !it.isJsonNull }?.asString
                    mObj.getAsJsonArray("synonyms")?.forEach { s ->
                        s.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotBlank() }?.let { collectedSyns.add(it) }
                    }
                    meaningLines.add(buildString {
                        if (pos.isNotBlank()) append("*($pos)* ")
                        append(def)
                        if (!example.isNullOrBlank()) append("\n  Example: *\"$example\"*")
                    })
                    if (meaningLines.size >= 2) break
                }
                if (meaningLines.isEmpty()) return null

                buildString {
                    append("**$word**")
                    if (phonetic.isNotBlank()) append(" `$phonetic`")
                    append(":\n")
                    append(meaningLines.joinToString("\n"))
                    val syns = collectedSyns.distinct().take(5)
                    if (syns.isNotEmpty()) {
                        append("\nSynonyms: ${syns.joinToString(", ")}")
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

        fun parseRadioStations(jsonStr: String, tag: String): String? {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonArray
                if (arr.size() == 0) return null
                val lines = mutableListOf<String>()
                for (el in arr) {
                    val obj = el.asJsonObject
                    val name = obj.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: continue
                    val country = obj.get("country")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
                    val url = obj.get("url_resolved")?.takeIf { !it.isJsonNull }?.asString?.trim()
                        ?: obj.get("url")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
                    if (name.isNotBlank()) {
                        lines.add("• **$name**${if (country.isNotBlank()) " ($country)" else ""}${if (url.isNotBlank()) "\n  Stream: $url" else ""}")
                    }
                    if (lines.size >= 4) break
                }
                if (lines.isEmpty()) null else "**Live Radio Stations for '$tag':**\n${lines.joinToString("\n")}"
            } catch (_: Exception) {
                null
            }
        }

        fun parseWikiSearchTopTitle(jsonStr: String): String? {
            return try {
                JsonParser.parseString(jsonStr).asJsonObject
                    .getAsJsonObject("query")
                    ?.getAsJsonArray("search")
                    ?.firstOrNull()
                    ?.asJsonObject
                    ?.get("title")
                    ?.asString
            } catch (_: Exception) {
                null
            }
        }

        fun parseWikiSearchRankedTitles(jsonStr: String, queryTopic: String): List<String> {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonObject
                    .getAsJsonObject("query")
                    ?.getAsJsonArray("search")
                    ?: return emptyList()

                val queryTokens = queryTopic.lowercase(Locale.US)
                    .split(Regex("[^a-z0-9]+"))
                    .filter { it.length >= 2 && it !in setOf("the", "of", "in", "on", "for", "and", "is", "are") }
                    .toSet()

                val scored = mutableListOf<Pair<String, Double>>()
                for (el in arr) {
                    val obj = el.asJsonObject
                    val title = obj.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: continue
                    val snippet = obj.get("snippet")?.takeIf { !it.isJsonNull }?.asString
                        ?.replace(Regex("<[^>]+>"), " ")
                        ?.trim()
                        ?: ""

                    val titleLower = title.lowercase(Locale.US)
                    val combinedLower = "$titleLower ${snippet.lowercase(Locale.US)}"

                    if (titleLower.contains("(disambiguation)")) continue

                    val titleMatches = queryTokens.count { tok ->
                        Regex("\\b${Regex.escape(tok)}\\b").containsMatchIn(titleLower)
                    }
                    val totalMatches = queryTokens.count { tok ->
                        Regex("\\b${Regex.escape(tok)}\\b").containsMatchIn(combinedLower)
                    }

                    // Require meaningful token overlap when query has tokens so unrelated articles (e.g. "Remy Hii" for "hii") are rejected
                    if (queryTokens.isNotEmpty()) {
                        val minRequired = if (queryTokens.size == 1) 1 else 1
                        if (totalMatches < minRequired) continue
                        if (queryTokens.size == 1 && queryTokens.first().length <= 3 && titleMatches == 0) continue
                    }

                    var score = (titleMatches * 3.0) + (totalMatches * 1.2)
                    if (titleLower == queryTopic.lowercase(Locale.US)) score += 6.0
                    if (titleLower.startsWith("list of ")) score -= 2.5
                    if (titleLower.startsWith("history of ")) score -= 1.0
                    scored.add(title to score)
                }

                scored.sortedByDescending { it.second }.map { it.first }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseWikidataSearchIds(jsonStr: String): List<String> {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonObject
                    .getAsJsonArray("search") ?: return emptyList()
                arr.mapNotNull { el ->
                    el.asJsonObject.get("id")?.takeIf { !it.isJsonNull }?.asString
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun extractWikidataClaimEntityIds(
            jsonStr: String,
            entityId: String,
            propertyIds: List<String>
        ): List<String> {
            return try {
                val claims = JsonParser.parseString(jsonStr).asJsonObject
                    .getAsJsonObject("entities")
                    ?.getAsJsonObject(entityId)
                    ?.getAsJsonObject("claims")
                    ?: return emptyList()

                for (prop in propertyIds) {
                    val arr = claims.getAsJsonArray(prop) ?: continue
                    val activeCandidates = mutableListOf<Pair<String, Int>>()
                    for (el in arr) {
                        val claimObj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                        val rank = claimObj.get("rank")?.takeIf { !it.isJsonNull }?.asString ?: "normal"
                        if (rank == "deprecated") continue

                        val qualifiers = claimObj.getAsJsonObject("qualifiers")
                        val hasEndTime = qualifiers?.has("P582") == true
                        val targetId = claimObj.getAsJsonObject("mainsnak")
                            ?.getAsJsonObject("datavalue")
                            ?.getAsJsonObject("value")
                            ?.get("id")
                            ?.takeIf { !it.isJsonNull }
                            ?.asString
                            ?: continue

                        val priority = when {
                            rank == "preferred" && !hasEndTime -> 4
                            !hasEndTime -> 3
                            rank == "preferred" -> 2
                            else -> 1
                        }
                        activeCandidates.add(targetId to priority)
                    }
                    if (activeCandidates.isNotEmpty()) {
                        // Prefer active/preferred claims; when tied, take the most recently added claim
                        val maxPri = activeCandidates.maxOf { it.second }
                        return listOf(activeCandidates.last { it.second == maxPri }.first)
                    }
                }
                emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseWikidataEntityLabelAndDesc(jsonStr: String, entityId: String): Pair<String, String>? {
            return try {
                val entity = JsonParser.parseString(jsonStr).asJsonObject
                    .getAsJsonObject("entities")
                    ?.getAsJsonObject(entityId)
                    ?: return null
                val label = entity.getAsJsonObject("labels")
                    ?.getAsJsonObject("en")
                    ?.get("value")
                    ?.takeIf { !it.isJsonNull }
                    ?.asString
                    ?.trim()
                    ?: return null
                val desc = entity.getAsJsonObject("descriptions")
                    ?.getAsJsonObject("en")
                    ?.get("value")
                    ?.takeIf { !it.isJsonNull }
                    ?.asString
                    ?.trim()
                    ?: ""
                label to desc
            } catch (_: Exception) {
                null
            }
        }

        fun parseHackerNewsHeadlines(jsonStr: String): String? {
            return try {
                val hits = JsonParser.parseString(jsonStr).asJsonObject
                    .getAsJsonArray("hits") ?: return null
                val lines = mutableListOf<String>()
                for (el in hits) {
                    val obj = el.asJsonObject
                    val title = obj.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: continue
                    val points = obj.get("points")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                    if (title.isNotBlank()) {
                        lines.add("• **$title** ($points pts)")
                    }
                    if (lines.size >= 5) break
                }
                if (lines.isEmpty()) null
                else "**Trending Tech Headlines:**\n${lines.joinToString("\n")}"
            } catch (_: Exception) {
                null
            }
        }
    }
}
