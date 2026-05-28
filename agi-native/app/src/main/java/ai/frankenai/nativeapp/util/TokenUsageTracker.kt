package ai.frankenai.nativeapp.util

import android.content.Context
import ai.frankenai.nativeapp.agiDataStore
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ModelTokenStats(
    val modelName: String,
    val promptTokens: Long = 0,
    val completionTokens: Long = 0,
    val totalTokens: Long = 0,
    val requestCount: Long = 0,
    val lastUsedTimestamp: Long = 0
) {
    fun addUsage(prompt: Int, completion: Int): ModelTokenStats {
        return copy(
            promptTokens = promptTokens + prompt,
            completionTokens = completionTokens + completion,
            totalTokens = totalTokens + prompt + completion,
            requestCount = requestCount + 1,
            lastUsedTimestamp = System.currentTimeMillis()
        )
    }
}

object TokenUsageTracker {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val statsKey = stringPreferencesKey("token_usage_stats")

    fun getStatsFlow(context: Context): Flow<Map<String, ModelTokenStats>> {
        return context.agiDataStore.data.map { prefs ->
            val statsJson = prefs[statsKey] ?: ""
            if (statsJson.isEmpty()) emptyMap()
            else {
                try {
                    json.decodeFromString<Map<String, ModelTokenStats>>(statsJson)
                } catch (e: Exception) {
                    emptyMap()
                }
            }
        }
    }

    suspend fun recordUsage(context: Context, modelName: String, promptTokens: Int, completionTokens: Int) {
        val currentStats = getCurrentStats(context)
        val updatedStats = currentStats.toMutableMap()
        val modelStats = updatedStats.getOrPut(modelName) { ModelTokenStats(modelName) }
        updatedStats[modelName] = modelStats.addUsage(promptTokens, completionTokens)
        saveStats(context, updatedStats)
    }

    suspend fun clearStats(context: Context) {
        context.agiDataStore.edit { it[statsKey] = "" }
    }

    private suspend fun getCurrentStats(context: Context): Map<String, ModelTokenStats> {
        return context.agiDataStore.data.map { prefs ->
            val statsJson = prefs[statsKey] ?: ""
            if (statsJson.isEmpty()) emptyMap()
            else {
                try {
                    json.decodeFromString<Map<String, ModelTokenStats>>(statsJson)
                } catch (e: Exception) {
                    emptyMap()
                }
            }
        }.first()
    }

    private suspend fun saveStats(context: Context, stats: Map<String, ModelTokenStats>) {
        context.agiDataStore.edit { it[statsKey] = json.encodeToString(stats) }
    }
}
