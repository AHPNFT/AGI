package ai.frankenai.nativeapp.llm.cloud

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class FetchedModel(
    val id: String,
    val ownedBy: String = ""
)

object CloudModelFetcher {
    private const val TAG = "CloudModelFetcher"

    suspend fun fetchModels(
        providerId: String,
        apiUrl: String,
        apiKey: String
    ): List<FetchedModel> = withContext(Dispatchers.IO) {
        if (apiKey.isEmpty()) return@withContext emptyList()

        try {
            when (providerId) {
                "google" -> fetchGeminiModels(apiUrl, apiKey)
                "anthropic" -> fetchAnthropicModels(apiKey)
                else -> fetchOpenAiCompatibleModels(apiUrl, apiKey)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch models for $providerId", e)
            emptyList()
        }
    }

    private fun fetchOpenAiCompatibleModels(apiUrl: String, apiKey: String): List<FetchedModel> {
        val baseUrl = apiUrl.trimEnd('/')
        val url = URL("$baseUrl/models")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer $apiKey")
            connectTimeout = 10000
            readTimeout = 10000
        }

        val responseCode = conn.responseCode
        if (responseCode != 200) {
            Log.e(TAG, "Models API returned $responseCode for $baseUrl")
            return emptyList()
        }

        val body = conn.inputStream.bufferedReader().readText()
        conn.disconnect()

        val json = JSONObject(body)
        val dataArray = json.optJSONArray("data") ?: return emptyList()

        val models = mutableListOf<FetchedModel>()
        for (i in 0 until dataArray.length()) {
            val item = dataArray.getJSONObject(i)
            val id = item.optString("id", "")
            val ownedBy = item.optString("owned_by", "")
            if (id.isNotEmpty()) {
                models.add(FetchedModel(id, ownedBy))
            }
        }

        return models.sortedBy { it.id }
    }

    private fun fetchGeminiModels(apiUrl: String, apiKey: String): List<FetchedModel> {
        val baseUrl = apiUrl.trimEnd('/')
        val url = URL("$baseUrl/models?key=$apiKey")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 10000
        }

        val responseCode = conn.responseCode
        if (responseCode != 200) {
            Log.e(TAG, "Gemini models API returned $responseCode")
            return emptyList()
        }

        val body = conn.inputStream.bufferedReader().readText()
        conn.disconnect()

        val json = JSONObject(body)
        val modelsArray = json.optJSONArray("models") ?: return emptyList()

        val models = mutableListOf<FetchedModel>()
        for (i in 0 until modelsArray.length()) {
            val item = modelsArray.getJSONObject(i)
            val name = item.optString("name", "")
            val modelId = name.removePrefix("models/")
            val supportedMethods = item.optJSONArray("supportedGenerationMethods") ?: JSONArray()
            val supportsGenerate = (0 until supportedMethods.length()).any {
                supportedMethods.getString(it) == "generateContent"
            }
            if (modelId.isNotEmpty() && supportsGenerate) {
                models.add(FetchedModel(modelId))
            }
        }

        return models.sortedBy { it.id }
    }

    private fun fetchAnthropicModels(apiKey: String): List<FetchedModel> {
        return listOf(
            FetchedModel("claude-sonnet-4-20250514", "anthropic"),
            FetchedModel("claude-3-5-sonnet-20241022", "anthropic"),
            FetchedModel("claude-3-5-haiku-20241022", "anthropic"),
            FetchedModel("claude-3-opus-20240229", "anthropic")
        )
    }

    fun filterChatModels(models: List<FetchedModel>, providerId: String): List<FetchedModel> {
        val excludePatterns = when (providerId) {
            "openai" -> listOf("embed", "tts", "whisper", "dall-e", "gpt-4-vision", "babbage", "davinci", "curie", "ada", "moderation", "audio", "realtime", "codex")
            "deepseek" -> listOf("embed")
            "zhipu" -> listOf("embedding", "cogview", "cogvideo", "codegeex")
            "nvidia" -> listOf("embed", "nv-embed", "retrieval", "ranking", "rerank", "guard", "classify")
            "moonshot" -> listOf("embed")
            "mistral" -> listOf("embed", "codestral")
            else -> listOf("embed")
        }

        return models.filter { model ->
            val idLower = model.id.lowercase()
            excludePatterns.none { pattern -> idLower.contains(pattern) }
        }
    }
}
