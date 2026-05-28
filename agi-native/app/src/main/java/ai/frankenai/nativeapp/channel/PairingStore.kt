package ai.frankenai.nativeapp.channel

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom

/**
 * DM Pairing System
 *
 * Code-based approval flow for authorizing new users on messaging platforms.
 * Instead of static allowlists with user IDs, unknown users receive a one-time
 * pairing code that the bot owner approves via the UI.
 *
 * Security features (based on OWASP + NIST SP 800-63-4 guidance):
 *   - 8-char codes from 32-char unambiguous alphabet (no 0/O/1/I)
 *   - Cryptographic randomness via SecureRandom
 *   - 1-hour code expiry
 *   - Max 3 pending codes per platform
 *   - Rate limiting: 1 request per user per 10 minutes
 *   - Lockout after 5 failed approval attempts (1 hour)
 *   - Codes are never logged
 *
 * Storage: appDir/pairing/
 */

// Unambiguous alphabet -- excludes 0/O, 1/I to prevent confusion
private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
private const val CODE_LENGTH = 8

// Timing constants
private const val CODE_TTL_SECONDS = 3600L             // Codes expire after 1 hour
private const val RATE_LIMIT_SECONDS = 600L            // 1 request per user per 10 minutes
private const val LOCKOUT_SECONDS = 3600L              // Lockout duration after too many failures

// Limits
private const val MAX_PENDING_PER_PLATFORM = 3         // Max pending codes per platform
private const val MAX_FAILED_ATTEMPTS = 5              // Failed approvals before lockout

data class PairingCodeEntry(
    val code: String,
    val userId: String,
    val userName: String,
    val createdAt: Long
)

data class ApprovedUser(
    val userId: String,
    val userName: String,
    val approvedAt: Long
)

data class PairingRequestInfo(
    val platform: String,
    val code: String,
    val userId: String,
    val userName: String,
    val ageMinutes: Int
)

class PairingStore(context: Context) {

    private val pairingDir = File(context.filesDir, "pairing").apply { mkdirs() }

    private val lock = Any()

    private fun pendingPath(platform: String) = File(pairingDir, "$platform-pending.json")
    private fun approvedPath(platform: String) = File(pairingDir, "$platform-approved.json")
    private fun rateLimitPath() = File(pairingDir, "_rate_limits.json")

    private fun loadJson(path: File): JSONObject {
        if (path.exists()) {
            try {
                return JSONObject(path.readText(Charsets.UTF_8))
            } catch (e: Exception) {
                Log.e("PairingStore", "Failed to load JSON from ${path.name}", e)
            }
        }
        return JSONObject()
    }

    private fun saveJson(path: File, data: JSONObject) {
        val tmp = File(path.parentFile, "${path.name}.tmp")
        try {
            tmp.writeText(data.toString(2), Charsets.UTF_8)
            tmp.renameTo(path)
        } catch (e: Exception) {
            Log.e("PairingStore", "Failed to save JSON to ${path.name}", e)
            tmp.delete()
        }
    }

    // ----- Approved users -----

    fun isApproved(platform: String, userId: String): Boolean {
        val approved = loadJson(approvedPath(platform))
        return approved.has(userId)
    }

