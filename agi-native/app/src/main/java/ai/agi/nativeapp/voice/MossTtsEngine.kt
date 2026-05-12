package ai.agi.nativeapp.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.FloatBuffer
import java.nio.LongBuffer

class MossTtsEngine(
    initialConfig: VoiceEngineConfig = VoiceEngineConfig()
) : VoiceEngine {

    private val _state = MutableStateFlow(VoiceEngineState.IDLE)
    override val state: StateFlow<VoiceEngineState> = _state.asStateFlow()

    private var _config = initialConfig
    override val config: VoiceEngineConfig get() = _config

    private var ortEnv: OrtEnvironment? = null
    private var ttsPrefillSession: OrtSession? = null
    private var ttsDecodeSession: OrtSession? = null
    private var localDecoderSession: OrtSession? = null
    private var audioEncoderSession: OrtSession? = null
    private var audioDecoderSession: OrtSession? = null
    private var mediaPlayer: MediaPlayer? = null
    private var audioTrack: AudioTrack? = null
    private var isInitialized = false
    private var voiceCallback: ((VoiceResult) -> Unit)? = null
    private var appContext: Context? = null

    private val TAG = "MossTtsEngine"

    private val MODEL_FILES = listOf(
        "moss_tts_prefill.onnx",
        "moss_tts_decode_step.onnx",
        "moss_tts_local_decoder.onnx",
        "moss_tts_local_cached_step.onnx",
        "moss_tts_local_fixed_sampled_frame.onnx",
        "moss_tts_global_shared.data",
        "moss_tts_local_shared.data",
        "tokenizer.model",
        "moss_audio_tokenizer_encode.onnx",
        "moss_audio_tokenizer_encode.data",
        "moss_audio_tokenizer_decode_full.onnx",
        "moss_audio_tokenizer_decode_step.onnx",
        "moss_audio_tokenizer_decode_shared.data"
    )

    override suspend fun initialize(context: Context) {
        withContext(Dispatchers.IO) {
            try {
                _state.value = VoiceEngineState.LOADING
                Log.i(TAG, "Initializing MOSS-TTS-Nano engine...")
                appContext = context.applicationContext

                val modelDir = MossTtsModelDownloader.getModelDir(context)
                if (!modelDir.exists() || !areAllModelsPresent(modelDir)) {
                    Log.w(TAG, "Models not fully downloaded, checked: ${modelDir.absolutePath}")
                    _state.value = VoiceEngineState.ERROR
                    return@withContext
                }

                ortEnv = OrtEnvironment.getEnvironment()

                val sessionOptions = OrtSession.SessionOptions().apply {
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    setInterOpNumThreads(2)
                    setIntraOpNumThreads(4)
                }

                Log.i(TAG, "Loading TTS prefill model...")
                ttsPrefillSession = ortEnv?.createSession(
                    File(modelDir, "moss_tts_prefill.onnx").absolutePath,
                    sessionOptions
                )

                Log.i(TAG, "Loading TTS decode model...")
                ttsDecodeSession = ortEnv?.createSession(
                    File(modelDir, "moss_tts_decode_step.onnx").absolutePath,
                    sessionOptions
                )

                Log.i(TAG, "Loading local decoder model...")
                localDecoderSession = ortEnv?.createSession(
                    File(modelDir, "moss_tts_local_decoder.onnx").absolutePath,
                    sessionOptions
                )

                Log.i(TAG, "Loading audio encoder model...")
                audioEncoderSession = ortEnv?.createSession(
                    File(modelDir, "moss_audio_tokenizer_encode.onnx").absolutePath,
                    sessionOptions
                )

                Log.i(TAG, "Loading audio decoder model...")
                audioDecoderSession = ortEnv?.createSession(
                    File(modelDir, "moss_audio_tokenizer_decode_full.onnx").absolutePath,
                    sessionOptions
                )

                isInitialized = true
                _state.value = VoiceEngineState.READY
                Log.i(TAG, "MOSS-TTS-Nano engine initialized successfully")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize MOSS-TTS-Nano: ${e.message}", e)
                _state.value = VoiceEngineState.ERROR
            }
        }
    }

    private fun areAllModelsPresent(modelDir: File): Boolean {
        return MODEL_FILES.all { File(modelDir, it).exists() }
    }

    override suspend fun startListening() {
        Log.w(TAG, "startListening not supported for TTS-only engine")
    }

    override fun stopListening() {
    }

    override fun speak(text: String) {
        if (!isInitialized) {
            Log.w(TAG, "Engine not initialized")
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                _state.value = VoiceEngineState.SPEAKING
                Log.i(TAG, "Speaking: $text")

                val audioData = generateSpeech(text)
                if (audioData != null) {
                    playAudio(audioData)
                } else {
                    Log.e(TAG, "Failed to generate speech")
                    _state.value = VoiceEngineState.READY
                }
            } catch (e: Exception) {
                Log.e(TAG, "Speak error: ${e.message}", e)
                _state.value = VoiceEngineState.READY
            }
        }
    }

    private fun generateSpeech(text: String): FloatArray? {
        try {
            val tokens = tokenizeText(text)
            if (tokens.isEmpty()) {
                Log.w(TAG, "Tokenization produced empty result")
                return null
            }

            val inputIds = LongArray(tokens.size) { tokens[it].toLong() }
            val inputShape = longArrayOf(1, inputIds.size.toLong())

            ortEnv?.let { env ->
                val inputTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), inputShape)

                val prefillInputs = mapOf("input_ids" to inputTensor)
                val prefillResult = ttsPrefillSession?.run(prefillInputs)

                val kvCache = prefillResult?.get(0)?.value as? Array<*>
                val initialCodes = prefillResult?.get(1)?.value as? LongArray

                inputTensor.close()
                prefillResult?.close()

                if (kvCache == null || initialCodes == null) {
                    Log.w(TAG, "Prefill returned null")
                    return null
                }

                val maxSteps = 1000
                val allCodes = mutableListOf<Long>()
                var currentCodes = initialCodes ?: return null

                for (step in 0 until maxSteps) {
                    val codeShape = longArrayOf(1, currentCodes.size.toLong())
                    val codeTensor = OnnxTensor.createTensor(
                        ortEnv!!,
                        LongBuffer.wrap(currentCodes),
                        codeShape
                    )

                    val decodeInputs = buildMap {
                        put("input_codes", codeTensor)
                        kvCache.forEachIndexed { index, cache ->
                            if (cache != null) {
                                val cacheTensor = OnnxTensor.createTensor(
                                    ortEnv!!,
                                    cache as Array<*>
                                )
                                put("past_key_values_$index", cacheTensor)
                            }
                        }
                    }

                    val decodeResult = ttsDecodeSession?.run(decodeInputs)
                    val nextCodes = decodeResult?.get(0)?.value as? LongArray

                    codeTensor.close()
                    decodeInputs.values.forEach { it.close() }
                    decodeResult?.close()

                    if (nextCodes == null || nextCodes.isEmpty()) {
                        break
                    }

                    allCodes.addAll(nextCodes.toList())
                    currentCodes = nextCodes

                    if (nextCodes.all { it == 0L }) {
                        break
                    }
                }

                if (allCodes.isEmpty()) {
                    Log.w(TAG, "No audio codes generated")
                    return null
                }

                val codesArray = LongArray(allCodes.size) { allCodes[it] }
                val codesShape = longArrayOf(1, codesArray.size.toLong())
                val codesTensor = OnnxTensor.createTensor(
                    ortEnv!!,
                    LongBuffer.wrap(codesArray),
                    codesShape
                )

                val decoderInputs = mapOf("audio_codes" to codesTensor)
                val decoderResult = audioDecoderSession?.run(decoderInputs)
                val audioSamples = decoderResult?.get(0)?.value as? FloatArray

                codesTensor.close()
                decoderResult?.close()

                return audioSamples
            }

            return null
        } catch (e: Exception) {
            Log.e(TAG, "generateSpeech error: ${e.message}", e)
            return null
        }
    }

    private fun tokenizeText(text: String): IntArray {
        val charCodes = text.map { it.code }
        return charCodes.toIntArray()
    }

    private fun playAudio(samples: FloatArray) {
        try {
            val sampleRate = 48000
            val wavFile = File.createTempFile("moss_tts_", ".wav")
            writeWavFile(wavFile, samples, sampleRate)

            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(wavFile.absolutePath)
                setOnCompletionListener {
                    _state.value = VoiceEngineState.READY
                    wavFile.delete()
                }
                setOnErrorListener { _, _, _ ->
                    _state.value = VoiceEngineState.READY
                    wavFile.delete()
                    true
                }
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "playAudio error: ${e.message}", e)
            _state.value = VoiceEngineState.READY
        }
    }

    private fun writeWavFile(file: File, samples: FloatArray, sampleRate: Int) {
        val numSamples = samples.size
        val byteRate = sampleRate * 2
        val blockAlign = 2
        val bitsPerSample = 16

        file.outputStream().use { fos ->
            val header = ByteArray(44)
            header[0] = 'R'.code.toByte()
            header[1] = 'I'.code.toByte()
            header[2] = 'F'.code.toByte()
            header[3] = 'F'.code.toByte()

            val totalDataLen = numSamples * 2 + 36
            header[4] = (totalDataLen shr 0).toByte()
            header[5] = (totalDataLen shr 8).toByte()
            header[6] = (totalDataLen shr 16).toByte()
            header[7] = (totalDataLen shr 24).toByte()

            header[8] = 'W'.code.toByte()
            header[9] = 'A'.code.toByte()
            header[10] = 'V'.code.toByte()
            header[11] = 'E'.code.toByte()

            header[12] = 'f'.code.toByte()
            header[13] = 'm'.code.toByte()
            header[14] = 't'.code.toByte()
            header[15] = ' '.code.toByte()
            header[16] = 16
            header[17] = 0
            header[18] = 0
            header[19] = 0
            header[20] = 1
            header[21] = 0
            header[22] = 1
            header[23] = 0
            header[24] = (sampleRate shr 0).toByte()
            header[25] = (sampleRate shr 8).toByte()
            header[26] = (sampleRate shr 16).toByte()
            header[27] = (sampleRate shr 24).toByte()
            header[28] = (byteRate shr 0).toByte()
            header[29] = (byteRate shr 8).toByte()
            header[30] = (byteRate shr 16).toByte()
            header[31] = (byteRate shr 24).toByte()
            header[32] = blockAlign.toByte()
            header[33] = 0
            header[34] = bitsPerSample.toByte()
            header[35] = 0

            header[36] = 'd'.code.toByte()
            header[37] = 'a'.code.toByte()
            header[38] = 't'.code.toByte()
            header[39] = 'a'.code.toByte()

            val dataLen = numSamples * 2
            header[40] = (dataLen shr 0).toByte()
            header[41] = (dataLen shr 8).toByte()
            header[42] = (dataLen shr 16).toByte()
            header[43] = (dataLen shr 24).toByte()

            fos.write(header)

            val buffer = ShortArray(numSamples)
            for (i in samples.indices) {
                buffer[i] = (samples[i] * Short.MAX_VALUE).toInt().toShort()
            }
            val byteBuffer = ByteArray(buffer.size * 2)
            for (i in buffer.indices) {
                byteBuffer[i * 2] = (buffer[i].toInt() and 0xFF).toByte()
                byteBuffer[i * 2 + 1] = (buffer[i].toInt() shr 8).toByte()
            }
            fos.write(byteBuffer)
        }
    }

    override fun stopSpeaking() {
        mediaPlayer?.stop()
        mediaPlayer?.release()
        mediaPlayer = null
        if (_state.value == VoiceEngineState.SPEAKING) {
            _state.value = VoiceEngineState.READY
        }
    }

    override fun release() {
        stopSpeaking()
        try {
            ttsPrefillSession?.close()
            ttsDecodeSession?.close()
            localDecoderSession?.close()
            audioEncoderSession?.close()
            audioDecoderSession?.close()
        } catch (_: Exception) {}
        ttsPrefillSession = null
        ttsDecodeSession = null
        localDecoderSession = null
        audioEncoderSession = null
        audioDecoderSession = null
        ortEnv = null
        isInitialized = false
        _state.value = VoiceEngineState.IDLE
    }

    override fun updateConfig(config: VoiceEngineConfig) {
        _config = config
    }

    override fun isModelDownloaded(type: String): Boolean {
        val ctx = appContext ?: return false
        return MossTtsModelDownloader.isModelDownloaded(ctx)
    }

    override suspend fun downloadModel(context: Context, type: String, onProgress: (Float) -> Unit) {
        MossTtsModelDownloader.downloadModels(context, onProgress)
    }

    fun setVoiceCallback(callback: ((VoiceResult) -> Unit)?) {
        voiceCallback = callback
    }
}
