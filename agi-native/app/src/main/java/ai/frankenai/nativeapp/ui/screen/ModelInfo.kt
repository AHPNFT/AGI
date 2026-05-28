package ai.frankenai.nativeapp.ui.screen

import ai.frankenai.nativeapp.R

/**
 * 可下载模型的信息数据�?
 *
 * 包含模型的下载地址、文件信息和运行需求等元数据�?
 * 用于模型列表展示、下载管理和内存需求检查�?
 *
 * 下载源优先级：url/mirrorUrl（用户选择�?> fallbackUrls（自动降级）
 *
 * @property nameResId      模型名称的字符串资源ID
 * @property descriptionResId 模型描述的字符串资源ID
 * @property url            主下载地址（HuggingFace官方�?
 * @property mirrorUrl      镜像下载地址（hf-mirror.com，中国用户友好）
 * @property size           模型文件大小（人类可读字符串，如"~0.4GB"�?
 * @property fileName       本地保存的文件名
 * @property fallbackUrls   备用下载地址列表（带?download=true参数的直链）
 * @property minRamMB       运行该模型所需的最低内存（MB），0表示未指�?
 */
data class ModelInfo(
    val nameResId: Int,
    val descriptionResId: Int,
    val url: String,
    val mirrorUrl: String,
    val size: String,
    val fileName: String,
    val fallbackUrls: List<String> = emptyList(),
    val minRamMB: Int = 0,
    val isGguf: Boolean = false,
    val isComingSoon: Boolean = false
)

/**
 * 可用模型列表
 *
 * 按模型大小从小到大排列。每个模型提供：
 * - HuggingFace官方源和hf-mirror镜像�?
 * - 备用直链（带?download=true参数�?
 * - 最低内存需求（minRamMB�?
 *
 * 模型格式说明�?
 * - .gguf: 通用格式，通过llama.cpp加载，支持mmap内存映射
 * - .litertlm: LiteRT格式，通过Google MediaPipe加载
 */
