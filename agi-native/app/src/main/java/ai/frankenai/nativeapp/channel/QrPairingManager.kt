package ai.frankenai.nativeapp.channel

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.UUID

data class QrCodeState(
    val qrData: String = "",
    val qrImageUrl: String = "",
    val status: QrStatus = QrStatus.IDLE,
    val expiresAt: Long = 0,
    val token: String = "",
    val gatewayUrl: String = "",
    val extra: Map<String, String> = emptyMap(),
    val errorMessage: String = ""
)

enum class QrStatus {
    IDLE,
    GENERATING,
    WAITING_FOR_SCAN,
    SCANNED_WAITING_CONFIRM,
    CONNECTED,
    EXPIRED,
    ERROR
}

class QrPairingManager(private val context: Context) {

    companion object {
        private const val TAG = "QrPairingManager"
        private const val QR_SIZE = 512
        private const val GATEWAY_PORT = 8915
        private const val BOOTSTRAP_TOKEN_LENGTH = 32
        private const val SETUP_CODE_TTL_MS = 10 * 60 * 1000L

        private val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    }

    private val activeBootstrapTokens = mutableMapOf<String, BootstrapTokenInfo>()

    data class BootstrapTokenInfo(
        val token: String,
        val createdAt: Long,
        val expiresAt: Long
    )

    suspend fun generateGatewayQrCode(): QrCodeState {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "[QR生成] 开始生成Gateway配对二维�?)

                val gatewayUrl = resolveGatewayUrl()
                if (gatewayUrl == null) {
                    val msg = "无法解析Gateway地址：所有网络接口均不可�?
                    Log.e(TAG, "[QR生成] $msg")
                    return@withContext QrCodeState(
                        status = QrStatus.ERROR,
                        errorMessage = msg
                    )
                }
                Log.d(TAG, "[QR生成] Gateway地址: $gatewayUrl")

                val bootstrapToken = generateBootstrapToken()
                Log.d(TAG, "[QR生成] Bootstrap Token已生�?(长度: ${bootstrapToken.length})")

                val now = System.currentTimeMillis()
                val expiresAt = now + SETUP_CODE_TTL_MS
                Log.d(TAG, "[QR生成] 过期时间: ${expiresAt - now}ms �?)

                activeBootstrapTokens[bootstrapToken] = BootstrapTokenInfo(
                    token = bootstrapToken,
                    createdAt = now,
                    expiresAt = expiresAt
                )

                val setupPayload = JSONObject().apply {
                    put("url", gatewayUrl)
                    put("bootstrapToken", bootstrapToken)
                }.toString()
                Log.d(TAG, "[QR生成] 配对载荷: $setupPayload")

                val setupCode = encodeSetupCode(setupPayload)
                Log.d(TAG, "[QR生成] Setup Code编码完成 (长度: ${setupCode.length})")

                val qrPayload = JSONObject().apply {
                    put("setupCode", setupCode)
                }.toString()
                Log.d(TAG, "[QR生成] 最终二维码载荷: $qrPayload")

                Log.d(TAG, "[QR生成] 二维码生成成�?)
                QrCodeState(
                    qrData = qrPayload,
                    qrImageUrl = "",
                    status = QrStatus.WAITING_FOR_SCAN,
                    expiresAt = expiresAt,
                    token = bootstrapToken,
                    gatewayUrl = gatewayUrl
                )
            } catch (e: Exception) {
                val msg = "二维码生成异�? ${e.javaClass.simpleName} - ${e.message}"
                Log.e(TAG, "[QR生成] $msg", e)
                QrCodeState(
                    status = QrStatus.ERROR,
                    errorMessage = msg
                )
            }
        }
    }

