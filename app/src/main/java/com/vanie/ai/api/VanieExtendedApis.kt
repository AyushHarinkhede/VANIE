package com.vanie.ai.api

import com.google.gson.JsonParser
import java.net.URLEncoder
import java.text.NumberFormat
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

data class WebKnowledgeBundle(
    val success: Boolean,
    val apiId: String,
    val apiLabel: String,
    val formattedAnswer: String,
    val groundingContext: String,
    val latencyMs: Long = 0L
)

/**
 * Extended zero-key live Internet Knowledge & Utility API suite for VANIE:
 * - Live News & Current Affairs (Google News RSS, BBC World RSS, Spaceflight News API)
 * - Live Crypto Prices in USD/INR (CoinGecko + Coinbase fallback)
 * - Countries & Demographics (REST Countries v3.1)
 * - World Time & Public Holidays (Open-Meteo Geocoding Timezone + Nager.Date)
 * - Multi-language Translation & Word Explorer (MyMemory + Datamuse)
 * - Recipes & Food Info (TheMealDB)
 * - Books, Movies, TV & Anime (OpenLibrary Search, TVMaze, Jikan, iTunes)
 * - Science, Research & Live Space Telemetry (OpenAlex, arXiv, WhereTheISSAt, Wikipedia OnThisDay)
 * - Developer & Package Lookups (GitHub Repo Search, PyPI, npm)
 * - Webpage Reader (Jina Reader + Microlink)
 * - Unified Multi-Source Live Internet Search Aggregator (External Search APIs + Zero-Key Web)
 */
