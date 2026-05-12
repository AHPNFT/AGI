package ai.agi.nativeapp.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import ai.agi.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

object VoiceMessageTranscriber {
    private const val TAG = "VoiceMsgTranscriber"
    private var offlineRecognizer: Any? = null
    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        try {
            val sherpaEngine = VoiceEngineManager.getCurrentEngine()
            if (sherpaEngine is SherpaVoiceEngine) {
                val onlineRec = sherpaEngine.getRecognizer()
                if (onlineRec != null) {
                    offlineRecognizer = onlineRec
                    initialized = true
                    RuntimeLogger.i(TAG, "使用Sherpa OnlineRecognizer进行语音消息转录")
                    return
                }
            }

            val systemEngine = VoiceEngineManager.getSystemEngine()
            if (systemEngine != null) {
                val sherpaRecField = systemEngine.javaClass.getDeclaredField("sherpaRecognizer")
                sherpaRecField.isAccessible = true
                val rec = sherpaRecField.get(systemEngine)
                if (rec != null) {
                    offlineRecognizer = rec
                    initialized = true
                    RuntimeLogger.i(TAG, "使用SystemVoiceEngine的Sherpa Recognizer进行语音消息转录")
                    return
                }
            }

            RuntimeLogger.w(TAG, "无可用的Sherpa识别器，语音消息转录不可用")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "初始化语音消息转录器失败: ${e.message}", e)
        }
    }

    suspend fun transcribeAudioFile(audioPath: String): String? {
        return withContext(Dispatchers.IO) {
            try {
                val file = File(audioPath)
                if (!file.exists()) {
                    RuntimeLogger.e(TAG, "音频文件不存在: $audioPath")
                    return@withContext null
                }

                RuntimeLogger.i(TAG, "开始转录音频文件: $audioPath (${file.length()} bytes)")

                val recognizer = offlineRecognizer
                if (recognizer == null) {
                    RuntimeLogger.e(TAG, "识别器未初始化")
                    return@withContext null
                }

                val pcmPath = convertToPcm(audioPath)
                if (pcmPath == null) {
                    RuntimeLogger.e(TAG, "音频格式转换失败: $audioPath")
                    return@withContext null
                }

                val pcmFile = File(pcmPath)
                val pcmData = readPcmFile(pcmFile)
                if (pcmData == null || pcmData.isEmpty()) {
                    RuntimeLogger.e(TAG, "PCM数据读取失败")
                    if (pcmPath != audioPath) File(pcmPath).delete()
                    return@withContext null
                }

                val text = recognizeWithSherpa(pcmData, 16000)
                if (pcmPath != audioPath) File(pcmPath).delete()

                RuntimeLogger.i(TAG, "转录结果: ${text.take(100)}")
                if (text.isBlank()) null else text
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "转录音频文件失败: ${e.message}", e)
                null
            }
        }
    }

    private fun convertToPcm(audioPath: String): String? {
        if (audioPath.endsWith(".wav", ignoreCase = true)) {
            return audioPath
        }

        if (audioPath.endsWith(".ogg", ignoreCase = true) ||
            audioPath.endsWith(".opus", ignoreCase = true) ||
            audioPath.endsWith(".silk", ignoreCase = true) ||
            audioPath.endsWith(".amr", ignoreCase = true) ||
            audioPath.endsWith(".mp3", ignoreCase = true) ||
            audioPath.endsWith(".m4a", ignoreCase = true)
        ) {
            return decodeWithAndroidMediaCodec(audioPath)
        }

        return audioPath
    }

    private fun decodeWithAndroidMediaCodec(audioPath: String): String? {
        try {
            val inputFile = File(audioPath)
            val outputFile = File(audioPath.substringBeforeLast(".") + ".pcm")

            val extractor = android.media.MediaExtractor()
            extractor.setDataSource(inputFile.absolutePath)

            val trackIndex = (0 until extractor.trackCount).firstOrNull { i ->
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(android.media.MediaFormat.KEY_MIME) ?: ""
                mime.startsWith("audio/")
            } ?: run {
                extractor.release()
                return null
            }

            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(android.media.MediaFormat.KEY_MIME) ?: run {
                extractor.release()
                return null
            }

            val sampleRate = format.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE, 16000)
            val channelCount = format.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT, 1)

            val decoder = android.media.MediaCodec.createDecoderByType(mime)
            val outputFormat = android.media.MediaFormat.createAudioFormat(mime, sampleRate, channelCount)
            decoder.configure(outputFormat, null, null as? android.media.MediaCrypto?, 0)
            decoder.start()

            val bufferInfo = android.media.MediaCodec.BufferInfo()
            val fos = java.io.FileOutputStream(outputFile)
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inputBufferIndex = decoder.dequeueInputBuffer(10000)
                    if (inputBufferIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputBufferIndex) ?: continue
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inputBufferIndex, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputBufferIndex, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outputBufferIndex = decoder.dequeueOutputBuffer(bufferInfo, 10000)
                if (outputBufferIndex >= 0) {
                    if (bufferInfo.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    }
                    val outputBuffer = decoder.getOutputBuffer(outputBufferIndex)
                    if (outputBuffer != null && bufferInfo.size > 0) {
                        val data = ByteArray(bufferInfo.size)
                        outputBuffer.position(bufferInfo.offset)
                        outputBuffer.get(data)
                        fos.write(data)
                    }
                    decoder.releaseOutputBuffer(outputBufferIndex, false)
                }
            }

            fos.close()
            decoder.stop()
            decoder.release()
            extractor.release()

            RuntimeLogger.i(TAG, "音频解码完成: ${outputFile.absolutePath} (sampleRate=$sampleRate)")
            return outputFile.absolutePath
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "MediaCodec解码失败: ${e.message}", e)
            return null
        }
    }

    private fun readPcmFile(file: File): ShortArray? {
        try {
            val fis = FileInputStream(file)
            val bytes = fis.readBytes()
            fis.close()

            if (file.absolutePath.endsWith(".wav", ignoreCase = true)) {
                var dataOffset = 44
                for (i in 0 until Math.min(bytes.size - 4, 100)) {
                    if (bytes[i].toInt() == 0x64 && bytes[i + 1].toInt() == 0x61 &&
                        bytes[i + 2].toInt() == 0x74 && bytes[i + 3].toInt() == 0x61
                    ) {
                        dataOffset = i + 8
                        break
                    }
                }
                val dataBytes = bytes.copyOfRange(dataOffset, bytes.size)
                val shorts = ShortArray(dataBytes.size / 2)
                for (i in shorts.indices) {
                    shorts[i] = ((dataBytes[i * 2 + 1].toInt() shl 8) or (dataBytes[i * 2].toInt() and 0xFF)).toShort()
                }
                return shorts
            }

            val shorts = ShortArray(bytes.size / 2)
            for (i in shorts.indices) {
                shorts[i] = ((bytes[i * 2 + 1].toInt() shl 8) or (bytes[i * 2].toInt() and 0xFF)).toShort()
            }
            return shorts
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "读取PCM文件失败: ${e.message}", e)
            return null
        }
    }

    private fun recognizeWithSherpa(data: ShortArray, sampleRate: Int): String {
        return try {
            val recognizer = offlineRecognizer ?: return ""
            val createStreamMethod = recognizer.javaClass.getMethod("createStream")
            val stream = createStreamMethod.invoke(recognizer)

            val acceptMethod = stream.javaClass.getMethod("acceptWaveform", ShortArray::class.java, Int::class.java)
            acceptMethod.invoke(stream, data, sampleRate)

            val isReadyMethod = recognizer.javaClass.getMethod("isReady", stream.javaClass)
            while (isReadyMethod.invoke(recognizer, stream) as Boolean) {
                val decodeMethod = recognizer.javaClass.getMethod("decode", stream.javaClass)
                decodeMethod.invoke(recognizer, stream)
            }

            val getResultMethod = recognizer.javaClass.getMethod("getResult", stream.javaClass)
            val result = getResultMethod.invoke(recognizer, stream)
            val text = result.javaClass.getMethod("getText").invoke(result) as String

            stream.javaClass.getMethod("close").invoke(stream)
            text.trim()
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Sherpa识别失败: ${e.message}", e)
            ""
        }
    }
}