val AVAILABLE_MODELS = listOf(
    ModelInfo(
        nameResId = R.string.model_gemma4_e2b_name,
        descriptionResId = R.string.model_gemma4_e2b_desc,
        url = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
        mirrorUrl = "https://hf-mirror.com/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
        size = "~2.6GB",
        fileName = "gemma-4-E2B-it.litertlm",
        fallbackUrls = listOf(
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm?download=true",
            "https://hf-mirror.com/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm?download=true"
        ),
        minRamMB = 4096
    ),
    ModelInfo(
        nameResId = R.string.model_gemma4_e4b_name,
        descriptionResId = R.string.model_gemma4_e4b_desc,
        url = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
        mirrorUrl = "https://hf-mirror.com/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
        size = "~3.7GB",
        fileName = "gemma-4-E4B-it.litertlm",
        fallbackUrls = listOf(
            "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm?download=true",
            "https://hf-mirror.com/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm?download=true"
        ),
        minRamMB = 6144
    ),
    ModelInfo(
        nameResId = R.string.model_gemma4_e12b_name,
        descriptionResId = R.string.model_gemma4_e12b_desc,
        url = "https://huggingface.co/litert-community/gemma-4-E12B-it-litert-lm/resolve/main/gemma-4-E12B-it.litertlm",
        mirrorUrl = "https://hf-mirror.com/litert-community/gemma-4-E12B-it-litert-lm/resolve/main/gemma-4-E12B-it.litertlm",
        size = "~8.5GB",
        fileName = "gemma-4-E12B-it.litertlm",
        fallbackUrls = listOf(
            "https://huggingface.co/litert-community/gemma-4-E12B-it-litert-lm/resolve/main/gemma-4-E12B-it.litertlm?download=true",
            "https://hf-mirror.com/litert-community/gemma-4-E12B-it-litert-lm/resolve/main/gemma-4-E12B-it.litertlm?download=true"
        ),
        minRamMB = 12288
    ),
    ModelInfo(
        nameResId = R.string.model_gemma4_e27b_name,
        descriptionResId = R.string.model_gemma4_e27b_desc,
        url = "https://huggingface.co/litert-community/gemma-4-E27B-it-litert-lm/resolve/main/gemma-4-E27B-it.litertlm",
        mirrorUrl = "https://hf-mirror.com/litert-community/gemma-4-E27B-it-litert-lm/resolve/main/gemma-4-E27B-it.litertlm",
        size = "~16GB",
        fileName = "gemma-4-E27B-it.litertlm",
        fallbackUrls = listOf(
            "https://huggingface.co/litert-community/gemma-4-E27B-it-litert-lm/resolve/main/gemma-4-E27B-it.litertlm?download=true",
            "https://hf-mirror.com/litert-community/gemma-4-E27B-it-litert-lm/resolve/main/gemma-4-E27B-it.litertlm?download=true"
        ),
        minRamMB = 20480
    ),
    ModelInfo(
        nameResId = R.string.model_qwen25_1b_name,
        descriptionResId = R.string.model_qwen25_1b_desc,
        url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
        mirrorUrl = "https://hf-mirror.com/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
        size = "~0.9GB",
        fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
        fallbackUrls = listOf(
            "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf?download=true",
            "https://hf-mirror.com/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf?download=true"
        ),
        minRamMB = 1536,
        isGguf = true
    ),
    ModelInfo(
        nameResId = R.string.model_bitnet_name,
        descriptionResId = R.string.model_bitnet_desc,
        url = "https://huggingface.co/microsoft/BitNet-b1.58-2B-4T-gguf/resolve/main/ggml-model-i2_s.gguf",
        mirrorUrl = "https://hf-mirror.com/microsoft/BitNet-b1.58-2B-4T-gguf/resolve/main/ggml-model-i2_s.gguf",
        size = "~0.4GB",
        fileName = "bitnet-b1.58-2B-4T.gguf",
        fallbackUrls = listOf(
            "https://huggingface.co/microsoft/BitNet-b1.58-2B-4T-gguf/resolve/main/ggml-model-i2_s.gguf?download=true",
            "https://hf-mirror.com/microsoft/BitNet-b1.58-2B-4T-gguf/resolve/main/ggml-model-i2_s.gguf?download=true"
        ),
        minRamMB = 2048,
        isGguf = true
    ),
    ModelInfo(
        nameResId = R.string.model_qwen25_3b_name,
        descriptionResId = R.string.model_qwen25_3b_desc,
        url = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
        mirrorUrl = "https://hf-mirror.com/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
        size = "~1.8GB",
        fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
        fallbackUrls = listOf(
            "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf?download=true",
            "https://hf-mirror.com/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf?download=true"
        ),
        minRamMB = 3072,
        isGguf = true
    ),
    ModelInfo(
        nameResId = R.string.model_qwen25_1b_q4_name,
        descriptionResId = R.string.model_qwen25_1b_q4_desc,
        url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q2_k.gguf",
        mirrorUrl = "https://hf-mirror.com/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q2_k.gguf",
        size = "~0.5GB",
        fileName = "qwen2.5-1.5b-instruct-q2_k.gguf",
        fallbackUrls = listOf(
            "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q2_k.gguf?download=true",
            "https://hf-mirror.com/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q2_k.gguf?download=true"
        ),
        minRamMB = 1024,
        isGguf = true
    ),
    ModelInfo(
        nameResId = R.string.model_qwen25vl_3b_name,
        descriptionResId = R.string.model_qwen25vl_3b_desc,
        url = "https://huggingface.co/ggml-org/Qwen2.5-VL-3B-Instruct-GGUF/resolve/main/Qwen-Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf",
        mirrorUrl = "https://hf-mirror.com/ggml-org/Qwen2.5-VL-3B-Instruct-GGUF/resolve/main/Qwen-Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf",
        size = "~2.0GB",
        fileName = "Qwen-Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf",
        fallbackUrls = listOf(
            "https://huggingface.co/ggml-org/Qwen2.5-VL-3B-Instruct-GGUF/resolve/main/Qwen-Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf?download=true",
            "https://hf-mirror.com/ggml-org/Qwen2.5-VL-3B-Instruct-GGUF/resolve/main/Qwen-Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf?download=true"
        ),
        minRamMB = 4096,
        isGguf = true
    ),
    ModelInfo(
        nameResId = R.string.model_minicpmv_4_name,
        descriptionResId = R.string.model_minicpmv_4_desc,
        url = "https://huggingface.co/openbmb/MiniCPM-V-4-gguf/resolve/main/Model-3.6B-Q4_K_M.gguf",
        mirrorUrl = "https://hf-mirror.com/openbmb/MiniCPM-V-4-gguf/resolve/main/Model-3.6B-Q4_K_M.gguf",
        size = "~2.2GB",
        fileName = "Model-3.6B-Q4_K_M.gguf",
        fallbackUrls = listOf(
            "https://huggingface.co/openbmb/MiniCPM-V-4-gguf/resolve/main/Model-3.6B-Q4_K_M.gguf?download=true",
            "https://hf-mirror.com/openbmb/MiniCPM-V-4-gguf/resolve/main/Model-3.6B-Q4_K_M.gguf?download=true"
        ),
        minRamMB = 4096,
        isGguf = true
    ),
    ModelInfo(
        nameResId = R.string.model_minicpmv_45_name,
        descriptionResId = R.string.model_minicpmv_45_desc,
        url = "https://huggingface.co/openbmb/MiniCPM-V-4_5-GGUF/resolve/main/MiniCPM-V-4_5-Q4_K_M.gguf",
        mirrorUrl = "https://hf-mirror.com/openbmb/MiniCPM-V-4_5-GGUF/resolve/main/MiniCPM-V-4_5-Q4_K_M.gguf",
        size = "~5.0GB",
        fileName = "MiniCPM-V-4_5-Q4_K_M.gguf",
        fallbackUrls = listOf(
            "https://huggingface.co/openbmb/MiniCPM-V-4_5-GGUF/resolve/main/MiniCPM-V-4_5-Q4_K_M.gguf?download=true",
            "https://hf-mirror.com/openbmb/MiniCPM-V-4_5-GGUF/resolve/main/MiniCPM-V-4_5-Q4_K_M.gguf?download=true"
        ),
        minRamMB = 8192,
        isGguf = true
    )
)

val GEMMA_MODELS = AVAILABLE_MODELS.filter { !it.isGguf }
val GGUF_MODELS = AVAILABLE_MODELS.filter { it.isGguf }
