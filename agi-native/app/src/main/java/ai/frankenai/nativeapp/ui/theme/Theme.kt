package ai.frankenai.nativeapp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.stringPreferencesKey
import ai.frankenai.nativeapp.agiDataStore
import kotlinx.coroutines.flow.map

private val DarkColorScheme = darkColorScheme(
    primary = AGIPrimary,
    onPrimary = AGIBackgroundDark,
    primaryContainer = AGIPrimaryDark,
    onPrimaryContainer = AGITextDark,
    inversePrimary = AGIAccent,
    secondary = AGIAccent,
    onSecondary = AGIBackgroundDark,
    secondaryContainer = AGISurfaceVariantDark,
    onSecondaryContainer = AGITextDark,
    tertiary = AGIOrbGlowSecondary,
    onTertiary = AGIBackgroundDark,
    tertiaryContainer = AGISurfaceVariantDark,
    onTertiaryContainer = AGITextDark,
    background = AGIBackgroundDark,
    onBackground = AGITextDark,
    surface = AGISurfaceDark,
    onSurface = AGITextDark,
    surfaceVariant = AGISurfaceVariantDark,
    onSurfaceVariant = AGITextSecondaryDark,
    surfaceTint = AGIPrimary,
    inverseSurface = AGITextDark,
    inverseOnSurface = AGIBackgroundDark,
    error = AGIError,
    onError = AGITextDark,
    errorContainer = AGIError.copy(alpha = 0.15f),
    onErrorContainer = AGITextDark,
    outline = AGITextSecondaryDark.copy(alpha = 0.5f),
    outlineVariant = AGITextSecondaryDark.copy(alpha = 0.2f),
    scrim = AGIBackgroundDark,
)

private val LightColorScheme = lightColorScheme(
    primary = AGIPrimaryLight,
    onPrimary = AGIBackgroundLight,
    primaryContainer = AGIPrimaryDarkLight,
    onPrimaryContainer = AGITextLight,
    inversePrimary = AGIAccentLight,
    secondary = AGIAccentLight,
    onSecondary = AGIBackgroundLight,
    secondaryContainer = AGISurfaceVariantLight,
    onSecondaryContainer = AGITextLight,
    tertiary = AGIOrbGlowSecondaryLight,
    onTertiary = AGIBackgroundLight,
    tertiaryContainer = AGISurfaceVariantLight,
    onTertiaryContainer = AGITextLight,
    background = AGIBackgroundLight,
    onBackground = AGITextLight,
    surface = AGISurfaceLight,
    onSurface = AGITextLight,
    surfaceVariant = AGISurfaceVariantLight,
    onSurfaceVariant = AGITextSecondaryLight,
    surfaceTint = AGIPrimaryLight,
    inverseSurface = AGITextLight,
    inverseOnSurface = AGIBackgroundLight,
    error = AGIErrorLight,
    onError = AGITextLight,
    errorContainer = AGIErrorLight.copy(alpha = 0.15f),
    onErrorContainer = AGITextLight,
    outline = AGITextSecondaryLight.copy(alpha = 0.5f),
    outlineVariant = AGITextSecondaryLight.copy(alpha = 0.2f),
    scrim = AGIBackgroundLight,
)

val themeKey = stringPreferencesKey("app_theme")

enum class AppTheme(val label: String) {
    SYSTEM("system"),
    DARK("dark"),
    LIGHT("light")
}

@Composable
fun AGITheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val themePreference by context.agiDataStore.data
        .map { it[themeKey] ?: AppTheme.SYSTEM.label }
        .collectAsState(initial = AppTheme.SYSTEM.label)

    val useDarkTheme = when (themePreference) {
        AppTheme.DARK.label -> true
        AppTheme.LIGHT.label -> false
        else -> darkTheme
    }

    val colorScheme = if (useDarkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
