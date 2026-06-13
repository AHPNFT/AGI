package ai.frankenai.nativeapp.ui.screen

import ai.frankenai.nativeapp.R
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.map
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.frankenai.nativeapp.agiDataStore
import ai.frankenai.nativeapp.agent.accessibility.FrankenAIAccessibilityService
import ai.frankenai.nativeapp.ui.theme.AGIAccent
import ai.frankenai.nativeapp.ui.theme.AGIBackground
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISurface
import ai.frankenai.nativeapp.ui.theme.AGISurfaceVariant
import ai.frankenai.nativeapp.ui.theme.AGIText
import ai.frankenai.nativeapp.ui.theme.AGITextSecondary
import ai.frankenai.nativeapp.ui.theme.AGIWarning

@Composable
fun HomeScreen(onNavigateToModelConfig: () -> Unit = {}) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val localModelPath = context.agiDataStore.data
        .map { it[stringPreferencesKey("local_model_path")] ?: "" }
        .collectAsState(initial = "")
    val cloudEnabled = context.agiDataStore.data
        .map { it[booleanPreferencesKey("cloud_enabled")] ?: false }
        .collectAsState(initial = false)
    val cloudModel = context.agiDataStore.data
        .map { it[stringPreferencesKey("cloud_model")] ?: "" }
        .collectAsState(initial = "")

    val hasLocalModel = localModelPath.value.isNotEmpty() && java.io.File(localModelPath.value).exists()
    val hasAnyModel = hasLocalModel || cloudEnabled.value

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BreathingOrbHome()

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            "frankenAI",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = AGIPrimary
        )
        Text(
            stringResource(R.string.your_ai_agent),
            fontSize = 14.sp,
            color = AGITextSecondary
        )

        Spacer(modifier = Modifier.height(24.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onNavigateToModelConfig),
            colors = CardDefaults.cardColors(
                containerColor = if (hasAnyModel) AGIPrimary.copy(alpha = 0.1f) else AGIWarning.copy(alpha = 0.1f)
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (hasAnyModel) Icons.Filled.CheckCircle else Icons.Filled.Memory,
                    contentDescription = null,
                    tint = if (hasAnyModel) AGIAccent else AGIWarning,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (hasAnyModel) stringResource(R.string.model_configured) else stringResource(R.string.go_to_model_config),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (hasAnyModel) AGIText else AGIWarning
                    )
                    if (hasAnyModel) {
                        val modelDesc = buildString {
                            if (cloudEnabled.value && cloudModel.value.isNotEmpty()) {
                                append("☁️ ${cloudModel.value}")
                            }
                            if (hasLocalModel) {
                                if (isNotEmpty()) append(" + ")
                                append("📱 ${localModelPath.value.substringAfterLast("/")}")
                            }
                        }
                        Text(modelDesc, fontSize = 12.sp, color = AGITextSecondary)
                    } else {
                        Text(stringResource(R.string.configure_model_desc), fontSize = 12.sp, color = AGITextSecondary)
                    }
                }
                Icon(
                    Icons.Filled.Settings,
                    contentDescription = null,
                    tint = AGITextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        StatusCards(context)

        Spacer(modifier = Modifier.height(16.dp))

        QuickActionsSection(context)
    }
}

@Composable
private fun BreathingOrbHome() {
    val transition = rememberInfiniteTransition(label = "home-orb")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val scale = 0.85f + t * 0.15f
    val ringAlpha1 = 0.15f + t * 0.25f
    val ringAlpha2 = 0.08f + t * 0.15f

    Box(
        modifier = Modifier.size(160.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(160.dp)) {
            val center = this.center
            val baseRadius = size.minDimension * 0.28f * scale

            drawCircle(
                color = AGIPrimary.copy(alpha = ringAlpha2),
                radius = baseRadius * 1.8f,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            drawCircle(
                color = AGIAccent.copy(alpha = ringAlpha1),
                radius = baseRadius * 1.5f,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AGIPrimary.copy(alpha = 0.9f),
                        AGIPrimary.copy(alpha = 0.4f),
                        AGIAccent.copy(alpha = 0.2f),
                        Color.Black.copy(alpha = 0.5f)
                    ),
                    center = center,
                    radius = baseRadius * 1.2f
                ),
                radius = baseRadius,
                center = center
            )

            drawCircle(
                color = AGIAccent.copy(alpha = 0.4f + t * 0.3f),
                radius = baseRadius * 0.25f,
                center = center
            )
        }
    }
}

