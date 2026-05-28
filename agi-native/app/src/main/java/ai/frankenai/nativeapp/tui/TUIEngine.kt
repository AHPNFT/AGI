package ai.frankenai.nativeapp.tui

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * TUI 终端界面引擎 �?学习 Hermes 的终端交互体�?
 * 
 * 功能�?
 * 1. 终端渲染器（ANSI 转义序列支持�?
 * 2. 命令历史
 * 3. 自动补全
 * 4. 分屏支持
 * 5. 主题系统
 */
object TUIEngine {
    private const val TAG = "TUIEngine"
    private const val HISTORY_FILE = "tui_history.jsonl"
    private const val CONFIG_FILE = "tui_config.json"

    // ANSI 颜色代码
    object Colors {
        const val RESET = "\u001B[0m"
        const val BLACK = "\u001B[30m"
        const val RED = "\u001B[31m"
        const val GREEN = "\u001B[32m"
        const val YELLOW = "\u001B[33m"
        const val BLUE = "\u001B[34m"
        const val PURPLE = "\u001B[35m"
        const val CYAN = "\u001B[36m"
        const val WHITE = "\u001B[37m"
        const val BRIGHT_BLACK = "\u001B[90m"
        const val BRIGHT_RED = "\u001B[91m"
        const val BRIGHT_GREEN = "\u001B[92m"
        const val BRIGHT_YELLOW = "\u001B[93m"
        const val BRIGHT_BLUE = "\u001B[94m"
        const val BRIGHT_PURPLE = "\u001B[95m"
        const val BRIGHT_CYAN = "\u001B[96m"
        const val BRIGHT_WHITE = "\u001B[97m"
    }

    // 样式辅助函数
    fun colored(text: String, color: String): String = "$color$text${Colors.RESET}"
    fun bold(text: String): String = "\u001B[1m$text${Colors.RESET}"
    fun underline(text: String): String = "\u001B[4m$text${Colors.RESET}"
    fun dim(text: String): String = "\u001B[2m$text${Colors.RESET}"

    data class TerminalConfig(
        val theme: String,
        val showTimestamp: Boolean,
        val showPrompt: Boolean,
        val maxHistory: Int,
        val autoSaveHistory: Boolean
    )

    data class CommandHistory(
        val command: String,
        val timestamp: Long,
        val success: Boolean,
        val output: String
    )

    // 当前状�?
    private var commandHistory = mutableListOf<CommandHistory>()
    private var historyIndex = -1
    private var currentConfig = TerminalConfig(
        theme = "dark",
        showTimestamp = true,
        showPrompt = true,
        maxHistory = 1000,
        autoSaveHistory = true
    )

    /**
     * 初始�?TUI
     */
    suspend fun initialize(context: Context) {
        loadConfig(context)
        loadHistory(context)
        Log.i(TAG, "TUI initialized")
    }

    /**
     * 渲染欢迎横幅
     */
    fun renderBanner(): String {
        return buildString {
            appendLine(colored("╔══════════════════════════════════════════╗", Colors.BRIGHT_CYAN))
            appendLine(colored("�?, Colors.BRIGHT_CYAN) + colored("          frankenAI Terminal v1.0              ", Colors.BRIGHT_YELLOW) + colored("�?, Colors.BRIGHT_CYAN))
            appendLine(colored("�?, Colors.BRIGHT_CYAN) + colored("  自我进化 · 离线优先 · 全平�?          ", Colors.BRIGHT_WHITE) + colored("�?, Colors.BRIGHT_CYAN))
            appendLine(colored("╚══════════════════════════════════════════╝", Colors.BRIGHT_CYAN))
            appendLine()
            appendLine(dim("Type 'help' for available commands"))
            appendLine()
        }
    }

    /**
     * 渲染提示�?
     */
    fun renderPrompt(sessionId: String = "default"): String {
        val timestamp = if (currentConfig.showTimestamp) {
            val now = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
            dim("[$now] ")
        } else {
            ""
        }

        return "$timestamp${colored("frankenAI", Colors.BRIGHT_GREEN)}:${colored(sessionId, Colors.BRIGHT_BLUE)}${colored(">", Colors.BRIGHT_WHITE)} "
    }

    /**
     * 处理命令
     */
    suspend fun handleCommand(context: Context, input: String): CommandOutput {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return CommandOutput(output = "", exitCode = 0)
        }

        val parts = trimmed.split("\\s+".toRegex())
        val command = parts[0].lowercase()
        val args = parts.drop(1)

        val result = when (command) {
            "help" -> handleHelp()
            "clear" -> handleClear()
            "history" -> handleHistory(args)
            "insights" -> handleInsights(context, args)
            "memory" -> handleMemory(context, args)
            "skills" -> handleSkills(context, args)
            "status" -> handleStatus(context)
            "config" -> handleConfig(context, args)
            "theme" -> handleTheme(args)
            "exit" -> handleExit()
            else -> handleUnknown(command)
        }

