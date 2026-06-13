package ai.frankenai.desktop.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object Strings {
    var currentLanguage by mutableStateOf(SettingsManager.language)
        private set

    val supportedLanguages = listOf(
        "" to "follow_system",
        "en" to "lang_en",
        "zh" to "lang_zh",
        "zh-TW" to "lang_zh_tw",
        "ja" to "lang_ja",
        "ko" to "lang_ko",
        "fr" to "lang_fr",
        "de" to "lang_de",
        "es" to "lang_es",
        "pt" to "lang_pt",
        "ru" to "lang_ru",
        "ar" to "lang_ar",
        "hi" to "lang_hi",
        "it" to "lang_it",
    )

    private fun resolveLanguage(code: String): String {
        if (code.isEmpty()) {
            val sysLang = System.getProperty("user.language") ?: "en"
            return when {
                sysLang.startsWith("zh") && (System.getProperty("user.country")?.contains("TW") == true || System.getProperty("user.country")?.contains("HK") == true) -> "zh-TW"
                sysLang.startsWith("zh") -> "zh"
                translations.containsKey(sysLang) -> sysLang
                else -> "en"
            }
        }
        return if (translations.containsKey(code)) code else "en"
    }

    fun setLanguage(code: String) {
        currentLanguage = code
        SettingsManager.language = code
    }

    fun get(key: String): String {
        val lang = resolveLanguage(currentLanguage)
        return translations[lang]?.get(key) ?: translations["en"]?.get(key) ?: key
    }

    fun get(key: String, vararg args: Any): String {
        return get(key).format(*args)
    }
}

@Composable
fun string(key: String): String = Strings.get(key)

@Composable
fun string(key: String, vararg args: Any): String = Strings.get(key, *args)