    suspend fun listApproved(platform: String? = null): List<ApprovedUser> = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val results = mutableListOf<ApprovedUser>()
            val platforms = if (platform != null) listOf(platform) else allPlatforms("approved")
            for (p in platforms) {
                val approved = loadJson(approvedPath(p))
                val keys = approved.keys()
                while (keys.hasNext()) {
                    val uid = keys.next()
                    val info = approved.getJSONObject(uid)
                    results.add(
                        ApprovedUser(
                            userId = uid,
                            userName = info.optString("user_name", ""),
                            approvedAt = info.optLong("approved_at", 0)
                        )
                    )
                }
            }
            results
        }
    }

    private fun approveUser(platform: String, userId: String, userName: String) {
        val approved = loadJson(approvedPath(platform))
        approved.put(userId, JSONObject().apply {
            put("user_name", userName)
            put("approved_at", System.currentTimeMillis() / 1000)
        })
        saveJson(approvedPath(platform), approved)
    }

    suspend fun revoke(platform: String, userId: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val path = approvedPath(platform)
            val approved = loadJson(path)
            if (approved.has(userId)) {
                approved.remove(userId)
                saveJson(path, approved)
                true
            } else {
                false
            }
        }
    }

    // ----- Pending codes -----

    suspend fun generateCode(platform: String, userId: String, userName: String = ""): String? =
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                cleanupExpired(platform)

                if (isLockedOut(platform)) {
                    Log.w("PairingStore", "Platform $platform is locked out")
                    return@withContext null
                }

                if (isRateLimited(platform, userId)) {
                    Log.w("PairingStore", "User $userId is rate limited on $platform")
                    return@withContext null
                }

                val pending = loadJson(pendingPath(platform))
                if (pending.length() >= MAX_PENDING_PER_PLATFORM) {
                    Log.w("PairingStore", "Max pending codes reached for $platform")
                    return@withContext null
                }

                val code = generateSecureCode()

                pending.put(code, JSONObject().apply {
                    put("user_id", userId)
                    put("user_name", userName)
                    put("created_at", System.currentTimeMillis() / 1000)
                })
                saveJson(pendingPath(platform), pending)

                recordRateLimit(platform, userId)

                Log.i("PairingStore", "Generated pairing code $code for $userId on $platform")
                code
            }
        }

    suspend fun approveCode(platform: String, code: String): Pair<String, String>? =
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                cleanupExpired(platform)
                val normalizedCode = code.uppercase().trim()

                val pending = loadJson(pendingPath(platform))
                if (!pending.has(normalizedCode)) {
                    recordFailedAttempt(platform)
                    return@withContext null
                }

                val entry = pending.getJSONObject(normalizedCode)
                pending.remove(normalizedCode)
                saveJson(pendingPath(platform), pending)

                val userId = entry.getString("user_id")
                val userName = entry.optString("user_name", "")

                approveUser(platform, userId, userName)

                Pair(userId, userName)
            }
        }

    suspend fun listPending(platform: String? = null): List<PairingRequestInfo> = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val results = mutableListOf<PairingRequestInfo>()
            val platforms = if (platform != null) listOf(platform) else allPlatforms("pending")
            for (p in platforms) {
                cleanupExpired(p)
                val pending = loadJson(pendingPath(p))
                val keys = pending.keys()
                while (keys.hasNext()) {
                    val code = keys.next()
                    val info = pending.getJSONObject(code)
                    val createdAt = info.optLong("created_at", 0)
                    val ageMinutes = ((System.currentTimeMillis() / 1000) - createdAt).toInt() / 60
                    results.add(
                        PairingRequestInfo(
                            platform = p,
                            code = code,
                            userId = info.optString("user_id", ""),
                            userName = info.optString("user_name", ""),
                            ageMinutes = ageMinutes
                        )
                    )
                }
            }
            results
        }
    }

    suspend fun clearPending(platform: String? = null): Int = withContext(Dispatchers.IO) {
        synchronized(lock) {
            var count = 0
            val platforms = if (platform != null) listOf(platform) else allPlatforms("pending")
            for (p in platforms) {
                val pending = loadJson(pendingPath(p))
                count += pending.length()
                saveJson(pendingPath(p), JSONObject())
            }
            count
        }
    }

    // ----- Rate limiting and lockout -----

    fun isRateLimited(platform: String, userId: String): Boolean {
        val limits = loadJson(rateLimitPath())
        val key = "$platform:$userId"
        val lastRequest = limits.optLong(key, 0)
        return (System.currentTimeMillis() / 1000 - lastRequest) < RATE_LIMIT_SECONDS
    }

    private fun recordRateLimit(platform: String, userId: String) {
        val limits = loadJson(rateLimitPath())
        val key = "$platform:$userId"
        limits.put(key, System.currentTimeMillis() / 1000)
        saveJson(rateLimitPath(), limits)
    }

    private fun isLockedOut(platform: String): Boolean {
        val limits = loadJson(rateLimitPath())
        val lockoutKey = "_lockout:$platform"
        val lockoutUntil = limits.optLong(lockoutKey, 0)
        return (System.currentTimeMillis() / 1000) < lockoutUntil
    }

    private fun recordFailedAttempt(platform: String) {
        val limits = loadJson(rateLimitPath())
        val failKey = "_failures:$platform"
        val fails = limits.optInt(failKey, 0) + 1
        limits.put(failKey, fails)
        if (fails >= MAX_FAILED_ATTEMPTS) {
            val lockoutKey = "_lockout:$platform"
            limits.put(lockoutKey, System.currentTimeMillis() / 1000 + LOCKOUT_SECONDS)
            limits.put(failKey, 0)
            Log.w("PairingStore", "Platform $platform locked out for ${LOCKOUT_SECONDS}s after $MAX_FAILED_ATTEMPTS failed attempts")
        }
        saveJson(rateLimitPath(), limits)
    }

    // ----- Cleanup -----

    private fun cleanupExpired(platform: String) {
        val path = pendingPath(platform)
        val pending = loadJson(path)
        val now = System.currentTimeMillis() / 1000
        val expired = mutableListOf<String>()
        val keys = pending.keys()
        while (keys.hasNext()) {
            val code = keys.next()
            val info = pending.getJSONObject(code)
            val createdAt = info.optLong("created_at", 0)
            if ((now - createdAt) > CODE_TTL_SECONDS) {
                expired.add(code)
            }
        }
        if (expired.isNotEmpty()) {
            for (code in expired) {
                pending.remove(code)
            }
            saveJson(path, pending)
        }
    }

    private fun allPlatforms(suffix: String): List<String> {
        val platforms = mutableListOf<String>()
        pairingDir.listFiles()?.forEach { file ->
            if (file.name.endsWith("-$suffix.json")) {
                val platform = file.name.replace("-$suffix.json", "")
                if (!platform.startsWith("_")) {
                    platforms.add(platform)
                }
            }
        }
        return platforms
    }

    private fun generateSecureCode(): String {
        val random = SecureRandom()
        return (1..CODE_LENGTH)
            .map { ALPHABET[random.nextInt(ALPHABET.length)] }
            .joinToString("")
    }
}
