package ai.frankenai.nativeapp.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import ai.frankenai.nativeapp.util.RuntimeLogger
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.TenVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class WakeWordDetector(
    private val context: Context
) {
    private val TAG = "WakeWordDetector"

    private var vad: Vad? = null
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var isDetecting = false

    @Volatile
    private var isInitialized = false

    private var wakeWord: String = ""
    private var onWakeWordDetected: ((String) -> Unit)? = null

    private val sampleRate = 16000

    private var debugLogCounter = 0

    fun setWakeWord(word: String) {
        wakeWord = word
    }

    fun setOnWakeWordDetected(callback: (String) -> Unit) {
        onWakeWordDetected = callback
    }

    fun isRunning(): Boolean = isDetecting

    suspend fun initialize(): Boolean {
        if (isInitialized) {
            RuntimeLogger.i(TAG, "WakeWordDetector already initialized")
            return true
        }

        return try {
            val vadReady = initVad()
            if (!vadReady) {
                RuntimeLogger.e(TAG, "VAD initialization failed")
                return false
            }

            isInitialized = true
            RuntimeLogger.i(TAG, "WakeWordDetector initialized successfully (VAD+STT mode)")
            true
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "WakeWordDetector init failed: ${e.message}", e)
            false
        }
    }

    private fun initVad(): Boolean {
        return try {
            val sileroModelFile = ensureVadModel()
            if (sileroModelFile == null) {
                RuntimeLogger.e(TAG, "VAD model not available")
                return false
            }

            RuntimeLogger.i(TAG, "[VAD初始化] 模型文件: ${sileroModelFile.absolutePath}, 大小=${sileroModelFile.length()}")

            val sileroConfig = SileroVadModelConfig(
                model = sileroModelFile.absolutePath,
                threshold = 0.6f,
                minSilenceDuration = 0.8f,
                minSpeechDuration = 0.5f,
                windowSize = 512,
                maxSpeechDuration = 8.0f
            )

            val vadConfig = VadModelConfig(
                sileroVadModelConfig = sileroConfig,
                tenVadModelConfig = TenVadModelConfig(),
                sampleRate = 16000,
                numThreads = 1,
                provider = "cpu",
                debug = false
            )

            vad = Vad(assetManager = null, config = vadConfig)

            RuntimeLogger.i(TAG, "[VAD初始化] 成功 (直接API, threshold=0.6, minSilence=0.8, minSpeech=0.5)")
            true
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[VAD初始化] 失败: ${e.message}", e)
            false
        }
    }

    private fun ensureVadModel(): File? {
        val localFile = File(context.filesDir, "voice/vad/silero_vad.onnx")
        if (localFile.exists() && localFile.length() > 0) {
            return localFile
        }

        return try {
            val vadDir = File(context.filesDir, "voice/vad")
            if (!vadDir.exists()) vadDir.mkdirs()

            context.assets.open("silero_vad.onnx").use { input ->
                FileOutputStream(localFile).use { output ->
                    input.copyTo(output)
                }
            }
            RuntimeLogger.i(TAG, "VAD model copied from assets to ${localFile.absolutePath}")
            localFile
        } catch (e: Exception) {
            RuntimeLogger.w(TAG, "VAD model not in assets: ${e.message}")
            null
        }
    }

    suspend fun startDetection(): Boolean {
        if (!isInitialized) {
            val initResult = initialize()
            if (!initResult) return false
        }

        if (isDetecting) {
            RuntimeLogger.w(TAG, "Already detecting, skipping")
            return true
        }

        return try {
            val bufferSize = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )

            if (bufferSize <= 0) {
                RuntimeLogger.e(TAG, "Invalid buffer size: $bufferSize")
                return false
            }

            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize * 2
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                RuntimeLogger.e(TAG, "AudioRecord not initialized, state=${audioRecord?.state}")
                audioRecord?.release()
                audioRecord = null
                return false
            }

            audioRecord?.startRecording()
            val recordingState = audioRecord?.recordingState
            RuntimeLogger.i(TAG, "[VAD+STT] AudioRecord started, recordingState=$recordingState")

            isDetecting = true
            debugLogCounter = 0

            vad?.reset()

            RuntimeLogger.i(TAG, "[VAD+STT] 检测已启动")
            true
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to start detection: ${e.message}", e)
            false
        }
    }

    suspend fun detectLoop() {
        withContext(Dispatchers.IO) {
            val interval = 0.05
            val bufferSize = (interval * sampleRate).toInt()
            val buffer = ShortArray(bufferSize)

            RuntimeLogger.i(TAG, "[VAD+STT] 检测循环开�? bufferSize=$bufferSize")

            val segmentBuffer = mutableListOf<Float>()
            var lastSegmentEnd = 0L
            val mergeGapMs = 500L

            try {
                while (isDetecting && isActive) {
                    val numRead = audioRecord?.read(buffer, 0, buffer.size) ?: 0
                    if (numRead <= 0) {
                        if (debugLogCounter % 100 == 0) {
                            RuntimeLogger.w(TAG, "[VAD+STT] audioRecord.read返回$numRead")
                        }
                        debugLogCounter++
                        continue
                    }

                    val samples = FloatArray(numRead) { buffer[it] / 32768.0f }

                    vad?.acceptWaveform(samples)

                    debugLogCounter++
                    if (debugLogCounter % 200 == 0) {
                        val maxAmp = samples.maxOfOrNull { kotlin.math.abs(it) } ?: 0f
                        val isSpeech = vad?.isSpeechDetected() ?: false
                        RuntimeLogger.i(TAG, "[VAD+STT] 心跳: frame=$debugLogCounter, maxAmp=${"%.4f".format(maxAmp)}, isSpeech=$isSpeech")
                    }

                    while (vad?.empty() == false) {
                        val segment = vad?.front()
                        if (segment != null && segment.samples.isNotEmpty()) {
                            val durationMs = segment.samples.size * 1000 / sampleRate
                            val segmentStart = segment.start
                            RuntimeLogger.i(TAG, "[VAD+STT] 检测到语音�? 时长=${durationMs}ms, samples=${segment.samples.size}, start=${segmentStart}")

                            if (durationMs >= 300) {
                                val gapSamples = if (lastSegmentEnd > 0) segmentStart.toLong() - lastSegmentEnd else Long.MAX_VALUE
                                val gapFromLast = gapSamples * 1000 / sampleRate

                                if (gapFromLast < mergeGapMs && segmentBuffer.isNotEmpty()) {
                                    segmentBuffer.addAll(segment.samples.toList())
                                    RuntimeLogger.i(TAG, "[VAD+STT] 合并语音�? 缓冲区总时�?${segmentBuffer.size * 1000 / sampleRate}ms")
                                } else {
                                    if (segmentBuffer.size >= 300 * sampleRate / 1000) {
                                        processSegmentBuffer(segmentBuffer.toFloatArray(), lastSegmentEnd)
                                    }
                                    segmentBuffer.clear()
                                    segmentBuffer.addAll(segment.samples.toList())
                                }
                                lastSegmentEnd = segmentStart.toLong() + segment.samples.size
                            } else {
                                RuntimeLogger.i(TAG, "[VAD+STT] 语音段太�?${durationMs}ms<300ms), 忽略")
                            }
                        } else {
                            RuntimeLogger.w(TAG, "[VAD+STT] vadFront返回null或空数组")
                        }
                        vad?.pop()
                    }

                    if (segmentBuffer.isNotEmpty() && !vad!!.isSpeechDetected()) {
                        val bufferedMs = segmentBuffer.size * 1000 / sampleRate
                        if (bufferedMs >= 300) {
                            processSegmentBuffer(segmentBuffer.toFloatArray(), lastSegmentEnd)
                        }
                        segmentBuffer.clear()
                    }
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[VAD+STT] 检测循环异�? ${e.message}", e)
            }

            if (segmentBuffer.isNotEmpty()) {
                val bufferedMs = segmentBuffer.size * 1000 / sampleRate
                if (bufferedMs >= 300) {
                    processSegmentBuffer(segmentBuffer.toFloatArray(), lastSegmentEnd)
                }
                segmentBuffer.clear()
            }

            RuntimeLogger.i(TAG, "[VAD+STT] 检测循环结�? isDetecting=$isDetecting")
        }
    }

    private fun processSegmentBuffer(samples: FloatArray, segmentEnd: Long) {
        val durationMs = samples.size * 1000 / sampleRate
        RuntimeLogger.i(TAG, "[VAD+STT] 处理合并语音�? 时长=${durationMs}ms")

        val text = VoiceEngineManager.quickRecognize(samples)
        RuntimeLogger.i(TAG, "[VAD+STT] 识别结果: '$text', 唤醒�?'$wakeWord'")

        if (text != null && text != "null" && text.isNotBlank()) {
            val matchResult = try {
                matchesWakeWord(text)
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[VAD+STT] matchesWakeWord异常: ${e.message}", e)
                MatchResult(false, 0f, "error")
            }
            if (matchResult.matched) {
                RuntimeLogger.i(TAG, "[VAD+STT] 唤醒词匹配成�? 方式=${matchResult.method}, 相似�?${"%.2f".format(matchResult.score)}")
                onWakeWordDetected?.invoke(wakeWord)
            } else {
                RuntimeLogger.i(TAG, "[VAD+STT] 唤醒词未匹配, 最佳相似度=${"%.2f".format(matchResult.score)}")
                saveWakeAudio(samples, text, matchResult.score)
            }
        } else {
            RuntimeLogger.i(TAG, "[VAD+STT] STT识别为空, 保存录音用于分析")
            saveWakeAudio(samples, "null", 0f)
        }
    }

    data class MatchResult(val matched: Boolean, val score: Float, val method: String)

    private var audioSaveCounter = 0

    private fun saveWakeAudio(samples: FloatArray, recognizedText: String, score: Float) {
        try {
            audioSaveCounter++
            val wakeAudioDir = File("/storage/emulated/0/frankenAI/workspace/wake_audio")
            if (!wakeAudioDir.exists()) wakeAudioDir.mkdirs()

            val timestamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
            val filename = "wake_fail_${timestamp}_${audioSaveCounter}_stt=${recognizedText}_score=${"%.2f".format(score)}.wav"
            val wavFile = File(wakeAudioDir, filename)

            val shortSamples = ShortArray(samples.size) { (samples[it] * 32767f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort() }

            FileOutputStream(wavFile).use { fos ->
                val dataSize = shortSamples.size * 2
                val totalSize = 36 + dataSize
                fos.write(byteArrayOf('R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte()))
                fos.write(intToBytes(totalSize))
                fos.write(byteArrayOf('W'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte()))
                fos.write(byteArrayOf('f'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte(), ' '.code.toByte()))
                fos.write(intToBytes(16))
                fos.write(shortToBytes(1))
                fos.write(shortToBytes(1))
                fos.write(intToBytes(sampleRate))
                fos.write(intToBytes(sampleRate * 2))
                fos.write(shortToBytes(2))
                fos.write(shortToBytes(16))
                fos.write(byteArrayOf('d'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte()))
                fos.write(intToBytes(dataSize))
                for (s in shortSamples) {
                    fos.write(shortToBytes(s))
                }
            }

            RuntimeLogger.i(TAG, "[录音保存] 已保�? $filename (${samples.size} samples, ${samples.size * 1000 / sampleRate}ms)")
        } catch (e: Exception) {
            RuntimeLogger.w(TAG, "[录音保存] 失败: ${e.message}")
        }
    }

    private fun intToBytes(value: Int): ByteArray {
        return byteArrayOf(
            (value and 0xFF).toByte(),
            ((value shr 8) and 0xFF).toByte(),
            ((value shr 16) and 0xFF).toByte(),
            ((value shr 24) and 0xFF).toByte()
        )
    }

    private fun shortToBytes(value: Short): ByteArray {
        return byteArrayOf(
            (value.toInt() and 0xFF).toByte(),
            ((value.toInt() shr 8) and 0xFF).toByte()
        )
    }

    private fun matchesWakeWord(text: String): MatchResult {
        if (wakeWord.isEmpty()) return MatchResult(true, 1.0f, "empty_wake_word")

        if (text.contains(wakeWord, ignoreCase = true)) {
            return MatchResult(true, 1.0f, "text_exact")
        }

        val wakeWords = wakeWord.split(",", "�?, " ").filter { it.isNotBlank() }
        for (word in wakeWords) {
            if (text.contains(word, ignoreCase = true)) {
                return MatchResult(true, 1.0f, "text_contains")
            }
        }

        val textPinyinList = ai.frankenai.nativeapp.util.PinyinMatcher.toPinyin(text)
            .split(" ").filter { it.isNotEmpty() }
        val keywordPinyinList = ai.frankenai.nativeapp.util.PinyinMatcher.toPinyin(wakeWord)
            .split(" ").filter { it.isNotEmpty() }

        if (textPinyinList.isEmpty() || keywordPinyinList.isEmpty()) {
            return MatchResult(false, 0f, "pinyin_empty")
        }

        val textPinyinNoSpace = textPinyinList.joinToString("")
        val keywordPinyinNoSpace = keywordPinyinList.joinToString("")
        if (textPinyinNoSpace.contains(keywordPinyinNoSpace) || keywordPinyinNoSpace.contains(textPinyinNoSpace)) {
            return MatchResult(true, 0.95f, "pinyin_contains")
        }

        for (word in wakeWords) {
            val wordPinyinList = ai.frankenai.nativeapp.util.PinyinMatcher.toPinyin(word)
                .split(" ").filter { it.isNotEmpty() }
            if (wordPinyinList.isEmpty()) continue

            val wordPinyinNoSpace = wordPinyinList.joinToString("")
            if (textPinyinNoSpace.contains(wordPinyinNoSpace) || wordPinyinNoSpace.contains(textPinyinNoSpace)) {
                return MatchResult(true, 0.95f, "pinyin_subword_contains")
            }
        }

        var bestScore = 0f
        var bestMethod = ""

        for (word in wakeWords) {
            val wordPinyinList = ai.frankenai.nativeapp.util.PinyinMatcher.toPinyin(word)
                .split(" ").filter { it.isNotEmpty() }
            if (wordPinyinList.isEmpty()) continue

            val windowScore = pinyinWindowSimilarity(textPinyinList, wordPinyinList)
            if (windowScore > bestScore) {
                bestScore = windowScore
                bestMethod = "pinyin_window"
            }
        }

        val threshold = adaptiveThreshold(keywordPinyinList.size)
        RuntimeLogger.i(TAG, "[匹配] text='$text', wakeWord='$wakeWord', bestScore=${"%.2f".format(bestScore)}, threshold=${"%.2f".format(threshold)}, method=$bestMethod")

        return MatchResult(bestScore >= threshold, bestScore, bestMethod)
    }

    private fun adaptiveThreshold(syllableCount: Int): Float {
        return when {
            syllableCount <= 2 -> 1.0f
            syllableCount == 3 -> 0.85f
            syllableCount == 4 -> 0.75f
            else -> 0.70f
        }
    }

    private fun pinyinWindowSimilarity(textPinyinList: List<String>, keywordPinyinList: List<String>): Float {
        if (keywordPinyinList.isEmpty() || textPinyinList.size < keywordPinyinList.size) return 0f

        var bestScore = 0f
        val windowSize = keywordPinyinList.size
        val maxStart = textPinyinList.size - windowSize

        for (start in 0..maxStart) {
            var matchCount = 0
            for (i in 0 until windowSize) {
                val tp = textPinyinList[start + i]
                val kp = keywordPinyinList[i]
                if (tp == kp) {
                    matchCount++
                } else if (tp.length >= 2 && kp.length >= 2 && tp.first() == kp.first()) {
                    val commonLen = commonPrefixLength(tp, kp)
                    val maxLen = maxOf(tp.length, kp.length)
                    if (commonLen >= maxLen * 0.7) {
                        matchCount++
                    }
                }
            }
            val score = matchCount.toFloat() / windowSize
            if (score > bestScore) {
                bestScore = score
            }
        }

        return bestScore
    }

    private fun commonPrefixLength(a: String, b: String): Int {
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        return i
    }

    fun stopDetection() {
        isDetecting = false
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            RuntimeLogger.w(TAG, "Stop AudioRecord failed: ${e.message}")
        }
        audioRecord = null
        RuntimeLogger.i(TAG, "[VAD+STT] 检测已停止")
    }

    fun release() {
        stopDetection()
        try {
            vad?.release()
        } catch (_: Exception) {}
        vad = null
        isInitialized = false
        RuntimeLogger.i(TAG, "WakeWordDetector released")
    }
}
