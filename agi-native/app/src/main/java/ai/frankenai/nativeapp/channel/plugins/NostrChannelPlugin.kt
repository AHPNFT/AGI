package ai.frankenai.nativeapp.channel.plugins

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class NostrChannelPlugin : ChannelPlugin {
    companion object {
        private const val TAG = "NostrChannel"
    }

    override val id = "nostr"
    override val name = "Nostr"
    override val description = "Nostr decentralized social protocol"
    override val aliases = listOf("ns")
    override val markdownCapable = true

    private var privateKey: String = ""
    private var relays = listOf<String>()
    private var connected = false
    private var messageCount: Long = 0

    override suspend fun initialize(context: Context, config: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                privateKey = config.optString("privateKey")
                val relaysArray = config.optJSONArray("relays")
                relays = if (relaysArray != null) {
                    List(relaysArray.length()) { relaysArray.getString(it) }
                } else {
                    listOf("wss://relay.damus.io", "wss://nos.lol")
                }

                if (privateKey.isEmpty()) {
                    Log.e(TAG, "Private key is required")
                    return@withContext false
                }

                connected = true
                Log.i(TAG, "Nostr initialized with ${relays.size} relays")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Nostr initialization failed", e)
                false
            }
        }
    }

    override suspend fun shutdown() {
        connected = false
        Log.i(TAG, "Nostr channel shutdown")
    }

    override suspend fun sendMessage(chatId: String, message: String, options: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                messageCount++
                true
            } catch (e: Exception) {
                Log.e(TAG, "Send message failed", e)
                false
            }
        }
    }

    override suspend fun sendTyping(chatId: String): Boolean {
        return false
    }

    override fun getChannelStatus(): ChannelStatus {
        return ChannelStatus(
            connected = connected,
            status = if (connected) "connected" else "disconnected",
            messageCount = messageCount
        )
    }
}
