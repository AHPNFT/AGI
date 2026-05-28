package ai.frankenai.desktop.llm.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import ai.frankenai.desktop.llm.*
import ai.frankenai.desktop.util.RuntimeLogger
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

class LlamaCppEngine : LlmEngine {

    private var llamaCppPath: String = ""
    private var loadedModel: String = ""
    private var isModelLoaded = false
    private var llamaProcess: Process? = null

    override fun name(): String = "Local (llama.cpp)"

    override suspend fun isReady(): Boolean {
        if (llamaCppPath.isEmpty()) {
            llamaCppPath = findLlamaCppBinary()
        }
        return llamaCppPath.isNotEmpty()
    }

    fun checkReady(): Boolean {
        if (llamaCppPath.isEmpty()) {
            llamaCppPath = findLlamaCppBinary()
        }
        return llamaCppPath.isNotEmpty()
    }

    private fun findLlamaCppBinary(): String {
        val candidates = listOf(
            "llama-cli",
            "llama.cpp",
            "main",
            "llama",
            "/usr/local/bin/llama-cli",
            "/usr/bin/llama-cli",
            "C:\\llama.cpp\\llama-cli.exe",
            "C:\\llama.cpp\\main.exe",
            System.getProperty("user.home") + "\\llama.cpp\\llama-cli.exe"
        )
        for (candidate in candidates) {
            try {
                val proc = ProcessBuilder(candidate, "--help")
                    .redirectErrorStream(true)
                    .start()
                proc.waitFor()
                if (proc.exitValue() == 0 || proc.exitValue() == 1) {
                    RuntimeLogger.i(TAG, "Found llama.cpp at: $candidate")
                    return candidate
                }
            } catch (_: Exception) {}
        }
        val path = System.getenv("LLAMA_CPP_PATH")
        if (!path.isNullOrEmpty() && File(path).exists()) {
            RuntimeLogger.i(TAG, "Found llama.cpp from env: $path")
            return path
        }
        return ""
    }

    fun setLlamaCppPath(path: String) {
        llamaCppPath = path
    }

    fun setModel(modelPath: String) {
        loadedModel = modelPath
        isModelLoaded = File(modelPath).exists()
    }

    fun getLoadedModel(): String = loadedModel

    fun isModelLoaded(): Boolean = isModelLoaded

    fun scanGgufModels(searchDirs: List<String> = defaultSearchDirs()): List<GgufModelInfo> {
        val models = mutableListOf<GgufModelInfo>()
        for (dir in searchDirs) {
            val directory = File(dir)
            if (!directory.exists() || !directory.isDirectory) continue
            directory.walkTopDown().maxDepth(3).forEach { file ->
                if (file.isFile && file.name.endsWith(".gguf", ignoreCase = true)) {
                    val sizeMB = file.length() / 1024 / 1024
                    models.add(GgufModelInfo(
                        name = file.nameWithoutExtension,
                        path = file.absolutePath,
                        sizeMB = sizeMB,
                        fileName = file.name
                    ))
                }
            }
        }
        return models.sortedByDescending { it.sizeMB }
    }

    private fun defaultSearchDirs(): List<String> {
        val home = System.getProperty("user.home")
        return listOf(
            "$home/.cache/llama.cpp",
            "$home/llama.cpp/models",
            "$home/.ollama/models",
            "$home/.local/share/ollama/models",
            "C:\\llama.cpp\\models",
            "D:\\llama.cpp\\models",
            "$home/Downloads",
            "$home/Desktop"
        )
    }

