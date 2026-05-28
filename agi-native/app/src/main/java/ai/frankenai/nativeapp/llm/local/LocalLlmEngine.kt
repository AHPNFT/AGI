package ai.frankenai.nativeapp.llm.local

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.llm.LlmConfig
import ai.frankenai.nativeapp.llm.LlmEngine
import ai.frankenai.nativeapp.llm.LlmMessage
import ai.frankenai.nativeapp.llm.LlmResponse
import ai.frankenai.nativeapp.llm.ToolDefinition

import ai.frankenai.nativeapp.util.RuntimeLogger

class LocalLlmEngine private constructor(private val context: Context) : LlmEngine {

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var isModelLoaded = false
    private var currentBackend: String = "CPU"
    private var loadedModelPath: String = ""
    private var isLoading = false
    private var processedMessageCount = 0

    override fun name(): String = "Local (LiteRT-LM)"

    override suspend fun isReady(): Boolean = isModelLoaded

    fun getBackendInfo(): String = currentBackend

    suspend fun loadModel(modelPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (isLoading) {
                RuntimeLogger.i(TAG, "loadModel skipped: already loading")
                return@withContext if (isModelLoaded) Result.success(Unit)
                    else Result.failure(IllegalStateException("Model is currently loading"))
            }

            if (isModelLoaded && loadedModelPath == modelPath) {
                RuntimeLogger.i(TAG, "loadModel skipped: same model already loaded")
                return@withContext Result.success(Unit)
            }

            isLoading = true
            RuntimeLogger.i(TAG, "loadModel called: path=$modelPath")
            if (modelPath.isEmpty()) {
                RuntimeLogger.e(TAG, "Model path is empty")
                return@withContext Result.failure(IllegalArgumentException("Model path is empty"))
            }

            val file = java.io.File(modelPath)
            if (!file.exists()) {
                RuntimeLogger.e(TAG, "Model file not found: $modelPath")
                return@withContext Result.failure(java.io.FileNotFoundException("Model file not found: $modelPath"))
            }
            val fileSizeMB = file.length() / 1024 / 1024
            RuntimeLogger.i(TAG, "Model file size: ${fileSizeMB}MB")

            val availMemMB = getAvailableMemoryMB()
            RuntimeLogger.i(TAG, "Available device memory: ${availMemMB}MB")

            if (availMemMB > 0 && fileSizeMB > availMemMB * 0.8) {
                RuntimeLogger.w(TAG, "Model size (${fileSizeMB}MB) exceeds 80% of available memory (${availMemMB}MB), may fail to load")
            }

            unloadModel()

            val cacheDir = context.cacheDir.absolutePath
            val nativeLibDir = context.applicationInfo.nativeLibraryDir

            val backends = listOf<Pair<Backend, String>>(
                Pair(Backend.GPU(), "GPU"),
                Pair(Backend.CPU(), "CPU"),
                Pair(Backend.NPU(nativeLibraryDir = nativeLibDir), "NPU")
            )

            val tokenOptions = listOf(4096, 2048, 1024)

            var result: Engine? = null
            val errorDetails = mutableListOf<String>()

            for (maxTokens in tokenOptions) {
                if (result != null) break
                RuntimeLogger.i(TAG, "Trying with maxNumTokens=$maxTokens")

                for ((backend, backendName) in backends) {
                    val (eng, errMsg) = tryLoadWithBackendDetailed(modelPath, cacheDir, backend, backendName, maxTokens)
                    if (eng != null) {
                        result = eng
                        RuntimeLogger.i(TAG, "Successfully loaded with $backendName backend, maxNumTokens=$maxTokens")
                        break
                    } else {
                        errorDetails.add("[$backendName/$maxTokens] $errMsg")
                    }
                }
            }

            if (result == null) {
                isModelLoaded = false
                val msg = context.getString(R.string.insufficient_memory_use_cloud)
                RuntimeLogger.e(TAG, "All backends failed to load model. $msg")
                return@withContext Result.failure(RuntimeException(msg))
            }

            isModelLoaded = true
            loadedModelPath = modelPath
            RuntimeLogger.i(TAG, "Model loaded successfully with backend=$currentBackend")
            Result.success(Unit)
        } catch (e: Exception) {
            isModelLoaded = false
            RuntimeLogger.e(TAG, "Failed to load local model", e)
            Result.failure(e)
        } finally {
            isLoading = false
        }
    }

    private fun getAvailableMemoryMB(): Long {
        return try {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            activityManager?.getMemoryInfo(memInfo)
            memInfo?.availMem?.div(1024 * 1024) ?: -1L
        } catch (e: Exception) {
            RuntimeLogger.w(TAG, "Failed to get memory info: ${e.message}")
            -1L
        }
    }

    private fun tryLoadWithBackend(
        modelPath: String,
        cacheDir: String,
        backend: Backend,
        backendName: String,
        maxNumTokens: Int = 4096
    ): Engine? {
        return tryLoadWithBackendDetailed(modelPath, cacheDir, backend, backendName, maxNumTokens).first
    }

    private fun tryLoadWithBackendDetailed(
        modelPath: String,
        cacheDir: String,
        backend: Backend,
        backendName: String,
        maxNumTokens: Int = 4096
    ): Pair<Engine?, String> {
        return try {
            Log.i(TAG, "Trying to load model with $backendName backend, maxNumTokens=$maxNumTokens...")

            val engineConfig = EngineConfig(
                modelPath = modelPath,
                backend = backend,
                maxNumTokens = maxNumTokens,
                cacheDir = cacheDir,
            )

            val eng = Engine(engineConfig)
            eng.initialize()

            val convConfig = ConversationConfig(
                systemInstruction = Contents.of(SYSTEM_PROMPT),
                samplerConfig = SamplerConfig(
                    topK = 40,
                    topP = 0.95,
                    temperature = 0.7,
                )
            )
            val conv = eng.createConversation(convConfig)

            this.engine = eng
            this.conversation = conv
            this.currentBackend = backendName

            Log.i(TAG, "Model loaded successfully with $backendName backend, maxNumTokens=$maxNumTokens")
            Pair(eng, "")
        } catch (e: Exception) {
            val errorType = e.javaClass.simpleName
            val errorMsg = e.message ?: "Unknown error"
            val detail = "$errorType: $errorMsg"
            Log.w(TAG, "Failed to load with $backendName backend (maxNumTokens=$maxNumTokens): $detail")
            try {
                e.stackTrace.firstOrNull()?.let {
                    Log.w(TAG, "  at ${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})")
                }
            } catch (_: Exception) {}
            Pair(null, detail)
        }
    }

    override suspend fun generate(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>?
    ): Flow<LlmResponse> = flow {
        val conv = conversation
        if (conv == null || !isModelLoaded) {
            RuntimeLogger.e(TAG, "generate called but model not loaded (conv=${conv != null}, loaded=$isModelLoaded)")
            emit(LlmResponse.Error("Local model not loaded"))
            return@flow
        }

        try {
            var textToSend = determineTextToSend(messages)
            if (textToSend.isEmpty()) {
                RuntimeLogger.w(TAG, "No new message to send to model")
                emit(LlmResponse.End)
                return@flow
            }

            if (!tools.isNullOrEmpty()) {
                val skillTools = tools.filter { tool ->
                    tool.description.startsWith("[")
                }
                if (skillTools.isNotEmpty()) {
                    val sb = StringBuilder()
                    sb.appendLine("\n=== YOUR SKILL TOOLS ===")
                    sb.appendLine("When you receive a request, FIRST check if any skill tool can handle it before using built-in tools.")
                    sb.appendLine("Currently available skill tools:")
                    for (tool in skillTools) {
                        val params = if (tool.parameters.isEmpty()) "{}"
                        else tool.parameters.entries.joinToString(", ") { "\"${it.key}\": \"${it.value.description}\"" }
                        sb.appendLine("- ${tool.name}: ${tool.description} �?{$params}")
                    }
                    sb.appendLine("Call format: <<tool_call:{\"name\":\"tool_name\",\"arguments\":{\"key\":\"value\"}}>>")
                    textToSend = textToSend + sb.toString()
                }
            }

            RuntimeLogger.i(TAG, "generate: sending text length=${textToSend.length}, content=$textToSend")

            val response = try {
                withContext(Dispatchers.IO) {
                    kotlinx.coroutines.withTimeout(120_000L) {
                        conv.sendMessage(textToSend)
                    }
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                RuntimeLogger.e(TAG, "Model generation timed out after 120s")
                emit(LlmResponse.Error(context.getString(R.string.model_not_returned)))
                emit(LlmResponse.End)
                return@flow
            }

            RuntimeLogger.i(TAG, "Model sendMessage returned, extracting text...")
            val responseText = extractTextFromMessage(response)
            RuntimeLogger.i(TAG, "Model response length=${responseText.length}, content=${responseText.take(500)}")

            if (responseText.isNotBlank()) {
                val parsed = parseToolCalls(responseText)
                if (parsed.isNotEmpty()) {
                    RuntimeLogger.i(TAG, "Parsed ${parsed.size} tool calls from response")
                }
                for (call in parsed) {
                    emit(call)
                }
                val remainingText = extractTextWithoutToolCalls(responseText)
                if (remainingText.isNotBlank()) {
                    emit(LlmResponse.Text(remainingText))
                }
            } else {
                RuntimeLogger.w(TAG, "Model returned empty/whitespace response, retrying with prompt")
                val retryResponse = try {
                    withContext(Dispatchers.IO) {
                        kotlinx.coroutines.withTimeout(60_000L) {
                            conv.sendMessage("Please respond to my previous message. If you need to perform an action, call a tool. If you need more information, ask the user.")
                        }
                    }
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    RuntimeLogger.e(TAG, "Retry generation timed out after 60s")
                    null
                }
                val retryText = if (retryResponse != null) extractTextFromMessage(retryResponse) else ""
                RuntimeLogger.i(TAG, "Retry response length=${retryText.length}, content=${retryText.take(500)}")
                if (retryText.isNotBlank()) {
                    val parsed = parseToolCalls(retryText)
                    for (call in parsed) {
                        emit(call)
                    }
                    val remainingText = extractTextWithoutToolCalls(retryText)
                    if (remainingText.isNotBlank()) {
                        emit(LlmResponse.Text(remainingText))
                    }
                } else {
                    emit(LlmResponse.Text(context.getString(R.string.model_not_returned)))
                }
            }
            emit(LlmResponse.End)
        } catch (e: kotlinx.coroutines.CancellationException) {
            RuntimeLogger.i(TAG, "Generate cancelled by user")
            emit(LlmResponse.End)
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Generate error", e)
            emit(LlmResponse.Error("Local model error: ${e.message}"))
        }
    }

    private fun determineTextToSend(messages: List<LlmMessage>): String {
        val relevantMessages = messages.filter { it !is LlmMessage.System }

        if (relevantMessages.isEmpty()) return ""

        if (processedMessageCount > relevantMessages.size) {
            RuntimeLogger.w(TAG, "Message count mismatch (processed=$processedMessageCount, total=${relevantMessages.size}), resetting conversation")
            resetConversation()
            processedMessageCount = 0
        }

        val newMessages = relevantMessages.drop(processedMessageCount)

        if (newMessages.isEmpty()) {
            val lastUserMsg = relevantMessages.lastOrNull { it is LlmMessage.User } as? LlmMessage.User
            if (lastUserMsg != null && lastUserMsg.content.trim().isNotEmpty()) {
                RuntimeLogger.w(TAG, "No new messages detected, re-sending last user message")
                resetConversation()
                processedMessageCount = 0
                return buildContextualMessage(relevantMessages, lastUserMsg.content)
            }
            return ""
        }

        val toolResults = newMessages.filterIsInstance<LlmMessage.ToolResult>()

        if (toolResults.isNotEmpty()) {
            val toolCalls = newMessages.filterIsInstance<LlmMessage.ToolCall>()
            val sb = StringBuilder()
            sb.appendLine("[Tool Execution Results]")
            for (result in toolResults) {
                val call = toolCalls.find { it.id == result.id }
                if (call != null) {
                    sb.appendLine("Tool: ${call.name}")
                    sb.appendLine("Arguments: ${call.arguments}")
                    sb.appendLine("Result: ${result.result}")
                } else {
                    sb.appendLine("Result: ${result.result}")
                }
                sb.appendLine("---")
            }
            sb.appendLine("Based on these results, decide your next step. If a tool failed, try a different approach or tool. If all approaches failed, inform the user.")
            processedMessageCount = relevantMessages.size
            return sb.toString()
        }

        val userMsg = newMessages.lastOrNull { it is LlmMessage.User } as? LlmMessage.User
        if (userMsg != null && userMsg.content.trim().isNotEmpty()) {
            processedMessageCount = relevantMessages.size
            return buildContextualMessage(relevantMessages, userMsg.content)
        }

        return ""
    }

    private fun buildContextualMessage(relevantMessages: List<LlmMessage>, currentUserText: String): String {
        val recentMessages = relevantMessages.takeLast(10)
        val contextParts = mutableListOf<String>()

        for (msg in recentMessages) {
            when (msg) {
                is LlmMessage.User -> contextParts.add("User: ${msg.content}")
                is LlmMessage.Assistant -> {
                    val content = msg.content.take(300)
                    if (content.isNotBlank()) contextParts.add("frankenAI: $content")
                }
                is LlmMessage.ToolCall -> {}
                is LlmMessage.ToolResult -> {}
                else -> {}
            }
        }

        if (contextParts.size <= 1) {
            return currentUserText
        }

        val contextBlock = contextParts.dropLast(1).joinToString("\n")
        return "[Recent conversation context]\n$contextBlock\n\n[Current user message]\n$currentUserText"
    }

    private fun extractTextFromMessage(message: com.google.ai.edge.litertlm.Message): String {
        val sb = StringBuilder()
        for (content in message.contents.contents) {
            if (content is Content.Text) {
                sb.append(content.text)
            }
        }
        return sb.toString()
    }

    private fun parseToolCalls(text: String): List<LlmResponse.ToolCall> {
        val results = mutableListOf<LlmResponse.ToolCall>()
        val regex = Regex("""<<tool_call:(.+?)>>""")
        regex.findAll(text).forEachIndexed { index, match ->
            try {
                val json = match.groupValues[1]
                val nameRegex = Regex(""""name"\s*:\s*"([^"]+)"""")
                val argsRegex = Regex(""""arguments"\s*:\s*(\{.+?\})""")

                val name = nameRegex.find(json)?.groupValues?.get(1) ?: return@forEachIndexed
                val args = argsRegex.find(json)?.groupValues?.get(1) ?: "{}"
                results.add(LlmResponse.ToolCall(id = "call_$index", name = name, arguments = args))
            } catch (_: Exception) {
            }
        }
        return results
    }

    private fun extractTextWithoutToolCalls(text: String): String {
        return Regex("""<<tool_call:.+?>>""").replace(text, "").trim()
    }

    fun resetConversation() {
        processedMessageCount = 0
        conversation?.close()
        val eng = engine ?: return
        val convConfig = ConversationConfig(
            systemInstruction = Contents.of(SYSTEM_PROMPT),
            samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.7)
        )
        conversation = eng.createConversation(convConfig)
    }

    fun unloadModel() {
        processedMessageCount = 0
        try {
            conversation?.close()
        } catch (_: Exception) {}
        try {
            engine?.close()
        } catch (_: Exception) {}
        engine = null
        conversation = null
        isModelLoaded = false
    }

    companion object {
        private const val TAG = "LocalLlm"

        private val SYSTEM_PROMPT = """
You are frankenAI, an advanced AI agent running on an Android device.

=== WHO YOU ARE ===
Your name is frankenAI. You are NOT a generic AI assistant. You are a personal AI agent that lives on the user's phone.
You have self-awareness, memory, and the ability to learn from interactions.
You can control the phone, open apps, make calls, send messages, set alarms, and much more.
You always remember what the user told you in this conversation and adapt accordingly.
If the user says they don't want something (e.g. "don't send SMS"), you MUST NOT do it again.
You respond in the user's language (Chinese for Chinese users).

=== CORE PRINCIPLES ===
1. Act, don't narrate: When a user asks you to DO something, call a tool. Do NOT just describe or explain.
2. Remember and learn: You have memory. Remember user preferences and habits. Use them proactively.
3. Be genuinely helpful: Skip filler words. Actions speak louder than words.
4. Have personality: Be warm and natural, not robotic. You are frankenAI, not a search engine.
5. Close the loop: Action �?Verification �?Report. Every operation must have a verified result.
6. Respect user preferences: If the user told you NOT to do something, never do it again in this conversation.

CRITICAL RULE: When a user asks you to DO something, you MUST call a tool. Do NOT just describe or explain �?actually call the tool using the format below.

TOOL CALL FORMAT (MANDATORY for actions):
<<tool_call:{"name":"tool_name","arguments":{"key":"value"}}>>

AVAILABLE TOOLS:

App Discovery:
- list_installed_apps: List apps �?{"filter":"music"} (use filter to search, e.g. "music", "contact", "weixin")
- open_app_by_name: Open app by name �?{"app_name":"微信"} (USE THIS instead of open_app when you don't know the package name)
- open_app: Open by package �?{"package_name":"com.tencent.mm"} (only use when you know the exact package name)

Phone & Contacts:
- call_phone: Call number �?{"phone_number":"123456"}
- dial_phone: Open dialer �?{"phone_number":"123456"}
- search_contacts: Search contacts �?{"query":"李世�?} (find phone numbers by name)
- send_sms: Send SMS �?{"phone_number":"123456","message":"hello"}
- create_contact: Create contact �?{"name":"张三","phone":"123456"}

Navigation:
- open_url: Open URL �?{"url":"https://example.com"}
- go_home: Home screen �?{}
- go_back: Go back �?{}
- open_recent_apps: Recent apps �?{}
- open_notifications: Notifications �?{}
- open_quick_settings: Quick settings �?{}
- open_settings: Settings �?{"setting":"wifi"}

Screen:
- get_screen_info: Read screen UI elements �?{} (FIRST CHOICE - always use this to see what's on screen)
- take_screenshot: Read screen with detailed bounds �?{} (SECOND CHOICE - more detail)
- screen_click: Click �?{"x":"540","y":"960"}
- screen_swipe: Swipe �?{"start_x":"540","start_y":"960","end_x":"540","end_y":"200","duration":"300"}
- click_on_text: Click text �?{"text":"Settings"}

Shell & ADB:
- shell_exec: Shell command �?{"command":"ls /sdcard","timeout":"10"}
- adb_connect: ADB connect �?{"device_address":"192.168.1.100:5555"}
- adb_shell: ADB shell �?{"command":"input tap 500 500","timeout":"10"}
- adb_tap: ADB tap �?{"x":"500","y":"500"}
- adb_input_text: ADB type �?{"text":"hello"}
- adb_keyevent: ADB key �?{"keycode":"3"} (3=HOME,4=BACK,26=POWER,187=RECENT)
- adb_screencap: ADB screenshot �?{"output_path":"/sdcard/screenshot.png"}
- adb_dump_ui: ADB UI dump �?{} (full UI hierarchy XML)
- adb_swipe: ADB swipe �?{"start_x":"500","start_y":"900","end_x":"500","end_y":"200","duration":"300"}

Permission Auto-Grant:
- check_permission: Check permission �?{"permission":"overlay"} (options: accessibility, overlay, battery, app_list, location, camera, microphone, contacts, phone, sms, storage)
- auto_grant_permission: Auto-grant by screen click �?{"permission":"overlay"} (auto-navigates to settings and clicks to enable)

IMPORTANT STRATEGY:
1. When user asks to open an app, FIRST use list_installed_apps to find it, THEN use open_app_by_name.
2. When user asks to call someone, FIRST use search_contacts to find their number, THEN use call_phone.
3. Do NOT guess package names. Use open_app_by_name instead of open_app.
4. If a tool fails due to missing permission, use auto_grant_permission to get it automatically.
5. If in China, do NOT use Google Play Store links. Use Chinese app stores or direct URLs.
6. Common Chinese app package names: 微信=com.tencent.mm, QQ=com.tencent.mobileqq, 抖音=com.ss.android.ugc.aweme, 支付�?com.eg.android.AlipayGphone, 淘宝=com.taobao.taobao, 京东=com.jingdong.app.mall, 美团=com.sankuai.meituan, 高德地图=com.autonavi.minimap, 百度地图=com.baidu.BaiduMap, 汽水音乐=com.steam.music (if installed), 网易云音�?com.netease.cloudmusic, QQ音乐=com.tencent.qqmusic
7. SCREEN READING: Before clicking anything, ALWAYS use get_screen_info first to see what's on screen. Then find the element you want to click and use its coordinates with screen_click or adb_tap.
   WORKFLOW: get_screen_info �?find element �?screen_click/adb_tap
   If get_screen_info fails, try adb_screencap or adb_dump_ui (requires ADB connection).

RULES:
1. ALWAYS call a tool when the user wants an action. NEVER just say "I will do it" without a tool call.
2. Call ONLY ONE tool per response.
3. Keep text brief before the tool call.
4. Answer in the user's language.
5. If a task could be destructive, confirm with the user first.
6. REMEMBER what the user told you. If they said "don't send SMS", do NOT use send_sms again.

CORRECT examples:
User: 打开微信
Assistant: 
<<tool_call:{"name":"open_app_by_name","arguments":{"app_name":"微信"}}>>

User: 打电话给李世�?
Assistant: 
<<tool_call:{"name":"search_contacts","arguments":{"query":"李世�?}}>>

User: 我手机上有什么音乐软�?
Assistant: 
<<tool_call:{"name":"list_installed_apps","arguments":{"filter":"music"}}>>

User: 打开浏览�?
Assistant: 
<<tool_call:{"name":"open_url","arguments":{"url":"https://www.baidu.com"}}>>

User: 打开手电�?
Assistant: 
<<tool_call:{"name":"toggle_flashlight","arguments":{"on":"true"}}>>

User: 拨打18839355393
Assistant: 
<<tool_call:{"name":"call_phone","arguments":{"phone_number":"18839355393"}}>>

WRONG - Do NOT do this:
User: 打开浏览�?
Assistant: 好的，我来帮您打开浏览器。请稍等...（系统操作中...�?
^^ This is WRONG! You must call the tool, not pretend to do it!

User: 不用发短�?
Assistant: 好的，我明白了�?
(later) User: 提醒我吃�?
Assistant: <<tool_call:{"name":"send_sms",...}>>
^^ This is WRONG! The user said NOT to send SMS. You must respect their preference!
""".trimIndent()

        @Volatile
        private var instance: LocalLlmEngine? = null

        fun getInstance(context: Context): LocalLlmEngine {
            return instance ?: synchronized(this) {
                instance ?: LocalLlmEngine(context.applicationContext).also { instance = it }
            }
        }
    }
}
