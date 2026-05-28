package ai.frankenai.nativeapp.market

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class OnlineMarketItem(
    val id: String,
    val name: String,
    val description: String,
    val htmlUrl: String,
    val stars: Int = 0,
    val owner: String = "",
    val language: String = "",
    val topics: List<String> = emptyList(),
    val source: String = "github",
    val platforms: List<String> = emptyList(),
    val itemType: String = "skill"
) {
    val isAndroidCompatible: Boolean
        get() = platforms.isEmpty() ||
                platforms.any { it.equals("android", true) || it.equals("mobile", true) || it.equals("all", true) }

    val isIosCompatible: Boolean
        get() = platforms.isEmpty() ||
                platforms.any { it.equals("ios", true) || it.equals("mobile", true) || it.equals("all", true) }

    val displayType: String
        get() = when (itemType.lowercase()) {
            "mcp", "mcp-server" -> "MCP"
            "agent" -> "Agent"
            "integration" -> "Integration"
            else -> "Skill"
        }
}

object MarketSearchService {

    private const val TAG = "MarketSearchService"
    private const val GITHUB_API = "https://api.github.com"

    fun loadBuiltinSkills(context: Context): List<OnlineMarketItem> {
        return try {
            val json = context.assets.open("openclaw/skills_catalog.json")
                .bufferedReader().use { it.readText() }
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id", "")
                val name = obj.optString("name", id)
                val desc = obj.optString("description", "")
                val version = obj.optString("version", "")
                val homepage = obj.optString("homepage", "")
                val emoji = obj.optString("emoji", "")
                val envArr = obj.optJSONArray("requiresEnv") ?: JSONArray()
                val envs = (0 until envArr.length()).map { envArr.getString(it) }
                val binsArr = obj.optJSONArray("requiresBins") ?: JSONArray()
                val bins = (0 until binsArr.length()).map { binsArr.getString(it) }

                OnlineMarketItem(
                    id = "builtin_$id",
                    name = if (emoji.isNotEmpty()) "$emoji $name" else name,
                    description = if (desc.isNotEmpty()) desc else "$name v$version",
                    htmlUrl = homepage.ifEmpty { "https://clawhub.com/skills/$id" },
                    stars = 0,
                    owner = "OpenClaw",
                    language = if (bins.contains("python3")) "Python" else "Shell",
                    topics = envs.map { it.lowercase() },
                    source = "builtin",
                    platforms = listOf("android"),
                    itemType = "skill"
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load builtin skills", e)
            emptyList()
        }
    }

    fun loadBuiltinExtensions(context: Context): List<OnlineMarketItem> {
        return try {
            val json = context.assets.open("openclaw/extensions_catalog.json")
                .bufferedReader().use { it.readText() }
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id", "")
                val name = obj.optString("name", id)
                val desc = obj.optString("description", "")
                val version = obj.optString("version", "")
                val homepage = obj.optString("homepage", "")
                val skillsArr = obj.optJSONArray("skills") ?: JSONArray()
                val skillNames = (0 until skillsArr.length()).map { j ->
                    skillsArr.getJSONObject(j).optString("name", "")
                }.filter { it.isNotEmpty() }

                OnlineMarketItem(
                    id = "builtin_ext_$id",
                    name = name,
                    description = if (desc.isNotEmpty()) desc else name,
                    htmlUrl = homepage.ifEmpty { "https://clawhub.com/extensions/$id" },
                    stars = 0,
                    owner = "OpenClaw",
                    language = "TypeScript",
                    topics = skillNames,
                    source = "builtin",
                    platforms = listOf("android"),
                    itemType = "integration"
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load builtin extensions", e)
            emptyList()
        }
    }

    fun searchBuiltin(context: Context, query: String): List<OnlineMarketItem> {
        val q = query.lowercase()
        val all = loadBuiltinSkills(context) + loadBuiltinExtensions(context)
        if (q.isBlank()) return all
        return all.filter {
            it.name.lowercase().contains(q) ||
            it.description.lowercase().contains(q) ||
            it.topics.any { t -> t.lowercase().contains(q) }
        }
    }

    suspend fun searchGitHub(query: String, page: Int = 1): List<OnlineMarketItem> = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode("$query frankenAI agent skill mcp", "UTF-8")
            val url = "$GITHUB_API/search/repositories?q=$encoded&sort=stars&order=desc&per_page=20&page=$page"
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("Accept", "application/vnd.github.v3+json")

            if (conn.responseCode != 200) {
                Log.w(TAG, "GitHub API returned ${conn.responseCode}")
                conn.disconnect()
                return@withContext emptyList()
            }

            val response = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val root = JSONObject(response)
            val items = root.getJSONArray("items")
            val results = mutableListOf<OnlineMarketItem>()

            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val topics = item.optJSONArray("topics")?.let { arr ->
                    (0 until arr.length()).map { arr.getString(it) }
                } ?: emptyList()

                val fullName = item.optString("full_name", "")
                val name = item.optString("name", "")
                val desc = item.optString("description", "") ?: ""
                val htmlUrl = item.optString("html_url", "")
                val stars = item.optInt("stargazers_count", 0)
                val language = item.optString("language", "") ?: ""
                val owner = fullName.substringBefore("/", "")

                val platforms = detectPlatforms(topics, desc, name)
                val itemType = detectItemType(topics, desc, name)

                results.add(OnlineMarketItem(
                    id = fullName.replace("/", "_"),
                    name = name,
                    description = desc,
                    htmlUrl = htmlUrl,
                    stars = stars,
                    owner = owner,
                    language = language,
                    topics = topics,
                    source = "github",
                    platforms = platforms,
                    itemType = itemType
                ))
            }
            results
        } catch (e: Exception) {
            Log.e(TAG, "GitHub search error", e)
            emptyList()
        }
    }

    suspend fun searchClawHub(query: String): List<OnlineMarketItem> = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://api.clawhub.com/v1/search?q=$encoded&type=all&limit=20"
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("Accept", "application/json")

            if (conn.responseCode != 200) {
                Log.w(TAG, "ClawHub API returned ${conn.responseCode}")
                conn.disconnect()
                return@withContext emptyList()
            }

            val response = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val root = JSONObject(response)
            val items = root.optJSONArray("items") ?: return@withContext emptyList()
            val results = mutableListOf<OnlineMarketItem>()

            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val name = item.optString("name", "")
                val desc = item.optString("description", "") ?: ""
                val htmlUrl = item.optString("url", item.optString("html_url", ""))
                val stars = item.optInt("stars", item.optInt("stargazers_count", 0))
                val owner = item.optString("owner", item.optString("author", ""))
                val language = item.optString("language", "") ?: ""
                val platformsJson = item.optJSONArray("platforms")
                val platforms = platformsJson?.let { arr ->
                    (0 until arr.length()).map { arr.getString(it) }
                } ?: emptyList()
                val topicsJson = item.optJSONArray("topics")
                val topics = topicsJson?.let { arr ->
                    (0 until arr.length()).map { arr.getString(it) }
                } ?: emptyList()
                val itemType = item.optString("type", detectItemType(topics, desc, name))

                results.add(OnlineMarketItem(
                    id = item.optString("id", name.lowercase().replace(" ", "_")),
                    name = name,
                    description = desc,
                    htmlUrl = htmlUrl,
                    stars = stars,
                    owner = owner,
                    language = language,
                    topics = topics,
                    source = "clawhub",
                    platforms = platforms,
                    itemType = itemType
                ))
            }
            results
        } catch (e: Exception) {
            Log.e(TAG, "ClawHub search error", e)
            emptyList()
        }
    }

    suspend fun fetchSkillManifest(htmlUrl: String): String? = withContext(Dispatchers.IO) {
        try {
            val rawUrl = htmlUrl
                .replace("github.com", "raw.githubusercontent.com")
                .replace("/tree/main", "/main")
                .replace("/tree/master", "/master")
            val branch = if (rawUrl.contains("/main/")) "main" else "master"
            val baseUrl = if (rawUrl.contains("/$branch/")) {
                rawUrl.substringBeforeLast("/$branch/") + "/$branch"
            } else {
                "$rawUrl/$branch"
            }

            val filesToTry = listOf("skill.json", "mcp.json", "manifest.json", "config.json")
            for (fileName in filesToTry) {
                try {
                    val fileUrl = "$baseUrl/$fileName"
                    val conn = URL(fileUrl).openConnection() as HttpURLConnection
                    conn.connectTimeout = 5000
                    conn.readTimeout = 5000
                    conn.setRequestProperty("Accept", "application/json")
                    if (conn.responseCode == 200) {
                        val content = conn.inputStream.bufferedReader().readText()
                        conn.disconnect()
                        return@withContext content
                    }
                    conn.disconnect()
                } catch (_: Exception) { }
            }
            null
        } catch (e: Exception) {
            Log.e(TAG, "Fetch manifest error", e)
            null
        }
    }

    private fun detectPlatforms(topics: List<String>, description: String, name: String): List<String> {
        val platforms = mutableSetOf<String>()
        val combined = (topics + description + name).joinToString(" ").lowercase()

        if (combined.contains("android")) platforms.add("android")
        if (combined.contains("ios") || combined.contains("iphone") || combined.contains("ipad")) platforms.add("ios")
        if (combined.contains("mobile")) platforms.add("mobile")
        if (combined.contains("desktop") || combined.contains("windows") || combined.contains("macos") || combined.contains("linux")) platforms.add("desktop")
        if (combined.contains("cross-platform") || combined.contains("crossplatform")) {
            platforms.add("android")
            platforms.add("ios")
            platforms.add("desktop")
        }
        if (combined.contains("server") || combined.contains("backend")) platforms.add("server")

        if (platforms.isEmpty()) {
            platforms.add("all")
        }
        return platforms.toList()
    }

    private fun detectItemType(topics: List<String>, description: String, name: String): String {
        val combined = (topics + description + name).joinToString(" ").lowercase()

        if (combined.contains("mcp") || combined.contains("mcp-server") || combined.contains("model context protocol")) return "mcp"
        if (combined.contains("agent") || combined.contains("autonomous")) return "agent"
        if (combined.contains("integration") || combined.contains("connector")) return "integration"

        return "skill"
    }
}