@Composable
private fun StatusCards(context: android.content.Context) {
    val isAccessibilityEnabled = FrankenAIAccessibilityService.instance != null
    val hasOverlayPermission = Settings.canDrawOverlays(context)
    val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
    val isIgnoringBattery = pm.isIgnoringBatteryOptimizations(context.packageName)

    val localModelPath = context.agiDataStore.data
        .map { it[stringPreferencesKey("local_model_path")] ?: "" }
        .collectAsState(initial = "")
    val cloudEnabled = context.agiDataStore.data
        .map { it[booleanPreferencesKey("cloud_enabled")] ?: false }
        .collectAsState(initial = false)

    val hasLocalModel = localModelPath.value.isNotEmpty() && java.io.File(localModelPath.value).exists()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusRow(
            icon = Icons.Filled.Memory,
            label = stringResource(R.string.local_model_label),
            isOk = hasLocalModel,
            okText = if (hasLocalModel) stringResource(R.string.loaded) else stringResource(R.string.not_loaded),
            onClick = {}
        )
        StatusRow(
            icon = Icons.Filled.Cloud,
            label = stringResource(R.string.cloud_model_label),
            isOk = cloudEnabled.value,
            okText = if (cloudEnabled.value) stringResource(R.string.enabled) else stringResource(R.string.not_enabled),
            onClick = {}
        )
        StatusRow(
            icon = Icons.Filled.TouchApp,
            label = stringResource(R.string.accessibility_service),
            isOk = isAccessibilityEnabled,
            onClick = {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        )
        StatusRow(
            icon = Icons.Filled.Memory,
            label = stringResource(R.string.overlay_permission),
            isOk = hasOverlayPermission,
            onClick = {
                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                    data = android.net.Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        )
        StatusRow(
            icon = Icons.Filled.BatteryAlert,
            label = stringResource(R.string.battery_optimization),
            isOk = isIgnoringBattery,
            onClick = {
                try {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = android.net.Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                } catch (_: Exception) {}
            }
        )
    }
}

@Composable
private fun StatusRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isOk: Boolean,
    okText: String = if (isOk) stringResource(R.string.on) else stringResource(R.string.off),
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = AGISurface
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (isOk) AGIAccent else AGIWarning,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                label,
                color = AGIText,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                okText,
                color = if (isOk) AGIAccent else AGIWarning,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun QuickActionsSection(context: android.content.Context) {
    Text(
        stringResource(R.string.quick_actions),
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = AGIText,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        QuickActionCard(
            icon = Icons.Filled.PhoneInTalk,
            label = stringResource(R.string.make_call),
            modifier = Modifier.weight(1f),
            onClick = {
                context.startActivity(Intent(Intent.ACTION_DIAL).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        )
        QuickActionCard(
            icon = Icons.Filled.Chat,
            label = stringResource(R.string.send_sms),
            modifier = Modifier.weight(1f),
            onClick = {
                context.startActivity(Intent(Intent.ACTION_MAIN).apply {
                    type = "vnd.android-dir/mms-sms"
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        )
        QuickActionCard(
            icon = Icons.Filled.Settings,
            label = stringResource(R.string.system_settings),
            modifier = Modifier.weight(1f),
            onClick = {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        )
    }
}

@Composable
private fun QuickActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = AGISurface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = AGIAccent,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                label,
                fontSize = 12.sp,
                color = AGITextSecondary
            )
        }
    }
}
