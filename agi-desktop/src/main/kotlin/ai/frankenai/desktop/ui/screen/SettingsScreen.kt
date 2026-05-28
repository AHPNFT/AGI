package ai.frankenai.desktop.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.frankenai.desktop.llm.CloudProvider
import ai.frankenai.desktop.llm.CloudProviderManager
import ai.frankenai.desktop.llm.LlmConfig
import ai.frankenai.desktop.llm.ToolRegistry
import ai.frankenai.desktop.llm.local.LocalEngineManager
import ai.frankenai.desktop.llm.local.LlamaCppEngine
import ai.frankenai.desktop.llm.local.OllamaLlmEngine
import ai.frankenai.desktop.llm.local.ModelDownloadManager
import ai.frankenai.desktop.llm.local.DesktopModelInfo
import ai.frankenai.desktop.llm.local.DownloadState
import ai.frankenai.desktop.agent.channel.ChannelBotManager
import ai.frankenai.desktop.agent.channel.ChannelType
import ai.frankenai.desktop.agent.channel.ChannelConfig
import ai.frankenai.desktop.agent.gateway.GatewayServer
import ai.frankenai.desktop.agent.mcp.McpServer
import ai.frankenai.desktop.agent.scheduler.CronScheduler
import ai.frankenai.desktop.agent.scheduler.CronTask
import ai.frankenai.desktop.agent.scheduler.CronSchedule
import ai.frankenai.desktop.agent.scheduler.CronAction
import ai.frankenai.desktop.agent.scheduler.ScheduleType
import ai.frankenai.desktop.agent.scheduler.ActionType
import ai.frankenai.desktop.agent.security.SandboxSecurity
import ai.frankenai.desktop.agent.security.PermissionManager
import ai.frankenai.desktop.agent.skills.frankenAISkillManager
import ai.frankenai.desktop.agent.skills.SkillInfo
import ai.frankenai.desktop.agent.market.MarketSearchService
import ai.frankenai.desktop.agent.market.MarketItem
import ai.frankenai.desktop.util.SettingsManager
import ai.frankenai.desktop.util.Strings
import ai.frankenai.desktop.util.string
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onConfigChanged: (LlmConfig) -> Unit
) {
    var cloudEnabled by remember { mutableStateOf(SettingsManager.cloudEnabled) }
    var apiKey by remember { mutableStateOf(SettingsManager.cloudApiKey) }
    var apiUrl by remember { mutableStateOf(SettingsManager.cloudApiUrl) }
    var cloudModel by remember { mutableStateOf(SettingsManager.cloudModel) }
    var selectedProviderId by remember { mutableStateOf(SettingsManager.cloudProviderId) }
    var localEnabled by remember { mutableStateOf(SettingsManager.localEnabled) }
    var preferLocal by remember { mutableStateOf(SettingsManager.preferLocal) }
    var voiceEnabled by remember { mutableStateOf(SettingsManager.voiceEnabled) }
    var ttsEnabled by remember { mutableStateOf(SettingsManager.ttsEnabled) }
    var workspacePath by remember { mutableStateOf(SettingsManager.workspacePath) }
    var showApiKey by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }
    var currentLang by remember { mutableStateOf(Strings.currentLanguage) }
    var ollamaModels by remember { mutableStateOf(listOf<String>()) }
    var ggufModels by remember { mutableStateOf(listOf<ai.frankenai.desktop.llm.local.GgufModelInfo>()) }
    var selectedOllamaModel by remember { mutableStateOf("") }
    var securityLevel by remember { mutableStateOf(SandboxSecurity.getSecurityLevel()) }
    var gatewayRunning by remember { mutableStateOf(false) }
    var mcpRunning by remember { mutableStateOf(false) }
    var scheduledTasks by remember { mutableStateOf(listOf<CronTask>()) }
    var installedSkills by remember { mutableStateOf(listOf<SkillInfo>()) }
    var marketResults by remember { mutableStateOf(listOf<MarketItem>()) }
    var marketQuery by remember { mutableStateOf("") }
    var channelConfigs by remember { mutableStateOf(listOf<ChannelConfig>()) }
    val scope = rememberCoroutineScope()

    val providers = CloudProviderManager.getAllProviders()

    fun saveAndNotify() {
        SettingsManager.cloudEnabled = cloudEnabled
        SettingsManager.cloudApiKey = apiKey
        SettingsManager.cloudApiUrl = apiUrl
        SettingsManager.cloudModel = cloudModel
        SettingsManager.cloudProviderId = selectedProviderId
        SettingsManager.localEnabled = localEnabled
        SettingsManager.preferLocal = preferLocal
        SettingsManager.voiceEnabled = voiceEnabled
        SettingsManager.ttsEnabled = ttsEnabled
        SettingsManager.workspacePath = workspacePath
        onConfigChanged(LlmConfig(
            cloudApiKey = apiKey,
            cloudApiUrl = apiUrl,
            cloudModel = cloudModel,
            cloudProviderId = selectedProviderId,
            preferLocal = preferLocal
        ))
    }

    val tabs = listOf(
        string("model_tab"),
        "Local Model",
        string("voice_tab"),
        string("tools_tab"),
        "Skills",
        "Channels",
        "Gateway",
        "Security",
        string("workspace_tab"),
        string("logs_tab"),
        string("about_tab")
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(string("settings"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = string("back"))
                    }
                },
                actions = {
                    IconButton(onClick = { selectedTab = 6 }) {
                        Icon(Icons.Default.Language, contentDescription = string("language"))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier.fillMaxSize().padding(paddingValues)
        ) {
            ScrollableTabRow(
                selectedTabIndex = if (selectedTab > 10) 10 else selectedTab,
                edgePadding = 16.dp,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title, fontSize = 12.sp, fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal) }
                    )
                }
            }

            when (selectedTab) {
                0 -> ModelTab(cloudEnabled, apiKey, apiUrl, cloudModel, selectedProviderId, showApiKey, providers, saveAndNotify = {
                    cloudEnabled = it; saveAndNotify()
                }, onApiKeyChange = { apiKey = it; saveAndNotify() }, onApiUrlChange = { apiUrl = it; saveAndNotify() },
                    onModelChange = { cloudModel = it; saveAndNotify() }, onProviderChange = { p ->
                        selectedProviderId = p.id; apiUrl = p.defaultUrl; cloudModel = p.defaultModel; saveAndNotify()
                    }, onShowApiKeyChange = { showApiKey = it })

                1 -> LocalModelTab(localEnabled, preferLocal, ollamaModels, ggufModels, selectedOllamaModel,
                    onLocalEnabledChange = { localEnabled = it; saveAndNotify() },
                    onPreferLocalChange = { preferLocal = it; saveAndNotify() },
                    onOllamaModelChange = { selectedOllamaModel = it },
                    onRefreshOllama = { ollamaModels = LocalEngineManager.getOllamaEngine().getAvailableModels() },
                    onRefreshGguf = { ggufModels = LocalEngineManager.getLlamaCppEngine().scanGgufModels() },
                    scope = scope)

                2 -> VoiceTab(voiceEnabled, ttsEnabled, onVoiceEnabledChange = { voiceEnabled = it; saveAndNotify() },
                    onTtsEnabledChange = { ttsEnabled = it; saveAndNotify() })

                3 -> ToolsTab()

                4 -> SkillsTab(installedSkills, marketResults, marketQuery,
                    onRefreshSkills = { val mgr = frankenAISkillManager(File(workspacePath, "skills")); mgr.scanAndLoad(); installedSkills = mgr.listSkills() },
                    onSearchMarket = { q -> marketQuery = q; scope.launch { marketResults = MarketSearchService().searchGitHub(q) } },
                    onInstallSkill = { url -> scope.launch { val mgr = frankenAISkillManager(File(workspacePath, "skills")); mgr.installFromGitHub(url); mgr.scanAndLoad(); installedSkills = mgr.listSkills() } },
                    onMarketQueryChange = { marketQuery = it })

                5 -> ChannelsTab(channelConfigs,
                    onRefreshChannels = { val mgr = ChannelBotManager(File(workspacePath, "channels")); channelConfigs = mgr.getChannels() },
                    onAddChannel = { config -> val mgr = ChannelBotManager(File(workspacePath, "channels")); mgr.addChannel(config); channelConfigs = mgr.getChannels() })

                6 -> GatewayTab(gatewayRunning, mcpRunning,
                    onToggleGateway = { gatewayRunning = !gatewayRunning },
                    onToggleMcp = { mcpRunning = !mcpRunning })

                7 -> SecurityTab(securityLevel,
                    onSecurityLevelChange = { securityLevel = it; SandboxSecurity.setSecurityLevel(it) })

                8 -> WorkspaceTab(workspacePath, onPathChange = { workspacePath = it; saveAndNotify() })

                9 -> LogsTab(workspacePath)

                10 -> AboutTab()

                11 -> LanguageTab(currentLang, onLanguageChange = { code ->
                    Strings.setLanguage(code)
                    currentLang = code
                    selectedTab = 0
                })
            }
        }
    }
}