        // 记录历史
        if (currentConfig.autoSaveHistory) {
            commandHistory.add(
                CommandHistory(
                    command = trimmed,
                    timestamp = System.currentTimeMillis(),
                    success = result.exitCode == 0,
                    output = result.output
                )
            )
            if (commandHistory.size > currentConfig.maxHistory) {
                commandHistory = commandHistory.takeLast(currentConfig.maxHistory).toMutableList()
            }
            saveHistory(context)
        }

        return result
    }

    /**
     * 自动补全
     */
    fun autoComplete(input: String): List<String> {
        val commands = listOf(
            "help", "clear", "history", "insights", "memory",
            "skills", "status", "config", "theme", "exit"
        )

        return commands.filter { it.startsWith(input.lowercase()) }
    }

    // ========== 命令处理�?==========

    private fun handleHelp(): CommandOutput {
        return CommandOutput(
            output = buildString {
                appendLine(colored("Available Commands:", Colors.BRIGHT_YELLOW))
                appendLine()
                appendLine("  ${bold("help")}          Show this help message")
                appendLine("  ${bold("clear")}         Clear the terminal")
                appendLine("  ${bold("history")}       Show command history")
                appendLine("  ${bold("insights")}      Show usage insights")
                appendLine("  ${bold("memory")}        Search memory")
                appendLine("  ${bold("skills")}        List skills")
                appendLine("  ${bold("status")}        Show frankenAI status")
                appendLine("  ${bold("config")}        View/edit configuration")
                appendLine("  ${bold("theme")}         Change theme")
                appendLine("  ${bold("exit")}          Exit terminal")
                appendLine()
                appendLine(dim("Use ↑↓ to navigate history, Tab to autocomplete"))
            },
            exitCode = 0
        )
    }

    private fun handleClear(): CommandOutput {
        return CommandOutput(output = "\u001B[2J\u001B[H", exitCode = 0)
    }

    private fun handleHistory(args: List<String>): CommandOutput {
        val limit = args.firstOrNull()?.toIntOrNull() ?: 20
        val recent = commandHistory.takeLast(limit)

        return CommandOutput(
            output = buildString {
                appendLine(colored("Command History:", Colors.BRIGHT_YELLOW))
                appendLine()
                recent.forEachIndexed { index, entry ->
                    val status = if (entry.success) colored("�?, Colors.GREEN) else colored("�?, Colors.RED)
                    appendLine("  $status ${index + 1}. ${entry.command}")
                }
            },
            exitCode = 0
        )
    }

    private suspend fun handleInsights(context: Context, args: List<String>): CommandOutput {
        val days = args.firstOrNull()?.toIntOrNull() ?: 7
        val report = ai.frankenai.nativeapp.util.InsightsEngine.generateReport(context, days)
        val formatted = ai.frankenai.nativeapp.util.InsightsEngine.formatReport(report)

        return CommandOutput(output = formatted, exitCode = 0)
    }

    private suspend fun handleMemory(context: Context, args: List<String>): CommandOutput {
        if (args.isEmpty()) {
            return CommandOutput(
                output = colored("Usage: memory <query>", Colors.YELLOW),
                exitCode = 1
            )
        }

        val query = args.joinToString(" ")
        val results = ai.frankenai.nativeapp.memory.MemorySearchEngine.search(context, query)

        return CommandOutput(
            output = if (results.isEmpty()) {
                colored("No memories found for: $query", Colors.YELLOW)
            } else {
                buildString {
                    appendLine(colored("Search Results for: $query", Colors.BRIGHT_YELLOW))
                    appendLine()
                    results.forEachIndexed { index, result ->
                        appendLine("${bold("${index + 1}.")} ${colored(result.date, Colors.CYAN)}")
                        appendLine(dim(result.snippet))
                        appendLine()
                    }
                }
            },
            exitCode = 0
        )
    }

    private suspend fun handleSkills(context: Context, args: List<String>): CommandOutput {
        val skillsDir = File(context.filesDir, "openclaw/workspace/skills")
        if (!skillsDir.exists()) {
            return CommandOutput(
                output = colored("No skills directory found", Colors.YELLOW),
                exitCode = 0
            )
        }

        val skills = skillsDir.listFiles { f -> f.isDirectory } ?: emptyArray()

        return CommandOutput(
            output = buildString {
                appendLine(colored("Available Skills:", Colors.BRIGHT_YELLOW))
                appendLine()
                skills.forEach { skillDir ->
                    val skillFile = File(skillDir, "SKILL.md")
                    if (skillFile.exists()) {
                        val content = skillFile.readText()
                        val name = content.lines().firstOrNull { it.startsWith("# ") }?.substring(2) ?: skillDir.name
                        appendLine("  ${colored("�?, Colors.GREEN)} $name")
                    }
                }
                if (skills.isEmpty()) {
                    appendLine(dim("  No skills installed"))
                }
            },
            exitCode = 0
        )
    }

    private suspend fun handleStatus(context: Context): CommandOutput {
        val securityStats = ai.frankenai.nativeapp.security.SandboxSecurity.getSecurityStats(context)
        val trajectoryStats = ai.frankenai.nativeapp.util.TrajectoryRecorder.getTrajectoryStats(context)

        return CommandOutput(
            output = buildString {
                appendLine(colored("frankenAI Status:", Colors.BRIGHT_YELLOW))
                appendLine()
                appendLine("  ${bold("Security Level:")} ${colored(ai.frankenai.nativeapp.security.SandboxSecurity.toString(), Colors.GREEN)}")
                appendLine("  ${bold("Trajectories:")} ${trajectoryStats.totalTrajectories}")
                appendLine("  ${bold("Success Rate:")} ${"%.1f".format(trajectoryStats.successRate * 100)}%")
                appendLine("  ${bold("Security Checks:")} ${securityStats.totalChecks}")
                appendLine("  ${bold("Blocked:")} ${securityStats.blockedCount}")
            },
            exitCode = 0
        )
    }

    private fun handleConfig(context: Context, args: List<String>): CommandOutput {
        return CommandOutput(
            output = buildString {
                appendLine(colored("Current Configuration:", Colors.BRIGHT_YELLOW))
                appendLine()
                appendLine("  Theme: ${currentConfig.theme}")
                appendLine("  Show Timestamp: ${currentConfig.showTimestamp}")
                appendLine("  Show Prompt: ${currentConfig.showPrompt}")
                appendLine("  Max History: ${currentConfig.maxHistory}")
                appendLine("  Auto Save History: ${currentConfig.autoSaveHistory}")
            },
            exitCode = 0
        )
    }

    private fun handleTheme(args: List<String>): CommandOutput {
        if (args.isEmpty()) {
            return CommandOutput(
                output = colored("Usage: theme <dark|light|custom>", Colors.YELLOW),
                exitCode = 1
            )
        }

        val theme = args[0].lowercase()
        currentConfig = currentConfig.copy(theme = theme)

        return CommandOutput(
            output = colored("Theme changed to: $theme", Colors.GREEN),
            exitCode = 0
        )
    }

    private fun handleExit(): CommandOutput {
        return CommandOutput(
            output = colored("Goodbye!", Colors.YELLOW),
            exitCode = 0
        )
    }

    private fun handleUnknown(command: String): CommandOutput {
        return CommandOutput(
            output = colored("Unknown command: $command. Type 'help' for available commands.", Colors.RED),
            exitCode = 1
        )
    }

    // ========== 私有方法 ==========

    private suspend fun loadConfig(context: Context) {
        withContext(Dispatchers.IO) {
            try {
                val configFile = File(context.filesDir, CONFIG_FILE)
                if (configFile.exists()) {
                    val json = org.json.JSONObject(configFile.readText())
                    currentConfig = currentConfig.copy(
                        theme = json.optString("theme", "dark"),
                        showTimestamp = json.optBoolean("showTimestamp", true),
                        showPrompt = json.optBoolean("showPrompt", true),
                        maxHistory = json.optInt("maxHistory", 1000),
                        autoSaveHistory = json.optBoolean("autoSaveHistory", true)
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load config", e)
            }
        }
    }

    private suspend fun loadHistory(context: Context) {
        withContext(Dispatchers.IO) {
            try {
                val historyFile = File(context.filesDir, HISTORY_FILE)
                if (historyFile.exists()) {
                    commandHistory = historyFile.readLines().mapNotNull { line ->
                        try {
                            val json = org.json.JSONObject(line)
                            CommandHistory(
                                command = json.getString("command"),
                                timestamp = json.getLong("timestamp"),
                                success = json.getBoolean("success"),
                                output = json.optString("output", "")
                            )
                        } catch (e: Exception) {
                            null
                        }
                    }.toMutableList()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load history", e)
            }
        }
    }

    private suspend fun saveHistory(context: Context) {
        withContext(Dispatchers.IO) {
            try {
                val historyFile = File(context.filesDir, HISTORY_FILE)
                historyFile.writeText(
                    commandHistory.joinToString("\n") { entry ->
                        org.json.JSONObject().apply {
                            put("command", entry.command)
                            put("timestamp", entry.timestamp)
                            put("success", entry.success)
                            put("output", entry.output)
                        }.toString()
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save history", e)
            }
        }
    }

    data class CommandOutput(
        val output: String,
        val exitCode: Int
    )
}
