package ai.frankenai.nativeapp.config

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 配置验证与快照恢复系�?�?学习 OpenClaw 的核心能�?
 * 
 * 功能�?
 * 1. JSON Schema 配置验证（类�?OpenClaw �?Zod 验证�?
 * 2. 配置写前快照（last-known-good 机制�?
 * 3. 配置恢复与回�?
 * 4. 配置变更监听�?
 */
object ConfigValidator {
    private const val TAG = "ConfigValidator"
    private const val SNAPSHOTS_DIR = "config_snapshots"
    private const val LAST_KNOWN_GOOD = "last_known_good.json"
    private const val SCHEMA_DIR = "config_schemas"

    // 配置变更监听�?
    private val writeListeners = mutableListOf<ConfigWriteListener>()

    interface ConfigWriteListener {
        suspend fun onBeforeWrite(path: String, newContent: String): Boolean
        suspend fun onAfterWrite(path: String, oldContent: String, newContent: String)
    }

    /**
     * 注册配置写监听器
     */
    fun registerWriteListener(listener: ConfigWriteListener) {
        writeListeners.add(listener)
    }

    /**
     * 验证配置是否符合 Schema
     */
    suspend fun validateConfig(context: Context, configPath: String): ValidationResult {
        return withContext(Dispatchers.IO) {
            try {
                val configFile = File(configPath)
                if (!configFile.exists()) {
                    return@withContext ValidationResult(
                        valid = false,
                        errors = listOf("Config file not found: $configPath")
                    )
                }

                val config = JSONObject(configFile.readText())
                val schema = loadSchemaForConfig(context, configPath)
                
                if (schema == null) {
                    return@withContext ValidationResult(
                        valid = true,
                        errors = emptyList(),
                        warnings = listOf("No schema found, skipping validation")
                    )
                }

                validateAgainstSchema(config, schema)
            } catch (e: Exception) {
                ValidationResult(
                    valid = false,
                    errors = listOf("Validation failed: ${e.message}")
                )
            }
        }
    }

    /**
     * 安全写入配置 �?自动创建快照 + 验证
     */
    suspend fun safeWriteConfig(
        context: Context,
        configPath: String,
        content: String,
        skipValidation: Boolean = false
    ): WriteResult {
        return withContext(Dispatchers.IO) {
            try {
                val configFile = File(configPath)
                val oldContent = if (configFile.exists()) configFile.readText() else null

                // 1. 通知监听器（写前�?
                for (listener in writeListeners) {
                    val allowed = listener.onBeforeWrite(configPath, content)
                    if (!allowed) {
                        return@withContext WriteResult(
                            success = false,
                            message = "Write blocked by listener"
                        )
                    }
                }

                // 2. 创建快照（last-known-good�?
                if (configFile.exists()) {
                    createSnapshot(context, configFile)
                    updateLastKnownGood(context, configFile)
                }

                // 3. 验证新配�?
                if (!skipValidation) {
                    val tempFile = File.createTempFile("config_validate", ".json")
                    tempFile.writeText(content)
                    val validation = validateConfig(context, tempFile.absolutePath)
                    tempFile.delete()

                    if (!validation.valid) {
                        return@withContext WriteResult(
                            success = false,
                            message = "Validation failed: ${validation.errors.joinToString(", ")}",
                            validationErrors = validation.errors
                        )
                    }
                }

                // 4. 写入新配�?
                configFile.writeText(content)

                // 5. 通知监听器（写后�?
                if (oldContent != null) {
                    for (listener in writeListeners) {
                        listener.onAfterWrite(configPath, oldContent, content)
                    }
                }

                WriteResult(success = true, message = "Config written successfully")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to write config", e)
                WriteResult(success = false, message = "Write failed: ${e.message}")
            }
        }
    }

