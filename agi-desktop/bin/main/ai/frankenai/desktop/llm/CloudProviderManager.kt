package ai.frankenai.desktop.llm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class CloudProvider(
    val id: String,
    val name: String,
    val defaultUrl: String,
    val defaultModel: String
) {
    fun buildRequest(config: LlmConfig, body: String): Pair<String, Map<String, String>> {
        return when (id) {
            "openai" -> {
                val url = config.cloudApiUrl.trimEnd('/') + "/chat/completions"
                url to mapOf(
                    "Authorization" to "Bearer ${config.cloudApiKey}",
                    "Content-Type" to "application/json"
                )
            }
            "anthropic" -> {
                val url = config.cloudApiUrl.trimEnd('/') + "/messages"
                url to mapOf(
                    "x-api-key" to config.cloudApiKey,
                    "anthropic-version" to "2023-06-01",
                    "Content-Type" to "application/json"
                )
            }
            "google" -> {
                val url = "${config.cloudApiUrl.trimEnd('/')}/models/${config.cloudModel}:streamGenerateContent?alt=sse&key=${config.cloudApiKey}"
                url to mapOf("Content-Type" to "application/json")
            }
            "deepseek" -> {
                val url = config.cloudApiUrl.trimEnd('/') + "/chat/completions"
                url to mapOf(
                    "Authorization" to "Bearer ${config.cloudApiKey}",
                    "Content-Type" to "application/json"
                )
            }
            else -> {
                val url = config.cloudApiUrl.trimEnd('/') + "/chat/completions"
                url to mapOf(
                    "Authorization" to "Bearer ${config.cloudApiKey}",
                    "Content-Type" to "application/json"
                )
            }
        }
    }
}

object CloudProviderManager {
    private val providers = mutableMapOf<String, CloudProvider>()

    init {
        register(CloudProvider("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o"))
        register(CloudProvider("anthropic", "Anthropic", "https://api.anthropic.com/v1", "claude-sonnet-4-20250514"))
        register(CloudProvider("google", "Google", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.0-flash"))
        register(CloudProvider("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"))
        register(CloudProvider("qwen", "Qwen", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"))
        register(CloudProvider("doubao", "Doubao", "https://ark.cn-beijing.volces.com/api/v3", "doubao-pro-32k"))
        register(CloudProvider("moonshot", "Moonshot", "https://api.moonshot.cn/v1", "moonshot-v1-8k"))
        register(CloudProvider("zhipu", "Zhipu", "https://open.bigmodel.cn/api/paas/v4", "glm-4"))
        register(CloudProvider("minimax", "MiniMax", "https://api.minimax.chat/v1", "MiniMax-Text-01"))
        register(CloudProvider("yi", "Yi", "https://api.lingyiwanwu.com/v1", "yi-lightning"))
        register(CloudProvider("baichuan", "Baichuan", "https://api.baichuan-ai.com/v1", "Baichuan4"))
        register(CloudProvider("stepfun", "StepFun", "https://api.stepfun.com/v1", "step-2-16k"))
        register(CloudProvider("siliconflow", "SiliconFlow", "https://api.siliconflow.cn/v1", "Qwen/Qwen2.5-72B-Instruct"))
    }

    fun register(provider: CloudProvider) { providers[provider.id] = provider }
    fun getProvider(id: String): CloudProvider = providers[id] ?: providers["openai"]!!
    fun getAllProviders(): List<CloudProvider> = providers.values.toList()
}
