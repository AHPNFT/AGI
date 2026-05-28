package ai.frankenai.nativeapp.agent.context

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class SessionManager {
    companion object {
        private const val TAG = "SessionManager"
        private const val SESSIONS_DIR = "agent_sessions"
    }

    private val sessions = ConcurrentHashMap<String, AgentSession>()

    data class AgentSession(
        val id: String,
        val channelId: String,
        val chatId: String,
        val contextWindow: ContextWindowManager,
        val createdAt: Long,
        var lastActiveAt: Long,
        var messageCount: Int = 0,
        var isActive: Boolean = true
    )

    fun createSession(sessionId: String, channelId: String, chatId: String, maxTokens: Int = 4096): AgentSession {
        val session = AgentSession(
            id = sessionId,
            channelId = channelId,
            chatId = chatId,
            contextWindow = ContextWindowManager(maxTokens),
            createdAt = System.currentTimeMillis(),
            lastActiveAt = System.currentTimeMillis()
        )

        sessions[sessionId] = session
        Log.d(TAG, "Created session: $sessionId for $channelId:$chatId")
        return session
    }

    fun getSession(sessionId: String): AgentSession? {
        return sessions[sessionId]
    }

    fun getOrCreateSession(sessionId: String, channelId: String, chatId: String, maxTokens: Int = 4096): AgentSession {
        return sessions.getOrPut(sessionId) {
            createSession(sessionId, channelId, chatId, maxTokens)
        }
    }

    fun endSession(sessionId: String) {
        sessions[sessionId]?.let { session ->
            session.isActive = false
            Log.d(TAG, "Ended session: $sessionId")
        }
    }

    fun getActiveSessions(): List<AgentSession> {
        return sessions.values.filter { it.isActive }
    }

    fun cleanupInactiveSessions(maxInactiveMs: Long = 3600000) {
        val now = System.currentTimeMillis()
        sessions.entries.removeIf { (_, session) ->
            !session.isActive || (now - session.lastActiveAt) > maxInactiveMs
        }
    }

    fun saveSessions(context: Context) {
        try {
            val sessionsDir = File(context.filesDir, SESSIONS_DIR)
            if (!sessionsDir.exists()) sessionsDir.mkdirs()

            sessions.forEach { (id, session) ->
                val file = File(sessionsDir, "$id.json")
                val json = JSONObject().apply {
                    put("id", session.id)
                    put("channelId", session.channelId)
                    put("chatId", session.chatId)
                    put("createdAt", session.createdAt)
                    put("lastActiveAt", session.lastActiveAt)
                    put("messageCount", session.messageCount)
                    put("isActive", session.isActive)
                }
                file.writeText(json.toString(2))
            }

            Log.d(TAG, "Saved ${sessions.size} sessions")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save sessions", e)
        }
    }

    fun loadSessions(context: Context) {
        try {
            val sessionsDir = File(context.filesDir, SESSIONS_DIR)
            if (!sessionsDir.exists()) return

            sessionsDir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".json")) {
                    val content = file.readText()
                    val json = JSONObject(content)
                    val sessionId = json.getString("id")

                    val session = AgentSession(
                        id = sessionId,
                        channelId = json.getString("channelId"),
                        chatId = json.getString("chatId"),
                        contextWindow = ContextWindowManager(),
                        createdAt = json.getLong("createdAt"),
                        lastActiveAt = json.getLong("lastActiveAt"),
                        messageCount = json.getInt("messageCount"),
                        isActive = json.getBoolean("isActive")
                    )

                    sessions[sessionId] = session
                }
            }

            Log.d(TAG, "Loaded ${sessions.size} sessions")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load sessions", e)
        }
    }
}
