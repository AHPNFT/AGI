package ai.frankenai.nativeapp

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import ai.frankenai.nativeapp.util.RuntimeLogger
import java.io.File
import java.util.Locale

/**
 * 应用启动自检系统
 * 
 * 检查项目：
 * - 语音识别（SpeechRecognizer / Sherpa-ONNX�?
 * - 语音合成（TTS�?
 * - 麦克风权�?
 * - 存储空间
 * - 关键外部文件
 */
object AppSelfChecker {

    private const val TAG = "AppSelfChecker"

    data class CheckItem(
        val name: String,
        val status: Status,
        val message: String,
        val severity: Severity = Severity.INFO
    )

    enum class Status {
        OK, WARNING, ERROR
    }

    enum class Severity {
        INFO, WARNING, CRITICAL
    }

    data class CheckResult(
        val items: List<CheckItem>,
        val overallStatus: Status,
        val hasCriticalIssues: Boolean,
        val hasWarnings: Boolean
    )

    fun runAllChecks(context: Context): CheckResult {
        val items = mutableListOf<CheckItem>()

        items.add(checkSpeechRecognizer(context))
        items.add(checkSherpaONNX(context))
        items.add(checkVoiceModels(context))
        items.add(checkTTS(context))
        items.add(checkMicrophonePermission(context))
        items.add(checkStorageSpace(context))
        items.add(checkExternalFiles(context))
        items.add(checkAudioHardware(context))

        val hasCriticalIssues = items.any { it.status == Status.ERROR && it.severity == Severity.CRITICAL }
        val hasWarnings = items.any { it.status == Status.WARNING }
        val overallStatus = when {
            hasCriticalIssues -> Status.ERROR
            hasWarnings -> Status.WARNING
            else -> Status.OK
        }

        RuntimeLogger.i(TAG, "Self check completed: overallStatus=$overallStatus, critical=$hasCriticalIssues, warnings=$hasWarnings")
        items.forEach { item ->
            RuntimeLogger.i(TAG, "  [${item.status}] ${item.name}: ${item.message}")
        }

        return CheckResult(items, overallStatus, hasCriticalIssues, hasWarnings)
    }

    private fun checkSpeechRecognizer(context: Context): CheckItem {
        return try {
            val available = SpeechRecognizer.isRecognitionAvailable(context)
            if (available) {
                CheckItem("系统语音识别", Status.OK, "SpeechRecognizer 可用", Severity.INFO)
            } else {
                CheckItem("系统语音识别", Status.WARNING, "SpeechRecognizer 不可用，将依�?Sherpa-ONNX", Severity.WARNING)
            }
        } catch (e: Exception) {
            CheckItem("系统语音识别", Status.ERROR, "SpeechRecognizer 检查失�? ${e.message}", Severity.WARNING)
        }
    }

