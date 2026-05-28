package ai.frankenai.nativeapp.agent.shell

import ai.frankenai.nativeapp.agent.tools.ToolResult
import ai.frankenai.nativeapp.util.RuntimeLogger
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

object ShellExecutor {

    private const val TAG = "ShellExecutor"

    fun execute(command: String, timeoutSeconds: Long = 10): ToolResult {
        return try {
            RuntimeLogger.i(TAG, "Executing: $command")
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            val output = StringBuilder()
            val error = StringBuilder()

            val outReader = BufferedReader(InputStreamReader(process.inputStream))
            val errReader = BufferedReader(InputStreamReader(process.errorStream))

            val outThread = Thread {
                outReader.forEachLine { output.appendLine(it) }
            }
            val errThread = Thread {
                errReader.forEachLine { error.appendLine(it) }
            }

            outThread.start()
            errThread.start()

            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                RuntimeLogger.w(TAG, "Command timed out: $command")
                return ToolResult.Error("Command timed out after ${timeoutSeconds}s")
            }

            outThread.join(1000)
            errThread.join(1000)

            outReader.close()
            errReader.close()

            val exitCode = process.exitValue()
            val result = output.toString().trim()
            val errResult = error.toString().trim()

            RuntimeLogger.i(TAG, "Exit=$exitCode, output=${result.take(100)}")

            if (exitCode == 0) {
                ToolResult.Success(if (result.isNotEmpty()) result else "Command executed successfully (no output)")
            } else {
                ToolResult.Error("Exit code $exitCode: ${errResult.ifEmpty { result }}")
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Shell exec error", e)
            ToolResult.Error("Shell error: ${e.message}")
        }
    }

    fun executeAdb(adbPath: String, command: String, timeoutSeconds: Long = 10): ToolResult {
        val fullCommand = "$adbPath $command"
        RuntimeLogger.i(TAG, "ADB command: $fullCommand")
        return execute(fullCommand, timeoutSeconds)
    }

    fun isCommandAvailable(command: String): Boolean {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", "which $command"))
            val result = BufferedReader(InputStreamReader(process.inputStream)).readLine()
            process.waitFor(3, TimeUnit.SECONDS)
            !result.isNullOrEmpty()
        } catch (_: Exception) {
            false
        }
    }
}
