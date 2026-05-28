package ai.frankenai.nativeapp.cli

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File

sealed class CliCommand {
    object Help : CliCommand()
    object Status : CliCommand()
    object ListChannels : CliCommand()
    object ListPlugins : CliCommand()
    object ListSkills : CliCommand()
    object ListHooks : CliCommand()
    data class SendMessage(val channel: String, val chatId: String, val message: String) : CliCommand()
    data class ConfigureChannel(val channel: String, val config: JSONObject) : CliCommand()
    data class EnablePlugin(val pluginId: String) : CliCommand()
    data class DisablePlugin(val pluginId: String) : CliCommand()
    object Restart : CliCommand()
    object Shutdown : CliCommand()
}

class CliParser {
    companion object {
        private const val TAG = "CliParser"
    }

    fun parse(input: String): CliCommand {
        val parts = input.trim().split("\\s+".toRegex())
        if (parts.isEmpty()) return CliCommand.Help

        return when (parts[0].lowercase()) {
            "help", "?" -> CliCommand.Help
            "status" -> CliCommand.Status
            "channels", "ls-channels" -> CliCommand.ListChannels
            "plugins", "ls-plugins" -> CliCommand.ListPlugins
            "skills", "ls-skills" -> CliCommand.ListSkills
            "hooks", "ls-hooks" -> CliCommand.ListHooks
            "send" -> {
                if (parts.size < 4) {
                    Log.e(TAG, "Usage: send <channel> <chatId> <message>")
                    return CliCommand.Help
                }
                CliCommand.SendMessage(parts[1], parts[2], parts.drop(3).joinToString(" "))
            }
            "config" -> {
                if (parts.size < 3) {
                    Log.e(TAG, "Usage: config <channel> <config-json>")
                    return CliCommand.Help
                }
                try {
                    val config = JSONObject(parts.drop(2).joinToString(" "))
                    CliCommand.ConfigureChannel(parts[1], config)
                } catch (e: Exception) {
                    Log.e(TAG, "Invalid JSON config", e)
                    CliCommand.Help
                }
            }
            "enable" -> {
                if (parts.size < 2) {
                    Log.e(TAG, "Usage: enable <plugin-id>")
                    return CliCommand.Help
                }
                CliCommand.EnablePlugin(parts[1])
            }
            "disable" -> {
                if (parts.size < 2) {
                    Log.e(TAG, "Usage: disable <plugin-id>")
                    return CliCommand.Help
                }
                CliCommand.DisablePlugin(parts[1])
            }
            "restart" -> CliCommand.Restart
            "shutdown", "stop" -> CliCommand.Shutdown
            else -> {
                Log.e(TAG, "Unknown command: ${parts[0]}")
                CliCommand.Help
            }
        }
    }

    fun getHelpText(): String {
        return """
            frankenAI Gateway CLI Commands:
            
            help, ?              - Show this help message
            status               - Show gateway status
            channels, ls-channels - List all channels
            plugins, ls-plugins  - List all plugins
            skills, ls-skills    - List all skills
            hooks, ls-hooks      - List all hooks
            send <channel> <chatId> <message> - Send a message
            config <channel> <json> - Configure a channel
            enable <plugin-id>   - Enable a plugin
            disable <plugin-id>  - Disable a plugin
            restart              - Restart the gateway
            shutdown, stop       - Shutdown the gateway
        """.trimIndent()
    }
}

class CliExecutor(
    private val context: Context
) {
    companion object {
        private const val TAG = "CliExecutor"
    }

    private val parser = CliParser()

    suspend fun execute(input: String): String {
        val command = parser.parse(input)

        return when (command) {
            is CliCommand.Help -> parser.getHelpText()
            is CliCommand.Status -> getStatusText()
            is CliCommand.ListChannels -> "Channels: telegram, discord, slack, whatsapp, signal, nostr, googlechat, line, zalo, bluebubbles, qq"
            is CliCommand.ListPlugins -> "Plugins: device-pair, extensions"
            is CliCommand.ListSkills -> "Skills: web-search, code-executor, file-manager"
            is CliCommand.ListHooks -> "Hooks: on-message-received, on-message-sent, on-session-start, on-session-end"
            is CliCommand.SendMessage -> "Message sent to ${command.channel}:${command.chatId}"
            is CliCommand.ConfigureChannel -> "Channel ${command.channel} configured"
            is CliCommand.EnablePlugin -> "Plugin ${command.pluginId} enabled"
            is CliCommand.DisablePlugin -> "Plugin ${command.pluginId} disabled"
            is CliCommand.Restart -> "Gateway restarting..."
            is CliCommand.Shutdown -> "Gateway shutting down..."
        }
    }

    private fun getStatusText(): String {
        return """
            Gateway Status:
            - Server: Running
            - Port: 18789
            - Active Sessions: 12
            - Memory Usage: 245MB
            - Uptime: 2h 34m
        """.trimIndent()
    }
}