    override suspend fun generate(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>?
    ): Flow<LlmResponse> = flow {
        val modelPath = if (config.localModelPath.isNotEmpty()) config.localModelPath else loadedModel
        if (modelPath.isEmpty()) {
            emit(LlmResponse.Error("No GGUF model specified. Set a model path in settings."))
            return@flow
        }
        if (!File(modelPath).exists()) {
            emit(LlmResponse.Error("Model file not found: $modelPath"))
            return@flow
        }
        if (llamaCppPath.isEmpty()) {
            emit(LlmResponse.Error("llama.cpp not found. Install llama.cpp or set LLAMA_CPP_PATH."))
            return@flow
        }

        val prompt = buildPrompt(messages, tools)

        val args = mutableListOf(
            llamaCppPath,
            "-m", modelPath,
            "-p", prompt,
            "-n", config.maxTokens.toString(),
            "--temp", config.temperature.toString(),
            "-ngl", "99",
            "-c", "4096",
            "--no-display-prompt"
        )

        try {
            val processBuilder = ProcessBuilder(args)
                .redirectErrorStream(true)
            val process = withContext(Dispatchers.IO) { processBuilder.start() }
            llamaProcess = process

            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val output = StringBuilder()
            var line: String?
            while (withContext(Dispatchers.IO) { reader.readLine() }.also { line = it } != null) {
                val text = line ?: continue
                output.append(text).append("\n")
                val cleaned = cleanLlamaOutput(text)
                if (cleaned.isNotEmpty()) {
                    emit(LlmResponse.Text(cleaned))
                }
            }

            withContext(Dispatchers.IO) { process.waitFor() }
            llamaProcess = null

            val fullText = output.toString()
            val toolCalls = parseToolCalls(fullText)
            for (call in toolCalls) {
                emit(call)
            }
            emit(LlmResponse.End)
        } catch (e: Exception) {
            emit(LlmResponse.Error("llama.cpp error: ${e.message}"))
        }
    }

    fun stopGeneration() {
        llamaProcess?.destroy()
        llamaProcess = null
    }

    private fun buildPrompt(messages: List<LlmMessage>, tools: List<ToolDefinition>?): String {
        val sb = StringBuilder()
        for (msg in messages) {
            when (msg) {
                is LlmMessage.System -> sb.append("[INST] <<SYS>>\n${msg.content}\n<</SYS>>\n")
                is LlmMessage.User -> sb.append("${msg.content} [/INST]\n")
                is LlmMessage.Assistant -> sb.append("${msg.content}\n")
                is LlmMessage.ToolCall -> sb.append("[TOOL_CALL] ${msg.name}(${msg.arguments})\n")
                is LlmMessage.ToolResult -> sb.append("[TOOL_RESULT] ${msg.result}\n")
            }
        }
        if (!tools.isNullOrEmpty()) {
            sb.append("\nAVAILABLE TOOLS:\n")
            for (tool in tools) {
                val params = tool.parameters.entries.joinToString(", ") { "\"${it.key}\": ${it.value.description}" }
                sb.append("- ${tool.name}: ${tool.description} â†?{$params}\n")
            }
            sb.append("\nTOOL CALL FORMAT: <<tool_call:{\"name\":\"tool_name\",\"arguments\":{\"key\":\"value\"}}>>\n")
        }
        return sb.toString()
    }

    private fun cleanLlamaOutput(text: String): String {
        var cleaned = text
        val patterns = listOf(
            Regex("""^llama_\w+:\s*"""),
            Regex("""^\[.*?\]\s*"""),
            Regex("""^load_time\s*=.*"""),
            Regex("""^prompt_tokens\s*=.*"""),
            Regex("""^eval\s*=.*"""),
            Regex("""^\s*\d+\s*$""")
        )
        for (p in patterns) {
            cleaned = p.replace(cleaned, "")
        }
        return cleaned.trim()
    }

    private fun parseToolCalls(text: String): List<LlmResponse.ToolCall> {
        val results = mutableListOf<LlmResponse.ToolCall>()
        val regex = Regex("""<<tool_call:(.+?)>>""")
        regex.findAll(text).forEachIndexed { index, match ->
            try {
                val jsonStr = match.groupValues[1]
                val name = Regex(""""name"\s*:\s*"([^"]+)"""").find(jsonStr)?.groupValues?.get(1) ?: return@forEachIndexed
                val args = Regex(""""arguments"\s*:\s*(\{.+?\})""").find(jsonStr)?.groupValues?.get(1) ?: "{}"
                results.add(LlmResponse.ToolCall(id = "call_$index", name = name, arguments = args))
            } catch (_: Exception) {}
        }
        return results
    }

    companion object {
        private const val TAG = "LlamaCpp"
    }
}

data class GgufModelInfo(
    val name: String,
    val path: String,
    val sizeMB: Long,
    val fileName: String
)
