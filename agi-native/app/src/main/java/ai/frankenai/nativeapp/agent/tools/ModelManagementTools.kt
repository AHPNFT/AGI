package ai.frankenai.nativeapp.agent.tools

import android.content.Context
import ai.frankenai.nativeapp.util.WorkspaceManager
import ai.frankenai.nativeapp.util.RuntimeLogger
import org.json.JSONObject
import java.io.File

object ModelManagementTools {

    fun listModels(): ToolResult {
        return try {
            val modelsConfig = WorkspaceManager.getModelsConfig()
            val modelsArray = modelsConfig?.optJSONArray("models") ?: org.json.JSONArray()
            val activeModel = modelsConfig?.optString("active_model")
            
            val modelsDir = WorkspaceManager.getModelsDir()
            val installedFiles = modelsDir?.listFiles()?.map { it.name } ?: emptyList()
            
            val result = StringBuilder("Available Models:\n")
            for (i in 0 until modelsArray.length()) {
                val model = modelsArray.getJSONObject(i)
                val fileName = model.optString("id")
                val name = model.optString("name")
                val size = model.optString("size")
                val quantization = model.optString("quantization")
                val isInstalled = installedFiles.any { it.contains(fileName) || fileName.contains(it.substringBeforeLast(".")) }
                val isActive = fileName == activeModel
                val status = when {
                    isActive -> "[ACTIVE]"
                    isInstalled -> "[INSTALLED]"
                    else -> "[NOT DOWNLOADED]"
                }
                result.append("- $name ($fileName) $size $quantization $status\n")
            }
            result.append("\nActive Model: ${activeModel ?: "None"}")
            result.append("\nInstalled: ${installedFiles.size} files")
            
            ToolResult.Success(result.toString())
        } catch (e: Exception) {
            ToolResult.Error("Failed to list models: ${e.message}")
        }
    }

    fun switchModel(modelId: String): ToolResult {
        return try {
            val modelsConfig = WorkspaceManager.getModelsConfig() ?: return ToolResult.Error("Models config not available")
            modelsConfig.put("active_model", modelId)
            val success = WorkspaceManager.saveModelsConfig(modelsConfig)
            if (success) {
                ToolResult.Success("Switched active model to: $modelId\nThe model will be loaded on next conversation.")
            } else {
                ToolResult.Error("Failed to switch model. Check workspace permissions.")
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to switch model: ${e.message}")
        }
    }

    fun getModelRules(): ToolResult {
        return try {
            val rules = WorkspaceManager.getModelRules()
            if (rules != null) {
                ToolResult.Success(rules.toString(2))
            } else {
                ToolResult.Error("Model rules not found. Use reset_model_rules to create default rules.")
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to get model rules: ${e.message}")
        }
    }

    fun updateModelRules(rulesJson: String): ToolResult {
        return try {
            val rules = JSONObject(rulesJson)
            val success = WorkspaceManager.saveModelRules(rules)
            if (success) {
                ToolResult.Success("Model rules updated successfully.")
            } else {
                ToolResult.Error("Failed to save model rules.")
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to update model rules: ${e.message}. Ensure valid JSON.")
        }
    }

    fun getCloudApiConfig(): ToolResult {
        return try {
            val config = WorkspaceManager.getCloudApiConfig()
            if (config != null) {
                val sanitized = JSONObject(config.toString())
                val providers = sanitized.optJSONArray("providers")
                if (providers != null) {
                    for (i in 0 until providers.length()) {
                        val provider = providers.getJSONObject(i)
                        val key = provider.optString("api_key", "")
                        if (key.isNotEmpty()) {
                            provider.put("api_key", "${key.take(4)}...${key.takeLast(4)}")
                        }
                    }
                }
                ToolResult.Success(sanitized.toString(2))
            } else {
                ToolResult.Error("Cloud API config not found. Use reset_cloud_api_config to create default config.")
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to get cloud API config: ${e.message}")
        }
    }

    fun updateCloudApiConfig(configJson: String): ToolResult {
        return try {
            val config = JSONObject(configJson)
            val success = WorkspaceManager.saveCloudApiConfig(config)
            if (success) {
                ToolResult.Success("Cloud API config updated successfully.")
            } else {
                ToolResult.Error("Failed to save cloud API config.")
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to update cloud API config: ${e.message}. Ensure valid JSON.")
        }
    }

    fun getModelsConfig(): ToolResult {
        return try {
            val config = WorkspaceManager.getModelsConfig()
            if (config != null) {
                ToolResult.Success(config.toString(2))
            } else {
                ToolResult.Error("Models config not found. Use reset_models_config to create default config.")
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to get models config: ${e.message}")
        }
    }

    fun updateModelsConfig(configJson: String): ToolResult {
        return try {
            val config = JSONObject(configJson)
            val success = WorkspaceManager.saveModelsConfig(config)
            if (success) {
                ToolResult.Success("Models config updated successfully.")
            } else {
                ToolResult.Error("Failed to save models config.")
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to update models config: ${e.message}. Ensure valid JSON.")
        }
    }

    fun getWorkspacePath(): ToolResult {
        return try {
            val workspaceDir = WorkspaceManager.getWorkspaceDir()
            val modelsDir = WorkspaceManager.getModelsDir()
            val workspacePath = workspaceDir?.absolutePath ?: "Not available"
            val modelsPath = modelsDir?.absolutePath ?: "Not available"
            
            ToolResult.Success("Workspace: $workspacePath\nModels: $modelsPath")
        } catch (e: Exception) {
            ToolResult.Error("Failed to get workspace path: ${e.message}")
        }
    }
}
