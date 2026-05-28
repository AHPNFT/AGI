package ai.frankenai.nativeapp.config

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object ConfigEditor {
    private const val TAG = "ConfigEditor"

    data class ConfigEntry(
        val path: String,
        val key: String,
        val type: String,
        val currentValue: String,
        val defaultValue: String,
        val description: String,
        val possibleValues: List<String> = emptyList()
    )

    data class ConfigFile(
        val name: String,
        val path: String,
        val description: String,
        val entries: List<ConfigEntry>
    )

    suspend fun listConfigFiles(context: Context): List<ConfigFile> {
        return withContext(Dispatchers.IO) {
            val configs = mutableListOf<ConfigFile>()

            val agentConfig = File(context.filesDir, "agent_config.json")
            if (agentConfig.exists()) {
                configs.add(parseConfigFile(agentConfig, "Agent Config", "Core agent behavior settings"))
            }

            val modelConfig = File(context.filesDir, "model_config.json")
            if (modelConfig.exists()) {
                configs.add(parseConfigFile(modelConfig, "Model Config", "Model selection and parameters"))
            }

            val gatewayConfig = File(context.filesDir, "gateway_config.json")
            if (gatewayConfig.exists()) {
                configs.add(parseConfigFile(gatewayConfig, "Gateway Config", "Gateway server settings"))
            }

            val voiceConfig = File(context.filesDir, "voice_config.json")
            if (voiceConfig.exists()) {
                configs.add(parseConfigFile(voiceConfig, "Voice Config", "Voice and speech settings"))
            }

            val channelConfig = File(context.filesDir, "channel_config.json")
            if (channelConfig.exists()) {
                configs.add(parseConfigFile(channelConfig, "Channel Config", "Channel bot settings"))
            }

            configs
        }
    }

    suspend fun readConfig(context: Context, configName: String): String? {
        return withContext(Dispatchers.IO) {
            val file = File(context.filesDir, configName)
            if (file.exists()) file.readText() else null
        }
    }

    suspend fun writeConfig(context: Context, configName: String, content: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val result = ConfigValidator.safeWriteConfig(context, File(context.filesDir, configName).absolutePath, content)
                result.success
            } catch (e: Exception) {
                Log.e(TAG, "Failed to write config $configName", e)
                false
            }
        }
    }

    suspend fun updateConfigValue(
        context: Context,
        configName: String,
        keyPath: String,
        value: String
    ): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val file = File(context.filesDir, configName)
                if (!file.exists()) return@withContext false

                val json = JSONObject(file.readText())
                setNestedValue(json, keyPath, value)
                val result = ConfigValidator.safeWriteConfig(context, file.absolutePath, json.toString(2))
                result.success
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update config value", e)
                false
            }
        }
    }

    suspend fun resetConfig(context: Context, configName: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val file = File(context.filesDir, configName)
                if (file.exists()) {
                    file.delete()
                }
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to reset config", e)
                false
            }
        }
    }

    private fun parseConfigFile(file: File, name: String, description: String): ConfigFile {
        val entries = mutableListOf<ConfigEntry>()
        try {
            val json = JSONObject(file.readText())
            flattenJson(json, "", entries)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse config file: ${file.name}", e)
        }
        return ConfigFile(
            name = name,
            path = file.absolutePath,
            description = description,
            entries = entries
        )
    }

    private fun flattenJson(json: JSONObject, prefix: String, entries: MutableList<ConfigEntry>) {
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val fullKey = if (prefix.isEmpty()) key else "$prefix.$key"
            val value = json.get(key)

            when (value) {
                is JSONObject -> flattenJson(value, fullKey, entries)
                is JSONArray -> entries.add(ConfigEntry(
                    path = fullKey,
                    key = key,
                    type = "array",
                    currentValue = value.toString(),
                    defaultValue = "[]",
                    description = ""
                ))
                else -> entries.add(ConfigEntry(
                    path = fullKey,
                    key = key,
                    type = when (value) {
                        is Boolean -> "boolean"
                        is Int, is Long -> "integer"
                        is Double, is Float -> "number"
                        else -> "string"
                    },
                    currentValue = value.toString(),
                    defaultValue = "",
                    description = ""
                ))
            }
        }
    }

    private fun setNestedValue(json: JSONObject, keyPath: String, value: String) {
        val parts = keyPath.split(".")
        var current = json

        for (i in 0 until parts.size - 1) {
            val nested = current.optJSONObject(parts[i])
            if (nested != null) {
                current = nested
            } else {
                val newObj = JSONObject()
                current.put(parts[i], newObj)
                current = newObj
            }
        }

        val lastKey = parts.last()
        val existing = current.opt(lastKey)
        when {
            existing is Boolean -> current.put(lastKey, value.toBooleanStrictOrNull() ?: false)
            existing is Int -> current.put(lastKey, value.toIntOrNull() ?: 0)
            existing is Long -> current.put(lastKey, value.toLongOrNull() ?: 0L)
            existing is Double -> current.put(lastKey, value.toDoubleOrNull() ?: 0.0)
            else -> current.put(lastKey, value)
        }
    }
}