    suspend fun checkPairingStatus(bootstrapToken: String): QrCodeState {
        return withContext(Dispatchers.IO) {
            try {
                val tokenInfo = activeBootstrapTokens[bootstrapToken]
                if (tokenInfo == null) {
                    return@withContext QrCodeState(status = QrStatus.EXPIRED)
                }

                if (System.currentTimeMillis() > tokenInfo.expiresAt) {
                    activeBootstrapTokens.remove(bootstrapToken)
                    return@withContext QrCodeState(status = QrStatus.EXPIRED)
                }

                QrCodeState(status = QrStatus.WAITING_FOR_SCAN)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to check pairing status", e)
                QrCodeState(status = QrStatus.ERROR)
            }
        }
    }

    suspend fun approvePairing(bootstrapToken: String, deviceId: String, deviceName: String): QrCodeState {
        return withContext(Dispatchers.IO) {
            try {
                val tokenInfo = activeBootstrapTokens[bootstrapToken]
                if (tokenInfo == null) {
                    return@withContext QrCodeState(status = QrStatus.ERROR)
                }

                if (System.currentTimeMillis() > tokenInfo.expiresAt) {
                    activeBootstrapTokens.remove(bootstrapToken)
                    return@withContext QrCodeState(status = QrStatus.EXPIRED)
                }

                val deviceToken = generateDeviceToken()

                activeBootstrapTokens.remove(bootstrapToken)

                QrCodeState(
                    status = QrStatus.CONNECTED,
                    token = deviceToken,
                    extra = mapOf(
                        "device_id" to deviceId,
                        "device_name" to deviceName
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to approve pairing", e)
                QrCodeState(status = QrStatus.ERROR)
            }
        }
    }

    suspend fun pollQrStatus(
        platform: String,
        qrcode: String,
        extra: Map<String, String> = emptyMap(),
        maxAttempts: Int = 60,
        intervalMs: Long = 5000
    ): QrCodeState {
        for (i in 0 until maxAttempts) {
            val state = when (platform) {
                "gateway", "weixin" -> checkPairingStatus(qrcode)
                else -> QrCodeState(status = QrStatus.ERROR)
            }

            if (state.status == QrStatus.CONNECTED) {
                return state
            }

            if (state.status == QrStatus.EXPIRED || state.status == QrStatus.ERROR) {
                return state
            }

            delay(intervalMs)
        }

        return QrCodeState(status = QrStatus.EXPIRED)
    }

    fun generateQrBitmap(text: String, size: Int = QR_SIZE): Bitmap? {
        return try {
            val hints = hashMapOf<EncodeHintType, Any>()
            hints[EncodeHintType.MARGIN] = 1
            hints[EncodeHintType.ERROR_CORRECTION] = com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M

            val writer = QRCodeWriter()
            val bitMatrix = writer.encode(text, BarcodeFormat.QR_CODE, size, size, hints)

            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
            for (x in 0 until size) {
                for (y in 0 until size) {
                    bitmap.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                }
            }
            bitmap
        } catch (e: Exception) {
            Log.e(TAG, "Failed to generate QR bitmap", e)
            null
        }
    }

    private fun resolveGatewayUrl(): String? {
        Log.d(TAG, "[网络] 开始解析Gateway地址")

        val lanIp = getLanIpAddress()
        if (lanIp != null) {
            Log.d(TAG, "[网络] 找到局域网IP: $lanIp")
            return "ws://$lanIp:$GATEWAY_PORT"
        }

        Log.w(TAG, "[网络] 未找到局域网IP，尝试获取备用IP")
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                Log.d(TAG, "[网络] 检查网络接�? ${networkInterface.name} (isUp=${networkInterface.isUp}, isLoopback=${networkInterface.isLoopback})")
                if (networkInterface.isLoopback || !networkInterface.isUp) continue

                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (address is Inet4Address) {
                        val hostAddress = address.hostAddress
                        Log.d(TAG, "[网络] 找到备用IPv4: $hostAddress (接口: ${networkInterface.name})")
                        return "ws://$hostAddress:$GATEWAY_PORT"
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "[网络] 获取备用IP失败", e)
        }

        Log.w(TAG, "[网络] 未找到任何可用IP，使用回退地址 127.0.0.1")
        return "ws://127.0.0.1:$GATEWAY_PORT"
    }

    private fun getLanIpAddress(): String? {
        Log.d(TAG, "[网络] 开始搜索局域网IP地址")
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            var interfaceCount = 0
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                interfaceCount++
                Log.d(TAG, "[网络] 接口 #${interfaceCount}: ${networkInterface.name} (isUp=${networkInterface.isUp}, isLoopback=${networkInterface.isLoopback}, isVirtual=${networkInterface.isVirtual})")

                if (networkInterface.isLoopback || !networkInterface.isUp) {
                    Log.d(TAG, "[网络] 跳过接口 ${networkInterface.name}: isLoopback=${networkInterface.isLoopback}, isUp=${networkInterface.isUp}")
                    continue
                }

                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    Log.d(TAG, "[网络] 接口 ${networkInterface.name} 地址: ${address.hostAddress} (类型: ${address.javaClass.simpleName})")

                    if (address is Inet4Address && !address.isLoopbackAddress) {
                        val hostAddress = address.hostAddress
                        if (hostAddress != null && isPrivateAddress(hostAddress)) {
                            Log.d(TAG, "[网络] 找到局域网IP: $hostAddress (接口: ${networkInterface.name})")
                            return hostAddress
                        } else if (hostAddress != null) {
                            Log.d(TAG, "[网络] IP $hostAddress 不是私有地址，跳�?)
                        }
                    }
                }
            }
            Log.d(TAG, "[网络] 共检�?${interfaceCount} 个网络接口，未找到局域网IP")
        } catch (e: Exception) {
            Log.e(TAG, "[网络] 获取局域网IP失败", e)
        }
        return null
    }

    private fun isPrivateAddress(ip: String): Boolean {
        return ip.startsWith("192.168.") ||
               ip.startsWith("10.") ||
               ip.startsWith("172.16.") ||
               ip.startsWith("172.17.") ||
               ip.startsWith("172.18.") ||
               ip.startsWith("172.19.") ||
               ip.startsWith("172.20.") ||
               ip.startsWith("172.21.") ||
               ip.startsWith("172.22.") ||
               ip.startsWith("172.23.") ||
               ip.startsWith("172.24.") ||
               ip.startsWith("172.25.") ||
               ip.startsWith("172.26.") ||
               ip.startsWith("172.27.") ||
               ip.startsWith("172.28.") ||
               ip.startsWith("172.29.") ||
               ip.startsWith("172.30.") ||
               ip.startsWith("172.31.")
    }

    private fun generateBootstrapToken(): String {
        val random = SecureRandom()
        val token = ByteArray(BOOTSTRAP_TOKEN_LENGTH)
        for (i in 0 until BOOTSTRAP_TOKEN_LENGTH) {
            token[i] = ALPHABET[random.nextInt(ALPHABET.length)].code.toByte()
        }
        return String(token)
    }

    private fun generateDeviceToken(): String {
        return UUID.randomUUID().toString()
    }

    private fun encodeSetupCode(payload: String): String {
        val base64 = Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return base64
            .replace('+', '-')
            .replace('/', '_')
            .replace("=", "")
    }

    fun decodeSetupCode(code: String): String? {
        return try {
            val trimmed = code.trim()
            val setupCodeCandidate = if (trimmed.startsWith("{")) {
                JSONObject(trimmed).optString("setupCode", trimmed)
            } else {
                trimmed
            }

            var base64 = setupCodeCandidate
                .replace('-', '+')
                .replace('_', '/')

            while (base64.length % 4 != 0) {
                base64 += "="
            }

            val decoded = Base64.decode(base64, Base64.NO_WRAP)
            String(decoded, Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode setup code", e)
            null
        }
    }

    fun cleanupExpiredTokens() {
        val now = System.currentTimeMillis()
        activeBootstrapTokens.entries.removeAll { (_, info) ->
            now > info.expiresAt
        }
    }
}
