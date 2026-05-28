package ai.frankenai.nativeapp.cognition

import ai.frankenai.nativeapp.util.RuntimeLogger

class MemoryManager {

    private val providers = mutableListOf<MemoryProvider>()
    private val toolToProvider = mutableMapOf<String, MemoryProvider>()
    private var hasExternal = false

    fun addProvider(provider: MemoryProvider) {
        val isBuiltin = provider.name == "builtin"

        if (!isBuiltin) {
            if (hasExternal) {
                val existing = providers.firstOrNull { it.name != "builtin" }?.name ?: "unknown"
                RuntimeLogger.w(TAG, "Rejected memory provider '${provider.name}' â€?external provider '$existing' is already registered. Only one external memory provider is allowed at a time.")
                return
            }
            hasExternal = true
        }

        providers.add(provider)

        for (schema in provider.getToolSchemas()) {
            val toolName = schema["name"] as? String ?: continue
            if (toolName.isNotEmpty() && toolName !in toolToProvider) {
                toolToProvider[toolName] = provider
            } else if (toolName in toolToProvider) {
                RuntimeLogger.w(TAG, "Memory tool name conflict: '$toolName' already registered by ${toolToProvider[toolName]?.name}, ignoring from ${provider.name}")
            }
        }

        RuntimeLogger.i(TAG, "Memory provider '${provider.name}' registered (${provider.getToolSchemas().size} tools)")
    }

    fun getProviders(): List<MemoryProvider> = providers.toList()

    fun getProvider(name: String): MemoryProvider? = providers.firstOrNull { it.name == name }

    fun buildSystemPrompt(): String {
        val blocks = mutableListOf<String>()
        for (provider in providers) {
            try {
                val block = provider.systemPromptBlock()
                if (block.isNotBlank()) blocks.add(block)
            } catch (e: Exception) {
                RuntimeLogger.w(TAG, "Memory provider '${provider.name}' systemPromptBlock() failed: ${e.message}")
            }
        }
        return blocks.joinToString("\n\n")
    }

    fun prefetchAll(query: String, sessionId: String = ""): String {
        val parts = mutableListOf<String>()
        for (provider in providers) {
            try {
                val result = provider.prefetch(query, sessionId)
                if (result.isNotBlank()) parts.add(result)
            } catch (e: Exception) {
                RuntimeLogger.d(TAG, "Memory provider '${provider.name}' prefetch failed (non-fatal): ${e.message}")
            }
        }
        return parts.joinToString("\n\n")
    }

    fun queuePrefetchAll(query: String, sessionId: String = "") {
        for (provider in providers) {
            try {
                provider.queuePrefetch(query, sessionId)
            } catch (e: Exception) {
                RuntimeLogger.d(TAG, "Memory provider '${provider.name}' queuePrefetch failed: ${e.message}")
            }
        }
    }

    fun syncAll(userContent: String, assistantContent: String, sessionId: String = "") {
        for (provider in providers) {
            try {
                provider.syncTurn(userContent, assistantContent, sessionId)
            } catch (e: Exception) {
                RuntimeLogger.w(TAG, "Memory provider '${provider.name}' syncTurn failed: ${e.message}")
            }
        }
    }

    fun getAllToolSchemas(): List<Map<String, Any>> {
        val schemas = mutableListOf<Map<String, Any>>()
        val seen = mutableSetOf<String>()
        for (provider in providers) {
            try {
                for (schema in provider.getToolSchemas()) {
                    val name = schema["name"] as? String ?: continue
                    if (name.isNotEmpty() && name !in seen) {
                        schemas.add(schema)
                        seen.add(name)
                    }
                }
            } catch (e: Exception) {
                RuntimeLogger.w(TAG, "Memory provider '${provider.name}' getToolSchemas() failed: ${e.message}")
            }
        }
        return schemas
    }

    fun getAllToolNames(): Set<String> = toolToProvider.keys.toSet()

    fun hasTool(toolName: String): Boolean = toolName in toolToProvider

    fun handleToolCall(toolName: String, args: Map<String, String>): String {
        val provider = toolToProvider[toolName]
        if (provider == null) {
            return """{"error":"No memory provider handles tool '$toolName'"}"""
        }
        return try {
            provider.handleToolCall(toolName, args)
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Memory provider '${provider.name}' handleToolCall($toolName) failed: ${e.message}")
            """{"error":"Memory tool '$toolName' failed: ${e.message}"}"""
        }
    }

    fun onTurnStart(turnNumber: Int, message: String) {
        for (provider in providers) {
            try {
                provider.onTurnStart(turnNumber, message)
            } catch (e: Exception) {
                RuntimeLogger.d(TAG, "Memory provider '${provider.name}' onTurnStart failed: ${e.message}")
            }
        }
    }

    fun onSessionEnd(messages: List<Map<String, String>>) {
        for (provider in providers) {
            try {
                provider.onSessionEnd(messages)
            } catch (e: Exception) {
                RuntimeLogger.d(TAG, "Memory provider '${provider.name}' onSessionEnd failed: ${e.message}")
            }
        }
    }

    fun onPreCompress(messages: List<Map<String, String>>): String {
        val parts = mutableListOf<String>()
        for (provider in providers) {
            try {
                val result = provider.onPreCompress(messages)
                if (result.isNotBlank()) parts.add(result)
            } catch (e: Exception) {
                RuntimeLogger.d(TAG, "Memory provider '${provider.name}' onPreCompress failed: ${e.message}")
            }
        }
        return parts.joinToString("\n\n")
    }

    fun onMemoryWrite(action: String, target: String, content: String) {
        for (provider in providers) {
            if (provider.name == "builtin") continue
            try {
                provider.onMemoryWrite(action, target, content)
            } catch (e: Exception) {
                RuntimeLogger.d(TAG, "Memory provider '${provider.name}' onMemoryWrite failed: ${e.message}")
            }
        }
    }

    fun shutdownAll() {
        for (provider in providers.reversed()) {
            try {
                provider.shutdown()
            } catch (e: Exception) {
                RuntimeLogger.w(TAG, "Memory provider '${provider.name}' shutdown failed: ${e.message}")
            }
        }
    }

    fun initializeAll(sessionId: String, platform: String = "") {
        for (provider in providers) {
            try {
                provider.initialize(sessionId, platform)
            } catch (e: Exception) {
                RuntimeLogger.w(TAG, "Memory provider '${provider.name}' initialize failed: ${e.message}")
            }
        }
    }

    companion object {
        private const val TAG = "MemoryManager"
    }
}
