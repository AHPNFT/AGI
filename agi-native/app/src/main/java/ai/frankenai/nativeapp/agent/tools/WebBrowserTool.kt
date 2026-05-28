package ai.frankenai.nativeapp.agent.tools

import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object WebBrowserTool {

    private const val TAG = "WebBrowser"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private suspend fun executeOnIo(block: () -> ToolResult): ToolResult {
        return try {
            withContext(Dispatchers.IO) { block() }
        } catch (e: Exception) {
            val errorMsg = e.message ?: e.javaClass.simpleName
            RuntimeLogger.e(TAG, "IO execution error: $errorMsg", e)
            ToolResult.Error("Network operation failed: $errorMsg")
        }
    }

    suspend fun webSearch(query: String, numResults: Int = 8): ToolResult {
        return executeOnIo {
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val url = "https://www.google.com/search?q=$encoded&num=${numResults.coerceIn(1, 10)}&hl=zh-CN"

                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .build()

                val response = client.newCall(request).execute()
                if (!response.isSuccessful) {
                    response.close()
                    return@executeOnIo ToolResult.Error("Search request failed: HTTP ${response.code}")
                }

                val html = response.body?.string() ?: return@executeOnIo ToolResult.Error("Empty response body")
                response.close()

                val results = parseGoogleSearchResults(html)
                if (results.isEmpty()) {
                    val bingResults = tryBingSearchSync(query, numResults)
                    if (bingResults.isNotEmpty()) {
                        RuntimeLogger.i(TAG, "Google returned no results, Bing fallback found ${bingResults.size}")
                        return@executeOnIo ToolResult.Success(formatSearchResults(bingResults, query))
                    }
                    return@executeOnIo ToolResult.Error("No search results found for: $query")
                }

                RuntimeLogger.i(TAG, "Web search for '$query' returned ${results.size} results")
                ToolResult.Success(formatSearchResults(results, query))
            } catch (e: Exception) {
                val errorMsg = e.message ?: e.javaClass.simpleName
                RuntimeLogger.e(TAG, "Web search error: $errorMsg", e)
                ToolResult.Error("Web search failed: $errorMsg. This may be due to network restrictions. Try using a different search engine or check network connection.")
            }
        }
    }

    private fun tryBingSearchSync(query: String, numResults: Int): List<SearchResult> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.bing.com/search?q=$encoded&count=${numResults.coerceIn(1, 10)}&setlang=zh-CN"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                response.close()
                return emptyList()
            }

            val html = response.body?.string() ?: run { response.close(); return emptyList() }
            response.close()
            parseBingSearchResults(html)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun webFetch(url: String, maxLength: Int = 8000): ToolResult {
        return executeOnIo {
            try {
                val safeUrl = if (url.startsWith("http")) url else "https://$url"

                val request = Request.Builder()
                    .url(safeUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .build()

                val response = client.newCall(request).execute()
                if (!response.isSuccessful) {
                    response.close()
                    return@executeOnIo ToolResult.Error("Fetch failed: HTTP ${response.code} for $safeUrl")
                }

                val contentType = response.header("Content-Type", "") ?: ""
                val html = response.body?.string() ?: run { response.close(); return@executeOnIo ToolResult.Error("Empty response") }
                response.close()

                if (contentType.contains("json", ignoreCase = true)) {
                    val trimmed = html.take(maxLength)
                    return@executeOnIo ToolResult.Success("URL: $safeUrl\nContent-Type: $contentType\n\n$trimmed")
                }

                val extracted = extractContentFromHtml(html)
                val title = extractTitle(html)
                val content = extracted.take(maxLength)

                RuntimeLogger.i(TAG, "Fetched $safeUrl: title='$title', content length=${content.length}")
                ToolResult.Success(buildString {
                    append("URL: $safeUrl\n")
                    append("Title: $title\n")
                    append("Content-Length: ${extracted.length} chars\n\n")
                    append(content)
                    if (extracted.length > maxLength) {
                        append("\n\n[... truncated, total ${extracted.length} chars ...]")
                    }
                })
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Web fetch error for $url: ${e.message}")
                ToolResult.Error("Web fetch error: ${e.message}")
            }
        }
    }

    suspend fun webSearchAndFetch(query: String, numResults: Int = 3, fetchLength: Int = 3000): ToolResult {
        val searchResult = webSearch(query, numResults)
        if (searchResult is ToolResult.Error) return searchResult

        val searchMessage = (searchResult as ToolResult.Success).message
        val urls = extractUrlsFromSearchResults(searchMessage)

        if (urls.isEmpty()) {
            return ToolResult.Success("$searchMessage\n\n(No URLs to fetch)")
        }

        val fetchResults = StringBuilder()
        fetchResults.append(searchMessage)
        fetchResults.append("\n\n=== FETCHED CONTENT ===\n")

        var fetched = 0
        for (url in urls.take(2)) {
            val fetchResult = webFetch(url, fetchLength)
            if (fetchResult is ToolResult.Success) {
                fetchResults.append("\n--- $url ---\n")
                fetchResults.append(fetchResult.message)
                fetchResults.append("\n")
                fetched++
            }
        }

        if (fetched == 0) {
            fetchResults.append("(Could not fetch any pages)")
        }

        return ToolResult.Success(fetchResults.toString())
    }

    private data class SearchResult(
        val title: String,
        val url: String,
        val snippet: String
    )

    private fun parseGoogleSearchResults(html: String): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        try {
            var pos = 0
            val h3Pattern = Regex("""<h3[^>]*>(.*?)</h3>""", RegexOption.DOT_MATCHES_ALL)
            val hrefPattern = Regex("""href="(/url\?q=([^"&]+)|(/search\?[^"]*?q=([^"&]+))|((https?://[^"&]+)))""")
            val snippetPattern = Regex("""<span[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)

            val divBlocks = Regex("""<div[^>]*class="[^"]*BNeawe[^"]*"[^>]*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(html).toList()

            val h3Matches = h3Pattern.findAll(html).toList()

            for (h3Match in h3Matches) {
                val title = stripTags(h3Match.groupValues[1]).trim()
                if (title.isEmpty()) continue

                val beforeH3 = html.substring(maxOf(0, h3Match.range.first - 500), h3Match.range.first)
                val hrefMatch = hrefPattern.findAll(beforeH3).lastOrNull() ?: continue

                val linkUrl = when {
                    hrefMatch.groupValues[2].isNotEmpty() -> hrefMatch.groupValues[2]
                    hrefMatch.groupValues[4].isNotEmpty() -> hrefMatch.groupValues[4]
                    hrefMatch.groupValues[5].isNotEmpty() -> hrefMatch.groupValues[5]
                    else -> continue
                }

                if (linkUrl.startsWith("/") || linkUrl.contains("google.com")) continue

                val afterH3 = html.substring(h3Match.range.last, minOf(html.length, h3Match.range.last + 500))
                val snippetDivs = divBlocks.filter { it.range.first > h3Match.range.last && it.range.first < h3Match.range.last + 500 }
                val snippet = if (snippetDivs.isNotEmpty()) {
                    stripTags(snippetDivs.first().groupValues[1]).trim()
                } else {
                    val spanSnippets = snippetPattern.findAll(afterH3).map { stripTags(it.groupValues[1]).trim() }
                        .filter { it.length > 20 }.firstOrNull() ?: ""
                    spanSnippets
                }

                results.add(SearchResult(title, linkUrl, snippet))
                if (results.size >= 10) break
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Google parse error: ${e.message}")
        }
        return results
    }

    private fun parseBingSearchResults(html: String): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        try {
            val liPattern = Regex("""<li class="b_algo">(.*?)</li>""", RegexOption.DOT_MATCHES_ALL)
            for (match in liPattern.findAll(html)) {
                val block = match.groupValues[1]
                val titleMatch = Regex("""<a[^>]*href="(https?://[^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
                    .find(block) ?: continue
                val url = titleMatch.groupValues[1]
                val title = stripTags(titleMatch.groupValues[2]).trim()
                if (title.isEmpty() || url.contains("bing.com") || url.contains("microsoft.com")) continue

                val snippetMatch = Regex("""<p[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL).find(block)
                val snippet = snippetMatch?.let { stripTags(it.groupValues[1]).trim() } ?: ""

                results.add(SearchResult(title, url, snippet))
                if (results.size >= 10) break
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Bing parse error: ${e.message}")
        }
        return results
    }

    private fun extractTitle(html: String): String {
        val titleMatch = Regex("""<title[^>]*>(.*?)</title>""", RegexOption.DOT_MATCHES_ALL).find(html)
        return titleMatch?.let { stripTags(it.groupValues[1]).trim() } ?: "(no title)"
    }

    private fun extractContentFromHtml(html: String): String {
        var content = html

        val headPattern = Regex("""<head[^>]*>.*?</head>""", RegexOption.DOT_MATCHES_ALL)
        content = headPattern.replace(content, "")

        val scriptPattern = Regex("""<script[^>]*>.*?</script>""", RegexOption.DOT_MATCHES_ALL)
        content = scriptPattern.replace(content, "")

        val stylePattern = Regex("""<style[^>]*>.*?</style>""", RegexOption.DOT_MATCHES_ALL)
        content = stylePattern.replace(content, "")

        val navPattern = Regex("""<nav[^>]*>.*?</nav>""", RegexOption.DOT_MATCHES_ALL)
        content = navPattern.replace(content, "")

        val footerPattern = Regex("""<footer[^>]*>.*?</footer>""", RegexOption.DOT_MATCHES_ALL)
        content = footerPattern.replace(content, "")

        val svgPattern = Regex("""<svg[^>]*>.*?</svg>""", RegexOption.DOT_MATCHES_ALL)
        content = svgPattern.replace(content, "")

        val noscriptPattern = Regex("""<noscript[^>]*>.*?</noscript>""", RegexOption.DOT_MATCHES_ALL)
        content = noscriptPattern.replace(content, "")

        content = content.replace(Regex("""<br\s*/?>"""), "\n")
        content = content.replace(Regex("""</p>"""), "\n")
        content = content.replace(Regex("""</div>"""), "\n")
        content = content.replace(Regex("""</li>"""), "\n")
        content = content.replace(Regex("""</h[1-6]>"""), "\n")
        content = content.replace(Regex("""<hr\s*/?>"""), "\n---\n")

        content = stripTags(content)

        content = content.replace(Regex("""&nbsp;"""), " ")
        content = content.replace(Regex("""&amp;"""), "&")
        content = content.replace(Regex("""&lt;"""), "<")
        content = content.replace(Regex("""&gt;"""), ">")
        content = content.replace(Regex("""&quot;"""), "\"")
        content = content.replace(Regex("""&#(\d+);""")) { match ->
            match.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: match.value
        }
        content = content.replace(Regex("""&#x([0-9a-fA-F]+);""")) { match ->
            match.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: match.value
        }

        content = content.replace(Regex("""\n{3,}"""), "\n\n")
        content = content.trim()

        return content
    }

    private fun stripTags(html: String): String {
        return html.replace(Regex("""<[^>]+>"""), "")
    }

    private fun formatSearchResults(results: List<SearchResult>, query: String): String {
        return buildString {
            appendLine("Search results for: $query")
            appendLine("Found ${results.size} results\n")
            for ((i, r) in results.withIndex()) {
                appendLine("${i + 1}. ${r.title}")
                appendLine("   URL: ${r.url}")
                if (r.snippet.isNotEmpty()) {
                    appendLine("   ${r.snippet}")
                }
                appendLine()
            }
        }
    }

    private fun extractUrlsFromSearchResults(searchMessage: String): List<String> {
        val urlPattern = Regex("""URL:\s*(https?://\S+)""")
        return urlPattern.findAll(searchMessage).map { it.groupValues[1] }.toList()
    }
}
