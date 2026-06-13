package ai.frankenai.nativeapp.ui.screen

import ai.frankenai.nativeapp.R
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgeDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.frankenai.nativeapp.llm.cloud.CloudModelFetcher
import ai.frankenai.nativeapp.llm.cloud.FetchedModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ai.frankenai.nativeapp.FrankenAIApplication
import ai.frankenai.nativeapp.agiDataStore
import ai.frankenai.nativeapp.agent.AgentOrchestrator
import ai.frankenai.nativeapp.agent.accessibility.FrankenAIAccessibilityService
import ai.frankenai.nativeapp.llm.local.GgufLlmEngine
import ai.frankenai.nativeapp.llm.local.LocalLlmEngine
import ai.frankenai.nativeapp.agent.permissions.RootCheckResult
import ai.frankenai.nativeapp.agent.permissions.RootManager
import ai.frankenai.nativeapp.overlay.FloatingBallService
import ai.frankenai.nativeapp.service.FrankenAIForegroundService
import ai.frankenai.nativeapp.ui.theme.AGIAccent
import ai.frankenai.nativeapp.ui.theme.AGIBackground
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISurface
import ai.frankenai.nativeapp.ui.theme.AGISurfaceVariant
import ai.frankenai.nativeapp.ui.theme.AGIText
import ai.frankenai.nativeapp.ui.theme.AGITextSecondary
import ai.frankenai.nativeapp.ui.theme.AGISuccess
import ai.frankenai.nativeapp.ui.theme.AGIWarning
import ai.frankenai.nativeapp.ui.theme.AGIError
import ai.frankenai.nativeapp.ui.theme.AppTheme
import ai.frankenai.nativeapp.ui.theme.themeKey
import ai.frankenai.nativeapp.util.RuntimeLogger
import androidx.compose.material3.MaterialTheme
import androidx.core.content.FileProvider
import java.io.File

class SettingsViewModel(private val appContext: android.app.Application) : ViewModel() {

    private val apiKeyKey = stringPreferencesKey("cloud_api_key")
    private val apiUrlKey = stringPreferencesKey("cloud_api_url")
    private val cloudModelKey = stringPreferencesKey("cloud_model")
    private val cloudEnabledKey = booleanPreferencesKey("cloud_enabled")
    private val preferLocalKey = booleanPreferencesKey("prefer_local")
    private val localModelEnabledKey = booleanPreferencesKey("local_model_enabled")
    private val floatingBallKey = booleanPreferencesKey("floating_ball_enabled")
    private val continuousListenKey = booleanPreferencesKey("continuous_listen_enabled")
    private val wakeWordKey = stringPreferencesKey("wake_word")
    private val localModelPathKey = stringPreferencesKey("local_model_path")
    private val useMirrorKey = booleanPreferencesKey("use_hf_mirror")
    private val appLanguageKey = stringPreferencesKey("app_language")
    private val adbPathKey = stringPreferencesKey("adb_binary_path")
    private val adbDeviceKey = stringPreferencesKey("adb_device_address")
    private val rootEnabledKey = booleanPreferencesKey("root_enabled")
    private val cloudProviderIdKey = stringPreferencesKey("cloud_provider_id")
    private val customCloudProviderNameKey = stringPreferencesKey("custom_cloud_provider_name")
    private val customCloudApiUrlKey = stringPreferencesKey("custom_cloud_api_url")
    private val customCloudModelKey = stringPreferencesKey("custom_cloud_model")
    private val modelSizesKey = stringPreferencesKey("model_expected_sizes")

    val apiKey: Flow<String> = appContext.agiDataStore.data.map { it[apiKeyKey] ?: "" }
    val apiUrl: Flow<String> = appContext.agiDataStore.data.map { it[apiUrlKey] ?: "https://generativelanguage.googleapis.com/v1beta" }
    val cloudModel: Flow<String> = appContext.agiDataStore.data.map { it[cloudModelKey] ?: "gemini-2.0-flash" }
    val cloudEnabled = appContext.agiDataStore.data.map { it[cloudEnabledKey] ?: false }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val localModelEnabled = appContext.agiDataStore.data.map { it[localModelEnabledKey] ?: true }.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val preferLocal = appContext.agiDataStore.data.map { it[preferLocalKey] ?: true }.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val floatingBallEnabled = appContext.agiDataStore.data.map { it[floatingBallKey] ?: true }.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val continuousListenEnabled = appContext.agiDataStore.data.map { it[continuousListenKey] ?: true }.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val wakeWord = appContext.agiDataStore.data.map { it[wakeWordKey] ?: "Hi,frankenAI" }.stateIn(viewModelScope, SharingStarted.Eagerly, "Hi,frankenAI")
    val rootEnabled = appContext.agiDataStore.data.map { it[rootEnabledKey] ?: false }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val cloudProviderId = appContext.agiDataStore.data.map { it[cloudProviderIdKey] ?: "" }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val customCloudProviderName = appContext.agiDataStore.data.map { it[customCloudProviderNameKey] ?: "" }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val customCloudApiUrl = appContext.agiDataStore.data.map { it[customCloudApiUrlKey] ?: "" }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val customCloudModel = appContext.agiDataStore.data.map { it[customCloudModelKey] ?: "" }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val localModelPath = appContext.agiDataStore.data.map { it[localModelPathKey] ?: "" }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val useMirror = appContext.agiDataStore.data.map { it[useMirrorKey] ?: true }.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val appLanguage = appContext.agiDataStore.data.map { it[appLanguageKey] ?: "" }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val adbPath = appContext.agiDataStore.data.map { it[adbPathKey] ?: "" }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val adbDevice = appContext.agiDataStore.data.map { it[adbDeviceKey] ?: "" }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val themePreference = appContext.agiDataStore.data.map { it[themeKey] ?: AppTheme.SYSTEM.label }.stateIn(viewModelScope, SharingStarted.Eagerly, AppTheme.SYSTEM.label)

    private val _downloadProgress = MutableStateFlow(-1f)
    val downloadProgress: StateFlow<Float> = _downloadProgress.asStateFlow()
    private val _downloadStatus = MutableStateFlow("")
    val downloadStatus: StateFlow<String> = _downloadStatus.asStateFlow()
    private val _downloadSpeed = MutableStateFlow("")
    val downloadSpeed: StateFlow<String> = _downloadSpeed.asStateFlow()
    private val _downloadedSize = MutableStateFlow("")
    val downloadedSize: StateFlow<String> = _downloadedSize.asStateFlow()
    private val _isDownloadPaused = MutableStateFlow(false)
    val isDownloadPaused: StateFlow<Boolean> = _isDownloadPaused.asStateFlow()
    private val _currentDownloadSource = MutableStateFlow(0)
    val currentDownloadSource: StateFlow<Int> = _currentDownloadSource.asStateFlow()
    private val _totalDownloadSources = MutableStateFlow(0)
    val totalDownloadSources: StateFlow<Int> = _totalDownloadSources.asStateFlow()
    private val _downloadSourceUrls = MutableStateFlow<List<String>>(emptyList())
    val downloadSourceUrls: StateFlow<List<String>> = _downloadSourceUrls.asStateFlow()
    private val _modelLoaded = MutableStateFlow(false)
    val modelLoaded: StateFlow<Boolean> = _modelLoaded.asStateFlow()
    private val _installedModels = MutableStateFlow<List<String>>(emptyList())
    val installedModels: StateFlow<List<String>> = _installedModels.asStateFlow()
    private val _incompleteModels = MutableStateFlow<Set<String>>(emptySet())
    val incompleteModels: StateFlow<Set<String>> = _incompleteModels.asStateFlow()
    private val _customModels = MutableStateFlow<List<ModelInfo>>(emptyList())
    val customModels: StateFlow<List<ModelInfo>> = _customModels.asStateFlow()

    private var downloadJob: kotlinx.coroutines.Job? = null
    private var lastSwitchTime: Long = 0
    private val MIN_SWITCH_INTERVAL_MS = 5000L // 5秒内不允许切换源
    private var currentDownloadModel: ModelInfo? = null
    private var downloadCancellation: kotlinx.coroutines.Job? = null

    init { scanInstalledModels() }

    fun scanInstalledModels() {
        viewModelScope.launch(Dispatchers.IO) {
            val dir = ai.frankenai.nativeapp.util.WorkspaceManager.getModelsDir() ?: java.io.File(appContext.filesDir, "models")
            val incomplete = mutableSetOf<String>()
            val savedSizes = appContext.agiDataStore.data.map { it[modelSizesKey] ?: "" }.first()
            val models = if (dir.exists()) {
                dir.listFiles()
                    ?.filter { it.isFile && (it.name.endsWith(".litertlm") || it.name.endsWith(".task") || it.name.endsWith(".gguf")) }
                    ?.filter { val isIncomplete = isIncompleteModel(it, savedSizes); if (isIncomplete) incomplete.add(it.name); true }
                    ?.map { it.name }?.sorted() ?: emptyList()
            } else emptyList()
            _installedModels.value = models
            _incompleteModels.value = incomplete
        }
    }

    private fun isIncompleteModel(file: java.io.File, savedSizes: String): Boolean {
        val actualSize = file.length()
        val savedSize = savedSizes.split("|").find { it.startsWith("${file.name}=") }
            ?.substringAfter("=")?.toLongOrNull()

        if (savedSize != null) {
            return actualSize < savedSize
        }

        val matchingModel = AVAILABLE_MODELS.find { it.fileName == file.name }
        if (matchingModel != null) {
            val expectedSizeStr = matchingModel.size.removePrefix("~").removeSuffix("GB")
            val expectedSizeGB = expectedSizeStr.toDoubleOrNull() ?: return false
            val expectedBytes = (expectedSizeGB * 1024.0 * 1024.0 * 1024.0).toLong()
            val threshold = if (matchingModel.isGguf) 0.85f else 0.95f
            return actualSize < (expectedBytes * threshold).toLong()
        }

        if (file.name.endsWith(".gguf")) {
            return try {
                val inputStream = java.io.FileInputStream(file)
                val header = ByteArray(4)
                val read = inputStream.read(header)
                inputStream.close()
                if (read < 4) return true
                val magic = String(header, 0, 4)
                magic != "GGUF"
            } catch (e: Exception) {
                true
            }
        }
        return false
    }

    private fun saveModelSize(fileName: String, sizeBytes: Long) {
        viewModelScope.launch {
            val current = appContext.agiDataStore.data.map { it[modelSizesKey] ?: "" }.first()
            val entries = current.split("|").filter { it.isNotEmpty() && !it.startsWith("$fileName=") }.toMutableList()
            entries.add("$fileName=$sizeBytes")
            appContext.agiDataStore.edit { it[modelSizesKey] = entries.joinToString("|") }
        }
    }

