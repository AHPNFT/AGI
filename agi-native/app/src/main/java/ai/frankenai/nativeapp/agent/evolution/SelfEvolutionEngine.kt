package ai.frankenai.nativeapp.agent.evolution

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object SelfEvolutionEngine {
    private const val TAG = "SelfEvolution"
    private const val BACKUP_DIR = "agi_backups"
    private const val DOWNLOAD_DIR = "agi_updates"

    data class EvolutionResult(
        val success: Boolean,
        val message: String,
        val backupPath: String? = null,
        val newApkPath: String? = null
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(600, TimeUnit.SECONDS)
        .build()

    private fun getProjectRoot(context: Context): File {
        val dataDir = context.filesDir.absolutePath
        val parts = dataDir.split("/")
        val baseIndex = parts.indexOf("data")
        return if (baseIndex >= 0 && parts.size > baseIndex + 3) {
            File("/${parts.subList(0, baseIndex + 3).joinToString("/")}/frankenAI/frankenAI-native/app/src/main")
        } else {
            File("/storage/emulated/0/frankenAI/frankenAI-native/app/src/main")
        }
    }

    private fun getProjectDir(context: Context): File {
        val projectRoot = getProjectRoot(context)
        return projectRoot.parentFile?.parentFile?.parentFile ?: File("/storage/emulated/0/frankenAI/frankenAI-native")
    }

    suspend fun backupSource(context: Context): EvolutionResult {
        return withContext(Dispatchers.IO) {
            try {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                val backupRoot = File(context.filesDir, BACKUP_DIR)
                if (!backupRoot.exists()) backupRoot.mkdirs()

                val backupDir = File(backupRoot, "backup_$timestamp")
                backupDir.mkdirs()

                val projectRoot = getProjectRoot(context)

                val sourceDirs = listOf(
                    "java/ai/frankenAI/nativeapp",
                    "res"
                )

                sourceDirs.forEach { dirName ->
                    val srcDir = File(projectRoot, dirName)
                    if (srcDir.exists()) {
                        val destDir = File(backupDir, dirName)
                        copyDirectory(srcDir, destDir)
                        Log.d(TAG, "Backed up $dirName")
                    }
                }

                val buildGradle = File(projectRoot.parentFile, "build.gradle.kts")
                if (buildGradle.exists()) {
                    buildGradle.copyTo(File(backupDir, "build.gradle.kts"), overwrite = true)
                }

                EvolutionResult(
                    success = true,
                    message = "Source backed up to ${backupDir.absolutePath}",
                    backupPath = backupDir.absolutePath
                )
            } catch (e: Exception) {
                Log.e(TAG, "Backup failed", e)
                EvolutionResult(success = false, message = "Backup failed: ${e.message}")
            }
        }
    }

    suspend fun editSourceFile(
        context: Context,
        filePath: String,
        searchStr: String,
        replaceStr: String
    ): EvolutionResult {
        return withContext(Dispatchers.IO) {
            try {
                val backupResult = backupSource(context)
                if (!backupResult.success) {
                    return@withContext EvolutionResult(
                        success = false,
                        message = "Backup failed before editing: ${backupResult.message}"
                    )
                }

                val projectRoot = getProjectRoot(context)
                val targetFile = File(projectRoot, filePath)

                if (!targetFile.exists()) {
                    return@withContext EvolutionResult(
                        success = false,
                        message = "File not found: $filePath"
                    )
                }

                val content = targetFile.readText()
                if (!content.contains(searchStr)) {
                    return@withContext EvolutionResult(
                        success = false,
                        message = "Search string not found in $filePath"
                    )
                }

                val newContent = content.replace(searchStr, replaceStr)
                targetFile.writeText(newContent)

                EvolutionResult(
                    success = true,
                    message = "File updated: $filePath",
                    backupPath = backupResult.backupPath
                )
            } catch (e: Exception) {
                Log.e(TAG, "Edit failed", e)
                EvolutionResult(success = false, message = "Edit failed: ${e.message}")
            }
        }
    }

    suspend fun downloadApk(context: Context, downloadUrl: String, onProgress: ((Float) -> Unit)? = null): EvolutionResult {
        return withContext(Dispatchers.IO) {
            try {
                val downloadDir = File(context.filesDir, DOWNLOAD_DIR)
                if (!downloadDir.exists()) downloadDir.mkdirs()

                val apkFile = File(downloadDir, "frankenAI-update.apk")

                val request = Request.Builder()
                    .url(downloadUrl)
                    .header("User-Agent", "frankenAI-App/2.7.1")
                    .header("Accept", "*/*")
                    .build()

                val response = client.newCall(request).execute()
                if (!response.isSuccessful) {
                    response.close()
                    return@withContext EvolutionResult(
                        success = false,
                        message = "Download failed: HTTP ${response.code}"
                    )
                }

                val contentLength = response.body?.contentLength() ?: -1
                val body = response.body ?: run {
                    response.close()
                    return@withContext EvolutionResult(
                        success = false,
                        message = "Empty response body"
                    )
                }

                val inputStream = body.byteStream()
                val outputStream = FileOutputStream(apkFile)

                try {
                    val buffer = ByteArray(8192)
                    var totalBytes = 0L
                    var bytesRead: Int

                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                        outputStream.write(buffer, 0, bytesRead)
                        totalBytes += bytesRead

                        if (contentLength > 0 && onProgress != null) {
                            val progress = totalBytes.toFloat() / contentLength.toFloat()
                            onProgress(progress.coerceIn(0f, 1f))
                        }
                    }

                    outputStream.flush()
                } finally {
                    outputStream.close()
                    inputStream.close()
                    response.close()
                }

                if (!apkFile.exists() || apkFile.length() == 0L) {
                    return@withContext EvolutionResult(
                        success = false,
                        message = "Downloaded APK is empty"
                    )
                }

                EvolutionResult(
                    success = true,
                    message = "APK downloaded successfully (${apkFile.length() / 1024 / 1024}MB)",
                    newApkPath = apkFile.absolutePath
                )
            } catch (e: Exception) {
                Log.e(TAG, "Download failed", e)
                EvolutionResult(success = false, message = "Download failed: ${e.message}")
            }
        }
    }

    suspend fun selfUpdate(context: Context, apkPath: String): EvolutionResult {
        return withContext(Dispatchers.IO) {
            try {
                val apkFile = File(apkPath)
                if (!apkFile.exists()) {
                    return@withContext EvolutionResult(
                        success = false,
                        message = "APK not found: $apkPath"
                    )
                }

                val apkUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        apkFile
                    )
                } else {
                    Uri.fromFile(apkFile)
                }

                val intent = Intent(Intent.ACTION_VIEW)
                intent.setDataAndType(apkUri, "application/vnd.android.package-archive")
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

                context.startActivity(intent)

                EvolutionResult(
                    success = true,
                    message = "Self-update initiated"
                )
            } catch (e: Exception) {
                Log.e(TAG, "Self-update failed", e)
                EvolutionResult(success = false, message = "Self-update failed: ${e.message}")
            }
        }
    }

    suspend fun checkForUpdates(context: Context, currentVersion: String, updateUrl: String): EvolutionResult {
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(updateUrl)
                    .header("User-Agent", "frankenAI-App/$currentVersion")
                    .build()

                val response = client.newCall(request).execute()
                if (!response.isSuccessful) {
                    response.close()
                    return@withContext EvolutionResult(
                        success = false,
                        message = "Check failed: HTTP ${response.code}"
                    )
                }

                val body = response.body?.string() ?: ""
                response.close()

                val json = org.json.JSONObject(body)
                val latestVersion = json.optString("version", currentVersion)
                val downloadUrl = json.optString("download_url", "")
                val releaseNotes = json.optString("release_notes", "")

                if (latestVersion == currentVersion) {
                    return@withContext EvolutionResult(
                        success = true,
                        message = "Already up to date"
                    )
                }

                EvolutionResult(
                    success = true,
                    message = "Update available: $latestVersion\n$releaseNotes",
                    newApkPath = downloadUrl
                )
            } catch (e: Exception) {
                Log.e(TAG, "Check for updates failed", e)
                EvolutionResult(success = false, message = "Check failed: ${e.message}")
            }
        }
    }

    private fun copyDirectory(src: File, dest: File) {
        if (src.isDirectory) {
            if (!dest.exists()) dest.mkdirs()
            src.listFiles()?.forEach { child ->
                copyDirectory(child, File(dest, child.name))
            }
        } else {
            src.copyTo(dest, overwrite = true)
        }
    }
}
