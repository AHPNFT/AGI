package ai.frankenai.nativeapp.gateway

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.Base64

object GatewaySkillManager {
    private const val TAG = "GatewaySkillManager"
    private const val SKILLS_DIR = "gateway_skills"

    fun listSkills(context: Context): org.json.JSONArray {
        return try {
            val skillsDir = File(context.filesDir, SKILLS_DIR)
            if (!skillsDir.exists()) {
                return org.json.JSONArray()
            }

            org.json.JSONArray().apply {
                skillsDir.listFiles()?.forEach { skillFile ->
                    if (skillFile.isDirectory) {
                        val manifestFile = File(skillFile, "skill.json")
                        if (manifestFile.exists()) {
                            val content = manifestFile.readText()
                            put(JSONObject(content))
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to list skills", e)
            org.json.JSONArray()
        }
    }

    fun installSkill(context: Context, skillConfig: JSONObject): Boolean {
        return try {
            val skillId = skillConfig.optString("id")
            if (skillId.isEmpty()) {
                Log.e(TAG, "Skill ID is required")
                return false
            }

            val skillsDir = File(context.filesDir, SKILLS_DIR)
            if (!skillsDir.exists()) skillsDir.mkdirs()

            val skillDir = File(skillsDir, skillId)
            if (!skillDir.exists()) skillDir.mkdirs()

            val manifestFile = File(skillDir, "skill.json")
            manifestFile.writeText(skillConfig.toString(2))

            Log.i(TAG, "Installed skill: $skillId")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to install skill", e)
            false
        }
    }

    fun uninstallSkill(context: Context, skillId: String): Boolean {
        return try {
            val skillDir = File(context.filesDir, "$SKILLS_DIR/$skillId")
            if (skillDir.exists()) {
                skillDir.deleteRecursively()
                Log.i(TAG, "Uninstalled skill: $skillId")
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to uninstall skill", e)
            false
        }
    }
}
