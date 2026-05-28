package ai.frankenai.nativeapp.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme

val AGIPrimary = Color(0xFFE53935)
val AGIPrimaryDark = Color(0xFFB71C1C)
val AGIAccent = Color(0xFFFF5252)
val AGIOrbGlow = Color(0xFFE53935)
val AGIOrbGlowSecondary = Color(0xFFFF8A80)
val AGIOrbGlowSecondaryLight = Color(0xFFFF8A80)
val AGISuccess = Color(0xFF69F0AE)
val AGIWarning = Color(0xFFFFD54F)
val AGIError = Color(0xFFFF5252)

val AGIPrimaryLight = Color(0xFFE53935)
val AGIPrimaryDarkLight = Color(0xFFFFCDD2)
val AGIAccentLight = Color(0xFFFF5252)
val AGISuccessLight = Color(0xFF2E7D32)
val AGIWarningLight = Color(0xFFF57F17)
val AGIErrorLight = Color(0xFFC62828)

val AGIBackgroundDark = Color(0xFF0A0A0A)
val AGISurfaceDark = Color(0xFF1A1A1A)
val AGISurfaceVariantDark = Color(0xFF2A2A2A)
val AGITextDark = Color(0xFFF5F5F5)
val AGITextSecondaryDark = Color(0xFFBDBDBD)

val AGIBackgroundLight = Color(0xFFFAFAFA)
val AGISurfaceLight = Color(0xFFFFFFFF)
val AGISurfaceVariantLight = Color(0xFFF5F5F5)
val AGITextLight = Color(0xFF212121)
val AGITextSecondaryLight = Color(0xFF757575)

@get:ReadOnlyComposable
val AGIBackground: Color
    @Composable get() = MaterialTheme.colorScheme.background

@get:ReadOnlyComposable
val AGISurface: Color
    @Composable get() = MaterialTheme.colorScheme.surface

@get:ReadOnlyComposable
val AGISurfaceVariant: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant

@get:ReadOnlyComposable
val AGIText: Color
    @Composable get() = MaterialTheme.colorScheme.onBackground

@get:ReadOnlyComposable
val AGITextSecondary: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
