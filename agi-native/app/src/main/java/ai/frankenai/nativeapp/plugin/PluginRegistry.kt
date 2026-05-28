package ai.frankenai.nativeapp.plugin

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

interface Plugin {
    val id: String
    val name: String
    val version: String
    val description: String

    suspend fun initialize(context: Context, config: JSONObject): Boolean
    suspend fun shutdown()
    fun getStatus(): PluginStatus
}

data class PluginStatus(
    val initialized: Boolean,
    val version: String,
    val error: String? = null
)

class DevicePairPlugin : Plugin {
    companion object {
        private const val TAG = "DevicePairPlugin"
    }

    override val id = "device-pair"
    override val name = "Device Pairing"
    override val version = "1.0.0"
    override val description = "Device pairing and authentication plugin"

    private var initialized = false

    override suspend fun initialize(context: Context, config: JSONObject): Boolean {
        initialized = true
        Log.i(TAG, "Device pair plugin initialized")
        return true
    }

    override suspend fun shutdown() {
        initialized = false
        Log.i(TAG, "Device pair plugin shutdown")
    }

    override fun getStatus(): PluginStatus {
        return PluginStatus(initialized, version)
    }
}

class ExtensionsPlugin : Plugin {
    companion object {
        private const val TAG = "ExtensionsPlugin"
    }

    override val id = "extensions"
    override val name = "Extensions"
    override val version = "1.0.0"
    override val description = "Extension management plugin"

    private var initialized = false
    private val extensions = ConcurrentHashMap<String, ExtensionInfo>()

    data class ExtensionInfo(
        val id: String,
        val name: String,
        val enabled: Boolean
    )

    override suspend fun initialize(context: Context, config: JSONObject): Boolean {
        initialized = true
        Log.i(TAG, "Extensions plugin initialized")
        return true
    }

    override suspend fun shutdown() {
        initialized = false
        extensions.clear()
        Log.i(TAG, "Extensions plugin shutdown")
    }

    override fun getStatus(): PluginStatus {
        return PluginStatus(initialized, version)
    }

    fun registerExtension(id: String, name: String) {
        extensions[id] = ExtensionInfo(id, name, true)
    }

    fun listExtensions(): List<ExtensionInfo> {
        return extensions.values.toList()
    }
}

class PluginRegistry {
    companion object {
        private const val TAG = "PluginRegistry"
        private const val PLUGINS_DIR = "gateway_plugins"
    }

    private val plugins = ConcurrentHashMap<String, Plugin>()

    init {
        registerBundledPlugins()
    }

    private fun registerBundledPlugins() {
        register(DevicePairPlugin())
        register(ExtensionsPlugin())
    }

    fun register(plugin: Plugin) {
        plugins[plugin.id] = plugin
        Log.d(TAG, "Registered plugin: ${plugin.id} v${plugin.version}")
    }

    fun getPlugin(id: String): Plugin? = plugins[id]

    fun listPlugins(): List<Plugin> = plugins.values.toList()

    suspend fun initializeAll(context: Context, config: JSONObject): Boolean {
        var allSuccess = true
        plugins.forEach { (_, plugin) ->
            try {
                val success = plugin.initialize(context, config)
                if (!success) {
                    Log.w(TAG, "Plugin ${plugin.id} failed to initialize")
                    allSuccess = false
                }
            } catch (e: Exception) {
                Log.e(TAG, "Plugin ${plugin.id} initialization error", e)
                allSuccess = false
            }
        }
        return allSuccess
    }

    suspend fun shutdownAll() {
        plugins.forEach { (_, plugin) ->
            try {
                plugin.shutdown()
            } catch (e: Exception) {
                Log.e(TAG, "Plugin ${plugin.id} shutdown error", e)
            }
        }
    }

    fun getStatusReport(): JSONObject {
        return JSONObject().apply {
            plugins.forEach { (id, plugin) ->
                val status = plugin.getStatus()
                put(id, JSONObject().apply {
                    put("name", plugin.name)
                    put("version", status.version)
                    put("initialized", status.initialized)
                    status.error?.let { put("error", it) }
                })
            }
        }
    }
}