    /**
     * �?last-known-good 恢复配置
     */
    suspend fun recoverFromLastKnownGood(context: Context, configPath: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val configFile = File(configPath)
                val lastKnownGoodDir = File(context.filesDir, "openclaw/workspace/$SNAPSHOTS_DIR")
                val lastKnownGoodFile = File(lastKnownGoodDir, LAST_KNOWN_GOOD)

                if (!lastKnownGoodFile.exists()) {
                    Log.w(TAG, "No last-known-good snapshot found")
                    return@withContext false
                }

                val backupContent = lastKnownGoodFile.readText()
                configFile.writeText(backupContent)

                Log.i(TAG, "Recovered config from last-known-good: $configPath")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Recovery failed", e)
                false
            }
        }
    }

    /**
     * 列出所有配置快�?
     */
    suspend fun listSnapshots(context: Context, configPath: String): List<SnapshotInfo> {
        return withContext(Dispatchers.IO) {
            val snapshotsDir = File(context.filesDir, "openclaw/workspace/$SNAPSHOTS_DIR")
            if (!snapshotsDir.exists()) return@withContext emptyList()

            val configFileName = File(configPath).name
            snapshotsDir.listFiles { file ->
                file.name.startsWith(configFileName) && file.name.endsWith(".json")
            }?.map { file ->
                SnapshotInfo(
                    filename = file.name,
                    timestamp = file.lastModified(),
                    size = file.length()
                )
            }?.sortedByDescending { it.timestamp } ?: emptyList()
        }
    }

    /**
     * 恢复到指定快�?
     */
    suspend fun restoreSnapshot(
        context: Context,
        configPath: String,
        snapshotFilename: String
    ): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val snapshotsDir = File(context.filesDir, "openclaw/workspace/$SNAPSHOTS_DIR")
                val snapshotFile = File(snapshotsDir, snapshotFilename)
                
                if (!snapshotFile.exists()) {
                    Log.w(TAG, "Snapshot not found: $snapshotFilename")
                    return@withContext false
                }

                val configFile = File(configPath)
                configFile.writeText(snapshotFile.readText())

                Log.i(TAG, "Restored config from snapshot: $snapshotFilename")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Restore failed", e)
                false
            }
        }
    }

    // ========== 私有方法 ==========

    private fun createSnapshot(context: Context, configFile: File) {
        try {
            val snapshotsDir = File(context.filesDir, "openclaw/workspace/$SNAPSHOTS_DIR")
            if (!snapshotsDir.exists()) snapshotsDir.mkdirs()

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val snapshotFile = File(snapshotsDir, "${configFile.name}_$timestamp.json")
            configFile.copyTo(snapshotFile, overwrite = true)

            // 清理旧快照（保留最�?10 个）
            val snapshots = snapshotsDir.listFiles { f ->
                f.name.startsWith(configFile.name)
            }?.sortedByDescending { it.lastModified() } ?: emptyList()

            if (snapshots.size > 10) {
                snapshots.drop(10).forEach { it.delete() }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create snapshot", e)
        }
    }

    private fun updateLastKnownGood(context: Context, configFile: File) {
        try {
            val lastKnownGoodDir = File(context.filesDir, "openclaw/workspace/$SNAPSHOTS_DIR")
            if (!lastKnownGoodDir.exists()) lastKnownGoodDir.mkdirs()

            val lastKnownGoodFile = File(lastKnownGoodDir, LAST_KNOWN_GOOD)
            configFile.copyTo(lastKnownGoodFile, overwrite = true)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update last-known-good", e)
        }
    }

    private fun loadSchemaForConfig(context: Context, configPath: String): JSONObject? {
        return try {
            val schemaDir = File(context.filesDir, "openclaw/workspace/$SCHEMA_DIR")
            val configFileName = File(configPath).nameWithoutExtension
            val schemaFile = File(schemaDir, "$configFileName.schema.json")
            
            if (schemaFile.exists()) {
                JSONObject(schemaFile.readText())
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun validateAgainstSchema(config: JSONObject, schema: JSONObject): ValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        try {
            val required = schema.optJSONArray("required")
            if (required != null) {
                for (i in 0 until required.length()) {
                    val key = required.getString(i)
                    if (!config.has(key)) {
                        errors.add("Missing required field: $key")
                    }
                }
            }

            val properties = schema.optJSONObject("properties")
            if (properties != null) {
                val keys = properties.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (config.has(key)) {
                        val propSchema = properties.getJSONObject(key)
                        val value = config.get(key)
                        validateProperty(key, value, propSchema, errors, warnings)
                    }
                }
            }
        } catch (e: Exception) {
            errors.add("Schema validation error: ${e.message}")
        }

        return ValidationResult(
            valid = errors.isEmpty(),
            errors = errors,
            warnings = warnings
        )
    }

    private fun validateProperty(
        key: String,
        value: Any,
        propSchema: JSONObject,
        errors: MutableList<String>,
        warnings: MutableList<String>
    ) {
        val expectedType = propSchema.optString("type")
        if (expectedType.isNotEmpty()) {
            val actualType = when (value) {
                is String -> "string"
                is Int, is Long -> "integer"
                is Double, is Float -> "number"
                is Boolean -> "boolean"
                is org.json.JSONArray -> "array"
                is org.json.JSONObject -> "object"
                else -> "unknown"
            }

            if (actualType != expectedType) {
                errors.add("Field '$key' expected type '$expectedType' but got '$actualType'")
            }
        }

        // 枚举验证
        val enumValues = propSchema.optJSONArray("enum")
        if (enumValues != null && value is String) {
            var found = false
            for (i in 0 until enumValues.length()) {
                if (enumValues.getString(i) == value) {
                    found = true
                    break
                }
            }
            if (!found) {
                errors.add("Field '$key' value '$value' not in allowed values")
            }
        }

        // 范围验证
        if (value is Number) {
            val min = propSchema.optDouble("minimum", Double.MIN_VALUE)
            val max = propSchema.optDouble("maximum", Double.MAX_VALUE)
            val numValue = value.toDouble()
            if (numValue < min) errors.add("Field '$key' value $numValue below minimum $min")
            if (numValue > max) errors.add("Field '$key' value $numValue above maximum $max")
        }

        // 字符串长�?
        if (value is String) {
            val minLength = propSchema.optInt("minLength", -1)
            val maxLength = propSchema.optInt("maxLength", -1)
            if (minLength >= 0 && value.length < minLength) {
                errors.add("Field '$key' length ${value.length} below minimum $minLength")
            }
            if (maxLength >= 0 && value.length > maxLength) {
                errors.add("Field '$key' length ${value.length} above maximum $maxLength")
            }
        }
    }

    data class ValidationResult(
        val valid: Boolean,
        val errors: List<String>,
        val warnings: List<String> = emptyList()
    )

    data class WriteResult(
        val success: Boolean,
        val message: String,
        val validationErrors: List<String> = emptyList()
    )

    data class SnapshotInfo(
        val filename: String,
        val timestamp: Long,
        val size: Long
    )
}
