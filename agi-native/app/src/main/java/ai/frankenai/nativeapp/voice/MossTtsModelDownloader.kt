package ai.frankenai.nativeapp.voice

import android.content.Context
import android.os.Environment
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

object MossTtsModelDownloader {

    private const val TAG = "MossTtsModelDownloader"
    private const val MODEL_DIR_NAME = "moss_tts_nano"

    private const val BASE_URL = "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/main"
    private const val AUDIO_TOKENIZER_URL = "https://huggingface.co/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/main"

    private val TTS_FILES = listOf(
        "moss_tts_prefill.onnx",
        "moss_tts_decode_step.onnx",
        "moss_tts_local_decoder.onnx",
        "moss_tts_local_cached_step.onnx",
        "moss_tts_local_fixed_sampled_frame.onnx",
        "moss_tts_global_shared.data",
        "moss_tts_local_shared.data",
        "tokenizer.model"
    )

    private val AUDIO_TOKENIZER_FILES = listOf(
        "moss_audio_tokenizer_encode.onnx",
        "moss_audio_tokenizer_encode.data",
        "moss_audio_tokenizer_decode_full.onnx",
        "moss_audio_tokenizer_decode_step.onnx",
        "moss_audio_tokenizer_decode_shared.data"
    )

    val ALL_FILES: List<String> = TTS_FILES + AUDIO_TOKENIZER_FILES

    private fun getExternalModelDir(): File {
        return File(Environment.getExternalStorageDirectory(), "frankenAI/workspace/voice/tts/$MODEL_DIR_NAME")
    }

    private fun getInternalModelDir(context: Context): File {
        return File(context.filesDir, "voice/moss_tts_nano")
    }

    fun getModelDir(context: Context): File {
        val external = getExternalModelDir()
        if (external.exists() && areAllFilesPresent(external)) {
            return external
        }
        val internal = getInternalModelDir(context)
        if (internal.exists() && areAllFilesPresent(internal)) {
            return internal
        }
        return external
    }

    fun isModelDownloaded(context: Context): Boolean {
        val external = getExternalModelDir()
        if (external.exists() && areAllFilesPresent(external)) {
            return true
        }
        val internal = getInternalModelDir(context)
        if (internal.exists() && areAllFilesPresent(internal)) {
            return true
        }
        return false
    }

    fun areAllFilesPresent(dir: File): Boolean {
        if (!dir.exists()) return false
        return ALL_FILES.all { File(dir, it).exists() }
    }

    fun getModelSize(context: Context): Long {
        val modelDir = getModelDir(context)
        if (!modelDir.exists()) return 0L
        var totalSize = 0L
        modelDir.listFiles()?.forEach { file ->
            totalSize += file.length()
        }
        return totalSize
    }

    suspend fun downloadModels(context: Context, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val modelDir = getExternalModelDir()
        modelDir.mkdirs()

        val client = OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .build()

        val totalFiles = ALL_FILES.size
        var downloadedFiles = 0

        try {
            for (fileName in TTS_FILES) {
                val destFile = File(modelDir, fileName)
                if (destFile.exists()) {
                    downloadedFiles++
                    onProgress(downloadedFiles.toFloat() / totalFiles)
                    continue
                }
                val url = "$BASE_URL/$fileName"
                downloadFile(client, url, destFile)
                downloadedFiles++
                onProgress(downloadedFiles.toFloat() / totalFiles)
                Log.i(TAG, "Downloaded $fileName")
            }

            for (fileName in AUDIO_TOKENIZER_FILES) {
                val destFile = File(modelDir, fileName)
                if (destFile.exists()) {
                    downloadedFiles++
                    onProgress(downloadedFiles.toFloat() / totalFiles)
                    continue
                }
                val url = "$AUDIO_TOKENIZER_URL/$fileName"
                downloadFile(client, url, destFile)
                downloadedFiles++
                onProgress(downloadedFiles.toFloat() / totalFiles)
                Log.i(TAG, "Downloaded $fileName")
            }

            onProgress(1f)
            Log.i(TAG, "All models downloaded to ${modelDir.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "Download failed: ${e.message}", e)
            throw e
        }
    }

    private fun downloadFile(client: OkHttpClient, url: String, destFile: File) {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw Exception("Failed to download $url: ${response.code}")
            }
            val body = response.body ?: throw Exception("Empty response body")
            destFile.outputStream().use { fos ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (body.byteStream().read(buffer).also { bytesRead = it } != -1) {
                    fos.write(buffer, 0, bytesRead)
                }
            }
        }
    }

    fun deleteModels(context: Context) {
        val external = getExternalModelDir()
        if (external.exists()) external.deleteRecursively()
        val internal = getInternalModelDir(context)
        if (internal.exists()) internal.deleteRecursively()
    }

    fun importFromDirectory(sourceDir: File, context: Context): Boolean {
        if (!sourceDir.exists() || !sourceDir.isDirectory) return false
        if (!areAllFilesPresent(sourceDir)) return false

        val targetDir = getExternalModelDir()
        targetDir.mkdirs()

        sourceDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name in ALL_FILES) {
                file.copyTo(File(targetDir, file.name), overwrite = true)
            }
        }
        return areAllFilesPresent(targetDir)
    }
}
