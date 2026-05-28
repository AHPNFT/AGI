package ai.frankenai.desktop.agent.market

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.contentOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

@Serializable
data class MarketItem(
    val id: String,
    val name: String,
    val description: String,
    val htmlUrl: String = "",
    val stars: Int = 0,
    val owner: String = "",
    val language: String = "",
    val topics: List<String> = emptyList(),
    val itemType: String = "skill"
)

class MarketSearchService {

    suspend fun searchGitHub(query: String, limit: Int = 20): List<MarketItem> = withContext(Dispatchers.IO) {
        try {
            val encodedQuery = URLEncoder.encode("$query agi skill OR mcp OR agent", "UTF-8")
            val url = URL("https://api.github.com/search/repositories?q=$encodedQuery&sort=stars&per_page=$limit")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.setRequestProperty("Accept", "application/vnd.github.v3+json")

            if (conn.responseCode != 200) {
                RuntimeLogger.w(TAG, "GitHub search failed: HTTP ${conn.responseCode}")
                return@withContext emptyList()
            }

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val json = Json { ignoreUnknownKeys = true }
            val root = json.parseToJsonElement(body).jsonObject
            val items = root["items"]?.jsonArray ?: return@withContext emptyList()

            items.mapNotNull { item ->
                try {
                    val obj = item.jsonObject
                    MarketItem(
                        id = obj["id"].toString(),
                        name = obj["name"]?.jsonPrimitive?.content ?: "",
                        description = obj["description"]?.jsonPrimitive?.content ?: "",
                        htmlUrl = obj["html_url"]?.jsonPrimitive?.content ?: "",
                        stars = obj["stargazers_count"]?.jsonPrimitive?.intOrNull ?: 0,
                        owner = obj["owner"]?.jsonObject?.get("login")?.jsonPrimitive?.content ?: "",
                        language = obj["language"]?.jsonPrimitive?.content ?: "",
                        topics = obj["topics"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
                        itemType = detectItemType(obj)
                    )
                } catch (_: Exception) { null }
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Market search failed: ${e.message}")
            emptyList()
        }
    }

    private fun detectItemType(repo: kotlinx.serialization.json.JsonObject): String {
        val name = repo["name"]?.jsonPrimitive?.content?.lowercase() ?: ""
        val desc = repo["description"]?.jsonPrimitive?.content?.lowercase() ?: ""
        val topics = repo["topics"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull?.lowercase() } ?: emptyList()

        return when {
            "mcp" in name || "mcp" in desc || "mcp-server" in topics -> "mcp"
            "agent" in name || "agent" in desc || "agent" in topics -> "agent"
            "skill" in name || "skill" in desc || "skill" in topics -> "skill"
            else -> "skill"
        }
    }

    companion object {
        private const val TAG = "MarketSearch"
    }
}
