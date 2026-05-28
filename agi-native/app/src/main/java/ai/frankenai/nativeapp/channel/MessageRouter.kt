package ai.frankenai.nativeapp.channel

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class ChannelMessage(
    val id: String = UUID.randomUUID().toString(),
    val platform: String,
    val chatId: String,
    val userId: String,
    val userName: String = "",
    val content: String,
    val messageType: MessageType = MessageType.TEXT,
    val timestamp: Long = System.currentTimeMillis(),
    val isFromUser: Boolean = true,
    val replyTo: String? = null,
    val mediaUrls: List<String> = emptyList(),
    val metadata: Map<String, String> = emptyMap()
)

enum class MessageType {
    TEXT,
    PHOTO,
    AUDIO,
    VIDEO,
    DOCUMENT,
    STICKER,
    CONTACT,
    LOCATION
}

interface MessageRouter {
    suspend fun routeIncomingMessage(message: ChannelMessage): Boolean
    suspend fun sendOutgoingMessage(platform: String, chatId: String, content: String): Boolean
    fun getPlatformAdapter(platform: String): PlatformAdapter?
    fun registerAdapter(adapter: PlatformAdapter)
    fun unregisterAdapter(platform: String)
    fun getAllMessages(): List<ChannelMessage>
    fun getMessagesForPlatform(platform: String): List<ChannelMessage>
    fun getPlatformStats(): Map<String, PlatformStats>
}

interface PlatformAdapter {
    val platform: String
    val isConnected: Boolean
    val messageFlow: StateFlow<List<ChannelMessage>>
    
    suspend fun connect(token: String, extra: Map<String, String> = emptyMap()): Boolean
    suspend fun disconnect()
    suspend fun sendPlatformMessage(chatId: String, content: String, replyTo: String? = null): Boolean
    fun getAdapterInfo(): Map<String, String>
}

class UnifiedMessageRouter(private val context: Context) : MessageRouter {
    
    private val adapters = mutableMapOf<String, PlatformAdapter>()
    private val _allMessages = MutableStateFlow<List<ChannelMessage>>(emptyList())
    val allMessages: StateFlow<List<ChannelMessage>> = _allMessages.asStateFlow()
    
    private val _platformStats = MutableStateFlow<Map<String, PlatformStats>>(emptyMap())
    val platformStats: StateFlow<Map<String, PlatformStats>> = _platformStats.asStateFlow()
    
    private val streamingOutput = ChannelStreamingOutput()
    val isStreaming = streamingOutput.isStreaming
    
    companion object {
        private const val TAG = "UnifiedMessageRouter"
    }
    
    override fun registerAdapter(adapter: PlatformAdapter) {
        adapters[adapter.platform] = adapter
        updatePlatformStats()
    }
    
    override fun unregisterAdapter(platform: String) {
        adapters.remove(platform)
        updatePlatformStats()
    }
    
    override fun getPlatformAdapter(platform: String): PlatformAdapter? {
        return adapters[platform]
    }
    
    override suspend fun routeIncomingMessage(message: ChannelMessage): Boolean {
        return try {
            val adapter = adapters[message.platform]
            if (adapter == null) {
                Log.w(TAG, "No adapter registered for platform: ${message.platform}")
                return false
            }
            
            val currentMessages = _allMessages.value.toMutableList()
            currentMessages.add(0, message)
            _allMessages.value = currentMessages.take(1000)
            
            updatePlatformStats()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to route message", e)
            false
        }
    }
    
    override suspend fun sendOutgoingMessage(platform: String, chatId: String, content: String): Boolean {
        val adapter = adapters[platform]
        if (adapter == null) {
            Log.w(TAG, "No adapter registered for platform: $platform")
            return false
        }
        
        return try {
            val success = adapter.sendPlatformMessage(chatId, content)
            if (success) {
                val responseMessage = ChannelMessage(
                    platform = platform,
                    chatId = chatId,
                    userId = "bot",
                    userName = "frankenAI Bot",
                    content = content,
                    isFromUser = false,
                    timestamp = System.currentTimeMillis()
                )
                val currentMessages = _allMessages.value.toMutableList()
                currentMessages.add(0, responseMessage)
                _allMessages.value = currentMessages.take(1000)
                updatePlatformStats()
            }
            success
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send message", e)
            false
        }
    }
    
    suspend fun sendStreamingMessage(
        platform: String,
        chatId: String,
        content: String,
        config: StreamingConfig = StreamingConfig(),
        onChunkSent: (StreamingChunk) -> Unit = {}
    ): Boolean {
        val adapter = adapters[platform]
        if (adapter == null) {
            Log.w(TAG, "No adapter registered for platform: $platform")
            return false
        }
        
        return try {
            streamingOutput.sendStreamToChannel(
                platform = platform,
                chatId = chatId,
                text = content,
                config = config,
                onChunkSent = onChunkSent
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send streaming message", e)
            false
        }
    }
    
    fun stopStreaming() {
        streamingOutput.stopStreaming()
    }
    
    override fun getAllMessages(): List<ChannelMessage> {
        return _allMessages.value
    }
    
    override fun getMessagesForPlatform(platform: String): List<ChannelMessage> {
        return _allMessages.value.filter { it.platform == platform }
    }
    
    override fun getPlatformStats(): Map<String, PlatformStats> {
        return _platformStats.value
    }
    
    private fun updatePlatformStats() {
        val stats = adapters.mapValues { (platform, adapter) ->
            val platformMessages = _allMessages.value.filter { it.platform == platform }
            PlatformStats(
                platform = platform,
                isConnected = adapter.isConnected,
                messageCount = platformMessages.size,
                lastMessageTime = platformMessages.maxByOrNull { it.timestamp }?.timestamp
            )
        }
        _platformStats.value = stats
    }
    
    fun clearMessages() {
        _allMessages.value = emptyList()
        updatePlatformStats()
    }
}

data class PlatformStats(
    val platform: String,
    val isConnected: Boolean,
    val messageCount: Int,
    val lastMessageTime: Long? = null
)
