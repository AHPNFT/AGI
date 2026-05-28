package ai.frankenai.nativeapp.config

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object BackupManager {
    private const val TAG = "BackupManager"
    private const val BACKUP_DIR = "backups"
    private const val BACKUP_EXTENSION = ".agibak"

    data class BackupInfo(
        val fileName: String,
        val fileSize: Long,
        val createdAt: Long,
        val description: String
    )

    fun getBackupDir(context: Context): File {
        val dir = File(context.filesDir, BACKUP_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun createBackup(context: Context, description: String = ""): File? {
        return withContext(Dispatchers.IO) {
            try {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fileName = "agi_backup_${timestamp}$BACKUP_EXTENSION"
                val backupFile = File(getBackupDir(context), fileName)

                ZipOutputStream(FileOutputStream(backupFile)).use { zipOut ->
                    val manifest = JSONObject().apply {
                        put("version", 1)
                        put("timestamp", System.currentTimeMillis())
                        put("description", description)
                        put("appVersion", getAppVersion(context))
                        put("androidVersion", Build.VERSION.SDK_INT)
                    }
                    addEntry(zipOut, "manifest.json", manifest.toString())

                    val prefsDir = File(context.filesDir.parentFile, "shared_prefs")
                    if (prefsDir.exists()) {
                        prefsDir.listFiles()?.forEach { prefFile ->
                            if (prefFile.name.endsWith(".xml")) {
                                addEntry(zipOut, "prefs/${prefFile.name}", prefFile.readText())
                            }
                        }
                    }

                    val configFiles = listOf("config.json", "agent_config.json", "model_config.json")
                    configFiles.forEach { name ->
                        val f = File(context.filesDir, name)
                        if (f.exists()) {
                            addEntry(zipOut, "config/$name", f.readText())
                        }
                    }

                    val skillsDir = File(context.filesDir, "skills")
                    if (skillsDir.exists()) {
                        addDirectoryToZip(zipOut, skillsDir, "skills/")
                    }

                    val channelsDir = File(context.filesDir, "channels")
                    if (channelsDir.exists()) {
                        addDirectoryToZip(zipOut, channelsDir, "channels/")
                    }

                    val snapshotsDir = File(context.filesDir, "config_snapshots")
                    if (snapshotsDir.exists()) {
                        addDirectoryToZip(zipOut, snapshotsDir, "snapshots/")
                    }

                    val chatHistoryDir = File(context.filesDir, "chat_history")
                    if (chatHistoryDir.exists()) {
                        addDirectoryToZip(zipOut, chatHistoryDir, "chat_history/")
                    }
                }

                Log.i(TAG, "Backup created: ${backupFile.absolutePath}")
                backupFile
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create backup", e)
                null
            }
        }
    }

    suspend fun restoreBackup(context: Context, backupFile: File): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                ZipInputStream(FileInputStream(backupFile)).use { zipIn ->
                    var entry = zipIn.nextEntry
                    while (entry != null) {
                        val content = zipIn.readBytes().toString(Charsets.UTF_8)

                        when {
                            entry.name.startsWith("prefs/") -> {
                                val prefName = entry.name.removePrefix("prefs/")
                                val prefsDir = File(context.filesDir.parentFile, "shared_prefs")
                                File(prefsDir, prefName).writeText(content)
                            }
                            entry.name.startsWith("config/") -> {
                                val configName = entry.name.removePrefix("config/")
                                File(context.filesDir, configName).writeText(content)
                            }
                            entry.name.startsWith("skills/") -> {
                                writeFileFromZip(context, entry.name, content)
                            }
                            entry.name.startsWith("channels/") -> {
                                writeFileFromZip(context, entry.name, content)
                            }
                            entry.name.startsWith("snapshots/") -> {
                                writeFileFromZip(context, entry.name, content)
                            }
                            entry.name.startsWith("chat_history/") -> {
                                writeFileFromZip(context, entry.name, content)
                            }
                        }

                        zipIn.closeEntry()
                        entry = zipIn.nextEntry
                    }
                }

                Log.i(TAG, "Backup restored from: ${backupFile.absolutePath}")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore backup", e)
                false
            }
        }
    }

    fun listBackups(context: Context): List<BackupInfo> {
        val dir = getBackupDir(context)
        return dir.listFiles()
            ?.filter { it.name.endsWith(BACKUP_EXTENSION) }
            ?.map { file ->
                BackupInfo(
                    fileName = file.name,
                    fileSize = file.length(),
                    createdAt = file.lastModified(),
                    description = ""
                )
            }
            ?.sortedByDescending { it.createdAt }
            ?: emptyList()
    }

    fun deleteBackup(context: Context, fileName: String): Boolean {
        val file = File(getBackupDir(context), fileName)
        return file.delete()
    }

    fun shareBackup(context: Context, backupFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            backupFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Backup"))
    }

    private fun addEntry(zipOut: ZipOutputStream, name: String, content: String) {
        zipOut.putNextEntry(ZipEntry(name))
        zipOut.write(content.toByteArray())
        zipOut.closeEntry()
    }

    private fun addDirectoryToZip(zipOut: ZipOutputStream, dir: File, prefix: String) {
        dir.listFiles()?.forEach { file ->
            if (file.isDirectory) {
                addDirectoryToZip(zipOut, file, "$prefix${file.name}/")
            } else {
                addEntry(zipOut, "$prefix${file.name}", file.readText())
            }
        }
    }

    private fun writeFileFromZip(context: Context, entryName: String, content: String) {
        val parts = entryName.split("/", limit = 2)
        if (parts.size == 2) {
            val targetDir = File(context.filesDir, parts[0])
            if (!targetDir.exists()) targetDir.mkdirs()
            File(targetDir, parts[1]).writeText(content)
        }
    }

    private fun getAppVersion(context: Context): String {
        return try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            pi.versionName ?: "unknown"
        } catch (e: Exception) {
            "unknown"
        }
    }
}