    private fun checkSherpaONNX(context: Context): CheckItem {
        return try {
            Class.forName("com.k2fsa.sherpa.onnx.OfflineRecognizer")
            CheckItem("Sherpa-ONNX �?, Status.OK, "Sherpa-ONNX 库已加载", Severity.INFO)
        } catch (_: ClassNotFoundException) {
            CheckItem("Sherpa-ONNX �?, Status.ERROR, "Sherpa-ONNX 库未找到，语音识别将不可�?, Severity.CRITICAL)
        }
    }

    private fun checkVoiceModels(context: Context): CheckItem {
        val sttInternalDir = File(context.filesDir, "voice/stt")
        val sttExternalDir = File(android.os.Environment.getExternalStorageDirectory(), "frankenAI/workspace/voice/stt")
        val hasSTT = (sttInternalDir.exists() && sttInternalDir.listFiles()?.isNotEmpty() == true) ||
                     (sttExternalDir.exists() && sttExternalDir.listFiles()?.isNotEmpty() == true)

        val ttsInternalDir = File(context.filesDir, "voice/tts")
        val ttsExternalDir = File(android.os.Environment.getExternalStorageDirectory(), "frankenAI/workspace/voice/tts")
        val hasTTSDir = (ttsInternalDir.exists() && ttsInternalDir.listFiles()?.isNotEmpty() == true) ||
                        (ttsExternalDir.exists() && ttsExternalDir.listFiles()?.isNotEmpty() == true)
        val hasMossTTS = ai.frankenai.nativeapp.voice.MossTtsModelDownloader.isModelDownloaded(context)
        val hasTTS = hasTTSDir || hasMossTTS

        return when {
            hasSTT && hasTTS -> CheckItem("语音模型", Status.OK, "STT �?TTS 模型均已下载", Severity.INFO)
            hasSTT -> CheckItem("语音模型", Status.WARNING, "STT 模型已下载，TTS 模型未下�?, Severity.WARNING)
            hasTTS -> CheckItem("语音模型", Status.WARNING, "TTS 模型已下载，STT 模型未下�?, Severity.WARNING)
            else -> CheckItem("语音模型", Status.ERROR, "语音模型未下载，请在设置中下载语音模�?, Severity.CRITICAL)
        }
    }

    private fun checkTTS(context: Context): CheckItem {
        return try {
            val tts = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    RuntimeLogger.i(TAG, "TTS 初始化成�?)
                }
            }
            tts.shutdown()
            CheckItem("系统 TTS", Status.OK, "系统 TTS 可用", Severity.INFO)
        } catch (e: Exception) {
            CheckItem("系统 TTS", Status.WARNING, "系统 TTS 检查失�? ${e.message}", Severity.WARNING)
        }
    }

    private fun checkMicrophonePermission(context: Context): CheckItem {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val granted = context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                CheckItem("麦克风权�?, Status.OK, "麦克风权限已授予", Severity.INFO)
            } else {
                CheckItem("麦克风权�?, Status.ERROR, "麦克风权限未授予，语音功能将不可�?, Severity.CRITICAL)
            }
        } else {
            CheckItem("麦克风权�?, Status.OK, "Android 版本低于 6.0，权限自动授�?, Severity.INFO)
        }
    }

    private fun checkStorageSpace(context: Context): CheckItem {
        return try {
            val dataDir = context.filesDir
            val stat = android.os.StatFs(dataDir.path)
            val availableBytes = stat.availableBlocksLong * stat.blockSizeLong
            val availableMB = availableBytes / (1024 * 1024)

            if (availableMB > 500) {
                CheckItem("存储空间", Status.OK, "可用空间 ${availableMB}MB", Severity.INFO)
            } else if (availableMB > 100) {
                CheckItem("存储空间", Status.WARNING, "可用空间不足 ${availableMB}MB，可能影响模型下�?, Severity.WARNING)
            } else {
                CheckItem("存储空间", Status.ERROR, "可用空间严重不足 ${availableMB}MB", Severity.CRITICAL)
            }
        } catch (e: Exception) {
            CheckItem("存储空间", Status.WARNING, "存储空间检查失�? ${e.message}", Severity.WARNING)
        }
    }

    private fun checkExternalFiles(context: Context): CheckItem {
        val workspaceDir = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()
        if (workspaceDir == null) {
            return CheckItem("外部文件", Status.WARNING, "工作区目录未找到，部分功能可能受�?, Severity.WARNING)
        }

        val identityFile = File(workspaceDir, "identity.json")
        val memoryFile = File(workspaceDir, "memory.json")
        val skillsDir = File(workspaceDir, "skills")

        val issues = mutableListOf<String>()
        if (!identityFile.exists()) issues.add("identity.json")
        if (!memoryFile.exists()) issues.add("memory.json")
        if (!skillsDir.exists()) issues.add("skills/")

        return if (issues.isEmpty()) {
            CheckItem("外部文件", Status.OK, "关键外部文件完整", Severity.INFO)
        } else {
            CheckItem("外部文件", Status.WARNING, "缺少文件: ${issues.joinToString(", ")}", Severity.WARNING)
        }
    }

    private fun checkAudioHardware(context: Context): CheckItem {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val hasMic = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)?.isNotEmpty() == true
            val hasSpeaker = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.isNotEmpty() == true

            when {
                hasMic && hasSpeaker -> CheckItem("音频硬件", Status.OK, "麦克风和扬声器均正常", Severity.INFO)
                hasMic -> CheckItem("音频硬件", Status.WARNING, "麦克风正常，无扬声器输出", Severity.WARNING)
                hasSpeaker -> CheckItem("音频硬件", Status.WARNING, "扬声器正常，无麦克风输入", Severity.WARNING)
                else -> CheckItem("音频硬件", Status.ERROR, "未检测到音频硬件", Severity.CRITICAL)
            }
        } catch (e: Exception) {
            CheckItem("音频硬件", Status.WARNING, "音频硬件检查失�? ${e.message}", Severity.WARNING)
        }
    }

    fun getSummaryText(result: CheckResult): String {
        return buildString {
            appendLine("=== frankenAI 启动自检报告 ===")
            appendLine("时间: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())}")
            appendLine("整体状�? ${when(result.overallStatus) { Status.OK -> "正常"; Status.WARNING -> "有警�?; Status.ERROR -> "有错�? }}")
            appendLine()
            result.items.forEach { item ->
                val icon = when (item.status) {
                    Status.OK -> "�?
                    Status.WARNING -> "⚠️"
                    Status.ERROR -> "�?
                }
                appendLine("$icon ${item.name}: ${item.message}")
            }
            appendLine()
            if (result.hasCriticalIssues) {
                appendLine("⚠️ 发现严重问题，部分功能可能无法正常使�?)
                appendLine("请根据提示修复问题后重启应用")
            } else if (result.hasWarnings) {
                appendLine("ℹ️ 发现一些警告，建议根据提示进行优化")
            } else {
                appendLine("�?所有检查项均正�?)
            }
        }
    }

    fun exportReport(context: Context): String {
        val result = runAllChecks(context)
        return getSummaryText(result)
    }
}
