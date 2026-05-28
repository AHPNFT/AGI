package ai.frankenai.nativeapp.voice

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class SystemVoiceEngine(
    initialConfig: VoiceEngineConfig = VoiceEngineConfig()
) : VoiceEngine {

    private val _state = MutableStateFlow(VoiceEngineState.IDLE)
    override val state: StateFlow<VoiceEngineState> = _state.asStateFlow()

    private var _config = initialConfig
    override val config: VoiceEngineConfig get() = _config

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var voiceCallback: ((VoiceResult) -> Unit)? = null
    private var appContext: Context? = null
    private var isRecordingAudio = false
    private var audioRecord: AudioRecord? = null
    private var busyRetryCount = 0
    private val maxBusyRetries = 3
    private val busyResetDelayMs = 1500L
    private var lastListenTimeMs = 0L
    private val minListenIntervalMs = 500L
    
    // Sherpa-ONNX for offline STT fallback
    private var sherpaRecognizer: Any? = null
    private var sherpaAvailable = false

    private val TAG = "SystemVoiceEngine"

    fun setVoiceCallback(callback: (VoiceResult) -> Unit) {
        voiceCallback = callback
    }

    override suspend fun initialize(context: Context) {
        _state.value = VoiceEngineState.LOADING
        appContext = context.applicationContext

        try {
            initTTS(context)
            initSTT(context)
            initSherpaSTT(context)
            _state.value = VoiceEngineState.READY
            RuntimeLogger.i(TAG, "System voice engine initialized, lang=${_config.language.code}, sherpaAvailable=$sherpaAvailable")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "System voice engine init failed", e)
            _state.value = VoiceEngineState.ERROR
        }
    }

    fun setSherpaRecognizer(recognizer: Any?) {
        sherpaRecognizer = recognizer
        sherpaAvailable = recognizer != null
        RuntimeLogger.i(TAG, "[Sherpa] 设置离线识别�? available=$sherpaAvailable")
    }

    private fun initSherpaSTT(context: Context) {
        try {
            Class.forName("com.k2fsa.sherpa.onnx.OfflineRecognizer")
            RuntimeLogger.i(TAG, "[Sherpa初始化] Sherpa-ONNX 库已找到")
            
            if (sherpaRecognizer != null) {
                sherpaAvailable = true
                RuntimeLogger.i(TAG, "[Sherpa初始化] 离线识别器已就绪")
            } else {
                RuntimeLogger.i(TAG, "[Sherpa初始化] 离线识别器未设置，将使用录音回退")
            }
        } catch (_: ClassNotFoundException) {
            sherpaAvailable = false
            RuntimeLogger.i(TAG, "[Sherpa初始化] Sherpa-ONNX 库未找到")
        }
    }

    private fun initTTS(context: Context) {
        textToSpeech = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val locale = getLocaleForLanguage(_config.language)
                val result = textToSpeech?.setLanguage(locale)
                ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED

                if (result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tryBestChineseVoice()
                }

                RuntimeLogger.i(TAG, "TTS ready=$ttsReady, lang=$locale, result=$result")
            } else {
                RuntimeLogger.w(TAG, "TTS init failed: $status")
            }
        }
    }

    private fun tryBestChineseVoice() {
        val tts = textToSpeech ?: return
        val voices = tts.voices
        if (voices != null) {
            val chineseVoices = voices.filter { v ->
                v.locale.language == "zh" && !v.isNetworkConnectionRequired
            }
            if (chineseVoices.isNotEmpty()) {
                val preferred = chineseVoices.firstOrNull { v ->
                    v.locale.country == "CN" && v.quality >= Voice.QUALITY_NORMAL
                } ?: chineseVoices.first()
                tts.voice = preferred
                ttsReady = true
                RuntimeLogger.i(TAG, "TTS: using Chinese voice: ${preferred.name}")
            } else {
                tts.setLanguage(Locale.SIMPLIFIED_CHINESE)
                ttsReady = true
                RuntimeLogger.w(TAG, "TTS: no offline Chinese voice found, using default")
            }
        } else {
            tts.setLanguage(Locale.SIMPLIFIED_CHINESE)
            ttsReady = true
        }
    }

    private fun initSTT(context: Context) {
        RuntimeLogger.i(TAG, "[STT初始化] 开始初始化语音识别")
        
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                RuntimeLogger.w(TAG, "[STT初始化] RECORD_AUDIO 权限未授�?)
                return
            }
        }

        val isAvailable = try {
            val available = SpeechRecognizer.isRecognitionAvailable(context)
            RuntimeLogger.i(TAG, "[STT初始化] SpeechRecognizer.isRecognitionAvailable=$available")
            available
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[STT初始化] isRecognitionAvailable 异常: ${e.message}")
            false
        }

        if (!isAvailable) {
            RuntimeLogger.w(TAG, "[STT初始化] SpeechRecognizer 不可用，将使用录音回退方案")
            return
        }

        // SpeechRecognizer 必须在主线程创建
        val latch = java.util.concurrent.CountDownLatch(1)
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try {
                resetSpeechRecognizer()
                RuntimeLogger.i(TAG, "[STT初始化] SpeechRecognizer 创建完成")
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[STT初始化] 主线程创�?SpeechRecognizer 失败: ${e.message}")
            } finally {
                latch.countDown()
            }
        }
        try {
            latch.await(3, java.util.concurrent.TimeUnit.SECONDS)
        } catch (_: InterruptedException) {}
    }

    private fun getLocaleForLanguage(lang: VoiceLanguage): Locale {
        return when (lang) {
            VoiceLanguage.CHINESE -> Locale.SIMPLIFIED_CHINESE
            VoiceLanguage.JAPANESE -> Locale.JAPANESE
            VoiceLanguage.KOREAN -> Locale.KOREAN
            VoiceLanguage.FRENCH -> Locale.FRENCH
            VoiceLanguage.GERMAN -> Locale.GERMAN
            VoiceLanguage.ITALIAN -> Locale.ITALIAN
            else -> Locale(lang.code)
        }
    }

    override suspend fun startListening() {
        val now = System.currentTimeMillis()
        if (now - lastListenTimeMs < minListenIntervalMs) {
            RuntimeLogger.w(TAG, "[语音按钮] 点击过于频繁，忽略此次操�?)
            return
        }
        lastListenTimeMs = now
        busyRetryCount = 0

        RuntimeLogger.i(TAG, "[语音按钮] 准备启动语音识别，speechRecognizer=${speechRecognizer != null}")
        
        if (speechRecognizer != null) {
            startSpeechRecognizer()
        } else {
            RuntimeLogger.w(TAG, "[语音按钮] SpeechRecognizer 未初始化，使用录音回退方案")
            startAudioRecordingFallback()
        }
    }

    private fun startSpeechRecognizer() {
        try {
            RuntimeLogger.i(TAG, "[语音识别] 开始启�?SpeechRecognizer")
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            val locale = getLocaleForLanguage(_config.language)
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
            intent.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            speechRecognizer?.startListening(intent)
            RuntimeLogger.i(TAG, "[语音识别] startListening 调用成功，等�?onReadyForSpeech")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[语音识别] startListening 异常: ${e.message}")
            startAudioRecordingFallback()
        }
    }

    private fun startAudioRecordingFallback() {
        RuntimeLogger.i(TAG, "[录音回退] 开始启动录音回退方案, sherpaAvailable=$sherpaAvailable")
        _state.value = VoiceEngineState.LISTENING
        val context = appContext ?: run {
            voiceCallback?.invoke(VoiceResult.Error("Voice engine not initialized"))
            _state.value = VoiceEngineState.READY
            return
        }

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                RuntimeLogger.e(TAG, "[录音回退] 麦克风权限未授予")
                voiceCallback?.invoke(VoiceResult.Error("Microphone permission required"))
                _state.value = VoiceEngineState.READY
                return
            }
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val sampleRate = 16000
                val channelConfig = AudioFormat.CHANNEL_IN_MONO
                val audioFormat = AudioFormat.ENCODING_PCM_16BIT
                val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)

                RuntimeLogger.i(TAG, "[录音回退] bufferSize=$bufferSize, sampleRate=$sampleRate")

                if (bufferSize == AudioRecord.ERROR || bufferSize == AudioRecord.ERROR_BAD_VALUE) {
                    RuntimeLogger.e(TAG, "[录音回退] getMinBufferSize 返回错误�?)
                    withContext(Dispatchers.Main) {
                        voiceCallback?.invoke(VoiceResult.Error("Audio recording not supported"))
                        _state.value = VoiceEngineState.READY
                    }
                    return@launch
                }

                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate, channelConfig, audioFormat, bufferSize * 2
                )

                if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                    RuntimeLogger.e(TAG, "[录音回退] AudioRecord 初始化失�? state=${audioRecord?.state}")
                    withContext(Dispatchers.Main) {
                        voiceCallback?.invoke(VoiceResult.Error("Failed to initialize audio recorder"))
                        _state.value = VoiceEngineState.READY
                    }
                    return@launch
                }

                isRecordingAudio = true

                RuntimeLogger.i(TAG, "[录音回退] 开始录�?)
                audioRecord?.startRecording()

                val data = mutableListOf<Short>()
                val buffer = ShortArray(bufferSize)
                val maxDurationMs = 10000L
                val startTime = System.currentTimeMillis()
                var totalRead = 0

                while (isRecordingAudio && (System.currentTimeMillis() - startTime) < maxDurationMs) {
                    val read = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                    if (read > 0) {
                        totalRead += read
                        for (i in 0 until read) {
                            data.add(buffer[i])
                        }
                    } else if (read < 0) {
                        RuntimeLogger.e(TAG, "[录音回退] read 返回错误: $read")
                        break
                    }
                    Thread.sleep(50)
                }

                val elapsed = System.currentTimeMillis() - startTime
                RuntimeLogger.i(TAG, "[录音回退] 录音结束，耗时=${elapsed}ms, totalRead=$totalRead, data.size=${data.size}")

                try {
                    audioRecord?.stop()
                } catch (_: Exception) {}
                audioRecord?.release()
                audioRecord = null
                isRecordingAudio = false

                if (data.isNotEmpty()) {
                    val audioDurationSec = ((System.currentTimeMillis() - startTime) / 1000.0).toInt().coerceAtLeast(1)
                    
                    if (sherpaAvailable && sherpaRecognizer != null) {
                        RuntimeLogger.i(TAG, "[录音回退] 使用 Sherpa-ONNX 进行离线识别")
                        val recognizedText = recognizeWithSherpa(data, sampleRate)
                        withContext(Dispatchers.Main) {
                            if (recognizedText.isNotEmpty()) {
                                RuntimeLogger.i(TAG, "[录音回退] 识别成功: \"$recognizedText\"")
                                voiceCallback?.invoke(VoiceResult.FinalText(recognizedText, "", audioDurationSec))
                            } else {
                                RuntimeLogger.w(TAG, "[录音回退] 识别结果为空")
                                voiceCallback?.invoke(VoiceResult.Error("未识别到有效语音"))
                            }
                            _state.value = VoiceEngineState.READY
                        }
                    } else {
                        RuntimeLogger.w(TAG, "[录音回退] Sherpa-ONNX 不可用，语音识别模型未下�?)
                        withContext(Dispatchers.Main) {
                            voiceCallback?.invoke(VoiceResult.Error("语音识别模型未下载，请先在设置中下载语音识别模型"))
                            _state.value = VoiceEngineState.READY
                        }
                    }
                } else {
                    RuntimeLogger.e(TAG, "[录音回退] 没有录制到任何音频数�?)
                    withContext(Dispatchers.Main) {
                        voiceCallback?.invoke(VoiceResult.Error("No audio recorded"))
                        _state.value = VoiceEngineState.READY
                    }
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[录音回退] 异常: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    voiceCallback?.invoke(VoiceResult.Error("Audio recording failed: ${e.message}"))
                    _state.value = VoiceEngineState.READY
                }
            }
        }
    }

    private fun recognizeWithSherpa(data: List<Short>, sampleRate: Int): String {
        return try {
            val recognizer = sherpaRecognizer ?: return ""
            
            val stream = recognizer.javaClass.getMethod("createStream", String::class.java).invoke(recognizer, "")
            
            val floatArray = data.map { it / 32768f }.toFloatArray()
            stream.javaClass.getMethod("acceptWaveform", FloatArray::class.java, Int::class.javaPrimitiveType)
                .invoke(stream, floatArray, sampleRate)
            
            val isReadyMethod = recognizer.javaClass.getMethod("isReady", stream.javaClass)
            while (isReadyMethod.invoke(recognizer, stream) as? Boolean == true) {
                recognizer.javaClass.getMethod("decode", stream.javaClass).invoke(recognizer, stream)
            }
            
            val text = recognizer.javaClass.getMethod("getText", stream.javaClass).invoke(recognizer, stream) as? String ?: ""
            
            text
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[Sherpa识别] 异常: ${e.message}", e)
            ""
        }
    }

    override fun stopListening() {
        if (isRecordingAudio) {
            isRecordingAudio = false
        }
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {}
        if (_state.value == VoiceEngineState.LISTENING) {
            _state.value = VoiceEngineState.READY
        }
    }

    private fun resetSpeechRecognizer() {
        val ctx = appContext ?: return
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {}
        speechRecognizer?.destroy()
        speechRecognizer = null
        busyRetryCount = 0

        val isAvailable = try {
            SpeechRecognizer.isRecognitionAvailable(ctx)
        } catch (_: Exception) {
            false
        }

        if (!isAvailable) {
            RuntimeLogger.w(TAG, "SpeechRecognizer not available after reset")
            return
        }

        try {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(ctx)
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    RuntimeLogger.i(TAG, "[语音识别] 准备就绪，可以开始说�?)
                    _state.value = VoiceEngineState.LISTENING
                }
                override fun onBeginningOfSpeech() {
                    RuntimeLogger.i(TAG, "[语音识别] 检测到用户开始说�?)
                }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    RuntimeLogger.i(TAG, "[语音识别] 用户说话结束")
                    if (_state.value == VoiceEngineState.LISTENING) {
                        _state.value = VoiceEngineState.READY
                    }
                }
                override fun onError(error: Int) {
                    _state.value = VoiceEngineState.READY
                    if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        busyRetryCount++
                        if (busyRetryCount <= maxBusyRetries) {
                            RuntimeLogger.w(TAG, "[语音识别] 重置后仍繁忙，再次重�?($busyRetryCount/$maxBusyRetries)")
                            resetSpeechRecognizer()
                            CoroutineScope(Dispatchers.Main).launch {
                                kotlinx.coroutines.delay(busyResetDelayMs)
                                if (speechRecognizer != null) {
                                    startSpeechRecognizer()
                                }
                            }
                            return
                        } else {
                            RuntimeLogger.e(TAG, "[语音识别] 重置后仍繁忙，已达最大重试次�?($maxBusyRetries)")
                            busyRetryCount = 0
                            voiceCallback?.invoke(VoiceResult.Error("识别器繁忙，请稍后重�?))
                            return
                        }
                    }
                    busyRetryCount = 0
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "未检测到语音"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "语音输入超时"
                        SpeechRecognizer.ERROR_CLIENT -> "语音客户端错�?
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "需要麦克风权限"
                        SpeechRecognizer.ERROR_NETWORK -> "网络错误"
                        SpeechRecognizer.ERROR_AUDIO -> "音频错误"
                        SpeechRecognizer.ERROR_SERVER -> "服务器错�?
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "识别器繁忙，请重�?
                        else -> "语音错误: 错误�?$error"
                    }
                    RuntimeLogger.e(TAG, "[语音识别] 错误: 错误�?$error, 消息=$msg")
                    voiceCallback?.invoke(VoiceResult.Error(msg))
                }
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull() ?: ""
                    RuntimeLogger.i(TAG, "[语音识别] 最终结�? \"$text\"")
                    if (text.isNotEmpty()) {
                        voiceCallback?.invoke(VoiceResult.FinalText(text))
                    } else {
                        voiceCallback?.invoke(VoiceResult.Error("未识别到有效语音"))
                    }
                    _state.value = VoiceEngineState.READY
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull() ?: ""
                    if (text.isNotEmpty()) {
                        RuntimeLogger.d(TAG, "[语音识别] 部分结果: \"$text\"")
                        voiceCallback?.invoke(VoiceResult.PartialText(text))
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            RuntimeLogger.i(TAG, "SpeechRecognizer reinitialized after reset")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to reinitialize SpeechRecognizer: ${e.message}")
            speechRecognizer = null
        }
    }

    override fun speak(text: String) {
        if (textToSpeech == null) {
            RuntimeLogger.w(TAG, "TTS not initialized")
            return
        }

        if (!ttsReady) {
            val locale = getLocaleForLanguage(_config.language)
            val result = textToSpeech?.setLanguage(locale)
            if (result == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.setLanguage(Locale.SIMPLIFIED_CHINESE)
            }
            ttsReady = true
        }

        _state.value = VoiceEngineState.SPEAKING
        textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "agi_tts_${System.currentTimeMillis()}")
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                _state.value = VoiceEngineState.READY
            }
            override fun onError(utteranceId: String?) {
                _state.value = VoiceEngineState.READY
            }
        })
    }

    override fun stopSpeaking() {
        textToSpeech?.stop()
        if (_state.value == VoiceEngineState.SPEAKING) {
            _state.value = VoiceEngineState.READY
        }
    }

    override fun release() {
        stopListening()
        stopSpeaking()
        isRecordingAudio = false
        speechRecognizer?.destroy()
        textToSpeech?.shutdown()
        speechRecognizer = null
        textToSpeech = null
        audioRecord = null
        _state.value = VoiceEngineState.IDLE
    }

    override fun updateConfig(config: VoiceEngineConfig) {
        val langChanged = config.language != _config.language
        _config = config
        if (langChanged && textToSpeech != null) {
            val locale = getLocaleForLanguage(config.language)
            val result = textToSpeech?.setLanguage(locale)
            if (result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tryBestChineseVoice()
            }
        }
    }

    override fun isModelDownloaded(context: Context, type: String): Boolean = true

    override suspend fun downloadModel(context: Context, type: String, onProgress: (Float) -> Unit) {
        onProgress(1f)
    }
}
