package ai.frankenai.nativeapp.gateway

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File

object GatewayConfigManager {
    private const val TAG = "GatewayConfigManager"
    private const val CONFIG_FILE = "gateway_config.json"

    fun loadConfig(context: Context): JSONObject {
        return try {
            val configFile = File(context.filesDir, CONFIG_FILE)
            if (configFile.exists()) {
                val content = configFile.readText()
                JSONObject(content)
            } else {
                createDefaultConfig()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load config", e)
            createDefaultConfig()
        }
    }

    fun saveConfig(context: Context, config: JSONObject) {
        try {
            val configFile = File(context.filesDir, CONFIG_FILE)
            configFile.writeText(config.toString(2))
            Log.i(TAG, "Config saved")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save config", e)
        }
    }

    private fun createDefaultConfig(): JSONObject {
        return JSONObject().apply {
            put("gateway", JSONObject().apply {
                put("port", 18789)
                put("bind", "auto")
                put("auth", JSONObject().apply {
                    put("mode", "token")
                    put("token", "")
                })
                put("controlUi", JSONObject().apply {
                    put("enabled", true)
                })
                put("http", JSONObject().apply {
                    put("endpoints", JSONObject().apply {
                        put("chatCompletions", JSONObject().apply {
                            put("enabled", true)
                        })
                        put("responses", JSONObject().apply {
                            put("enabled", false)
                        })
                    })
                })
            })
            put("channels", JSONObject())
            put("agents", JSONObject().apply {
                put("default", JSONObject().apply {
                    put("model", "default")
                    put("contextTokens", 4096)
                })
            })
            put("skills", JSONObject().apply {
                put("install", JSONObject().apply {
                    put("preferBrew", true)
                    put("nodeManager", "npm")
                })
            })
            put("cron", JSONObject().apply {
                put("enabled", true)
                put("maxJobs", 50)
            })
            put("memory", JSONObject().apply {
                put("maxSessions", 100)
                put("sessionTtlHours", 24)
            })
        }
    }
}
