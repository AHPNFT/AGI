package ai.frankenai.desktop.voice

import ai.frankenai.desktop.util.RuntimeLogger
import javax.sound.sampled.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class DesktopVoiceEngine {
    private var targetDataLine: TargetDataLine? = null
    private var isRecording = false
    private var isSpeaking = false

    fun startRecording(): ByteArray? {
        try {
            val format = AudioFormat(16000f, 16, 1, true, false)
            val info = DataLine.Info(TargetDataLine::class.java, format)
            if (!AudioSystem.isLineSupported(info)) {
                RuntimeLogger.e("VoiceEngine", "Microphone not supported")
                return null
            }

            targetDataLine = AudioSystem.getLine(info) as TargetDataLine
            targetDataLine?.open(format)
            targetDataLine?.start()
            isRecording = true

            val buffer = ByteArrayOutputStream()
            val data = ByteArray(4096)
            val maxDuration = 60000L
            val startTime = System.currentTimeMillis()

            while (isRecording && (System.currentTimeMillis() - startTime) < maxDuration) {
                val count = targetDataLine?.read(data, 0, data.size) ?: 0
                if (count > 0) buffer.write(data, 0, count)
            }

            stopRecording()
            return buffer.toByteArray()
        } catch (e: Exception) {
            RuntimeLogger.e("VoiceEngine", "Recording failed: ${e.message}")
            return null
        }
    }

    fun startRecordingAsync(onData: (ByteArray) -> Unit) {
        try {
            val format = AudioFormat(16000f, 16, 1, true, false)
            val info = DataLine.Info(TargetDataLine::class.java, format)
            if (!AudioSystem.isLineSupported(info)) {
                RuntimeLogger.e("VoiceEngine", "Microphone not supported")
                return
            }

            targetDataLine = AudioSystem.getLine(info) as TargetDataLine
            targetDataLine?.open(format)
            targetDataLine?.start()
            isRecording = true

            Thread {
                val buffer = ByteArrayOutputStream()
                val data = ByteArray(4096)
                val maxDuration = 60000L
                val startTime = System.currentTimeMillis()
                val silenceThreshold = 500
                var silenceStart = 0L
                var hasSpeech = false

                while (isRecording && (System.currentTimeMillis() - startTime) < maxDuration) {
                    val count = targetDataLine?.read(data, 0, data.size) ?: 0
                    if (count > 0) {
                        buffer.write(data, 0, count)
                        val level = calculateRms(data, count)
                        if (level > silenceThreshold) {
                            hasSpeech = true
                            silenceStart = 0L
                        } else if (hasSpeech && silenceStart == 0L) {
                            silenceStart = System.currentTimeMillis()
                        }
                        if (hasSpeech && silenceStart > 0 && System.currentTimeMillis() - silenceStart > 2000) {
                            break
                        }
                    }
                }

                stopRecording()
                if (buffer.size() > 0) {
                    onData(buffer.toByteArray())
                }
            }.start()
        } catch (e: Exception) {
            RuntimeLogger.e("VoiceEngine", "Async recording failed: ${e.message}")
        }
    }

    private fun calculateRms(data: ByteArray, count: Int): Double {
        var sum = 0.0
        for (i in 0 until count - 1 step 2) {
            val sample = ((data[i + 1].toInt() shl 8) or (data[i].toInt() and 0xFF)).toShort()
            sum += sample * sample
        }
        return Math.sqrt(sum / (count / 2))
    }

    fun stopRecording() {
        isRecording = false
        try {
            targetDataLine?.stop()
            targetDataLine?.close()
        } catch (_: Exception) {}
        targetDataLine = null
    }

    fun playAudio(data: ByteArray) {
        try {
            val format = AudioFormat(16000f, 16, 1, true, false)
            val info = DataLine.Info(SourceDataLine::class.java, format)
            val line = AudioSystem.getLine(info) as SourceDataLine
            line.open(format)
            line.start()
            isSpeaking = true
            line.write(data, 0, data.size)
            line.drain()
            line.close()
            isSpeaking = false
        } catch (e: Exception) {
            isSpeaking = false
            RuntimeLogger.e("VoiceEngine", "Playback failed: ${e.message}")
        }
    }

    fun speak(text: String) {
        isSpeaking = true
        try {
            val os = System.getProperty("os.name").lowercase()
            when {
                os.contains("windows") -> {
                    val escaped = text.replace("\"", "'")
                    val pb = ProcessBuilder("powershell", "-Command",
                        "Add-Type -AssemblyName System.Speech; " +
                        "${'$'}synth = New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
                        "${'$'}synth.Speak(\"$escaped\")")
                    pb.redirectErrorStream(true)
                    val process = pb.start()
                    process.waitFor()
                }
                os.contains("mac") -> {
                    val escaped = text.replace("\"", "'").replace("'", "'\\''")
                    val pb = ProcessBuilder("say", escaped)
                    pb.redirectErrorStream(true)
                    val process = pb.start()
                    process.waitFor()
                }
                else -> {
                    val escaped = text.replace("\"", "'")
                    val pb = ProcessBuilder("espeak", escaped)
                    pb.redirectErrorStream(true)
                    val process = pb.start()
                    process.waitFor()
                }
            }
        } catch (e: Exception) {
            RuntimeLogger.e("VoiceEngine", "TTS failed: ${e.message}")
        } finally {
            isSpeaking = false
        }
    }

    fun speakAsync(text: String, onComplete: () -> Unit = {}) {
        Thread {
            speak(text)
            onComplete()
        }.start()
    }

    fun isMicrophoneAvailable(): Boolean {
        try {
            val format = AudioFormat(16000f, 16, 1, true, false)
            val info = DataLine.Info(TargetDataLine::class.java, format)
            return AudioSystem.isLineSupported(info)
        } catch (_: Exception) {
            return false
        }
    }

    fun isSpeaking(): Boolean = isSpeaking

    fun isRecording(): Boolean = isRecording

    fun getAvailableTtsVoices(): List<String> {
        val voices = mutableListOf<String>()
        try {
            val os = System.getProperty("os.name").lowercase()
            when {
                os.contains("windows") -> {
                    val pb = ProcessBuilder("powershell", "-Command",
                        "Add-Type -AssemblyName System.Speech; " +
                        "${'$'}synth = New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
                        "${'$'}synth.GetInstalledVoices() | ForEach-Object { ${'$'}_.VoiceInfo.Name }")
                    pb.redirectErrorStream(true)
                    val process = pb.start()
                    val reader = process.inputStream.bufferedReader()
                    reader.forEachLine { line ->
                        if (line.isNotBlank()) voices.add(line.trim())
                    }
                    process.waitFor()
                }
                os.contains("mac") -> {
                    val pb = ProcessBuilder("say", "-v", "?")
                    pb.redirectErrorStream(true)
                    val process = pb.start()
                    val reader = process.inputStream.bufferedReader()
                    reader.forEachLine { line ->
                        val voiceName = line.substringBefore(" ").trim()
                        if (voiceName.isNotBlank()) voices.add(voiceName)
                    }
                    process.waitFor()
                }
                else -> {
                    val pb = ProcessBuilder("espeak", "--voices")
                    pb.redirectErrorStream(true)
                    val process = pb.start()
                    val reader = process.inputStream.bufferedReader()
                    reader.forEachLine { line ->
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 4) voices.add(parts[3])
                    }
                    process.waitFor()
                }
            }
        } catch (_: Exception) {}
        return voices
    }

    fun saveRecording(data: ByteArray, file: File) {
        try {
            val format = AudioFormat(16000f, 16, 1, true, false)
            val ais = AudioInputStream(java.io.ByteArrayInputStream(data), format, data.size.toLong() / format.frameSize)
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, file)
        } catch (e: Exception) {
            RuntimeLogger.e("VoiceEngine", "Save recording failed: ${e.message}")
        }
    }
}
