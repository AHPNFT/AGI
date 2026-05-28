package ai.frankenai.nativeapp.mcp

import android.content.Context
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.atomic.AtomicInteger

class McpServer {
    companion object {
        private const val TAG = "McpServer"
    }

    private val tools = mutableMapOf<String, McpTool>()
    private val requestId = AtomicInteger(0)

    data class McpTool(
        val name: String,
        val description: String,
        val parameters: JSONObject,
        val handler: suspend (JSONObject) -> McpResult
    )

    sealed class McpResult {
        data class Success(val content: List<McpContent>) : McpResult()
        data class Error(val message: String) : McpResult()
    }

    sealed class McpContent {
        data class TextContent(val text: String) : McpContent()
        data class ImageContent(val data: String, val mimeType: String) : McpContent()
    }

    fun registerTool(tool: McpTool) {
        tools[tool.name] = tool
        Log.d(TAG, "Registered MCP tool: ${tool.name}")
    }

    fun unregisterTool(name: String) {
        tools.remove(name)
    }

    fun listTools(): List<JSONObject> {
        return tools.values.map { tool ->
            JSONObject().apply {
                put("name", tool.name)
                put("description", tool.description)
                put("inputSchema", tool.parameters)
            }
        }
    }

    fun getToolCount(): Int = tools.size

    suspend fun handleRequest(request: JSONObject): JSONObject {
        return withContext(Dispatchers.IO) {
            val method = request.optString("method")
            val id = request.optInt("id", -1)
            val params = request.optJSONObject("params") ?: JSONObject()

            try {
                val result = when (method) {
                    "initialize" -> handleInitialize(params)
                    "initialized" -> McpResult.Success(listOf(McpContent.TextContent("{}")))
                    "ping" -> McpResult.Success(listOf(McpContent.TextContent("{}")))
                    "tools/list" -> handleToolsList(params)
                    "tools/call" -> handleToolCall(params)
                    "resources/list" -> handleResourcesList()
                    "resources/read" -> handleResourcesRead(params)
                    "prompts/list" -> handlePromptsList()
                    "prompts/get" -> handlePromptsGet(params)
                    "logging/setLevel" -> handleSetLogLevel(params)
                    else -> McpResult.Error("Unknown method: $method")
                }

                buildResponse(id, result)
            } catch (e: Exception) {
                Log.e(TAG, "MCP request failed", e)
                buildErrorResponse(id, e.message ?: "Internal error")
            }
        }
    }

    private fun handleInitialize(params: JSONObject): McpResult {
        return McpResult.Success(listOf(
            McpContent.TextContent(
                """{"protocolVersion":"2024-11-05","capabilities":{"tools":{"listChanged":true},"resources":{"subscribe":true},"prompts":{"listChanged":true},"logging":{}},"serverInfo":{"name":"frankenAI-MCP","version":"1.0.0"}}"""
            )
        ))
    }

    private fun handleToolsList(params: JSONObject): McpResult {
        val toolsList = listTools()
        val content = JSONObject().apply {
            put("tools", JSONArray(toolsList))
        }.toString()

        return McpResult.Success(listOf(McpContent.TextContent(content)))
    }

    private suspend fun handleToolCall(params: JSONObject): McpResult {
        val toolName = params.optString("name")
        val arguments = params.optJSONObject("arguments") ?: JSONObject()

        val tool = tools[toolName]
        if (tool == null) {
            return McpResult.Error("Tool not found: $toolName")
        }

        return try {
            tool.handler(arguments)
        } catch (e: Exception) {
            McpResult.Error("Tool execution failed: ${e.message}")
        }
    }

    private fun handleResourcesList(): McpResult {
        val resources = JSONArray()
        val content = JSONObject().apply {
            put("resources", resources)
        }.toString()
        return McpResult.Success(listOf(McpContent.TextContent(content)))
    }

    private fun handleResourcesRead(params: JSONObject): McpResult {
        val uri = params.optString("uri")
        return McpResult.Error("Resource not found: $uri")
    }

    private fun handlePromptsList(): McpResult {
        val prompts = JSONArray()
        val content = JSONObject().apply {
            put("prompts", prompts)
        }.toString()
        return McpResult.Success(listOf(McpContent.TextContent(content)))
    }

    private fun handlePromptsGet(params: JSONObject): McpResult {
        val name = params.optString("name")
        return McpResult.Error("Prompt not found: $name")
    }

    private fun handleSetLogLevel(params: JSONObject): McpResult {
        val level = params.optString("level", "info")
        Log.i(TAG, "MCP log level set to: $level")
        return McpResult.Success(listOf(McpContent.TextContent("{}")))
    }

    private fun buildResponse(id: Int, result: McpResult): JSONObject {
        return JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", id)

            when (result) {
                is McpResult.Success -> {
                    put("result", JSONObject().apply {
                        put("content", JSONArray().apply {
                            result.content.forEach { content ->
                                when (content) {
                                    is McpContent.TextContent -> put(JSONObject().apply {
                                        put("type", "text")
                                        put("text", content.text)
                                    })
                                    is McpContent.ImageContent -> put(JSONObject().apply {
                                        put("type", "image")
                                        put("data", content.data)
                                        put("mimeType", content.mimeType)
                                    })
                                }
                            }
                        })
                    })
                }
                is McpResult.Error -> {
                    put("error", JSONObject().apply {
                        put("code", -32603)
                        put("message", result.message)
                    })
                }
            }
        }
    }

    private fun buildErrorResponse(id: Int, message: String): JSONObject {
        return JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", id)
            put("error", JSONObject().apply {
                put("code", -32603)
                put("message", message)
            })
        }
    }
}

