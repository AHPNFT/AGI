package ai.frankenai.nativeapp.llm.cloud

import android.content.Context
import android.util.Log
import ai.frankenai.nativeapp.util.TokenUsageTracker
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
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import ai.frankenai.nativeapp.llm.LlmConfig
import ai.frankenai.nativeapp.llm.LlmEngine
import ai.frankenai.nativeapp.llm.LlmMessage
import ai.frankenai.nativeapp.llm.LlmResponse
import ai.frankenai.nativeapp.llm.ToolDefinition
import java.util.concurrent.TimeUnit

class CloudLlmEngine(private val context: Context) : LlmEngine {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun name(): String = "Cloud LLM"

    override suspend fun isReady(): Boolean = true

    private val modelAliases = mapOf(
        "glm-4-flash" to "glm-4-flash-250414",
        "glm-4-air" to "glm-4-air-250414",
        "glm-4-long" to "glm-4-long-250414",
        "glm-4-flashx" to "glm-4-flashx-250414"
    )

    private fun resolveModelName(model: String, providerId: String): String {
        if (providerId == "zhipu") {
            return modelAliases[model] ?: model
        }
        return model
    }

    override suspend fun generate(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>?
    ): Flow<LlmResponse> = flow {
        if (config.cloudApiKey.isEmpty()) {
            emit(LlmResponse.Error("Cloud API key not configured"))
            return@flow
        }

        val resolvedConfig = config.copy(
            cloudModel = resolveModelName(config.cloudModel, config.cloudProviderId)
        )

        try {
            val response = withContext(Dispatchers.IO) {
                when (resolvedConfig.cloudProviderId) {
                    "google" -> callGeminiApi(messages, resolvedConfig, tools)
                    "anthropic" -> callAnthropicApi(messages, resolvedConfig, tools)
                    else -> callOpenAiCompatibleApi(messages, resolvedConfig, tools)
                }
            }
            response.responses.forEach { resp ->
                emit(resp)
            }
            if (response.promptTokens > 0 || response.completionTokens > 0) {
                TokenUsageTracker.recordUsage(
                    context,
                    resolvedConfig.cloudModel,
                    response.promptTokens,
                    response.completionTokens
                )
            }
            emit(LlmResponse.End)
        } catch (e: Exception) {
            Log.e(TAG, "Cloud API error", e)
            emit(LlmResponse.Error("Cloud API error: ${e.message}"))
        }
    }

    private data class ApiResponse(
        val responses: List<LlmResponse>,
        val promptTokens: Int = 0,
        val completionTokens: Int = 0
    )