class VanieExtendedApis(
    private val transport: HttpTransport = VanieOnlineApiClient.defaultHttpTransport
) {

    fun fetchLiveNews(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val lower = query.lowercase(Locale.US)
        val isSpaceNews = Regex("\\b(space|nasa|isro|spacex|rocket|satellite|mars|moon|astronomy)\\b")
            .containsMatchIn(lower)

        val cleanedTopic = cleanNewsTopic(query)
        if (isSpaceNews) {
            val sfUrl = if (cleanedTopic.length >= 3) {
                "https://api.spaceflightnewsapi.net/v4/articles/?limit=5&search=${URLEncoder.encode(cleanedTopic, "UTF-8")}"
            } else {
                "https://api.spaceflightnewsapi.net/v4/articles/?limit=5"
            }
            val sfResp = transport.execute(sfUrl, "GET", jsonHeaders, null)
            if (sfResp.statusCode in 200..299) {
                val parsed = parseSpaceflightNews(sfResp.body)
                if (!parsed.isNullOrBlank()) {
                    return okResult("space_news", "Spaceflight News API", parsed, "news_api", start)
                }
            }
        }

        val googleNewsUrl = if (cleanedTopic.length >= 3) {
            "https://news.google.com/rss/search?q=${URLEncoder.encode(cleanedTopic, "UTF-8")}&hl=en-IN&gl=IN&ceid=IN:en"
        } else {
            "https://news.google.com/rss?hl=en-IN&gl=IN&ceid=IN:en"
        }
        val rssResp = transport.execute(googleNewsUrl, "GET", xmlHeaders, null)
        if (rssResp.statusCode in 200..299) {
            val label = if (cleanedTopic.length >= 3) {
                "Live News: ${toDisplayTitle(cleanedTopic)}"
            } else {
                "Top Live News Headlines"
            }
            val parsed = parseRssHeadlines(rssResp.body, heading = label, maxItems = 5)
            if (!parsed.isNullOrBlank()) {
                return okResult("live_news", "Google News Live RSS", parsed, "news_api", start)
            }
        }

        val bbcResp = transport.execute("https://feeds.bbci.co.uk/news/rss.xml", "GET", xmlHeaders, null)
        if (bbcResp.statusCode in 200..299) {
            val parsed = parseRssHeadlines(bbcResp.body, heading = "BBC World News Headlines", maxItems = 5)
            if (!parsed.isNullOrBlank()) {
                return okResult("live_news", "BBC News Live RSS", parsed, "news_api", start)
            }
        }

        return failResult("live_news", "Live News API", "news_api", start, "Could not fetch live news headlines.")
    }

    fun fetchCryptoPrice(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val lower = query.lowercase(Locale.US)
        var coinId = resolveKnownCryptoId(lower)
        var symbolHint = resolveKnownCryptoTicker(lower)

        if (coinId == null) {
            val term = cleanCryptoQuery(lower)
            if (term.length >= 2) {
                val searchUrl = "https://api.coingecko.com/api/v3/search?query=${URLEncoder.encode(term, "UTF-8")}"
                val sResp = transport.execute(searchUrl, "GET", jsonHeaders, null)
                if (sResp.statusCode in 200..299) {
                    val found = parseCoinGeckoTopSearch(sResp.body)
                    if (found != null) {
                        coinId = found.first
                        symbolHint = found.second
                    }
                }
            }
        }

        val resolvedId = coinId ?: "bitcoin"
        val resolvedTicker = symbolHint ?: "BTC"
        val priceUrl =
            "https://api.coingecko.com/api/v3/simple/price?ids=${URLEncoder.encode(resolvedId, "UTF-8")}" +
                "&vs_currencies=usd,inr&include_24hr_change=true&include_market_cap=true"
        val pResp = transport.execute(priceUrl, "GET", jsonHeaders, null)
        if (pResp.statusCode in 200..299) {
            val formatted = parseCoinGeckoPrice(pResp.body, resolvedId, resolvedTicker)
            if (!formatted.isNullOrBlank()) {
                return okResult("crypto_price", "CoinGecko Live Market API", formatted, "crypto_api", start)
            }
        }

        // Coinbase fallback
        val usdResp = transport.execute("https://api.coinbase.com/v2/prices/$resolvedTicker-USD/spot", "GET", jsonHeaders, null)
        val inrResp = transport.execute("https://api.coinbase.com/v2/prices/$resolvedTicker-INR/spot", "GET", jsonHeaders, null)
        val usdAmt = if (usdResp.statusCode in 200..299) parseCoinbaseSpotAmount(usdResp.body) else null
        val inrAmt = if (inrResp.statusCode in 200..299) parseCoinbaseSpotAmount(inrResp.body) else null
        if (usdAmt != null || inrAmt != null) {
            val msg = buildString {
                append("**Live Crypto Rate (${resolvedTicker.uppercase(Locale.US)}):**\n")
                if (usdAmt != null) append("• USD: **$$usdAmt**\n")
                if (inrAmt != null) append("• INR: **₹$inrAmt**")
            }.trim()
            return okResult("crypto_price", "Coinbase Spot API", msg, "crypto_api", start)
        }

        return failResult("crypto_price", "Crypto Price API", "crypto_api", start, "Could not fetch live price for $resolvedTicker.")
    }

    fun fetchCountryInfo(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val countryName = extractCountryName(query)
        if (countryName.length < 2) {
            return failResult("country_info", "REST Countries API", "country_api", start, "No country name detected.")
        }
        val encoded = URLEncoder.encode(countryName, "UTF-8").replace("+", "%20")
        val url = "https://restcountries.com/v3.1/name/$encoded?fields=name,capital,population,region,subregion,currencies,languages,timezones,area"
        val resp = transport.execute(url, "GET", jsonHeaders, null)
        if (resp.statusCode in 200..299) {
            val parsed = parseRestCountriesResponse(resp.body)
            if (!parsed.isNullOrBlank()) {
                return okResult("country_info", "REST Countries v3.1 API", parsed, "country_api", start)
            }
        }
        return failResult("country_info", "REST Countries API", "country_api", start, "Country '$countryName' not found.")
    }

    fun fetchWorldTime(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val place = extractWorldTimePlace(query)
        if (place.length < 2) {
            return failResult("world_time", "World Time API", "time_api", start, "No city or country specified.")
        }
        val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(place, "UTF-8")}&count=1&language=en&format=json"
        val geoResp = transport.execute(geoUrl, "GET", jsonHeaders, null)
        if (geoResp.statusCode in 200..299) {
            val tzInfo = parseOpenMeteoTimezone(geoResp.body)
            if (tzInfo != null) {
                val (label, zoneId) = tzInfo
                val formatted = formatTimeForZone(label, zoneId)
                if (formatted != null) {
                    return okResult("world_time", "World Timezone API", formatted, "time_api", start)
                }
            }
        }
        return failResult("world_time", "World Time API", "time_api", start, "Could not resolve timezone for '$place'.")
    }

    fun fetchPublicHolidays(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val cc = detectCountryCodeForHolidays(query)
        val url = "https://date.nager.at/api/v3/NextPublicHolidays/$cc"
        val resp = transport.execute(url, "GET", jsonHeaders, null)
        if (resp.statusCode in 200..299) {
            val parsed = parsePublicHolidaysJson(resp.body, cc)
            if (!parsed.isNullOrBlank()) {
                return okResult("holidays", "Nager.Date Public Holidays API", parsed, "holiday_api", start)
            }
        }
        return failResult("holidays", "Nager.Date Public Holidays API", "holiday_api", start, "No public holiday feed available for $cc.")
    }

    fun translateText(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val req = parseTranslationRequest(query)
            ?: return failResult("translate", "MyMemory Translation API", "translate_api", start, "Could not parse source text and target language.")

        val langPair = "${req.sourceCode}|${req.targetCode}"
        val url = "https://api.mymemory.translated.net/get?q=${URLEncoder.encode(req.text, "UTF-8")}&langpair=${URLEncoder.encode(langPair, "UTF-8")}"
        val resp = transport.execute(url, "GET", jsonHeaders, null)
        if (resp.statusCode in 200..299) {
            val translated = parseMyMemoryResponse(resp.body)
            if (!translated.isNullOrBlank()) {
                val msg = "**Translation (${req.targetDisplay}):**\n$translated"
                return okResult("translate", "MyMemory Translation API", msg, "translate_api", start)
            }
        }
        return failResult("translate", "MyMemory Translation API", "translate_api", start, "Translation service unreachable.")
    }

    fun fetchWordSynonymsOrAntonyms(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val lower = query.lowercase(Locale.US)
        val isAntonym = Regex("\\b(antonym|antonyms|opposite|ultha|ulta)\\b").containsMatchIn(lower)
        val isRhyme = Regex("\\b(rhyme|rhymes|rhyming)\\b").containsMatchIn(lower)
        val targetWord = lower
            .replace(Regex("\\b(synonym|synonyms|antonym|antonyms|opposite|rhyme|rhymes|rhyming|words|word|similar|to|of|for|in|english|what|is|are|the|give|me|list|batao|ka|ke|ki)\\b"), " ")
            .replace(Regex("[^a-z-]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .firstOrNull { it.length >= 2 }
            .orEmpty()

        if (targetWord.isBlank()) {
            return failResult("word_tools", "Datamuse Word API", "dict_api", start, "No target word detected.")
        }

        val relParam = when {
            isAntonym -> "rel_ant"
            isRhyme -> "rel_rhy"
            else -> "rel_syn"
        }
        val label = when {
            isAntonym -> "Antonyms"
            isRhyme -> "Rhyming Words"
            else -> "Synonyms"
        }
        val url = "https://api.datamuse.com/words?$relParam=${URLEncoder.encode(targetWord, "UTF-8")}&max=10"
        val resp = transport.execute(url, "GET", jsonHeaders, null)
        if (resp.statusCode in 200..299) {
            val words = parseDatamuseWords(resp.body)
            if (words.isNotEmpty()) {
                val reply = "**$label for `$targetWord`:**\n${words.joinToString(", ")}"
                return okResult("word_tools", "Datamuse Word API", reply, "dict_api", start)
            }
        }
        return failResult("word_tools", "Datamuse Word API", "dict_api", start, "No $label found for '$targetWord'.")
    }

    fun fetchRecipe(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val dish = extractRecipeDishName(query)
        if (dish.length < 2) {
            return failResult("recipe", "TheMealDB Recipe API", "recipe_api", start, "No dish name specified.")
        }
        val url = "https://www.themealdb.com/api/json/v1/1/search.php?s=${URLEncoder.encode(dish, "UTF-8")}"
        val resp = transport.execute(url, "GET", jsonHeaders, null)
        if (resp.statusCode in 200..299) {
            val parsed = parseMealDbRecipe(resp.body)
            if (!parsed.isNullOrBlank()) {
                return okResult("recipe", "TheMealDB Recipe API", parsed, "recipe_api", start)
            }
        }
        return failResult("recipe", "TheMealDB Recipe API", "recipe_api", start, "No recipe found for '$dish'.")
    }

    fun searchBooks(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val topic = query.lowercase(Locale.US)
            .replace(Regex("\\b(book|books|novel|novels|author|who wrote|recommend|suggest|best|about|summary|of|by|on|find|search|batao)\\b"), " ")
            .replace(Regex("[^a-z0-9\\s.'-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (topic.length < 2) {
            return failResult("book_search", "OpenLibrary Search API", "book_api", start, "No book title or author specified.")
        }
        val url = "https://openlibrary.org/search.json?q=${URLEncoder.encode(topic, "UTF-8")}&limit=4"
        val resp = transport.execute(url, "GET", jsonHeaders, null)
        if (resp.statusCode in 200..299) {
            val parsed = parseOpenLibrarySearch(resp.body, topic)
            if (!parsed.isNullOrBlank()) {
                return okResult("book_search", "OpenLibrary Search API", parsed, "book_api", start)
            }
        }
        return failResult("book_search", "OpenLibrary Search API", "book_api", start, "No matching books found for '$topic'.")
    }

    fun searchEntertainment(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val lower = query.lowercase(Locale.US)
        val isAnime = Regex("\\b(anime|manga|otaku)\\b").containsMatchIn(lower)
        val cleanTitle = lower
            .replace(Regex("\\b(movie|movies|film|films|tv show|tv series|web series|series|show|anime|song|songs|album|rating|cast|plot|story|summary|about|tell me|what is|batao)\\b"), " ")
            .replace(Regex("[^a-z0-9\\s:'-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanTitle.length < 2) {
            return failResult("media_info", "Entertainment API", "media_api", start, "No media title found.")
        }

        if (isAnime) {
            val jikanUrl = "https://api.jikan.moe/v4/anime?q=${URLEncoder.encode(cleanTitle, "UTF-8")}&limit=3"
            val resp = transport.execute(jikanUrl, "GET", jsonHeaders, null)
            if (resp.statusCode in 200..299) {
                val parsed = parseJikanAnime(resp.body)
                if (!parsed.isNullOrBlank()) {
                    return okResult("media_info", "Jikan Anime API", parsed, "media_api", start)
                }
            }
        }

        if (Regex("\\b(show|series|episode|season|tv)\\b").containsMatchIn(lower)) {
            val tvUrl = "https://api.tvmaze.com/search/shows?q=${URLEncoder.encode(cleanTitle, "UTF-8")}"
            val resp = transport.execute(tvUrl, "GET", jsonHeaders, null)
            if (resp.statusCode in 200..299) {
                val parsed = parseTvMazeShows(resp.body)
                if (!parsed.isNullOrBlank()) {
                    return okResult("media_info", "TVMaze API", parsed, "media_api", start)
                }
            }
        }

        val itunesUrl = "https://itunes.apple.com/search?term=${URLEncoder.encode(cleanTitle, "UTF-8")}&limit=4"
        val itunesResp = transport.execute(itunesUrl, "GET", jsonHeaders, null)
        if (itunesResp.statusCode in 200..299) {
            val parsed = parseItunesSearch(itunesResp.body, cleanTitle)
            if (!parsed.isNullOrBlank()) {
                return okResult("media_info", "iTunes Catalog API", parsed, "media_api", start)
            }
        }

        return failResult("media_info", "Entertainment API", "media_api", start, "No entertainment match found for '$cleanTitle'.")
    }

    fun fetchIssLocation(): ToolApiResult {
        val start = System.currentTimeMillis()
        val resp = transport.execute("https://api.wheretheiss.at/v1/satellites/25544", "GET", jsonHeaders, null)
        if (resp.statusCode in 200..299) {
            val parsed = parseIssTelemetry(resp.body)
            if (!parsed.isNullOrBlank()) {
                return okResult("iss_live", "WhereTheISSAt Telemetry API", parsed, "iss_api", start)
            }
        }
        return failResult("iss_live", "ISS Telemetry API", "iss_api", start, "Could not reach ISS tracking feed.")
    }

    fun fetchOnThisDay(): ToolApiResult {
        val start = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val mm = String.format(Locale.US, "%02d", cal.get(Calendar.MONTH) + 1)
        val dd = String.format(Locale.US, "%02d", cal.get(Calendar.DAY_OF_MONTH))
        val url = "https://en.wikipedia.org/api/rest_v1/feed/onthisday/events/$mm/$dd"
        val resp = transport.execute(url, "GET", jsonHeaders, null)
        if (resp.statusCode in 200..299) {
            val parsed = parseWikipediaOnThisDay(resp.body, "$dd/$mm")
            if (!parsed.isNullOrBlank()) {
                return okResult("on_this_day", "Wikimedia On-This-Day API", parsed, "web_api", start)
            }
        }
        return failResult("on_this_day", "Wikimedia On-This-Day API", "web_api", start, "Could not load historical events for today.")
    }

    fun searchResearchPapers(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val topic = query.lowercase(Locale.US)
            .replace(Regex("\\b(research paper|research papers|papers|paper|arxiv|academic|study|studies|journal|find|latest|on|about|for)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { query.trim() }

        val openAlexUrl = "https://api.openalex.org/works?search=${URLEncoder.encode(topic, "UTF-8")}&per-page=4&sort=cited_by_count:desc"
        val oaResp = transport.execute(openAlexUrl, "GET", jsonHeaders, null)
        if (oaResp.statusCode in 200..299) {
            val parsed = parseOpenAlexWorks(oaResp.body, topic)
            if (!parsed.isNullOrBlank()) {
                return okResult("science_research", "OpenAlex Research API", parsed, "science_api", start)
            }
        }

        val arxivUrl = "https://export.arxiv.org/api/query?search_query=all:${URLEncoder.encode(topic, "UTF-8")}&max_results=3"
        val axResp = transport.execute(arxivUrl, "GET", xmlHeaders, null)
        if (axResp.statusCode in 200..299) {
            val parsed = parseArxivAtomFeed(axResp.body, topic)
            if (!parsed.isNullOrBlank()) {
                return okResult("science_research", "arXiv Preprint API", parsed, "science_api", start)
            }
        }

        return failResult("science_research", "Research API", "science_api", start, "No research papers found for '$topic'.")
    }

    fun searchGitHubAndPackages(query: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val lower = query.lowercase(Locale.US)

        if (Regex("\\b(pypi|pip)\\b").containsMatchIn(lower)) {
            val pkg = extractPackageName(lower, setOf("pypi", "pip", "package", "library", "module", "python", "version", "info", "check", "find"))
            if (pkg.isNotBlank()) {
                val resp = transport.execute("https://pypi.org/pypi/${URLEncoder.encode(pkg, "UTF-8")}/json", "GET", jsonHeaders, null)
                if (resp.statusCode in 200..299) {
                    val parsed = parsePypiPackage(resp.body)
                    if (!parsed.isNullOrBlank()) {
                        return okResult("dev_lookup", "PyPI Package API", parsed, "dev_api", start)
                    }
                }
            }
        }

        if (Regex("\\b(npm|npmjs|node package)\\b").containsMatchIn(lower)) {
            val pkg = extractPackageName(lower, setOf("npm", "npmjs", "node", "package", "library", "version", "info", "check", "find"))
            if (pkg.isNotBlank()) {
                val resp = transport.execute("https://registry.npmjs.org/${URLEncoder.encode(pkg, "UTF-8")}/latest", "GET", jsonHeaders, null)
                if (resp.statusCode in 200..299) {
                    val parsed = parseNpmPackage(resp.body)
                    if (!parsed.isNullOrBlank()) {
                        return okResult("dev_lookup", "npm Registry API", parsed, "dev_api", start)
                    }
                }
            }
        }

        val repoQuery = lower
            .replace(Regex("\\b(github|repo|repository|repositories|open source|project|find|search|best|top|for|on)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { query.trim() }
        val ghUrl = "https://api.github.com/search/repositories?q=${URLEncoder.encode(repoQuery, "UTF-8")}&sort=stars&order=desc&per_page=4"
        val ghResp = transport.execute(ghUrl, "GET", jsonHeaders, null)
        if (ghResp.statusCode in 200..299) {
            val parsed = parseGitHubRepoSearch(ghResp.body, repoQuery)
            if (!parsed.isNullOrBlank()) {
                return okResult("dev_lookup", "GitHub Search API", parsed, "dev_api", start)
            }
        }

        return failResult("dev_lookup", "Developer Lookup API", "dev_api", start, "No repository or package details found.")
    }

    fun fetchWebpageContent(queryOrUrl: String): ToolApiResult {
        val start = System.currentTimeMillis()
        val urlMatch = Regex("(?i)(https?://[^\\s]+)").find(queryOrUrl)
        val rawDomain = ToolerApiSuite.extractDomainOrUrl(queryOrUrl)
        val targetUrl = when {
            urlMatch != null -> urlMatch.groupValues[1].trimEnd('.', ',', ')', ']')
            !rawDomain.isNullOrBlank() -> "https://$rawDomain"
            else -> return failResult("web_reader", "Webpage Reader API", "web_api", start, "No URL found to read.")
        }

        // 1. Jina Reader extracts clean readable text from live webpages
        val jinaResp = transport.execute(
            "https://r.jina.ai/$targetUrl",
            "GET",
            mapOf("Accept" to "text/plain", "User-Agent" to "VANIE-AI/3.4"),
            null
        )
        if (jinaResp.statusCode in 200..299 && jinaResp.body.isNotBlank()) {
            val cleanExtract = parseJinaReaderBody(jinaResp.body, targetUrl)
            if (!cleanExtract.isNullOrBlank()) {
                return okResult("web_reader", "Jina Live Web Reader", cleanExtract, "web_api", start)
            }
        }

        // 2. Microlink metadata fallback
        val microResp = transport.execute(
            "https://api.microlink.io/?url=${URLEncoder.encode(targetUrl, "UTF-8")}",
            "GET",
            jsonHeaders,
            null
        )
        if (microResp.statusCode in 200..299) {
            val meta = ToolerApiSuite.parseMicrolinkMeta(microResp.body)
            if (meta != null) {
                val reply = buildString {
                    append("**Webpage Summary (`${VanieOnlineApiClient.extractDomainHostLabel(targetUrl)}`):**\n")
                    if (meta.title.isNotBlank()) append("• Title: **${meta.title}**\n")
                    if (meta.description.isNotBlank()) append(meta.description)
                }.trim()
                return okResult("web_reader", "Microlink Web Reader", reply, "web_api", start)
            }
        }

        return failResult("web_reader", "Webpage Reader API", "web_api", start, "Could not fetch content from $targetUrl.")
    }

    /**
     * Unified multi-source live internet search aggregator.
     * Uses configured external search API (Tavily / Serper / Brave) if present,
     * otherwise aggregates zero-key live internet feeds (Google News RSS, Wikipedia extended extracts,
     * DuckDuckGo Instant Answer + Infobox, and OpenAlex) into both a user-facing reply and rich LLM context.
     */
    fun searchInternetUnified(
        rawQuery: String,
        topicHint: String,
        isFreshQuery: Boolean,
        settings: ApiSettingsSnapshot,
        onlineClient: VanieOnlineApiClient,
        includeHindiWikiFallback: Boolean = false
    ): WebKnowledgeBundle {
        val start = System.currentTimeMillis()
        val effectiveTopic = topicHint.ifBlank { rawQuery.trim() }

        // 1. Optional Dedicated Search Engine (Tavily / Serper / Brave)
        if (settings.effectiveWebSearchProvider().requiresKey && settings.webSearchApiKey.isNotBlank()) {
            val searchRes = onlineClient.executeWebSearchApi(rawQuery, settings)
            if (searchRes.success) {
                val userMsg = formatExternalSearchForUser(searchRes)
                val grounding = formatExternalSearchForLlm(searchRes)
                if (userMsg.isNotBlank() || grounding.isNotBlank()) {
                    return WebKnowledgeBundle(
                        success = true,
                        apiId = "web_search_${settings.effectiveWebSearchProvider().id}",
                        apiLabel = searchRes.providerLabel,
                        formattedAnswer = userMsg,
                        groundingContext = grounding,
                        latencyMs = System.currentTimeMillis() - start
                    )
                }
            }
        }

        // 2. Zero-Key Multi-Source Live Web Aggregator
        val collectedSections = mutableListOf<String>()
        val sourceLabels = mutableListOf<String>()

        if (isFreshQuery) {
            val newsRes = fetchLiveNews(effectiveTopic)
            if (newsRes.success && newsRes.reply.isNotBlank()) {
                collectedSections.add(newsRes.reply)
                sourceLabels.add(newsRes.apiLabel)
            }
        }

        // DuckDuckGo Instant Answer + Infobox
        val ddgUrl = "https://api.duckduckgo.com/?q=${URLEncoder.encode(effectiveTopic, "UTF-8")}&format=json&no_html=1&skip_disambig=1"
        val ddgResp = transport.execute(ddgUrl, "GET", jsonHeaders, null)
        if (ddgResp.statusCode in 200..299) {
            val ddgAns = VanieOnlineApiClient.parseDuckDuckGoAnswer(ddgResp.body)
            if (!ddgAns.isNullOrBlank()) {
                collectedSections.add(ddgAns)
                sourceLabels.add("DuckDuckGo Instant Answer")
            }
        }

        // Wikipedia multi-candidate summary + extended extract
        val wikiSummary = fetchBestWikipediaExtract(effectiveTopic, lang = "en")
            ?: if (includeHindiWikiFallback) fetchBestWikipediaExtract(effectiveTopic, lang = "hi") else null
        if (!wikiSummary.isNullOrBlank()) {
            // Avoid redundant duplicate text if DDG already came from identical Wikipedia intro
            val normalizedNew = wikiSummary.take(80).lowercase(Locale.US)
            val alreadyPresent = collectedSections.any { it.lowercase(Locale.US).contains(normalizedNew) }
            if (!alreadyPresent) {
                collectedSections.add(wikiSummary)
            }
            sourceLabels.add("Wikipedia")
        }

        // If non-fresh query found nothing in Wiki/DDG, still check Google News RSS & OpenAlex!
        if (collectedSections.isEmpty() && !isFreshQuery) {
            val newsRes = fetchLiveNews(effectiveTopic)
            if (newsRes.success && newsRes.reply.isNotBlank()) {
                collectedSections.add(newsRes.reply)
                sourceLabels.add(newsRes.apiLabel)
            }
        }

        if (collectedSections.isEmpty()) {
            val oaUrl = "https://api.openalex.org/works?search=${URLEncoder.encode(effectiveTopic, "UTF-8")}&per-page=3"
            val oaResp = transport.execute(oaUrl, "GET", jsonHeaders, null)
            if (oaResp.statusCode in 200..299) {
                val parsed = parseOpenAlexWorks(oaResp.body, effectiveTopic)
                if (!parsed.isNullOrBlank()) {
                    collectedSections.add(parsed)
                    sourceLabels.add("OpenAlex Knowledge")
                }
            }
        }

        if (collectedSections.isEmpty()) {
            return WebKnowledgeBundle(
                success = false,
                apiId = "web_search_free",
                apiLabel = "Multi-Source Web",
                formattedAnswer = "",
                groundingContext = "",
                latencyMs = System.currentTimeMillis() - start
            )
        }

        val distinctSources = sourceLabels.distinct()
        val combinedBody = collectedSections.take(2).joinToString("\n\n")
        val userFormatted = if (distinctSources.size > 1 || !combinedBody.contains("Sources:", ignoreCase = true)) {
            "$combinedBody\n\n*Sources: ${distinctSources.joinToString(", ")}*"
        } else {
            combinedBody
        }
        val groundingPacket = buildString {
            append("Web Sources (${distinctSources.joinToString(", ")}):\n")
            append(collectedSections.joinToString("\n\n"))
        }

        return WebKnowledgeBundle(
            success = true,
            apiId = if (isFreshQuery) "web_search_live" else "web_search_free",
            apiLabel = distinctSources.joinToString(" + "),
            formattedAnswer = userFormatted.trim(),
            groundingContext = groundingPacket.take(3600),
            latencyMs = System.currentTimeMillis() - start
        )
    }

    private fun fetchBestWikipediaExtract(topic: String, lang: String): String? {
        val clean = VanieOnlineApiClient.cleanTopicForWiki(topic).ifBlank { topic.trim() }
        if (clean.length < 2) return null

        val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=query&list=search" +
            "&srsearch=${URLEncoder.encode(clean, "UTF-8")}&utf8=&format=json&srlimit=5"
        val searchResp = transport.execute(searchUrl, "GET", jsonHeaders, null)
        val candidates = if (searchResp.statusCode in 200..299) {
            ToolerApiSuite.parseWikiSearchRankedTitles(searchResp.body, clean)
        } else {
            listOf(clean)
        }

        for (title in candidates.take(2)) {
            val slug = URLEncoder.encode(title.replace(" ", "_"), "UTF-8").replace("+", "%20")
            val sumResp = transport.execute(
                "https://$lang.wikipedia.org/api/rest_v1/page/summary/$slug",
                "GET",
                jsonHeaders,
                null
            )
            if (sumResp.statusCode in 200..299) {
                val summary = VanieOnlineApiClient.parseWikipediaSummary(sumResp.body)
                if (!summary.isNullOrBlank()) {
                    return "**$title**\n$summary"
                }
            }
        }
        return null
    }

    private fun okResult(apiId: String, label: String, reply: String, sourceTag: String, startMs: Long): ToolApiResult {
        return ToolApiResult(
            success = true,
            apiId = apiId,
            apiLabel = label,
            reply = reply,
            sourceTag = sourceTag,
            rawContextForLlm = reply,
            latencyMs = System.currentTimeMillis() - startMs
        )
    }

    private fun failResult(apiId: String, label: String, sourceTag: String, startMs: Long, error: String): ToolApiResult {
        return ToolApiResult(
            success = false,
            apiId = apiId,
            apiLabel = label,
            reply = "",
            sourceTag = sourceTag,
            latencyMs = System.currentTimeMillis() - startMs,
            error = error
        )
    }

    companion object {
        private val jsonHeaders = mapOf(
            "Accept" to "application/json",
            "User-Agent" to "VANIE-AI/3.4"
        )
        private val xmlHeaders = mapOf(
            "Accept" to "application/rss+xml, application/xml, text/xml",
            "User-Agent" to "VANIE-AI/3.4"
        )

        private val knownCryptoMap = mapOf(
            "bitcoin" to ("bitcoin" to "BTC"),
            "btc" to ("bitcoin" to "BTC"),
            "ethereum" to ("ethereum" to "ETH"),
            "eth" to ("ethereum" to "ETH"),
            "solana" to ("solana" to "SOL"),
            "sol" to ("solana" to "SOL"),
            "dogecoin" to ("dogecoin" to "DOGE"),
            "doge" to ("dogecoin" to "DOGE"),
            "ripple" to ("ripple" to "XRP"),
            "xrp" to ("ripple" to "XRP"),
            "bnb" to ("binancecoin" to "BNB"),
            "binance" to ("binancecoin" to "BNB"),
            "cardano" to ("cardano" to "ADA"),
            "ada" to ("cardano" to "ADA"),
            "toncoin" to ("the-open-network" to "TON"),
            "ton" to ("the-open-network" to "TON"),
            "polygon" to ("matic-network" to "MATIC"),
            "matic" to ("matic-network" to "MATIC"),
            "avalanche" to ("avalanche-2" to "AVAX"),
            "avax" to ("avalanche-2" to "AVAX"),
            "litecoin" to ("litecoin" to "LTC"),
            "ltc" to ("litecoin" to "LTC"),
            "shiba" to ("shiba-inu" to "SHIB"),
            "shib" to ("shiba-inu" to "SHIB"),
            "polkadot" to ("polkadot" to "DOT"),
            "dot" to ("polkadot" to "DOT"),
            "tron" to ("tron" to "TRX"),
            "trx" to ("tron" to "TRX")
        )

        private val languageCodes = mapOf(
            "hindi" to ("hi" to "Hindi"),
            "english" to ("en" to "English"),
            "spanish" to ("es" to "Spanish"),
            "french" to ("fr" to "French"),
            "german" to ("de" to "German"),
            "japanese" to ("ja" to "Japanese"),
            "korean" to ("ko" to "Korean"),
            "chinese" to ("zh-CN" to "Chinese"),
            "arabic" to ("ar" to "Arabic"),
            "russian" to ("ru" to "Russian"),
            "portuguese" to ("pt" to "Portuguese"),
            "italian" to ("it" to "Italian"),
            "marathi" to ("mr" to "Marathi"),
            "tamil" to ("ta" to "Tamil"),
            "telugu" to ("te" to "Telugu"),
            "bengali" to ("bn" to "Bengali"),
            "gujarati" to ("gu" to "Gujarati"),
            "punjabi" to ("pa" to "Punjabi"),
            "urdu" to ("ur" to "Urdu"),
            "kannada" to ("kn" to "Kannada")
        )

        data class TranslationReq(val text: String, val sourceCode: String, val targetCode: String, val targetDisplay: String)

        fun parseTranslationRequest(query: String): TranslationReq? {
            val clean = query.trim()
            // Pattern 1: "translate <text> to/in <lang>" or "how to say <text> in <lang>"
            val enRegex = Regex("(?i)^(?:please\\s+)?(?:translate|how (?:do you |to )?say)\\s+[\"']?(.+?)[\"']?\\s+(?:to|into|in)\\s+([a-zA-Z]+)\\s*[?!.]*$")
            val m1 = enRegex.find(clean)
            if (m1 != null) {
                val body = m1.groupValues[1].trim()
                val langKey = m1.groupValues[2].trim().lowercase(Locale.US)
                val target = languageCodes[langKey] ?: return null
                val src = guessSourceLang(body, target.first)
                return TranslationReq(body, src, target.first, target.second)
            }

            // Pattern 2: "<text> ko <lang> me/mein translate/kya kehte"
            val hiRegex1 = Regex("(?i)^[\"']?(.+?)[\"']?\\s+(?:ko|ka)\\s+([a-zA-Z]+)\\s+(?:me|mein)\\s+(?:translate(?:\\s+karo)?|matlab|kya kehte(?:\\s+hain)?|likho)\\s*[?!.]*$")
            val m2 = hiRegex1.find(clean)
            if (m2 != null) {
                val body = m2.groupValues[1].trim()
                val langKey = m2.groupValues[2].trim().lowercase(Locale.US)
                val target = languageCodes[langKey] ?: return null
                val src = guessSourceLang(body, target.first)
                return TranslationReq(body, src, target.first, target.second)
            }

            // Pattern 3: "<lang> me translate karo: <text>" / "translate in <lang>: <text>"
            val prefixRegex = Regex("(?i)^(?:translate\\s+(?:to|in)\\s+|in\\s+)?([a-zA-Z]+)\\s+(?:me|mein)\\s+translate\\s*(?:karo|kijiye)?\\s*[:\\-]?\\s*(.+)$")
            val m3 = prefixRegex.find(clean)
            if (m3 != null) {
                val langKey = m3.groupValues[1].trim().lowercase(Locale.US)
                val body = m3.groupValues[2].trim()
                val target = languageCodes[langKey] ?: return null
                val src = guessSourceLang(body, target.first)
                return TranslationReq(body, src, target.first, target.second)
            }
            return null
        }

        private fun guessSourceLang(text: String, targetCode: String): String {
            val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
            if (hasDevanagari) return "hi"
            return if (targetCode == "en") "hi" else "en"
        }

        fun parseMyMemoryResponse(jsonStr: String): String? {
            return try {
                val root = JsonParser.parseString(jsonStr).asJsonObject
                val translated = root.getAsJsonObject("responseData")
                    ?.get("translatedText")
                    ?.takeIf { !it.isJsonNull }
                    ?.asString
                    ?.trim()
                translated?.takeIf { it.isNotBlank() && !it.startsWith("INVALID LANGUAGE PAIR", ignoreCase = true) }
            } catch (_: Exception) {
                null
            }
        }

        fun cleanNewsTopic(query: String): String {
            return query.lowercase(Locale.US)
                .replace(Regex("\\b(latest|breaking|today|todays|today's|current|live|top|recent|news|headlines|khabar|khabrein|samachar|update|updates|summarize|summary|batao|bata|tell|me|about|on|of|from|the|in|for|aaj|ki|ka|ke)\\b"), " ")
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun parseRssHeadlines(xmlStr: String, heading: String, maxItems: Int = 5): String? {
            val itemRegex = Regex("(?is)<item>(.*?)</item>")
            val titleRegex = Regex("(?is)<title>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</title>")
            val sourceRegex = Regex("(?is)<source[^>]*>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</source>")
            val pubRegex = Regex("(?is)<pubDate>(.*?)</pubDate>")

            val lines = mutableListOf<String>()
            for (m in itemRegex.findAll(xmlStr)) {
                val block = m.groupValues[1]
                var title = decodeXmlEntities(titleRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()).trim()
                if (title.isBlank()) continue
                val source = decodeXmlEntities(sourceRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()).trim()
                val pubDate = pubRegex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                val shortDate = pubDate.split(" ").take(4).joinToString(" ").trim()

                // Google News appends " - Publisher" to title; avoid duplicating if <source> exists
                if (source.isNotBlank() && title.endsWith(" - $source")) {
                    title = title.removeSuffix(" - $source").trim()
                }
                val meta = listOf(source, shortDate).filter { it.isNotBlank() }.joinToString(" • ")
                lines.add("• **$title**${if (meta.isNotBlank()) " ($meta)" else ""}")
                if (lines.size >= maxItems) break
            }
            return if (lines.isEmpty()) null else "**$heading:**\n${lines.joinToString("\n")}"
        }

        fun parseSpaceflightNews(jsonStr: String): String? {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonArray("results") ?: return null
                val lines = mutableListOf<String>()
                for (el in arr) {
                    val obj = el.asJsonObject
                    val title = obj.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: continue
                    val site = obj.get("news_site")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val summary = obj.get("summary")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val shortSum = VanieOnlineApiClient.trimAtSentenceBoundary(summary, 110)
                    lines.add("• **$title**${if (site.isNotBlank()) " ($site)" else ""}${if (shortSum.isNotBlank()) "\n  $shortSum" else ""}")
                    if (lines.size >= 4) break
                }
                if (lines.isEmpty()) null else "**Live Space & Science News:**\n${lines.joinToString("\n")}"
            } catch (_: Exception) {
                null
            }
        }

        private fun resolveKnownCryptoId(lower: String): String? {
            val tokens = lower.split(Regex("[^a-z0-9]+"))
            for (t in tokens) {
                knownCryptoMap[t]?.let { return it.first }
            }
            return null
        }

        private fun resolveKnownCryptoTicker(lower: String): String? {
            val tokens = lower.split(Regex("[^a-z0-9]+"))
            for (t in tokens) {
                knownCryptoMap[t]?.let { return it.second }
            }
            return null
        }

        private fun cleanCryptoQuery(lower: String): String {
            return lower
                .replace(Regex("\\b(price|rate|value|crypto|coin|token|usd|inr|today|live|current|what|is|the|of|ka|ki|batao|check)\\b"), " ")
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun parseCoinGeckoTopSearch(jsonStr: String): Pair<String, String>? {
            return try {
                val first = JsonParser.parseString(jsonStr).asJsonObject
                    .getAsJsonArray("coins")
                    ?.firstOrNull()
                    ?.asJsonObject
                    ?: return null
                val id = first.get("id")?.takeIf { !it.isJsonNull }?.asString ?: return null
                val sym = first.get("symbol")?.takeIf { !it.isJsonNull }?.asString ?: id
                id to sym.uppercase(Locale.US)
            } catch (_: Exception) {
                null
            }
        }

        fun parseCoinGeckoPrice(jsonStr: String, coinId: String, ticker: String): String? {
            return try {
                val coinObj = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonObject(coinId) ?: return null
                val usd = coinObj.get("usd")?.takeIf { !it.isJsonNull }?.asDouble
                val inr = coinObj.get("inr")?.takeIf { !it.isJsonNull }?.asDouble
                val change = coinObj.get("usd_24h_change")?.takeIf { !it.isJsonNull }?.asDouble
                val mcapUsd = coinObj.get("usd_market_cap")?.takeIf { !it.isJsonNull }?.asDouble
                if (usd == null && inr == null) return null

                val displayCoin = toDisplayTitle(coinId.replace("-", " "))
                buildString {
                    append("**Live Crypto Market ($displayCoin / ${ticker.uppercase(Locale.US)}):**\n")
                    if (usd != null) append("• USD: **$${formatDecimalPrice(usd)}**\n")
                    if (inr != null) append("• INR: **₹${formatDecimalPrice(inr)}**\n")
                    if (change != null) {
                        val sign = if (change >= 0) "+" else ""
                        append("• 24h Change: **$sign${String.format(Locale.US, "%.2f", change)}%**\n")
                    }
                    if (mcapUsd != null && mcapUsd > 0) {
                        append("• Market Cap: $${formatCompactNumber(mcapUsd)}")
                    }
                }.trim()
            } catch (_: Exception) {
                null
            }
        }

        fun parseCoinbaseSpotAmount(jsonStr: String): String? {
            return try {
                JsonParser.parseString(jsonStr).asJsonObject
                    .getAsJsonObject("data")
                    ?.get("amount")
                    ?.takeIf { !it.isJsonNull }
                    ?.asString
            } catch (_: Exception) {
                null
            }
        }

        fun extractCountryName(query: String): String {
            var q = query.lowercase(Locale.US)
                .replace(Regex("\\b(bharat)\\b"), "india")
                .replace(Regex("\\b(usa|u\\.s\\.a|america|united states of america)\\b"), "united states")
                .replace(Regex("\\b(uk|britain|great britain)\\b"), "united kingdom")
                .replace(Regex("\\b(uae)\\b"), "united arab emirates")
                .replace(Regex("\\b(tell me about|info about|information about|facts about|details about|population of|currency of|languages of|capital of|area of|region of|country|nation|ke baare mein|ke bare me|ki jankari|ki population|ki currency|ki language|batao|what is the|what are the|of|the|about)\\b"), " ")
                .replace(Regex("[^a-zA-Z\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (q.endsWith(" ka") || q.endsWith(" ki") || q.endsWith(" ke")) {
                q = q.substringBeforeLast(" ").trim()
            }
            return q
        }

        fun parseRestCountriesResponse(jsonStr: String): String? {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonArray
                val obj = arr.firstOrNull()?.asJsonObject ?: return null
                val nameObj = obj.getAsJsonObject("name")
                val commonName = nameObj?.get("common")?.takeIf { !it.isJsonNull }?.asString ?: return null
                val officialName = nameObj.get("official")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val capitals = obj.getAsJsonArray("capital")?.mapNotNull { it.takeIf { c -> c.isJsonPrimitive }?.asString }?.joinToString(", ").orEmpty()
                val region = listOfNotNull(
                    obj.get("subregion")?.takeIf { !it.isJsonNull }?.asString,
                    obj.get("region")?.takeIf { !it.isJsonNull }?.asString
                ).filter { it.isNotBlank() }.distinct().joinToString(", ")
                val pop = obj.get("population")?.takeIf { !it.isJsonNull }?.asLong
                val area = obj.get("area")?.takeIf { !it.isJsonNull }?.asDouble

                val currencies = obj.getAsJsonObject("currencies")?.entrySet()?.mapNotNull { (code, v) ->
                    val cObj = v.takeIf { it.isJsonObject }?.asJsonObject
                    val cName = cObj?.get("name")?.takeIf { !it.isJsonNull }?.asString ?: code
                    val sym = cObj?.get("symbol")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                    if (sym.isNotBlank()) "$cName ($code, $sym)" else "$cName ($code)"
                }?.joinToString(", ").orEmpty()

                val langs = obj.getAsJsonObject("languages")?.entrySet()
                    ?.mapNotNull { it.value.takeIf { v -> v.isJsonPrimitive }?.asString }
                    ?.take(5)
                    ?.joinToString(", ")
                    .orEmpty()

                val tzs = obj.getAsJsonArray("timezones")
                    ?.mapNotNull { it.takeIf { t -> t.isJsonPrimitive }?.asString }
                    ?.take(3)
                    ?.joinToString(", ")
                    .orEmpty()

                buildString {
                    append("**$commonName**")
                    if (officialName.isNotBlank() && !officialName.equals(commonName, ignoreCase = true)) {
                        append(" ($officialName)")
                    }
                    append(":\n")
                    if (capitals.isNotBlank()) append("• Capital: **$capitals**\n")
                    if (region.isNotBlank()) append("• Region: $region\n")
                    if (pop != null) append("• Population: **${formatCompactNumber(pop.toDouble())}** (${NumberFormat.getNumberInstance(Locale.US).format(pop)})\n")
                    if (area != null && area > 0) append("• Area: ${NumberFormat.getNumberInstance(Locale.US).format(area.toLong())} km²\n")
                    if (currencies.isNotBlank()) append("• Currency: $currencies\n")
                    if (langs.isNotBlank()) append("• Languages: $langs\n")
                    if (tzs.isNotBlank()) append("• Timezone(s): $tzs")
                }.trim()
            } catch (_: Exception) {
                null
            }
        }

        fun extractWorldTimePlace(query: String): String {
            return query.lowercase(Locale.US)
                .replace(Regex("\\b(what|is|the|current|local|live|right|now|time|clock|date|in|at|of|for|abhi|kitne|baje|hain|hai|me|mein|ka|ki|batao|tell|me)\\b"), " ")
                .replace(Regex("[^a-zA-Z\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun parseOpenMeteoTimezone(jsonStr: String): Pair<String, String>? {
            return try {
                val first = JsonParser.parseString(jsonStr).asJsonObject
                    .getAsJsonArray("results")?.firstOrNull()?.asJsonObject ?: return null
                val name = first.get("name")?.takeIf { !it.isJsonNull }?.asString ?: return null
                val country = first.get("country")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val tz = first.get("timezone")?.takeIf { !it.isJsonNull }?.asString ?: return null
                val label = if (country.isNotBlank()) "$name, $country" else name
                label to tz
            } catch (_: Exception) {
                null
            }
        }

        fun formatTimeForZone(locationLabel: String, zoneIdStr: String, nowOverride: ZonedDateTime? = null): String? {
            return try {
                val zone = ZoneId.of(zoneIdStr)
                val zdt = nowOverride?.withZoneSameInstant(zone) ?: ZonedDateTime.now(zone)
                val timeFmt = DateTimeFormatter.ofPattern("hh:mm a", Locale.US)
                val dateFmt = DateTimeFormatter.ofPattern("EEEE, dd MMM yyyy", Locale.US)
                val offset = zdt.offset.id.let { if (it == "Z") "UTC+0" else "UTC$it" }
                "**Live Local Time ($locationLabel):**\n• **${zdt.format(timeFmt)}** — ${zdt.format(dateFmt)}\n• Timezone: `$zoneIdStr` ($offset)"
            } catch (_: Exception) {
                null
            }
        }

        fun detectCountryCodeForHolidays(query: String): String {
            val lower = query.lowercase(Locale.US)
            return when {
                Regex("\\b(us|usa|america|united states)\\b").containsMatchIn(lower) -> "US"
                Regex("\\b(uk|britain|england|london|united kingdom)\\b").containsMatchIn(lower) -> "GB"
                Regex("\\b(canada)\\b").containsMatchIn(lower) -> "CA"
                Regex("\\b(australia)\\b").containsMatchIn(lower) -> "AU"
                Regex("\\b(germany)\\b").containsMatchIn(lower) -> "DE"
                Regex("\\b(japan)\\b").containsMatchIn(lower) -> "JP"
                Regex("\\b(france)\\b").containsMatchIn(lower) -> "FR"
                else -> "IN"
            }
        }

        fun parsePublicHolidaysJson(jsonStr: String, countryCode: String): String? {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonArray
                val lines = mutableListOf<String>()
                for (el in arr) {
                    val obj = el.asJsonObject
                    val date = obj.get("date")?.takeIf { !it.isJsonNull }?.asString ?: continue
                    val name = obj.get("name")?.takeIf { !it.isJsonNull }?.asString ?: continue
                    lines.add("• **$date** — $name")
                    if (lines.size >= 5) break
                }
                if (lines.isEmpty()) null else "**Upcoming Public Holidays ($countryCode):**\n${lines.joinToString("\n")}"
            } catch (_: Exception) {
                null
            }
        }

        fun parseDatamuseWords(jsonStr: String): List<String> {
            return try {
                JsonParser.parseString(jsonStr).asJsonArray.mapNotNull { el ->
                    el.asJsonObject.get("word")?.takeIf { !it.isJsonNull }?.asString?.trim()
                }.filter { it.isNotBlank() }.take(10)
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun extractRecipeDishName(query: String): String {
            return query.lowercase(Locale.US)
                .replace(Regex("\\b(how to make|how to cook|recipe of|recipe for|recipes for|recipe|ingredients of|ingredients for|kaise banaye|banane ki recipe|banane ka tarika|ki recipe|ka recipe|batao|tell me|give me)\\b"), " ")
                .replace(Regex("[^a-zA-Z\\s-]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun parseMealDbRecipe(jsonStr: String): String? {
            return try {
                val meals = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonArray("meals")
                if (meals == null || meals.size() == 0) return null
                val meal = meals[0].asJsonObject
                val title = meal.get("strMeal")?.takeIf { !it.isJsonNull }?.asString ?: return null
                val area = meal.get("strArea")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val category = meal.get("strCategory")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val instructions = meal.get("strInstructions")?.takeIf { !it.isJsonNull }?.asString.orEmpty()

                val ingredients = mutableListOf<String>()
                for (i in 1..15) {
                    val ing = meal.get("strIngredient$i")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val msr = meal.get("strMeasure$i")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    if (ing.isNotBlank()) {
                        ingredients.add(if (msr.isNotBlank()) "$msr $ing" else ing)
                    }
                }

                val meta = listOf(area, category).filter { it.isNotBlank() }.joinToString(" • ")
                val shortSteps = VanieOnlineApiClient.trimAtSentenceBoundary(instructions, 560)
                buildString {
                    append("**Recipe: $title**")
                    if (meta.isNotBlank()) append(" ($meta)")
                    append("\n")
                    if (ingredients.isNotEmpty()) {
                        append("**Ingredients:** ${ingredients.take(10).joinToString(", ")}\n")
                    }
                    if (shortSteps.isNotBlank()) {
                        append("**Method:** $shortSteps")
                    }
                }.trim()
            } catch (_: Exception) {
                null
            }
        }

        fun parseOpenLibrarySearch(jsonStr: String, topic: String): String? {
            return try {
                val docs = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonArray("docs") ?: return null
                val lines = mutableListOf<String>()
                for (el in docs) {
                    val obj = el.asJsonObject
                    val title = obj.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: continue
                    val author = obj.getAsJsonArray("author_name")?.firstOrNull()?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                    val year = obj.get("first_publish_year")?.takeIf { !it.isJsonNull }?.asInt
                    val pages = obj.get("number_of_pages_median")?.takeIf { !it.isJsonNull }?.asInt
                    val line = buildString {
                        append("• **$title**")
                        if (author.isNotBlank()) append(" by $author")
                        if (year != null) append(" ($year)")
                        if (pages != null) append(" • ~$pages pages")
                    }
                    lines.add(line)
                    if (lines.size >= 4) break
                }
                if (lines.isEmpty()) null else "**Books matching '${toDisplayTitle(topic)}':**\n${lines.joinToString("\n")}"
            } catch (_: Exception) {
                null
            }
        }

        fun parseTvMazeShows(jsonStr: String): String? {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonArray
                val show = arr.firstOrNull()?.asJsonObject?.getAsJsonObject("show") ?: return null
                val name = show.get("name")?.takeIf { !it.isJsonNull }?.asString ?: return null
                val status = show.get("status")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val premiered = show.get("premiered")?.takeIf { !it.isJsonNull }?.asString?.take(4).orEmpty()
                val rating = show.getAsJsonObject("rating")?.get("average")?.takeIf { !it.isJsonNull }?.asDouble
                val genres = show.getAsJsonArray("genres")?.mapNotNull { it.takeIf { g -> g.isJsonPrimitive }?.asString }?.joinToString(", ").orEmpty()
                val summary = show.get("summary")?.takeIf { !it.isJsonNull }?.asString?.replace(Regex("<[^>]+>"), " ")?.trim().orEmpty()
                buildString {
                    append("**$name**${if (premiered.isNotBlank()) " ($premiered)" else ""}\n")
                    val details = listOfNotNull(
                        rating?.let { "Rating: $it/10" },
                        genres.takeIf { it.isNotBlank() },
                        status.takeIf { it.isNotBlank() }
                    )
                    if (details.isNotEmpty()) append("• ${details.joinToString(" • ")}\n")
                    if (summary.isNotBlank()) append(VanieOnlineApiClient.trimAtSentenceBoundary(summary, 360))
                }.trim()
            } catch (_: Exception) {
                null
            }
        }

        fun parseJikanAnime(jsonStr: String): String? {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonArray("data") ?: return null
                val anime = arr.firstOrNull()?.asJsonObject ?: return null
                val title = anime.get("title")?.takeIf { !it.isJsonNull }?.asString ?: return null
                val score = anime.get("score")?.takeIf { !it.isJsonNull }?.asDouble
                val eps = anime.get("episodes")?.takeIf { !it.isJsonNull }?.asInt
                val status = anime.get("status")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val synopsis = anime.get("synopsis")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                buildString {
                    append("**$title**\n")
                    val meta = listOfNotNull(
                        score?.let { "Score: $it/10" },
                        eps?.let { "$it episodes" },
                        status.takeIf { it.isNotBlank() }
                    )
                    if (meta.isNotEmpty()) append("• ${meta.joinToString(" • ")}\n")
                    if (synopsis.isNotBlank()) append(VanieOnlineApiClient.trimAtSentenceBoundary(synopsis, 360))
                }.trim()
            } catch (_: Exception) {
                null
            }
        }

        fun parseItunesSearch(jsonStr: String, query: String): String? {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonArray("results") ?: return null
                val lines = mutableListOf<String>()
                for (el in arr) {
                    val obj = el.asJsonObject
                    val title = obj.get("trackName")?.takeIf { !it.isJsonNull }?.asString
                        ?: obj.get("collectionName")?.takeIf { !it.isJsonNull }?.asString
                        ?: continue
                    val artist = obj.get("artistName")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                    val kind = obj.get("kind")?.takeIf { !it.isJsonNull }?.asString?.replace("-", " ").orEmpty()
                    val genre = obj.get("primaryGenreName")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                    val year = obj.get("releaseDate")?.takeIf { !it.isJsonNull }?.asString?.take(4).orEmpty()
                    val meta = listOf(artist, kind, genre, year).filter { it.isNotBlank() }.joinToString(" • ")
                    lines.add("• **$title**${if (meta.isNotBlank()) " — $meta" else ""}")
                    if (lines.size >= 4) break
                }
                if (lines.isEmpty()) null else "**Media results for '${toDisplayTitle(query)}':**\n${lines.joinToString("\n")}"
            } catch (_: Exception) {
                null
            }
        }

        fun parseIssTelemetry(jsonStr: String): String? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val lat = obj.get("latitude")?.asDouble ?: return null
                val lon = obj.get("longitude")?.asDouble ?: return null
                val alt = obj.get("altitude")?.asDouble
                val vel = obj.get("velocity")?.asDouble
                val vis = obj.get("visibility")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val latDir = if (lat >= 0) "N" else "S"
                val lonDir = if (lon >= 0) "E" else "W"
                buildString {
                    append("**International Space Station (ISS) Live Telemetry:**\n")
                    append("• Position: **${String.format(Locale.US, "%.2f", abs(lat))}°$latDir, ${String.format(Locale.US, "%.2f", abs(lon))}°$lonDir**\n")
                    if (alt != null) append("• Altitude: **${String.format(Locale.US, "%.1f", alt)} km**\n")
                    if (vel != null) append("• Speed: **${NumberFormat.getNumberInstance(Locale.US).format(vel.toLong())} km/h**\n")
                    if (vis.isNotBlank()) append("• Illumination: ${vis.replaceFirstChar { it.uppercase() }}")
                }.trim()
            } catch (_: Exception) {
                null
            }
        }

        fun parseWikipediaOnThisDay(jsonStr: String, dateLabel: String): String? {
            return try {
                val events = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonArray("events") ?: return null
                val lines = mutableListOf<String>()
                for (el in events) {
                    val obj = el.asJsonObject
                    val year = obj.get("year")?.takeIf { !it.isJsonNull }?.asInt ?: continue
                    val text = obj.get("text")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: continue
                    lines.add("• **$year**: $text")
                    if (lines.size >= 5) break
                }
                if (lines.isEmpty()) null else "**Today in History ($dateLabel):**\n${lines.joinToString("\n")}"
            } catch (_: Exception) {
                null
            }
        }

        fun parseOpenAlexWorks(jsonStr: String, topic: String): String? {
            return try {
                val arr = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonArray("results") ?: return null
                val lines = mutableListOf<String>()
                for (el in arr) {
                    val obj = el.asJsonObject
                    val title = obj.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: continue
                    val year = obj.get("publication_year")?.takeIf { !it.isJsonNull }?.asInt
                    val cited = obj.get("cited_by_count")?.takeIf { !it.isJsonNull }?.asInt
                    val authors = obj.getAsJsonArray("authorships")
                        ?.mapNotNull { a -> a.asJsonObject.getAsJsonObject("author")?.get("display_name")?.takeIf { !it.isJsonNull }?.asString }
                        ?.take(2)
                        ?.joinToString(", ")
                        .orEmpty()
                    val meta = listOfNotNull(
                        authors.takeIf { it.isNotBlank() },
                        year?.toString(),
                        cited?.let { "$it citations" }
                    ).joinToString(" • ")
                    lines.add("• **$title**${if (meta.isNotBlank()) " ($meta)" else ""}")
                    if (lines.size >= 4) break
                }
                if (lines.isEmpty()) null else "**Research Papers on '${toDisplayTitle(topic)}':**\n${lines.joinToString("\n")}"
            } catch (_: Exception) {
                null
            }
        }

        fun parseArxivAtomFeed(xmlStr: String, topic: String): String? {
            val entryRegex = Regex("(?is)<entry>(.*?)</entry>")
            val titleRegex = Regex("(?is)<title>(.*?)</title>")
            val sumRegex = Regex("(?is)<summary>(.*?)</summary>")
            val lines = mutableListOf<String>()
            for (m in entryRegex.findAll(xmlStr)) {
                val block = m.groupValues[1]
                val title = titleRegex.find(block)?.groupValues?.getOrNull(1)?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
                if (title.isBlank()) continue
                val summary = sumRegex.find(block)?.groupValues?.getOrNull(1)?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
                val shortSum = VanieOnlineApiClient.trimAtSentenceBoundary(summary, 140)
                lines.add("• **$title**${if (shortSum.isNotBlank()) "\n  $shortSum" else ""}")
                if (lines.size >= 3) break
            }
            return if (lines.isEmpty()) null else "**arXiv Papers on '${toDisplayTitle(topic)}':**\n${lines.joinToString("\n")}"
        }

        fun parsePypiPackage(jsonStr: String): String? {
            return try {
                val info = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonObject("info") ?: return null
                val name = info.get("name")?.takeIf { !it.isJsonNull }?.asString ?: return null
                val ver = info.get("version")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val summary = info.get("summary")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val license = info.get("license")?.takeIf { !it.isJsonNull }?.asString?.take(40).orEmpty()
                buildString {
                    append("**PyPI Package: `$name`**")
                    if (ver.isNotBlank()) append(" (v$ver)")
                    append("\n")
                    if (summary.isNotBlank()) append("• $summary\n")
                    if (license.isNotBlank()) append("• License: $license")
                }.trim()
            } catch (_: Exception) {
                null
            }
        }

        fun parseNpmPackage(jsonStr: String): String? {
            return try {
                val obj = JsonParser.parseString(jsonStr).asJsonObject
                val name = obj.get("name")?.takeIf { !it.isJsonNull }?.asString ?: return null
                val ver = obj.get("version")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val desc = obj.get("description")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                buildString {
                    append("**npm Package: `$name`**")
                    if (ver.isNotBlank()) append(" (v$ver)")
                    append("\n")
                    if (desc.isNotBlank()) append("• $desc")
                }.trim()
            } catch (_: Exception) {
                null
            }
        }

        fun parseGitHubRepoSearch(jsonStr: String, query: String): String? {
            return try {
                val items = JsonParser.parseString(jsonStr).asJsonObject.getAsJsonArray("items") ?: return null
                val lines = mutableListOf<String>()
                for (el in items) {
                    val obj = el.asJsonObject
                    val fullName = obj.get("full_name")?.takeIf { !it.isJsonNull }?.asString ?: continue
                    val stars = obj.get("stargazers_count")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                    val lang = obj.get("language")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                    val desc = obj.get("description")?.takeIf { !it.isJsonNull }?.asString?.take(110).orEmpty()
                    val meta = listOfNotNull("${formatCompactNumber(stars.toDouble())} stars", lang.takeIf { it.isNotBlank() }).joinToString(" • ")
                    lines.add("• **$fullName** ($meta)${if (desc.isNotBlank()) "\n  $desc" else ""}")
                    if (lines.size >= 4) break
                }
                if (lines.isEmpty()) null else "**Top GitHub Repositories (${toDisplayTitle(query)}):**\n${lines.joinToString("\n")}"
            } catch (_: Exception) {
                null
            }
        }

        fun parseJinaReaderBody(rawText: String, targetUrl: String): String? {
            val lines = rawText.lines().map { it.trim() }
            val titleLine = lines.firstOrNull { it.startsWith("Title:", ignoreCase = true) }
                ?.substringAfter(":")?.trim().orEmpty()
            val bodyStartIdx = lines.indexOfFirst { it.startsWith("Markdown Content:", ignoreCase = true) }
            val bodyLines = if (bodyStartIdx >= 0) {
                lines.drop(bodyStartIdx + 1)
            } else {
                lines.filterNot {
                    it.startsWith("URL Source:", ignoreCase = true) ||
                        it.startsWith("Title:", ignoreCase = true) ||
                        it.startsWith("Published Time:", ignoreCase = true)
                }
            }
            val cleanedBody = bodyLines
                .filter { it.isNotBlank() && !it.startsWith("![") && !it.startsWith("===") && !it.startsWith("---") }
                .joinToString(" ")
                .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleanedBody.isBlank() && titleLine.isBlank()) return null

            val host = VanieOnlineApiClient.extractDomainHostLabel(targetUrl)
            val snippet = VanieOnlineApiClient.trimAtSentenceBoundary(cleanedBody, 700)
            return buildString {
                append("**Webpage Content (`$host`):**\n")
                if (titleLine.isNotBlank()) append("**$titleLine**\n")
                if (snippet.isNotBlank()) append(snippet)
            }.trim()
        }

        private fun formatExternalSearchForUser(res: WebSearchApiResponse): String {
            return buildString {
                if (res.directAnswer.isNotBlank()) {
                    append(VanieOnlineApiClient.trimAtSentenceBoundary(res.directAnswer, 520))
                }
                if (res.snippets.isNotEmpty()) {
                    if (isNotEmpty()) append("\n\n")
                    res.snippets.take(3).forEachIndexed { idx, item ->
                        if (idx > 0) append("\n")
                        val src = if (item.sourceName.isNotBlank()) " (${item.sourceName})" else ""
                        val body = VanieOnlineApiClient.trimAtSentenceBoundary(item.snippet, 160)
                        append("• **${item.title}**$src")
                        if (body.isNotBlank()) append(": $body")
                    }
                }
                append("\n\n*Source: ${res.providerLabel}*")
            }.trim()
        }

        private fun formatExternalSearchForLlm(res: WebSearchApiResponse): String {
            return buildString {
                append("Live Web Search (${res.providerLabel}):\n")
                if (res.directAnswer.isNotBlank()) {
                    append("Direct Summary: ${res.directAnswer}\n")
                }
                res.snippets.take(5).forEach { s ->
                    val src = if (s.sourceName.isNotBlank()) " [${s.sourceName}]" else ""
                    append("- ${s.title}$src: ${s.snippet.take(280)}\n")
                }
            }.trim()
        }

        private fun extractPackageName(lower: String, stripWords: Set<String>): String {
            return lower.split(Regex("\\s+"))
                .filter { it.isNotBlank() && it !in stripWords }
                .firstOrNull()
                ?.replace(Regex("[^a-z0-9._-]"), "")
                .orEmpty()
        }

        private fun decodeXmlEntities(raw: String): String {
            return raw
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        private fun toDisplayTitle(raw: String): String {
            return raw.trim().split(Regex("\\s+")).joinToString(" ") { w ->
                w.replaceFirstChar { it.uppercase(Locale.US) }
            }
        }

        private fun formatDecimalPrice(value: Double): String {
            return when {
                value >= 100 -> String.format(Locale.US, "%,.2f", value)
                value >= 1 -> String.format(Locale.US, "%.2f", value)
                else -> String.format(Locale.US, "%.5f", value)
            }
        }

        private fun formatCompactNumber(value: Double): String {
            return when {
                value >= 1_000_000_000_000.0 -> String.format(Locale.US, "%.2fT", value / 1_000_000_000_000.0)
                value >= 1_000_000_000.0 -> String.format(Locale.US, "%.2fB", value / 1_000_000_000.0)
                value >= 1_000_000.0 -> String.format(Locale.US, "%.2fM", value / 1_000_000.0)
                value >= 1_000.0 -> String.format(Locale.US, "%.1fK", value / 1_000.0)
                else -> value.toLong().toString()
            }
        }
    }
}
