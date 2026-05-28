package ai.frankenai.desktop.util

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RuntimeLogger {
    private var logDir: File? = null
    private var currentLogFile: File? = null
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())
    private val fileDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())

    fun init(workspaceDir: File) {
        logDir = File(workspaceDir, "logs").also { it.mkdirs() }
        currentLogFile = File(logDir, "desktop_${fileDateFormat.format(Date())}.log")
    }

    fun d(tag: String, msg: String) = log("DEBUG", tag, msg)
    fun i(tag: String, msg: String) = log("INFO", tag, msg)
    fun w(tag: String, msg: String) = log("WARN", tag, msg)
    fun e(tag: String, msg: String) = log("ERROR", tag, msg)

    private fun log(level: String, tag: String, msg: String) {
        val timestamp = dateFormat.format(Date())
        val line = "$timestamp [$level] [$tag] $msg"
        println(line)
        try {
            currentLogFile?.appendText("$line\n")
        } catch (_: Exception) {}
    }
}
