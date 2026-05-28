package ai.frankenai.nativeapp.sandbox

import android.util.Log
import org.json.JSONObject
import java.io.File

data class SandboxPolicy(
    val allowedPaths: List<String>,
    val deniedPaths: List<String>,
    val allowedCommands: List<String>,
    val deniedCommands: List<String>,
    val maxExecutionTime: Long = 30000,
    val maxMemoryMB: Int = 512
)

class SandboxManager {
    companion object {
        private const val TAG = "SandboxManager"
    }

    private var policy = SandboxPolicy(
        allowedPaths = listOf("/tmp", "/data/data/ai.frankenai.nativeapp/files"),
        deniedPaths = listOf("/system", "/data/system", "/proc"),
        allowedCommands = listOf("ls", "cat", "echo", "grep", "find"),
        deniedCommands = listOf("rm -rf /", "mkfs", "fdisk", "mount")
    )

    fun setPolicy(newPolicy: SandboxPolicy) {
        policy = newPolicy
        Log.i(TAG, "Sandbox policy updated")
    }

    fun getPolicy(): SandboxPolicy = policy

    fun isPathAllowed(path: String): Boolean {
        val normalizedPath = File(path).canonicalPath

        if (policy.deniedPaths.any { normalizedPath.startsWith(it) }) {
            return false
        }

        return policy.allowedPaths.any { normalizedPath.startsWith(it) }
    }

    fun isCommandAllowed(command: String): Boolean {
        val baseCommand = command.split(" ").firstOrNull() ?: return false

        if (policy.deniedCommands.any { command.contains(it, ignoreCase = true) }) {
            return false
        }

        return policy.allowedCommands.isEmpty() || policy.allowedCommands.any { baseCommand == it }
    }

    suspend fun executeInSandbox(command: String): SandboxResult {
        if (!isCommandAllowed(command)) {
            return SandboxResult.Error("Command not allowed in sandbox: $command")
        }

        return try {
            val process = Runtime.getRuntime().exec(command)

            val timeout = policy.maxExecutionTime
            val completed = process.waitFor(timeout, java.util.concurrent.TimeUnit.MILLISECONDS)

            if (!completed) {
                process.destroy()
                return SandboxResult.Error("Command timed out after ${timeout}ms")
            }

            val output = process.inputStream.bufferedReader().readText()
            val error = process.errorStream.bufferedReader().readText()

            if (process.exitValue() == 0) {
                SandboxResult.Success(output.ifEmpty { error })
            } else {
                SandboxResult.Error(error.ifEmpty { "Command failed with exit code ${process.exitValue()}" })
            }
        } catch (e: Exception) {
            SandboxResult.Error("Sandbox execution failed: ${e.message}")
        }
    }
}

sealed class SandboxResult {
    data class Success(val output: String) : SandboxResult()
    data class Error(val message: String) : SandboxResult()
}
