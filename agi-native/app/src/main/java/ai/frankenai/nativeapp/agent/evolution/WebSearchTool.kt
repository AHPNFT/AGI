package ai.frankenai.nativeapp.agent.evolution

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object WebSearchTool {
    private const val TAG = "WebSearch"
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    data class SearchResult(
        val title: String,
        val url: String,
        val snippet: String,
        val source: String
    )

    suspend fun searchWeb(
        context: Context,
        query: String,
        maxResults: Int = 10,
        language: String = "zh-CN"
    ): List<SearchResult> {
        return withContext(Dispatchers.IO) {
            try {
                val results = mutableListOf<SearchResult>()

                val googleResults = searchGoogle(query, maxResults / 2, language)
                results.addAll(googleResults)

                if (results.size < maxResults) {
                    val baiduResults = searchBaidu(query, maxResults - results.size, language)
                    results.addAll(baiduResults)
                }

                if (results.size < maxResults) {
                    val bingResults = searchBing(query, maxResults - results.size, language)
                    results.addAll(bingResults)
                }

                results.distinctBy { it.url }.take(maxResults)
            } catch (e: Exception) {
                Log.e(TAG, "Search failed", e)
                emptyList()
            }
        }
    }

    suspend fun searchAndSummarize(
        context: Context,
        query: String,
        maxResults: Int = 5
    ): String {
        return withContext(Dispatchers.IO) {
            try {
                val results = searchWeb(context, query, maxResults)

                if (results.isEmpty()) {
                    return@withContext "No search results found for: $query"
                }

                val summary = StringBuilder()
                summary.appendLine("Search Results for: $query")
                summary.appendLine("Found ${results.size} results")
                summary.appendLine()

                results.forEachIndexed { index, result ->
                    summary.appendLine("${index + 1}. ${result.title}")
                    summary.appendLine("   Source: ${result.source}")
                    summary.appendLine("   ${result.snippet}")
                    summary.appendLine("   URL: ${result.url}")
                    summary.appendLine()
                }

                summary.toString()
            } catch (e: Exception) {
                Log.e(TAG, "Search and summarize failed", e)
                "Search failed: ${e.message}"
            }
        }
    }

    suspend fun fetchWebPage(context: Context, url: String): String {
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) frankenAI-Agent/1.0")
                    .build()

                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    val html = response.body?.string() ?: ""
                    extractTextFromHtml(html)
                } else {
                    "Failed to fetch page: HTTP ${response.code}"
                }
            } catch (e: Exception) {
                Log.e(TAG, "Fetch page failed", e)
                "Fetch failed: ${e.message}"
            }
        }
    }

    private fun searchGoogle(query: String, maxResults: Int, language: String): List<SearchResult> {
        return try {
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.google.com/search?q=$encodedQuery&num=$maxResults&hl=$language"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()

            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val html = response.body?.string() ?: ""
                parseGoogleResults(html, maxResults)
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.d(TAG, "Google search failed: ${e.message}")
            emptyList()
        }
    }

    private fun searchBaidu(query: String, maxResults: Int, language: String): List<SearchResult> {
        return try {
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.baidu.com/s?wd=$encodedQuery&rn=$maxResults"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()

            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val html = response.body?.string() ?: ""
                parseBaiduResults(html, maxResults)
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.d(TAG, "Baidu search failed: ${e.message}")
            emptyList()
        }
    }

    private fun searchBing(query: String, maxResults: Int, language: String): List<SearchResult> {
        return try {
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.bing.com/search?q=$encodedQuery&count=$maxResults&setlang=$language"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()

            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val html = response.body?.string() ?: ""
                parseBingResults(html, maxResults)
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.d(TAG, "Bing search failed: ${e.message}")
            emptyList()
        }
    }

    private fun parseGoogleResults(html: String, maxResults: Int): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        try {
            val titlePattern = Regex("<h3[^>]*>(.*?)</h3>")
            val linkPattern = Regex("<a[^>]*href=\"(https?://[^\"]+)\"[^>]*>")
            val snippetPattern = Regex("<span[^>]*class=\"[^\"]*aCOpRe[^\"]*\"[^>]*>(.*?)</span>")

            val titles = titlePattern.findAll(html).map { it.groupValues[1].replace(Regex("<[^>]+>"), "") }.toList()
            val links = linkPattern.findAll(html).map { it.groupValues[1] }.filter { it.contains("url?q=") || it.startsWith("http") }.toList()
            val snippets = snippetPattern.findAll(html).map { it.groupValues[1].replace(Regex("<[^>]+>"), "") }.toList()

            for (i in 0 until minOf(titles.size, links.size, maxResults)) {
                results.add(
                    SearchResult(
                        title = titles.getOrElse(i) { "" },
                        url = links.getOrElse(i) { "" }.let { link ->
                            if (link.contains("url?q=")) {
                                link.substringAfter("url?q=").substringBefore("&")
                            } else {
                                link
                            }
                        },
                        snippet = snippets.getOrElse(i) { "" },
                        source = "Google"
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Parse Google results failed", e)
        }
        return results
    }

    private fun parseBaiduResults(html: String, maxResults: Int): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        try {
            val resultPattern = Regex("<div[^>]*class=\"result[^\"]*\"[^>]*>(.*?)</div>", RegexOption.DOT_MATCHES_ALL)
            val titlePattern = Regex("<h3[^>]*>(.*?)</h3>")
            val linkPattern = Regex("<a[^>]*href=\"(https?://[^\"]+)\"[^>]*>")
            val snippetPattern = Regex("<div[^>]*class=\"c-abstract[^\"]*\"[^>]*>(.*?)</div>")

            val titles = titlePattern.findAll(html).map { it.groupValues[1].replace(Regex("<[^>]+>"), "") }.toList()
            val links = linkPattern.findAll(html).map { it.groupValues[1] }.filter { it.startsWith("http") }.toList()
            val snippets = snippetPattern.findAll(html).map { it.groupValues[1].replace(Regex("<[^>]+>"), "") }.toList()

            for (i in 0 until minOf(titles.size, links.size, maxResults)) {
                results.add(
                    SearchResult(
                        title = titles.getOrElse(i) { "" },
                        url = links.getOrElse(i) { "" },
                        snippet = snippets.getOrElse(i) { "" },
                        source = "Baidu"
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Parse Baidu results failed", e)
        }
        return results
    }

    private fun parseBingResults(html: String, maxResults: Int): List<SearchResult> {
        val results = mutableListOf<SearchResult>()
        try {
            val titlePattern = Regex("<h2[^>]*>(.*?)</h2>")
            val linkPattern = Regex("<a[^>]*href=\"(https?://[^\"]+)\"[^>]*>")
            val snippetPattern = Regex("<div[^>]*class=\"b_caption\"[^>]*>.*?<p[^>]*>(.*?)</p>", RegexOption.DOT_MATCHES_ALL)

            val titles = titlePattern.findAll(html).map { it.groupValues[1].replace(Regex("<[^>]+>"), "") }.toList()
            val links = linkPattern.findAll(html).map { it.groupValues[1] }.filter { it.startsWith("http") }.toList()
            val snippets = snippetPattern.findAll(html).map { it.groupValues[1].replace(Regex("<[^>]+>"), "") }.toList()

            for (i in 0 until minOf(titles.size, links.size, maxResults)) {
                results.add(
                    SearchResult(
                        title = titles.getOrElse(i) { "" },
                        url = links.getOrElse(i) { "" },
                        snippet = snippets.getOrElse(i) { "" },
                        source = "Bing"
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Parse Bing results failed", e)
        }
        return results
    }

    private fun extractTextFromHtml(html: String): String {
        return try {
            val text = html
                .replace(Regex("<script[^>]*>.*?</script>", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("<style[^>]*>.*?</style>", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            if (text.length > 5000) {
                text.substring(0, 5000) + "..."
            } else {
                text
            }
        } catch (e: Exception) {
            "Failed to extract text from HTML"
        }
    }
}
