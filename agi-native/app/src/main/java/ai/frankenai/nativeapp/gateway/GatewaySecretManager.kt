package ai.frankenai.nativeapp.gateway

import android.content.Context
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom

object GatewaySecretManager {
    private const val TAG = "GatewaySecretManager"
    private const val SECRETS_DIR = "gateway_secrets"
    private const val SECRETS_FILE = "secrets.json"

    fun listSecrets(context: Context): org.json.JSONArray {
        return try {
            val secretsFile = File(context.filesDir, "$SECRETS_DIR/$SECRETS_FILE")
            if (!secretsFile.exists()) {
                return org.json.JSONArray()
            }

            val content = secretsFile.readText()
            val secrets = JSONObject(content)
            val result = org.json.JSONArray()

            secrets.keys().forEach { key ->
                result.put(JSONObject().apply {
                    put("key", key)
                    put("value", "[REDACTED]")
                })
            }

            result
        } catch (e: Exception) {
            Log.e(TAG, "Failed to list secrets", e)
            org.json.JSONArray()
        }
    }

    fun saveSecret(context: Context, secret: JSONObject) {
        try {
            val secretsDir = File(context.filesDir, SECRETS_DIR)
            if (!secretsDir.exists()) secretsDir.mkdirs()

            val secretsFile = File(secretsDir, SECRETS_FILE)
            val existingSecrets = if (secretsFile.exists()) {
                JSONObject(secretsFile.readText())
            } else {
                JSONObject()
            }

            val key = secret.optString("key")
            val value = secret.optString("value")

            if (key.isEmpty() || value.isEmpty()) {
                Log.e(TAG, "Key and value are required")
                return
            }

            existingSecrets.put(key, encryptValue(value))
            secretsFile.writeText(existingSecrets.toString(2))

            Log.i(TAG, "Saved secret: $key")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save secret", e)
        }
    }

    fun getSecret(context: Context, key: String): String? {
        return try {
            val secretsFile = File(context.filesDir, "$SECRETS_DIR/$SECRETS_FILE")
            if (!secretsFile.exists()) return null

            val content = secretsFile.readText()
            val secrets = JSONObject(content)
            val encryptedValue = secrets.optString(key)

            if (encryptedValue.isEmpty()) null else decryptValue(encryptedValue)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get secret", e)
            null
        }
    }

    fun deleteSecret(context: Context, key: String) {
        try {
            val secretsFile = File(context.filesDir, "$SECRETS_DIR/$SECRETS_FILE")
            if (!secretsFile.exists()) return

            val content = secretsFile.readText()
            val secrets = JSONObject(content)
            secrets.remove(key)
            secretsFile.writeText(secrets.toString(2))

            Log.i(TAG, "Deleted secret: $key")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete secret", e)
        }
    }

    private fun encryptValue(value: String): String {
        val random = SecureRandom()
        val salt = ByteArray(16)
        random.nextBytes(salt)
        val saltedValue = salt.joinToString("") { "%02x".format(it) } + value
        return Base64.encodeToString(saltedValue.toByteArray(), Base64.DEFAULT)
    }

    private fun decryptValue(encryptedValue: String): String {
        val decoded = String(Base64.decode(encryptedValue, Base64.DEFAULT))
        return decoded.substring(32)
    }
}
