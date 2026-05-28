package ai.frankenai.desktop.llm

import kotlinx.coroutines.flow.Flow

sealed class LlmMessage {
    data class User(val content: String) : LlmMessage()
    data class Assistant(val content: String, val reasoningContent: String = "") : LlmMessage()
    data class System(val content: String) : LlmMessage()
    data class ToolCall(val id: String, val name: String, val arguments: String, val content: String = "", val reasoningContent: String = "") : LlmMessage()
    data class ToolResult(val id: String, val result: String) : LlmMessage()
}

sealed class LlmResponse {
    data class Text(val content: String, val reasoningContent: String = "") : LlmResponse()
    data class ToolCall(val id: String, val name: String, val arguments: String, val reasoningContent: String = "") : LlmResponse()
    data class Error(val message: String) : LlmResponse()
    data object End : LlmResponse()
}

data class LlmConfig(
    val localModelPath: String = "",
    val cloudApiKey: String = "",
    val cloudApiUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    val cloudModel: String = "gemini-2.0-flash",
    val cloudProviderId: String = "",
    val preferLocal: Boolean = false,
    val maxTokens: Int = 4096,
    val temperature: Float = 0.7f
)

data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: Map<String, ToolParam>
)

data class ToolParam(
    val type: String,
    val description: String,
    val required: Boolean = true,
    val enum: List<String>? = null
)

data class ToolEntry(
    val name: String,
    val toolset: String,
    val schema: ToolDefinition,
    val handler: ((Map<String, String>) -> String)? = null,
    val checkFn: (() -> Boolean)? = null,
    val description: String = "",
    val emoji: String = ""
)

interface LlmEngine {
    suspend fun generate(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>? = null
    ): Flow<LlmResponse>

    suspend fun isReady(): Boolean
    fun name(): String
}

object ToolRegistry {

    private val tools = mutableListOf<ToolDefinition>()
    private val entries = mutableMapOf<String, ToolEntry>()
    private val toolsetChecks = mutableMapOf<String, () -> Boolean>()

    fun register(tool: ToolDefinition) { tools.add(tool) }
    fun registerAll(toolsList: List<ToolDefinition>) { tools.addAll(toolsList) }
    fun getAll(): List<ToolDefinition> = tools.toList()
    fun clear() { tools.clear() }

    fun registerEntry(entry: ToolEntry) {
        val existing = entries[entry.name]
        if (existing != null && existing.toolset != entry.toolset) {
            val bothMcp = existing.toolset.startsWith("mcp-") && entry.toolset.startsWith("mcp-")
            if (!bothMcp) return
        }
        entries[entry.name] = entry
        if (entry.checkFn != null && entry.toolset !in toolsetChecks) {
            toolsetChecks[entry.toolset] = entry.checkFn
        }
    }

    fun deregister(name: String) { entries.remove(name) }
    fun getEntry(name: String): ToolEntry? = entries[name]

    fun getDefinitions(toolNames: Set<String>): List<ToolDefinition> {
        val result = mutableListOf<ToolDefinition>()
        for (name in toolNames.sorted()) {
            val entry = entries[name] ?: continue
            if (entry.checkFn != null) {
                try { if (!entry.checkFn.invoke()) continue } catch (_: Exception) { continue }
            }
            result.add(entry.schema)
        }
        return result
    }

    fun dispatch(name: String, args: Map<String, String>): String {
        val entry = entries[name]
        if (entry == null) return """{"error":"Unknown tool: $name"}"""
        if (entry.handler == null) return """{"error":"Tool '$name' has no handler registered"}"""
        return try { entry.handler.invoke(args) } catch (e: Exception) { """{"error":"Tool execution failed: ${e.message}"}""" }
    }

    fun getAllToolNames(): Set<String> = entries.keys.toSet()
    fun getToolsetNames(): List<String> = entries.values.map { it.toolset }.distinct().sorted()
    fun getToolsForToolset(toolset: String): List<String> = entries.values.filter { it.toolset == toolset }.map { it.name }.sorted()

    fun isToolsetAvailable(toolset: String): Boolean {
        val check = toolsetChecks[toolset] ?: return true
        return try { check() } catch (_: Exception) { false }
    }
}