    private val _currentSwitchingModel = MutableStateFlow<String?>(null)
    val currentSwitchingModel: StateFlow<String?> = _currentSwitchingModel.asStateFlow()

    fun switchToModel(fileName: String) {
        val modelsDir = ai.frankenai.nativeapp.util.WorkspaceManager.getModelsDir() ?: java.io.File(appContext.filesDir, "models")
        val path = java.io.File(modelsDir, fileName).absolutePath
        _currentSwitchingModel.value = fileName
        viewModelScope.launch {
            try {
                appContext.agiDataStore.edit { it[localModelPathKey] = path }
                loadModel(path)
            } finally {
                _currentSwitchingModel.value = null
            }
        }
    }

    fun deleteModel(fileName: String) {
        viewModelScope.launch {
            val modelsDir = ai.frankenai.nativeapp.util.WorkspaceManager.getModelsDir() ?: java.io.File(appContext.filesDir, "models")
            val file = java.io.File(modelsDir, fileName)
            val currentPath = appContext.agiDataStore.data.map { it[localModelPathKey] ?: "" }.first()
            if (file.absolutePath == currentPath && _modelLoaded.value) { localEngine.unloadModel(); ggufEngine.unloadModel(); _modelLoaded.value = false }
            val deleted = withContext(Dispatchers.IO) { file.delete() }
            if (deleted) { if (file.absolutePath == currentPath) appContext.agiDataStore.edit { it[localModelPathKey] = "" }; scanInstalledModels() }
        }
    }

