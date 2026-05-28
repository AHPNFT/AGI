package ai.frankenai.nativeapp.security

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.regex.Pattern

/**
 * 沙箱安全系统 �?学习 OpenClaw 的安全默认设�?
 * 
 * 功能�?
 * 1. 文件系统沙箱（限制可访问路径�?
 * 2. 命令白名单（限制可执行命令）
 * 3. 网络请求限制
 * 4. 敏感操作确认
 * 5. 安全审计日志
 */
object SandboxSecurity {
    private const val TAG = "SandboxSecurity"
    private const val SECURITY_CONFIG = "security_config.json"
    private const val AUDIT_LOG = "security_audit.log"

    // 安全级别
    enum class SecurityLevel {
        STRICT,      // 最严格：只允许白名�?
        MODERATE,    // 中等：允许部分操�?
        RELAXED      // 宽松：只阻止危险操作
    }

    // 默认配置
    object Defaults {
        val ALLOWED_DIRS = listOf(
            "openclaw/workspace",
            "agi_memory",
            "agi_skills",
            "agi_tools",
            "agi_backups",
            "voice/stt",
            "voice/tts"
        )

        val ALLOWED_COMMANDS = listOf(
            "ls", "cat", "grep", "find", "wc", "head", "tail",
            "mkdir", "touch", "cp", "mv", "rm",
            "echo", "date", "whoami", "pwd",
            "chmod", "chown"
        )

        val BLOCKED_COMMANDS = listOf(
            "rm -rf /", "sudo", "su", "dd", "mkfs",
            "shutdown", "reboot", "halt", "poweroff",
            "iptables", "kill", "pkill", "killall",
            "wget", "curl", "nc", "netcat",
            "chmod 777", "chown root"
        )

        val BLOCKED_PATTERNS = listOf(
            Pattern.compile("rm\\s+-rf\\s+/"),
            Pattern.compile("sudo\\s+.*"),
            Pattern.compile("su\\s+.*"),
            Pattern.compile("dd\\s+if=.*of=/dev/.*"),
            Pattern.compile(">\\s*/dev/sd.*"),
            Pattern.compile("chmod\\s+777\\s+/"),
            Pattern.compile("curl\\s+.*\\|\\s*bash"),
            Pattern.compile("wget\\s+.*\\|\\s*sh")
        )

        val SENSITIVE_DIRS = listOf(
            "/system", "/data", "/proc", "/sys",
            "/dev", "/boot", "/etc/passwd",
            "/etc/shadow", "/root"
        )
    }

    // 当前安全级别
    private var currentLevel = SecurityLevel.STRICT

    // 审计日志
    private val auditLog = mutableListOf<AuditEntry>()

    data class AuditEntry(
        val timestamp: Long,
        val action: String,
        val details: String,
        val allowed: Boolean,
        val reason: String
    )

    data class SecurityConfig(
        val level: SecurityLevel,
        val allowedDirs: List<String>,
        val allowedCommands: List<String>,
        val blockedCommands: List<String>,
        val maxFileSize: Long,
        val maxCommandOutput: Int
    )

    /**
     * 初始化安全系�?
     */
    fun initialize(context: Context, level: SecurityLevel = SecurityLevel.STRICT) {
        currentLevel = level
        Log.i(TAG, "Sandbox security initialized: $level")
    }

