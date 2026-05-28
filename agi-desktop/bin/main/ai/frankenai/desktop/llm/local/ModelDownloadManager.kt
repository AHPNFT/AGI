package ai.frankenai.desktop.llm.local

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class DesktopModelInfo(
    val id: String,
    val name: String,
    val description: String,
    val url: String,
    val mirrorUrl: String,
    val size: String,
    val sizeBytes: Long,
    val fileName: String,
    val fallbackUrls: List<String> = emptyList(),
    val minRamMB: Int = 0,
    val isGguf: Boolean = false,
    val isOllama: Boolean = false,
    val ollamaModelName: String = "",
    val category: String = "general"
)

data class DownloadState(
    val modelId: String = "",
    val progress: Float = -1f,
    val status: String = "",
    val speed: String = "",
    val downloadedSize: String = "",
    val isPaused: Boolean = false,
    val currentSource: Int = 0,
    val totalSources: Int = 0
)

class ModelDownloadManager(private val modelsDir: File) {

    private val TAG = "ModelDownloadManager"
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val downloadJobs = ConcurrentHashMap<String, Job>()
    private val _downloadStates = ConcurrentHashMap<String, MutableStateFlow<DownloadState>>()

    val modelsDirPath: String get() = modelsDir.absolutePath

    init {
        modelsDir.mkdirs()
    }

    fun getDownloadState(modelId: String): StateFlow<DownloadState> {
        return _downloadStates.getOrPut(modelId) { MutableStateFlow(DownloadState(modelId = modelId)) }.asStateFlow()
    }

    fun getInstalledModels(): List<File> {
        if (!modelsDir.exists()) return emptyList()
        return modelsDir.listFiles { f ->
            f.extension in listOf("gguf", "bin", "litertlm")
        }?.toList() ?: emptyList()
    }

    fun isModelInstalled(fileName: String): Boolean {
        return File(modelsDir, fileName).exists()
    }

    fun getInstalledModelFile(fileName: String): File? {
        val file = File(modelsDir, fileName)
        return if (file.exists()) file else null
    }

    fun deleteModel(fileName: String): Boolean {
        val file = File(modelsDir, fileName)
        return if (file.exists()) file.delete() else false
    }

    fun downloadModel(
        model: DesktopModelInfo,
        scope: CoroutineScope,
        useMirror: Boolean = true
    ) {
        cancelDownload(model.id)

        val stateFlow = _downloadStates.getOrPut(model.id) {
            MutableStateFlow(DownloadState(modelId = model.id))
        }
        stateFlow.value = DownloadState(modelId = model.id, progress = 0f, status = "Starting download...")

        val job = scope.launch(Dispatchers.IO) {
            try {
                if (model.isOllama) {
                    downloadViaOllama(model, stateFlow)
                } else {
                    downloadViaHttp(model, stateFlow, useMirror)
                }
            } catch (e: CancellationException) {
                stateFlow.value = stateFlow.value.copy(status = "Download cancelled", progress = -1f)
                RuntimeLogger.i(TAG, "Download cancelled: ${model.name}")
            } catch (e: Exception) {
                stateFlow.value = stateFlow.value.copy(
                    status = "Download failed: ${e.message}",
                    progress = -2f
                )
                RuntimeLogger.e(TAG, "Download failed: ${model.name} - ${e.message}")
            } finally {
                downloadJobs.remove(model.id)
            }
        }
        downloadJobs[model.id] = job
    }

