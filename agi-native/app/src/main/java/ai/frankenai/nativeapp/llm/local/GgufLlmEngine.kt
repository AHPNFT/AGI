package ai.frankenai.nativeapp.llm.local

import android.content.Context
import ai.frankenai.nativeapp.util.TokenUsageTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ai.frankenai.nativeapp.llm.LlmConfig
import ai.frankenai.nativeapp.llm.LlmEngine
import ai.frankenai.nativeapp.llm.LlmMessage
import ai.frankenai.nativeapp.llm.LlmResponse
import ai.frankenai.nativeapp.llm.ToolDefinition
import ai.frankenai.nativeapp.util.RuntimeLogger

/**
 * GGUF格式本地大语言模型引擎
 *
 * 基于llama.cpp实现，通过JNI调用native C++代码加载和运行GGUF格式模型�?
 * 支持mmap内存映射加载，适配低内存Android设备�?
 *
 * 核心流程�?
 * 1. ensureInitialized() - 加载native库并初始化llama.cpp后端
 * 2. loadModel() - 加载GGUF模型文件，含内存预检和GC优化
 * 3. generate() - 执行推理生成文本，支持工具调用解�?
 *
 * 内存管理策略�?
 * - 加载前触发GC释放JVM堆内�?
 * - 释放预分配的native内存
 * - native层进行内存检查，内存不足时返回警告码但仍允许加载
 * - native层使用mmap减少内存占用，失败后智能重试
 */
class GgufLlmEngine private constructor(private val context: Context) : LlmEngine {

    /** 内存不足警告回调，由UI层设�?*/
    var onMemoryWarning: ((modelName: String, fileSizeMB: Long, availableMB: Long) -> Boolean)? = null

    /** 模型是否已成功加�?*/
    private var isModelLoaded = false

    /** 当前已加载模型的文件路径，用于避免重复加载同一模型 */
    private var loadedModelPath: String = ""

    /** 加载互斥锁，防止并发加载导致native层状态异�?*/
    private val loadMutex = Mutex()

    /** native库是否已初始化（llama.cpp后端是否就绪�?*/
    private var isInitialized = false

    override fun name(): String = "Local (GGUF/llama.cpp)"

    override suspend fun isReady(): Boolean = isModelLoaded

    /**
     * 确保native库已加载并初始化
     *
     * 加载libgguf-inference.so，并调用initNative()完成�?
     * - 注册llama.cpp日志回调
     * - 加载CPU后端（ggml_backend_load_all_from_path�?
     * - 初始化llama后端（llama_backend_init�?
     *
     * 此方法幂等，多次调用不会重复初始�?
     */
    private fun ensureInitialized() {
        if (isInitialized) return
        try {
            val nativeLibDir = context.applicationInfo.nativeLibraryDir
            RuntimeLogger.i(TAG, "Loading gguf-inference native library...")
            System.loadLibrary("gguf-inference")
            initNative(nativeLibDir)
            isInitialized = true
            RuntimeLogger.i(TAG, "Native library loaded and initialized")
        } catch (e: UnsatisfiedLinkError) {
            RuntimeLogger.e(TAG, "Failed to load native library: ${e.message}")
            throw e
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to initialize native library", e)
            throw e
        }
    }

