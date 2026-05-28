package ai.frankenai.desktop.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class CloudLlmEngine : LlmEngine {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun name(): String = "cloud"

    override suspend fun isReady(): Boolean = true

    override suspend fun generate(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>?
    ): Flow<LlmResponse> = flow {
        if (config.cloudApiKey.isBlank()) {
            emit(LlmResponse.Error("Cloud API key not configured"))
            return@flow
        }

        val jsonMessages = buildJsonArray {
            for (msg in messages) {
                when (msg) {
                    is LlmMessage.System -> add(buildJsonObject {
                        put("role", "system")
                        put("content", msg.content)
                    })
                    is LlmMessage.User -> add(buildJsonObject {
                        put("role", "user")
                        put("content", msg.content)
                    })
                    is LlmMessage.Assistant -> add(buildJsonObject {
                        put("role", "assistant")
                        put("content", msg.content)
                    })
                    is LlmMessage.ToolCall -> add(buildJsonObject {
                        put("role", "assistant")
                        put("content", msg.content)
                    })
                    is LlmMessage.ToolResult -> add(buildJsonObject {
                        put("role", "tool")
                        put("content", msg.result)
                    })
                }
            }
        }

        val requestJson = buildJsonObject {
            put("model", config.cloudModel)
            put("messages", jsonMessages)
            put("max_tokens", config.maxTokens)
            put("temperature", config.temperature.toDouble())
            put("stream", true)

            if (!tools.isNullOrEmpty()) {
                put("tools", buildJsonArray {
                    for (tool in tools) {
                        add(buildJsonObject {
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", buildParametersSchema(tool.parameters))
                            })
                        })
                    }
                })
            }
        }

        val provider = CloudProviderManager.getProvider(config.cloudProviderId)
        val (url, headers) = provider.buildRequest(config, requestJson.toString())

        val request = Request.Builder()
            .url(url)
            .apply { headers.forEach { (k, v) -> addHeader(k, v) } }
            .post(requestJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        try {
            val response = withContext(Dispatchers.IO) { client.newCall(request).execute() }
            val body = response.body ?: run {
                emit(LlmResponse.Error("Empty response body"))
                return@flow
            }

            if (!response.isSuccessful) {
                val errorBody = withContext(Dispatchers.IO) { body.string() }
                emit(LlmResponse.Error("API error ${response.code}: ${errorBody.take(500)}"))
                return@flow
            }

            withContext(Dispatchers.IO) {
                body.byteStream().bufferedReader().use { reader ->
                    var currentToolId = ""
                    var currentToolName = ""
                    val currentToolArgs = StringBuilder()

                    while (true) {
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data: ")) continue
                        val data = line.removePrefix("data: ").trim()
                        if (data == "[DONE]") break

                        try {
                            val chunk = json.parseToJsonElement(data).jsonObject
                            val choices = chunk["choices"]?.jsonArray ?: continue
                            if (choices.isEmpty()) continue

                            val delta = choices[0].jsonObject["delta"]?.jsonObject ?: continue

                            delta["content"]?.jsonPrimitive?.content?.let { content ->
                                if (content.isNotEmpty()) {
                                    emit(LlmResponse.Text(content))
                                }
                            }

                            delta["tool_calls"]?.jsonArray?.firstOrNull()?.jsonObject?.let { toolCall ->
                                toolCall["id"]?.jsonPrimitive?.content?.let { id ->
                                    if (id.isNotEmpty()) currentToolId = id
                                }
                                toolCall["function"]?.jsonObject?.let { func ->
                                    func["name"]?.jsonPrimitive?.content?.let { name ->
                                        if (name.isNotEmpty()) currentToolName = name
                                    }
                                    func["arguments"]?.jsonPrimitive?.content?.let { args ->
                                        currentToolArgs.append(args)
                                    }
                                }
                            }

                            val finishReason = choices[0].jsonObject["finish_reason"]?.jsonPrimitive?.content
                            if (finishReason == "tool_calls" && currentToolName.isNotEmpty()) {
                                emit(LlmResponse.ToolCall(currentToolId, currentToolName, currentToolArgs.toString()))
                                currentToolId = ""
                                currentToolName = ""
                                currentToolArgs.clear()
                            }
                        } catch (_: Exception) {}
                    }
                }
            }
            emit(LlmResponse.End)
        } catch (e: Exception) {
            emit(LlmResponse.Error("Request failed: ${e.message}"))
        }
    }

    private fun buildParametersSchema(params: Map<String, ToolParam>): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            params.forEach { (name, param) ->
                put(name, buildJsonObject {
                    put("type", param.type)
                    put("description", param.description)
                    param.enum?.let { e ->
                        put("enum", buildJsonArray { e.forEach { add(JsonPrimitive(it)) } })
                    }
                })
            }
        })
        put("required", buildJsonArray {
            params.filter { it.value.required }.keys.forEach { add(JsonPrimitive(it)) }
        })
    }
}
