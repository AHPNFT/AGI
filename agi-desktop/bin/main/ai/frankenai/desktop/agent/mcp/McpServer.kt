package ai.frankenai.desktop.agent.mcp

import ai.frankenai.desktop.llm.ToolDefinition
import ai.frankenai.desktop.llm.ToolRegistry
import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket

class McpServer(private val port: Int = 5100) {

    private var serverSocket: ServerSocket? = null
    private var isRunning = false
    private var serverThread: Thread? = null

    fun start() {
        if (isRunning) return
        isRunning = true
        serverThread = Thread {
            try {
                serverSocket = ServerSocket(port)
                RuntimeLogger.i(TAG, "MCP Server started on port $port")
                while (isRunning) {
                    try {
                        val client = serverSocket?.accept() ?: break
                        Thread { handleClient(client) }.start()
                    } catch (_: Exception) {
                        if (!isRunning) break
                    }
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "MCP Server error: ${e.message}")
            }
        }
        serverThread?.isDaemon = true
        serverThread?.start()
    }

    fun stop() {
        isRunning = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverThread?.interrupt()
        RuntimeLogger.i(TAG, "MCP Server stopped")
    }

    private fun handleClient(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val writer = PrintWriter(socket.getOutputStream(), true)
            var currentId: JsonPrimitive = JsonPrimitive(0)

            while (isRunning && !socket.isClosed) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue

                try {
                    val request = Json.parseToJsonElement(line).jsonObject
                    currentId = request["id"]?.jsonPrimitive ?: JsonPrimitive(0)
                    val method = request["method"]?.jsonPrimitive?.content ?: ""
                    val params = request["params"]?.jsonObject

                    val response = when (method) {
                        "initialize" -> handleInitialize(currentId, params)
                        "tools/list" -> handleToolsList(currentId)
                        "tools/call" -> handleToolsCall(currentId, params)
                        "resources/list" -> handleResourcesList(currentId)
                        "prompts/list" -> handlePromptsList(currentId)
                        "ping" -> buildResponse(currentId, buildJsonObject { put("status", "ok") })
                        else -> buildError(currentId, -32601, "Method not found: $method")
                    }
                    writer.println(response)
                } catch (e: Exception) {
                    writer.println(buildError(currentId, -32700, "Parse error: ${e.message}"))
                }
            }
        } catch (_: Exception) {} finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun handleInitialize(id: JsonPrimitive, params: JsonObject?): String {
        val result = buildJsonObject {
            put("protocolVersion", "2024-11-05")
            put("capabilities", buildJsonObject {
                put("tools", buildJsonObject { put("listChanged", true) })
                put("resources", buildJsonObject { put("subscribe", false) })
            })
            put("serverInfo", buildJsonObject {
                put("name", "AGI Desktop MCP Server")
                put("version", "1.0.0")
            })
        }
        return buildResponse(id, result)
    }

    private fun handleToolsList(id: JsonPrimitive): String {
        val tools = ToolRegistry.getAllToolNames().map { name ->
            val entry = ToolRegistry.getEntry(name)
            val def = entry?.schema
            buildJsonObject {
                put("name", name)
                put("description", def?.description ?: entry?.description ?: "")
                put("inputSchema", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        if (def != null) {
                            for ((paramName, param) in def.parameters) {
                                put(paramName, buildJsonObject {
                                    put("type", param.type)
                                    put("description", param.description)
                                })
                            }
                        }
                    })
                })
            }
        }

        val result = buildJsonObject {
            put("tools", JsonArray(tools))
        }
        return buildResponse(id, result)
    }

    private fun handleToolsCall(id: JsonPrimitive, params: JsonObject?): String {
        if (params == null) return buildError(id, -32602, "Missing params")

        val toolName = params["name"]?.jsonPrimitive?.content ?: return buildError(id, -32602, "Missing tool name")
        val arguments = params["arguments"]?.jsonObject ?: buildJsonObject {}

        val argsMap = arguments.mapValues { (_, v) ->
            when (v) {
                is JsonPrimitive -> v.content
                is JsonArray -> v.toString()
                is JsonObject -> v.toString()
                else -> v.toString()
            }
        }

        val result = ToolRegistry.dispatch(toolName, argsMap)

        val responseResult = buildJsonObject {
            put("content", JsonArray(listOf(
                buildJsonObject {
                    put("type", "text")
                    put("text", result)
                }
            )))
        }
        return buildResponse(id, responseResult)
    }

    private fun handleResourcesList(id: JsonPrimitive): String {
        val result = buildJsonObject {
            put("resources", JsonArray(emptyList()))
        }
        return buildResponse(id, result)
    }

    private fun handlePromptsList(id: JsonPrimitive): String {
        val result = buildJsonObject {
            put("prompts", JsonArray(emptyList()))
        }
        return buildResponse(id, result)
    }

    private fun buildResponse(id: JsonPrimitive, result: JsonObject): String {
        return buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("result", result)
        }.toString()
    }

    private fun buildError(id: JsonPrimitive, code: Int, message: String): String {
        return buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("error", buildJsonObject {
                put("code", code)
                put("message", message)
            })
        }.toString()
    }

    fun isRunning(): Boolean = isRunning

    fun getPort(): Int = port

    companion object {
        private const val TAG = "McpServer"
    }
}
