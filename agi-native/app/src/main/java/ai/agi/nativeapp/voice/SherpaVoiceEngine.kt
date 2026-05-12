package ai.agi.nativeapp.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import ai.agi.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.BufferedInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream

class SherpaVoiceEngine(
    initialConfig: VoiceEngineConfig = VoiceEngineConfig()
) : VoiceEngine {

    private val _state = MutableStateFlow(VoiceEngineState.IDLE)
    override val state: StateFlow<VoiceEngineState> = _state.asStateFlow()

    private var _config = initialConfig
    override val config: VoiceEngineConfig get() = _config

    private var recognizer: Any? = null
    private var recognizerStream: Any? = null
    private var audioRecord: AudioRecord? = null
    @Volatile
    private var isPrepared = false
    @Volatile
    private var isRecording = false
    @Volatile
    private var hasUnsentPartialResult = false
    private var voiceCallback: ((VoiceResult) -> Unit)? = null
    private var sherpaAvailable = false
    private var appContext: Context? = null
    private var recordingStartTime: Long = 0
    private var lastRecognizedText: String = ""

    private val TAG = "SherpaVoiceEngine"

    fun setVoiceCallback(callback: (VoiceResult) -> Unit) {
        voiceCallback = callback
    }

    fun getRecognizer(): Any? = recognizer

    override suspend fun initialize(context: Context) {
        appContext = context.applicationContext
        _state.value = VoiceEngineState.LOADING
        try {
            Class.forName("com.k2fsa.sherpa.onnx.OfflineRecognizer")
            sherpaAvailable = true
            RuntimeLogger.i(TAG, "Sherpa-ONNX library found")
        } catch (_: ClassNotFoundException) {
            sherpaAvailable = false
            RuntimeLogger.w(TAG, "Sherpa-ONNX library not found, engine will be unavailable")
            _state.value = VoiceEngineState.ERROR
            return
        }

        try {
            RuntimeLogger.i(TAG, "[initialize] 开始初始化STT")
            initSTT(context)
            RuntimeLogger.i(TAG, "[initialize] STT初始化完成")
            _state.value = VoiceEngineState.READY
            RuntimeLogger.i(TAG, "STT engine initialized, lang=${_config.language.code}")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to initialize STT engine: ${e.message}")
            e.printStackTrace()
            _state.value = VoiceEngineState.ERROR
        } catch (e: Error) {
            RuntimeLogger.e(TAG, "Failed to initialize STT engine with Error: ${e.message}")
            e.printStackTrace()
            _state.value = VoiceEngineState.ERROR
        }
    }

    private fun initSTT(context: Context) {
        val lang = _config.language
        val modelDir = File(context.filesDir, "voice/stt/${lang.sttModelId}")
        RuntimeLogger.i(TAG, "[initSTT] 开始初始化, modelDir=$modelDir")
        if (!modelDir.exists() || modelDir.listFiles()?.isEmpty() != false) {
            RuntimeLogger.w(TAG, "STT model not downloaded: ${lang.sttModelId}")
            recognizer = null
            return
        }

        val files = modelDir.listFiles()?.map { it.name } ?: emptyList()
        RuntimeLogger.i(TAG, "STT model dir contents: ${files.joinToString(", ")}")

        try {
            RuntimeLogger.i(TAG, "[initSTT] 开始加载Sherpa类")
            val featConfigClass = Class.forName("com.k2fsa.sherpa.onnx.FeatureConfig")
            RuntimeLogger.i(TAG, "[initSTT] FeatureConfig类加载成功")
            val modelConfigClass = Class.forName("com.k2fsa.sherpa.onnx.OnlineModelConfig")
            RuntimeLogger.i(TAG, "[initSTT] OnlineModelConfig类加载成功")
            val transducerConfigClass = Class.forName("com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig")
            RuntimeLogger.i(TAG, "[initSTT] OnlineTransducerModelConfig类加载成功")
            val recognizerConfigClass = Class.forName("com.k2fsa.sherpa.onnx.OnlineRecognizerConfig")
            RuntimeLogger.i(TAG, "[initSTT] OnlineRecognizerConfig类加载成功")
            val recognizerClass = Class.forName("com.k2fsa.sherpa.onnx.OnlineRecognizer")
            RuntimeLogger.i(TAG, "[initSTT] OnlineRecognizer类加载成功")

            val encoderFile = findModelFile(modelDir, "encoder")
            val decoderFile = findModelFile(modelDir, "decoder")
            val joinerFile = findModelFile(modelDir, "joiner")
            RuntimeLogger.i(TAG, "[initSTT] 模型文件查找结果: encoder=$encoderFile, decoder=$decoderFile, joiner=$joinerFile")

            if (encoderFile == null || decoderFile == null || joinerFile == null) {
                RuntimeLogger.w(TAG, "STT model files incomplete: encoder=$encoderFile, decoder=$decoderFile, joiner=$joinerFile")
                recognizer = null
                return
            }

            RuntimeLogger.i(TAG, "STT model files: encoder=${encoderFile.name}, decoder=${decoderFile.name}, joiner=${joinerFile.name}")

            val tokensFile = findModelFile(modelDir, "tokens")
            RuntimeLogger.i(TAG, "[initSTT] tokens文件查找结果: $tokensFile")
            if (tokensFile == null) {
                RuntimeLogger.w(TAG, "STT tokens.txt not found")
                recognizer = null
                return
            }

            RuntimeLogger.i(TAG, "[initSTT] 创建配置实例")
            
            try {
                RuntimeLogger.i(TAG, "[initSTT] 尝试创建TransducerConfig")
                val transducerConfig = transducerConfigClass.getConstructor().newInstance()
                RuntimeLogger.i(TAG, "[initSTT] TransducerConfig实例创建成功，开始设置encoder")
                transducerConfigClass.getMethod("setEncoder", String::class.java).invoke(transducerConfig, encoderFile.absolutePath)
                RuntimeLogger.i(TAG, "[initSTT] encoder设置成功")
                transducerConfigClass.getMethod("setDecoder", String::class.java).invoke(transducerConfig, decoderFile.absolutePath)
                RuntimeLogger.i(TAG, "[initSTT] decoder设置成功")
                transducerConfigClass.getMethod("setJoiner", String::class.java).invoke(transducerConfig, joinerFile.absolutePath)
                RuntimeLogger.i(TAG, "[initSTT] joiner设置成功")

                RuntimeLogger.i(TAG, "[initSTT] 尝试创建ModelConfig")
                val modelConfig = modelConfigClass.getConstructor().newInstance()
                RuntimeLogger.i(TAG, "[initSTT] ModelConfig实例创建成功，开始设置transducer")
                modelConfigClass.getMethod("setTransducer", transducerConfigClass).invoke(modelConfig, transducerConfig)
                RuntimeLogger.i(TAG, "[initSTT] transducer设置成功")
                modelConfigClass.getMethod("setTokens", String::class.java).invoke(modelConfig, tokensFile.absolutePath)
                RuntimeLogger.i(TAG, "[initSTT] tokens设置成功")
                modelConfigClass.getMethod("setNumThreads", Int::class.java).invoke(modelConfig, 2)
                RuntimeLogger.i(TAG, "[initSTT] numThreads设置成功")

                RuntimeLogger.i(TAG, "[initSTT] 尝试创建FeatureConfig")
                val featConfig = featConfigClass.getConstructor().newInstance()
                RuntimeLogger.i(TAG, "[initSTT] FeatureConfig实例创建成功，开始设置sampleRate")
                featConfigClass.getMethod("setSampleRate", Int::class.java).invoke(featConfig, 16000)
                RuntimeLogger.i(TAG, "[initSTT] sampleRate设置成功")
                featConfigClass.getMethod("setFeatureDim", Int::class.java).invoke(featConfig, 80)
                RuntimeLogger.i(TAG, "[initSTT] featureDim设置成功")

                RuntimeLogger.i(TAG, "[initSTT] 尝试配置EndpointConfig")
                try {
                    val endpointConfigClass = Class.forName("com.k2fsa.sherpa.onnx.EndpointConfig")
                    val endpointRuleClass = Class.forName("com.k2fsa.sherpa.onnx.EndpointRule")
                    val endpointConfig = endpointConfigClass.getConstructor().newInstance()
                    val rule1 = endpointRuleClass.getConstructor(Boolean::class.java, Float::class.java, Float::class.java).newInstance(true, 5.0f, 0.0f)
                    val rule2 = endpointRuleClass.getConstructor(Boolean::class.java, Float::class.java, Float::class.java).newInstance(false, 3.0f, 20.0f)
                    val rule3 = endpointRuleClass.getConstructor(Boolean::class.java, Float::class.java, Float::class.java).newInstance(false, 60.0f, 0.0f)
                    endpointConfigClass.getMethod("setRule1", endpointRuleClass).invoke(endpointConfig, rule1)
                    endpointConfigClass.getMethod("setRule2", endpointRuleClass).invoke(endpointConfig, rule2)
                    endpointConfigClass.getMethod("setRule3", endpointRuleClass).invoke(endpointConfig, rule3)
                    RuntimeLogger.i(TAG, "[initSTT] EndpointConfig设置成功: rule1=5.0s, rule2=3.0s/20s, rule3=60s")
                } catch (e: Exception) {
                    RuntimeLogger.w(TAG, "[initSTT] EndpointConfig设置失败(使用默认值): ${e.message}")
                }

                RuntimeLogger.i(TAG, "[initSTT] 尝试创建RecognizerConfig")
                val config = recognizerConfigClass.getConstructor().newInstance()
                RuntimeLogger.i(TAG, "[initSTT] RecognizerConfig实例创建成功，开始设置featConfig")
                recognizerConfigClass.getMethod("setFeatConfig", featConfigClass).invoke(config, featConfig)
                RuntimeLogger.i(TAG, "[initSTT] featConfig设置成功")
                recognizerConfigClass.getMethod("setModelConfig", modelConfigClass).invoke(config, modelConfig)

                try {
                    val endpointConfigClass = Class.forName("com.k2fsa.sherpa.onnx.EndpointConfig")
                    val endpointConfig = endpointConfigClass.getConstructor().newInstance()
                    val endpointRuleClass = Class.forName("com.k2fsa.sherpa.onnx.EndpointRule")
                    val rule1 = endpointRuleClass.getConstructor(Boolean::class.java, Float::class.java, Float::class.java).newInstance(true, 5.0f, 0.0f)
                    val rule2 = endpointRuleClass.getConstructor(Boolean::class.java, Float::class.java, Float::class.java).newInstance(false, 3.0f, 20.0f)
                    val rule3 = endpointRuleClass.getConstructor(Boolean::class.java, Float::class.java, Float::class.java).newInstance(false, 60.0f, 0.0f)
                    endpointConfigClass.getMethod("setRule1", endpointRuleClass).invoke(endpointConfig, rule1)
                    endpointConfigClass.getMethod("setRule2", endpointRuleClass).invoke(endpointConfig, rule2)
                    endpointConfigClass.getMethod("setRule3", endpointRuleClass).invoke(endpointConfig, rule3)
                    recognizerConfigClass.getMethod("setEndpointConfig", endpointConfigClass).invoke(config, endpointConfig)
                    RuntimeLogger.i(TAG, "[initSTT] EndpointConfig已应用到RecognizerConfig")
                } catch (e: Exception) {
                    RuntimeLogger.w(TAG, "[initSTT] 应用EndpointConfig失败: ${e.message}")
                }
                RuntimeLogger.i(TAG, "[initSTT] modelConfig设置成功")

                RuntimeLogger.i(TAG, "[initSTT] 尝试创建OnlineRecognizer")
                // 尝试不同的构造函数签名
                val constructors = recognizerClass.declaredConstructors
                RuntimeLogger.i(TAG, "[initSTT] 可用构造函数: ${constructors.map { it.parameterTypes.joinToString(", ") { it.name } }}")
                
                // 优先尝试单参数构造函数 (只需要 config)
                recognizer = try {
                    val ctor = recognizerClass.getConstructor(recognizerConfigClass)
                    RuntimeLogger.i(TAG, "[initSTT] 使用单参数构造函数")
                    ctor.newInstance(config)
                } catch (e: NoSuchMethodException) {
                    RuntimeLogger.i(TAG, "[initSTT] 单参数不存在，尝试双参数 (AssetManager, Config)")
                    recognizerClass.getConstructor(
                        android.content.res.AssetManager::class.java, recognizerConfigClass
                    ).newInstance(null, config)
                }
                RuntimeLogger.i(TAG, "[initSTT] OnlineRecognizer实例创建成功")
                
                // 验证 createStream 方法是否存在
                try {
                    val streamMethod = recognizerClass.getMethod("createStream", String::class.java)
                    RuntimeLogger.i(TAG, "[initSTT] createStream(String) 方法存在")
                } catch (e: NoSuchMethodException) {
                    try {
                        recognizerClass.getMethod("createStream")
                        RuntimeLogger.i(TAG, "[initSTT] createStream() 无参方法存在")
                    } catch (e2: NoSuchMethodException) {
                        val methods = recognizerClass.methods.map { it.name }.distinct()
                        RuntimeLogger.w(TAG, "[initSTT] createStream 方法未找到, 可用方法: ${methods.joinToString(", ")}")
                    }
                }

                RuntimeLogger.i(TAG, "STT initialized for ${lang.code}")
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[initSTT] 创建配置实例异常: ${e::class.java.name} - ${e.message}")
                RuntimeLogger.e(TAG, "[initSTT] 异常堆栈: ${android.util.Log.getStackTraceString(e)}")
                e.printStackTrace()
                recognizer = null
            } catch (e: Error) {
                RuntimeLogger.e(TAG, "[initSTT] 创建配置实例错误: ${e::class.java.name} - ${e.message}")
                RuntimeLogger.e(TAG, "[initSTT] 错误堆栈: ${android.util.Log.getStackTraceString(e)}")
                e.printStackTrace()
                recognizer = null
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "STT init failed for ${lang.code}, modelDir=$modelDir, error=${e.message}")
            e.printStackTrace()
            recognizer = null
        } catch (e: Error) {
            RuntimeLogger.e(TAG, "STT init failed with Error: ${e.message}")
            e.printStackTrace()
            recognizer = null
        }
    }

    private fun findModelFile(dir: File, baseName: String): File? {
        val exact = File(dir, "$baseName.onnx")
        if (exact.exists()) return exact
        
        val exactTxt = File(dir, "$baseName.txt")
        if (exactTxt.exists()) return exactTxt

        val files = dir.listFiles()?.filter { it.name.startsWith(baseName) && (it.name.endsWith(".onnx") || it.name.endsWith(".txt")) } ?: emptyList()
        if (files.isNotEmpty()) {
            return files.firstOrNull { !it.name.contains("chunk") } ?: files.first()
        }
        return null
    }

    fun prepare() {
        if (isPrepared || isRecording || recognizer == null) return
        try {
            val sampleRate = 16000
            val bufferSize = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (bufferSize <= 0) {
                RuntimeLogger.e(TAG, "[prepare] Invalid buffer size: $bufferSize")
                return
            }

            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize * 4
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                RuntimeLogger.e(TAG, "[prepare] AudioRecord not initialized")
                audioRecord?.release()
                audioRecord = null
                return
            }

            recognizerStream = recognizer!!.javaClass.getMethod("createStream", String::class.java).invoke(recognizer, "")
            isPrepared = true
            RuntimeLogger.i(TAG, "[prepare] AudioRecord + Stream 预加载完成")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[prepare] 预加载失败: ${e.message}")
            audioRecord?.release()
            audioRecord = null
        }
    }

    fun unprepare() {
        if (isRecording) return
        if (!isPrepared) return
        try {
            audioRecord?.release()
        } catch (_: Exception) {}
        audioRecord = null
        try {
            recognizerStream?.let { stream ->
                stream.javaClass.getMethod("release").invoke(stream)
            }
        } catch (_: Exception) {}
        recognizerStream = null
        isPrepared = false
        RuntimeLogger.i(TAG, "[unprepare] 预加载资源已释放")
    }

    fun quickRecognize(samples: FloatArray): String? {
        val rec = recognizer ?: return null
        try {
            val stream = try {
                rec.javaClass.getMethod("createStream", String::class.java).invoke(rec, "")
            } catch (_: Exception) {
                rec.javaClass.getMethod("createStream").invoke(rec)
            }

            stream.javaClass.getMethod("acceptWaveform", FloatArray::class.java, Int::class.javaPrimitiveType)
                .invoke(stream, samples, 16000)

            while (rec.javaClass.getMethod("isReady", stream.javaClass).invoke(rec, stream) as? Boolean == true) {
                rec.javaClass.getMethod("decode", stream.javaClass).invoke(rec, stream)
            }

            val result = rec.javaClass.getMethod("getResult", stream.javaClass).invoke(rec, stream)
            val rawText = result?.javaClass?.getMethod("getText")?.invoke(result)
            val text = when (rawText) {
                is String -> rawText
                null -> ""
                else -> rawText.toString()
            }

            try {
                stream.javaClass.getMethod("release").invoke(stream)
            } catch (_: Exception) {}

            val cleaned = text.trim()
            if (cleaned.isBlank() || cleaned == "null" || cleaned == "Null" || cleaned == "NULL") {
                return null
            }
            return cleaned
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[quickRecognize] 失败: ${e.message}")
            return null
        }
    }

    override suspend fun startListening() {
        if (isRecording) {
            RuntimeLogger.w(TAG, "[startListening] Already recording, skipping duplicate call")
            return
        }

        if (recognizer == null) {
            val lang = _config.language
            val modelDir = File(appContext?.filesDir ?: return, "voice/stt/${lang.sttModelId}")
            val hasModelFiles = modelDir.exists() && modelDir.listFiles()?.isNotEmpty() == true
            val errorMsg = if (hasModelFiles) {
                "STT 模型初始化失败。模型文件存在但无法加载，请检查模型文件是否完整或重新下载。"
            } else {
                "STT 模型未下载。请先下载 ${lang.nativeName} 语音识别模型。"
            }
            voiceCallback?.invoke(VoiceResult.Error(errorMsg))
            return
        }

        withContext(Dispatchers.IO) {
            try {
                _state.value = VoiceEngineState.LISTENING
                isRecording = true

                val sampleRate = 16000

                if (isPrepared && audioRecord != null && recognizerStream != null) {
                    RuntimeLogger.i(TAG, "[startListening] 使用预加载资源，即时开始录音")
                } else {
                    isPrepared = false
                    val bufferSize = AudioRecord.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    )

                    if (bufferSize <= 0) {
                        RuntimeLogger.e(TAG, "[startListening] Invalid buffer size: $bufferSize")
                        voiceCallback?.invoke(VoiceResult.Error("音频缓冲区大小无效: $bufferSize"))
                        return@withContext
                    }

                    audioRecord = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize * 4
                    )

                    val recordState = audioRecord?.state ?: 0
                    if (recordState != AudioRecord.STATE_INITIALIZED) {
                        RuntimeLogger.e(TAG, "[startListening] AudioRecord not initialized, state=$recordState")
                        audioRecord?.release()
                        audioRecord = null
                        voiceCallback?.invoke(VoiceResult.Error("麦克风初始化失败，请检查麦克风权限"))
                        return@withContext
                    }

                    recognizerStream = recognizer!!.javaClass.getMethod("createStream", String::class.java).invoke(recognizer, "")
                }

                audioRecord?.startRecording()
                val recordingState = audioRecord?.recordingState ?: 0
                RuntimeLogger.i(TAG, "[startListening] AudioRecord started, recordingState=$recordingState, prepared=$isPrepared")
                
                recordingStartTime = System.currentTimeMillis()
                lastRecognizedText = ""
                hasUnsentPartialResult = false

                val stream = recognizerStream!!
                val bufferSize = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val shortBuffer = ShortArray(bufferSize)
                val floatBuffer = FloatArray(bufferSize)

                val getResultMethod = recognizer!!.javaClass.getMethod("getResult", stream.javaClass)
                val resetMethod = recognizer!!.javaClass.getMethod("reset", stream.javaClass)
                val isReadyMethod = recognizer!!.javaClass.getMethod("isReady", stream.javaClass)
                val decodeMethod = recognizer!!.javaClass.getMethod("decode", stream.javaClass)
                val isEndpointMethod = recognizer!!.javaClass.getMethod("isEndpoint", stream.javaClass)
                
                val floatArrayClass = FloatArray(0).javaClass
                val acceptMethod = stream.javaClass.getMethod("acceptWaveform", floatArrayClass, Integer.TYPE)
                
                RuntimeLogger.i(TAG, "[startListening] 录音循环开始")

                val maxRecordingMs = 30000L

                while (isRecording && isActive) {
                    if (recognizer == null || !isRecording) break
                    val elapsed = System.currentTimeMillis() - recordingStartTime
                    if (elapsed > maxRecordingMs) {
                        RuntimeLogger.i(TAG, "[startListening] 录音超过${maxRecordingMs}ms限制，自动停止")
                        break
                    }
                    val numRead = audioRecord?.read(shortBuffer, 0, shortBuffer.size) ?: 0
                    if (numRead < 0) {
                        RuntimeLogger.e(TAG, "[startListening] AudioRecord.read error: $numRead")
                        break
                    }
                    if (numRead > 0) {
                        for (i in 0 until numRead) {
                            floatBuffer[i] = shortBuffer[i] / 32768f
                        }
                        if (!isRecording) continue
                        acceptMethod.invoke(stream, floatBuffer.copyOf(numRead), sampleRate)
                        
                        val currentRecognizer = recognizer ?: break
                        
                        while (isRecording) {
                            val isReady = isReadyMethod.invoke(currentRecognizer, stream) as? Boolean ?: break
                            if (!isReady) break
                            
                            decodeMethod.invoke(currentRecognizer, stream)
                            
                            val result = getResultMethod.invoke(currentRecognizer, stream)
                            val text = result?.javaClass?.getMethod("getText")?.invoke(result) as? String ?: ""
                            val isEndpoint = isEndpointMethod.invoke(currentRecognizer, stream) as? Boolean ?: false

                            if (text.isNotEmpty() || isEndpoint) {
                                RuntimeLogger.d(TAG, "[识别] text='$text', isEndpoint=$isEndpoint")
                            }

                            if (isEndpoint) {
                                if (text.isNotEmpty()) {
                                    lastRecognizedText = text
                                    hasUnsentPartialResult = false
                                    val durationSec = ((System.currentTimeMillis() - recordingStartTime) / 1000.0).toInt().coerceAtLeast(1)
                                    voiceCallback?.invoke(VoiceResult.FinalText(text, "", durationSec))
                                }
                                if (!isRecording) break
                                resetMethod.invoke(currentRecognizer, stream)
                            } else {
                                if (text.isNotEmpty()) {
                                    lastRecognizedText = text
                                    hasUnsentPartialResult = true
                                    voiceCallback?.invoke(VoiceResult.PartialText(text))
                                }
                            }
                        }
                    }
                }

                val exitReason = when {
                    !isRecording -> "isRecording=false"
                    !isActive -> "isActive=false"
                    recognizer == null -> "recognizer=null"
                    else -> "unknown"
                }
                RuntimeLogger.i(TAG, "[startListening] 录音循环结束, reason=$exitReason, duration=${System.currentTimeMillis() - recordingStartTime}ms")

                if (hasUnsentPartialResult && lastRecognizedText.isNotEmpty()) {
                    RuntimeLogger.i(TAG, "[startListening] 录音结束时发送最终结果: \"$lastRecognizedText\"")
                    hasUnsentPartialResult = false
                    val durationSec = ((System.currentTimeMillis() - recordingStartTime) / 1000.0).toInt().coerceAtLeast(1)
                    voiceCallback?.invoke(VoiceResult.FinalText(lastRecognizedText, "", durationSec))
                }

            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Listening error: ${e.message}")
                voiceCallback?.invoke(VoiceResult.Error("Listening failed: ${e.message}"))
                _state.value = VoiceEngineState.ERROR
            } finally {
                isRecording = false
                isPrepared = false
                
                try {
                    audioRecord?.stop()
                    audioRecord?.release()
                } catch (e: Exception) {
                    RuntimeLogger.w(TAG, "stop audioRecord failed: ${e.message}")
                }
                audioRecord = null
                
                try {
                    recognizerStream?.let { stream ->
                        stream.javaClass.getMethod("release").invoke(stream)
                    }
                } catch (e: Exception) {
                    RuntimeLogger.w(TAG, "release stream failed: ${e.message}")
                }
                recognizerStream = null
                
                if (_state.value != VoiceEngineState.ERROR) {
                    _state.value = VoiceEngineState.READY
                }
            }
        }
    }

    override fun stopListening() {
        isRecording = false
    }

    override fun speak(text: String) {
        RuntimeLogger.w(TAG, "SherpaVoiceEngine 仅支持 STT，不支持 TTS")
    }

    override fun stopSpeaking() {
    }

    override fun release() {
        stopListening()
        stopSpeaking()
        try {
            recognizer?.javaClass?.getMethod("close")?.invoke(recognizer)
        } catch (_: Exception) {}
        recognizer = null
        _state.value = VoiceEngineState.IDLE
    }

    override fun updateConfig(config: VoiceEngineConfig) {
        val langChanged = config.language != _config.language
        _config = config
        if (langChanged) {
            RuntimeLogger.i(TAG, "Language changed to ${config.language.code}, re-init needed")
        }
    }

    override fun isModelDownloaded(type: String): Boolean {
        if (type != "stt") return false
        val lang = _config.language
        val dir = File("/data/data/ai.agi.nativeapp/files/voice/stt/${lang.sttModelId}")
        return dir.exists() && dir.listFiles()?.isNotEmpty() == true
    }

    override suspend fun downloadModel(context: Context, type: String, onProgress: (Float) -> Unit) {
        if (type != "stt") return
        val lang = _config.language
        val modelId = lang.sttModelId

        val targetDir = File(context.filesDir, "voice/$type/$modelId")

        val urls = buildModelDownloadUrls(type, modelId)

        withContext(Dispatchers.IO) {
            try {
                onProgress(0f)
                targetDir.mkdirs()

                val tempFile = File(context.cacheDir, "$modelId.tar.bz2")
                val client = okhttp3.OkHttpClient.Builder()
                    .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(300, java.util.concurrent.TimeUnit.SECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .build()

                var downloadSuccess = false
                var lastError: Exception? = null

                for (url in urls) {
                    try {
                        RuntimeLogger.i(TAG, "Trying download from: $url")
                        val request = okhttp3.Request.Builder().url(url).build()
                        val response = client.newCall(request).execute()

                        if (!response.isSuccessful) {
                            RuntimeLogger.w(TAG, "URL $url returned ${response.code}")
                            response.close()
                            continue
                        }

                        val body = response.body ?: continue
                        val contentLength = body.contentLength()
                        val inputStream = body.byteStream()
                        val outputStream = tempFile.outputStream()
                        val buffer = ByteArray(8192)
                        var totalRead = 0L

                        while (true) {
                            val read = inputStream.read(buffer)
                            if (read == -1) break
                            outputStream.write(buffer, 0, read)
                            totalRead += read
                            if (contentLength > 0) {
                                onProgress(totalRead.toFloat() / contentLength * 0.85f)
                            }
                        }
                        outputStream.close()
                        inputStream.close()
                        response.close()

                        if (tempFile.length() < 1024) {
                            RuntimeLogger.w(TAG, "Downloaded file too small from $url, likely an error page")
                            tempFile.delete()
                            continue
                        }

                        if (!isValidBZip2File(tempFile)) {
                            RuntimeLogger.w(TAG, "Downloaded file from $url is not a valid BZip2 file")
                            tempFile.delete()
                            continue
                        }

                        downloadSuccess = true
                        RuntimeLogger.i(TAG, "Downloaded from $url, size=${tempFile.length()}")
                        break
                    } catch (e: Exception) {
                        RuntimeLogger.w(TAG, "Failed to download from $url: ${e.message}")
                        lastError = e
                        continue
                    }
                }

                if (!downloadSuccess) {
                    val errorMessage = when {
                        lastError?.message?.contains("Unable to resolve host") == true ||
                        lastError?.message?.contains("timeout") == true ||
                        lastError?.message?.contains("ECONNREFUSED") == true ||
                        lastError?.message?.contains("ENETUNREACH") == true ->
                            Exception("模型下载失败。当前网络可能无法访问模型服务器（GitHub/HuggingFace 在中国大陆可能受限）。请尝试切换网络环境或使用 VPN 后重试。")
                        else ->
                            Exception("模型下载失败：${lastError?.message ?: "未知错误"}\n如果问题持续，请检查网络连接或尝试切换网络环境。")
                    }
                    throw errorMessage
                }

                onProgress(0.88f)

                extractTarBz2(tempFile, targetDir)

                tempFile.delete()

                flattenSubdirectory(targetDir, modelId)

                onProgress(1f)
                RuntimeLogger.i(TAG, "Model $modelId downloaded and extracted")
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Model download failed: ${e.message}")
                throw e
            }
        }
    }

    private fun buildModelDownloadUrls(type: String, modelId: String): List<String> {
        val githubUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/${if (type == "stt") "asr-models" else "tts-models"}/$modelId.tar.bz2"
        
        return when (type) {
            "stt" -> listOf(
                githubUrl,
                "https://gh-proxy.com/$githubUrl",
                "https://ghgo.xyz/$githubUrl",
                "https://ghps.cc/$githubUrl",
                "https://hf-mirror.com/csukuangfj/$modelId/resolve/main/$modelId.tar.bz2",
                "https://huggingface.co/csukuangfj/$modelId/resolve/main/$modelId.tar.bz2",
                "https://modelscope.cn/api/v1/models/pengzhendong/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20/repo?Revision=master&FilePath=$modelId.tar.bz2"
            )
            "tts" -> listOf(
                githubUrl,
                "https://gh-proxy.com/$githubUrl",
                "https://ghgo.xyz/$githubUrl",
                "https://ghps.cc/$githubUrl",
                "https://hf-mirror.com/csukuangfj/$modelId/resolve/main/$modelId.tar.bz2",
                "https://huggingface.co/csukuangfj/$modelId/resolve/main/$modelId.tar.bz2",
                "https://modelscope.cn/api/v1/models/pengzhendong/sherpa-onnx-vits-zh-ll/repo?Revision=master&FilePath=$modelId.tar.bz2"
            )
            else -> listOf(githubUrl)
        }
    }

    private fun extractTarBz2(tarBz2File: File, targetDir: File) {
        val fis = FileInputStream(tarBz2File)
        val bis = BufferedInputStream(fis)
        val bzIn = BZip2CompressorInputStream(bis)
        val tarIn = TarArchiveInputStream(bzIn)

        var entry = tarIn.nextEntry as? org.apache.commons.compress.archivers.tar.TarArchiveEntry
        while (entry != null) {
            val outputFile = File(targetDir, entry.name)
            if (entry.isDirectory) {
                outputFile.mkdirs()
            } else {
                outputFile.parentFile?.mkdirs()
                val fos = FileOutputStream(outputFile)
                val buffer = ByteArray(8192)
                var len: Int
                while (tarIn.read(buffer).also { len = it } != -1) {
                    fos.write(buffer, 0, len)
                }
                fos.close()
            }
            entry = tarIn.nextEntry as? org.apache.commons.compress.archivers.tar.TarArchiveEntry
        }
        tarIn.close()
        bzIn.close()
        bis.close()
        fis.close()
    }

    private fun flattenSubdirectory(targetDir: File, modelId: String) {
        val subDir = File(targetDir, modelId)
        if (subDir.exists() && subDir.isDirectory) {
            RuntimeLogger.i(TAG, "Flattening subdirectory: $subDir")
            subDir.listFiles()?.forEach { file ->
                val dest = File(targetDir, file.name)
                if (!dest.exists()) {
                    file.renameTo(dest)
                } else if (dest.isDirectory && file.isDirectory) {
                    file.listFiles()?.forEach { innerFile ->
                        val innerDest = File(dest, innerFile.name)
                        if (!innerDest.exists()) innerFile.renameTo(innerDest)
                    }
                }
            }
            val remaining = subDir.listFiles()
            if (remaining == null || remaining.isEmpty()) {
                subDir.delete()
            }
        }
    }

    private fun isValidBZip2File(file: File): Boolean {
        return try {
            val fis = FileInputStream(file)
            val header = ByteArray(3)
            val read = fis.read(header)
            fis.close()
            read >= 3 && header[0] == 'B'.code.toByte() && header[1] == 'Z'.code.toByte() && header[2] == 'h'.code.toByte()
        } catch (e: Exception) {
            false
        }
    }
}