    private fun callOpenAiCompatibleApi(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>?
    ): ApiResponse {
        val url = "${config.cloudApiUrl.trimEnd('/')}/chat/completions"
        val isDeepSeek = config.cloudModel.contains("deepseek", ignoreCase = true)

        val messagesArray = buildJsonArray {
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
                        if (isDeepSeek && msg.reasoningContent.isNotEmpty()) {
                            put("reasoning_content", msg.reasoningContent)
                        }
                    })
                    is LlmMessage.ToolCall -> add(buildJsonObject {
                        put("role", "assistant")
                        put("content", if (msg.content.isNotEmpty()) msg.content else null as String?)
                        if (isDeepSeek && msg.reasoningContent.isNotEmpty()) {
                            put("reasoning_content", msg.reasoningContent)
                        }
                        put("tool_calls", buildJsonArray {
                            add(buildJsonObject {
                                put("id", msg.id)
                                put("type", "function")
                                put("function", buildJsonObject {
                                    put("name", msg.name)
                                    put("arguments", msg.arguments)
                                })
                            })
                        })
                    })
                    is LlmMessage.ToolResult -> add(buildJsonObject {
                        put("role", "tool")
                        put("tool_call_id", msg.id)
                        put("content", msg.result)
                    })
                }
            }
        }

        val requestBody = buildJsonObject {
            put("model", config.cloudModel)
            put("messages", messagesArray)
            put("temperature", config.temperature.toDouble())
            put("max_tokens", config.maxTokens)
            if (isDeepSeek) {
                put("stream", false)
            }
            tools?.let { toolList ->
                if (toolList.isNotEmpty()) {
                    put("tools", buildJsonArray {
                        for (tool in toolList) {
                            add(buildJsonObject {
                                put("type", "function")
                                put("function", buildJsonObject {
                                    put("name", tool.name)
                                    put("description", tool.description)
                                    put("parameters", buildJsonObject {
                                        put("type", "object")
                                        put("properties", buildJsonObject {
                                            for ((name, param) in tool.parameters) {
                                                put(name, buildJsonObject {
                                                    put("type", param.type)
                                                    put("description", param.description)
                                                })
                                            }
                                        })
                                        put("required", buildJsonArray {
                                            for ((name, param) in tool.parameters) {
                                                if (param.required) add(JsonPrimitive(name))
                                            }
                                        })
                                    })
                                })
                            })
                        }
                    })
                }
            }
        }

        val body = json.encodeToString(JsonObject.serializer(), requestBody)
            .toRequestBody("application/json".toMediaType())

        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${config.cloudApiKey}")
            .addHeader("Content-Type", "application/json")
            .post(body)
            .build()

        val response = client.newCall(request).execute()
        val responseBody = response.body?.string() ?: return ApiResponse(listOf(LlmResponse.Error("Empty response")))

        if (!response.isSuccessful) {
            Log.e(TAG, "OpenAI API error: $responseBody")
            return ApiResponse(listOf(LlmResponse.Error("API error ${response.code}: ${responseBody.take(200)}")))
        }

        return parseOpenAiResponse(responseBody, isDeepSeek)
    }

    private fun parseOpenAiResponse(responseBody: String, isDeepSeek: Boolean = false): ApiResponse {
        try {
            val root = json.parseToJsonElement(responseBody) as JsonObject
            val choices = root["choices"] as? JsonArray ?: return ApiResponse(listOf(LlmResponse.Error("No choices in response")))
            val firstChoice = choices.first() as? JsonObject ?: return ApiResponse(listOf(LlmResponse.Error("Invalid choice")))
            val message = firstChoice["message"] as? JsonObject ?: return ApiResponse(listOf(LlmResponse.Error("No message")))

            val usage = root["usage"] as? JsonObject
            val promptTokens = (usage?.get("prompt_tokens") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
            val completionTokens = (usage?.get("completion_tokens") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0

            val reasoningContent = if (isDeepSeek) {
                (message["reasoning_content"] as? JsonPrimitive)?.content ?: ""
            } else {
                ""
            }

            val toolCalls = message["tool_calls"] as? JsonArray
            if (toolCalls != null && toolCalls.isNotEmpty()) {
                val responses = mutableListOf<LlmResponse>()
                val textContent = (message["content"] as? JsonPrimitive)?.content
                if (!textContent.isNullOrBlank()) {
                    responses.add(LlmResponse.Text(textContent, reasoningContent))
                }

                for (toolCallElement in toolCalls) {
                    val toolCall = toolCallElement as? JsonObject ?: continue
                    val function = toolCall["function"] as? JsonObject ?: continue
                    val name = (function["name"] as? JsonPrimitive)?.content ?: ""
                    val arguments = (function["arguments"] as? JsonPrimitive)?.content ?: "{}"
                    val id = (toolCall["id"] as? JsonPrimitive)?.content ?: "call_${responses.size}"
                    responses.add(LlmResponse.ToolCall(id = id, name = name, arguments = arguments, reasoningContent = if (responses.isEmpty()) reasoningContent else ""))
                }

                if (responses.isEmpty()) {
                    return ApiResponse(listOf(LlmResponse.Error("Invalid tool call")), promptTokens, completionTokens)
                }
                return ApiResponse(responses, promptTokens, completionTokens)
            }

            val content = (message["content"] as? JsonPrimitive)?.content

            return if (content != null) ApiResponse(listOf(LlmResponse.Text(content, reasoningContent)), promptTokens, completionTokens)
            else ApiResponse(listOf(LlmResponse.Error("Empty response content")))
        } catch (e: Exception) {
            Log.e(TAG, "Parse OpenAI response error", e)
            return ApiResponse(listOf(LlmResponse.Error("Parse error: ${e.message}")))
        }
    }

    private fun callAnthropicApi(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>?
    ): ApiResponse {
        val url = "${config.cloudApiUrl.trimEnd('/')}/v1/messages"

        var systemPrompt = ""
        val messagesArray = buildJsonArray {
            for (msg in messages) {
                when (msg) {
                    is LlmMessage.System -> {
                        systemPrompt = msg.content
                    }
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
                        put("content", buildJsonArray {
                            if (msg.content.isNotEmpty()) {
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", msg.content)
                                })
                            }
                            add(buildJsonObject {
                                put("type", "tool_use")
                                put("id", msg.id)
                                put("name", msg.name)
                                put("input", Json.parseToJsonElement(msg.arguments))
                            })
                        })
                    })
                    is LlmMessage.ToolResult -> add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonArray {
                            add(buildJsonObject {
                                put("type", "tool_result")
                                put("tool_use_id", msg.id)
                                put("content", msg.result)
                            })
                        })
                    })
                }
            }
        }

        val requestBody = buildJsonObject {
            put("model", config.cloudModel)
            put("messages", messagesArray)
            put("max_tokens", config.maxTokens)
            if (systemPrompt.isNotEmpty()) {
                put("system", systemPrompt)
            }
            tools?.let { toolList ->
                if (toolList.isNotEmpty()) {
                    put("tools", buildJsonArray {
                        for (tool in toolList) {
                            add(buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("input_schema", buildJsonObject {
                                    put("type", "object")
                                    put("properties", buildJsonObject {
                                        for ((name, param) in tool.parameters) {
                                            put(name, buildJsonObject {
                                                put("type", param.type)
                                                put("description", param.description)
                                            })
                                        }
                                    })
                                    put("required", buildJsonArray {
                                        for ((name, param) in tool.parameters) {
                                            if (param.required) add(JsonPrimitive(name))
                                        }
                                    })
                                })
                            })
                        }
                    })
                }
            }
        }

        val body = json.encodeToString(JsonObject.serializer(), requestBody)
            .toRequestBody("application/json".toMediaType())

        val request = Request.Builder()
            .url(url)
            .addHeader("x-api-key", config.cloudApiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .post(body)
            .build()

        val response = client.newCall(request).execute()
        val responseBody = response.body?.string() ?: return ApiResponse(listOf(LlmResponse.Error("Empty response")))

        if (!response.isSuccessful) {
            Log.e(TAG, "Anthropic API error: $responseBody")
            return ApiResponse(listOf(LlmResponse.Error("API error ${response.code}: ${responseBody.take(200)}")))
        }

        return parseAnthropicResponse(responseBody)
    }

    private fun parseAnthropicResponse(responseBody: String): ApiResponse {
        try {
            val root = json.parseToJsonElement(responseBody) as JsonObject
            val content = root["content"] as? JsonArray ?: return ApiResponse(listOf(LlmResponse.Error("No content")))

            val usage = root["usage"] as? JsonObject
            val promptTokens = (usage?.get("input_tokens") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
            val completionTokens = (usage?.get("output_tokens") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0

            val responses = mutableListOf<LlmResponse>()
            val sb = StringBuilder()
            for (block in content) {
                val blockObj = block as? JsonObject ?: continue
                val type = (blockObj["type"] as? JsonPrimitive)?.content
                when (type) {
                    "text" -> {
                        val text = (blockObj["text"] as? JsonPrimitive)?.content
                        if (text != null) sb.append(text)
                    }
                    "tool_use" -> {
                        val name = (blockObj["name"] as? JsonPrimitive)?.content ?: ""
                        val id = (blockObj["id"] as? JsonPrimitive)?.content ?: "tool_${responses.size}"
                        val input = blockObj["input"]?.toString() ?: "{}"
                        if (sb.isNotEmpty()) {
                            responses.add(LlmResponse.Text(sb.toString()))
                            sb.clear()
                        }
                        responses.add(LlmResponse.ToolCall(id = id, name = name, arguments = input))
                    }
                }
            }

            if (sb.isNotEmpty()) {
                responses.add(0, LlmResponse.Text(sb.toString()))
            }

            return if (responses.isNotEmpty()) ApiResponse(responses, promptTokens, completionTokens)
            else ApiResponse(listOf(LlmResponse.Error("Empty response text")))
        } catch (e: Exception) {
            Log.e(TAG, "Parse Anthropic response error", e)
            return ApiResponse(listOf(LlmResponse.Error("Parse error: ${e.message}")))
        }
    }

    private fun callGeminiApi(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>?
    ): ApiResponse {
        val url = "${config.cloudApiUrl.trimEnd('/')}/models/${config.cloudModel}:generateContent?key=${config.cloudApiKey}"

        val contents = buildJsonArray {
            for (msg in messages) {
                when (msg) {
                    is LlmMessage.User -> add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", msg.content) })
                        })
                    })
                    is LlmMessage.Assistant -> add(buildJsonObject {
                        put("role", "model")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", msg.content) })
                        })
                    })
                    is LlmMessage.ToolCall -> add(buildJsonObject {
                        put("role", "model")
                        put("parts", buildJsonArray {
                            if (msg.content.isNotEmpty()) {
                                add(buildJsonObject { put("text", msg.content) })
                            }
                            add(buildJsonObject {
                                put("functionCall", buildJsonObject {
                                    put("name", msg.name)
                                    put("args", Json.parseToJsonElement(msg.arguments))
                                })
                            })
                        })
                    })
                    is LlmMessage.ToolResult -> add(buildJsonObject {
                        put("role", "function")
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put("functionResponse", buildJsonObject {
                                    put("name", "tool_response")
                                    put("response", buildJsonObject {
                                        put("result", msg.result)
                                    })
                                })
                            })
                        })
                    })
                    is LlmMessage.System -> {}
                }
            }
        }

        val requestBody = buildJsonObject {
            put("contents", contents)
            put("generationConfig", buildJsonObject {
                put("temperature", config.temperature.toDouble())
                put("maxOutputTokens", config.maxTokens)
            })
            tools?.let { toolList ->
                if (toolList.isNotEmpty()) {
                    put("tools", buildJsonArray {
                        add(buildJsonObject {
                            put("functionDeclarations", buildJsonArray {
                                for (tool in toolList) {
                                    add(buildJsonObject {
                                        put("name", tool.name)
                                        put("description", tool.description)
                                        val params = buildJsonObject {
                                            put("type", "object")
                                            put("properties", buildJsonObject {
                                                for ((name, param) in tool.parameters) {
                                                    put(name, buildJsonObject {
                                                        put("type", param.type)
                                                        put("description", param.description)
                                                    })
                                                }
                                            })
                                            put("required", buildJsonArray {
                                                for ((name, param) in tool.parameters) {
                                                    if (param.required) add(JsonPrimitive(name))
                                                }
                                            })
                                        }
                                        put("parameters", params)
                                    })
                                }
                            })
                        })
                    })
                }
            }
        }

        val body = json.encodeToString(JsonObject.serializer(), requestBody)
            .toRequestBody("application/json".toMediaType())

        val request = Request.Builder()
            .url(url)
            .post(body)
            .build()

        val response = client.newCall(request).execute()
        val responseBody = response.body?.string() ?: return ApiResponse(listOf(LlmResponse.Error("Empty response")))

        if (!response.isSuccessful) {
            Log.e(TAG, "Gemini API error: $responseBody")
            return ApiResponse(listOf(LlmResponse.Error("API error ${response.code}: ${responseBody.take(200)}")))
        }

        return parseGeminiResponse(responseBody)
    }

    private fun parseGeminiResponse(responseBody: String): ApiResponse {
        try {
            val root = json.parseToJsonElement(responseBody) as JsonObject
            val candidates = root["candidates"] as? JsonArray ?: return ApiResponse(listOf(LlmResponse.Error("No candidates")))
            val firstCandidate = candidates.first() as? JsonObject ?: return ApiResponse(listOf(LlmResponse.Error("Invalid candidate")))
            val content = firstCandidate["content"] as? JsonObject ?: return ApiResponse(listOf(LlmResponse.Error("No content")))
            val parts = content["parts"] as? JsonArray ?: return ApiResponse(listOf(LlmResponse.Error("No parts")))

            val usageMetadata = root["usageMetadata"] as? JsonObject
            val promptTokens = (usageMetadata?.get("promptTokenCount") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
            val completionTokens = (usageMetadata?.get("candidatesTokenCount") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0

            val responses = mutableListOf<LlmResponse>()
            val sb = StringBuilder()
            for (part in parts) {
                val partObj = part as? JsonObject ?: continue
                val text = (partObj["text"] as? JsonPrimitive)?.content
                if (text != null) {
                    sb.append(text)
                }
                val functionCall = partObj["functionCall"] as? JsonObject
                if (functionCall != null) {
                    val name = (functionCall["name"] as? JsonPrimitive)?.content ?: ""
                    val args = functionCall["args"]?.toString() ?: "{}"
                    if (sb.isNotEmpty()) {
                        responses.add(LlmResponse.Text(sb.toString()))
                        sb.clear()
                    }
                    responses.add(LlmResponse.ToolCall(id = "cloud_call_${responses.size}", name = name, arguments = args))
                }
            }

            if (sb.isNotEmpty()) {
                responses.add(LlmResponse.Text(sb.toString()))
            }

            return if (responses.isNotEmpty()) ApiResponse(responses, promptTokens, completionTokens)
            else ApiResponse(listOf(LlmResponse.Error("Empty response text")))
        } catch (e: Exception) {
            Log.e(TAG, "Parse Gemini response error", e)
            return ApiResponse(listOf(LlmResponse.Error("Parse error: ${e.message}")))
        }
    }

    companion object {
        private const val TAG = "CloudLlm"
    }
}