    fun exportModel(fileName: String, outputUri: Uri): Boolean {
        return try {
            val modelsDir = ai.frankenai.nativeapp.util.WorkspaceManager.getModelsDir() ?: java.io.File(appContext.filesDir, "models")
            val sourceFile = java.io.File(modelsDir, fileName)
            if (!sourceFile.exists()) return false
            val inputStream = java.io.FileInputStream(sourceFile)
            val outputStream = appContext.contentResolver.openOutputStream(outputUri)
            if (outputStream == null) { inputStream.close(); return false }
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                outputStream.write(buffer, 0, bytesRead)
            }
            inputStream.close()
            outputStream.close()
            true
        } catch (e: Exception) {
            RuntimeLogger.e("SettingsVM", "Export failed: ${e.message}")
            false
        }
    }

    fun importModel(uri: Uri, fileName: String): Boolean {
        return try {
            val modelsDir = ai.frankenai.nativeapp.util.WorkspaceManager.getModelsDir() ?: java.io.File(appContext.filesDir, "models")
            if (!modelsDir.exists()) modelsDir.mkdirs()
            val targetFile = java.io.File(modelsDir, fileName)
            if (targetFile.exists()) targetFile.delete()
            val inputStream = appContext.contentResolver.openInputStream(uri)
            if (inputStream == null) return false
            val outputStream = java.io.FileOutputStream(targetFile)
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                outputStream.write(buffer, 0, bytesRead)
            }
            inputStream.close()
            outputStream.close()
            scanInstalledModels()
            true
        } catch (e: Exception) {
            RuntimeLogger.e("SettingsVM", "Import failed: ${e.message}")
            false
        }
    }

    private val localEngine = LocalLlmEngine.getInstance(appContext)
    private val ggufEngine = GgufLlmEngine.getInstance(appContext)

    fun setApiKey(value: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[apiKeyKey] = value } } }
    fun setApiUrl(value: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[apiUrlKey] = value } } }
    fun setCloudModel(value: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[cloudModelKey] = value } } }
    fun setCloudEnabled(value: Boolean) { viewModelScope.launch { appContext.agiDataStore.edit { it[cloudEnabledKey] = value } }; ai.frankenai.nativeapp.agent.AgentOrchestratorManager.getInstance()?.setCloudEnabled(value) }
    fun setPreferLocal(value: Boolean) { viewModelScope.launch { appContext.agiDataStore.edit { it[preferLocalKey] = value } } }
    fun setContinuousListenEnabled(value: Boolean) {
        viewModelScope.launch {
            appContext.agiDataStore.edit {
                it[continuousListenKey] = value
                it[floatingBallKey] = value
            }
            val intent = Intent(appContext, ai.frankenai.nativeapp.voice.VoiceListeningService::class.java)
            if (value) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) appContext.startForegroundService(intent) else appContext.startService(intent)
                if (Settings.canDrawOverlays(appContext)) {
                    val fbIntent = Intent(appContext, FloatingBallService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) appContext.startForegroundService(fbIntent) else appContext.startService(fbIntent)
                }
            } else {
                appContext.stopService(intent)
                appContext.stopService(Intent(appContext, FloatingBallService::class.java))
            }
        }
    }
    fun setWakeWord(value: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[wakeWordKey] = value }; ai.frankenai.nativeapp.voice.VoiceListeningService.reloadWakeWord() } }
    fun setUseMirror(value: Boolean) { viewModelScope.launch { appContext.agiDataStore.edit { it[useMirrorKey] = value } } }
    fun setRootEnabled(value: Boolean) { viewModelScope.launch { appContext.agiDataStore.edit { it[rootEnabledKey] = value } } }
    fun setLocalModelEnabled(value: Boolean) { viewModelScope.launch { appContext.agiDataStore.edit { it[localModelEnabledKey] = value } }; ai.frankenai.nativeapp.agent.AgentOrchestratorManager.getInstance()?.setLocalModelEnabled(value) }
    fun setCloudProviderId(value: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[cloudProviderIdKey] = value } } }
    fun setCustomCloudProviderName(value: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[customCloudProviderNameKey] = value } } }
    fun setCustomCloudApiUrl(value: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[customCloudApiUrlKey] = value } } }
    fun setCustomCloudModel(value: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[customCloudModelKey] = value } } }
    fun setAppLanguage(code: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[appLanguageKey] = code } } }
    fun setAdbPath(path: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[adbPathKey] = path } } }
    fun setAdbDevice(device: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[adbDeviceKey] = device } } }
    fun setTheme(theme: String) { viewModelScope.launch { appContext.agiDataStore.edit { it[themeKey] = theme } } }

    fun addCustomModel(model: ModelInfo) {
        val current = _customModels.value.toMutableList()
        current.add(model)
        _customModels.value = current
    }

    fun downloadModel(model: ModelInfo, startSourceIndex: Int = 0, keepPartial: Boolean = true) {
        currentDownloadModel = model
        val dir = ai.frankenai.nativeapp.util.WorkspaceManager.getModelsDir() ?: java.io.File(appContext.filesDir, "models")
        val targetFile = java.io.File(dir, model.fileName)

        // 取消之前的下载任务并等待完成
        val oldJob = downloadJob
        if (oldJob != null && oldJob.isActive) {
            oldJob.cancel()
            // 等待旧任务完�?
            viewModelScope.launch {
                oldJob.join()
                // 旧任务完成后才开始新下载
                startDownloadInternal(model, startSourceIndex, keepPartial)
            }
            return
        }

        // 重置状�?
        _downloadProgress.value = 0f
        _isDownloadPaused.value = false

        startDownloadInternal(model, startSourceIndex, keepPartial)
    }

    private fun startDownloadInternal(model: ModelInfo, startSourceIndex: Int, keepPartial: Boolean) {
        val dir = ai.frankenai.nativeapp.util.WorkspaceManager.getModelsDir() ?: java.io.File(appContext.filesDir, "models")
        val targetFile = java.io.File(dir, model.fileName)

        downloadJob = viewModelScope.launch {
            val job = coroutineContext[kotlinx.coroutines.Job]
            RuntimeLogger.i("SettingsVM", "Starting download: ${model.fileName} (${model.size})")
            _downloadStatus.value = if (model.nameResId != 0) {
                appContext.getString(R.string.downloading_model, appContext.getString(model.nameResId))
            } else {
                appContext.getString(R.string.downloading_model, model.fileName)
            }
            val useHfMirror = appContext.agiDataStore.data.map { it[useMirrorKey] ?: true }.first()
            RuntimeLogger.i("SettingsVM", "Using HF mirror: $useHfMirror")
            try {
                withContext(Dispatchers.IO) {
                    val dir = ai.frankenai.nativeapp.util.WorkspaceManager.getModelsDir() ?: java.io.File(appContext.filesDir, "models")
                    if (!dir.exists()) {
                        dir.mkdirs()
                        RuntimeLogger.i("SettingsVM", "Created models directory: ${dir.absolutePath}")
                    }
                    val targetFile = java.io.File(dir, model.fileName)
                    RuntimeLogger.i("SettingsVM", "Target file: ${targetFile.absolutePath}")

                    // 优化：中国大陆环境下优先使用 hf-mirror.com 镜像�?
                    val urlList = mutableListOf<String>()
                    if (useHfMirror) {
                        // 优先镜像源，备用官方�?
                        urlList.add(model.mirrorUrl)
                        urlList.add(model.url)
                    } else {
                        // 优先官方源，备用镜像�?
                        urlList.add(model.url)
                        urlList.add(model.mirrorUrl)
                    }
                    model.fallbackUrls.forEach { url -> if (url !in urlList) urlList.add(url) }
                    val uniqueUrls = urlList.distinct()
                    val totalSources = uniqueUrls.size
                    _totalDownloadSources.value = totalSources
                    _downloadSourceUrls.value = uniqueUrls
                    RuntimeLogger.i("SettingsVM", "Total download sources: $totalSources")
                    uniqueUrls.forEachIndexed { i, url -> RuntimeLogger.d("SettingsVM", "  Source ${i+1}: $url") }

                    var downloadSucceeded = false
                    var lastError = ""
                    var actualStartIndex = startSourceIndex
                    val existingSize = if (targetFile.exists()) targetFile.length() else 0L
                    if (existingSize > 0 && !keepPartial) {
                        targetFile.delete()
                        RuntimeLogger.i("SettingsVM", "Deleted partial file for fresh download")
                    }
                    if (existingSize > 0 && keepPartial) {
                        RuntimeLogger.i("SettingsVM", "Resuming download from existing file (${existingSize / 1024 / 1024}MB)")
                    }
                    for ((index, downloadUrl) in uniqueUrls.withIndex()) {
                        if (index < actualStartIndex) continue
                        if (job?.isActive != true) {
                            RuntimeLogger.i("SettingsVM", "Download cancelled by user")
                            return@withContext
                        }
                        val sourceNum = index + 1
                        _currentDownloadSource.value = index
                        RuntimeLogger.i("SettingsVM", "Trying source $sourceNum/$totalSources: $downloadUrl")
                        val modelName = if (model.nameResId != 0) appContext.getString(model.nameResId) else model.fileName
                        _downloadStatus.value = appContext.getString(R.string.downloading_model, modelName) + "\n" + appContext.getString(R.string.download_source_trying, sourceNum, totalSources)
                        
                        var currentExistingSize = if (targetFile.exists()) targetFile.length() else 0L
                        
                        if (currentExistingSize > 0 && index > 0) {
                            RuntimeLogger.i("SettingsVM", "Keeping partial file for resume (${currentExistingSize / 1024 / 1024}MB)")
                        }
                        
                        if (currentExistingSize > 0) {
                            RuntimeLogger.i("SettingsVM", "Resuming download, existing size: ${currentExistingSize / 1024 / 1024}MB")
                            _downloadStatus.value = appContext.getString(R.string.resuming_download, currentExistingSize / 1024 / 1024) + "\n" + appContext.getString(R.string.download_source_trying, sourceNum, totalSources)
                        }
                        try {
                            val client = okhttp3.OkHttpClient.Builder()
                                .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                                .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                                .build()
                            val requestBuilder = okhttp3.Request.Builder().url(downloadUrl)
                            if (currentExistingSize > 0) requestBuilder.header("Range", "bytes=$currentExistingSize-")
                            RuntimeLogger.d("SettingsVM", "Sending request...")
                            val response = client.newCall(requestBuilder.build()).execute()
                            RuntimeLogger.i("SettingsVM", "Response code: ${response.code}, content-length: ${response.body?.contentLength() ?: -1}")

                            val acceptRanges = response.header("Accept-Ranges")
                            val supportsResume = acceptRanges == "bytes" || response.code == 206

                            if (currentExistingSize > 0 && !supportsResume && response.code == 200) {
                                RuntimeLogger.w("SettingsVM", "Server does not support resume, restarting from beginning")
                                targetFile.delete()
                                currentExistingSize = 0L
                            }

                            if (!response.isSuccessful && response.code != 206) {
                                lastError = "HTTP ${response.code}"
                                RuntimeLogger.w("SettingsVM", "Source $sourceNum failed: $lastError")
                                response.close()
                                continue
                            }
                            val body = response.body ?: run {
                                lastError = "Empty body"
                                RuntimeLogger.w("SettingsVM", "Source $sourceNum failed: $lastError")
                                continue
                            }
                            val contentLength = body.contentLength()
                            val totalSize = if (response.code == 206) contentLength + currentExistingSize else contentLength
                            RuntimeLogger.i("SettingsVM", "Total size: ${totalSize / 1024 / 1024}MB, Resume supported: $supportsResume")
                            val outputStream = java.io.FileOutputStream(targetFile, currentExistingSize > 0 && supportsResume)
                            val source = body.source()
                            var lastProgress = -1f
                            var downloadedBytes = currentExistingSize
                            var lastSpeedCheckTime = System.currentTimeMillis()
                            var lastSpeedCheckBytes = downloadedBytes
                            while (!source.exhausted()) {
                                // 检查协程是否被取消
                                if (job?.isActive != true) {
                                    RuntimeLogger.i("SettingsVM", "Download cancelled during transfer")
                                    outputStream.close(); source.close(); response.close()
                                    return@withContext
                                }
                                // 暂停检�?- 使用 delay 而非 Thread.sleep
                                while (_isDownloadPaused.value && job?.isActive == true) {
                                    kotlinx.coroutines.delay(100)
                                }
                                if (job?.isActive != true) {
                                    outputStream.close(); source.close(); response.close()
                                    return@withContext
                                }
                                val segment = source.readByteArray(8192)
                                outputStream.write(segment)
                                outputStream.flush()
                                downloadedBytes += segment.size
                                if (totalSize > 0) {
                                    val progress = (downloadedBytes.toFloat() / totalSize).coerceIn(0f, 1f)
                                    if (progress - lastProgress > 0.01f) { _downloadProgress.value = progress; lastProgress = progress }
                                }
                                val now = System.currentTimeMillis()
                                if (now - lastSpeedCheckTime > 1000) {
                                    val elapsedSec = (now - lastSpeedCheckTime) / 1000.0
                                    val bytesDelta = downloadedBytes - lastSpeedCheckBytes
                                    val speedBps = bytesDelta / elapsedSec
                                    val speedStr = when {
                                        speedBps > 1024 * 1024 -> String.format("%.1f MB/s", speedBps / (1024 * 1024))
                                        speedBps > 1024 -> String.format("%.1f KB/s", speedBps / 1024)
                                        else -> String.format("%d B/s", speedBps.toLong())
                                    }
                                    val sizeStr = when {
                                        downloadedBytes > 1024 * 1024 * 1024 -> String.format("%.1f GB", downloadedBytes / (1024.0 * 1024 * 1024))
                                        downloadedBytes > 1024 * 1024 -> String.format("%.1f MB", downloadedBytes / (1024.0 * 1024))
                                        else -> String.format("%.1f KB", downloadedBytes / 1024.0)
                                    }
                                    _downloadSpeed.value = speedStr
                                    _downloadedSize.value = sizeStr
                                    lastSpeedCheckTime = now
                                    lastSpeedCheckBytes = downloadedBytes
                                }
                            }
                            outputStream.close(); source.close(); response.close()
                            val finalSize = targetFile.length()
                            RuntimeLogger.i("SettingsVM", "Download complete: ${finalSize / 1024 / 1024}MB")
                            downloadSucceeded = true; break
                        } catch (e: Exception) {
                            lastError = e.message ?: "Unknown error"
                            RuntimeLogger.e("SettingsVM", "Source $sourceNum failed: $lastError", e)
                            continue
                        }
                    }
                    if (!downloadSucceeded) {
                        RuntimeLogger.e("SettingsVM", "All sources failed. Last error: $lastError")
                        withContext(Dispatchers.Main) { _downloadProgress.value = -2f; _downloadStatus.value = appContext.getString(R.string.download_failed_all_sources, lastError) }
                        return@withContext
                    }
                    withContext(Dispatchers.Main) {
                        _downloadProgress.value = 1f
                        _downloadStatus.value = appContext.getString(R.string.download_complete)
                        saveModelSize(model.fileName, targetFile.length())
                        scanInstalledModels()
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    RuntimeLogger.i("SettingsVM", "Download cancelled")
                } else {
                    RuntimeLogger.e("SettingsVM", "Download failed with exception: ${e.message}", e)
                    _downloadProgress.value = -2f; _downloadStatus.value = appContext.getString(R.string.download_failed, e.message)
                }
            } finally {
                downloadJob = null
            }
        }
    }

    fun pauseDownload() {
        _isDownloadPaused.value = true
        _downloadStatus.value = appContext.getString(R.string.download_paused)
    }

    fun resumeDownload() {
        _isDownloadPaused.value = false
        _downloadStatus.value = appContext.getString(R.string.download_resumed)
    }

    fun switchDownloadSource() {
        val now = System.currentTimeMillis()
        if (now - lastSwitchTime < MIN_SWITCH_INTERVAL_MS) {
            val remainingSec = (MIN_SWITCH_INTERVAL_MS - (now - lastSwitchTime)) / 1000
            RuntimeLogger.w("SettingsVM", "Source switch ignored, please wait ${remainingSec}s")
            _downloadStatus.value = "Please wait ${remainingSec}s before switching source"
            return
        }
        if (_totalDownloadSources.value <= 1) return
        val nextIndex = (_currentDownloadSource.value + 1) % _totalDownloadSources.value
        lastSwitchTime = System.currentTimeMillis()
        RuntimeLogger.i("SettingsVM", "Switching to download source ${nextIndex + 1}")
        _downloadStatus.value = appContext.getString(R.string.download_switching_source, nextIndex + 1)
        _isDownloadPaused.value = false
        
        val savedModel = currentDownloadModel ?: return
        
        downloadModel(savedModel, startSourceIndex = nextIndex, keepPartial = true)
    }

    fun loadModel(path: String) {
        viewModelScope.launch {
            _modelLoaded.value = false
            try {
                withContext(Dispatchers.IO) { if (path.endsWith(".gguf")) ggufEngine.loadModel(path) else localEngine.loadModel(path) }
                _modelLoaded.value = true
                appContext.agiDataStore.edit { it[localModelPathKey] = path }
            } catch (e: Exception) { _modelLoaded.value = false; RuntimeLogger.e("SettingsVM", "Model load failed: ${e.message}") }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        _downloadProgress.value = -1f
        _downloadStatus.value = ""
        _downloadSpeed.value = ""
        _downloadedSize.value = ""
        _isDownloadPaused.value = false
        _currentDownloadSource.value = 0
        _totalDownloadSources.value = 0
        _downloadSourceUrls.value = emptyList()
        downloadJob = null
    }
}

class SettingsViewModelFactory(private val app: android.app.Application) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return SettingsViewModel(app) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateToModel: () -> Unit,
    onNavigateToCloudConfig: () -> Unit,
    onNavigateToPermissions: () -> Unit,
    onNavigateToGeneral: () -> Unit,
    onNavigateToTheme: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToVoice: () -> Unit,
    onNavigateToPermissionGuide: () -> Unit,
    onNavigateToChannelGateway: () -> Unit,
    onNavigateToTokenStats: () -> Unit,
    onNavigateToWakeWord: () -> Unit = {},
    onNavigateToMcpServer: () -> Unit = {},
    onNavigateToConfigManager: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory(context.applicationContext as android.app.Application))
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    val cloudEnabled by viewModel.cloudEnabled.collectAsState()
    val localModelEnabled by viewModel.localModelEnabled.collectAsState()
    val preferLocal by viewModel.preferLocal.collectAsState()
    val floatingBallEnabled by viewModel.floatingBallEnabled.collectAsState()
    val continuousListenEnabled by viewModel.continuousListenEnabled.collectAsState()
    val wakeWord by viewModel.wakeWord.collectAsState()
    val rootEnabled by viewModel.rootEnabled.collectAsState()
    val useMirror by viewModel.useMirror.collectAsState()
    val modelLoaded by viewModel.modelLoaded.collectAsState()
    val localModelPath by viewModel.localModelPath.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val downloadStatus by viewModel.downloadStatus.collectAsState()
    val downloadSpeed by viewModel.downloadSpeed.collectAsState()
    val downloadedSize by viewModel.downloadedSize.collectAsState()
    val installedModels by viewModel.installedModels.collectAsState()
    val incompleteModels by viewModel.incompleteModels.collectAsState()
    val currentSwitchingModel by viewModel.currentSwitchingModel.collectAsState()
    val cloudProviderId by viewModel.cloudProviderId.collectAsState()
    val customCloudProviderName by viewModel.customCloudProviderName.collectAsState()
    val customCloudApiUrl by viewModel.customCloudApiUrl.collectAsState()
    val customCloudModel by viewModel.customCloudModel.collectAsState()
    val themePreference by viewModel.themePreference.collectAsState()
    val appLanguage by viewModel.appLanguage.collectAsState()

    val isAccessibilityEnabled = FrankenAIAccessibilityService.instance != null
    val hasOverlayPermission = Settings.canDrawOverlays(context)
    val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
    val isIgnoringBattery = pm.isIgnoringBatteryOptimizations(context.packageName)
    val rootStatus by remember { mutableStateOf(RootManager.requestRootAccess()) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState).padding(16.dp)) {
        Text(text = stringResource(R.string.settings), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = AGIPrimary, modifier = Modifier.padding(bottom = 16.dp))
        SectionHeader(stringResource(R.string.model_config))
        Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onNavigateToModel), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Memory, contentDescription = null, tint = if (modelLoaded || cloudEnabled) AGIAccent else AGIWarning, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.model_config), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIText)
                    Text(text = if (modelLoaded) stringResource(R.string.model_loaded) else if (cloudEnabled) stringResource(R.string.cloud_enabled) else stringResource(R.string.no_model_configured), fontSize = 12.sp, color = AGITextSecondary)
                }
                Icon(Icons.Filled.ArrowForward, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.permissions))
        SettingsNavCard(Icons.Filled.Security, stringResource(R.string.permission_management), stringResource(R.string.permission_management_desc), onNavigateToPermissions)
        Spacer(modifier = Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.general))
        SettingsNavCard(Icons.Filled.Settings, stringResource(R.string.general_settings), stringResource(R.string.general_settings_desc), onNavigateToGeneral)
        SettingsNavCard(Icons.Filled.Palette, stringResource(R.string.theme_settings), stringResource(R.string.theme_settings_desc), onNavigateToTheme)
        SettingsNavCard(Icons.Filled.Mic, stringResource(R.string.voice_settings), stringResource(R.string.voice_settings_desc), onNavigateToVoice)
        Spacer(modifier = Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.channel_gateway_title))
        SettingsNavCard(Icons.Filled.Message, stringResource(R.string.channel_gateway_title), stringResource(R.string.channel_gateway_desc), onNavigateToChannelGateway)
        SettingsNavCard(Icons.Filled.Info, stringResource(R.string.token_stats), stringResource(R.string.token_stats_desc), onNavigateToTokenStats)
        Spacer(modifier = Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.quick_toggles))
        ToggleRow(label = stringResource(R.string.continuous_listen), description = stringResource(R.string.continuous_listen_desc), checked = continuousListenEnabled, onCheckedChange = { viewModel.setContinuousListenEnabled(it) })
        if (continuousListenEnabled) {
            SettingsNavCard(Icons.Filled.RecordVoiceOver, stringResource(R.string.wake_word_settings), stringResource(R.string.wake_word_current, wakeWord.ifBlank { stringResource(R.string.wake_word_not_set) }), onNavigateToWakeWord)
        }
        ToggleRow(label = stringResource(R.string.root_mode), description = when (rootStatus) { is RootCheckResult.Granted -> stringResource(R.string.root_available); else -> stringResource(R.string.root_unavailable) }, checked = rootEnabled, onCheckedChange = { viewModel.setRootEnabled(it) })
        Spacer(modifier = Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.mcp_server_title))
        SettingsNavCard(Icons.Filled.Dns, stringResource(R.string.mcp_server_title), stringResource(R.string.mcp_server_manage_desc), onNavigateToMcpServer)
        SettingsNavCard(Icons.Filled.Settings, stringResource(R.string.config_manager_title), stringResource(R.string.config_manager_desc), onNavigateToConfigManager)
        Spacer(modifier = Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.workspace))
        SettingsNavCard(Icons.Filled.FolderOpen, stringResource(R.string.workspace), stringResource(R.string.workspace_desc)) {
            val wsPath = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()?.absolutePath ?: ""
            if (wsPath.isNotEmpty()) {
                try {
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                        val uri = android.net.Uri.parse(wsPath)
                        setDataAndType(uri, "resource/folder")
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val chooser = android.content.Intent.createChooser(intent, context.getString(R.string.workspace_open))
                    chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(chooser)
                } catch (e: Exception) {
                    android.util.Log.w("SettingsScreen", "Cannot open workspace: ${e.message}")
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Workspace Path", wsPath))
                    android.widget.Toast.makeText(context, context.getString(R.string.path_copied, wsPath), android.widget.Toast.LENGTH_LONG).show()
                }
            } else {
                android.widget.Toast.makeText(context, context.getString(R.string.workspace_not_initialized), android.widget.Toast.LENGTH_LONG).show()
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        SectionHeader(stringResource(R.string.about))
        SettingsNavCard(Icons.Filled.Info, stringResource(R.string.about_app), stringResource(R.string.about_app_desc), onNavigateToAbout)
    }
}

