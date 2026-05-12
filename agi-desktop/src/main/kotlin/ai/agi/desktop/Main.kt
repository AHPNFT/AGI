package ai.agi.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import ai.agi.desktop.agent.AgentOrchestrator
import ai.agi.desktop.agent.DesktopTools
import ai.agi.desktop.llm.LlmConfig
import ai.agi.desktop.ui.screen.CanvasScreen
import ai.agi.desktop.ui.screen.ChatScreen
import ai.agi.desktop.ui.screen.SettingsScreen
import ai.agi.desktop.ui.screen.TalkModeScreen
import ai.agi.desktop.ui.theme.AGITheme
import ai.agi.desktop.util.RuntimeLogger
import ai.agi.desktop.util.SettingsManager
import ai.agi.desktop.voice.DesktopVoiceEngine
import java.io.File

fun main() {
    val workspaceDir = File(SettingsManager.workspacePath).also { it.mkdirs() }
    RuntimeLogger.init(workspaceDir)
    RuntimeLogger.i("Main", "AGI Desktop starting... Workspace: ${workspaceDir.absolutePath}")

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
    RuntimeLogger.i("Main", "Tools registered: ${ai.agi.desktop.llm.ToolRegistry.getAllToolNames()}")

    val voiceEngine = DesktopVoiceEngine()

    application {
        var isDarkTheme by remember { mutableStateOf(true) }
        var currentScreen by remember { mutableStateOf("chat") }

            Window(
            onCloseRequest = ::exitApplication,
            title = "AGI Desktop",
            state = rememberWindowState(
                width = 1200.dp,
                height = 800.dp
            ),
            resizable = true
        ) {
            AGITheme(darkTheme = isDarkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    when (currentScreen) {
                        "chat" -> ChatScreen(
                            orchestrator = orchestrator,
                            onNavigateSettings = { currentScreen = "settings" },
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = { isDarkTheme = !isDarkTheme }
                        )
                        "canvas" -> CanvasScreen(
                            onBack = { currentScreen = "chat" }
                        )
                        "talk" -> TalkModeScreen(
                            onBack = { currentScreen = "chat" },
                            voiceEngine = voiceEngine
                        )
                        "settings" -> SettingsScreen(
                            onNavigateBack = { currentScreen = "chat" },
                            onConfigChanged = { config ->
                                orchestrator.setConfig(config)
                                orchestrator.setCloudEnabled(SettingsManager.cloudEnabled)
                            }
                        )
                    }
                }
            }
        }
    }
}