    /**
     * 检查文件路径是否允许访�?
     */
    suspend fun checkFileAccess(context: Context, path: String): AccessResult {
        return withContext(Dispatchers.IO) {
            try {
                val normalizedPath = normalizePath(path)
                
                // 检查是否在敏感目录
                for (sensitiveDir in Defaults.SENSITIVE_DIRS) {
                    if (normalizedPath.startsWith(sensitiveDir)) {
                        val result = AccessResult(
                            allowed = false,
                            reason = "Access to sensitive directory blocked: $sensitiveDir"
                        )
                        logAudit(context, "FILE_ACCESS", path, false, result.reason)
                        return@withContext result
                    }
                }

                // 根据安全级别检�?
                when (currentLevel) {
                    SecurityLevel.STRICT -> {
                        val allowed = Defaults.ALLOWED_DIRS.any { allowedDir ->
                            normalizedPath.contains(allowedDir)
                        }
                        val result = AccessResult(
                            allowed = allowed,
                            reason = if (allowed) "Allowed" else "Path not in allowed directories"
                        )
                        logAudit(context, "FILE_ACCESS", path, allowed, result.reason)
                        result
                    }
                    SecurityLevel.MODERATE -> {
                        // 允许工作目录内的访问
                        val workspaceDir = File(context.filesDir, "openclaw/workspace").absolutePath
                        val allowed = normalizedPath.startsWith(workspaceDir)
                        val result = AccessResult(
                            allowed = allowed,
                            reason = if (allowed) "Allowed" else "Path outside workspace"
                        )
                        logAudit(context, "FILE_ACCESS", path, allowed, result.reason)
                        result
                    }
                    SecurityLevel.RELAXED -> {
                        // 只阻止敏感目�?
                        val result = AccessResult(
                            allowed = true,
                            reason = "Relaxed mode: allowing access"
                        )
                        logAudit(context, "FILE_ACCESS", path, true, result.reason)
                        result
                    }
                }
            } catch (e: Exception) {
                val result = AccessResult(
                    allowed = false,
                    reason = "Error checking access: ${e.message}"
                )
                logAudit(context, "FILE_ACCESS", path, false, result.reason)
                result
            }
        }
    }

    /**
     * 检查命令是否允许执�?
     */
    suspend fun checkCommand(context: Context, command: String): CommandResult {
        return withContext(Dispatchers.IO) {
            try {
                val normalizedCommand = command.trim().lowercase()

                // 检查危险模�?
                for (pattern in Defaults.BLOCKED_PATTERNS) {
                    if (pattern.matcher(normalizedCommand).find()) {
                        val result = CommandResult(
                            allowed = false,
                            reason = "Command matches blocked pattern"
                        )
                        logAudit(context, "COMMAND_CHECK", command, false, result.reason)
                        return@withContext result
                    }
                }

                // 检查明确阻止的命令
                for (blocked in Defaults.BLOCKED_COMMANDS) {
                    if (normalizedCommand.startsWith(blocked.lowercase())) {
                        val result = CommandResult(
                            allowed = false,
                            reason = "Command is explicitly blocked: $blocked"
                        )
                        logAudit(context, "COMMAND_CHECK", command, false, result.reason)
                        return@withContext result
                    }
                }

                // 根据安全级别检�?
                when (currentLevel) {
                    SecurityLevel.STRICT -> {
                        val baseCommand = normalizedCommand.split(" ").first()
                        val allowed = Defaults.ALLOWED_COMMANDS.contains(baseCommand)
                        val result = CommandResult(
                            allowed = allowed,
                            reason = if (allowed) "Command in whitelist" else "Command not in whitelist"
                        )
                        logAudit(context, "COMMAND_CHECK", command, allowed, result.reason)
                        result
                    }
                    SecurityLevel.MODERATE, SecurityLevel.RELAXED -> {
                        val result = CommandResult(
                            allowed = true,
                            reason = "Command allowed in ${currentLevel.name.lowercase()} mode"
                        )
                        logAudit(context, "COMMAND_CHECK", command, true, result.reason)
                        result
                    }
                }
            } catch (e: Exception) {
                val result = CommandResult(
                    allowed = false,
                    reason = "Error checking command: ${e.message}"
                )
                logAudit(context, "COMMAND_CHECK", command, false, result.reason)
                result
            }
        }
    }