@Composable
private fun SettingsNavCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) { Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIText); Text(subtitle, fontSize = 12.sp, color = AGITextSecondary) }
            Icon(Icons.Filled.ArrowForward, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String, modifier: Modifier = Modifier) { Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGITextSecondary, modifier = modifier.padding(bottom = 8.dp, top = 4.dp)) }

@Composable
private fun PermissionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, isOk: Boolean, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = if (isOk) AGISuccess else AGIWarning, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text(label, color = AGIText, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(if (isOk) stringResource(R.string.on) else stringResource(R.string.off), color = if (isOk) AGISuccess else AGIWarning, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ToggleRow(label: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) { Text(label, color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Medium); Text(description, color = AGITextSecondary, fontSize = 12.sp) }
            Switch(checked = checked, onCheckedChange = onCheckedChange, colors = SwitchDefaults.colors(checkedTrackColor = AGIPrimary, checkedThumbColor = Color.White))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsModelScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory(context.applicationContext as android.app.Application))
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val cloudEnabled by viewModel.cloudEnabled.collectAsState()
    val localModelEnabled by viewModel.localModelEnabled.collectAsState()
    val preferLocal by viewModel.preferLocal.collectAsState()
    val useMirror by viewModel.useMirror.collectAsState()
    val modelLoaded by viewModel.modelLoaded.collectAsState()
    val localModelPath by viewModel.localModelPath.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val downloadStatus by viewModel.downloadStatus.collectAsState()
    val downloadSpeed by viewModel.downloadSpeed.collectAsState()
    val downloadedSize by viewModel.downloadedSize.collectAsState()
    val installedModels by viewModel.installedModels.collectAsState()
    val incompleteModels by viewModel.incompleteModels.collectAsState()
    val currentSwitchingModel by viewModel.currentSwitchingModel.collectAsState()
    val cloudProviderId by viewModel.cloudProviderId.collectAsState()
    val customCloudProviderName by viewModel.customCloudProviderName.collectAsState()
    val customCloudApiUrl by viewModel.customCloudApiUrl.collectAsState()
    val customCloudModel by viewModel.customCloudModel.collectAsState()
    var showCloudConfig by remember { mutableStateOf(false) }
    var showCloudModelConfigs by remember { mutableStateOf(false) }
    var refreshCloudConfigs by remember { mutableStateOf(0) }
    var editingHomeConfig by remember { mutableStateOf<CloudConfigEntry?>(null) }
    var showHomeEditDialog by remember { mutableStateOf(false) }
    var showCompatibilityWarning by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingDownloadModel by remember { mutableStateOf<ModelInfo?>(null) }
    var showCustomModelDialog by remember { mutableStateOf(false) }
    var customModelName by remember { mutableStateOf("") }
    var customModelUrl by remember { mutableStateOf("") }
    var customModelMirrorUrl by remember { mutableStateOf("") }
    var customModelFileName by remember { mutableStateOf("") }
    var customModelSize by remember { mutableStateOf("") }
    var customModelRamMB by remember { mutableStateOf("2048") }
    val customModels by viewModel.customModels.collectAsState()
    var showMemoryWarning by remember { mutableStateOf<Triple<String, Long, Long>?>(null) }
    var pendingModelSwitch by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(stringResource(R.string.local_models_tab), stringResource(R.string.cloud_models_tab))

    LaunchedEffect(Unit) {
        viewModel.scanInstalledModels()
    }

    DisposableEffect(Unit) {
        onDispose {
            if (viewModel.downloadProgress.value >= 0f && viewModel.downloadProgress.value < 1f) {
                viewModel.pauseDownload()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val fileName = uri.lastPathSegment?.substringAfterLast("/") ?: "imported_model.gguf"
                val success = viewModel.importModel(uri, fileName)
                if (success) {
                    Toast.makeText(context, context.getString(R.string.model_import_success), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, context.getString(R.string.model_import_failed), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.model_config), color = AGIText) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText) } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent))
        TabRow(selectedTabIndex = selectedTab, containerColor = Color.Transparent, contentColor = AGIPrimary) {
            tabs.forEachIndexed { index, title ->
                Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(title, color = if (selectedTab == index) AGIPrimary else AGITextSecondary, fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal) })
            }
        }
        Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState).padding(16.dp)) {
            if (selectedTab == 0) {
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.local_model), color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(if (localModelEnabled) stringResource(R.string.local_model_desc) else stringResource(R.string.local_model_disabled_hint_text), color = AGITextSecondary, fontSize = 12.sp)
                        }
                        Switch(checked = localModelEnabled, onCheckedChange = { viewModel.setLocalModelEnabled(it) }, colors = SwitchDefaults.colors(checkedTrackColor = AGIPrimary, checkedThumbColor = Color.White))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    SectionHeader(stringResource(R.string.model_management), modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.scanInstalledModels() }) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = stringResource(R.string.scan_local_models), tint = AGIPrimary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.scan_local_models), color = AGIPrimary, fontSize = 12.sp)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { importLauncher.launch("*/*") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.model_import), color = AGIPrimary, fontSize = 12.sp)
                    }
                }
                if (installedModels.isEmpty()) {
                    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.no_local_models), color = AGITextSecondary, fontSize = 14.sp)
                            Text(stringResource(R.string.no_local_models_desc), color = AGITextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                } else {
                    installedModels.forEach { modelName ->
                        val isIncomplete = incompleteModels.contains(modelName)
                        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (isIncomplete) Icons.Filled.Error else Icons.Filled.CheckCircle, contentDescription = null, tint = if (isIncomplete) AGIWarning else AGISuccess, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(modelName, color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    if (isIncomplete) Text(stringResource(R.string.incomplete_download), color = AGIWarning, fontSize = 12.sp)
                                }
                                if (isIncomplete) {
                                    TextButton(onClick = { viewModel.deleteModel(modelName) }) {
                                        Text(stringResource(R.string.delete), color = AGIWarning, fontSize = 12.sp)
                                    }
                                } else {
                                    val isActive = localModelPath.endsWith(modelName)
                                    val isSwitching = currentSwitchingModel == modelName
                                    when {
                                        isActive -> Text(stringResource(R.string.active), color = AGIAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        isSwitching -> CircularProgressIndicator(modifier = Modifier.size(20.dp), color = AGIAccent, strokeWidth = 2.dp)
                                        else -> TextButton(onClick = {
                                            val file = java.io.File(context.filesDir, "models/$modelName")
                                            val fileSizeMB = file.length() / 1024 / 1024
                                            val runtime = Runtime.getRuntime()
                                            val availMB = (runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())) / 1024 / 1024
                                            if (fileSizeMB > 200 && availMB > 0 && availMB < fileSizeMB * 0.5) {
                                                pendingModelSwitch = modelName
                                                showMemoryWarning = Triple(modelName, fileSizeMB, availMB)
                                            } else {
                                                viewModel.switchToModel(modelName)
                                            }
                                        }) { Text(stringResource(R.string.switch_to), color = AGIPrimary, fontSize = 12.sp) }
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            try {
                                                val exportDir = File(context.cacheDir, "model_exports")
                                                exportDir.mkdirs()
                                                val exportFile = File(exportDir, modelName)
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    exportFile
                                                )
                                                val success = viewModel.exportModel(modelName, uri)
                                                if (success) {
                                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                        setType("*/*")
                                                        putExtra(Intent.EXTRA_STREAM, uri)
                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    }
                                                    context.startActivity(
                                                        Intent.createChooser(shareIntent, context.getString(R.string.model_export))
                                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    )
                                                } else {
                                                    Toast.makeText(context, context.getString(R.string.model_export_failed), Toast.LENGTH_SHORT).show()
                                                }
                                            } catch (e: Exception) {
                                                Toast.makeText(context, context.getString(R.string.model_export_failed), Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }) { Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.model_export), tint = AGIPrimary, modifier = Modifier.size(20.dp)) }
                                    IconButton(onClick = { viewModel.deleteModel(modelName) }) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete), tint = AGIWarning, modifier = Modifier.size(20.dp)) }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                SectionHeader(stringResource(R.string.download_new_model))
                AVAILABLE_MODELS.forEach { model ->
                    if (model.isComingSoon) return@forEach
                    val isDownloading = downloadProgress >= 0f && downloadStatus.contains(context.getString(model.nameResId))
                    val isInstalled = installedModels.contains(model.fileName)
                    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) { Text(stringResource(model.nameResId), color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Medium); Text("${model.size} - ${stringResource(model.descriptionResId)}", color = AGITextSecondary, fontSize = 12.sp) }
                                if (isInstalled) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AGISuccess, modifier = Modifier.size(20.dp))
                                else if (isDownloading) CircularProgressIndicator(modifier = Modifier.size(24.dp), color = AGIPrimary, strokeWidth = 2.dp)
                                else IconButton(onClick = {
                                    if (model.minRamMB > 0) {
                                        val result = ai.frankenai.nativeapp.util.DeviceCompatibilityChecker.checkCompatibility(context, model.minRamMB)
                                        if (result.hasWarnings) {
                                            showCompatibilityWarning = result.warnings
                                            pendingDownloadModel = model
                                        } else {
                                            viewModel.downloadModel(model)
                                        }
                                    } else {
                                        viewModel.downloadModel(model)
                                    }
                                }) { Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.download), tint = AGIPrimary) }
                            }
                            if (isDownloading) {
                                Spacer(modifier = Modifier.height(8.dp))
                                LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth(), color = AGIPrimary, trackColor = AGISurfaceVariant)
                                Spacer(modifier = Modifier.height(4.dp))
                                val progressText = if (downloadProgress > 0f && downloadProgress < 1f) {
                                    "${(downloadProgress * 100).toInt()}%"
                                } else if (downloadProgress >= 1f) {
                                    "100%"
                                } else {
                                    ""
                                }
                                val infoParts = mutableListOf<String>()
                                if (downloadedSize.isNotEmpty()) infoParts.add(downloadedSize)
                                if (downloadSpeed.isNotEmpty()) infoParts.add(downloadSpeed)
                                if (progressText.isNotEmpty()) infoParts.add(progressText)
                                val infoLine = if (infoParts.isNotEmpty()) " [${infoParts.joinToString(" | ")}]" else ""
                                Text("${downloadStatus}${infoLine}".trim(), color = AGITextSecondary, fontSize = 11.sp)
                                if (downloadProgress < 1f) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = {
                                            if (viewModel.isDownloadPaused.value) viewModel.resumeDownload() else viewModel.pauseDownload()
                                        }) {
                                            Text(if (viewModel.isDownloadPaused.value) stringResource(R.string.resume) else stringResource(R.string.pause), color = AGIPrimary, fontSize = 12.sp)
                                        }
                                        if (viewModel.totalDownloadSources.value > 1) {
                                            TextButton(onClick = { viewModel.switchDownloadSource() }) {
                                                Text(stringResource(R.string.switch_source), color = AGIAccent, fontSize = 12.sp)
                                            }
                                        }
                                        TextButton(onClick = { viewModel.cancelDownload() }) {
                                            Text(stringResource(R.string.cancel), color = AGIWarning, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
                customModels.forEach { model ->
                    val isDownloading = downloadProgress >= 0f && (downloadStatus.contains(model.fileName) || (model.nameResId != 0 && downloadStatus.contains(context.getString(model.nameResId))))
                    val isInstalled = installedModels.contains(model.fileName)
                    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) { Text(model.fileName, color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Medium); Text("${model.size} - ${model.url.take(60)}...", color = AGITextSecondary, fontSize = 12.sp) }
                                if (isInstalled) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AGISuccess, modifier = Modifier.size(20.dp))
                                else if (isDownloading) CircularProgressIndicator(modifier = Modifier.size(24.dp), color = AGIPrimary, strokeWidth = 2.dp)
                                else IconButton(onClick = {
                                    if (model.minRamMB > 0) {
                                        val result = ai.frankenai.nativeapp.util.DeviceCompatibilityChecker.checkCompatibility(context, model.minRamMB)
                                        if (result.hasWarnings) {
                                            showCompatibilityWarning = result.warnings
                                            pendingDownloadModel = model
                                        } else {
                                            viewModel.downloadModel(model)
                                        }
                                    } else {
                                        viewModel.downloadModel(model)
                                    }
                                }) { Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.download), tint = AGIPrimary) }
                            }
                            if (isDownloading) {
                                Spacer(modifier = Modifier.height(8.dp))
                                LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth(), color = AGIPrimary, trackColor = AGISurfaceVariant)
                                Spacer(modifier = Modifier.height(4.dp))
                                val progressText = if (downloadProgress > 0f && downloadProgress < 1f) {
                                    "${(downloadProgress * 100).toInt()}%"
                                } else if (downloadProgress >= 1f) {
                                    "100%"
                                } else {
                                    ""
                                }
                                val infoParts = mutableListOf<String>()
                                if (downloadedSize.isNotEmpty()) infoParts.add(downloadedSize)
                                if (downloadSpeed.isNotEmpty()) infoParts.add(downloadSpeed)
                                if (progressText.isNotEmpty()) infoParts.add(progressText)
                                val infoLine = if (infoParts.isNotEmpty()) " [${infoParts.joinToString(" | ")}]" else ""
                                Text("${downloadStatus}${infoLine}".trim(), color = AGITextSecondary, fontSize = 11.sp)
                                if (downloadProgress < 1f) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = {
                                            if (viewModel.isDownloadPaused.value) viewModel.resumeDownload() else viewModel.pauseDownload()
                                        }) {
                                            Text(if (viewModel.isDownloadPaused.value) stringResource(R.string.resume) else stringResource(R.string.pause), color = AGIPrimary, fontSize = 12.sp)
                                        }
                                        if (viewModel.totalDownloadSources.value > 1) {
                                            TextButton(onClick = { viewModel.switchDownloadSource() }) {
                                                Text(stringResource(R.string.switch_source), color = AGIAccent, fontSize = 12.sp)
                                            }
                                        }
                                        TextButton(onClick = { viewModel.cancelDownload() }) {
                                            Text(stringResource(R.string.cancel), color = AGIWarning, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showCustomModelDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AGIPrimary.copy(alpha = 0.3f))
                ) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.add_custom_model), color = AGIPrimary, fontSize = 14.sp)
                }
            } else {
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.cloud_model), color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(if (cloudEnabled) stringResource(R.string.cloud_model_desc) else stringResource(R.string.cloud_model_disabled_hint_text), color = AGITextSecondary, fontSize = 12.sp)
                        }
                        Switch(checked = cloudEnabled, onCheckedChange = { viewModel.setCloudEnabled(it) }, colors = SwitchDefaults.colors(checkedTrackColor = AGIPrimary, checkedThumbColor = Color.White))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                if (cloudEnabled) {
                    SectionHeader(stringResource(R.string.cloud_api_config))
                    val currentCloudConfigs = remember(refreshCloudConfigs) { ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.getAllCloudConfigs() }
                    if (currentCloudConfigs.isNotEmpty()) {
                        currentCloudConfigs.forEach { cfg ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (cfg.isActive) AGIPrimary.copy(alpha = 0.12f) else AGISurface
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            if (cfg.isActive) Icons.Filled.CheckCircle else Icons.Filled.Cloud,
                                            contentDescription = null,
                                            tint = if (cfg.isActive) AGISuccess else AGIAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(cfg.name.ifEmpty { cfg.provider.ifEmpty { cfg.id } }, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIText)
                                                if (cfg.isActive) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Badge(containerColor = AGISuccess, content = { Text(stringResource(R.string.in_use), fontSize = 9.sp, color = AGIBackground) })
                                                }
                                            }
                                            if (cfg.provider.isNotEmpty()) {
                                                Text(cfg.provider, fontSize = 11.sp, color = AGITextSecondary)
                                            }
                                            if (cfg.model.isNotEmpty()) {
                                                Text(cfg.model, fontSize = 11.sp, color = AGITextSecondary)
                                            }
                                            if (cfg.apiKey.isNotEmpty()) {
                                                val maskedKey = if (cfg.apiKey.length > 8) "${cfg.apiKey.take(4)}***${cfg.apiKey.takeLast(4)}" else "***"
                                                Text("Key: $maskedKey", fontSize = 10.sp, color = AGITextSecondary)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (!cfg.isActive) {
                                            OutlinedButton(
                                                onClick = {
                                                    ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.switchToConfig(cfg.id)
                                                    val orchestrator = ai.frankenai.nativeapp.agent.AgentOrchestratorManager.getInstance()
                                                    orchestrator?.syncCloudConfig(cfg.id)
                                                    refreshCloudConfigs++
                                                },
                                                modifier = Modifier.weight(1f),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIPrimary)
                                            ) { Text(stringResource(R.string.enable_btn), fontSize = 11.sp) }
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                editingHomeConfig = CloudConfigEntry(
                                                    id = cfg.id, name = cfg.name, provider = cfg.provider,
                                                    apiUrl = cfg.apiUrl, apiKey = cfg.apiKey, model = cfg.model, isActive = cfg.isActive
                                                )
                                                showHomeEditDialog = true
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIText)
                                        ) { Text(stringResource(R.string.edit), fontSize = 11.sp) }
                                        OutlinedButton(
                                            onClick = {
                                                if (cfg.isActive) {
                                                    android.widget.Toast.makeText(context, context.getString(R.string.cannot_delete_active_config), android.widget.Toast.LENGTH_SHORT).show()
                                                } else {
                                                    ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.deleteConfig(cfg.id)
                                                    refreshCloudConfigs++
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIError)
                                        ) { Text(stringResource(R.string.delete), fontSize = 11.sp) }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                    Card(modifier = Modifier.fillMaxWidth().clickable {
                        editingHomeConfig = null
                        showHomeEditDialog = true
                    }, colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Add, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.add_cloud_model), color = AGIPrimary, fontSize = 14.sp)
                        }
                    }
                } else {
                    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface.copy(alpha = 0.5f)), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.cloud_not_configured), color = AGITextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(stringResource(R.string.cloud_not_configured_desc), color = AGITextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                            TextButton(onClick = { viewModel.setCloudEnabled(true) }) { Text(stringResource(R.string.configure_now), color = AGIPrimary) }
                        }
                    }
                }
            }
        }
    }
    if (showCloudConfig) CloudConfigDialog(viewModel = viewModel, onDismiss = { showCloudConfig = false })
    if (showCloudModelConfigs) CloudModelConfigsDialog(onDismiss = { showCloudModelConfigs = false })
    if (showHomeEditDialog) {
        CloudConfigEditDialog(
            existing = editingHomeConfig,
            onDismiss = { showHomeEditDialog = false; editingHomeConfig = null },
            onSave = { entry ->
                val configsDir = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.getConfigsDir()
                if (configsDir != null) {
                    if (!configsDir.exists()) configsDir.mkdirs()
                    val id = if (entry.id.isEmpty()) "config_${System.currentTimeMillis()}" else entry.id
                    val json = org.json.JSONObject().apply {
                        put("name", entry.name)
                        put("provider", entry.provider)
                        put("apiUrl", entry.apiUrl)
                        put("apiKey", entry.apiKey)
                        put("model", entry.model)
                        put("isActive", entry.isActive)
                    }
                    java.io.File(configsDir, "$id.json").writeText(json.toString())
                    if (entry.isActive) {
                        val orchestrator = ai.frankenai.nativeapp.agent.AgentOrchestratorManager.getInstance()
                        orchestrator?.syncCloudConfig(id)
                    }
                    refreshCloudConfigs++
                }
                showHomeEditDialog = false
                editingHomeConfig = null
            }
        )
    }
    if (showCompatibilityWarning.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showCompatibilityWarning = emptyList(); pendingDownloadModel = null },
            title = { Text(stringResource(R.string.model_size_warning_title), color = AGIWarning, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(stringResource(R.string.model_size_warning_desc), color = AGIText, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                    showCompatibilityWarning.forEach { issue ->
                        Text("�?$issue", color = AGIText, fontSize = 14.sp, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showCompatibilityWarning = emptyList(); pendingDownloadModel = null }) {
                    Text(stringResource(R.string.cancel), color = AGITextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDownloadModel?.let { viewModel.downloadModel(it) }
                    showCompatibilityWarning = emptyList()
                    pendingDownloadModel = null
                }) {
                    Text(stringResource(R.string.continue_download), color = AGIPrimary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
    if (showMemoryWarning != null) {
        AlertDialog(
            onDismissRequest = { showMemoryWarning = null; pendingModelSwitch = null },
            title = { Text(stringResource(R.string.memory_warning_title), color = AGIWarning, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(stringResource(R.string.memory_warning_desc, showMemoryWarning!!.first, showMemoryWarning!!.second, showMemoryWarning!!.third), color = AGIText, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                    Text(stringResource(R.string.memory_warning_hint), color = AGITextSecondary, fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMemoryWarning = null; pendingModelSwitch = null }) {
                    Text(stringResource(R.string.cancel), color = AGITextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingModelSwitch?.let { viewModel.switchToModel(it) }
                    showMemoryWarning = null
                    pendingModelSwitch = null
                }) {
                    Text(stringResource(R.string.continue_anyway), color = AGIWarning, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
    if (showCustomModelDialog) {
        AlertDialog(
            onDismissRequest = { showCustomModelDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AddCircle, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.add_custom_model), color = AGIPrimary, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = customModelName,
                        onValueChange = { customModelName = it },
                        label = { Text(stringResource(R.string.custom_model_name_label), color = AGITextSecondary) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = customModelUrl,
                        onValueChange = { customModelUrl = it },
                        label = { Text(stringResource(R.string.custom_model_url_label), color = AGITextSecondary) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = customModelMirrorUrl,
                        onValueChange = { customModelMirrorUrl = it },
                        label = { Text(stringResource(R.string.custom_model_mirror_url_label), color = AGITextSecondary) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = customModelFileName,
                            onValueChange = { customModelFileName = it },
                            label = { Text(stringResource(R.string.custom_model_filename_label), color = AGITextSecondary) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = customModelSize,
                            onValueChange = { customModelSize = it },
                            label = { Text(stringResource(R.string.custom_model_size_label), color = AGITextSecondary) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                            singleLine = true
                        )
                    }
                    OutlinedTextField(
                        value = customModelRamMB,
                        onValueChange = { customModelRamMB = it },
                        label = { Text(stringResource(R.string.custom_model_ram_mb_label), color = AGITextSecondary) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                        singleLine = true
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomModelDialog = false }) {
                    Text(stringResource(R.string.cancel), color = AGITextSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (customModelName.isNotBlank() && customModelUrl.isNotBlank() && customModelFileName.isNotBlank()) {
                            val customModel = ModelInfo(
                                nameResId = 0,
                                descriptionResId = 0,
                                url = customModelUrl,
                                mirrorUrl = customModelMirrorUrl,
                                size = customModelSize.ifBlank { "~?" },
                                fileName = customModelFileName,
                                fallbackUrls = listOfNotNull(customModelUrl.takeIf { it.isNotBlank() }, customModelMirrorUrl.takeIf { it.isNotBlank() }).map { "$it?download=true" },
                                minRamMB = customModelRamMB.toIntOrNull() ?: 2048,
                                isGguf = customModelFileName.endsWith(".gguf", ignoreCase = true)
                            )
                            viewModel.addCustomModel(customModel)
                            viewModel.downloadModel(customModel)
                            showCustomModelDialog = false
                            customModelName = ""
                            customModelUrl = ""
                            customModelMirrorUrl = ""
                            customModelFileName = ""
                            customModelSize = ""
                            customModelRamMB = "2048"
                        }
                    },
                    enabled = customModelName.isNotBlank() && customModelUrl.isNotBlank() && customModelFileName.isNotBlank()
                ) {
                    Text(stringResource(R.string.start_download), color = AGIPrimary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun CloudConfigDialog(viewModel: SettingsViewModel, onDismiss: () -> Unit) {
    var apiKey by remember { mutableStateOf("") }
    var apiUrl by remember { mutableStateOf("") }
    var cloudModel by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { viewModel.apiKey.first().let { apiKey = it }; viewModel.apiUrl.first().let { apiUrl = it }; viewModel.cloudModel.first().let { cloudModel = it } }
    AlertDialog(onDismissRequest = onDismiss, title = { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.Cloud, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp)); Spacer(modifier = Modifier.width(8.dp)); Text(stringResource(R.string.configure_cloud), color = AGIPrimary, fontWeight = FontWeight.Bold) } },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text(stringResource(R.string.api_key_label), color = AGITextSecondary) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary), visualTransformation = PasswordVisualTransformation(), singleLine = true)
            OutlinedTextField(value = apiUrl, onValueChange = { apiUrl = it }, label = { Text(stringResource(R.string.api_url_label), color = AGITextSecondary) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary), singleLine = true)
            OutlinedTextField(value = cloudModel, onValueChange = { cloudModel = it }, label = { Text(stringResource(R.string.model_name), color = AGITextSecondary) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary), singleLine = true)
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = AGITextSecondary) } },
        confirmButton = { Button(onClick = { viewModel.setApiKey(apiKey); viewModel.setApiUrl(apiUrl); viewModel.setCloudModel(cloudModel); onDismiss() }, colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)) { Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(modifier = Modifier.width(8.dp)); Text(stringResource(R.string.save)) } })
}

@Composable
private fun CloudModelConfigsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val workspaceDir = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()
    val cloudConfigsDir = workspaceDir?.let { java.io.File(it, "cloud_configs") }
    var configs by remember { mutableStateOf<List<CloudConfigEntry>>(emptyList()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingConfig by remember { mutableStateOf<CloudConfigEntry?>(null) }

    fun loadConfigs() {
        if (cloudConfigsDir == null || !cloudConfigsDir.exists()) {
            configs = emptyList()
            return
        }
        val list = mutableListOf<CloudConfigEntry>()
        cloudConfigsDir.listFiles()?.filter { it.name.endsWith(".json") }?.forEach { file ->
            try {
                val json = org.json.JSONObject(file.readText())
                list.add(CloudConfigEntry(
                    id = file.nameWithoutExtension,
                    name = json.optString("name", file.nameWithoutExtension),
                    provider = json.optString("provider", ""),
                    apiUrl = json.optString("apiUrl", ""),
                    apiKey = json.optString("apiKey", ""),
                    model = json.optString("model", ""),
                    isActive = json.optBoolean("isActive", false)
                ))
            } catch (_: Exception) {}
        }
        configs = list
    }

    LaunchedEffect(Unit) { loadConfigs() }

    fun saveConfig(entry: CloudConfigEntry) {
        if (cloudConfigsDir == null) return
        if (!cloudConfigsDir.exists()) cloudConfigsDir.mkdirs()
        val id = if (entry.id.isEmpty()) "config_${System.currentTimeMillis()}" else entry.id
        val json = org.json.JSONObject().apply {
            put("name", entry.name)
            put("provider", entry.provider)
            put("apiUrl", entry.apiUrl)
            put("apiKey", entry.apiKey)
            put("model", entry.model)
            put("isActive", entry.isActive)
        }
        java.io.File(cloudConfigsDir, "$id.json").writeText(json.toString())
        loadConfigs()
    }

    fun deleteConfig(id: String) {
        if (cloudConfigsDir == null) return
        val file = java.io.File(cloudConfigsDir, "$id.json")
        if (file.exists()) file.delete()
        loadConfigs()
    }

    fun setActiveConfig(id: String) {
        configs.forEach { c ->
            val updated = c.copy(isActive = c.id == id)
            saveConfig(updated)
        }
        val orchestrator = ai.frankenai.nativeapp.agent.AgentOrchestratorManager.getInstance()
        if (orchestrator != null) {
            orchestrator.syncCloudConfig(id)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CloudSync, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.cloud_model_configs), color = AGIPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                if (configs.isEmpty()) {
                    Text(stringResource(R.string.no_configs_hint), color = AGITextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 16.dp))
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(configs) { config ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (config.isActive) AGIPrimary.copy(alpha = 0.15f) else AGISurface
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(config.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIText)
                                                if (config.isActive) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Badge(containerColor = AGISuccess, content = { Text(stringResource(R.string.in_use), fontSize = 9.sp, color = AGIBackground) })
                                                }
                                            }
                                            Text("${config.provider} · ${config.model}", fontSize = 11.sp, color = AGITextSecondary)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (!config.isActive) {
                                            OutlinedButton(
                                                onClick = { setActiveConfig(config.id) },
                                                modifier = Modifier.weight(1f),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIPrimary)
                                            ) { Text(stringResource(R.string.enable_btn), fontSize = 11.sp) }
                                        }
                                        OutlinedButton(
                                            onClick = { editingConfig = config; showAddDialog = true },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIText)
                                        ) { Text(stringResource(R.string.edit), fontSize = 11.sp) }
                                        OutlinedButton(
                                            onClick = { deleteConfig(config.id) },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIError)
                                        ) { Text(stringResource(R.string.delete), fontSize = 11.sp) }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { editingConfig = null; showAddDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.add_config_count, configs.size))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val imported = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.importPresets()
                        if (imported > 0) {
                            loadConfigs()
                            android.widget.Toast.makeText(context, context.getString(R.string.imported_presets, imported), android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            android.widget.Toast.makeText(context, context.getString(R.string.preset_file_not_found), android.widget.Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIAccent)
                ) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.import_preset_configs))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = AGITextSecondary) }
        }
    )

    if (showAddDialog) {
        CloudConfigEditDialog(
            existing = editingConfig,
            onDismiss = { showAddDialog = false; editingConfig = null },
            onSave = { entry ->
                saveConfig(entry)
                showAddDialog = false
                editingConfig = null
            }
        )
    }
}

@Composable
private fun CloudConfigEditDialog(
    existing: CloudConfigEntry?,
    onDismiss: () -> Unit,
    onSave: (CloudConfigEntry) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var provider by remember { mutableStateOf(existing?.provider ?: "") }
    var apiUrl by remember { mutableStateOf(existing?.apiUrl ?: "") }
    var apiKey by remember { mutableStateOf(existing?.apiKey ?: "") }
    var model by remember { mutableStateOf(existing?.model ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) stringResource(R.string.add_cloud_model) else stringResource(R.string.edit_cloud_model), color = AGIPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.config_name), color = AGITextSecondary) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                    singleLine = true
                )
                OutlinedTextField(
                    value = provider, onValueChange = { provider = it },
                    label = { Text(stringResource(R.string.provider_hint), color = AGITextSecondary) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                    singleLine = true
                )
                OutlinedTextField(
                    value = apiUrl, onValueChange = { apiUrl = it },
                    label = { Text(stringResource(R.string.api_url_label), color = AGITextSecondary) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                    singleLine = true
                )
                OutlinedTextField(
                    value = apiKey, onValueChange = { apiKey = it },
                    label = { Text(stringResource(R.string.api_key_label), color = AGITextSecondary) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = model, onValueChange = { model = it },
                    label = { Text(stringResource(R.string.model_name_label), color = AGITextSecondary) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_btn), color = AGITextSecondary) }
                Button(
                    onClick = {
                        onSave(CloudConfigEntry(
                            id = existing?.id ?: "",
                            name = name,
                            provider = provider,
                            apiUrl = apiUrl,
                            apiKey = apiKey,
                            model = model,
                            isActive = existing?.isActive ?: false
                        ))
                    },
                    enabled = name.isNotBlank() && provider.isNotBlank() && apiUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
                ) { Text(stringResource(R.string.save_btn)) }
            }
        }
    )
}

