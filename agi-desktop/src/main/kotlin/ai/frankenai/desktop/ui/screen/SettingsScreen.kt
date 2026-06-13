package ai.frankenai.desktop.ui.screen

import ai.frankenai.desktop.ui.theme.AppColors
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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
import ai.frankenai.desktop.util.RuntimeLogger
import ai.frankenai.desktop.util.SettingsManager
import ai.frankenai.desktop.util.Strings
import ai.frankenai.desktop.util.string
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onConfigChanged: (LlmConfig) -> Unit,
    onThemeChanged: () -> Unit = {}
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

    Column(
        modifier = Modifier.fillMaxSize().background(AppColors.Background)
    ) {
        ScrollableTabRow(
            selectedTabIndex = if (selectedTab > 10) 10 else selectedTab,
            edgePadding = 16.dp,
            containerColor = AppColors.Surface,
            contentColor = AppColors.OnSurface,
            divider = { HorizontalDivider(color = AppColors.SidePanelBorder, thickness = 1.dp) }
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = {
                        RuntimeLogger.logClick("SettingsScreen", "action=switch_tab, tab=$title")
                        selectedTab = index
                    },
                    text = {
                        Text(
                            title,
                            fontSize = 11.sp,
                            fontWeight = if (selectedTab == index) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = FontFamily.Monospace,
                            color = if (selectedTab == index) AppColors.PrimaryLight else AppColors.OnSurfaceVariant
                        )
                    },
                    selectedContentColor = AppColors.Primary,
                    unselectedContentColor = AppColors.OnSurfaceVariant
                )
            }
        }

        Box(modifier = Modifier.weight(1f)) {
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

                10 -> AboutTab(onThemeChanged = onThemeChanged)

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
internal fun SectionHeader(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProviderSelector(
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
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            providers.forEach { provider ->
                DropdownMenuItem(
                    text = { Text(provider.name) },
                    onClick = {
                        RuntimeLogger.logClick("SettingsScreen", "action=select_provider, provider=${provider.name}")
                        onSelect(provider); expanded = false
                    }
                )
            }
        }
    }
}
