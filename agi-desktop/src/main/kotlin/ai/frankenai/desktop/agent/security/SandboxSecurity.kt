package ai.frankenai.desktop.agent.security

import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File

/**
 * Sandbox security manager enforcing command and path access policies.
 *
 * Provides three security levels:
 * - `UNRESTRICTED`: all commands and paths are allowed
 * - `STANDARD` (default): blocks known-dangerous commands and system-critical paths
 * - `STRICT`: additionally restricts common directories that could contain sensitive data
 *
 * The command blocklist is string-based and should be extended with regex patterns
 * for real production use. Path access control uses prefix matching on absolute paths.
 *
 * **Note**: The current implementation uses substring matching which can be bypassed
 * via encoding tricks. A production system should use AST-level command analysis.
 */
object SandboxSecurity {

    private const val TAG = "SandboxSecurity"

    enum class SecurityLevel {
        UNRESTRICTED,
        STANDARD,
        STRICT
    }

    private var currentLevel = SecurityLevel.STANDARD

    private val blockedCommands = setOf(
        "rm -rf /", "del /s /q C:\\", "format", "mkfs",
        "dd if=", ":(){ :|:& };:", "shutdown", "reboot",
        "taskkill /f", "kill -9 1", "systemctl stop"
    )

    private val blockedPaths = setOf(
        "/etc/passwd", "/etc/shadow", "/boot",
        "C:\\Windows\\System32\\config",
        "C:\\Windows\\System32\\SAM"
    )

    private val restrictedPaths = setOf(
        "/etc", "/boot", "/usr/bin", "/usr/sbin",
        "C:\\Windows", "C:\\Program Files",
        "C:\\Program Files (x86)"
    )

    fun setSecurityLevel(level: SecurityLevel) {
        currentLevel = level
        RuntimeLogger.i(TAG, "Security level set to: $level")
    }

    fun getSecurityLevel(): SecurityLevel = currentLevel

    fun validateCommand(command: String): SecurityCheck {
        val cmdLower = command.lowercase().trim()

        for (blocked in blockedCommands) {
            if (cmdLower.contains(blocked.lowercase())) {
                RuntimeLogger.w(TAG, "Blocked dangerous command: $command")
                return SecurityCheck.Denied("Dangerous command blocked: $blocked")
            }
        }

        if (currentLevel == SecurityLevel.STRICT) {
            val dangerousPatterns = listOf("sudo", "runas", "chmod 777", "icacls.*grant.*everyone", "net user", "net localgroup")
            for (pattern in dangerousPatterns) {
                if (cmdLower.contains(pattern)) {
                    return SecurityCheck.Denied("Command requires elevated privileges: blocked in strict mode")
                }
            }
        }

        if (currentLevel == SecurityLevel.STRICT) {
            val shellCommands = listOf("|", "&&", ";", "`", "$(")
            for (chain in shellCommands) {
                if (command.contains(chain)) {
                    return SecurityCheck.Denied("Command chaining blocked in strict mode")
                }
            }
        }

        return SecurityCheck.Allowed
    }

    fun validateFilePath(path: String, operation: FileOperation): SecurityCheck {
        val normalizedPath = try { File(path).canonicalPath } catch (_: Exception) { path }

        for (blocked in blockedPaths) {
            if (normalizedPath.startsWith(blocked, ignoreCase = true)) {
                return SecurityCheck.Denied("Access to system path blocked: $blocked")
            }
        }

        if (currentLevel == SecurityLevel.STRICT) {
            for (restricted in restrictedPaths) {
                if (normalizedPath.startsWith(restricted, ignoreCase = true)) {
                    return SecurityCheck.Denied("Access to restricted path blocked in strict mode: $restricted")
                }
            }
        }

        if (currentLevel == SecurityLevel.STANDARD && operation == FileOperation.WRITE) {
            for (restricted in restrictedPaths) {
                if (normalizedPath.startsWith(restricted, ignoreCase = true)) {
                    return SecurityCheck.Denied("Write access to system path blocked: $restricted")
                }
            }
        }

        return SecurityCheck.Allowed
    }

    fun validateToolAccess(toolName: String): SecurityCheck {
        if (currentLevel == SecurityLevel.UNRESTRICTED) return SecurityCheck.Allowed

        val restrictedTools = when (currentLevel) {
            SecurityLevel.STRICT -> setOf("execute_command", "execute_code", "delete_file", "move_file")
            SecurityLevel.STANDARD -> setOf("delete_file")
            SecurityLevel.UNRESTRICTED -> emptySet()
        }

        return if (toolName in restrictedTools) {
            SecurityCheck.Denied("Tool $toolName is restricted in $currentLevel mode")
        } else {
            SecurityCheck.Allowed
        }
    }

    enum class FileOperation { READ, WRITE, DELETE, EXECUTE }

    sealed class SecurityCheck {
        data object Allowed : SecurityCheck()
        data class Denied(val reason: String) : SecurityCheck()
        val isAllowed: Boolean get() = this is Allowed
    }
}
