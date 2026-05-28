package ai.frankenai.nativeapp.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.io.FileWriter
import java.io.PrintWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class LogEntry(
    val timestamp: String,
    val level: String,
    val tag: String,
    val message: String
) {
    val fullText: String get() = "$timestamp [$level] $tag: $message"
    val levelColor: String get() = when (level) {
        "ERROR" -> "red"
        "WARN" -> "orange"
        "INFO" -> "blue"
        else -> "gray"
    }
}

object RuntimeLogger {

    private const val MAX_ENTRY_LENGTH = 2000
    private const val LOG_FILE_NAME = "agi_runtime.log"
    private const val FLUSH_INTERVAL_MS = 500L
    private const val MAX_QUEUE_SIZE = 5000

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    
    @Volatile
    private var logFile: File? = null
    
    private val _newEntry = MutableStateFlow(LogEntry("", "", "", ""))
    val newEntry: StateFlow<LogEntry> = _newEntry.asStateFlow()

    private val logQueue = ConcurrentLinkedQueue<String>()
    private val flushScheduled = AtomicBoolean(false)
    private val lastFlushTime = AtomicLong(0L)

    fun init(context: Context): Boolean {
        return try {
            val workspaceInitialized = WorkspaceManager.init(context)
            if (!workspaceInitialized) {
                android.util.Log.e("AGI_Logger", "Workspace not initialized, logging disabled")
                return false
            }
            val workspaceLogsDir = WorkspaceManager.getLogsDir()
            if (workspaceLogsDir != null) {
                val newFile = File(workspaceLogsDir, LOG_FILE_NAME)
                if (newFile.exists() && newFile.length() > 10 * 1024 * 1024) {
                    val backupFile = File(workspaceLogsDir, "$LOG_FILE_NAME.old")
                    newFile.renameTo(backupFile)
                    newFile.createNewFile()
                } else if (!newFile.exists()) {
                    newFile.createNewFile()
                }
                logFile = newFile
                android.util.Log.i("AGI_Logger", "Log file initialized at: ${newFile.absolutePath}")
            } else {
                android.util.Log.e("AGI_Logger", "Workspace logs directory is null, logging disabled")
                return false
            }
            true
        } catch (e: Exception) {
            android.util.Log.e("AGI_Logger", "Failed to init log file", e)
            false
        }
    }

    fun d(tag: String, msg: String) {
        addEntry("DEBUG", tag, msg)
    }

    fun i(tag: String, msg: String) {
        addEntry("INFO", tag, msg)
    }

    fun w(tag: String, msg: String) {
        addEntry("WARN", tag, msg)
    }

    fun e(tag: String, msg: String, throwable: Throwable? = null) {
        val fullMsg = if (throwable != null) {
            "$msg\n${throwable.stackTraceToString().take(2000)}"
        } else {
            msg
        }
        addEntry("ERROR", tag, fullMsg)
    }

