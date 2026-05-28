package ai.frankenai.nativeapp.reply

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

class AutoReplyManager {
    companion object {
        private const val TAG = "AutoReplyManager"
    }

    private val activeReplies = ConcurrentHashMap<String, ReplySession>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    data class ReplySession(
        val id: String,
        val channelId: String,
        val chatId: String,
        var isTyping: Boolean = false,
        var isStreaming: Boolean = false
    )

    suspend fun startReply(
        sessionId: String,
        channelId: String,
        chatId: String,
        onTyping: suspend (String) -> Unit,
        onChunk: suspend (String) -> Unit,
        onComplete: suspend (String) -> Unit
    ) {
        val session = ReplySession(sessionId, channelId, chatId)
        activeReplies[sessionId] = session

        scope.launch {
            try {
                session.isTyping = true
                onTyping(chatId)
                kotlinx.coroutines.delay(1000)

                session.isTyping = false
                session.isStreaming = true

                val response = "This is a streamed response."
                response.split(" ").forEach { word ->
                    if (session.isStreaming) {
                        onChunk("$word ")
                        kotlinx.coroutines.delay(100)
                    }
                }

                session.isStreaming = false
                onComplete(response)

                activeReplies.remove(sessionId)
            } catch (e: Exception) {
                Log.e(TAG, "Reply failed for session $sessionId", e)
                activeReplies.remove(sessionId)
            }
        }
    }

    fun stopReply(sessionId: String) {
        activeReplies[sessionId]?.let { session ->
            session.isStreaming = false
            session.isTyping = false
            activeReplies.remove(sessionId)
            Log.d(TAG, "Stopped reply for session $sessionId")
        }
    }

    fun getActiveReplies(): List<ReplySession> {
        return activeReplies.values.toList()
    }

    fun isReplying(sessionId: String): Boolean {
        return activeReplies.containsKey(sessionId)
    }
}
