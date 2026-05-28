package ai.frankenai.nativeapp.voice

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ai.frankenai.nativeapp.agiDataStore
import ai.frankenai.nativeapp.util.RuntimeLogger
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object VoiceEngineManager {

    private const val TAG = "VoiceEngineManager"

    private val voiceLanguageKey = stringPreferencesKey("voice_language")
    private val useCloudSTTKey = booleanPreferencesKey("use_cloud_stt")
    private val useCloudTTSKey = booleanPreferencesKey("use_cloud_tts")
    private val cloudSTTUrlKey = stringPreferencesKey("cloud_stt_url")
    private val cloudTTSEngineKey = stringPreferencesKey("cloud_tts_engine")
    private val downloadedSTTLangsKey = stringSetPreferencesKey("downloaded_stt_langs")
    private val downloadedTTSLangsKey = stringSetPreferencesKey("downloaded_tts_langs")

    private const val VOICE_BASE_DIR = "voice"
    private const val STT_DIR = "stt"
    private const val TTS_DIR = "tts"

    private val useMossTtsKey = booleanPreferencesKey("use_moss_tts")

    private var sherpaEngine: SherpaVoiceEngine? = null
    private var systemEngine: SystemVoiceEngine? = null
    private var mossTtsEngine: MossTtsEngine? = null
    private var currentEngine: VoiceEngine? = null
    private var _currentEngineName = MutableStateFlow("system")
    val currentEngineName: StateFlow<String> = _currentEngineName.asStateFlow()
    private var initializedContext: Context? = null
    private var isInitialized = false
    private val initMutex = Mutex()

    private val _isEngineReady = MutableStateFlow(false)
    val isEngineReady: StateFlow<Boolean> = _isEngineReady.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private var voiceCallback: ((VoiceResult) -> Unit)? = null

    fun getVoiceLanguage(context: Context): Flow<VoiceLanguage> {
        return context.agiDataStore.data.map { prefs ->
            val code = prefs[voiceLanguageKey] ?: ""
            if (code.isEmpty()) VoiceLanguage.fromSystemLocale() else VoiceLanguage.fromCode(code)
        }
    }

    fun getUseCloudSTT(context: Context): Flow<Boolean> {
        return context.agiDataStore.data.map { it[useCloudSTTKey] ?: false }
    }

    fun getUseCloudTTS(context: Context): Flow<Boolean> {
        return context.agiDataStore.data.map { it[useCloudTTSKey] ?: false }
    }

    fun getDownloadedSTTLangs(context: Context): Flow<Set<String>> {
        return context.agiDataStore.data.map { it[downloadedSTTLangsKey] ?: emptySet() }
    }

    fun getDownloadedTTSLangs(context: Context): Flow<Set<String>> {
        return context.agiDataStore.data.map { it[downloadedTTSLangsKey] ?: emptySet() }
    }

    suspend fun setVoiceLanguage(context: Context, lang: VoiceLanguage) {
        context.agiDataStore.edit { it[voiceLanguageKey] = lang.code }
        reinitialize(context)
    }

    suspend fun setUseCloudSTT(context: Context, use: Boolean) {
        context.agiDataStore.edit { it[useCloudSTTKey] = use }
    }

    suspend fun setUseCloudTTS(context: Context, use: Boolean) {
        context.agiDataStore.edit { it[useCloudTTSKey] = use }
    }

    suspend fun initialize(context: Context) = initMutex.withLock {
        if (isInitialized) {
            RuntimeLogger.i(TAG, "语音引擎管理器已初始化，跳过重复初始�?)
            return@withLock
        }
        RuntimeLogger.i(TAG, "开始初始化语音引擎管理�?)
        try {
            initializedContext = context.applicationContext
            val prefs = context.agiDataStore.data
            val prefsMap = try {
                prefs.first()
            } catch (_: Exception) { null }
            val langCode = prefsMap?.get(voiceLanguageKey) ?: ""
            val lang = if (langCode.isEmpty()) VoiceLanguage.fromSystemLocale() else VoiceLanguage.fromCode(langCode)

            val useCloudSTT = prefsMap?.get(useCloudSTTKey) ?: false
            val useCloudTTS = prefsMap?.get(useCloudTTSKey) ?: false
            val useMossTts = prefsMap?.get(useMossTtsKey) ?: false

            val config = VoiceEngineConfig(
                language = lang,
                useCloudSTT = useCloudSTT,
                useCloudTTS = useCloudTTS,
            )

            val sttModelDir = File(context.filesDir, "voice/stt/${lang.sttModelId}")
            val hasSherpaSTT = sttModelDir.exists() && sttModelDir.listFiles()?.isNotEmpty() == true
            val hasMossTts = MossTtsModelDownloader.isModelDownloaded(context)

            RuntimeLogger.i(TAG, "模型检�? STT存在=$hasSherpaSTT, MossTTS存在=$hasMossTts")
            RuntimeLogger.i(TAG, "STT模型目录: ${sttModelDir.absolutePath}")

            val sherpaLibAvailable = try {
                Class.forName("com.k2fsa.sherpa.onnx.OfflineRecognizer")
                true
            } catch (_: ClassNotFoundException) {
                false
            }

            RuntimeLogger.i(TAG, "Sherpa库可�? $sherpaLibAvailable")

            if (systemEngine == null) {
                systemEngine = SystemVoiceEngine(config)
            }
            systemEngine?.setVoiceCallback { result ->
                handleVoiceResult(result)
            }
            systemEngine?.initialize(context)

            if (sherpaLibAvailable && hasSherpaSTT) {
                RuntimeLogger.i(TAG, "准备初始化Sherpa STT引擎")
                if (sherpaEngine == null) {
                    sherpaEngine = SherpaVoiceEngine(config)
                    RuntimeLogger.i(TAG, "SherpaVoiceEngine实例已创�?)
                }
                sherpaEngine?.setVoiceCallback { result ->
                    handleVoiceResult(result)
                }
                
                try {
                    sherpaEngine?.initialize(context)
                    RuntimeLogger.i(TAG, "SherpaVoiceEngine.initialize()已调�?)
                } catch (e: Exception) {
                    RuntimeLogger.e(TAG, "Sherpa引擎初始化异�? ${e.message}")
                    e.printStackTrace()
                    sherpaEngine = null
                } catch (e: Error) {
                    RuntimeLogger.e(TAG, "Sherpa引擎初始化错�? ${e.message}")
                    e.printStackTrace()
                    sherpaEngine = null
                }
                
                // Pass Sherpa recognizer to SystemVoiceEngine for offline STT fallback
                val sherpaRecognizer = sherpaEngine?.getRecognizer()
                systemEngine?.setSherpaRecognizer(sherpaRecognizer)
                RuntimeLogger.i(TAG, "Sherpa recognizer passed to SystemVoiceEngine: ${sherpaRecognizer != null}")
                
                if (sherpaEngine != null) {
                    currentEngine = sherpaEngine
                    _currentEngineName.value = "sherpa-stt"
                    Log.i(TAG, "Using Sherpa-ONNX STT (STT: $hasSherpaSTT)")
                } else {
                    RuntimeLogger.w(TAG, "Sherpa引擎初始化失败，回退到系统引�?)
                    currentEngine = systemEngine
                    _currentEngineName.value = "system"
                }
            } else if (useMossTts && hasMossTts) {
                RuntimeLogger.i(TAG, "准备初始化MossTTS引擎")
                try {
                    if (mossTtsEngine == null) {
                        mossTtsEngine = MossTtsEngine(config)
                        RuntimeLogger.i(TAG, "MossTtsEngine实例已创�?)
                    }
                    mossTtsEngine?.setVoiceCallback { result ->
                        handleVoiceResult(result)
                    }
                    mossTtsEngine?.initialize(context)
                    RuntimeLogger.i(TAG, "MossTtsEngine.initialize()已调�?)
                    currentEngine = systemEngine
                    _currentEngineName.value = "system+moss-tts"
                    Log.i(TAG, "Using system STT + MOSS-TTS-Nano for TTS")
                } catch (e: Exception) {
                    RuntimeLogger.e(TAG, "MossTTS引擎初始化异�? ${e.message}")
                    e.printStackTrace()
                    mossTtsEngine = null
                    currentEngine = systemEngine
                    _currentEngineName.value = "system"
                } catch (e: Error) {
                    RuntimeLogger.e(TAG, "MossTTS引擎初始化错�? ${e.message}")
                    e.printStackTrace()
                    mossTtsEngine = null
                    currentEngine = systemEngine
                    _currentEngineName.value = "system"
                }
            } else {
                RuntimeLogger.i(TAG, "未满足Sherpa STT引擎初始化条�? sherpaLibAvailable=$sherpaLibAvailable, hasSherpaSTT=$hasSherpaSTT")
                currentEngine = systemEngine
                _currentEngineName.value = "system"
                Log.i(TAG, "Using system voice engine (built-in, no download needed)")
            }

            isInitialized = true
            _isEngineReady.value = true
            RuntimeLogger.i(TAG, "语音引擎管理器初始化完成")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "语音引擎管理器初始化异常: ${e.message}")
            e.printStackTrace()
            currentEngine = systemEngine
            _currentEngineName.value = "system"
            isInitialized = true
            _isEngineReady.value = true
        } catch (e: Error) {
            RuntimeLogger.e(TAG, "语音引擎管理器初始化错误: ${e.message}")
            e.printStackTrace()
            currentEngine = systemEngine
            _currentEngineName.value = "system"
            isInitialized = true
            _isEngineReady.value = true
        }
    }

    private suspend fun reinitialize(context: Context) {
        RuntimeLogger.i(TAG, "开始重新初始化语音引擎")
        try {
            currentEngine?.release()
            sherpaEngine = null
            systemEngine = null
            mossTtsEngine = null
            isInitialized = false
            _isEngineReady.value = false
            initialize(context)
            RuntimeLogger.i(TAG, "语音引擎重新初始化完�?)
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "语音引擎重新初始化异�? ${e.message}")
            e.printStackTrace()
            isInitialized = true
            _isEngineReady.value = true
        } catch (e: Error) {
            RuntimeLogger.e(TAG, "语音引擎重新初始化错�? ${e.message}")
            e.printStackTrace()
            isInitialized = true
            _isEngineReady.value = true
        }
    }

    fun setVoiceCallback(callback: ((VoiceResult) -> Unit)?) {
        voiceCallback = callback
    }

    suspend fun startListening() {
        val startTime = System.currentTimeMillis()
        RuntimeLogger.i(TAG, "[语音] ===== 开始语音识�?=====")
        RuntimeLogger.i(TAG, "[语音] 引擎状�? isInitialized=$isInitialized, engineName=${_currentEngineName.value}")
        
        if (_isListening.value) {
            stopListening()
            kotlinx.coroutines.delay(200)
        }
        
        if (!isInitialized && initializedContext != null) {
            RuntimeLogger.i(TAG, "[语音] 引擎未初始化，尝试重新初始化...")
            initialize(initializedContext!!)
        }
        
        if (currentEngine == null) {
            RuntimeLogger.e(TAG, "[语音] 错误: 当前引擎为空，无法启动监�?)
            handleVoiceResult(VoiceResult.Error("语音引擎未就�?))
            return
        }
        
        RuntimeLogger.i(TAG, "[语音] 调用引擎 startListening()...")
        try {
            sherpaEngine?.setVoiceCallback { result ->
                handleVoiceResult(result)
            }
            systemEngine?.setVoiceCallback { result ->
                handleVoiceResult(result)
            }
            _isListening.value = true
            val startElapsed = System.currentTimeMillis() - startTime
            RuntimeLogger.i(TAG, "[语音] 语音识别已启动，准备耗时: ${startElapsed}ms")
            currentEngine?.startListening()
            val elapsed = System.currentTimeMillis() - startTime
            RuntimeLogger.i(TAG, "[语音] 语音识别结束，总耗时: ${elapsed}ms")
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) {
                RuntimeLogger.i(TAG, "[语音] 语音识别协程被取消（正常行为�?)
            } else {
                RuntimeLogger.e(TAG, "[语音] 启动语音识别失败: ${e.message}", e)
                handleVoiceResult(VoiceResult.Error("启动语音失败: ${e.message}"))
            }
            _isListening.value = false
        }
    }

    fun stopListening() {
        RuntimeLogger.i(TAG, "[语音] 停止语音识别...")
        currentEngine?.stopListening()
        _isListening.value = false
        RuntimeLogger.i(TAG, "[语音] 语音识别已停�?)
    }

    fun prepareSTT() {
        sherpaEngine?.prepare()
    }

    fun unprepareSTT() {
        sherpaEngine?.unprepare()
    }

    fun quickRecognize(samples: FloatArray): String? {
        return sherpaEngine?.quickRecognize(samples)
    }

    fun speak(text: String) {
        val ttsEngine = mossTtsEngine ?: systemEngine ?: currentEngine
        if (!isInitialized && initializedContext != null) {
            val ctx = initializedContext!!
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    initialize(ctx)
                    val engine = mossTtsEngine ?: systemEngine ?: currentEngine
                    engine?.speak(text)
                    monitorSpeakingState(engine)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to initialize voice engine for speak", e)
                    _isSpeaking.value = false
                }
            }
        } else if (ttsEngine != null) {
            ttsEngine.speak(text)
            monitorSpeakingState(ttsEngine)
        } else {
            Log.w(TAG, "Voice engine not initialized, cannot speak")
            _isSpeaking.value = false
            return
        }
        _isSpeaking.value = true
    }

    private fun monitorSpeakingState(engine: VoiceEngine?) {
        if (engine == null) {
            _isSpeaking.value = false
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            while (engine.state.value == VoiceEngineState.SPEAKING) {
                delay(100)
            }
            _isSpeaking.value = false
        }
    }

    fun stopSpeaking() {
        val ttsEngine = mossTtsEngine ?: systemEngine ?: currentEngine
        ttsEngine?.stopSpeaking()
        _isSpeaking.value = false
    }

    fun release() {
        currentEngine?.release()
        mossTtsEngine?.release()
        sherpaEngine = null
        systemEngine = null
        mossTtsEngine = null
        currentEngine = null
        isInitialized = false
        _isEngineReady.value = false
        _isListening.value = false
        _isSpeaking.value = false
    }

    fun getCurrentEngine(): VoiceEngine? {
        return currentEngine
    }

    fun getSystemEngine(): SystemVoiceEngine? {
        return systemEngine
    }

    fun isModelDownloaded(context: Context, lang: VoiceLanguage, type: String): Boolean {
        if (type != "stt") return false
        val modelId = lang.sttModelId
        val internalDir = File(context.filesDir, "voice/stt/$modelId")
        if (internalDir.exists() && internalDir.listFiles()?.isNotEmpty() == true) return true
        val externalDir = File(android.os.Environment.getExternalStorageDirectory(), "frankenAI/workspace/voice/stt/$modelId")
        return externalDir.exists() && externalDir.listFiles()?.isNotEmpty() == true
    }

    fun getLocalModels(context: Context): Map<String, List<String>> {
        val result = mutableMapOf<String, List<String>>()

        val voiceDir = File(context.filesDir, VOICE_BASE_DIR)
        if (voiceDir.exists()) {
            val sttDir = File(voiceDir, STT_DIR)
            if (sttDir.exists()) {
                val models = sttDir.listFiles()?.filter { it.isDirectory }?.map { it.name } ?: emptyList()
                if (models.isNotEmpty()) result[STT_DIR] = models
            }

            val ttsDir = File(voiceDir, TTS_DIR)
            if (ttsDir.exists()) {
                val models = ttsDir.listFiles()?.filter { it.isDirectory }?.map { it.name } ?: emptyList()
                if (models.isNotEmpty()) result[TTS_DIR] = models
            }
        }

        if (isMossTtsDownloaded(context)) {
            val existing = result[TTS_DIR]?.toMutableList() ?: mutableListOf()
            if (!existing.contains("moss_tts_nano")) {
                existing.add("moss_tts_nano")
            }
            result[TTS_DIR] = existing
        }

        return result
    }

    suspend fun exportModel(context: Context, type: String, modelId: String, destFile: File): Boolean {
        return try {
            val sourceDir = if (modelId == "moss_tts_nano") {
                MossTtsModelDownloader.getModelDir(context)
            } else {
                File(context.filesDir, "voice/$type/$modelId")
            }
            if (!sourceDir.exists()) return false

            ZipOutputStream(FileOutputStream(destFile)).use { zos ->
                sourceDir.walkTopDown().forEach { file ->
                    if (file.isFile) {
                        val relativePath = file.relativeTo(sourceDir).path.replace(File.separator, "/")
                        zos.putNextEntry(ZipEntry("$type/$modelId/$relativePath"))
                        FileInputStream(file).use { fis ->
                            fis.copyTo(zos)
                        }
                        zos.closeEntry()
                    }
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Export model failed: ${e.message}", e)
            false
        }
    }

    suspend fun importModel(context: Context, sourceFile: File, onProgress: (Float) -> Unit): Boolean {
        return try {
            val totalSize = sourceFile.length()
            var processedSize = 0L

            ZipInputStream(FileInputStream(sourceFile)).use { zis ->
                var entry: ZipEntry?
                while (zis.nextEntry.also { entry = it } != null) {
                    val entryName = entry!!.name
                    val parts = entryName.split("/")
                    if (parts.size < 3) {
                        zis.closeEntry()
                        continue
                    }

                    val type = parts[0]
                    val modelId = parts[1]
                    val relativePath = parts.drop(2).joinToString("/")

                    if (type != STT_DIR && type != TTS_DIR) {
                        zis.closeEntry()
                        continue
                    }

                    val targetDir = if (modelId == "moss_tts_nano") {
                        val dir = android.os.Environment.getExternalStorageDirectory()
                        File(dir, "frankenAI/workspace/voice/$type/$modelId")
                    } else {
                        File(context.filesDir, "voice/$type/$modelId")
                    }
                    targetDir.mkdirs()

                    val targetFile = File(targetDir, relativePath)
                    targetFile.parentFile?.mkdirs()

                    FileOutputStream(targetFile).use { fos ->
                        val buffer = ByteArray(8192)
                        var len: Int
                        while (zis.read(buffer).also { len = it } > 0) {
                            fos.write(buffer, 0, len)
                            processedSize += len
                            if (totalSize > 0) {
                                onProgress(processedSize.toFloat() / totalSize)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }

            onProgress(1f)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Import model failed: ${e.message}", e)
            false
        }
    }

    suspend fun deleteModel(context: Context, type: String, modelId: String): Boolean {
        return try {
            if (modelId == "moss_tts_nano") {
                deleteMossTtsModel(context)
                return true
            }
            val dir = File(context.filesDir, "voice/$type/$modelId")
            if (dir.exists()) {
                dir.deleteRecursively()
                if (type == "stt") {
                    context.agiDataStore.edit { prefs ->
                        val existing = prefs[downloadedSTTLangsKey] ?: emptySet()
                        prefs[downloadedSTTLangsKey] = existing - modelId
                    }
                }
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Delete model failed: ${e.message}", e)
            false
        }
    }

    suspend fun downloadModel(context: Context, lang: VoiceLanguage, type: String, onProgress: (Float) -> Unit) {
        if (type != "stt") return
        val tempEngine = SherpaVoiceEngine(VoiceEngineConfig(language = lang))
        try {
            tempEngine.downloadModel(context, type, onProgress)
            context.agiDataStore.edit { prefs ->
                val existing = prefs[downloadedSTTLangsKey] ?: emptySet()
                prefs[downloadedSTTLangsKey] = existing + lang.code
            }
        } finally {
            tempEngine.release()
        }
    }

    fun getCurrentLanguage(context: Context): VoiceLanguage {
        val langCode = try {
            kotlinx.coroutines.runBlocking {
                context.agiDataStore.data.first()[voiceLanguageKey] ?: ""
            }
        } catch (_: Exception) { "" }
        return if (langCode.isEmpty()) VoiceLanguage.fromSystemLocale() else VoiceLanguage.fromCode(langCode)
    }

    private fun handleVoiceResult(result: VoiceResult) {
        when (result) {
            is VoiceResult.FinalText -> {
                _isListening.value = false
                RuntimeLogger.i(TAG, "[语音] 识别结果(最�?: \"${result.text}\"")
            }
            is VoiceResult.Error -> {
                _isListening.value = false
                RuntimeLogger.e(TAG, "[语音] 识别错误: ${result.message}")
            }
            is VoiceResult.PartialText -> {
                RuntimeLogger.d(TAG, "[语音] 识别结果(部分): \"${result.text}\"")
            }
        }
        voiceCallback?.invoke(result)
    }

    suspend fun setUseMossTts(context: Context, use: Boolean) {
        context.agiDataStore.edit { it[useMossTtsKey] = use }
        if (use) {
            reinitialize(context)
        } else {
            mossTtsEngine?.release()
            mossTtsEngine = null
        }
    }

    fun getUseMossTts(context: Context): Flow<Boolean> {
        return context.agiDataStore.data.map { it[useMossTtsKey] ?: false }
    }

    fun isMossTtsDownloaded(context: Context): Boolean {
        return MossTtsModelDownloader.isModelDownloaded(context)
    }

    fun getMossTtsModelSize(context: Context): Long {
        return MossTtsModelDownloader.getModelSize(context)
    }

    suspend fun downloadMossTtsModel(context: Context, onProgress: (Float) -> Unit) {
        MossTtsModelDownloader.downloadModels(context, onProgress)
    }

    fun deleteMossTtsModel(context: Context) {
        MossTtsModelDownloader.deleteModels(context)
        mossTtsEngine?.release()
        mossTtsEngine = null
    }
}