data class CloudConfigEntry(
    val id: String,
    val name: String,
    val provider: String,
    val apiUrl: String,
    val apiKey: String,
    val model: String,
    val isActive: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPermissionsScreen(
    onBack: () -> Unit,
    onNavigateToPermissionGuide: () -> Unit = {},
    onNavigateToAdvanced: () -> Unit = {},
    onEnterAGI: () -> Unit = {}
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val isAccessibilityEnabled = FrankenAIAccessibilityService.instance != null
    val hasOverlayPermission = Settings.canDrawOverlays(context)
    val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
    val isIgnoringBattery = pm.isIgnoringBatteryOptimizations(context.packageName)
    val isNotificationListenerEnabled = isNotificationListenerEnabled(context)
    val hasFileAccessPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        true
    }

    val visiblePermissionsGranted = hasOverlayPermission && isIgnoringBattery && isNotificationListenerEnabled && hasFileAccessPermission

    val allBasicPermissionsGranted = isAccessibilityEnabled && visiblePermissionsGranted

    val canEnterAGI = visiblePermissionsGranted

    Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState)) {
        TopAppBar(
            title = { Text(stringResource(R.string.permissions), color = AGIText) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
        )
        Column(modifier = Modifier.padding(16.dp)) {
            Card(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onNavigateToPermissionGuide),
                colors = CardDefaults.cardColors(containerColor = AGIPrimary.copy(alpha = 0.08f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AGISuccess, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.permission_setup_guide), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIPrimary)
                        Text(stringResource(R.string.permission_setup_guide_desc), fontSize = 12.sp, color = AGITextSecondary)
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            PermissionDetailRow(Icons.Filled.PhoneAndroid, stringResource(R.string.overlay_permission), stringResource(R.string.overlay_desc), hasOverlayPermission) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            }
            PermissionDetailRow(Icons.Filled.BatteryAlert, stringResource(R.string.battery_optimization), stringResource(R.string.battery_desc), isIgnoringBattery) {
                context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
            }
            PermissionDetailRow(Icons.Filled.Notifications, stringResource(R.string.notification_listener), stringResource(R.string.notification_listener_desc), isNotificationListenerEnabled) {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                PermissionDetailRow(Icons.Filled.FolderOpen, stringResource(R.string.file_access_permission), stringResource(R.string.file_access_permission_desc), hasFileAccessPermission) {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Card(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onNavigateToAdvanced),
                colors = CardDefaults.cardColors(containerColor = AGISurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Build, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.advanced_settings), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIText)
                        Text(stringResource(R.string.advanced_settings_desc), fontSize = 12.sp, color = AGITextSecondary)
                    }
                    Icon(Icons.Filled.ArrowForward, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(20.dp))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onEnterAGI,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (canEnterAGI) AGIPrimary else AGIWarning,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.enter_agi),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun PermissionDetailRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, description: String, isOk: Boolean, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = if (isOk) AGISuccess.copy(alpha = 0.08f) else AGIWarning.copy(alpha = 0.08f)), shape = RoundedCornerShape(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = if (isOk) AGISuccess else AGIWarning, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) { Text(label, color = AGIText, fontSize = 16.sp, fontWeight = FontWeight.Bold); Text(description, color = AGITextSecondary, fontSize = 12.sp) }
            Text(if (isOk) stringResource(R.string.granted) else stringResource(R.string.not_granted), color = if (isOk) AGISuccess else AGIWarning, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
}

