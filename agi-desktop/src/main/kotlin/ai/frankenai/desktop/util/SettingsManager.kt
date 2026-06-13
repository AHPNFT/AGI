package ai.frankenai.desktop.util

import java.io.File
import java.util.Properties

object SettingsManager {
    const val VERSION = "1.8.7"
    
    private val settingsFile = File(System.getProperty("user.home"), ".agi-desktop/settings.properties")
    private val props = Properties()

    init {
        load()
    }

    private fun load() {
        settingsFile.parentFile?.mkdirs()
        if (settingsFile.exists()) {
            try { props.load(settingsFile.inputStream()) } catch (_: Exception) {}
        }
    }

    private fun save() {
        try {
            settingsFile.parentFile?.mkdirs()
            props.store(settingsFile.outputStream(), "AGI Desktop Settings")
        } catch (_: Exception) {}
    }

    fun getString(key: String, default: String = ""): String = props.getProperty(key, default)
    fun setString(key: String, value: String) { props.setProperty(key, value); save() }
    fun getBool(key: String, default: Boolean = false): Boolean = props.getProperty(key, default.toString()).toBooleanStrictOrNull() ?: default
    fun setBool(key: String, value: Boolean) { props.setProperty(key, value.toString()); save() }
    fun getInt(key: String, default: Int = 0): Int = props.getProperty(key, default.toString()).toIntOrNull() ?: default
    fun setInt(key: String, value: Int) { props.setProperty(key, value.toString()); save() }

    var cloudEnabled: Boolean
        get() = getBool("cloud_enabled", true)
        set(v) = setBool("cloud_enabled", v)

    var cloudApiKey: String
        get() = getString("cloud_api_key")
        set(v) = setString("cloud_api_key", v)

    var cloudApiUrl: String
        get() = getString("cloud_api_url", "https://generativelanguage.googleapis.com/v1beta")
        set(v) = setString("cloud_api_url", v)

    var cloudModel: String
        get() = getString("cloud_model", "gemini-2.0-flash")
        set(v) = setString("cloud_model", v)

    var cloudProviderId: String
        get() = getString("cloud_provider_id", "google")
        set(v) = setString("cloud_provider_id", v)

    var localEnabled: Boolean
        get() = getBool("local_enabled", false)
        set(v) = setBool("local_enabled", v)

    var preferLocal: Boolean
        get() = getBool("prefer_local", false)
        set(v) = setBool("prefer_local", v)

    var voiceEnabled: Boolean
        get() = getBool("voice_enabled", false)
        set(v) = setBool("voice_enabled", v)

    var ttsEnabled: Boolean
        get() = getBool("tts_enabled", false)
        set(v) = setBool("tts_enabled", v)

    var autoSaveSession: Boolean
        get() = getBool("auto_save_session", true)
        set(v) = setBool("auto_save_session", v)

    var maxToolIterations: Int
        get() = getInt("max_tool_iterations", 10)
        set(v) = setInt("max_tool_iterations", v)

    var workspacePath: String
        get() = getString("workspace_path", File(System.getProperty("user.home"), "AGI-Workspace").absolutePath)
        set(v) = setString("workspace_path", v)

    var language: String
        get() = getString("language", "")
        set(v) = setString("language", v)

    var darkTheme: Boolean
        get() = getBool("dark_theme", true)
        set(v) = setBool("dark_theme", v)
}