    private suspend fun downloadViaOllama(
        model: DesktopModelInfo,
        stateFlow: MutableStateFlow<DownloadState>
    ) {
        stateFlow.value = stateFlow.value.copy(status = "Pulling via Ollama: ${model.ollamaModelName}")

        val ollamaEngine = LocalEngineManager.getOllamaEngine()
        val baseUrl = ollamaEngine.getOllamaUrl()

        val jsonBody = """{"name":"${model.ollamaModelName}","stream":true}"""
        val request = Request.Builder()
            .url("$baseUrl/api/pull")
            .post(jsonBody.toRequestBody("application/json".toMediaType()))
            .build()

        try {
            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                stateFlow.value = stateFlow.value.copy(
                    status = "Ollama pull failed: HTTP ${response.code}",
                    progress = -2f
                )
                return
            }

            val source = response.body?.source() ?: run {
                stateFlow.value = stateFlow.value.copy(status = "Empty response", progress = -2f)
                return
            }

            var lastStatus = ""
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (line.isBlank()) continue

                try {
                    val json = kotlinx.serialization.json.Json.parseToJsonElement(line).jsonObject
                    val status = json["status"]?.jsonPrimitive?.content ?: ""
                    if (status != lastStatus) {
                        lastStatus = status
                        stateFlow.value = stateFlow.value.copy(status = "Ollama: $status")
                    }

                    val completed = json["completed"]?.jsonPrimitive?.longOrNull ?: 0L
                    val total = json["total"]?.jsonPrimitive?.longOrNull ?: 0L
                    if (total > 0) {
                        val progress = (completed.toFloat() / total).coerceIn(0f, 1f)
                        stateFlow.value = stateFlow.value.copy(progress = progress)
                    }
                } catch (_: Exception) {}
            }

