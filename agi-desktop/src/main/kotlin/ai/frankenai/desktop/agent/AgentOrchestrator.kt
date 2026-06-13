package ai.frankenai.desktop.agent

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.jsonObject
import ai.frankenai.desktop.llm.*
import ai.frankenai.desktop.llm.local.LocalEngineManager
import ai.frankenai.desktop.llm.local.LocalEngineManager.LocalEngineType
import ai.frankenai.desktop.agent.context.ContextCompressor
import ai.frankenai.desktop.agent.context.TokenEstimator
import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

sealed class AgentEvent {
    data class Token(val text: String) : AgentEvent()
    data class Text(val text: String) : AgentEvent()
    data class ToolCalling(val name: String, val arguments: String = "") : AgentEvent()
    data class ToolResult(val name: String, val result: String) : AgentEvent()
    data class Error(val message: String) : AgentEvent()
    data object Done : AgentEvent()
}

class AgentOrchestrator(
    private val workspaceDir: File
) {
    private val TAG = "AgentOrchestrator"

    private val conversationHistory = mutableListOf<LlmMessage>()
    private val cloudEngine = CloudLlmEngine()
    private val sessionsDir = File(workspaceDir, "sessions").also { it.mkdirs() }
    private val memoryDir = File(workspaceDir, "memory").also { it.mkdirs() }
    private val contextDir = File(workspaceDir, "context").also { it.mkdirs() }
    private val skillsDir = File(workspaceDir, "skills").also { it.mkdirs() }
    private val schedulerDir = File(workspaceDir, "scheduler").also { it.mkdirs() }
    private val logsDir = File(workspaceDir, "logs").also { it.mkdirs() }

    private var systemPrompt = buildSystemPrompt()
    private var cloudEnabled = true
    private var localEnabled = false
    private var preferLocal = true
    private var currentConfig = LlmConfig()
    private val contextCompressor = ContextCompressor()

    private var currentSessionId = "session_${System.currentTimeMillis()}"
    private var messageCount = 0

    fun setCloudEnabled(enabled: Boolean) { cloudEnabled = enabled }
    fun setLocalEnabled(enabled: Boolean) { localEnabled = enabled }
    fun setPreferLocal(prefer: Boolean) { preferLocal = prefer }
    fun setConfig(config: LlmConfig) { currentConfig = config }
    fun isCloudEnabled(): Boolean = cloudEnabled
    fun isLocalEnabled(): Boolean = localEnabled
    fun isPreferLocal(): Boolean = preferLocal

    fun newSession() {
        saveCurrentSession()
        conversationHistory.clear()
        currentSessionId = "session_${System.currentTimeMillis()}"
        messageCount = 0
        systemPrompt = buildSystemPrompt()
    }

    fun sendMessage(text: String): Flow<AgentEvent> = flow {
        conversationHistory.add(LlmMessage.User(text))
        messageCount++

        val maxIterations = 10
        var iteration = 0

        while (iteration < maxIterations) {
            iteration++
            val messages = buildMessageList()
            val config = resolveConfig()
            val engine = resolveEngine()

            if (engine == null) {
                emit(AgentEvent.Error("No LLM engine available. Please configure cloud API or local model."))
                return@flow
            }

            val toolDefs = ToolRegistry.getDefinitions(ToolRegistry.getAllToolNames())
            var fullContent = ""
            var reasoningContent = ""
            var toolCalls = mutableListOf<Pair<String, String>>()
            var generationError: String? = null

            engine.generate(messages, config, if (toolDefs.isNotEmpty()) toolDefs else null)
                .catch { e ->
                    RuntimeLogger.e(TAG, "Generation error: ${e.message}")
                    generationError = e.message ?: "Unknown error"
                }
                .collect { response ->
                    when (response) {
                        is LlmResponse.Text -> {
                            fullContent += response.content
                            reasoningContent += response.reasoningContent
                            emit(AgentEvent.Token(response.content))
                        }
                        is LlmResponse.ToolCall -> {
                            toolCalls.add(response.name to response.arguments)
                            emit(AgentEvent.ToolCalling(response.name, response.arguments))
                        }
                        is LlmResponse.Error -> {
                            generationError = response.message
                            emit(AgentEvent.Error(response.message))
                        }
                        is LlmResponse.End -> {}
                    }
                }

            if (generationError != null) {
                emit(AgentEvent.Error("Generation failed: $generationError"))
                return@flow
            }

            if (toolCalls.isEmpty()) {
                if (fullContent.isNotEmpty()) {
                    conversationHistory.add(LlmMessage.Assistant(fullContent, reasoningContent))
                }
                emit(AgentEvent.Done)
                return@flow
            }

            conversationHistory.add(LlmMessage.Assistant(fullContent, reasoningContent))

            for ((toolName, toolArgs) in toolCalls) {
                val result = ToolRegistry.dispatch(toolName, parseToolArgs(toolArgs))
                RuntimeLogger.i(TAG, "Tool $toolName result: ${result.take(200)}")
                emit(AgentEvent.ToolResult(toolName, result))
                conversationHistory.add(LlmMessage.ToolResult("tool_${toolName}", result))
            }
        }

        emit(AgentEvent.Done)
    }

    private fun buildMessageList(): List<LlmMessage> {
        val msgs = mutableListOf<LlmMessage>()
        msgs.add(LlmMessage.System(systemPrompt))
        val history = conversationHistory.takeLast(40)
        val totalTokens = TokenEstimator.estimateMessages(msgs + history)
        if (totalTokens > contextCompressor.getThreshold()) {
            val compressed = contextCompressor.compress(history)
            msgs.addAll(compressed)
        } else {
            msgs.addAll(history)
        }
        return msgs
    }

    private fun resolveConfig(): LlmConfig = currentConfig

    private fun resolveEngine(): LlmEngine? {
        if (preferLocal && localEnabled) {
            val localEngine = LocalEngineManager.getEngine()
            if (localEngine != null) {
                try {
                    val ready = kotlinx.coroutines.runBlocking { localEngine.isReady() }
                    if (ready) return localEngine
                } catch (_: Exception) {}
            }
        }
        if (cloudEnabled) return cloudEngine
        if (localEnabled) {
            val localEngine = LocalEngineManager.getEngine()
            if (localEngine != null) return localEngine
        }
        return null
    }

    private fun parseToolArgs(argsJson: String): Map<String, String> {
        return try {
            val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; isLenient = true }
            val obj = json.parseToJsonElement(argsJson).jsonObject
            obj.mapValues { it.value.toString().trim('"') }
        } catch (_: Exception) { emptyMap() }
    }

    private fun buildSystemPrompt(): String {
        val workspace = workspaceDir.absolutePath
        val os = System.getProperty("os.name")
        val osArch = System.getProperty("os.arch")
        val userName = System.getProperty("user.name")
        val javaVersion = System.getProperty("java.version")
        val processors = Runtime.getRuntime().availableProcessors()
        val maxMemory = Runtime.getRuntime().maxMemory() / (1024 * 1024)
        val screenInfo = try {
            val screen = java.awt.Toolkit.getDefaultToolkit().screenSize
            "${screen.width}x${screen.height}"
        } catch (_: Exception) { "unknown" }
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(Date())

        val memorySection = loadMemorySection()
        val contextSection = loadContextSection()
        val toolsSection = buildToolsSection()

        return """You are AGI, an advanced AI assistant running on a desktop computer. You can help users with a wide variety of tasks using your available tools.

## System Information
- Platform: Desktop ($os $osArch)
- User: $userName
- Java: $javaVersion
- CPU Cores: $processors
- Max Memory: ${maxMemory}MB
- Screen: $screenInfo
- Workspace: $workspace
- Current Time: $date

## Available Tools
$toolsSection

## Memory
$memorySection

## Context
$contextSection

## Guidelines
1. Always be helpful, accurate, and concise
2. Use tools when needed to accomplish tasks
3. For file operations, prefer the workspace directory unless the user specifies otherwise
4. When executing code, always consider security implications
5. Save important information to memory for future reference
6. Create tasks (todo) for complex multi-step operations
7. Use web_search to find current information
8. Use execute_code for computational tasks
9. Report errors clearly and suggest solutions
10. When uncertain, ask for clarification"""
    }

    private fun buildToolsSection(): String {
        val toolNames = ToolRegistry.getAllToolNames()
        val grouped = toolNames.groupBy { name ->
            when {
                name.startsWith("shell") || name == "execute_code" || name == "get_system_info" || name == "get_device_info" -> "System"
                name.startsWith("web") -> "Web"
                name.startsWith("read") || name.startsWith("write") || name.startsWith("list") || name.startsWith("delete") || name.startsWith("move") -> "Files"
                name.startsWith("open") || name == "set_clipboard" || name == "show_notification" || name == "take_screenshot" -> "Desktop"
                name.startsWith("todo") -> "Tasks"
                name.startsWith("cron") -> "Scheduler"
                name.startsWith("memory") || name == "session_search" -> "Memory"
                name.startsWith("context") -> "Context"
                name.startsWith("tool_permission") -> "Permissions"
                name.startsWith("list_cloud") || name.startsWith("switch_cloud") -> "Model"
                else -> "Other"
            }
        }
        return grouped.entries.map { (group, tools) ->
            "**$group**: ${tools.joinToString(", ")}"
        }.joinToString("\n")
    }

    private fun loadMemorySection(): String {
        val memoryFile = File(memoryDir, "memory.json")
        val userProfile = File(memoryDir, "user_profile.json")
        val sb = StringBuilder()
        if (memoryFile.exists()) {
            try {
                val content = memoryFile.readText()
                if (content.isNotBlank()) sb.appendLine("General memory: $content")
            } catch (_: Exception) {}
        }
        if (userProfile.exists()) {
            try {
                val content = userProfile.readText()
                if (content.isNotBlank()) sb.appendLine("User profile: $content")
            } catch (_: Exception) {}
        }
        return if (sb.isEmpty()) "No memories stored yet." else sb.toString().trim()
    }

    private fun loadContextSection(): String {
        val sb = StringBuilder()
        val ctxFiles = contextDir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()
        for (ctxFile in ctxFiles) {
            try {
                val meta = ctxFile.readText()
                val autoInject = Regex(""""auto_inject"\s*:\s*(true|false)""").find(meta)?.groupValues?.get(1) ?: "true"
                if (autoInject == "true") {
                    val id = ctxFile.nameWithoutExtension
                    val contentFile = File(contextDir, "${id}_content.txt")
                    if (contentFile.exists()) {
                        val nameMatch = Regex(""""name"\s*:\s*"([^"]*)"""").find(meta)?.groupValues?.get(1) ?: "Unknown"
                        val content = contentFile.readText().take(2000)
                        sb.appendLine("[$nameMatch]: $content")
                    }
                }
            } catch (_: Exception) {}
        }
        return if (sb.isEmpty()) "No context files." else sb.toString().trim()
    }

    fun saveCurrentSession() {
        if (conversationHistory.isEmpty()) return
        try {
            val sessionFile = File(sessionsDir, "$currentSessionId.json")
            val messages = conversationHistory.map { msg ->
                when (msg) {
                    is LlmMessage.System -> """{"role":"system","content":${kotlinx.serialization.json.Json.encodeToString(msg.content)}}"""
                    is LlmMessage.User -> """{"role":"user","content":${kotlinx.serialization.json.Json.encodeToString(msg.content)}}"""
                    is LlmMessage.Assistant -> """{"role":"assistant","content":${kotlinx.serialization.json.Json.encodeToString(msg.content)}}"""
                    is LlmMessage.ToolCall -> """{"role":"assistant","tool_call_id":"${msg.id}","name":"${msg.name}","content":${kotlinx.serialization.json.Json.encodeToString(msg.content)}}"""
                    is LlmMessage.ToolResult -> """{"role":"tool","tool_call_id":"${msg.id}","content":${kotlinx.serialization.json.Json.encodeToString(msg.result)}}"""
                }
            }
            val sessionJson = """{"id":"$currentSessionId","created_at":${System.currentTimeMillis()},"messages":[${messages.joinToString(",")}],"message_count":$messageCount}"""
            sessionFile.writeText(sessionJson)
            RuntimeLogger.i(TAG, "Session saved: $currentSessionId")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to save session: ${e.message}")
        }
    }

    fun clearHistory() {
        saveCurrentSession()
        conversationHistory.clear()
        messageCount = 0
    }

    fun getConversationHistory(): List<LlmMessage> = conversationHistory.toList()

    fun getToolCount(): Int = ToolRegistry.getAllToolNames().size

    fun getToolNames(): List<String> = ToolRegistry.getAllToolNames().toList()
}
