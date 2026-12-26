package com.example.qldcourtalert

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class SearchMatch(
    val listTitle: String,
    val pdfUrl: String,
    val matchingLine: String,
    val matchedQuery: String = "",
    val matchedLocation: String = ""
)

data class SearchResult(
    val totalPdfsScanned: Int,
    val totalHtmlScanned: Int,
    val failedDownloads: Int,
    val matches: List<SearchMatch>,
    val totalSearchesRun: Int = 1
)

enum class ListType {
    PDF,
    HTML
}

private data class FetchedList(
    val type: ListType,
    val text: String
)

class CourtListSearcher(private val context: Context) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun searchDailyLists(fullName: String, location: String): SearchResult {
        require(fullName.isNotBlank()) { "Full name is required." }
        require(location.isNotBlank()) { "Location is required." }
        return searchDailyListsBatch(
            listOf(
                SavedSearch(
                    id = "single",
                    fullName = fullName.trim(),
                    location = location.trim(),
                    enabled = true
                )
            )
        )
    }

    suspend fun searchDailyListsBatch(searches: List<SavedSearch>): SearchResult =
        withContext(Dispatchers.IO) {
            val activeSearches = searches.filter {
                it.enabled && it.fullName.isNotBlank() && it.location.isNotBlank()
            }
            require(activeSearches.isNotEmpty()) {
                "At least one active search with full name and location is required."
            }

            PDFBoxResourceLoader.init(context.applicationContext)

            val allLinks = fetchLawListLinks()
            // Filter links once to those relevant to at least one saved search, avoiding duplicate downloads.
            val relevantLinks = allLinks.mapNotNull { (title, url) ->
                val targetSearches = activeSearches.filter { search ->
                    matchesLocationFilter(title, url, search.location)
                }
                if (targetSearches.isNotEmpty()) Triple(title, url, targetSearches) else null
            }

            val semaphore = Semaphore(permits = 6)

            var pdfCount = 0
            var htmlCount = 0
            var failedCount = 0
            val countLock = Any()

            val matches = coroutineScope {
                relevantLinks.map { (title, url, targetSearches) ->
                    async {
                        semaphore.withPermit {
                            try {
                                val fetched = downloadAndExtractListText(url)
                                if (fetched == null) {
                                    synchronized(countLock) { failedCount++ }
                                    return@withPermit emptyList()
                                }
                                synchronized(countLock) {
                                    when (fetched.type) {
                                        ListType.PDF -> pdfCount++
                                        ListType.HTML -> htmlCount++
                                    }
                                }
                                targetSearches.mapNotNull { search ->
                                    findMatchInText(fetched.text, search.fullName)?.let { line ->
                                        SearchMatch(
                                            listTitle = title,
                                            pdfUrl = url,
                                            matchingLine = line,
                                            matchedQuery = search.fullName.trim(),
                                            matchedLocation = search.location.trim()
                                        )
                                    }
                                }
                            } catch (_: Exception) {
                                synchronized(countLock) { failedCount++ }
                                emptyList()
                            }
                        }
                    }
                }.awaitAll().flatten()
            }

            SearchResult(
                totalPdfsScanned = pdfCount,
                totalHtmlScanned = htmlCount,
                failedDownloads = failedCount,
                matches = matches,
                totalSearchesRun = activeSearches.size
            )
        }

    private fun fetchLawListLinks(): List<Pair<String, String>> {
        val (html, baseUrl) = fetchIndexHtml()

        if (html.isBlank()) return emptyList()

        val doc = Jsoup.parse(html, baseUrl)
        val seenUrls = LinkedHashSet<String>()
        val results = mutableListOf<Pair<String, String>>()

        doc.select("a[href]").forEach { anchor ->
            val absUrl = anchor.absUrl("href").trim()
            if (absUrl.isBlank() || !absUrl.startsWith("http")) return@forEach

            val lowerUrl = absUrl.lowercase()
            val isPdf = lowerUrl.endsWith(".pdf") || lowerUrl.contains("/pdf_file/")
            val isLawListSubPage = lowerUrl.contains("courts.qld.gov.au") &&
                (lowerUrl.contains("daily-law-lists/") || lowerUrl.contains("law-list")) &&
                !lowerUrl.endsWith("/daily-law-lists") &&
                !lowerUrl.endsWith("/daily-law-lists/daily-law-lists") &&
                !lowerUrl.contains("#")

            if (!isPdf && !isLawListSubPage) return@forEach
            if (!seenUrls.add(absUrl)) return@forEach

            val rawLabel = anchor.text().trim()
            val headingContext = anchor.parents()
                .firstOrNull { it.tagName() in setOf("section", "div", "article", "li") }
                ?.selectFirst("h2, h3, h4")
                ?.text()
                ?.trim()
                .orEmpty()

            val title = when {
                rawLabel.isBlank() -> headingContext.ifBlank { absUrl.substringAfterLast('/') }
                rawLabel.length < 12 && headingContext.isNotBlank() &&
                    !rawLabel.contains(headingContext, ignoreCase = true) -> "$headingContext — $rawLabel"
                else -> rawLabel
            }

            results.add(title to absUrl)
        }

        return results
    }

    /**
     * Some networks resolve courts.qld.gov.au but not www.courts.qld.gov.au
     * (and vice versa), so try the apex host first, then fall back to www.
     */
    private fun fetchIndexHtml(): Pair<String, String> {
        var lastDnsError: UnknownHostException? = null
        for (url in listOf(DAILY_LAW_LISTS_URL, DAILY_LAW_LISTS_FALLBACK_URL)) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .build()
                val html = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException(
                            "Unable to load QLD Daily Law Lists (HTTP ${response.code})."
                        )
                    }
                    response.body?.string().orEmpty()
                }
                return html to url
            } catch (e: UnknownHostException) {
                lastDnsError = e
            }
        }
        throw IllegalStateException(
            "Couldn't reach the Queensland courts website. " +
                "Check your internet connection and try again.",
            lastDnsError
        )
    }

    private fun downloadAndExtractListText(url: String): FetchedList? {
        return try {
            downloadAndExtractListTextOnce(url)
        } catch (e: UnknownHostException) {
            val alternate = alternateCourtsUrl(url) ?: throw e
            downloadAndExtractListTextOnce(alternate)
        }
    }

    private fun downloadAndExtractListTextOnce(url: String): FetchedList? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()

        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val bodyBytes = response.body?.bytes() ?: return@use null
            if (bodyBytes.isEmpty()) return@use null

            val isPdf = contentType.contains("application/pdf") ||
                url.lowercase().endsWith(".pdf") ||
                (bodyBytes.size >= 4 &&
                    bodyBytes[0] == '%'.code.toByte() &&
                    bodyBytes[1] == 'P'.code.toByte() &&
                    bodyBytes[2] == 'D'.code.toByte() &&
                    bodyBytes[3] == 'F'.code.toByte())

            if (isPdf) {
                val text = PDDocument.load(ByteArrayInputStream(bodyBytes)).use { document ->
                    PDFTextStripper().getText(document)
                }
                FetchedList(ListType.PDF, text)
            } else {
                val html = bodyBytes.toString(Charsets.UTF_8)
                val doc = Jsoup.parse(html, url)
                doc.select("script, style, nav, footer, header").remove()
                val lines = buildList {
                    doc.select("tr").forEach { row ->
                        val rowText = row.select("th, td")
                            .map { it.text().trim() }
                            .filter { it.isNotBlank() }
                            .joinToString(" | ")
                        if (rowText.isNotBlank()) add(rowText)
                    }
                    doc.select("p, li, h1, h2, h3, h4, dd").forEach { el ->
                        val t = el.text().trim()
                        if (t.isNotBlank()) add(t)
                    }
                }
                val extracted = if (lines.isNotEmpty()) lines.joinToString("\n") else doc.body().text()
                FetchedList(ListType.HTML, extracted)
            }
        }
    }

    companion object {
        // Apex host first: it resolves on networks where www does not
        // (Chrome loads courts.qld.gov.au fine on the reporter's phone).
        const val DAILY_LAW_LISTS_URL = "https://courts.qld.gov.au/daily-law-lists/daily-law-lists"
        const val DAILY_LAW_LISTS_FALLBACK_URL =
            "https://www.courts.qld.gov.au/daily-law-lists/daily-law-lists"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

        /** Swaps courts.qld.gov.au <-> www.courts.qld.gov.au, else null. */
        internal fun alternateCourtsUrl(url: String): String? = when {
            url.startsWith("https://www.courts.qld.gov.au/") ->
                "https://courts.qld.gov.au/" +
                    url.removePrefix("https://www.courts.qld.gov.au/")
            url.startsWith("https://courts.qld.gov.au/") ->
                "https://www.courts.qld.gov.au/" +
                    url.removePrefix("https://courts.qld.gov.au/")
            else -> null
        }

        internal fun matchesLocationFilter(label: String, url: String, location: String): Boolean {
            val loc = location.trim().lowercase()
            if (loc.isEmpty()) return false
            if (loc == "all" || loc == "all queensland courts" || loc == "all locations" || loc == "queensland") {
                return true
            }

            val targets = when (loc) {
                "brisbane" -> listOf("brisbane", "land court", "land-court")
                "gold coast" -> listOf("southport", "coolangatta", "beenleigh")
                "sunshine coast" -> listOf("maroochydore", "caloundra", "noosa", "nambour")
                else -> listOf(loc)
            }

            val haystack = "$label $url".lowercase()
            return targets.any { haystack.contains(it) }
        }

        internal fun findMatchInText(text: String, fullName: String): String? {
            val tokens = fullName.trim()
                .split(Regex("[\\s,]+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return null

            val tokenRegexes = tokens.map { token ->
                Regex("(?i)\\b${Regex.escape(token)}\\b")
            }

            return text.lineSequence()
                .map { it.trim().replace(Regex("\\s+"), " ") }
                .firstOrNull { line ->
                    line.isNotBlank() && tokenRegexes.all { regex -> regex.containsMatchIn(line) }
                }
        }
    }
}