class StdioMcpServer(
    private val mcpServer: McpServer
) {
    companion object {
        private const val TAG = "StdioMcpServer"
    }

    suspend fun start() {
        withContext(Dispatchers.IO) {
            Log.i(TAG, "Starting stdio MCP server")

            val reader = BufferedReader(InputStreamReader(System.`in`))
            val writer = OutputStreamWriter(System.out)

            while (true) {
                try {
                    val line = reader.readLine()
                    if (line == null) break

                    val request = JSONObject(line)
                    val response = mcpServer.handleRequest(request)
                    writer.write(response.toString())
                    writer.write("\n")
                    writer.flush()
                } catch (e: Exception) {
                    Log.e(TAG, "Stdio MCP server error", e)
                }
            }
        }
    }
}

class HttpMcpServer(
    private val mcpServer: McpServer,
    private val port: Int = 3001
) {
    companion object {
        private const val TAG = "HttpMcpServer"
    }

    private var nanoServer: NanoHTTPD? = null

    suspend fun start() {
        withContext(Dispatchers.IO) {
            Log.i(TAG, "Starting HTTP MCP server on port $port")

            nanoServer = object : NanoHTTPD(port) {
                override fun serve(session: IHTTPSession): Response {
                    return when (session.method) {
                        Method.POST -> {
                            try {
                                val content = StringBuilder()
                                val parms = mutableMapOf<String, String>()
                                session.parseBody(parms)
                                parms["postData"]?.let { content.append(it) }

                                val requestJson = content.toString()
                                val request = JSONObject(requestJson)
                                val response = runBlocking { mcpServer.handleRequest(request) }

                                newFixedLengthResponse(
                                    Response.Status.OK,
                                    "application/json",
                                    response.toString()
                                )
                            } catch (e: Exception) {
                                Log.e(TAG, "MCP HTTP request error", e)
                                newFixedLengthResponse(
                                    Response.Status.INTERNAL_ERROR,
                                    "application/json",
                                    """{"jsonrpc":"2.0","error":{"code":-32603,"message":"${e.message}"}}"""
                                )
                            }
                        }
                        Method.GET -> {
                            when (session.uri) {
                                "/sse" -> handleSse(session)
                                "/health" -> newFixedLengthResponse(
                                    Response.Status.OK,
                                    "application/json",
                                    """{"status":"ok","tools":${mcpServer.getToolCount()}}"""
                                )
                                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
                            }
                        }
                        else -> newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, "text/plain", "Method not allowed")
                    }
                }

                private fun handleSse(session: IHTTPSession): Response {
                    return newFixedLengthResponse(Response.Status.OK, "text/event-stream", "").apply {
                        addHeader("Cache-Control", "no-cache")
                        addHeader("Connection", "keep-alive")
                        addHeader("Access-Control-Allow-Origin", "*")
                    }
                }
            }

            try {
                nanoServer?.start()
                Log.i(TAG, "HTTP MCP server started on port $port")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start HTTP MCP server", e)
            }
        }
    }

    fun stop() {
        nanoServer?.stop()
        nanoServer = null
        Log.i(TAG, "HTTP MCP server stopped")
    }

    suspend fun handleRequest(requestJson: String): String {
        val request = JSONObject(requestJson)
        val response = mcpServer.handleRequest(request)
        return response.toString()
    }
}

class McpToolBridge(private val mcpServer: McpServer) {
    companion object {
        private const val TAG = "McpToolBridge"
    }

    fun registerAgentTools(context: Context) {
        val toolRegistry = ai.frankenai.nativeapp.llm.ToolRegistry
        val allToolNames = toolRegistry.getAllToolNames()

        for (toolName in allToolNames) {
            val entry = toolRegistry.getEntry(toolName) ?: continue
            val schema = entry.schema

            val properties = JSONObject()
            val required = JSONArray()

            schema.parameters.forEach { (key, value) ->
                val propDef = JSONObject()
                when (value) {
                    is Map<*, *> -> {
                        value["type"]?.let { propDef.put("type", it) }
                        value["description"]?.let { propDef.put("description", it) }
                    }
                }
                properties.put(key, propDef)
            }

            val parametersJson = JSONObject().apply {
                put("type", "object")
                put("properties", properties)
                put("required", required)
            }

            mcpServer.registerTool(McpServer.McpTool(
                name = schema.name,
                description = schema.description,
                parameters = parametersJson,
                handler = { args ->
                    try {
                        val argMap = mutableMapOf<String, String>()
                        val keys = args.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            argMap[k] = args.get(k).toString()
                        }
                        val result = toolRegistry.dispatch(schema.name, argMap)
                        McpServer.McpResult.Success(
                            listOf(McpServer.McpContent.TextContent(result))
                        )
                    } catch (e: Exception) {
                        McpServer.McpResult.Error("Tool ${schema.name} failed: ${e.message}")
                    }
                }
            ))
        }

        Log.i(TAG, "Registered ${allToolNames.size} agent tools as MCP tools")
    }
}
