package ai.frankenai.nativeapp.gateway

import android.util.Log
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

class GatewayAuthManager {
    companion object {
        private const val TAG = "GatewayAuth"
        private const val TOKEN_LENGTH = 32
    }

    private val tokens = ConcurrentHashMap<String, TokenInfo>()
    private val rateLimitTracker = RateLimitTracker()

    data class TokenInfo(
        val token: String,
        val role: GatewayRole,
        val createdAt: Long,
        val expiresAt: Long,
        val deviceId: String? = null
    )

    data class AuthResult(
        val success: Boolean,
        val role: GatewayRole = GatewayRole.OPERATOR,
        val error: String? = null
    )

    fun authenticate(token: String, requestedRole: String): AuthResult {
        if (rateLimitTracker.isRateLimited(getClientIp())) {
            return AuthResult(false, error = "Rate limited")
        }

        val tokenInfo = tokens[token]
        if (tokenInfo == null) {
            rateLimitTracker.recordFailure(getClientIp())
            return AuthResult(false, error = "Invalid token")
        }

        if (System.currentTimeMillis() > tokenInfo.expiresAt) {
            tokens.remove(token)
            return AuthResult(false, error = "Token expired")
        }

        val requestedRoleEnum = try {
            GatewayRole.valueOf(requestedRole.uppercase())
        } catch (e: Exception) {
            GatewayRole.OPERATOR
        }

        if (requestedRoleEnum.ordinal > tokenInfo.role.ordinal) {
            return AuthResult(false, error = "Insufficient permissions")
        }

        rateLimitTracker.recordSuccess(getClientIp())
        return AuthResult(true, role = tokenInfo.role)
    }

    fun generateToken(role: GatewayRole, deviceId: String? = null, expiresInMillis: Long = 86400000): String {
        val token = generateSecureToken()
        val now = System.currentTimeMillis()
        val tokenInfo = TokenInfo(
            token = token,
            role = role,
            createdAt = now,
            expiresAt = now + expiresInMillis,
            deviceId = deviceId
        )
        tokens[token] = tokenInfo
        Log.i(TAG, "Generated token for role: $role, device: $deviceId")
        return token
    }

    fun revokeToken(token: String): Boolean {
        return tokens.remove(token) != null
    }

    fun listTokens(): List<TokenInfo> {
        return tokens.values.toList()
    }

    fun cleanupExpiredTokens() {
        val now = System.currentTimeMillis()
        tokens.entries.removeAll { it.value.expiresAt < now }
    }

    private fun generateSecureToken(): String {
        val random = SecureRandom()
        val bytes = ByteArray(TOKEN_LENGTH)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun getClientIp(): String {
        return "unknown"
    }
}

class RateLimitTracker {
    private val attempts = ConcurrentHashMap<String, MutableList<Long>>()
    private val maxAttempts = 10
    private val windowMs = 60000L

    fun isRateLimited(clientIp: String): Boolean {
        val now = System.currentTimeMillis()
        val clientAttempts = attempts[clientIp] ?: return false
        val recentAttempts = clientAttempts.filter { it > now - windowMs }
        return recentAttempts.size >= maxAttempts
    }

    fun recordSuccess(clientIp: String) {
        attempts.computeIfAbsent(clientIp) { mutableListOf() }
            .add(System.currentTimeMillis())
    }

    fun recordFailure(clientIp: String) {
        attempts.computeIfAbsent(clientIp) { mutableListOf() }
            .add(System.currentTimeMillis())
    }

    fun cleanup() {
        val now = System.currentTimeMillis()
        attempts.entries.removeAll { entry ->
            entry.value.removeAll { it < now - windowMs }
            entry.value.isEmpty()
        }
    }
}
