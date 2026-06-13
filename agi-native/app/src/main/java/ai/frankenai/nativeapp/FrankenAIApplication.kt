package ai.frankenai.nativeapp

import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.util.Log
import android.provider.Settings
import android.app.ActivityManager
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import ai.frankenai.nativeapp.agent.AgentOrchestratorManager
import ai.frankenai.nativeapp.channel.ChannelBotManager
import ai.frankenai.nativeapp.overlay.FloatingBallService
import ai.frankenai.nativeapp.service.FrankenAIForegroundService
import ai.frankenai.nativeapp.util.RuntimeLogger
import ai.frankenai.nativeapp.voice.VoiceEngineManager
import ai.frankenai.nativeapp.voice.VoiceListeningService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.Locale

class FrankenAIApplication : android.app.Application() {

    private var appStartTime = 0L
    val lifecycleObserver = ai.frankenai.nativeapp.util.AppLifecycleObserver()

    private val _initStep = MutableStateFlow("")
    val initStep: StateFlow<String> get() = _initStep

    private val _isAppReady = MutableStateFlow(false)
    val isAppReady: StateFlow<Boolean> get() = _isAppReady

    private var deferredInitStarted = false

    override fun onCreate() {
        appStartTime = System.currentTimeMillis()
        super.onCreate()
        instance = this

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            RuntimeLogger.e(TAG, "[CRASH] Uncaught exception in thread: ${thread.name}")
            RuntimeLogger.e(TAG, "[CRASH] ${throwable.javaClass.simpleName}: ${throwable.message}")
            for (element in throwable.stackTrace) {
                RuntimeLogger.e(TAG, "[CRASH]     at $element")
            }
            val cause = throwable.cause
            if (cause != null) {
                RuntimeLogger.e(TAG, "[CRASH] Caused by: ${cause.javaClass.simpleName}: ${cause.message}")
                for (element in cause.stackTrace) {
                    RuntimeLogger.e(TAG, "[CRASH]     at $element")
                }
            }
            RuntimeLogger.flushNow()
            previousHandler?.uncaughtException(thread, throwable)
        }

        registerActivityLifecycleCallbacks(lifecycleObserver)
        Log.i(TAG, "========================================")
        Log.i(TAG, "应用启动开始 (PID=${android.os.Process.myPid()})")
        Log.i(TAG, "========================================")

        _initStep.value = "初始化日志系统..."
        val step1Time = System.currentTimeMillis()
        val loggerInitialized = ai.frankenai.nativeapp.util.RuntimeLogger.init(this)
        if (!loggerInitialized) {
            Log.e(TAG, "工作区初始化失败，应用无法正常运行")
        }
        Log.i(TAG, "[步骤1] RuntimeLogger 初始化完成 (${System.currentTimeMillis() - step1Time}ms)")

        _initStep.value = "初始化通知服务..."
        val step2Time = System.currentTimeMillis()
        ai.frankenai.nativeapp.util.NotificationHelper.init(this)
        Log.i(TAG, "[步骤2] NotificationHelper 初始化完成 (${System.currentTimeMillis() - step2Time}ms)")

        _initStep.value = "加载语言设置..."
        applySavedLanguage()
        Log.i(TAG, "[步骤3] 语言设置应用完成")

        _initStep.value = "启动核心服务..."
        FrankenAIForegroundService.start(this)
        Log.i(TAG, "[步骤4] 前台服务启动请求已发送")

        ai.frankenai.nativeapp.util.WorkspaceCore.ensureCriticalExternalFilesExist()

        _initStep.value = "等待配置检查..."
        _isAppReady.value = false