private fun isNotificationListenerEnabled(context: android.content.Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
    return flat.contains(context.packageName)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsGeneralScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory(context.applicationContext as android.app.Application))
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val rootEnabled by viewModel.rootEnabled.collectAsState()
    val useMirror by viewModel.useMirror.collectAsState()
    val appLanguage by viewModel.appLanguage.collectAsState()
    var showLanguagePicker by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState)) {
        TopAppBar(title = { Text(stringResource(R.string.general_settings), color = AGIText) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText) } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent))
        Column(modifier = Modifier.padding(16.dp)) {
            Spacer(modifier = Modifier.height(8.dp))
            val rootStatus = remember { RootManager.requestRootAccess() }
            ToggleRow(label = stringResource(R.string.root_mode), description = when (rootStatus) { is RootCheckResult.Granted -> stringResource(R.string.root_available); else -> stringResource(R.string.root_unavailable) }, checked = rootEnabled, onCheckedChange = { viewModel.setRootEnabled(it) })
            Spacer(modifier = Modifier.height(8.dp))
            ToggleRow(label = stringResource(R.string.use_hf_mirror), description = stringResource(R.string.use_hf_mirror_desc), checked = useMirror, onCheckedChange = { viewModel.setUseMirror(it) })
            Spacer(modifier = Modifier.height(16.dp))
            Card(modifier = Modifier.fillMaxWidth().clickable { showLanguagePicker = true }, colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Language, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.app_language), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIText)
                        val langName = when (appLanguage) { "zh" -> stringResource(R.string.lang_zh); "en" -> stringResource(R.string.lang_en); "ja" -> stringResource(R.string.lang_ja); "ko" -> stringResource(R.string.lang_ko); else -> stringResource(R.string.follow_system) }
                        Text(langName, fontSize = 12.sp, color = AGITextSecondary)
                    }
                    Icon(Icons.Filled.ArrowForward, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    if (showLanguagePicker) LanguagePickerDialog(currentLanguage = appLanguage, onSelect = { code ->
        viewModel.setAppLanguage(code)
        showLanguagePicker = false
        val activity = context as? android.app.Activity
        activity?.recreate()
    }, onDismiss = { showLanguagePicker = false })
}