    /**
     * 加载GGUF模型文件
     *
     * 加载流程�?
     * 1. 检查模型文件有效�?
     * 2. 触发GC释放JVM堆内存和预分配native内存
     * 3. 检查设备可用内存，大模型在低内存设备上提前拒绝
     * 4. 调用native loadModelNative()加载模型
     * 5. native层内部：vocab_only预检 �?mmap加载 �?失败重试
     *
     * @param modelPath 模型文件的绝对路�?
     * @return Result.success 模型加载成功，Result.failure 含错误提�?
     */
    suspend fun loadModel(modelPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        loadMutex.withLock {
            try {
                // 同一模型已加载，跳过重复加载
                if (isModelLoaded && loadedModelPath == modelPath) {
                    RuntimeLogger.i(TAG, "loadModel skipped: same model already loaded")
                    return@withContext Result.success(Unit)
                }

                RuntimeLogger.i(TAG, "loadModel called: path=$modelPath")

                if (modelPath.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("Model path is empty"))
                }

                val file = java.io.File(modelPath)
                if (!file.exists()) {
                    return@withContext Result.failure(java.io.FileNotFoundException("Model file not found: $modelPath"))
                }

                val fileSizeMB = file.length() / 1024 / 1024
                RuntimeLogger.i(TAG, "GGUF model file size: ${fileSizeMB}MB")

                // 加载前主动释放内存：GC + 释放预分配native内存
                // 这一步至关重要，因为mmap使用的是native RAM而非JVM�?
                // 在低内存设备上，每MB都很关键
                System.gc()
                System.runFinalization()
                try { releasePreAllocatedNative() } catch (_: Exception) {}
                System.gc()
                RuntimeLogger.i(TAG, "Triggered GC and released pre-allocated memory before model load")

                // 记录JVM堆内存状态（仅供参考，mmap不使用JVM堆）
                val runtime = Runtime.getRuntime()
                val jvmUsedMB = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024
                val jvmMaxMB = runtime.maxMemory() / 1024 / 1024
                val jvmFreeMB = jvmMaxMB - jvmUsedMB
                RuntimeLogger.i(TAG, "JVM Heap: free=${jvmFreeMB}MB, max=${jvmMaxMB}MB, used=${jvmUsedMB}MB")

                ensureInitialized()

                val nativeAvailMB = try { getAvailableNativeMemoryMB() } catch (_: Exception) { -1L }
                RuntimeLogger.i(TAG, "Native RAM available: ${nativeAvailMB}MB (mmap uses native RAM, not JVM heap)")

                if (nativeAvailMB > 0) {
                    val shouldWarn = when {
                        fileSizeMB > 800 && nativeAvailMB < 600 -> true
                        fileSizeMB > 500 && nativeAvailMB < 400 -> true
                        else -> {
                            val ramRatio = nativeAvailMB.toDouble() / fileSizeMB.toDouble()
                            ramRatio < 0.3
                        }
                    }

                    if (shouldWarn) {
                        val userAccepted = onMemoryWarning?.invoke(
                            file.nameWithoutExtension,
                            fileSizeMB,
                            nativeAvailMB
                        )
                        if (userAccepted != true) {
                            return@withContext Result.failure(
                                RuntimeException("用户取消了模型加载。可用RAM: ${nativeAvailMB}MB，模型大�? ${fileSizeMB}MB")
                            )
                        }
                        RuntimeLogger.w(TAG, "User accepted low memory warning, proceeding with model load")
                    }
                }

                // 调用native层加载模�?
                // 返回值：0=成功, 1=模型加载失败, 2=上下文初始化失败, 3=成功但内存不足警�?
                val result = loadModelNative(modelPath)
                if (result != 0 && result != 3) {
                    val nativeAvailAfter = try { getAvailableNativeMemoryMB() } catch (_: Exception) { -1L }
                    val hint = when {
                        result == 1 -> {
                            when {
                                nativeAvailMB in 1..500 -> {
                                    "模型加载失败（内存不足）。设备可用RAM: ${nativeAvailMB}MB，模型大�? ${fileSizeMB}MB�? +
                                    "mmap需要工作内存解析模型元数据和分配词汇表�? +
                                    "建议�?) 关闭其他应用释放内存 2) 使用更小的模型（如Qwen2.5-0.5B Q4_K_M�?00MB�?
                                }
                                else -> {
                                    "模型加载失败。文件可能已损坏、使用了不支持的量化格式�? +
                                    "或llama.cpp缺少所需的计算后端。请查看详细日志�?
                                }
                            }
                        }
                        result == 2 -> {
                            "上下文初始化失败，内存不足以创建推理上下文。建议使用更小的模型�?
                        }
                        else -> {
                            "模型加载失败（错误码: $result）。请尝试其他模型�?
                        }
                    }
                    RuntimeLogger.e(TAG, "Failed to load GGUF model, error code: $result. Native RAM: before=${nativeAvailMB}MB, after=${nativeAvailAfter}MB. $hint")
                    try {
                        unloadModelNative()
                    } catch (_: Exception) {}
                    isModelLoaded = false
                    loadedModelPath = ""
                    System.gc()
                    return@withContext Result.failure(RuntimeException(hint))
                }

                isModelLoaded = true
                loadedModelPath = modelPath

                // 记录已加载模型的描述信息
                try {
                    val info = systemInfoNative()
                    RuntimeLogger.i(TAG, "Model info: $info")
                } catch (_: Exception) {}

                Result.success(Unit)
            } catch (e: Exception) {
                isModelLoaded = false
                RuntimeLogger.e(TAG, "Failed to load GGUF model", e)
                Result.failure(e)
            }
        }
    }

    /**
     * 执行推理生成文本
     *
     * 流程�?
     * 1. 提取系统提示词和用户消息
     * 2. 处理系统提示词（仅首次）
     * 3. 如有工具定义，构建工具提示词拼接到用户消�?
     * 4. 调用native generateTokenNative()生成回复
     * 5. 清理停止标记，解析工具调�?
     *
     * @param messages 消息列表（System/User类型�?
     * @param config 推理配置（当前未使用，保留扩展）
     * @param tools 可用工具定义列表
     * @return LlmResponse流，包含Text/ToolCall/Error/End
     */
    override suspend fun generate(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>?
    ): Flow<LlmResponse> = flow {
        if (!isModelLoaded) {
            emit(LlmResponse.Error("GGUF model not loaded"))
            return@flow
        }

        try {
            // 提取系统提示词和用户消息
            val systemMsg = messages.filterIsInstance<LlmMessage.System>().firstOrNull()?.content ?: ""
            val userMsg = messages.filterIsInstance<LlmMessage.User>().lastOrNull()?.content ?: ""

            if (userMsg.isEmpty()) {
                emit(LlmResponse.End)
                return@flow
            }

            // 处理系统提示词（设置角色和行为规范）
            if (systemMsg.isNotEmpty()) {
                val sysResult = processSystemPromptNative(systemMsg)
                if (sysResult != 0) {
                    RuntimeLogger.w(TAG, "System prompt processing returned: $sysResult")
                }
            }

            // 构建工具提示词（如有工具定义�?
            val toolPrompt = if (!tools.isNullOrEmpty()) buildToolPrompt(tools) else ""
            val fullUserMsg = if (toolPrompt.isNotEmpty()) "$userMsg\n$toolPrompt" else userMsg

            RuntimeLogger.i(TAG, "GGUF generate: user prompt length=${fullUserMsg.length}")

            // 调用native层生成，设置3分钟超时
            val responseText = withContext(Dispatchers.IO) {
                kotlinx.coroutines.withTimeout(180_000L) {
                    generateTokenNative(fullUserMsg, 512) ?: ""
                }
            }

            RuntimeLogger.i(TAG, "GGUF response length=${responseText.length}")

            val promptTokens = fullUserMsg.length / 4
            val completionTokens = responseText.length / 4
            if (promptTokens > 0 || completionTokens > 0) {
                val modelName = config.localModelPath.substringAfterLast("/").substringAfterLast("\\")
                TokenUsageTracker.recordUsage(context, modelName, promptTokens, completionTokens)
            }

            if (responseText.isNotBlank()) {
                // 清理模型输出中的停止标记
                var finalText = responseText.trim()
                val stopMarkers = listOf("<|end|>", "<|eot_id|>", "<|im_end|>", "</s>")
                for (marker in stopMarkers) {
                    val idx = finalText.indexOf(marker)
                    if (idx >= 0) {
                        finalText = finalText.substring(0, idx).trim()
                    }
                }

                // 解析工具调用（格式：<<tool_call:{...}>>�?
                val parsed = parseToolCalls(finalText)
                for (call in parsed) {
                    emit(call)
                }
                // 提取工具调用之外的纯文本内容
                val remainingText = extractTextWithoutToolCalls(finalText)
                if (remainingText.isNotBlank()) {
                    emit(LlmResponse.Text(remainingText))
                }
            } else {
                emit(LlmResponse.Text(""))
            }
            emit(LlmResponse.End)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            RuntimeLogger.e(TAG, "GGUF generation timed out")
            emit(LlmResponse.Error("Generation timed out"))
            emit(LlmResponse.End)
        } catch (e: kotlinx.coroutines.CancellationException) {
            RuntimeLogger.i(TAG, "GGUF generate cancelled")
            emit(LlmResponse.End)
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "GGUF generate error", e)
            emit(LlmResponse.Error("GGUF error: ${e.message}"))
        }
    }

    /**
     * 构建工具提示词，将工具定义格式化为模型可理解的文�?
     *
     * 格式示例�?
     * AVAILABLE TOOLS:
     * - weather: Get weather info �?{"city": "City name"}
     *
     * TOOL CALL FORMAT: <<tool_call:{"name":"tool_name","arguments":{"key":"value"}}>>
     */
    private fun buildToolPrompt(tools: List<ToolDefinition>): String {
        val sb = StringBuilder()
        sb.append("\nAVAILABLE TOOLS:\n")
        for (tool in tools) {
            val params = if (tool.parameters.isEmpty()) "{}"
            else tool.parameters.entries.joinToString(", ") { "\"${it.key}\": \"${it.value.description}\"" }
            sb.append("- ${tool.name}: ${tool.description} �?{$params}\n")
        }
        sb.append("\nTOOL CALL FORMAT: <<tool_call:{\"name\":\"tool_name\",\"arguments\":{\"key\":\"value\"}}>>\n")
        return sb.toString()
    }

    /**
     * 从模型输出中解析工具调用
     *
     * 匹配格式�?<tool_call:{"name":"xxx","arguments":{...}}>>
     *
     * @return 解析出的工具调用列表
     */
    private fun parseToolCalls(text: String): List<LlmResponse.ToolCall> {
        val results = mutableListOf<LlmResponse.ToolCall>()
        val regex = Regex("""<<tool_call:(.+?)>>""")
        regex.findAll(text).forEachIndexed { index, match ->
            try {
                val json = match.groupValues[1]
                val name = Regex(""""name"\s*:\s*"([^"]+)"""").find(json)?.groupValues?.get(1) ?: return@forEachIndexed
                val args = Regex(""""arguments"\s*:\s*(\{.+?\})""").find(json)?.groupValues?.get(1) ?: "{}"
                results.add(LlmResponse.ToolCall(id = "call_$index", name = name, arguments = args))
            } catch (_: Exception) {}
        }
        return results
    }

    /** 从文本中移除工具调用标记，保留纯文本内容 */
    private fun extractTextWithoutToolCalls(text: String): String {
        return Regex("""<<tool_call:.+?>>""").replace(text, "").trim()
    }

    /** 卸载当前模型，释放native层资�?*/
    fun unloadModel() {
        if (isModelLoaded) {
            try {
                unloadModelNative()
            } catch (_: Exception) {}
        }
        isModelLoaded = false
        loadedModelPath = ""
    }

    /** 完全关闭引擎，卸载模型并释放llama.cpp后端资源 */
    fun shutdown() {
        unloadModel()
        if (isInitialized) {
            try {
                shutdownNative()
            } catch (_: Exception) {}
            isInitialized = false
        }
    }

    // ===== JNI Native方法声明 =====

    /** 初始化native层：加载后端、设置日志回�?*/
    private external fun initNative(nativeLibDir: String)

    /**
     * 加载GGUF模型文件
     * @return 0=成功, 1=模型加载失败, 2=上下文初始化失败
     */
    private external fun loadModelNative(modelPath: String): Int

    /** 获取已加载模型的描述信息（架构、参数量、量化类型等�?*/
    private external fun systemInfoNative(): String

    /** 处理系统提示词，将其编码到KV缓存 */
    private external fun processSystemPromptNative(systemPrompt: String): Int

    /**
     * 执行推理生成文本
     * @param userPrompt 用户输入
     * @param nPredict 最大生成token�?
     * @return 生成的文本，失败返回null
     */
    private external fun generateTokenNative(userPrompt: String, nPredict: Int): String?

    /** 卸载模型，释放模型和上下文资�?*/
    private external fun unloadModelNative()

    /** 关闭llama.cpp后端，释放所有native资源 */
    private external fun shutdownNative()

    /** 预分配指定大小的native内存，用于内存压力测�?*/
    external fun preAllocateNative(sizeMB: Int): Boolean

    /** 释放预分配的native内存 */
    external fun releasePreAllocatedNative()

    /** 获取当前可用的native内存大小（MB），基于/proc/meminfo */
    external fun getAvailableNativeMemoryMB(): Long

    /**
     * Native层日志回调，由C++层通过JNI调用
     * @param level 日志级别�?=INFO, 1=WARN, 2=ERROR
     * @param message 日志消息
     */
    private fun onNativeLog(level: Int, message: String) {
        when (level) {
            2 -> RuntimeLogger.e(TAG, "[native] $message")
            1 -> RuntimeLogger.w(TAG, "[native] $message")
            else -> RuntimeLogger.i(TAG, "[native] $message")
        }
    }

    companion object {
        private const val TAG = "GgufLlm"

        @Volatile
        private var INSTANCE: GgufLlmEngine? = null

        /** 获取GgufLlmEngine单例，线程安�?*/
        fun getInstance(context: Context): GgufLlmEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: GgufLlmEngine(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
