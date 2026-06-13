package ai.frankenai.desktop.ui.screen

import ai.frankenai.desktop.ui.theme.AppColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.frankenai.desktop.util.string
import ai.frankenai.desktop.agent.scheduler.ActionType
import ai.frankenai.desktop.agent.scheduler.CronAction
import ai.frankenai.desktop.agent.scheduler.CronSchedule
import ai.frankenai.desktop.agent.scheduler.CronScheduler
import ai.frankenai.desktop.agent.scheduler.CronTask
import ai.frankenai.desktop.agent.scheduler.ScheduleType
import ai.frankenai.desktop.util.Strings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState


@Composable
internal fun VoiceTab(
    voiceEnabled: Boolean,
    ttsEnabled: Boolean,
    onVoiceEnabledChange: (Boolean) -> Unit,
    onTtsEnabledChange: (Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("voice_input")) }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column { Text(string("enable_voice"), style = MaterialTheme.typography.titleMedium); Text(string("enable_voice_desc"), style = MaterialTheme.typography.bodySmall) }
                        Switch(checked = voiceEnabled, onCheckedChange = onVoiceEnabledChange)
                    }
                }
            }
        }
        item { SectionHeader(string("tts")) }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column { Text(string("enable_tts"), style = MaterialTheme.typography.titleMedium); Text(string("enable_tts_desc"), style = MaterialTheme.typography.bodySmall) }
                        Switch(checked = ttsEnabled, onCheckedChange = onTtsEnabledChange)
                    }
                    if (ttsEnabled) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val os = System.getProperty("os.name")
                        val engineName = when {
                            os.lowercase().contains("windows") -> "Windows SAPI"
                            os.lowercase().contains("mac") -> "macOS say"
                            else -> "espeak"
                        }
                        Text("${string("tts_engine")}: $engineName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}
