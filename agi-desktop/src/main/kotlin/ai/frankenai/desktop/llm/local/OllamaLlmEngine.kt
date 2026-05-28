package ai.frankenai.desktop.llm.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import ai.frankenai.desktop.llm.*
import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File
import java.util.concurrent.TimeUnit

class OllamaLlmEngine : LlmEngine {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private var ollamaAvailable = false
    private var detectedModel = ""

    override fun name(): String = "Local (Ollama)"

    override suspend fun isReady(): Boolean {
        if (ollamaAvailable && detectedModel.isNotEmpty()) return true
        return checkOllamaAvailable()
    }

    private suspend fun checkOllamaAvailable(): Boolean = withContext(Dispatchers.IO) {
        try {
            val baseUrl = getOllamaUrl()
            val request = Request.Builder()
                .url("$baseUrl/api/tags")
                .get()
                .build()
            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                RuntimeLogger.w(TAG, "Ollama not available: HTTP ${response.code}")
                return@withContext false
            }
            val body = response.body?.string() ?: return@withContext false
            val root = json.parseToJsonElement(body).jsonObject
            val models = root["models"]?.jsonArray ?: return@withContext false
            if (models.isEmpty()) {
                RuntimeLogger.w(TAG, "Ollama running but no models installed")
                return@withContext false
            }
            val modelNames = models.map { it.jsonObject["name"]?.jsonPrimitive?.content ?: "" }.filter { it.isNotEmpty() }
            if (modelNames.isNotEmpty()) {
                detectedModel = modelNames.first()
                ollamaAvailable = true
                RuntimeLogger.i(TAG, "Ollama available, detected model: $detectedModel (${modelNames.size} models)")
            }
            ollamaAvailable
        } catch (e: Exception) {
            RuntimeLogger.w(TAG, "Ollama not available: ${e.message}")
            ollamaAvailable = false
            false
        }
    }

    fun getAvailableModels(): List<String> {
        try {
            val baseUrl = getOllamaUrl()
            val request = Request.Builder()
                .url("$baseUrl/api/tags")
                .get()
                .build()
            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return emptyList()
            val body = response.body?.string() ?: return emptyList()
            val root = json.parseToJsonElement(body).jsonObject
            val models = root["models"]?.jsonArray ?: return emptyList()
            return models.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content }
        } catch (_: Exception) {
            return emptyList()
        }
    }

    fun setModel(modelName: String) {
        detectedModel = modelName
    }

    override suspend fun generate(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>?
    ): Flow<LlmResponse> = flow {
        val model = if (config.localModelPath.isNotEmpty()) {
            val file = File(config.localModelPath)
            if (file.exists()) file.nameWithoutExtension else detectedModel
        } else {
            detectedModel
        }

        if (model.isEmpty()) {
            emit(LlmResponse.Error("No Ollama model available. Install Ollama and pull a model."))
            return@flow
        }

        val jsonMessages = buildJsonArray {
            for (msg in messages) {
                when (msg) {
                    is LlmMessage.System -> add(buildJsonObject {
                        put("role", JsonPrimitive("system"))
                        put("content", JsonPrimitive(msg.content))
                    })
                    is LlmMessage.User -> add(buildJsonObject {
                        put("role", JsonPrimitive("user"))
                        put("content", JsonPrimitive(msg.content))
                    })
                    is LlmMessage.Assistant -> add(buildJsonObject {
                        put("role", JsonPrimitive("assistant"))
                        put("content", JsonPrimitive(msg.content))
                    })
                    is LlmMessage.ToolCall -> add(buildJsonObject {
                        put("role", JsonPrimitive("assistant"))
                        put("content", JsonPrimitive(msg.content.ifEmpty { msg.name }))
                    })
                    is LlmMessage.ToolResult -> add(buildJsonObject {
                        put("role", JsonPrimitive("tool"))
                        put("content", JsonPrimitive(msg.result))
                    })
                }
            }
        }

        val toolPrompt = if (!tools.isNullOrEmpty()) buildToolPrompt(tools) else ""

        val requestJson = buildJsonObject {
            put("model", JsonPrimitive(model))
            put("messages", jsonMessages)
            put("stream", JsonPrimitive(true))
            put("options", buildJsonObject {
                put("num_predict", JsonPrimitive(config.maxTokens))
                put("temperature", JsonPrimitive(config.temperature.toDouble()))
            })
            if (toolPrompt.isNotEmpty()) {
                put("system", JsonPrimitive(toolPrompt))
            }
        }

        val baseUrl = getOllamaUrl()
        val request = Request.Builder()
            .url("$baseUrl/api/chat")
            .post(requestJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        try {
            val response = withContext(Dispatchers.IO) { client.newCall(request).execute() }
            val body = response.body ?: run {
                emit(LlmResponse.Error("Empty response from Ollama"))
                return@flow
            }

            if (!response.isSuccessful) {
                val errorBody = withContext(Dispatchers.IO) { body.string() }
                emit(LlmResponse.Error("Ollama error ${response.code}: ${errorBody.take(500)}"))
                return@flow
            }

            withContext(Dispatchers.IO) {
                body.byteStream().bufferedReader().use { reader ->
                    var fullContent = StringBuilder()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        try {
                            val chunk = json.parseToJsonElement(line).jsonObject
                            val content = chunk["message"]?.jsonObject?.get("content")?.jsonPrimitive?.content ?: ""
                            if (content.isNotEmpty()) {
                                fullContent.append(content)
                                emit(LlmResponse.Text(content))
                            }
                            val done = chunk["done"]?.jsonPrimitive?.content?.toBoolean() ?: false
                            if (done) break
                        } catch (_: Exception) {}
                    }
                    val parsed = parseToolCalls(fullContent.toString())
                    for (call in parsed) {
                        emit(call)
                    }
                }
            }
            emit(LlmResponse.End)
        } catch (e: Exception) {
            emit(LlmResponse.Error("Ollama request failed: ${e.message}"))
        }
    }

    private fun buildToolPrompt(tools: List<ToolDefinition>): String {
        val sb = StringBuilder()
        sb.append("\nAVAILABLE TOOLS:\n")
        for (tool in tools) {
            val params = if (tool.parameters.isEmpty()) "{}"
            else tool.parameters.entries.joinToString(", ") { "\"${it.key}\": \"${it.value.description}\"" }
            sb.append("- ${tool.name}: ${tool.description} â†?{$params}\n")
        }
        sb.append("\nTOOL CALL FORMAT: <<tool_call:{\"name\":\"tool_name\",\"arguments\":{\"key\":\"value\"}}>>\n")
        return sb.toString()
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

    fun getOllamaUrl(): String {
        return System.getProperty("ollama.url") ?: "http://localhost:11434"
    }

    companion object {
        private const val TAG = "OllamaLlm"
    }
}
