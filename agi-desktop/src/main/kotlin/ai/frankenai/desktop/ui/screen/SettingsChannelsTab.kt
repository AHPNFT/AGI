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

import ai.frankenai.desktop.agent.channel.ChannelBotManager
import ai.frankenai.desktop.agent.channel.ChannelType
import ai.frankenai.desktop.util.string
import ai.frankenai.desktop.agent.channel.ChannelConfig
import java.io.File
import ai.frankenai.desktop.util.string
import ai.frankenai.desktop.util.Strings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

@Composable
internal fun ChannelsTab(
    channelConfigs: List<ChannelConfig>,
    onRefreshChannels: () -> Unit,
    onAddChannel: (ChannelConfig) -> Unit
) {
    var newChannelType by remember { mutableStateOf(ChannelType.TELEGRAM) }
    var newChannelName by remember { mutableStateOf("") }
    var newChannelToken by remember { mutableStateOf("") }
    var newChannelWebhook by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("channels")) }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${channelConfigs.size} ${string("channels")}", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onRefreshChannels) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(string("refresh"))
                }
            }
        }
        items(channelConfigs.size) { index ->
            val config = channelConfigs[index]
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(modifier = Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(when(config.type) { ChannelType.TELEGRAM -> Icons.Default.Send; ChannelType.DISCORD -> Icons.Default.Forum; ChannelType.SLACK -> Icons.Default.Work; else -> Icons.Default.Language }, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(config.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("${config.type.displayName} · ${if (config.enabled) string("enabled") else string("disabled")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { SectionHeader("Add Channel") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChannelType.entries.forEach { type ->
                            FilterChip(selected = newChannelType == type, onClick = { newChannelType = type }, label = { Text(type.displayName, fontSize = 11.sp) })
                        }
                    }
                    OutlinedTextField(value = newChannelName, onValueChange = { newChannelName = it }, label = { Text(string("channels")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(8.dp))
                    OutlinedTextField(value = newChannelToken, onValueChange = { newChannelToken = it }, label = { Text("Bot Token / API Key") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(8.dp))
                    if (newChannelType == ChannelType.DISCORD || newChannelType == ChannelType.SLACK) {
                        OutlinedTextField(value = newChannelWebhook, onValueChange = { newChannelWebhook = it }, label = { Text("Webhook URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(8.dp))
                    }
                    Button(onClick = {
                        if (newChannelName.isNotEmpty()) {
                            onAddChannel(ChannelConfig(name = newChannelName, type = newChannelType, token = newChannelToken, webhookUrl = newChannelWebhook))
                            newChannelName = ""; newChannelToken = ""; newChannelWebhook = ""
                        }
                    }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) { Text(string("channels")) }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}
