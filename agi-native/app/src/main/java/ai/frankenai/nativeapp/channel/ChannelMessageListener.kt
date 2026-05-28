package ai.frankenai.nativeapp.channel

import android.content.Context
import android.util.Log
import ai.frankenai.nativeapp.channel.MessageType

data class IncomingMessage(
    val platform: String,
    val userId: String,
    val userName: String,
    val content: String,
    val messageId: String,
    val isGroup: Boolean = false,
    val groupId: String? = null,
    val messageType: MessageType = MessageType.TEXT,
    val audioUrl: String = "",
    val audioPath: String = ""
)

interface ChannelMessageListener {
    val platform: String
    var context: Context
    var token: String
    var isRunning: Boolean

    fun startListening()
    fun stopListening()
    suspend fun sendMessage(userId: String, text: String, messageId: String? = null)
    fun onMessageReceived(message: IncomingMessage)
}

abstract class BaseChannelMessageListener(
    override val platform: String
) : ChannelMessageListener {
    override lateinit var context: Context
    override lateinit var token: String
    override var isRunning: Boolean = false

    private var _messageCallback: ((IncomingMessage) -> Unit)? = null

    fun setMessageCallback(callback: (IncomingMessage) -> Unit) {
        _messageCallback = callback
    }

    override fun onMessageReceived(message: IncomingMessage) {
        _messageCallback?.invoke(message)
    }

    protected fun logInfo(msg: String) {
        Log.i("ChannelBot[$platform]", msg)
    }

    protected fun logError(msg: String, e: Exception? = null) {
        Log.e("ChannelBot[$platform]", msg, e)
    }
}