    /**
     * 检查网络请求是否允�?
     */
    suspend fun checkNetworkRequest(context: Context, url: String): NetworkResult {
        return withContext(Dispatchers.IO) {
            try {
                // 阻止本地网络访问
                if (url.contains("localhost") || url.contains("127.0.0.1") || url.contains("192.168.")) {
                    val result = NetworkResult(
                        allowed = false,
                        reason = "Local network access blocked"
                    )
                    logAudit(context, "NETWORK_CHECK", url, false, result.reason)
                    return@withContext result
                }

                // 阻止内部域名
                val blockedDomains = listOf(
                    ".local", ".internal", ".corp", ".lan"
                )
                if (blockedDomains.any { url.contains(it) }) {
                    val result = NetworkResult(
                        allowed = false,
                        reason = "Internal domain access blocked"
                    )
                    logAudit(context, "NETWORK_CHECK", url, false, result.reason)
                    return@withContext result
                }

                val result = NetworkResult(
                    allowed = true,
                    reason = "Network request allowed"
                )
                logAudit(context, "NETWORK_CHECK", url, true, result.reason)
                result
            } catch (e: Exception) {
                val result = NetworkResult(
                    allowed = false,
                    reason = "Error checking network: ${e.message}"
                )
                logAudit(context, "NETWORK_CHECK", url, false, result.reason)
                result
            }
        }
    }

    /**
     * 获取安全审计日志
     */
    suspend fun getAuditLog(context: Context, limit: Int = 50): List<AuditEntry> {
        return withContext(Dispatchers.IO) {
            val logFile = File(context.filesDir, AUDIT_LOG)
            if (!logFile.exists()) return@withContext emptyList()

            logFile.readLines()
                .reversed()
                .take(limit)
                .mapNotNull { line ->
                    try {
                        val parts = line.split("|", limit = 5)
                        if (parts.size == 5) {
                            AuditEntry(
                                timestamp = parts[0].toLong(),
                                action = parts[1],
                                details = parts[2],
                                allowed = parts[3].toBoolean(),
                                reason = parts[4]
                            )
                        } else {
                            null
                        }
                    } catch (e: Exception) {
                        null
                    }
                }
        }
    }

    /**
     * 获取安全统计
     */
    suspend fun getSecurityStats(context: Context): SecurityStats {
        return withContext(Dispatchers.IO) {
            val auditLog = getAuditLog(context, limit = 1000)
            
            SecurityStats(
                totalChecks = auditLog.size,
                allowedCount = auditLog.count { it.allowed },
                blockedCount = auditLog.count { !it.allowed },
                blockRate = if (auditLog.isNotEmpty()) {
                    auditLog.count { !it.allowed }.toDouble() / auditLog.size
                } else {
                    0.0
                },
                topBlockedActions = auditLog
                    .filter { !it.allowed }
                    .groupBy { it.action }
                    .mapValues { it.value.size }
                    .entries
                    .sortedByDescending { it.value }
                    .take(5)
                    .associate { it.toPair() }
            )
        }
    }

    // ========== 私有方法 ==========

    private fun normalizePath(path: String): String {
        return File(path).canonicalPath
    }

    private fun logAudit(
        context: Context,
        action: String,
        details: String,
        allowed: Boolean,
        reason: String
    ) {
        try {
            val entry = AuditEntry(
                timestamp = System.currentTimeMillis(),
                action = action,
                details = details,
                allowed = allowed,
                reason = reason
            )
            auditLog.add(entry)

            // 持久化到文件
            val logFile = File(context.filesDir, AUDIT_LOG)
            val line = "${entry.timestamp}|${entry.action}|${entry.details}|${entry.allowed}|${entry.reason}\n"
            logFile.appendText(line)

            // 保持日志文件大小
            if (logFile.length() > 1024 * 1024) { // 1MB
                val lines = logFile.readLines()
                val recentLines = lines.takeLast(1000)
                logFile.writeText(recentLines.joinToString("\n") + "\n")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to log audit", e)
        }
    }

    data class AccessResult(
        val allowed: Boolean,
        val reason: String
    )

    data class CommandResult(
        val allowed: Boolean,
        val reason: String
    )

    data class NetworkResult(
        val allowed: Boolean,
        val reason: String
    )

    data class SecurityStats(
        val totalChecks: Int,
        val allowedCount: Int,
        val blockedCount: Int,
        val blockRate: Double,
        val topBlockedActions: Map<String, Int>
    )
}