@Composable
private fun LanguagePickerDialog(currentLanguage: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val languages = listOf(
        "" to stringResource(R.string.follow_system),
        "en" to stringResource(R.string.lang_en),
        "zh" to stringResource(R.string.lang_zh),
        "zh-TW" to stringResource(R.string.lang_zh_tw),
        "ja" to stringResource(R.string.lang_ja),
        "ko" to stringResource(R.string.lang_ko),
        "fr" to stringResource(R.string.lang_fr),
        "de" to stringResource(R.string.lang_de),
        "es" to stringResource(R.string.lang_es),
        "pt" to stringResource(R.string.lang_pt),
        "ru" to stringResource(R.string.lang_ru),
        "ar" to stringResource(R.string.lang_ar),
        "hi" to stringResource(R.string.lang_hi),
        "it" to stringResource(R.string.lang_it)
    )
    AlertDialog(onDismissRequest = onDismiss, title = { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.Language, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp)); Spacer(modifier = Modifier.width(8.dp)); Text(stringResource(R.string.app_language), color = AGIPrimary, fontWeight = FontWeight.Bold) } },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
            languages.forEach { (code, name) ->
                Card(modifier = Modifier.fillMaxWidth().clickable { onSelect(code) }, colors = CardDefaults.cardColors(containerColor = if (code == currentLanguage) AGIPrimary.copy(alpha = 0.1f) else AGISurface), shape = RoundedCornerShape(8.dp)) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) { Text(name, color = AGIText, fontSize = 14.sp, modifier = Modifier.weight(1f)); if (code == currentLanguage) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(20.dp)) }
                }
            }
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = AGITextSecondary) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsThemeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory(context.applicationContext as android.app.Application))
    val themePreference by viewModel.themePreference.collectAsState()
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.theme_settings), color = AGIText) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText) } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent))
        Column(modifier = Modifier.padding(16.dp)) {
            AppTheme.values().forEach { theme ->
                val themeNameRes = when (theme) {
                    AppTheme.SYSTEM -> R.string.theme_system
                    AppTheme.DARK -> R.string.theme_dark
                    AppTheme.LIGHT -> R.string.theme_light
                }
                val themeDescRes = when (theme) {
                    AppTheme.SYSTEM -> R.string.theme_system_desc
                    AppTheme.DARK -> R.string.theme_dark_desc
                    AppTheme.LIGHT -> R.string.theme_light_desc
                }
                Card(modifier = Modifier.fillMaxWidth().clickable { viewModel.setTheme(theme.label) }, colors = CardDefaults.cardColors(containerColor = if (theme.label == themePreference) AGIPrimary.copy(alpha = 0.1f) else AGISurface), shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) { Text(stringResource(themeNameRes), color = AGIText, fontSize = 16.sp, fontWeight = FontWeight.Medium); Text(stringResource(themeDescRes), color = AGITextSecondary, fontSize = 12.sp) }
                        if (theme.label == themePreference) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAdbScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory(context.applicationContext as android.app.Application))
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val adbPath by viewModel.adbPath.collectAsState()
    val adbDevice by viewModel.adbDevice.collectAsState()
    var adbPathValue by remember { mutableStateOf("") }
    var adbDeviceValue by remember { mutableStateOf("") }
    var showTutorial by remember { mutableStateOf(false) }
    LaunchedEffect(adbPath) { adbPathValue = adbPath }
    LaunchedEffect(adbDevice) { adbDeviceValue = adbDevice }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState)) {
        TopAppBar(title = { Text(stringResource(R.string.adb_settings), color = AGIText) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText) } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent))
        Column(modifier = Modifier.padding(16.dp)) {
            Card(modifier = Modifier.fillMaxWidth().clickable { showTutorial = true }, colors = CardDefaults.cardColors(containerColor = AGIPrimary.copy(alpha = 0.08f)), shape = RoundedCornerShape(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Help, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.adb_tutorial_title), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIPrimary)
                        Text(stringResource(R.string.adb_tutorial_desc), fontSize = 12.sp, color = AGITextSecondary)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.adb_binary_path), color = AGIText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(value = adbPathValue, onValueChange = { adbPathValue = it }, label = { Text(stringResource(R.string.adb_path_hint), color = AGITextSecondary) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary), singleLine = true)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.adb_device_address), color = AGIText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(value = adbDeviceValue, onValueChange = { adbDeviceValue = it }, label = { Text(stringResource(R.string.adb_device_hint), color = AGITextSecondary) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary), singleLine = true)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    scope.launch {
                        viewModel.setAdbPath(adbPathValue)
                        viewModel.setAdbDevice(adbDeviceValue)
                    }
                    Toast.makeText(context, context.getString(R.string.adb_config_saved), Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.save_adb_config))
            }
            Spacer(modifier = Modifier.height(12.dp))
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGIPrimary.copy(alpha = 0.08f)), shape = RoundedCornerShape(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Terminal, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.adb_keyboard_ime), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIPrimary)
                        Text(stringResource(R.string.adb_keyboard_desc), fontSize = 12.sp, color = AGITextSecondary)
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.quick_switch_ime), color = AGIText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                try {
                                    val process = Runtime.getRuntime().exec("ime set com.android.adbkeyboard/.AdbIME")
                                    process.waitFor()
                                    android.widget.Toast.makeText(context, context.getString(R.string.switched_to_adbkeyboard), android.widget.Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    android.widget.Toast.makeText(context, context.getString(R.string.switch_ime_failed, e.message), android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = AGIPrimary)
                        ) {
                            Text("ADBKeyBoard", fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                try {
                                    val process = Runtime.getRuntime().exec("ime set com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME")
                                    process.waitFor()
                                    android.widget.Toast.makeText(context, context.getString(R.string.switched_to_gboard), android.widget.Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    android.widget.Toast.makeText(context, context.getString(R.string.switch_ime_failed, e.message), android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = AGISurfaceVariant)
                        ) {
                            Text("Gboard", fontSize = 12.sp, color = AGIText)
                        }
                    }
                }
            }
        }
    }
    if (showTutorial) AdbTutorialDialog(onDismiss = { showTutorial = false })
}

