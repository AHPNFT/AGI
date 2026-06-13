package ai.frankenai.nativeapp

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.LocaleList
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import ai.frankenai.nativeapp.onboarding.OnboardingScreen
import ai.frankenai.nativeapp.onboarding.RiskDisclaimerScreen
import ai.frankenai.nativeapp.ui.AGIApp
import ai.frankenai.nativeapp.ui.MainViewModel
import ai.frankenai.nativeapp.ui.theme.AGITheme
import ai.frankenai.nativeapp.ui.theme.AGIWarning
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        val viewModel = MainViewModel(applicationContext)
        val app = applicationContext as FrankenAIApplication

        setContent {
            AGITheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val isAppReady by app.isAppReady.collectAsState()
                    val initStep by app.initStep.collectAsState()
                    val isOnboarded by viewModel.isOnboarded.collectAsState()
                    val isRiskAccepted by viewModel.isRiskAccepted.collectAsState()

                    val configState = remember { mutableStateOf(checkKeyConfig(applicationContext)) }

                    if (!isAppReady) {
                        if (configState.value.needsConfig) {
                            ConfigGuideScreen(
                                missingItems = configState.value.missingItems,
                                onConfigComplete = {
                                    configState.value = checkKeyConfig(applicationContext)
                                    if (!configState.value.needsConfig) {
                                        app.startDeferredInit()
                                    }
                                }
                            )
                        } else {
                            InitScreen(step = initStep)
                        }
                    } else if (isOnboarded) {
                        AGIApp()
                    } else if (isRiskAccepted) {
                        OnboardingScreen(
                            onComplete = { viewModel.setOnboarded(true) }
                        )
                    } else {
                        RiskDisclaimerScreen(
                            onAccepted = { viewModel.setRiskAccepted(true) }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val app = applicationContext as FrankenAIApplication
        val config = checkKeyConfig(applicationContext)
        if (!config.needsConfig && !app.isAppReady.value) {
            app.startDeferredInit()
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        val navigateTo = intent?.getStringExtra("navigate_to")
        val voiceInput = intent?.getStringExtra("voice_input")
        if (navigateTo != null) {
            ai.frankenai.nativeapp.ui.NavigationCommand.send(navigateTo, voiceInput)
        }
    }

    override fun attachBaseContext(newBase: Context) {
        val wrappedContext = applyLanguageToContext(newBase)
        super.attachBaseContext(wrappedContext)
    }

    private fun applyLanguageToContext(context: Context): Context {
        return try {
            val langCode = runBlocking {
                context.agiDataStore.data.map { it[stringPreferencesKey("app_language")] ?: "" }.first()
            }
            val locale = if (langCode.isEmpty()) {
                Locale.getDefault()
            } else {
                FrankenAIApplication.localeFromCode(langCode)
            }
            val config = Configuration(context.resources.configuration)
            config.setLocale(locale)
            LocaleList.setDefault(LocaleList(locale))
            config.setLocales(LocaleList(locale))
            context.createConfigurationContext(config)
        } catch (e: Exception) {
            context
        }
    }

    companion object {
        data class KeyConfigResult(
            val needsConfig: Boolean,
            val missingItems: List<String>
        )

        fun checkKeyConfig(context: Context): KeyConfigResult {
            val missing = mutableListOf<String>()

            val hasOverlay = Settings.canDrawOverlays(context)
            if (!hasOverlay) missing.add("悬浮窗权限")

            val hasRecordAudio = context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!hasRecordAudio) missing.add("麦克风权限")

            return KeyConfigResult(
                needsConfig = missing.isNotEmpty(),
                missingItems = missing
            )
        }
    }
}


@androidx.compose.runtime.Composable
private fun InitScreen(step: String) {
    val infiniteTransition = rememberInfiniteTransition(label = "dots")
    val dotCount by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dotCount"
    )
    val dots = ".".repeat((dotCount.toInt() + 1).coerceIn(1, 4))

    val bgColor = MaterialTheme.colorScheme.background
    val primaryColor = MaterialTheme.colorScheme.primary
    val textColor = MaterialTheme.colorScheme.onBackground
    val textSecondaryColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                color = primaryColor,
                strokeWidth = 3.dp,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = "初始化，请稍等$dots",
                color = primaryColor,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            if (step.isNotEmpty() && step != "初始化完成") {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = step,
                    color = textSecondaryColor,
                    fontSize = 14.sp
                )
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun ConfigGuideScreen(
    missingItems: List<String>,
    onConfigComplete: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val infiniteTransition = rememberInfiniteTransition(label = "dots")
    val dotCount by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dotCount"
    )
    val dots = ".".repeat((dotCount.toInt() + 1).coerceIn(1, 4))

    val bgColor = MaterialTheme.colorScheme.background
    val primaryColor = MaterialTheme.colorScheme.primary
    val textColor = MaterialTheme.colorScheme.onBackground
    val textSecondaryColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "frankenAI",
                color = primaryColor,
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(32.dp))
            Text(
                text = "配置检查中$dots",
                color = textColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(24.dp))
            missingItems.forEach { item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    Text(
                        text = "⚠️",
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = item,
                        color = AGIWarning,
                        fontSize = 14.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(32.dp))
            androidx.compose.material3.Button(
                onClick = {
                    try {
                        val intent = android.content.Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.fromParts("package", context.packageName, null)
                        )
                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        val intent = android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }
                },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = primaryColor
                ),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "前往设置",
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "完成配置后返回即可继续",
                color = textSecondaryColor,
                fontSize = 12.sp
            )
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(2000)
            val result = MainActivity.checkKeyConfig(context)
            if (!result.needsConfig) {
                onConfigComplete()
                break
            }
        }
    }
}