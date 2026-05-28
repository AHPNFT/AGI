package ai.frankenai.nativeapp.gateway

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class GatewaySessionManager {
    companion object {
        private const val TAG = "GatewaySessionManager"
        private const val SESSIONS_DIR = "gateway_sessions"
    }

    private val sessions = ConcurrentHashMap<String, SessionInfo>()

    data class SessionInfo(
        val id: String,
        val channelId: String,
        val chatId: String,
        val createdAt: Long,
        var lastActivityAt: Long,
        var messageCount: Int = 0,
        var contextTokens: Int = 0
    )

    fun createSession(channelId: String, chatId: String): SessionInfo {
        val sessionId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val session = SessionInfo(
            id = sessionId,
            channelId = channelId,
            chatId = chatId,
            createdAt = now,
            lastActivityAt = now
        )
        sessions[sessionId] = session
        Log.d(TAG, "Created session: $sessionId for channel: $channelId")
        return session
    }

    fun getSession(sessionId: String): SessionInfo? {
        return sessions[sessionId]
    }

    fun getSessionByChannelChat(channelId: String, chatId: String): SessionInfo? {
        return sessions.values.find { it.channelId == channelId && it.chatId == chatId }
    }

    fun updateActivity(sessionId: String) {
        sessions[sessionId]?.let {
            it.lastActivityAt = System.currentTimeMillis()
            it.messageCount++
        }
    }

    fun listSessions(): org.json.JSONArray {
        return org.json.JSONArray().apply {
            sessions.values.forEach { session ->
                put(JSONObject().apply {
                    put("id", session.id)
                    put("channelId", session.channelId)
                    put("chatId", session.chatId)
                    put("createdAt", session.createdAt)
                    put("lastActivityAt", session.lastActivityAt)
                    put("messageCount", session.messageCount)
                    put("contextTokens", session.contextTokens)
                })
            }
        }
    }

    fun deleteSession(sessionId: String) {
        sessions.remove(sessionId)
        Log.d(TAG, "Deleted session: $sessionId")
    }

    fun cleanupInactiveSessions(maxInactiveMs: Long = 3600000) {
        val now = System.currentTimeMillis()
        sessions.entries.removeAll { (_, session) ->
            now - session.lastActivityAt > maxInactiveMs
        }
    }

    suspend fun processWebhookMessage(
        sessionKey: String,
        channelId: String,
        message: String,
        systemEvent: String
    ): JSONObject {
        val session = getSessionByChannelChat(channelId, sessionKey)
            ?: createSession(channelId, sessionKey)

        updateActivity(session.id)

        return JSONObject().apply {
            put("sessionId", session.id)
            put("status", "processed")
            put("message", "Webhook message received and queued for processing")
            put("systemEvent", systemEvent)
        }
    }

    suspend fun processRelayMessage(
        relayId: String,
        channelId: String,
        chatId: String,
        message: String
    ): Boolean {
        val session = getSessionByChannelChat("relay-$relayId", chatId)
            ?: createSession("relay-$relayId", chatId)

        updateActivity(session.id)
        Log.d(TAG, "Processed relay message from $relayId for session ${session.id}")
        return true
    }
}