            stateFlow.value = stateFlow.value.copy(
                status = "Ollama pull complete: ${model.ollamaModelName}",
                progress = 1f
            )
            RuntimeLogger.i(TAG, "Ollama pull complete: ${model.ollamaModelName}")
        } catch (e: Exception) {
            stateFlow.value = stateFlow.value.copy(
                status = "Ollama pull failed: ${e.message}. Is Ollama running?",
                progress = -2f
            )
            RuntimeLogger.e(TAG, "Ollama pull failed: ${e.message}")
        }
    }

    private suspend fun downloadViaHttp(
        model: DesktopModelInfo,
        stateFlow: MutableStateFlow<DownloadState>,
        useMirror: Boolean
    ) {
        val targetFile = File(modelsDir, model.fileName)

        val urlList = mutableListOf<String>()
        if (useMirror) {
            urlList.add(model.mirrorUrl)
            urlList.add(model.url)
        } else {
            urlList.add(model.url)
            urlList.add(model.mirrorUrl)
        }
        model.fallbackUrls.forEach { url -> if (url !in urlList) urlList.add(url) }
        val uniqueUrls = urlList.distinct()

        stateFlow.value = stateFlow.value.copy(
            totalSources = uniqueUrls.size,
            status = "Downloading ${model.name} (${model.size})..."
        )

        var downloadSucceeded = false
        var lastError = ""

        for ((index, downloadUrl) in uniqueUrls.withIndex()) {
            if (!kotlinx.coroutines.currentCoroutineContext().isActive) return

            stateFlow.value = stateFlow.value.copy(
                currentSource = index,
                status = "Source ${index + 1}/${uniqueUrls.size}: Downloading..."
            )

            var existingSize = if (targetFile.exists()) targetFile.length() else 0L

            try {
                val requestBuilder = Request.Builder().url(downloadUrl)
                if (existingSize > 0) {
                    requestBuilder.header("Range", "bytes=$existingSize-")
                }

                val response = client.newCall(requestBuilder.build()).execute()
                val acceptRanges = response.header("Accept-Ranges")
                val supportsResume = acceptRanges == "bytes" || response.code == 206

                if (existingSize > 0 && !supportsResume && response.code == 200) {
                    targetFile.delete()
                    existingSize = 0L
                }

                if (!response.isSuccessful && response.code != 206) {
                    lastError = "HTTP ${response.code}"
                    RuntimeLogger.w(TAG, "Source ${index + 1} failed: $lastError")
                    response.close()
                    continue
                }

                val body = response.body
                if (body == null) {
                    lastError = "Empty body"
                    RuntimeLogger.w(TAG, "Source ${index + 1} failed: $lastError")
                    response.close()
                    continue
                }

                val contentLength = body.contentLength()
                val totalSize = if (response.code == 206) contentLength + existingSize else contentLength

                val outputStream = java.io.FileOutputStream(targetFile, existingSize > 0 && supportsResume)
                val source = body.source()
                var downloadedBytes = existingSize
                var lastProgress = -1f
                var lastSpeedCheckTime = System.currentTimeMillis()
                var lastSpeedCheckBytes = downloadedBytes

                while (!source.exhausted()) {
                    if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                        outputStream.close(); source.close(); response.close()
                        return
                    }

                    while (stateFlow.value.isPaused && kotlinx.coroutines.currentCoroutineContext().isActive) {
                        delay(100)
                    }

                    if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                        outputStream.close(); source.close(); response.close()
                        return
                    }

                    val segment = source.readByteArray(8192)
                    outputStream.write(segment)
                    outputStream.flush()
                    downloadedBytes += segment.size

                    if (totalSize > 0) {
                        val progress = (downloadedBytes.toFloat() / totalSize).coerceIn(0f, 1f)
                        if (progress - lastProgress > 0.01f) {
                            stateFlow.value = stateFlow.value.copy(progress = progress)
                            lastProgress = progress
                        }
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastSpeedCheckTime > 1000) {
                        val elapsedSec = (now - lastSpeedCheckTime) / 1000.0
                        val bytesDelta = downloadedBytes - lastSpeedCheckBytes
                        val speedBps = bytesDelta / elapsedSec
                        val speedStr = when {
                            speedBps > 1024 * 1024 -> String.format("%.1f MB/s", speedBps / (1024 * 1024))
                            speedBps > 1024 -> String.format("%.1f KB/s", speedBps / 1024)
                            else -> String.format("%d B/s", speedBps.toLong())
                        }
                        val sizeStr = when {
                            downloadedBytes > 1024 * 1024 * 1024 -> String.format("%.1f GB", downloadedBytes / (1024.0 * 1024 * 1024))
                            downloadedBytes > 1024 * 1024 -> String.format("%.1f MB", downloadedBytes / (1024.0 * 1024))
                            else -> String.format("%.1f KB", downloadedBytes / 1024.0)
                        }
                        stateFlow.value = stateFlow.value.copy(speed = speedStr, downloadedSize = sizeStr)
                        lastSpeedCheckTime = now
                        lastSpeedCheckBytes = downloadedBytes
                    }
                }

                outputStream.close(); source.close(); response.close()
                downloadSucceeded = true
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e.message ?: "Unknown error"
                RuntimeLogger.w(TAG, "Source ${index + 1} failed: $lastError")
                continue
            }
        }

        if (downloadSucceeded) {
            stateFlow.value = stateFlow.value.copy(
                progress = 1f,
                status = "Download complete: ${model.name}",
                speed = "",
                downloadedSize = ""
            )
            RuntimeLogger.i(TAG, "Download complete: ${model.name}")
        } else {
            stateFlow.value = stateFlow.value.copy(
                progress = -2f,
                status = "Download failed: $lastError"
            )
            RuntimeLogger.e(TAG, "All sources failed for ${model.name}: $lastError")
        }
    }

    fun pauseDownload(modelId: String) {
        _downloadStates[modelId]?.let { flow ->
            flow.value = flow.value.copy(isPaused = true, status = "Download paused")
        }
    }

    fun resumeDownload(modelId: String) {
        _downloadStates[modelId]?.let { flow ->
            flow.value = flow.value.copy(isPaused = false, status = "Download resumed")
        }
    }

    fun cancelDownload(modelId: String) {
        downloadJobs[modelId]?.cancel()
        downloadJobs.remove(modelId)
        _downloadStates[modelId]?.let { flow ->
            flow.value = DownloadState(modelId = modelId)
        }
    }

    fun getAvailableDownloadModels(): List<DesktopModelInfo> = AVAILABLE_DESKTOP_MODELS

    companion object {
        val AVAILABLE_DESKTOP_MODELS = listOf(
            DesktopModelInfo(
                id = "qwen25-1.5b-q4km",
                name = "Qwen 2.5 1.5B Instruct (Q4_K_M)",
                description = "Small but capable instruction model, great for basic tasks",
                url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
                mirrorUrl = "https://hf-mirror.com/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
                size = "~0.9GB",
                sizeBytes = 939_000_000L,
                fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
                fallbackUrls = listOf(
                    "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf?download=true",
                    "https://hf-mirror.com/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf?download=true"
                ),
                minRamMB = 2048,
                isGguf = true,
                category = "small"
            ),
            DesktopModelInfo(
                id = "qwen25-1.5b-q2k",
                name = "Qwen 2.5 1.5B Instruct (Q2_K)",
                description = "Smallest quantization, minimal RAM requirements",
                url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q2_k.gguf",
                mirrorUrl = "https://hf-mirror.com/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q2_k.gguf",
                size = "~0.5GB",
                sizeBytes = 539_000_000L,
                fileName = "qwen2.5-1.5b-instruct-q2_k.gguf",
                fallbackUrls = listOf(
                    "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q2_k.gguf?download=true",
                    "https://hf-mirror.com/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q2_k.gguf?download=true"
                ),
                minRamMB = 1024,
                isGguf = true,
                category = "small"
            ),
            DesktopModelInfo(
                id = "bitnet-2b",
                name = "BitNet b1.58 2B 4T",
                description = "Microsoft 1-bit LLM, extremely efficient inference",
                url = "https://huggingface.co/microsoft/BitNet-b1.58-2B-4T-gguf/resolve/main/ggml-model-i2_s.gguf",
                mirrorUrl = "https://hf-mirror.com/microsoft/BitNet-b1.58-2B-4T-gguf/resolve/main/ggml-model-i2_s.gguf",
                size = "~0.4GB",
                sizeBytes = 427_000_000L,
                fileName = "bitnet-b1.58-2B-4T.gguf",
                fallbackUrls = listOf(
                    "https://huggingface.co/microsoft/BitNet-b1.58-2B-4T-gguf/resolve/main/ggml-model-i2_s.gguf?download=true",
                    "https://hf-mirror.com/microsoft/BitNet-b1.58-2B-4T-gguf/resolve/main/ggml-model-i2_s.gguf?download=true"
                ),
                minRamMB = 2048,
                isGguf = true,
                category = "small"
            ),
            DesktopModelInfo(
                id = "qwen25-3b-q4km",
                name = "Qwen 2.5 3B Instruct (Q4_K_M)",
                description = "Good balance of size and capability",
                url = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
                mirrorUrl = "https://hf-mirror.com/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
                size = "~1.8GB",
                sizeBytes = 1_893_000_000L,
                fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
                fallbackUrls = listOf(
                    "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf?download=true",
                    "https://hf-mirror.com/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf?download=true"
                ),
                minRamMB = 4096,
                isGguf = true,
                category = "medium"
            ),
            DesktopModelInfo(
                id = "qwen25vl-3b-q4km",
                name = "Qwen 2.5 VL 3B (Q4_K_M)",
                description = "Vision-language model, supports image understanding",
                url = "https://huggingface.co/ggml-org/Qwen2.5-VL-3B-Instruct-GGUF/resolve/main/Qwen-Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf",
                mirrorUrl = "https://hf-mirror.com/ggml-org/Qwen2.5-VL-3B-Instruct-GGUF/resolve/main/Qwen-Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf",
                size = "~2.0GB",
                sizeBytes = 2_100_000_000L,
                fileName = "Qwen-Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf",
                fallbackUrls = listOf(
                    "https://huggingface.co/ggml-org/Qwen2.5-VL-3B-Instruct-GGUF/resolve/main/Qwen-Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf?download=true",
                    "https://hf-mirror.com/ggml-org/Qwen2.5-VL-3B-Instruct-GGUF/resolve/main/Qwen-Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf?download=true"
                ),
                minRamMB = 4096,
                isGguf = true,
                category = "vl"
            ),
            DesktopModelInfo(
                id = "minicpmv-4",
                name = "MiniCPM-V 4 (Q4_K_M)",
                description = "Efficient vision-language model by OpenBMB",
                url = "https://huggingface.co/openbmb/MiniCPM-V-4-gguf/resolve/main/Model-3.6B-Q4_K_M.gguf",
                mirrorUrl = "https://hf-mirror.com/openbmb/MiniCPM-V-4-gguf/resolve/main/Model-3.6B-Q4_K_M.gguf",
                size = "~2.2GB",
                sizeBytes = 2_300_000_000L,
                fileName = "Model-3.6B-Q4_K_M.gguf",
                fallbackUrls = listOf(
                    "https://huggingface.co/openbmb/MiniCPM-V-4-gguf/resolve/main/Model-3.6B-Q4_K_M.gguf?download=true",
                    "https://hf-mirror.com/openbmb/MiniCPM-V-4-gguf/resolve/main/Model-3.6B-Q4_K_M.gguf?download=true"
                ),
                minRamMB = 4096,
                isGguf = true,
                category = "vl"
            ),
            DesktopModelInfo(
                id = "qwen25-7b-q4km",
                name = "Qwen 2.5 7B Instruct (Q4_K_M)",
                description = "Strong general-purpose model, recommended for most tasks",
                url = "https://huggingface.co/Qwen/Qwen2.5-7B-Instruct-GGUF/resolve/main/qwen2.5-7b-instruct-q4_k_m.gguf",
                mirrorUrl = "https://hf-mirror.com/Qwen/Qwen2.5-7B-Instruct-GGUF/resolve/main/qwen2.5-7b-instruct-q4_k_m.gguf",
                size = "~4.4GB",
                sizeBytes = 4_700_000_000L,
                fileName = "qwen2.5-7b-instruct-q4_k_m.gguf",
                fallbackUrls = listOf(
                    "https://huggingface.co/Qwen/Qwen2.5-7B-Instruct-GGUF/resolve/main/qwen2.5-7b-instruct-q4_k_m.gguf?download=true",
                    "https://hf-mirror.com/Qwen/Qwen2.5-7B-Instruct-GGUF/resolve/main/qwen2.5-7b-instruct-q4_k_m.gguf?download=true"
                ),
                minRamMB = 8192,
                isGguf = true,
                category = "medium"
            ),
            DesktopModelInfo(
                id = "llama32-3b-q4km",
                name = "Llama 3.2 3B Instruct (Q4_K_M)",
                description = "Meta Llama 3.2 3B, good for conversation and reasoning",
                url = "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf",
                mirrorUrl = "https://hf-mirror.com/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf",
                size = "~2.0GB",
                sizeBytes = 2_020_000_000L,
                fileName = "Llama-3.2-3B-Instruct-Q4_K_M.gguf",
                fallbackUrls = listOf(
                    "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf?download=true",
                    "https://hf-mirror.com/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf?download=true"
                ),
                minRamMB = 4096,
                isGguf = true,
                category = "medium"
            ),
            DesktopModelInfo(
                id = "phi4-mini-q4km",
                name = "Phi-4 Mini Instruct (Q4_K_M)",
                description = "Microsoft Phi-4 Mini, efficient reasoning model",
                url = "https://huggingface.co/bartowski/Phi-4-mini-instruct-GGUF/resolve/main/Phi-4-mini-instruct-Q4_K_M.gguf",
                mirrorUrl = "https://hf-mirror.com/bartowski/Phi-4-mini-instruct-GGUF/resolve/main/Phi-4-mini-instruct-Q4_K_M.gguf",
                size = "~2.4GB",
                sizeBytes = 2_500_000_000L,
                fileName = "Phi-4-mini-instruct-Q4_K_M.gguf",
                fallbackUrls = listOf(
                    "https://huggingface.co/bartowski/Phi-4-mini-instruct-GGUF/resolve/main/Phi-4-mini-instruct-Q4_K_M.gguf?download=true",
                    "https://hf-mirror.com/bartowski/Phi-4-mini-instruct-GGUF/resolve/main/Phi-4-mini-instruct-Q4_K_M.gguf?download=true"
                ),
                minRamMB = 4096,
                isGguf = true,
                category = "medium"
            ),
            DesktopModelInfo(
                id = "ollama-qwen25-1.5b",
                name = "Qwen 2.5 1.5B (Ollama)",
                description = "Pull via Ollama - auto managed, no manual GGUF needed",
                url = "",
                mirrorUrl = "",
                size = "~0.9GB",
                sizeBytes = 0L,
                fileName = "",
                minRamMB = 2048,
                isOllama = true,
                ollamaModelName = "qwen2.5:1.5b",
                category = "ollama"
            ),
            DesktopModelInfo(
                id = "ollama-qwen25-3b",
                name = "Qwen 2.5 3B (Ollama)",
                description = "Pull via Ollama - good balance of speed and quality",
                url = "",
                mirrorUrl = "",
                size = "~1.9GB",
                sizeBytes = 0L,
                fileName = "",
                minRamMB = 4096,
                isOllama = true,
                ollamaModelName = "qwen2.5:3b",
                category = "ollama"
            ),
            DesktopModelInfo(
                id = "ollama-qwen25-7b",
                name = "Qwen 2.5 7B (Ollama)",
                description = "Pull via Ollama - recommended for most tasks",
                url = "",
                mirrorUrl = "",
                size = "~4.7GB",
                sizeBytes = 0L,
                fileName = "",
                minRamMB = 8192,
                isOllama = true,
                ollamaModelName = "qwen2.5:7b",
                category = "ollama"
            ),
            DesktopModelInfo(
                id = "ollama-llama32-3b",
                name = "Llama 3.2 3B (Ollama)",
                description = "Pull via Ollama - Meta Llama 3.2 lightweight",
                url = "",
                mirrorUrl = "",
                size = "~2.0GB",
                sizeBytes = 0L,
                fileName = "",
                minRamMB = 4096,
                isOllama = true,
                ollamaModelName = "llama3.2:3b",
                category = "ollama"
            ),
            DesktopModelInfo(
                id = "ollama-llama32-1b",
                name = "Llama 3.2 1B (Ollama)",
                description = "Pull via Ollama - smallest Llama model",
                url = "",
                mirrorUrl = "",
                size = "~1.3GB",
                sizeBytes = 0L,
                fileName = "",
                minRamMB = 2048,
                isOllama = true,
                ollamaModelName = "llama3.2:1b",
                category = "ollama"
            ),
            DesktopModelInfo(
                id = "ollama-gemma3-4b",
                name = "Gemma 3 4B (Ollama)",
                description = "Pull via Ollama - Google Gemma 3, multimodal capable",
                url = "",
                mirrorUrl = "",
                size = "~3.3GB",
                sizeBytes = 0L,
                fileName = "",
                minRamMB = 6144,
                isOllama = true,
                ollamaModelName = "gemma3:4b",
                category = "ollama"
            ),
            DesktopModelInfo(
                id = "ollama-phi4-mini",
                name = "Phi-4 Mini (Ollama)",
                description = "Pull via Ollama - Microsoft Phi-4 Mini, efficient reasoning",
                url = "",
                mirrorUrl = "",
                size = "~2.5GB",
                sizeBytes = 0L,
                fileName = "",
                minRamMB = 4096,
                isOllama = true,
                ollamaModelName = "phi4-mini",
                category = "ollama"
            ),
            DesktopModelInfo(
                id = "ollama-mistral-7b",
                name = "Mistral 7B (Ollama)",
                description = "Pull via Ollama - Mistral 7B, strong general model",
                url = "",
                mirrorUrl = "",
                size = "~4.1GB",
                sizeBytes = 0L,
                fileName = "",
                minRamMB = 8192,
                isOllama = true,
                ollamaModelName = "mistral:7b",
                category = "ollama"
            ),
            DesktopModelInfo(
                id = "ollama-deepseek-r1-7b",
                name = "DeepSeek R1 7B (Ollama)",
                description = "Pull via Ollama - DeepSeek R1 distilled, strong reasoning",
                url = "",
                mirrorUrl = "",
                size = "~4.7GB",
                sizeBytes = 0L,
                fileName = "",
                minRamMB = 8192,
                isOllama = true,
                ollamaModelName = "deepseek-r1:7b",
                category = "ollama"
            )
        )
    }
}
