package ai.frankenai.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import ai.frankenai.desktop.agent.AgentOrchestrator
import ai.frankenai.desktop.agent.DesktopTools
import ai.frankenai.desktop.llm.LlmConfig
import ai.frankenai.desktop.ui.navigation.ActivityBar
import ai.frankenai.desktop.ui.navigation.Screen
import ai.frankenai.desktop.ui.navigation.SidePanel
import ai.frankenai.desktop.ui.navigation.StatusBar
import ai.frankenai.desktop.ui.navigation.TabBar
import ai.frankenai.desktop.ui.screen.CanvasScreen
import ai.frankenai.desktop.ui.screen.ChatScreen
import ai.frankenai.desktop.ui.screen.SettingsScreen
import ai.frankenai.desktop.ui.screen.TalkModeScreen
import ai.frankenai.desktop.ui.theme.AppColors
import ai.frankenai.desktop.ui.theme.frankenAITheme
import ai.frankenai.desktop.util.RuntimeLogger
import ai.frankenai.desktop.util.SettingsManager
import ai.frankenai.desktop.voice.DesktopVoiceEngine
import java.io.File

fun main() {
    val workspaceDir = File(SettingsManager.workspacePath).also { it.mkdirs() }
    RuntimeLogger.init(workspaceDir)
    RuntimeLogger.i("Main", "frankenAI Desktop starting... Workspace: ${workspaceDir.absolutePath}")

    val orchestrator = AgentOrchestrator(workspaceDir).also { orch ->
        val config = LlmConfig(
            cloudApiKey = SettingsManager.cloudApiKey,
            cloudApiUrl = SettingsManager.cloudApiUrl,
            cloudModel = SettingsManager.cloudModel,
            cloudProviderId = SettingsManager.cloudProviderId,
            preferLocal = false
        )
        orch.setCloudEnabled(SettingsManager.cloudEnabled)
        orch.setConfig(config)
    }

    DesktopTools.registerAll(workspaceDir)
    RuntimeLogger.i("Main", "Tools registered: ${ai.frankenai.desktop.llm.ToolRegistry.getAllToolNames()}")

    val voiceEngine = DesktopVoiceEngine()

    application {
        var currentScreen by remember { mutableStateOf(Screen.Chat) }
        var sidePanelVisible by remember { mutableStateOf(true) }
        val openTabs = remember { mutableStateListOf(Screen.Chat) }

        fun selectScreen(screen: Screen) {
            currentScreen = screen
            if (screen !in openTabs) {
                openTabs.add(screen)
            }
        }

        fun closeTab(screen: Screen) {
            openTabs.remove(screen)
            if (currentScreen == screen) {
                currentScreen = openTabs.lastOrNull() ?: Screen.Chat
                if (openTabs.isEmpty()) {
                    openTabs.add(currentScreen)
                }
            }
        }

        Window(
            onCloseRequest = ::exitApplication,
            title = "frankenAI Desktop",
            state = rememberWindowState(
                width = 1280.dp,
                height = 800.dp
            ),
            resizable = true
        ) {
            var isDarkTheme by remember { mutableStateOf(SettingsManager.darkTheme) }
            frankenAITheme(darkTheme = isDarkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(modifier = Modifier.weight(1f)) {
                            ActivityBar(
                                currentScreen = currentScreen,
                                onScreenSelected = { selectScreen(it) },
                                onToggleSidePanel = { sidePanelVisible = !sidePanelVisible },
                                isSidePanelVisible = sidePanelVisible
                            )

                            if (sidePanelVisible) {
                                SidePanel(
                                    currentScreen = currentScreen,
                                    orchestrator = orchestrator
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                TabBar(
                                    tabs = openTabs.toList(),
                                    currentScreen = currentScreen,
                                    onTabSelected = { currentScreen = it },
                                    onTabClosed = { closeTab(it) }
                                )

                                Box(modifier = Modifier.weight(1f)) {
                                    when (currentScreen) {
                                        Screen.Chat -> ChatScreen(
                                            orchestrator = orchestrator,
                                            onNavigateSettings = { selectScreen(Screen.Settings) }
                                        )
                                        Screen.Canvas -> CanvasScreen()
                                        Screen.Talk -> TalkModeScreen(
                                            onBack = { selectScreen(Screen.Chat) },
                                            voiceEngine = voiceEngine
                                        )
                                        Screen.Settings -> SettingsScreen(
                                            onNavigateBack = { selectScreen(Screen.Chat) },
                                            onConfigChanged = { config ->
                                                orchestrator.setConfig(config)
                                                orchestrator.setCloudEnabled(SettingsManager.cloudEnabled)
                                            },
                                            onThemeChanged = { isDarkTheme = SettingsManager.darkTheme }
                                        )
                                    }
                                }
                            }
                        }

                        StatusBar(
                            orchestrator = orchestrator,
                            currentScreen = currentScreen
                        )
                    }
                }
            }
        }
    }
}
