package ai.frankenai.nativeapp.voice

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.StateFlow

enum class VoiceLanguage(
    val code: String,
    val displayName: String,
    val nativeName: String,
    val sttModelId: String
) {
    ENGLISH("en", "English", "English", "sherpa-onnx-streaming-zipformer-en-2023-06-26"),
    CHINESE("zh", "Chinese", "中文", "sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20"),
    JAPANESE("ja", "Japanese", "日本�?, "sherpa-onnx-streaming-zipformer-ja-2023-06-26"),
    KOREAN("ko", "Korean", "한국�?, "sherpa-onnx-streaming-zipformer-ko-2023-06-26"),
    FRENCH("fr", "French", "Français", "sherpa-onnx-streaming-zipformer-fr-2023-06-26"),
    GERMAN("de", "German", "Deutsch", "sherpa-onnx-streaming-zipformer-de-2023-06-26"),
    SPANISH("es", "Spanish", "Español", "sherpa-onnx-streaming-zipformer-es-2023-06-26"),
    RUSSIAN("ru", "Russian", "Русский", "sherpa-onnx-streaming-zipformer-ru-2023-06-26"),
    PORTUGUESE("pt", "Portuguese", "Português", "sherpa-onnx-streaming-zipformer-pt-2023-06-26"),
    ARABIC("ar", "Arabic", "العربية", "sherpa-onnx-streaming-zipformer-ar-2023-06-26"),
    ITALIAN("it", "Italian", "Italiano", "sherpa-onnx-streaming-zipformer-it-2023-06-26"),
    DUTCH("nl", "Dutch", "Nederlands", "sherpa-onnx-streaming-zipformer-nl-2023-06-26"),
    VIETNAMESE("vi", "Vietnamese", "Tiếng Việt", "sherpa-onnx-streaming-zipformer-vi-2023-06-26"),
    THAI("th", "Thai", "ไท�?, "sherpa-onnx-streaming-zipformer-th-2023-06-26"),
    HINDI("hi", "Hindi", "हिन्दी", "sherpa-onnx-streaming-zipformer-hi-2023-06-26");

    companion object {
        fun fromCode(code: String): VoiceLanguage {
            val normalized = code.lowercase().substringBefore("-")
            return entries.find { it.code == normalized } ?: ENGLISH
        }

        fun fromSystemLocale(): VoiceLanguage {
            val locale = java.util.Locale.getDefault()
            return fromCode(locale.language)
        }
    }
}

enum class VoiceEngineState {
    IDLE, LOADING, READY, LISTENING, SPEAKING, ERROR
}

data class VoiceEngineConfig(
    val language: VoiceLanguage = VoiceLanguage.fromSystemLocale(),
    val useCloudSTT: Boolean = false,
    val useCloudTTS: Boolean = false,
    val cloudSTTUrl: String = "",
    val cloudTTSEngine: String = "system",
    val sttModelDownloaded: Boolean = false,
    val ttsModelDownloaded: Boolean = false
)

sealed class VoiceResult {
    data class PartialText(val text: String) : VoiceResult()
    data class FinalText(val text: String, val audioPath: String = "", val audioDuration: Int = 0) : VoiceResult()
    data class Error(val message: String) : VoiceResult()
}

interface VoiceEngine {
    val state: StateFlow<VoiceEngineState>
    val config: VoiceEngineConfig

    suspend fun initialize(context: Context)
    suspend fun startListening()
    fun stopListening()
    fun speak(text: String)
    fun stopSpeaking()
    fun release()
    fun updateConfig(config: VoiceEngineConfig)
    fun isModelDownloaded(context: Context, type: String): Boolean
    suspend fun downloadModel(context: Context, type: String, onProgress: (Float) -> Unit)
}