@Composable
private fun LocalModelTab(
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
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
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
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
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
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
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
                shape = RoundedCornerShape(12.dp),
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
                                        progress = downloadState.value.progress,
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
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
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

@Composable
private fun SkillsTab(
    installedSkills: List<SkillInfo>,
    marketResults: List<MarketItem>,
    marketQuery: String,
    onRefreshSkills: () -> Unit,
    onSearchMarket: (String) -> Unit,
    onInstallSkill: (String) -> Unit,
    onMarketQueryChange: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader("Installed Skills") }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${installedSkills.size} skills installed", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onRefreshSkills) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Refresh")
                }
            }
        }
        items(installedSkills.size) { index ->
            val skill = installedSkills[index]
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(modifier = Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (skill.isEnabled) Icons.Default.CheckCircle else Icons.Default.Cancel, contentDescription = null, tint = if (skill.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${skill.manifest.emoji} ${skill.manifest.name}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(skill.manifest.description.take(80), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("v${skill.manifest.version}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { SectionHeader("Skill Market") }
        item {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = marketQuery, onValueChange = onMarketQueryChange, label = { Text("Search skills...") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp), singleLine = true)
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = { if (marketQuery.isNotEmpty()) onSearchMarket(marketQuery) }, shape = RoundedCornerShape(8.dp)) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
        items(marketResults.size) { index ->
            val item = marketResults[index]
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Row {
                            Icon(Icons.Default.StarOutline, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("${item.stars}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text(item.description.take(100), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.owner} · ${item.itemType.uppercase()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { onInstallSkill(item.htmlUrl) }) { Text("Install") }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun ChannelsTab(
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
        item { SectionHeader("Channel Bots") }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${channelConfigs.size} channels configured", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onRefreshChannels) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Refresh")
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
                        Text("${config.type.displayName} · ${if (config.enabled) "Enabled" else "Disabled"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    OutlinedTextField(value = newChannelName, onValueChange = { newChannelName = it }, label = { Text("Channel Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(8.dp))
                    OutlinedTextField(value = newChannelToken, onValueChange = { newChannelToken = it }, label = { Text("Bot Token / API Key") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(8.dp))
                    if (newChannelType == ChannelType.DISCORD || newChannelType == ChannelType.SLACK) {
                        OutlinedTextField(value = newChannelWebhook, onValueChange = { newChannelWebhook = it }, label = { Text("Webhook URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(8.dp))
                    }
                    Button(onClick = {
                        if (newChannelName.isNotEmpty()) {
                            onAddChannel(ChannelConfig(name = newChannelName, type = newChannelType, token = newChannelToken, webhookUrl = newChannelWebhook))
                            newChannelName = ""; newChannelToken = ""; newChannelWebhook = ""
                        }
                    }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) { Text("Add Channel") }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun GatewayTab(
    gatewayRunning: Boolean,
    mcpRunning: Boolean,
    onToggleGateway: () -> Unit,
    onToggleMcp: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader("HTTP Gateway") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Gateway Server", style = MaterialTheme.typography.titleMedium)
                            Text("HTTP API on port 8080 for external integrations", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = onToggleGateway, colors = ButtonDefaults.buttonColors(containerColor = if (gatewayRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(8.dp)) {
                            Text(if (gatewayRunning) "Stop" else "Start")
                        }
                    }
                    if (gatewayRunning) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Running on http://localhost:8080", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        Text("Dashboard: http://localhost:8080/", style = MaterialTheme.typography.bodySmall)
                        Text("Chat API: POST /api/chat", style = MaterialTheme.typography.bodySmall)
                        Text("Stream API: POST /api/chat/stream", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item { SectionHeader("MCP Server") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("MCP Protocol Server", style = MaterialTheme.typography.titleMedium)
                            Text("Model Context Protocol on port 5100", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = onToggleMcp, colors = ButtonDefaults.buttonColors(containerColor = if (mcpRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(8.dp)) {
                            Text(if (mcpRunning) "Stop" else "Start")
                        }
                    }
                    if (mcpRunning) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Running on port 5100", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun SecurityTab(
    securityLevel: SandboxSecurity.SecurityLevel,
    onSecurityLevelChange: (SandboxSecurity.SecurityLevel) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader("Security Level") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SandboxSecurity.SecurityLevel.entries.forEach { level ->
                        val desc = when(level) {
                            SandboxSecurity.SecurityLevel.UNRESTRICTED -> "No restrictions. All tools and commands allowed."
                            SandboxSecurity.SecurityLevel.STANDARD -> "System paths protected. Dangerous commands blocked."
                            SandboxSecurity.SecurityLevel.STRICT -> "Maximum security. Command chaining blocked. Restricted tools disabled."
                        }
                        val icon = when(level) {
                            SandboxSecurity.SecurityLevel.UNRESTRICTED -> Icons.Default.LockOpen
                            SandboxSecurity.SecurityLevel.STANDARD -> Icons.Default.VerifiedUser
                            SandboxSecurity.SecurityLevel.STRICT -> Icons.Default.GppGood
                        }
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = securityLevel == level, onClick = { onSecurityLevelChange(level) })
                            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = when(level) {
                                SandboxSecurity.SecurityLevel.UNRESTRICTED -> MaterialTheme.colorScheme.error
                                SandboxSecurity.SecurityLevel.STANDARD -> MaterialTheme.colorScheme.primary
                                SandboxSecurity.SecurityLevel.STRICT -> MaterialTheme.colorScheme.tertiary
                            })
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(level.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        item { SectionHeader("Security Features") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    val features = listOf(
                        "Dangerous command blocking" to true,
                        "System path protection" to true,
                        "Tool permission management" to true,
                        "Command chaining restriction (strict)" to (securityLevel == SandboxSecurity.SecurityLevel.STRICT),
                        "Elevated privilege blocking (strict)" to (securityLevel == SandboxSecurity.SecurityLevel.STRICT)
                    )
                    features.forEach { (feature, enabled) ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (enabled) Icons.Default.CheckCircle else Icons.Default.Circle, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(feature, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun ModelTab(
    cloudEnabled: Boolean,
    apiKey: String,
    apiUrl: String,
    cloudModel: String,
    selectedProviderId: String,
    showApiKey: Boolean,
    providers: List<CloudProvider>,
    saveAndNotify: (Boolean) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onApiUrlChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onProviderChange: (CloudProvider) -> Unit,
    onShowApiKeyChange: (Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("cloud_model_config")) }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(string("enable_cloud"), style = MaterialTheme.typography.titleMedium)
                        Switch(checked = cloudEnabled, onCheckedChange = saveAndNotify)
                    }
                    AnimatedVisibility(visible = cloudEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(string("provider"), style = MaterialTheme.typography.labelLarge)
                            ProviderSelector(providers = providers, selectedId = selectedProviderId, onSelect = onProviderChange)
                            OutlinedTextField(value = apiUrl, onValueChange = onApiUrlChange, label = { Text(string("api_url")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(8.dp))
                            OutlinedTextField(value = apiKey, onValueChange = onApiKeyChange, label = { Text(string("api_key")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { IconButton(onClick = { onShowApiKeyChange(!showApiKey) }) { Icon(if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null) } }, shape = RoundedCornerShape(8.dp))
                            OutlinedTextField(value = cloudModel, onValueChange = onModelChange, label = { Text(string("model_name")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(8.dp))
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun VoiceTab(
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

@Composable
private fun ToolsTab() {
    val toolNames = ToolRegistry.getAllToolNames()
    val grouped = toolNames.groupBy { name ->
        when {
            name.startsWith("shell") || name == "execute_code" || name == "get_system_info" || name == "get_device_info" -> string("group_system")
            name.startsWith("web") -> string("group_web")
            name.startsWith("read") || name.startsWith("write") || name.startsWith("list") || name.startsWith("delete") || name.startsWith("move") -> string("group_files")
            name.startsWith("open") || name == "set_clipboard" || name == "show_notification" || name == "take_screenshot" || name == "open_file" -> string("group_desktop")
            name.startsWith("todo") -> string("group_tasks")
            name.startsWith("cron") -> string("group_scheduler")
            name.startsWith("memory") || name == "session_search" -> string("group_memory")
            name.startsWith("context") -> string("group_context")
            name.startsWith("tool_permission") -> string("group_permissions")
            name.startsWith("list_cloud") || name.startsWith("switch_cloud") -> string("group_model")
            else -> string("group_other")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("registered_tools")) }
        item {
            Text(string("total_tools", toolNames.size), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(8.dp))
        }
        for ((group, tools) in grouped) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(group, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(tools.joinToString(", "), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun WorkspaceTab(workspacePath: String, onPathChange: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("workspace_dir")) }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    OutlinedTextField(value = workspacePath, onValueChange = onPathChange, label = { Text(string("workspace_dir")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(8.dp))
                    Text(string("workspace_desc"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    val wsDir = File(workspacePath)
                    if (wsDir.exists()) {
                        val subdirs = wsDir.listFiles()?.filter { it.isDirectory }?.map { it.name }?.sorted() ?: emptyList()
                        if (subdirs.isNotEmpty()) {
                            Text(string("subdirectories"), style = MaterialTheme.typography.labelMedium)
                            subdirs.forEach { dir -> Text("  $dir", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                        }
                    }
                }
            }
        }
        item { SectionHeader(string("data_management")) }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { File(workspacePath, "sessions").mkdirs() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) {
                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(string("sessions"))
                }
                OutlinedButton(onClick = { File(workspacePath, "memory").mkdirs() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) {
                    Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(string("memory"))
                }
                OutlinedButton(onClick = { File(workspacePath, "context").mkdirs() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(string("context"))
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun LogsTab(workspacePath: String) {
    var logContent by remember { mutableStateOf("") }
    var autoRefresh by remember { mutableStateOf(true) }

    LaunchedEffect(autoRefresh) {
        while (autoRefresh) {
            val logDir = File(workspacePath, "logs")
            val logFile = logDir.listFiles()?.maxByOrNull { it.lastModified() }
            if (logFile != null && logFile.exists()) {
                val lines = logFile.readLines().takeLast(100)
                logContent = lines.joinToString("\n")
            } else {
                logContent = "${Strings.get("no_logs")} ${logDir.absolutePath}"
            }
            kotlinx.coroutines.delay(2000)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("runtime_logs")) }
        item {
            Card(modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp, max = 500.dp), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(string("runtime_log"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row {
                            Text(string("auto_refresh"), style = MaterialTheme.typography.bodySmall)
                            Switch(checked = autoRefresh, onCheckedChange = { autoRefresh = it }, modifier = Modifier.height(24.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Card(modifier = Modifier.fillMaxWidth().weight(1f), shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Box(modifier = Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                            Text(logContent, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp), modifier = Modifier.padding(8.dp))
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun AboutTab() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("about_title")) }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("AGI Desktop", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(string("version"), style = MaterialTheme.typography.bodyMedium)
                    Text(string("description"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("${string("platform")}: ${System.getProperty("os.name")} ${System.getProperty("os.arch")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${string("java_version")}: ${System.getProperty("java.version")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${string("tools_registered")}: ${ToolRegistry.getAllToolNames().size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun LanguageTab(currentLang: String, onLanguageChange: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { SectionHeader(string("language")) }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Strings.supportedLanguages.forEach { (code, labelKey) ->
                        val label = if (code.isEmpty()) string("follow_system") else string(labelKey)
                        val isSelected = currentLang == code

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { onLanguageChange(code) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isSelected) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(label, color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }
                        if (code != Strings.supportedLanguages.last().first) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 8.dp))
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProviderSelector(
    providers: List<CloudProvider>,
    selectedId: String,
    onSelect: (CloudProvider) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = providers.find { it.id == selectedId } ?: providers.first()

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected.name,
            onValueChange = {},
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(),
            shape = RoundedCornerShape(8.dp)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            providers.forEach { provider ->
                DropdownMenuItem(
                    text = { Text(provider.name) },
                    onClick = { onSelect(provider); expanded = false }
                )
            }
        }
    }
}
