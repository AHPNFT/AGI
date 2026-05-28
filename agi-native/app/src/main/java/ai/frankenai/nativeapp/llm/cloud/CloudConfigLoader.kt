package ai.frankenai.nativeapp.llm.cloud

import ai.frankenai.nativeapp.util.RuntimeLogger
import ai.frankenai.nativeapp.util.WorkspaceManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class CloudConfigData(
    val id: String,
    val name: String,
    val provider: String,
    val apiUrl: String,
    val apiKey: String,
    val model: String,
    val isActive: Boolean,
    val priority: Int = 0,
    val capabilities: List<String> = emptyList(),
    val maxTokens: Int = 4096,
    val supportsToolUse: Boolean = true,
    val supportsVision: Boolean = false
)

object CloudConfigLoader {
    private const val TAG = "CloudConfigLoader"
    private const val CONFIGS_DIR_NAME = "cloud_configs"
    private const val PRESET_FILE = "cloud_models.json"

    fun getConfigsDir(): File? {
        val workspaceDir = WorkspaceManager.getWorkspaceDir() ?: return null
        val dir = File(workspaceDir, CONFIGS_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getActiveCloudConfig(): CloudConfigData? {
        val configsDir = getConfigsDir() ?: return null
        val configFiles = configsDir.listFiles()?.filter { it.name.endsWith(".json") && it.name != PRESET_FILE }
        if (configFiles.isNullOrEmpty()) {
            RuntimeLogger.w(TAG, "No cloud config files found")
            return null
        }

        for (file in configFiles) {
            try {
                val json = JSONObject(file.readText())
                if (json.optBoolean("isActive", false)) {
                    return parseConfig(file.nameWithoutExtension, json)
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to parse config file: ${file.name}", e)
            }
        }

        RuntimeLogger.w(TAG, "No active cloud config found")
        return null
    }

    fun getAllCloudConfigs(): List<CloudConfigData> {
        val configsDir = getConfigsDir() ?: return emptyList()
        val configFiles = configsDir.listFiles()?.filter { it.name.endsWith(".json") && it.name != PRESET_FILE }
            ?: return emptyList()

        val configs = mutableListOf<CloudConfigData>()
        for (file in configFiles) {
            try {
                val json = JSONObject(file.readText())
                configs.add(parseConfig(file.nameWithoutExtension, json))
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to parse config file: ${file.name}", e)
            }
        }

        return configs.sortedByDescending { it.priority }
    }

    fun switchToConfig(configId: String): Boolean {
        val configsDir = getConfigsDir() ?: return false
        val configFiles = configsDir.listFiles()?.filter { it.name.endsWith(".json") && it.name != PRESET_FILE }
            ?: return false

        var switched = false
        for (file in configFiles) {
            try {
                val json = JSONObject(file.readText())
                val isActive = file.nameWithoutExtension == configId
                json.put("isActive", isActive)
                file.writeText(json.toString())
                if (isActive) {
                    switched = true
                    RuntimeLogger.i(TAG, "Switched to cloud config: ${file.nameWithoutExtension}")
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to update config file: ${file.name}", e)
            }
        }

        return switched
    }

    fun switchToConfigByName(modelName: String): CloudConfigData? {
        val allConfigs = getAllCloudConfigs()
        val target = allConfigs.find {
            it.model.equals(modelName, ignoreCase = true) ||
            it.name.equals(modelName, ignoreCase = true) ||
            it.id.equals(modelName, ignoreCase = true)
        } ?: return null

        if (switchToConfig(target.id)) {
            return target
        }
        return null
    }

    fun switchToConfigByProvider(provider: String): CloudConfigData? {
        val allConfigs = getAllCloudConfigs()
        val activeConfig = allConfigs.find { it.isActive }
        val providerConfigs = allConfigs.filter { it.provider.equals(provider, ignoreCase = true) }
        if (providerConfigs.isEmpty()) return null

        val currentIndex = providerConfigs.indexOf(activeConfig)
        val nextIndex = if (currentIndex >= 0 && currentIndex < providerConfigs.size - 1) currentIndex + 1 else 0
        val target = providerConfigs[nextIndex]

        if (switchToConfig(target.id)) {
            return target
        }
        return null
    }

    fun addConfig(config: CloudConfigData): Boolean {
        val configsDir = getConfigsDir() ?: return false
        val id = if (config.id.isEmpty()) "config_${System.currentTimeMillis()}" else config.id
        val json = configToJson(config)
        File(configsDir, "$id.json").writeText(json.toString())
        RuntimeLogger.i(TAG, "Added cloud config: $id")
        return true
    }

    fun deleteConfig(configId: String): Boolean {
        val configsDir = getConfigsDir() ?: return false
        val file = File(configsDir, "$configId.json")
        if (file.exists()) {
            file.delete()
            RuntimeLogger.i(TAG, "Deleted cloud config: $configId")
            return true
        }
        return false
    }

    fun importPresets(): Int {
        val configsDir = getConfigsDir() ?: return 0
        val presetFile = File(configsDir, PRESET_FILE)
        if (!presetFile.exists()) return 0

        var imported = 0
        try {
            val presetJson = JSONObject(presetFile.readText())
            val models = presetJson.optJSONArray("models") ?: return 0

            for (i in 0 until models.length()) {
                val modelObj = models.getJSONObject(i)
                val modelId = modelObj.optString("id", "preset_$i")
                val existingFile = File(configsDir, "$modelId.json")
                if (existingFile.exists()) continue

                val configJson = JSONObject().apply {
                    put("name", modelObj.optString("name", modelId))
                    put("provider", modelObj.optString("provider", ""))
                    put("apiUrl", modelObj.optString("apiUrl", ""))
                    put("apiKey", modelObj.optString("apiKey", ""))
                    put("model", modelObj.optString("model", ""))
                    put("isActive", false)
                    put("priority", modelObj.optInt("priority", 0))
                    put("capabilities", modelObj.optJSONArray("capabilities") ?: JSONArray())
                    put("maxTokens", modelObj.optInt("maxTokens", 4096))
                    put("supportsToolUse", modelObj.optBoolean("supportsToolUse", true))
                    put("supportsVision", modelObj.optBoolean("supportsVision", false))
                }
                File(configsDir, "$modelId.json").writeText(configJson.toString())
                imported++
            }
            RuntimeLogger.i(TAG, "Imported $imported preset cloud configs")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to import presets", e)
        }
        return imported
    }

    private fun parseConfig(id: String, json: JSONObject): CloudConfigData {
        val capabilities = mutableListOf<String>()
        val capsArray = json.optJSONArray("capabilities")
        if (capsArray != null) {
            for (i in 0 until capsArray.length()) {
                capabilities.add(capsArray.getString(i))
            }
        }

        return CloudConfigData(
            id = id,
            name = json.optString("name", id),
            provider = json.optString("provider", ""),
            apiUrl = json.optString("apiUrl", ""),
            apiKey = json.optString("apiKey", ""),
            model = json.optString("model", ""),
            isActive = json.optBoolean("isActive", false),
            priority = json.optInt("priority", 0),
            capabilities = capabilities,
            maxTokens = json.optInt("maxTokens", 4096),
            supportsToolUse = json.optBoolean("supportsToolUse", true),
            supportsVision = json.optBoolean("supportsVision", false)
        )
    }

    private fun configToJson(config: CloudConfigData): JSONObject {
        return JSONObject().apply {
            put("name", config.name)
            put("provider", config.provider)
            put("apiUrl", config.apiUrl)
            put("apiKey", config.apiKey)
            put("model", config.model)
            put("isActive", config.isActive)
            put("priority", config.priority)
            put("capabilities", JSONArray(config.capabilities))
            put("maxTokens", config.maxTokens)
            put("supportsToolUse", config.supportsToolUse)
            put("supportsVision", config.supportsVision)
        }
    }
}
