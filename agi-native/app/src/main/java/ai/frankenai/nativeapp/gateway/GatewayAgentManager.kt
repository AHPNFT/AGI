package ai.frankenai.nativeapp.gateway

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File

object GatewayAgentManager {
    private const val TAG = "GatewayAgentManager"
    private const val AGENTS_DIR = "gateway_agents"

    fun listAgents(context: Context): org.json.JSONArray {
        return try {
            val agentsDir = File(context.filesDir, AGENTS_DIR)
            if (!agentsDir.exists()) {
                return org.json.JSONArray()
            }

            org.json.JSONArray().apply {
                agentsDir.listFiles()?.forEach { agentFile ->
                    if (agentFile.isFile && agentFile.name.endsWith(".json")) {
                        val content = agentFile.readText()
                        put(JSONObject(content))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to list agents", e)
            org.json.JSONArray()
        }
    }

    fun createAgent(context: Context, config: JSONObject) {
        try {
            val agentsDir = File(context.filesDir, AGENTS_DIR)
            if (!agentsDir.exists()) agentsDir.mkdirs()

            val agentId = config.optString("id", "default")
            val agentFile = File(agentsDir, "$agentId.json")
            agentFile.writeText(config.toString(2))

            Log.i(TAG, "Created agent: $agentId")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create agent", e)
        }
    }

    fun deleteAgent(context: Context, agentId: String) {
        try {
            val agentFile = File(context.filesDir, "$AGENTS_DIR/$agentId.json")
            if (agentFile.exists()) {
                agentFile.delete()
                Log.i(TAG, "Deleted agent: $agentId")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete agent", e)
        }
    }
}
