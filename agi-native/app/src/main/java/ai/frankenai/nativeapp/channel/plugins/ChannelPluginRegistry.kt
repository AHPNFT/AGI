package ai.frankenai.nativeapp.channel.plugins

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

class ChannelPluginRegistry {
    companion object {
        private const val TAG = "ChannelPluginRegistry"
    }

    private val plugins = ConcurrentHashMap<String, ChannelPlugin>()

    init {
        registerBundledPlugins()
    }

    private fun registerBundledPlugins() {
        register(TelegramChannelPlugin())
        register(WhatsAppChannelPlugin())
        register(SignalChannelPlugin())
        register(NostrChannelPlugin())
        register(GoogleChatChannelPlugin())
        register(LineChannelPlugin())
        register(ZaloChannelPlugin())
        register(BlueBubblesChannelPlugin())
        register(QQChannelPlugin())
        register(WeixinChannelPlugin())
    }

    fun register(plugin: ChannelPlugin) {
        plugins[plugin.id] = plugin
        plugin.aliases.forEach { alias ->
            plugins[alias] = plugin
        }
        Log.d(TAG, "Registered channel plugin: ${plugin.id} (${plugin.name})")
    }

    fun getPlugin(id: String): ChannelPlugin? {
        return plugins[id]
    }

    fun listPlugins(): List<ChannelPlugin> {
        return plugins.values.distinctBy { it.id }
    }

    fun listPluginIds(): List<String> {
        return plugins.values.distinctBy { it.id }.map { it.id }
    }

    suspend fun initializePlugin(context: Context, pluginId: String, config: JSONObject): Boolean {
        val plugin = getPlugin(pluginId) ?: return false
        return plugin.initialize(context, config)
    }

    suspend fun shutdownPlugin(pluginId: String) {
        getPlugin(pluginId)?.shutdown()
    }

    suspend fun shutdownAll() {
        plugins.values.distinctBy { it.id }.forEach { plugin ->
            plugin.shutdown()
        }
    }
}
