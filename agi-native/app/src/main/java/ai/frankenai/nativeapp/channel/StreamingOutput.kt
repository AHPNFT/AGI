package ai.frankenai.nativeapp.channel

import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import java.util.UUID

data class StreamingChunk(
    val id: String = UUID.randomUUID().toString(),
    val content: String,
    val isComplete: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

data class StreamingConfig(
    val chunkSize: Int = 800,
    val coalesceDelayMs: Long = 100,
    val preferParagraphBreaks: Boolean = true,
    val preferNewlines: Boolean = true,
    val maxChunkLength: Int = 1200
)

interface StreamingOutput {
    fun streamText(text: String, config: StreamingConfig = StreamingConfig()): Flow<StreamingChunk>
    suspend fun sendStreamToChannel(
        platform: String,
        chatId: String,
        text: String,
        config: StreamingConfig = StreamingConfig(),
        onChunkSent: (StreamingChunk) -> Unit = {}
    ): Boolean
    val isStreaming: StateFlow<Boolean>
    fun stopStreaming()
}

class ChannelStreamingOutput : StreamingOutput {
    
    companion object {
        private const val TAG = "ChannelStreamingOutput"
        private const val MIN_CHUNK_SIZE = 100
    }
    
    private val _isStreaming = MutableStateFlow(false)
    override val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()
    
    private var shouldStop = false
    
    override fun streamText(text: String, config: StreamingConfig): Flow<StreamingChunk> = flow {
        shouldStop = false
        _isStreaming.value = true
        
        try {
            val chunks = splitIntoChunks(text, config)
            for ((index, chunk) in chunks.withIndex()) {
                if (shouldStop) {
                    Log.i(TAG, "Streaming stopped by user")
                    break
                }
                
                val isLast = index == chunks.size - 1
                val streamingChunk = StreamingChunk(
                    content = chunk,
                    isComplete = isLast
                )
                emit(streamingChunk)
                
                if (!isLast) {
                    delay(config.coalesceDelayMs)
                }
            }
        } finally {
            _isStreaming.value = false
        }
    }
    
    override suspend fun sendStreamToChannel(
        platform: String,
        chatId: String,
        text: String,
        config: StreamingConfig,
        onChunkSent: (StreamingChunk) -> Unit
    ): Boolean {
        return try {
            val chunks = splitIntoChunks(text, config)
            var success = true
            
            for ((index, chunk) in chunks.withIndex()) {
                if (shouldStop) {
                    Log.i(TAG, "Streaming stopped by user")
                    break
                }
                
                val isLast = index == chunks.size - 1
                val streamingChunk = StreamingChunk(
                    content = chunk,
                    isComplete = isLast
                )
                
                onChunkSent(streamingChunk)
                delay(config.coalesceDelayMs)
            }
            
            success
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send stream to channel", e)
            false
        } finally {
            _isStreaming.value = false
        }
    }
    
    override fun stopStreaming() {
        shouldStop = true
    }
    
    private fun splitIntoChunks(text: String, config: StreamingConfig): List<String> {
        if (text.length <= config.chunkSize) {
            return listOf(text)
        }
        
        val chunks = mutableListOf<String>()
        var startIndex = 0
        
        while (startIndex < text.length) {
            val endIndex = minOf(startIndex + config.chunkSize, text.length)
            var chunkEnd = endIndex
            
            if (endIndex < text.length) {
                if (config.preferParagraphBreaks) {
                    val paragraphBreak = text.lastIndexOf("\n\n", endIndex)
                    if (paragraphBreak > startIndex + MIN_CHUNK_SIZE) {
                        chunkEnd = paragraphBreak + 2
                    } else if (config.preferNewlines) {
                        val newline = text.lastIndexOf("\n", endIndex)
                        if (newline > startIndex + MIN_CHUNK_SIZE) {
                            chunkEnd = newline + 1
                        } else {
                            val sentenceEnd = findSentenceBoundary(text, startIndex, endIndex)
                            if (sentenceEnd > startIndex) {
                                chunkEnd = sentenceEnd
                            }
                        }
                    }
                } else if (config.preferNewlines) {
                    val newline = text.lastIndexOf("\n", endIndex)
                    if (newline > startIndex + MIN_CHUNK_SIZE) {
                        chunkEnd = newline + 1
                    } else {
                        val sentenceEnd = findSentenceBoundary(text, startIndex, endIndex)
                        if (sentenceEnd > startIndex) {
                            chunkEnd = sentenceEnd
                        }
                    }
                } else {
                    val sentenceEnd = findSentenceBoundary(text, startIndex, endIndex)
                    if (sentenceEnd > startIndex) {
                        chunkEnd = sentenceEnd
                    }
                }
            }
            
            if (chunkEnd <= startIndex) {
                chunkEnd = minOf(startIndex + config.maxChunkLength, text.length)
            }
            
            chunks.add(text.substring(startIndex, chunkEnd).trim())
            startIndex = chunkEnd
        }
        
        return chunks
    }
    
    private fun findSentenceBoundary(text: String, start: Int, end: Int): Int {
        val sentenceEndings = listOf(". ", "! ", "? ", "ã€?, "ï¼?, "ï¼?)
        
        for (ending in sentenceEndings) {
            val lastIndexOf = text.lastIndexOf(ending, end - 1)
            if (lastIndexOf > start) {
                return lastIndexOf + ending.length
            }
        }
        
        val spaceIndex = text.lastIndexOf(" ", end - 1)
        if (spaceIndex > start) {
            return spaceIndex + 1
        }
        
        return -1
    }
}
