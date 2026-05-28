package ai.frankenai.nativeapp.cognition

import ai.frankenai.nativeapp.util.RuntimeLogger
import org.json.JSONArray
import org.json.JSONObject

class BuiltinMemoryProvider(private val engine: HermesMemoryEngine) : MemoryProvider() {

    override val name: String = "builtin"

    private var sessionId: String = ""
    private var platform: String = ""

    override fun isAvailable(): Boolean = true

    override fun initialize(sessionId: String, platform: String) {
        this.sessionId = sessionId
        this.platform = platform
        RuntimeLogger.i(TAG, "BuiltinMemoryProvider initialized (session=$sessionId, platform=$platform)")
    }

    override fun systemPromptBlock(): String {
        return engine.buildMemoryPromptBlock()
    }

    override fun prefetch(query: String, sessionId: String): String {
        val memoryEntries = engine.getMemoryEntries()
        val userEntries = engine.getUserEntries()
        if (memoryEntries.isEmpty() && userEntries.isEmpty()) return ""

        val sb = StringBuilder()
        if (memoryEntries.isNotEmpty()) {
            sb.appendLine("[Recalled Memory Notes]")
            memoryEntries.forEach { sb.appendLine("- $it") }
        }
        if (userEntries.isNotEmpty()) {
            sb.appendLine("[Recalled User Profile]")
            userEntries.forEach { sb.appendLine("- $it") }
        }
        return sb.toString()
    }

    override fun syncTurn(userContent: String, assistantContent: String, sessionId: String) {
        RuntimeLogger.d(TAG, "syncTurn: recording interaction for session $sessionId")
    }

    override fun getToolSchemas(): List<Map<String, Any>> {
        return listOf(
            mapOf(
                "name" to "memory",
                "description" to buildString {
                    append("Save durable information to persistent memory that survives across sessions. ")
                    append("Memory is injected into future turns, so keep it compact and focused on facts ")
                    append("that will still matter later.\n\n")
                    append("WHEN TO SAVE (do this proactively, don't wait to be asked):\n")
                    append("- User corrects you or says 'remember this' / 'don't do that again'\n")
                    append("- User shares a preference, habit, or personal detail\n")
                    append("- You discover something about the environment\n")
                    append("- You learn a convention, API quirk, or workflow\n\n")
                    append("TWO TARGETS:\n")
                    append("- 'user': who the user is -- name, role, preferences, communication style\n")
                    append("- 'memory': your notes -- environment facts, project conventions, lessons learned\n\n")
                    append("ACTIONS: add (new entry), replace (update existing), remove (delete)")
                },
                "parameters" to mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "action" to mapOf(
                            "type" to "string",
                            "enum" to listOf("add", "replace", "remove"),
                            "description" to "The action to perform."
                        ),
                        "target" to mapOf(
                            "type" to "string",
                            "enum" to listOf("memory", "user"),
                            "description" to "Which memory store: 'memory' for personal notes, 'user' for user profile."
                        ),
                        "content" to mapOf(
                            "type" to "string",
                            "description" to "The entry content. Required for 'add' and 'replace'."
                        ),
                        "old_text" to mapOf(
                            "type" to "string",
                            "description" to "Short unique substring identifying the entry to replace or remove."
                        )
                    ),
                    "required" to listOf("action", "target")
                )
            ),
            mapOf(
                "name" to "session_search",
                "description" to "Search past conversation sessions for relevant information. Use when you need to recall something from a previous conversation that isn't in your current memory.",
                "parameters" to mapOf(
                    "type" to "object",
                    "properties" to mapOf(
                        "query" to mapOf(
                            "type" to "string",
                            "description" to "Search query to find relevant past sessions."
                        ),
                        "limit" to mapOf(
                            "type" to "string",
                            "description" to "Maximum number of results to return. Default: 5."
                        )
                    ),
                    "required" to listOf("query")
                )
            )
        )
    }

    override fun handleToolCall(toolName: String, args: Map<String, String>): String {
        return when (toolName) {
            "memory" -> handleMemoryTool(args)
            "session_search" -> handleSessionSearch(args)
            else -> """{"error":"Unknown tool: $toolName"}"""
        }
    }

    private fun handleMemoryTool(args: Map<String, String>): String {
        val action = args["action"] ?: return """{"error":"action is required"}"""
        val target = args["target"] ?: "memory"

        val result = when (action) {
            "add" -> {
                val content = args["content"] ?: return """{"error":"content is required for add"}"""
                engine.addMemory(target, content)
            }
            "replace" -> {
                val oldText = args["old_text"] ?: return """{"error":"old_text is required for replace"}"""
                val content = args["content"] ?: return """{"error":"content is required for replace"}"""
                engine.replaceMemory(target, oldText, content)
            }
            "remove" -> {
                val oldText = args["old_text"] ?: return """{"error":"old_text is required for remove"}"""
                engine.removeMemory(target, oldText)
            }
            else -> return """{"error":"Unknown action: $action. Use add, replace, or remove"}"""
        }

        val json = JSONObject().apply {
            put("success", result.success)
            put("message", result.message)
            put("target", target)
            put("usage", result.usage)
            put("entry_count", result.currentEntries.size)
            val entriesArr = JSONArray()
            result.currentEntries.forEach { entriesArr.put(it) }
            put("entries", entriesArr)
        }
        return json.toString()
    }

    private fun handleSessionSearch(args: Map<String, String>): String {
        val query = args["query"] ?: return """{"error":"query is required"}"""
        val limit = (args["limit"] ?: "5").toIntOrNull() ?: 5
        val results = engine.searchSessions(query, limit)

        if (results.isEmpty()) {
            return """{"success":true,"message":"No past sessions found matching '$query'","results":[]}"""
        }

        val json = JSONObject().apply {
            put("success", true)
            put("message", "Found ${results.size} sessions")
            val resultsArr = JSONArray()
            results.forEach { r ->
                resultsArr.put(JSONObject().apply {
                    put("session_id", r.sessionId)
                    put("created_at", r.createdAt)
                    put("snippet", r.snippet)
                })
            }
            put("results", resultsArr)
        }
        return json.toString()
    }

    override fun onMemoryWrite(action: String, target: String, content: String) {
        RuntimeLogger.d(TAG, "Memory write: $action on $target")
    }

    companion object {
        private const val TAG = "BuiltinMemoryProvider"
    }
}
