package ai.frankenai.nativeapp.gateway

import android.util.Log
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class GatewayClient(
    val id: String = UUID.randomUUID().toString(),
    var role: GatewayRole = GatewayRole.OPERATOR
) {
    private var ws: GatewayHttpServer.GatewayWebSocket? = null
    private val subscriptions = ConcurrentHashMap.newKeySet<String>()

    fun attachWebSocket(webSocket: GatewayHttpServer.GatewayWebSocket) {
        this.ws = webSocket
    }

    fun send(event: GatewayEvent) {
        ws?.sendEvent(event)
    }

    fun sendRaw(json: JSONObject) {
        ws?.send(json.toString())
    }

    fun close() {
        ws?.close(
            fi.iki.elonen.NanoWSD.WebSocketFrame.CloseCode.NormalClosure,
            "Server shutdown",
            true
        )
        ws = null
    }

    fun subscribe(eventType: String) {
        subscriptions.add(eventType)
    }

    fun unsubscribe(eventType: String) {
        subscriptions.remove(eventType)
    }

    fun shouldReceiveEvent(event: GatewayEvent): Boolean {
        if (subscriptions.isEmpty()) return true
        return subscriptions.contains(event::class.java.simpleName)
    }

    fun isConnected(): Boolean = ws?.isOpen == true
}
