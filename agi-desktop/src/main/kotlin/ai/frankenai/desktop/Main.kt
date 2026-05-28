package ai.frankenai.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import ai.frankenai.desktop.agent.AgentOrchestrator
import ai.frankenai.desktop.agent.DesktopTools
import ai.frankenai.desktop.llm.LlmConfig
import ai.frankenai.desktop.ui.screen.CanvasScreen
import ai.frankenai.desktop.ui.screen.ChatScreen
import ai.frankenai.desktop.ui.screen.SettingsScreen
import ai.frankenai.desktop.ui.screen.TalkModeScreen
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
        var isDarkTheme by remember { mutableStateOf(true) }
        var currentScreen by remember { mutableStateOf("chat") }

        Window(
            onCloseRequest = ::exitApplication,
            title = "frankenAI Desktop",
            state = rememberWindowState(
                width = 1200.dp,
                height = 800.dp
            ),
            resizable = true
        ) {
            frankenAITheme(darkTheme = isDarkTheme) {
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
