package ai.agi.nativeapp.ui.screen

data class CloudProvider(
    val id: String,
    val name: String,
    val description: String,
    val apiUrl: String,
    val models: List<CloudModelInfo>,
    val apiKeyUrl: String,
    val iconEmoji: String = "☁️"
)

data class CloudModelInfo(
    val id: String,
    val name: String,
    val description: String = ""
)

val CLOUD_PROVIDERS = listOf(
    CloudProvider(
        id = "zhipu",
        name = "智谱 AI",
        description = "GLM系列大模型，国产领先",
        apiUrl = "https://open.bigmodel.cn/api/paas/v4",
        models = listOf(
            CloudModelInfo("glm-4-plus", "GLM-4 Plus", "最强智能模型"),
            CloudModelInfo("glm-4-air-250414", "GLM-4 Air", "高性价比基座模型"),
            CloudModelInfo("glm-4-airx", "GLM-4 AirX", "Air高速版"),
            CloudModelInfo("glm-4-flashx-250414", "GLM-4 FlashX", "免费增强版，极速推理"),
            CloudModelInfo("glm-4-flash-250414", "GLM-4 Flash", "免费模型"),
            CloudModelInfo("glm-z1-air", "GLM-Z1 Air", "推理模型，高性价比"),
            CloudModelInfo("glm-z1-airx", "GLM-Z1 AirX", "推理模型，极速版"),
            CloudModelInfo("glm-z1-flash", "GLM-Z1 Flash", "推理模型，免费版")
        ),
        apiKeyUrl = "https://open.bigmodel.cn/usercenter/apikeys",
        iconEmoji = "�"
    ),
    CloudProvider(
        id = "deepseek",
        name = "DeepSeek",
        description = "深度求索，推理能力出色",
        apiUrl = "https://api.deepseek.com/v1",
        models = listOf(
            CloudModelInfo("deepseek-chat", "DeepSeek V3", "通用对话模型"),
            CloudModelInfo("deepseek-reasoner", "DeepSeek R1", "深度推理模型")
        ),
        apiKeyUrl = "https://platform.deepseek.com/api_keys",
        iconEmoji = "🔵"
    ),
    CloudProvider(
        id = "doubao",
        name = "豆包 (字节跳动)",
        description = "字节跳动豆包大模型",
        apiUrl = "https://ark.cn-beijing.volces.com/api/v3",
        models = listOf(
            CloudModelInfo("doubao-1-5-pro-256k-250115", "Doubao 1.5 Pro 256K", "长上下文旗舰"),
            CloudModelInfo("doubao-1-5-pro-32k-250115", "Doubao 1.5 Pro 32K", "旗舰模型"),
            CloudModelInfo("doubao-1-5-lite-32k-250115", "Doubao 1.5 Lite 32K", "轻量快速"),
            CloudModelInfo("doubao-pro-32k-241215", "Doubao Pro 32K", "稳定版"),
            CloudModelInfo("doubao-lite-32k-241215", "Doubao Lite 32K", "极速版"),
            CloudModelInfo("doubao-pro-128k-241215", "Doubao Pro 128K", "长上下文"),
            CloudModelInfo("doubao-lite-128k-241215", "Doubao Lite 128K", "极速长上下文")
        ),
        apiKeyUrl = "https://console.volcengine.com/ark/region:ark+cn-beijing/apiKey",
        iconEmoji = "🫘"
    ),
    CloudProvider(
        id = "moonshot",
        name = "Moonshot (月之暗面)",
        description = "Kimi AI，长文本处理出色",
        apiUrl = "https://api.moonshot.cn/v1",
        models = listOf(
            CloudModelInfo("kimi-latest", "Kimi Latest", "最新Kimi模型"),
            CloudModelInfo("kimi-k2-0711-preview", "Kimi K2 Preview", "K2代码能力增强"),
            CloudModelInfo("kimi-thinking-preview", "Kimi Thinking", "长思考推理模型"),
            CloudModelInfo("moonshot-v1-128k", "Moonshot V1 128K", "长上下文"),
            CloudModelInfo("moonshot-v1-32k", "Moonshot V1 32K", "标准版"),
            CloudModelInfo("moonshot-v1-8k", "Moonshot V1 8K", "快速版")
        ),
        apiKeyUrl = "https://platform.moonshot.cn/console/api-keys",
        iconEmoji = "🌙"
    ),
    CloudProvider(
        id = "google",
        name = "Google Gemini",
        description = "Google多模态AI模型",
        apiUrl = "https://generativelanguage.googleapis.com/v1beta",
        models = listOf(
            CloudModelInfo("gemini-2.5-pro-preview-03-25", "Gemini 2.5 Pro", "最强模型"),
            CloudModelInfo("gemini-2.0-flash", "Gemini 2.0 Flash", "快速高效"),
            CloudModelInfo("gemini-2.0-flash-lite", "Gemini 2.0 Flash Lite", "轻量版"),
            CloudModelInfo("gemini-1.5-pro", "Gemini 1.5 Pro", "长上下文"),
            CloudModelInfo("gemini-1.5-flash", "Gemini 1.5 Flash", "快速处理")
        ),
        apiKeyUrl = "https://aistudio.google.com/apikey",
        iconEmoji = "🔵"
    ),
    CloudProvider(
        id = "openai",
        name = "OpenAI",
        description = "GPT系列模型",
        apiUrl = "https://api.openai.com/v1",
        models = listOf(
            CloudModelInfo("gpt-4o", "GPT-4o", "最强多模态"),
            CloudModelInfo("gpt-4o-mini", "GPT-4o Mini", "快速经济"),
            CloudModelInfo("o4-mini", "o4 Mini", "推理模型"),
            CloudModelInfo("o3-mini", "o3 Mini", "快速推理")
        ),
        apiKeyUrl = "https://platform.openai.com/api-keys",
        iconEmoji = "�"
    ),
    CloudProvider(
        id = "anthropic",
        name = "Anthropic Claude",
        description = "Claude系列AI助手",
        apiUrl = "https://api.anthropic.com/v1",
        models = listOf(
            CloudModelInfo("claude-sonnet-4-20250514", "Claude Sonnet 4", "最新平衡模型"),
            CloudModelInfo("claude-3-5-sonnet-20241022", "Claude 3.5 Sonnet", "快速智能"),
            CloudModelInfo("claude-3-5-haiku-20241022", "Claude 3.5 Haiku", "极速响应"),
            CloudModelInfo("claude-3-opus-20240229", "Claude 3 Opus", "最强大脑")
        ),
        apiKeyUrl = "https://console.anthropic.com/settings/keys",
        iconEmoji = "�"
    ),
    CloudProvider(
        id = "mistral",
        name = "Mistral AI",
        description = "欧洲AI模型",
        apiUrl = "https://api.mistral.ai/v1",
        models = listOf(
            CloudModelInfo("mistral-large-latest", "Mistral Large", "最强模型"),
            CloudModelInfo("mistral-medium-latest", "Mistral Medium", "平衡模型"),
            CloudModelInfo("mistral-small-latest", "Mistral Small", "快速模型"),
            CloudModelInfo("open-mistral-nemo", "Mistral Nemo", "开源模型")
        ),
        apiKeyUrl = "https://console.mistral.ai/api-keys/",
        iconEmoji = "🟡"
    ),
    CloudProvider(
        id = "nvidia",
        name = "NVIDIA NIM",
        description = "NVIDIA云端模型",
        apiUrl = "https://integrate.api.nvidia.com/v1",
        models = listOf(
            CloudModelInfo("meta/llama-3.3-70b-instruct", "Llama 3.3 70B", "Meta最新大模型"),
            CloudModelInfo("meta/llama-3.1-405b-instruct", "Llama 3.1 405B", "Meta最大开源模型"),
            CloudModelInfo("nvidia/llama-3.1-nemotron-70b-instruct", "Nemotron 70B", "NVIDIA优化模型"),
            CloudModelInfo("qwen/qwen2.5-72b-instruct", "Qwen 2.5 72B", "阿里多语言模型"),
            CloudModelInfo("deepseek-ai/deepseek-r1", "DeepSeek R1", "DeepSeek推理模型")
        ),
        apiKeyUrl = "https://build.nvidia.com/",
        iconEmoji = "🟢"
    ),
    CloudProvider(
        id = "groq",
        name = "Groq",
        description = "超高速推理引擎",
        apiUrl = "https://api.groq.com/openai/v1",
        models = listOf(
            CloudModelInfo("llama-3.3-70b-versatile", "Llama 3.3 70B", "高速推理"),
            CloudModelInfo("llama-3.1-8b-instant", "Llama 3.1 8B", "极速响应"),
            CloudModelInfo("mixtral-8x7b-32768", "Mixtral 8x7B", "混合专家模型"),
            CloudModelInfo("gemma2-9b-it", "Gemma 2 9B", "Google轻量模型")
        ),
        apiKeyUrl = "https://console.groq.com/keys",
        iconEmoji = "⚡"
    ),
    CloudProvider(
        id = "together",
        name = "Together AI",
        description = "开源模型聚合平台",
        apiUrl = "https://api.together.xyz/v1",
        models = listOf(
            CloudModelInfo("meta-llama/Llama-3.3-70B-Instruct-Turbo", "Llama 3.3 70B", "Meta最新"),
            CloudModelInfo("mistralai/Mixtral-8x7B-Instruct-v0.1", "Mixtral 8x7B", "混合专家"),
            CloudModelInfo("Qwen/Qwen2.5-72B-Instruct-Turbo", "Qwen 2.5 72B", "阿里最强"),
            CloudModelInfo("deepseek-ai/DeepSeek-V3", "DeepSeek V3", "深度求索")
        ),
        apiKeyUrl = "https://api.together.xyz/settings/api-keys",
        iconEmoji = "🔗"
    ),
    CloudProvider(
        id = "openrouter",
        name = "OpenRouter",
        description = "多模型聚合路由",
        apiUrl = "https://openrouter.ai/api/v1",
        models = listOf(
            CloudModelInfo("openai/gpt-4o", "GPT-4o", "OpenAI最强"),
            CloudModelInfo("anthropic/claude-3.5-sonnet", "Claude 3.5 Sonnet", "Anthropic平衡"),
            CloudModelInfo("google/gemini-2.0-flash", "Gemini 2.0 Flash", "Google快速"),
            CloudModelInfo("meta-llama/llama-3.3-70b-instruct", "Llama 3.3 70B", "Meta开源")
        ),
        apiKeyUrl = "https://openrouter.ai/keys",
        iconEmoji = "🌐"
    )
)