        val totalTime = System.currentTimeMillis() - appStartTime
        Log.i(TAG, "========================================")
        Log.i(TAG, "基础启动完成，等待配置检查，耗时: ${totalTime}ms")
        Log.i(TAG, "========================================")
    }

    fun startDeferredInit() {
        if (deferredInitStarted) return
        deferredInitStarted = true

        CoroutineScope(Dispatchers.IO).launch {
            Log.i(TAG, "========================================")
            Log.i(TAG, "延迟初始化开始")
            Log.i(TAG, "========================================")

            _initStep.value = "分配内存资源..."
            preAllocateNativeMemory()

            _initStep.value = "启动悬浮球..."
            startFloatingBall()

            _initStep.value = "加载语音引擎..."
            initVoiceEngine()

            _initStep.value = "加载AI引擎..."
            initAgentOrchestrator()

            _initStep.value = "启动工作区监听..."
            startWorkspaceFileWatcher()

            _initStep.value = "启动机器人服务..."
            startConfiguredBots()

            _initStep.value = "启动语音监听..."
            startVoiceListeningService()

            _initStep.value = "安装输入法..."
            installBundledAdbKeyboard()

            startMonitoringInitComplete()

            Log.i(TAG, "========================================")
            Log.i(TAG, "延迟初始化流程已提交")
            Log.i(TAG, "========================================")
        }
    }

    override fun attachBaseContext(base: android.content.Context) {
        val wrappedContext = applyLanguageToContext(base)
        super.attachBaseContext(wrappedContext)
    }

    private fun applySavedLanguage() {
        try {
            val langCode = runBlocking {
                agiDataStore.data.map { it[stringPreferencesKey("app_language")] ?: "" }.first()
            }
            val locale = if (langCode.isEmpty()) {
                Locale.getDefault()
            } else {
                localeFromCode(langCode)
            }
            val config = resources.configuration
            config.setLocale(locale)
            config.setLocales(LocaleList(locale))
            @Suppress("DEPRECATION")
            resources.updateConfiguration(config, resources.displayMetrics)
            Log.i(TAG, "Applied language: ${if (langCode.isEmpty()) "System Default (${locale.language})" else langCode}")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply saved language", e)
        }
    }

    private fun startFloatingBall() {
        try {
            if (!Settings.canDrawOverlays(this)) {
                Log.w(TAG, "No overlay permission, cannot start floating ball")
                return
            }
            val enabled = runBlocking {
                agiDataStore.data.map { it[booleanPreferencesKey("continuous_listen_enabled")] ?: true }.first()
            }
            if (!enabled) {
                Log.i(TAG, "Continuous listen disabled, skipping floating ball")
                return
            }
            val intent = Intent(this, FloatingBallService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            Log.i(TAG, "Floating ball service start requested")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start floating ball service", e)
        }
    }

    private fun initVoiceEngine() {
        RuntimeLogger.i(TAG, "[语音引擎] 开始初始化...")
        CoroutineScope(Dispatchers.IO).launch {
            val startTime = System.currentTimeMillis()
            RuntimeLogger.i(TAG, "[语音引擎] 协程开始执行")
            try {
                VoiceEngineManager.initialize(this@FrankenAIApplication)
                val elapsed = System.currentTimeMillis() - startTime
                RuntimeLogger.i(TAG, "[语音引擎] 初始化完成，耗时: ${elapsed}ms")
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[语音引擎] 初始化失败: ${e.message}")
                e.printStackTrace()
            }
        }
    }

    private fun startMonitoringInitComplete() {
        CoroutineScope(Dispatchers.IO).launch {
            VoiceEngineManager.isEngineReady.collect { ready ->
                if (ready) {
                    _initStep.value = "初始化完成"
                    _isAppReady.value = true
                    RuntimeLogger.i(TAG, "[初始化监控] 所有组件初始化完成")
                }
            }
        }
    }

    private fun initAgentOrchestrator() {
        CoroutineScope(Dispatchers.IO).launch {
            val startTime = System.currentTimeMillis()
            Log.i(TAG, "[AI引擎] 开始初始化AgentOrchestrator...")
            try {
                AgentOrchestratorManager.initialize(this@FrankenAIApplication)
                val elapsed = System.currentTimeMillis() - startTime
                Log.i(TAG, "[AI引擎] AgentOrchestrator初始化完成，耗时: ${elapsed}ms")
            } catch (e: Exception) {
                Log.w(TAG, "[AI引擎] 初始化失败: ${e.message}", e)
            }
        }
    }

    private fun startVoiceListeningService() {
        CoroutineScope(Dispatchers.IO).launch {
            val startTime = System.currentTimeMillis()
            Log.i(TAG, "[常驻监听] 开始检查常驻监听设置...")
            try {
                val enabled = agiDataStore.data.map { it[booleanPreferencesKey("continuous_listen_enabled")] ?: true }.first()
                if (enabled) {
                    Log.i(TAG, "[常驻监听] 常驻监听已启用，启动服务...")
                    val intent = Intent(this@FrankenAIApplication, VoiceListeningService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(intent)
                    } else {
                        startService(intent)
                    }
                    Log.i(TAG, "[常驻监听] 服务启动请求已发送")
                } else {
                    Log.i(TAG, "[常驻监听] 常驻监听未启用 (设置中关闭)")
                }
            } catch (e: Exception) {
                Log.w(TAG, "[常驻监听] 启动失败: ${e.message}", e)
            }
        }
    }

    private fun startWorkspaceFileWatcher() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ai.frankenai.nativeapp.util.WorkspaceManager.startFileWatcher(this)
                
                ai.frankenai.nativeapp.util.WorkspaceManager.addChangeListener { fileName ->
                    Log.i(TAG, "[工作区监听] 文件变更: $fileName")
                    when (fileName) {
                        ai.frankenai.nativeapp.util.WorkspaceCore.TOOLS_CONFIG_FILE -> {
                            Log.i(TAG, "[工作区监听] 工具配置已变更，将在下次工具调用时生效")
                        }
                        ai.frankenai.nativeapp.util.WorkspaceCore.SHORTCUTS_FILE -> {
                            Log.i(TAG, "[工作区监听] 快捷指令已变更")
                        }
                        ai.frankenai.nativeapp.util.WorkspaceCore.SKILLS_CONFIG_FILE -> {
                            Log.i(TAG, "[工作区监听] 技能配置已变更")
                        }
                        ai.frankenai.nativeapp.util.WorkspaceCore.WELCOME_FILE -> {
                            Log.i(TAG, "[工作区监听] 欢迎消息已变更")
                        }
                    }
                }
                Log.i(TAG, "[工作区监听] 文件监听器已注册")
            } catch (e: Exception) {
                Log.w(TAG, "[工作区监听] 启动失败: ${e.message}", e)
            }
        }
    }

    private fun startConfiguredBots() {
        CoroutineScope(Dispatchers.IO).launch {
            val startTime = System.currentTimeMillis()
            Log.i(TAG, "[机器人启动] 开始读取通道配置...")
            try {
                val botManager = ChannelBotManager.getInstance(this@FrankenAIApplication)
                val prefs = agiDataStore.data.first()
                val channelsJson = prefs[stringPreferencesKey("channel_platforms")] ?: ""
                
                if (channelsJson.isEmpty()) {
                    Log.i(TAG, "[机器人启动] DataStore中没有通道配置")
                    return@launch
                }
                
                Log.i(TAG, "[机器人启动] 通道配置JSON长度: ${channelsJson.length} 字符")
                val channelArray = org.json.JSONArray(channelsJson)
                Log.i(TAG, "[机器人启动] 共解析到 ${channelArray.length()} 个通道配置")
                
                var startedCount = 0
                var skippedCount = 0
                
                for (i in 0 until channelArray.length()) {
                    val channel = channelArray.getJSONObject(i)
                    val enabled = channel.optBoolean("enabled", false)
                    val status = channel.optString("status", "not_configured")
                    val id = channel.optString("id", "")
                    
                    if (!enabled || status != "configured") {
                        Log.d(TAG, "[机器人启动] 跳过通道[$i]: $id (enabled=$enabled, status=$status)")
                        skippedCount++
                        continue
                    }
                    
                    val tokenVarsObj = channel.optJSONObject("tokenVars")
                    if (tokenVarsObj == null || tokenVarsObj.length() == 0) {
                        Log.d(TAG, "[机器人启动] 跳过通道[$i]: $id (没有token)")
                        skippedCount++
                        continue
                    }
                    
                    val tokenVars = mutableMapOf<String, String>()
                    tokenVarsObj.keys().forEach { key ->
                        tokenVars[key] = tokenVarsObj.getString(key)
                    }
                    
                    if (id == "weixin") {
                        val botToken = tokenVars["WEIXIN_BOT_TOKEN"] ?: ""
                        val botId = tokenVars["WEIXIN_BOT_ID"] ?: ""
                        val baseUrl = tokenVars["WEIXIN_BASE_URL"] ?: ""
                        
                        if (botToken.isNotEmpty()) {
                            Log.i(TAG, "[机器人启动] 启动微信通道: botId=$botId, baseUrl=$baseUrl")
                            val extra = mapOf(
                                "WEIXIN_BOT_ID" to botId,
                                "WEIXIN_BASE_URL" to baseUrl
                            )
                            botManager.startBot("weixin", botToken, extra)
                            startedCount++
                        } else {
                            Log.w(TAG, "[机器人启动] 微信通道缺少 botToken")
                            skippedCount++
                        }
                    } else {
                        val token = tokenVars.values.firstOrNull() ?: ""
                        if (token.isNotEmpty()) {
                            Log.i(TAG, "[机器人启动] 启动通道: $id")
                            botManager.startBot(id, token, tokenVars - tokenVars.keys.first())
                            startedCount++
                        } else {
                            Log.w(TAG, "[机器人启动] 通道 $id 缺少token")
                            skippedCount++
                        }
                    }
                }
                
                val elapsed = System.currentTimeMillis() - startTime
                Log.i(TAG, "[机器人启动] 完成: 启动 $startedCount 个, 跳过 $skippedCount 个, 耗时 ${elapsed}ms")
            } catch (e: Exception) {
                Log.w(TAG, "[机器人启动] 失败: ${e.message}", e)
            }
        }
    }

    private fun preAllocateNativeMemory() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
                val largeMemClass = am.largeMemoryClass
                val normalMemClass = am.memoryClass
                Log.i(TAG, "Heap: normal=${normalMemClass}MB, large=${largeMemClass}MB")

                val runtime = Runtime.getRuntime()
                val maxMB = runtime.maxMemory() / 1024 / 1024
                Log.i(TAG, "Runtime maxMemory: ${maxMB}MB")

                System.loadLibrary("gguf-inference")
                val engine = ai.frankenai.nativeapp.llm.local.GgufLlmEngine.getInstance(this@FrankenAIApplication)
                val availMB = engine.getAvailableNativeMemoryMB()
                Log.i(TAG, "Native available memory: ${availMB}MB")

                if (availMB < 512) {
                    Log.w(TAG, "Very low native RAM (${availMB}MB), skipping pre-allocation to preserve memory for model loading")
                } else {
                    val targetMB = minOf(1024, (availMB * 0.3).toInt().coerceAtLeast(256))
                    val ok = engine.preAllocateNative(targetMB)
                    Log.i(TAG, "Pre-allocate ${targetMB}MB native: $ok")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Native memory pre-allocation failed", e)
            }
        }
    }

    private fun applyLanguageToContext(context: android.content.Context): android.content.Context {
        return try {
            val langCode = runBlocking {
                agiDataStore.data.map { it[stringPreferencesKey("app_language")] ?: "" }.first()
            }
            val locale = if (langCode.isEmpty()) {
                Locale.getDefault()
            } else {
                localeFromCode(langCode)
            }
            val config = Configuration(context.resources.configuration)
            config.setLocale(locale)
            config.setLocales(LocaleList(locale))
            val wrappedContext = context.createConfigurationContext(config)
            Log.i(TAG, "Context language: ${if (langCode.isEmpty()) "System Default (${locale.language})" else langCode}")
            wrappedContext
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply language to context", e)
            context
        }
    }

    private fun installBundledAdbKeyboard() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val pm = packageManager
                val isInstalled = try {
                    pm.getPackageInfo("com.android.adbkeyboard", 0)
                    true
                } catch (e: PackageManager.NameNotFoundException) {
                    false
                }

                if (isInstalled) {
                    Log.i(TAG, "[ADBKeyboard] 已安装，尝试启用")
                    enableAdbKeyboard()
                    return@launch
                }

                Log.i(TAG, "[ADBKeyboard] 未安装，开始从 assets 安装...")
                val apkFile = java.io.File(cacheDir, "ADBKeyboard.apk")
                assets.open("ADBKeyboard.apk").use { input ->
                    apkFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }

                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            androidx.core.content.FileProvider.getUriForFile(
                                this@FrankenAIApplication,
                                "$packageName.fileprovider",
                                apkFile
                            )
                        } else {
                            android.net.Uri.fromFile(apkFile)
                        },
                        "application/vnd.android.package-archive"
                    )
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(installIntent)
                Log.i(TAG, "[ADBKeyboard] 安装界面已打开")
            } catch (e: Exception) {
                Log.w(TAG, "[ADBKeyboard] 安装失败: ${e.message}", e)
            }
        }
    }

    private fun enableAdbKeyboard() {
        try {
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
            if (imm != null) {
                val enabledInputMethods = imm.enabledInputMethodList
                val adbKeyboardEnabled = enabledInputMethods.any {
                    it.packageName == "com.android.adbkeyboard"
                }
                if (!adbKeyboardEnabled) {
                    val shellResult = ai.frankenai.nativeapp.agent.shell.ShellExecutor.execute("ime enable com.android.adbkeyboard/.AdbIME", 5)
                    Log.i(TAG, "[ADBKeyboard] 启用结果: $shellResult")
                } else {
                    Log.i(TAG, "[ADBKeyboard] 已在启用列表中")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "[ADBKeyboard] 启用失败: ${e.message}", e)
        }
    }

    companion object {
        private const val TAG = "FrankenAIApplication"

        @Volatile
        var instance: FrankenAIApplication? = null
            private set

        fun isAppInForeground(): Boolean {
            return instance?.lifecycleObserver?.isAppInForeground ?: false
        }

        val SUPPORTED_LANGUAGES = listOf(
            "" to "System Default",
            "en" to "English",
            "zh" to "简体中文",
            "zh-TW" to "繁體中文",
            "ja" to "日本語",
            "ko" to "한국어",
            "fr" to "Français",
            "de" to "Deutsch",
            "es" to "Español",
            "pt" to "Português",
            "ru" to "Русский",
            "ar" to "العربية",
            "hi" to "हिन्दी",
            "it" to "Italiano"
        )

        fun localeFromCode(code: String): Locale {
            return when (code) {
                "zh" -> Locale.SIMPLIFIED_CHINESE
                "zh-TW" -> Locale.TRADITIONAL_CHINESE
                "en" -> Locale.ENGLISH
                "ja" -> Locale.JAPANESE
                "ko" -> Locale.KOREAN
                "fr" -> Locale.FRENCH
                "de" -> Locale.GERMAN
                "es" -> Locale("es")
                "pt" -> Locale("pt")
                "ru" -> Locale("ru")
                "ar" -> Locale("ar")
                "hi" -> Locale("hi")
                "it" -> Locale.ITALIAN
                else -> Locale.getDefault()
            }
        }
    }
}
