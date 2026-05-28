package ai.frankenai.nativeapp.gateway

import android.util.Log
import org.json.JSONObject

class GatewayMethodRegistry {
    companion object {
        private const val TAG = "GatewayMethodRegistry"
    }

    private val methods = mutableMapOf<String, GatewayMethod>()

    interface GatewayMethod {
        val name: String
        val description: String
        val requiredRole: GatewayRole
        suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject
    }

    init {
        registerBuiltinMethods()
    }

    private fun registerBuiltinMethods() {
        register(object : GatewayMethod {
            override val name = "health.check"
            override val description = "Check server health"
            override val requiredRole = GatewayRole.OPERATOR
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                return JSONObject().apply {
                    put("status", "ok")
                    put("uptime", System.currentTimeMillis())
                    put("clients", 0)
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "config.get"
            override val description = "Get configuration"
            override val requiredRole = GatewayRole.ADMIN
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                val key = params.optString("key")
                return if (key.isEmpty()) {
                    JSONObject().apply {
                        put("config", JSONObject())
                    }
                } else {
                    JSONObject().apply {
                        put("key", key)
                        put("value", JSONObject.NULL)
                    }
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "config.set"
            override val description = "Set configuration"
            override val requiredRole = GatewayRole.ADMIN
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                val key = params.optString("key")
                val value = params.opt("value")
                return JSONObject().apply {
                    put("success", true)
                    put("key", key)
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "channels.list"
            override val description = "List all channels"
            override val requiredRole = GatewayRole.OPERATOR
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                return JSONObject().apply {
                    put("channels", org.json.JSONArray())
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "channels.status"
            override val description = "Get channel status"
            override val requiredRole = GatewayRole.OPERATOR
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                val channelId = params.optString("channelId")
                return JSONObject().apply {
                    put("channelId", channelId)
                    put("status", "unknown")
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "sessions.list"
            override val description = "List all sessions"
            override val requiredRole = GatewayRole.OPERATOR
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                return JSONObject().apply {
                    put("sessions", org.json.JSONArray())
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "sessions.delete"
            override val description = "Delete a session"
            override val requiredRole = GatewayRole.ADMIN
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                val sessionId = params.optString("sessionId")
                return JSONObject().apply {
                    put("success", true)
                    put("sessionId", sessionId)
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "cron.list"
            override val description = "List cron jobs"
            override val requiredRole = GatewayRole.OPERATOR
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                return JSONObject().apply {
                    put("jobs", org.json.JSONArray())
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "cron.add"
            override val description = "Add a cron job"
            override val requiredRole = GatewayRole.ADMIN
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                return JSONObject().apply {
                    put("success", true)
                    put("id", "new-job")
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "cron.remove"
            override val description = "Remove a cron job"
            override val requiredRole = GatewayRole.ADMIN
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                val jobId = params.optString("jobId")
                return JSONObject().apply {
                    put("success", true)
                    put("jobId", jobId)
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "agents.list"
            override val description = "List all agents"
            override val requiredRole = GatewayRole.OPERATOR
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                return JSONObject().apply {
                    put("agents", org.json.JSONArray())
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "skills.list"
            override val description = "List all skills"
            override val requiredRole = GatewayRole.OPERATOR
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                return JSONObject().apply {
                    put("skills", org.json.JSONArray())
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "secrets.list"
            override val description = "List secrets"
            override val requiredRole = GatewayRole.ADMIN
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                return JSONObject().apply {
                    put("secrets", org.json.JSONArray())
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "secrets.set"
            override val description = "Set a secret"
            override val requiredRole = GatewayRole.ADMIN
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                val key = params.optString("key")
                return JSONObject().apply {
                    put("success", true)
                    put("key", key)
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "system.restart"
            override val description = "Restart the server"
            override val requiredRole = GatewayRole.ADMIN
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                return JSONObject().apply {
                    put("success", true)
                    put("message", "Restart initiated")
                }
            }
        })

        register(object : GatewayMethod {
            override val name = "system.shutdown"
            override val description = "Shutdown the server"
            override val requiredRole = GatewayRole.ADMIN
            override suspend fun execute(client: GatewayClient, params: JSONObject): JSONObject {
                return JSONObject().apply {
                    put("success", true)
                    put("message", "Shutdown initiated")
                }
            }
        })
    }

    fun register(method: GatewayMethod) {
        methods[method.name] = method
        Log.d(TAG, "Registered method: ${method.name}")
    }

    suspend fun execute(methodName: String, client: GatewayClient, params: JSONObject): JSONObject {
        val method = methods[methodName]
        if (method == null) {
            return JSONObject().apply {
                put("error", "Method not found: $methodName")
            }
        }

        if (client.role.ordinal < method.requiredRole.ordinal) {
            return JSONObject().apply {
                put("error", "Insufficient permissions. Required: ${method.requiredRole}")
            }
        }

        return try {
            method.execute(client, params)
        } catch (e: Exception) {
            Log.e(TAG, "Method execution failed: $methodName", e)
            JSONObject().apply {
                put("error", e.message ?: "Unknown error")
            }
        }
    }

    fun listMethods(): List<GatewayMethod> {
        return methods.values.toList()
    }
}
