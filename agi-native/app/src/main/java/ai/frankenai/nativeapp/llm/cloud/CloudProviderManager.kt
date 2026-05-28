package ai.frankenai.nativeapp.llm.cloud

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class SavedCloudProvider(
    val id: String,
    val name: String,
    val apiUrl: String,
    val apiKey: String,
    val selectedModel: String,
    val isCustom: Boolean = false
)

object CloudProviderManager {

    private const val PREFS_NAME = "cloud_providers_v2"
    private const val KEY_ACTIVE_PROVIDER = "active_provider_id"
    private const val KEY_PROVIDERS_LIST = "providers_list"

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    suspend fun getActiveProviderId(context: Context): String = withContext(Dispatchers.IO) {
        getPrefs(context).getString(KEY_ACTIVE_PROVIDER, "google") ?: "google"
    }

    suspend fun setActiveProviderId(context: Context, providerId: String) = withContext(Dispatchers.IO) {
        getPrefs(context).edit().putString(KEY_ACTIVE_PROVIDER, providerId).apply()
    }

    suspend fun saveProvider(context: Context, provider: SavedCloudProvider) = withContext(Dispatchers.IO) {
        val prefs = getPrefs(context)
        val providersJson = prefs.getString(KEY_PROVIDERS_LIST, "[]") ?: "[]"
        val providersArray = JSONArray(providersJson)

        val providerObj = JSONObject().apply {
            put("id", provider.id)
            put("name", provider.name)
            put("api_url", provider.apiUrl)
            put("api_key", provider.apiKey)
            put("selected_model", provider.selectedModel)
            put("is_custom", provider.isCustom)
        }

        var updated = false
        for (i in 0 until providersArray.length()) {
            val existing = providersArray.getJSONObject(i)
            if (existing.getString("id") == provider.id) {
                providersArray.put(i, providerObj)
                updated = true
                break
            }
        }

        if (!updated) {
            providersArray.put(providerObj)
        }

        prefs.edit().putString(KEY_PROVIDERS_LIST, providersArray.toString()).apply()
    }

    suspend fun getProvider(context: Context, providerId: String): SavedCloudProvider? = withContext(Dispatchers.IO) {
        val prefs = getPrefs(context)
        val providersJson = prefs.getString(KEY_PROVIDERS_LIST, "[]") ?: "[]"
        val providersArray = JSONArray(providersJson)

        for (i in 0 until providersArray.length()) {
            val obj = providersArray.getJSONObject(i)
            if (obj.getString("id") == providerId) {
                return@withContext SavedCloudProvider(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    apiUrl = obj.getString("api_url"),
                    apiKey = obj.getString("api_key"),
                    selectedModel = obj.getString("selected_model"),
                    isCustom = obj.optBoolean("is_custom", false)
                )
            }
        }
        null
    }

    suspend fun getAllProviders(context: Context): List<SavedCloudProvider> = withContext(Dispatchers.IO) {
        val prefs = getPrefs(context)
        val providersJson = prefs.getString(KEY_PROVIDERS_LIST, "[]") ?: "[]"
        val providersArray = JSONArray(providersJson)
        val result = mutableListOf<SavedCloudProvider>()

        for (i in 0 until providersArray.length()) {
            val obj = providersArray.getJSONObject(i)
            result.add(
                SavedCloudProvider(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    apiUrl = obj.getString("api_url"),
                    apiKey = obj.getString("api_key"),
                    selectedModel = obj.getString("selected_model"),
                    isCustom = obj.optBoolean("is_custom", false)
                )
            )
        }
        result
    }

    suspend fun removeProvider(context: Context, providerId: String) = withContext(Dispatchers.IO) {
        val prefs = getPrefs(context)
        val providersJson = prefs.getString(KEY_PROVIDERS_LIST, "[]") ?: "[]"
        val providersArray = JSONArray(providersJson)
        val newArray = JSONArray()

        for (i in 0 until providersArray.length()) {
            val obj = providersArray.getJSONObject(i)
            if (obj.getString("id") != providerId) {
                newArray.put(obj)
            }
        }

        prefs.edit().putString(KEY_PROVIDERS_LIST, newArray.toString()).apply()
    }

    suspend fun validateApiKey(
        providerId: String,
        apiUrl: String,
        apiKey: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (apiKey.isEmpty()) {
            return@withContext Pair(false, "API Key 不能为空")
        }

        try {
            val models = CloudModelFetcher.fetchModels(providerId, apiUrl, apiKey)
            val chatModels = CloudModelFetcher.filterChatModels(models, providerId)

            if (chatModels.isEmpty()) {
                return@withContext Pair(false, "API Key 验证失败或未找到可用模型")
            }

            Pair(true, "验证成功，找�?${chatModels.size} 个可用模�?)
        } catch (e: Exception) {
            Pair(false, "验证失败: ${e.message}")
        }
    }
}
