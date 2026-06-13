package ai.frankenai.desktop.ui.screen

import ai.frankenai.desktop.ui.theme.AppColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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

import ai.frankenai.desktop.llm.local.*
import ai.frankenai.desktop.util.SettingsManager
import kotlinx.coroutines.CoroutineScope
import java.io.File
import ai.frankenai.desktop.util.string
import ai.frankenai.desktop.agent.mcp.McpServer
import ai.frankenai.desktop.llm.local.DesktopModelInfo
import ai.frankenai.desktop.llm.local.DownloadState
import ai.frankenai.desktop.llm.local.LlamaCppEngine
import ai.frankenai.desktop.llm.local.LocalEngineManager
import ai.frankenai.desktop.llm.local.ModelDownloadManager
import ai.frankenai.desktop.llm.local.OllamaLlmEngine
import ai.frankenai.desktop.util.Strings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.launch

@Composable
internal fun LocalModelTab(
    localEnabled: Boolean,
    preferLocal: Boolean,
    ollamaModels: List<String>,
    ggufModels: List<ai.frankenai.desktop.llm.local.GgufModelInfo>,
    selectedOllamaModel: String,
    onLocalEnabledChange: (Boolean) -> Unit,
    onPreferLocalChange: (Boolean) -> Unit,
    onOllamaModelChange: (String) -> Unit,
    onRefreshOllama: () -> Unit,
    onRefreshGguf: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope
) {
    val workspacePath = SettingsManager.workspacePath
    val downloadManager = remember { ModelDownloadManager(File(workspacePath, "models")) }
    val availableModels = remember { ModelDownloadManager.AVAILABLE_DESKTOP_MODELS }
    var selectedCategory by remember { mutableStateOf("all") }
    var showDownloadDialog by remember { mutableStateOf<DesktopModelInfo?>(null) }
    val installedFiles = remember { mutableStateOf(downloadManager.getInstalledModels()) }

    fun refreshInstalled() {
        installedFiles.value = downloadManager.getInstalledModels()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader("Local Model Engine") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Local Model", style = MaterialTheme.typography.titleMedium)
                            Text("Use Ollama or llama.cpp for local inference", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = localEnabled, onCheckedChange = onLocalEnabledChange)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Prefer Local", style = MaterialTheme.typography.titleMedium)
                            Text("Use local model when available, fallback to cloud", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = preferLocal, onCheckedChange = onPreferLocalChange)
                    }
                }
            }
        }

        item { SectionHeader("Ollama") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Ollama Models", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onRefreshOllama) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Refresh")
                        }
                    }
                    if (ollamaModels.isEmpty()) {
                        Text("No Ollama models found. Install Ollama or pull models below.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        ollamaModels.forEach { model ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = model == selectedOllamaModel, onClick = { onOllamaModelChange(model) })
                                Text(model, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }

        item { SectionHeader("GGUF Models (llama.cpp)") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("GGUF Files", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onRefreshGguf) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Scan")
                        }
                    }
                    if (ggufModels.isEmpty()) {
                        Text("No GGUF models found. Download models below or set LLAMA_CPP_PATH.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        ggufModels.forEach { model ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(model.name, style = MaterialTheme.typography.bodyMedium)
                                    Text("${model.sizeMB}MB - ${model.fileName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }
                }
            }
        }

        item { SectionHeader("Download Models") }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "All", "small" to "Small", "medium" to "Medium", "vl" to "Vision", "ollama" to "Ollama").forEach { (cat, label) ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
        }

        val filteredModels = if (selectedCategory == "all") availableModels else availableModels.filter { it.category == selectedCategory }

        items(filteredModels.size) { index ->
            val model = filteredModels[index]
            val isInstalled = if (model.isOllama) {
                ollamaModels.any { it.startsWith(model.ollamaModelName.split(":").first()) }
            } else {
                downloadManager.isModelInstalled(model.fileName)
            }
            val downloadState = downloadManager.getDownloadState(model.id).collectAsState()

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    when {
                                        model.isOllama -> Icons.Default.CloudDownload
                                        model.category == "vl" -> Icons.Default.Visibility
                                        else -> Icons.Default.Psychology
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(model.name, style = MaterialTheme.typography.titleSmall)
                            }
                            Text(model.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.height(4.dp))
                            Row {
                                Text(model.size, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("${model.minRamMB}MB RAM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (model.isOllama) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Ollama", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                                }
                                if (model.isGguf) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("GGUF", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                                }
                            }
                        }

                        when {
                            isInstalled -> {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Installed", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                            }
                            downloadState.value.progress in 0f..0.99f -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    LinearProgressIndicator(
                                        progress = { downloadState.value.progress },
                                        modifier = Modifier.width(80.dp).height(6.dp),
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row {
                                        if (downloadState.value.isPaused) {
                                            IconButton(onClick = { downloadManager.resumeDownload(model.id) }, modifier = Modifier.size(24.dp)) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = "Resume", modifier = Modifier.size(16.dp))
                                            }
                                        } else {
                                            IconButton(onClick = { downloadManager.pauseDownload(model.id) }, modifier = Modifier.size(24.dp)) {
                                                Icon(Icons.Default.Pause, contentDescription = "Pause", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        IconButton(onClick = { downloadManager.cancelDownload(model.id) }, modifier = Modifier.size(24.dp)) {
                                            Icon(Icons.Default.Close, contentDescription = "Cancel", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                            downloadState.value.progress == -2f -> {
                                IconButton(onClick = { downloadManager.downloadModel(model, scope) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            else -> {
                                Button(onClick = { downloadManager.downloadModel(model, scope) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Download", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    if (downloadState.value.progress in 0f..1f && downloadState.value.status.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(downloadState.value.status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (downloadState.value.speed.isNotEmpty()) {
                            Text("${downloadState.value.downloadedSize} - ${downloadState.value.speed}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    LaunchedEffect(downloadState.value.progress) {
                        if (downloadState.value.progress == 1f) {
                            refreshInstalled()
                            if (model.isOllama) onRefreshOllama() else onRefreshGguf()
                        }
                    }
                }
            }
        }

        item { SectionHeader("Installed Models") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (installedFiles.value.isEmpty() && ollamaModels.isEmpty()) {
                        Text("No models installed yet. Download from above.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        ollamaModels.forEach { model ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(model, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text("Ollama", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        installedFiles.value.forEach { file ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(String.format("%.1f MB", file.length() / (1024.0 * 1024.0)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = {
                                    downloadManager.deleteModel(file.name)
                                    refreshInstalled()
                                    onRefreshGguf()
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}
