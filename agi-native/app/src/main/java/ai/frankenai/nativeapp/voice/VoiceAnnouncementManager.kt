package ai.frankenai.nativeapp.voice

import android.content.Context
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.LinkedList
import java.util.Queue

data class VoiceAnnouncement(
    val id: String,
    val text: String,
    val priority: Int = 0,
    val sender: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

enum class AnnouncementState {
    IDLE, QUEUED, SPEAKING, PAUSED, ERROR
}

object VoiceAnnouncementManager {

    private const val TAG = "VoiceAnnouncement"
    private const val MAX_QUEUE_SIZE = 50
    private const val MIN_INTERVAL_MS = 2000L

    private var voiceEngine: VoiceEngine? = null
    private var appContext: Context? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val announcementQueue = LinkedList<VoiceAnnouncement>()
    private val _state = MutableStateFlow(AnnouncementState.IDLE)
    private val _currentState = _state.asStateFlow()
    private var isInitialized = false
    private var isSpeaking = false
    private var lastAnnouncementTime = 0L
    private val announcementChannel = Channel<VoiceAnnouncement>(Channel.UNLIMITED)

    val currentState: StateFlow<AnnouncementState> get() = _currentState

    fun initialize(context: Context, engine: VoiceEngine) {
        if (isInitialized) return
        isInitialized = true
        appContext = context.applicationContext
        voiceEngine = engine

        scope.launch {
            for (announcement in announcementChannel) {
                processAnnouncement(announcement)
            }
        }

        RuntimeLogger.i(TAG, "VoiceAnnouncementManager initialized")
    }

    fun announce(text: String, sender: String = "", priority: Int = 0) {
        if (!isInitialized) {
            RuntimeLogger.w(TAG, "Not initialized, announcement ignored")
            return
        }

        if (text.isBlank()) return

        val announcement = VoiceAnnouncement(
            id = "ann_${System.currentTimeMillis()}_${(0..999).random()}",
            text = text,
            priority = priority,
            sender = sender
        )

        if (announcementQueue.size >= MAX_QUEUE_SIZE) {
            announcementQueue.removeFirst()
            RuntimeLogger.w(TAG, "Queue full, removed oldest announcement")
        }

        if (priority > 0) {
            val insertIndex = announcementQueue.indexOfFirst { it.priority < priority }
            if (insertIndex >= 0) {
                announcementQueue.add(insertIndex, announcement)
            } else {
                announcementQueue.addLast(announcement)
            }
        } else {
            announcementQueue.addLast(announcement)
        }

        _state.value = AnnouncementState.QUEUED
        scope.launch {
            announcementChannel.send(announcement)
        }

        RuntimeLogger.d(TAG, "Announcement queued: id=${announcement.id} priority=$priority queueSize=${announcementQueue.size}")
    }

    fun announceWeChatMessage(sender: String, content: String) {
        val sanitizedContent = content.take(100)
        val text = if (sender.isNotBlank()) {
            "来自 $sender 的消息：$sanitizedContent"
        } else {
            sanitizedContent
        }
        announce(text, sender, priority = 1)
    }

    fun announceAGIResponse(content: String) {
        val sanitizedContent = content.take(150)
        announce("AGI回复�?sanitizedContent", priority = 0)
    }

    fun pause() {
        voiceEngine?.stopSpeaking()
        _state.value = AnnouncementState.PAUSED
        RuntimeLogger.i(TAG, "Announcements paused")
    }

    fun resume() {
        if (_state.value == AnnouncementState.PAUSED) {
            _state.value = AnnouncementState.IDLE
            processNextInQueue()
        }
    }

    fun clearQueue() {
        announcementQueue.clear()
        voiceEngine?.stopSpeaking()
        _state.value = AnnouncementState.IDLE
        RuntimeLogger.i(TAG, "Announcement queue cleared")
    }

    fun getQueueSize(): Int = announcementQueue.size

    fun getStats(): Map<String, Any> {
        return mapOf(
            "queueSize" to announcementQueue.size,
            "isSpeaking" to isSpeaking,
            "state" to _state.value.name,
            "initialized" to isInitialized
        )
    }

    private suspend fun processAnnouncement(announcement: VoiceAnnouncement) {
        val now = System.currentTimeMillis()
        val timeSinceLast = now - lastAnnouncementTime
        if (timeSinceLast < MIN_INTERVAL_MS) {
            delay(MIN_INTERVAL_MS - timeSinceLast)
        }

        try {
            _state.value = AnnouncementState.SPEAKING
            isSpeaking = true
            RuntimeLogger.i(TAG, "Speaking announcement: id=${announcement.id}")

            voiceEngine?.speak(announcement.text)

            delay(500)
            while (isSpeaking) {
                delay(200)
            }

            lastAnnouncementTime = System.currentTimeMillis()
            announcementQueue.removeFirstOrNull()
            _state.value = if (announcementQueue.isEmpty()) {
                AnnouncementState.IDLE
            } else {
                AnnouncementState.QUEUED
            }

            processNextInQueue()
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to process announcement: ${announcement.id}", e)
            _state.value = AnnouncementState.ERROR
            isSpeaking = false
            announcementQueue.removeFirstOrNull()
            delay(1000)
            processNextInQueue()
        }
    }

    private fun processNextInQueue() {
        if (announcementQueue.isEmpty()) {
            _state.value = AnnouncementState.IDLE
            return
        }

        if (_state.value == AnnouncementState.SPEAKING) return

        scope.launch {
            announcementQueue.firstOrNull()?.let { next ->
                processAnnouncement(next)
            }
        }
    }

    fun setVoiceEngine(engine: VoiceEngine) {
        voiceEngine = engine
    }

    fun shutdown() {
        clearQueue()
        isInitialized = false
        RuntimeLogger.i(TAG, "VoiceAnnouncementManager shutdown")
    }
}