@Composable
private fun AdbTutorialDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Help, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.adb_tutorial_title), color = AGIPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.adb_step1), color = AGIPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.adb_tutorial_step1), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(stringResource(R.string.adb_step2), color = AGIPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.adb_tutorial_step2), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(stringResource(R.string.adb_step3), color = AGIPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.adb_tutorial_step3), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(stringResource(R.string.adb_step4), color = AGIPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.adb_tutorial_step4), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(stringResource(R.string.adb_step5), color = AGIPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.adb_tutorial_step5), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.got_it), color = AGIPrimary)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsWakeWordScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory(context.applicationContext as android.app.Application))
    val scrollState = rememberScrollState()
    val wakeWord by viewModel.wakeWord.collectAsState()
    var localWakeWord by remember { mutableStateOf(wakeWord) }
    var saved by remember { mutableStateOf(false) }

    LaunchedEffect(wakeWord) {
        localWakeWord = wakeWord
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState)) {
        TopAppBar(
            title = { Text(stringResource(R.string.wake_word_settings), color = AGIText) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
        )
        Column(modifier = Modifier.padding(16.dp)) {
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(stringResource(R.string.wake_word), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AGIText)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(stringResource(R.string.wake_word_desc), fontSize = 13.sp, color = AGITextSecondary, lineHeight = 18.sp)
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(stringResource(R.string.wake_word), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = AGIText)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = localWakeWord,
                onValueChange = { localWakeWord = it; saved = false },
                label = { Text(stringResource(R.string.wake_word_hint), color = AGITextSecondary) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(stringResource(R.string.wake_word_support_hint), fontSize = 11.sp, color = AGITextSecondary)
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = {
                    viewModel.setWakeWord(localWakeWord)
                    saved = true
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (saved) stringResource(R.string.saved) else stringResource(R.string.save_wake_word))
            }
            if (saved) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(stringResource(R.string.wake_word_saved_effective), fontSize = 12.sp, color = AGIPrimary)
            }
            Spacer(modifier = Modifier.height(24.dp))
            Text(stringResource(R.string.wake_word_suggestions), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = AGIText)
            Spacer(modifier = Modifier.height(8.dp))
            val suggestions = listOf(stringResource(R.string.wake_word_suggestion_1) to stringResource(R.string.wake_word_suggestion_1_desc), stringResource(R.string.wake_word_suggestion_2) to stringResource(R.string.wake_word_suggestion_2_desc), stringResource(R.string.wake_word_suggestion_3) to stringResource(R.string.wake_word_suggestion_3_desc), stringResource(R.string.wake_word_suggestion_4) to stringResource(R.string.wake_word_suggestion_4_desc))
            suggestions.forEach { (word, desc) ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable {
                        localWakeWord = word
                        viewModel.setWakeWord(word)
                        saved = true
                    },
                    colors = CardDefaults.cardColors(containerColor = AGISurface.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(word, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = AGIText)
                            Text(desc, fontSize = 11.sp, color = AGITextSecondary)
                        }
                        Icon(Icons.Filled.Add, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAboutScreen(onBack: () -> Unit, onNavigateToLogViewer: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val versionName = remember {
        try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            pi.versionName ?: context.getString(R.string.version_unknown)
        } catch (e: Exception) { context.getString(R.string.version_unknown) }
    }
    val unknownText = stringResource(R.string.version_unknown)
    val displayVersion = if (versionName == "Unknown") unknownText else versionName
    Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState)) {
        TopAppBar(title = { Text(stringResource(R.string.about_app), color = AGIText) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText) } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent))
        Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.app_name), fontSize = 32.sp, fontWeight = FontWeight.Bold, color = AGIPrimary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(stringResource(R.string.version_prefix, displayVersion), fontSize = 16.sp, color = AGITextSecondary)
            Spacer(modifier = Modifier.height(24.dp))
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.about_community_title), color = AGIPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(stringResource(R.string.about_community_desc), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.about_thanks_title), color = AGIText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(stringResource(R.string.about_thanks_desc), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.about_contact_title), color = AGIText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Email, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.contact_email), color = AGIPrimary, fontSize = 13.sp)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Send, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.contact_social), color = AGIPrimary, fontSize = 13.sp)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Card(modifier = Modifier.fillMaxWidth().clickable { onNavigateToLogViewer() }, colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.BugReport, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.log_viewer), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIText)
                        Text(stringResource(R.string.log_viewer_desc), fontSize = 12.sp, color = AGITextSecondary)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Card(modifier = Modifier.fillMaxWidth().clickable {
                scope.launch {
                    val report = ai.frankenai.nativeapp.AppSelfChecker.exportReport(context)
                    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val timestamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
                    val reportFile = File(exportDir, "agi_selfcheck_$timestamp.txt")
                    reportFile.writeText(report)
                    try {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            reportFile
                        )
                        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_STREAM, uri)
                            putExtra(android.content.Intent.EXTRA_TEXT, context.getString(R.string.self_check_report_share_text))
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val chooser = android.content.Intent.createChooser(shareIntent, context.getString(R.string.share_self_check_report))
                        chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(chooser)
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(context, context.getString(R.string.share_failed, e.message), android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }, colors = CardDefaults.cardColors(containerColor = AGISurface), shape = RoundedCornerShape(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Assessment, contentDescription = null, tint = AGISuccess, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.self_check_report), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIText)
                        Text(stringResource(R.string.self_check_report_desc), fontSize = 12.sp, color = AGITextSecondary)
                    }
                }
            }
        }
    }
}
