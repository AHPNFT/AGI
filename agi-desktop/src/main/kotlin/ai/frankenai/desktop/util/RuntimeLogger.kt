package ai.frankenai.desktop.util

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.*

object RuntimeLogger {
    private var logDir: File? = null
    private var currentLogFile: File? = null
    private var clickLogFile: File? = null
    private var chatLogFile: File? = null
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())
    private val fileDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val logQueue = ConcurrentLinkedQueue<String>()
    private var flushJob: Job? = null

    fun init(workspaceDir: File) {
        logDir = File(workspaceDir, "logs").also { it.mkdirs() }
        val timestamp = fileDateFormat.format(Date())
        currentLogFile = File(logDir, "desktop_$timestamp.log")
        clickLogFile = File(logDir, "clicks_$timestamp.log")
        chatLogFile = File(logDir, "chat_$timestamp.log")

        i("RuntimeLogger", "Logger initialized. Log files: ${logDir?.absolutePath}")
        i("RuntimeLogger", "Main log: ${currentLogFile?.name}")
        i("RuntimeLogger", "Click log: ${clickLogFile?.name}")
        i("RuntimeLogger", "Chat log: ${chatLogFile?.name}")

        startFlushTimer()
    }

    // ========== 通用日志 ==========
    fun d(tag: String, msg: String) = log("DEBUG", tag, msg)
    fun i(tag: String, msg: String) = log("INFO", tag, msg)
    fun w(tag: String, msg: String) = log("WARN", tag, msg)
    fun e(tag: String, msg: String) = log("ERROR", tag, msg)

    private fun log(level: String, tag: String, msg: String) {
        val timestamp = dateFormat.format(Date())
        val line = "$timestamp [$level] [$tag] $msg"
        println(line)
        logQueue.offer(line)
    }

    // ========== 鼠标点击日志 ==========
    fun logClick(component: String, details: String = "") {
        val timestamp = dateFormat.format(Date())
        val threadName = Thread.currentThread().name
        val line = buildString {
            append("$timestamp [CLICK] [UI] ")
            append("component=\"$component\"")
            append(", thread=\"$threadName\"")
            if (details.isNotEmpty()) {
                append(", details=\"$details\"")
            }
        }
        println(line)
        writeToFile(clickLogFile, line)
    }

    // ========== 对话日志 ==========
    fun logChat(role: String, message: String, model: String = "", tokens: Int = 0) {
        val timestamp = dateFormat.format(Date())
        val line = buildString {
            append("$timestamp [CHAT] ")
            append("role=\"$role\"")
            append(", message=\"${message.replace("\"", "\\\"")}\"")
            if (model.isNotEmpty()) {
                append(", model=\"$model\"")
            }
            if (tokens > 0) {
                append(", tokens=$tokens")
            }
        }
        println(line)
        writeToFile(chatLogFile, line)
    }

    fun logChatEvent(event: String, details: String = "") {
        val timestamp = dateFormat.format(Date())
        val line = "$timestamp [CHAT_EVENT] event=\"$event\"${if (details.isNotEmpty()) ", details=\"$details\"" else ""}"
        println(line)
        writeToFile(chatLogFile, line)
    }

    // ========== 文件写入 ==========
    private fun writeToFile(file: File?, line: String) {
        file?.let {
            logQueue.offer(line)
        }
    }

    private fun startFlushTimer() {
        flushJob = scope.launch {
            while (isActive) {
                delay(1000) // 每秒刷新一次
                flush()
            }
        }
    }

    private fun flush() {
        val lines = mutableListOf<String>()
        while (true) {
            val line = logQueue.poll() ?: break
            lines.add(line)
        }
        if (lines.isEmpty()) return

        try {
            currentLogFile?.appendText(lines.joinToString("\n") + "\n")
        } catch (_: Exception) {}
    }

    fun shutdown() {
        flushJob?.cancel()
        flush()
        scope.cancel()
    }
}
