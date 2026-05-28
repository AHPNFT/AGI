package ai.frankenai.desktop.llm.local

import ai.frankenai.desktop.llm.LlmEngine
import ai.frankenai.desktop.util.RuntimeLogger

object LocalEngineManager {

    private const val TAG = "LocalEngineManager"

    enum class LocalEngineType {
        OLLAMA,
        LLAMA_CPP,
        NONE
    }

    private var currentType = LocalEngineType.NONE
    private val ollamaEngine = OllamaLlmEngine()
    private val llamaCppEngine = LlamaCppEngine()

    fun setEngineType(type: LocalEngineType) {
        currentType = type
        RuntimeLogger.i(TAG, "Local engine set to: $type")
    }

    fun getEngineType(): LocalEngineType = currentType

    fun getEngine(): LlmEngine? {
        return when (currentType) {
            LocalEngineType.OLLAMA -> ollamaEngine
            LocalEngineType.LLAMA_CPP -> llamaCppEngine
            LocalEngineType.NONE -> null
        }
    }

    fun getOllamaEngine(): OllamaLlmEngine = ollamaEngine

    fun getLlamaCppEngine(): LlamaCppEngine = llamaCppEngine

    fun getAvailableEngineTypes(): List<LocalEngineType> {
        val available = mutableListOf<LocalEngineType>()
        try {
            val models = ollamaEngine.getAvailableModels()
            if (models.isNotEmpty()) available.add(LocalEngineType.OLLAMA)
        } catch (_: Exception) {}
        try {
            val found = llamaCppEngine.checkReady()
            if (found) available.add(LocalEngineType.LLAMA_CPP)
        } catch (_: Exception) {}
        return available
    }

    fun detectAndSetBest(): LocalEngineType {
        val ollamaModels = ollamaEngine.getAvailableModels()
        if (ollamaModels.isNotEmpty()) {
            currentType = LocalEngineType.OLLAMA
            RuntimeLogger.i(TAG, "Auto-detected Ollama with ${ollamaModels.size} models")
            return LocalEngineType.OLLAMA
        }
        val llamaReady = try { llamaCppEngine.checkReady() } catch (_: Exception) { false }
        if (llamaReady) {
            currentType = LocalEngineType.LLAMA_CPP
            RuntimeLogger.i(TAG, "Auto-detected llama.cpp")
            return LocalEngineType.LLAMA_CPP
        }
        currentType = LocalEngineType.NONE
        RuntimeLogger.w(TAG, "No local LLM engine detected")
        return LocalEngineType.NONE
    }
}