    private fun addEntry(level: String, tag: String, msg: String) {
        val timestamp = dateFormat.format(Date())
        val trimmedMsg = if (msg.length > MAX_ENTRY_LENGTH) {
            msg.substring(0, MAX_ENTRY_LENGTH) + "...[truncated]"
        } else {
            msg
        }
        
        val safeMsg = trimmedMsg.replace("\n", "\\n").replace("\r", "\\r").replace("|", "ï½?)
        val line = "$timestamp|$level|$tag|$safeMsg"
        
        if (logQueue.size < MAX_QUEUE_SIZE) {
            logQueue.add(line)
        }
        
        val entry = LogEntry(timestamp, level, tag, trimmedMsg)
        _newEntry.value = entry
        
        scheduleFlush()
    }

    private fun scheduleFlush() {
        val now = System.currentTimeMillis()
        val lastFlush = lastFlushTime.get()
        if (now - lastFlush >= FLUSH_INTERVAL_MS) {
            if (flushScheduled.compareAndSet(false, true)) {
                try {
                    flushInternal()
                } finally {
                    flushScheduled.set(false)
                }
                lastFlushTime.set(System.currentTimeMillis())
            }
        }
    }

    @Synchronized
    private fun flushInternal() {
        val file = logFile ?: return
        if (logQueue.isEmpty()) return
        
        try {
            FileWriter(file, true).use { writer ->
                var line: String?
                while (logQueue.poll().also { line = it } != null) {
                    writer.appendLine(line!!)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("AGI_Logger", "Failed to flush logs", e)
        }
    }

    fun flushNow() {
        flushInternal()
        lastFlushTime.set(System.currentTimeMillis())
    }

    fun getRecentEntries(count: Int = 100): List<LogEntry> {
        flushNow()
        
        val file = logFile
        if (file == null || !file.exists()) {
            return emptyList()
        }
        
        return try {
            val fileLength = file.length()
            if (fileLength == 0L) return emptyList()
            
            val entries = java.util.ArrayDeque<LogEntry>(count)
            BufferedReader(FileReader(file)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    line?.let { ln ->
                        try {
                            val parts = ln.split("|", limit = 4)
                            if (parts.size >= 4) {
                                val entry = LogEntry(
                                    timestamp = parts[0],
                                    level = parts[1],
                                    tag = parts[2],
                                    message = parts[3].replace("\\n", "\n").replace("\\r", "\r").replace("ï½?, "|")
                                )
                                entries.addLast(entry)
                                if (entries.size > count) {
                                    entries.removeFirst()
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
            }
            
            entries.toList()
        } catch (e: Exception) {
            android.util.Log.e("AGI_Logger", "Failed to read log entries", e)
            emptyList()
        }
    }

    fun getRecentEntriesSafe(count: Int = 500): List<LogEntry> {
        return try {
            getRecentEntries(count)
        } catch (e: OutOfMemoryError) {
            android.util.Log.e("AGI_Logger", "OOM while reading logs, returning empty", e)
            emptyList()
        } catch (e: Exception) {
            android.util.Log.e("AGI_Logger", "Failed to read log entries", e)
            emptyList()
        }
    }

    fun getEntryCount(): Int {
        flushNow()
        
        val file = logFile
        if (file == null || !file.exists()) {
            return 0
        }
        
        return try {
            var count = 0
            val buffer = CharArray(8192)
            java.io.FileReader(file).use { reader ->
                while (true) {
                    val read = reader.read(buffer)
                    if (read <= 0) break
                    for (i in 0 until read) {
                        if (buffer[i] == '\n') count++
                    }
                }
            }
            count
        } catch (e: Exception) {
            0
        }
    }

    fun getLevelCounts(): Map<String, Int> {
        val counts = mutableMapOf("ERROR" to 0, "WARN" to 0, "INFO" to 0, "DEBUG" to 0)
        try {
            val entries = getRecentEntries(5000)
            entries.forEach { entry ->
                counts[entry.level] = (counts[entry.level] ?: 0) + 1
            }
        } catch (e: Exception) {
            android.util.Log.e("AGI_Logger", "Failed to count levels", e)
        }
        return counts
    }

    suspend fun exportToFile(context: Context): File? = withContext(Dispatchers.IO) {
        try {
            flushNow()
            
            val file = logFile
            if (file == null || !file.exists()) return@withContext null
            
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val exportFile = File(exportDir, "agi_log_$timestamp.txt")

            PrintWriter(FileWriter(exportFile)).use { writer ->
                writer.println("=== frankenAI Runtime Log Export ===")
                writer.println("Exported: ${dateFormat.format(Date())}")
                writer.println("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                writer.println("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                writer.println("=".repeat(50))
                writer.println()
                
                BufferedReader(FileReader(file)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        line?.let {
                            val parts = it.split("|", limit = 4)
                            if (parts.size >= 4) {
                                writer.println("${parts[0]} [${parts[1]}] ${parts[2]}: ${parts[3].replace("\\n", "\n").replace("ï½?, "|")}")
                            }
                        }
                    }
                }
            }

            try {
                saveToDownloads(context, "agi_log_$timestamp.txt", exportFile)
            } catch (_: Exception) {}

            exportFile
        } catch (e: Exception) {
            android.util.Log.e("AGI_Logger", "Failed to export log", e)
            null
        }
    }

    private fun saveToDownloads(context: Context, fileName: String, sourceFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    sourceFile.inputStream().copyTo(os)
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (downloadsDir.exists() || downloadsDir.mkdirs()) {
                sourceFile.copyTo(File(downloadsDir, fileName), overwrite = true)
            }
        }
    }

    fun clear() {
        try {
            logQueue.clear()
            logFile?.delete()
            logFile?.createNewFile()
        } catch (e: Exception) {
            android.util.Log.e("AGI_Logger", "Failed to clear log", e)
        }
    }
}
