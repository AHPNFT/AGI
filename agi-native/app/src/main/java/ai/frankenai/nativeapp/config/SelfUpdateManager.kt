package ai.frankenai.nativeapp.config

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object SelfUpdateManager {
    private const val TAG = "SelfUpdateManager"
    private const val GITHUB_REPO = "nicepkg/aide"
    private const val UPDATE_CHECK_URL = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"

    data class UpdateInfo(
        val versionName: String,
        val versionCode: Int,
        val downloadUrl: String,
        val releaseNotes: String,
        val fileSize: Long,
        val publishedAt: String
    )

    data class UpdateStatus(
        val currentVersion: String,
        val latestVersion: String,
        val updateAvailable: Boolean,
        val updateInfo: UpdateInfo? = null
    )

    suspend fun checkForUpdate(context: Context): UpdateStatus {
        return withContext(Dispatchers.IO) {
            try {
                val currentVersion = getCurrentVersion(context)
                val connection = URL(UPDATE_CHECK_URL).openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.setRequestProperty("Accept", "application/vnd.github.v3+json")
                connection.connectTimeout = 15000
                connection.readTimeout = 15000

                val responseCode = connection.responseCode
                if (responseCode != 200) {
                    Log.w(TAG, "Update check failed: HTTP $responseCode")
                    return@withContext UpdateStatus(currentVersion, currentVersion, false)
                }

                val response = connection.inputStream.bufferedReader().readText()
                val json = JSONObject(response)

                val tagName = json.optString("tag_name", "").removePrefix("v")
                val assets = json.optJSONArray("assets") ?: JSONArray()

                var apkUrl = ""
                var apkSize = 0L
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk")) {
                        apkUrl = asset.optString("browser_download_url", "")
                        apkSize = asset.optLong("size", 0)
                        break
                    }
                }

                val releaseNotes = json.optString("body", "")
                val publishedAt = json.optString("published_at", "")

                val updateInfo = UpdateInfo(
                    versionName = tagName,
                    versionCode = parseVersionCode(tagName),
                    downloadUrl = apkUrl,
                    releaseNotes = releaseNotes,
                    fileSize = apkSize,
                    publishedAt = publishedAt
                )

                val updateAvailable = tagName != currentVersion && tagName.isNotEmpty()

                UpdateStatus(
                    currentVersion = currentVersion,
                    latestVersion = tagName,
                    updateAvailable = updateAvailable,
                    updateInfo = if (updateAvailable) updateInfo else null
                )
            } catch (e: Exception) {
                Log.e(TAG, "Update check failed", e)
                val currentVersion = getCurrentVersion(context)
                UpdateStatus(currentVersion, currentVersion, false)
            }
        }
    }

    suspend fun downloadUpdate(
        context: Context,
        updateInfo: UpdateInfo,
        onProgress: (Float) -> Unit = {}
    ): File? {
        return withContext(Dispatchers.IO) {
            try {
                val url = URL(updateInfo.downloadUrl)
                val connection = url.openConnection() as HttpURLConnection
                connection.connectTimeout = 30000
                connection.readTimeout = 30000

                val totalSize = connection.contentLength.toLong()
                val updateDir = File(context.cacheDir, "updates")
                if (!updateDir.exists()) updateDir.mkdirs()

                val apkFile = File(updateDir, "agi_update_${updateInfo.versionName}.apk")
                var bytesRead = 0L

                connection.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(8192)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            bytesRead += read
                            if (totalSize > 0) {
                                onProgress(bytesRead.toFloat() / totalSize)
                            }
                        }
                    }
                }

                Log.i(TAG, "Update downloaded: ${apkFile.absolutePath}")
                apkFile
            } catch (e: Exception) {
                Log.e(TAG, "Download failed", e)
                null
            }
        }
    }

    fun installUpdate(context: Context, apkFile: File) {
        val uri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
        } else {
            Uri.fromFile(apkFile)
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun getCurrentVersion(context: Context): String {
        return try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            pi.versionName ?: "0.0.0"
        } catch (e: Exception) {
            "0.0.0"
        }
    }

    private fun parseVersionCode(versionName: String): Int {
        return try {
            val parts = versionName.split(".")
            var code = 0
            val maxIndex = minOf(parts.size, 3)
            for (i in 0 until maxIndex) {
                code = code * 100 + (parts[i].toIntOrNull() ?: 0)
            }
            code
        } catch (e: Exception) {
            0
        }
    }
}
