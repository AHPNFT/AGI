package ai.frankenai.nativeapp.ui.screen

import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.agiDataStore
import ai.frankenai.nativeapp.util.RuntimeLogger
import ai.frankenai.nativeapp.voice.VoiceEngineManager
import ai.frankenai.nativeapp.voice.VoiceLanguage
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISurface
import ai.frankenai.nativeapp.ui.theme.AGISurfaceVariant
import ai.frankenai.nativeapp.ui.theme.AGIText
import ai.frankenai.nativeapp.ui.theme.AGITextSecondary
import ai.frankenai.nativeapp.ui.theme.AGIWarning
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsVoiceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as android.app.Application

    val voiceLang by VoiceEngineManager.getVoiceLanguage(context).collectAsState(
        initial = VoiceLanguage.fromSystemLocale()
    )
    val useCloudSTT by VoiceEngineManager.getUseCloudSTT(context).collectAsState(initial = false)
    val useCloudTTS by VoiceEngineManager.getUseCloudTTS(context).collectAsState(initial = false)
    val useMossTts by VoiceEngineManager.getUseMossTts(context).collectAsState(initial = false)
    val currentEngine by VoiceEngineManager.currentEngineName.collectAsState()

    var cloudSTTUrl by remember { mutableStateOf("") }
    var cloudSTTApiKey by remember { mutableStateOf("") }
    var cloudSTTModel by remember { mutableStateOf("") }
    var cloudTTSUrl by remember { mutableStateOf("") }
    var cloudTTSApiKey by remember { mutableStateOf("") }
    var cloudTTSModel by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        context.agiDataStore.data.first().let { prefs ->
            cloudSTTUrl = prefs[stringPreferencesKey("cloud_stt_url")] ?: ""
            cloudSTTApiKey = prefs[stringPreferencesKey("cloud_stt_api_key")] ?: ""
            cloudSTTModel = prefs[stringPreferencesKey("cloud_stt_model")] ?: ""
            cloudTTSUrl = prefs[stringPreferencesKey("cloud_tts_url")] ?: ""
            cloudTTSApiKey = prefs[stringPreferencesKey("cloud_tts_api_key")] ?: ""
            cloudTTSModel = prefs[stringPreferencesKey("cloud_tts_model")] ?: ""
        }
    }

    var sttDownloadProgress by remember { mutableFloatStateOf(-1f) }
    var mossTtsDownloadProgress by remember { mutableFloatStateOf(-1f) }
    var isDownloadingSTT by remember { mutableStateOf(false) }
    var isDownloadingMossTts by remember { mutableStateOf(false) }
    var downloadErrorMessage by remember { mutableStateOf<String?>(null) }

    var localModels by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var isImporting by remember { mutableStateOf(false) }
    var importProgress by remember { mutableFloatStateOf(0f) }
    var isImportingMossTts by remember { mutableStateOf(false) }
    var showLocalModels by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        localModels = VoiceEngineManager.getLocalModels(context)
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isImporting = true
                importProgress = 0f
                try {
                    val tempFile = File(context.cacheDir, "voice_import_${System.currentTimeMillis()}.zip")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tempFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    val success = VoiceEngineManager.importModel(context, tempFile) { progress ->
                        importProgress = progress
                    }
                    tempFile.delete()
                    if (success) {
                        localModels = VoiceEngineManager.getLocalModels(context)
                        Toast.makeText(context, context.getString(R.string.voice_import_success), Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, context.getString(R.string.voice_import_failed), Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, context.getString(R.string.voice_import_failed), Toast.LENGTH_LONG).show()
                }
                isImporting = false
            }
        }
    }

    val mossImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isImportingMossTts = true
                try {
                    val tempFile = File(context.cacheDir, "moss_import_${System.currentTimeMillis()}.zip")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tempFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    val success = VoiceEngineManager.importModel(context, tempFile) { _ -> }
                    tempFile.delete()
                    if (success) {
                        Toast.makeText(context, "MOSS-TTS-Nano 模型导入成功", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "导入失败，请确认zip文件包含正确的模型文�?, Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "导入失败: ${e.message}", Toast.LENGTH_LONG).show()
                }
                isImportingMossTts = false
            }
        }
    }

    val sttDownloaded = VoiceEngineManager.isModelDownloaded(context, voiceLang, "stt")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.settings_voice)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_btn))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.voice_current_engine, currentEngine),
                style = MaterialTheme.typography.bodyMedium,
                color = AGITextSecondary
            )

            Text(
                text = stringResource(R.string.voice_fallback_note),
                style = MaterialTheme.typography.bodySmall,
                color = AGITextSecondary
            )

            Spacer(modifier = Modifier.height(16.dp))

            SectionHeader(stringResource(R.string.voice_stt_section))

            CloudToggle(
                title = stringResource(R.string.voice_use_cloud_stt),
                subtitle = stringResource(R.string.voice_use_cloud_stt_desc),
                checked = useCloudSTT,
                onCheckedChange = { checked ->
                    scope.launch {
                        VoiceEngineManager.setUseCloudSTT(context, checked)
                        RuntimeLogger.i("Voice", "Cloud STT: $checked")
                    }
                }
            )

            if (useCloudSTT) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AGISurface),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = cloudSTTUrl,
                            onValueChange = { cloudSTTUrl = it },
                            label = { Text(stringResource(R.string.voice_api_url), color = AGITextSecondary) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = cloudSTTApiKey,
                            onValueChange = { cloudSTTApiKey = it },
                            label = { Text(stringResource(R.string.voice_api_key), color = AGITextSecondary) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = cloudSTTModel,
                            onValueChange = { cloudSTTModel = it },
                            label = { Text(stringResource(R.string.model_name_label), color = AGITextSecondary) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = AGISurfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                            singleLine = true
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    context.agiDataStore.edit { prefs ->
                                        prefs[stringPreferencesKey("cloud_stt_url")] = cloudSTTUrl
                                        prefs[stringPreferencesKey("cloud_stt_api_key")] = cloudSTTApiKey
                                        prefs[stringPreferencesKey("cloud_stt_model")] = cloudSTTModel
                                    }
                                    Toast.makeText(context, "云端STT配置已保�?, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("保存配置")
                        }
                    }
                }
            }

            ModelDownloadCard(
                title = stringResource(R.string.voice_stt_model),
                modelName = voiceLang.sttModelId,
                isDownloaded = sttDownloaded,
                isDownloading = isDownloadingSTT,
                downloadProgress = sttDownloadProgress,
                onDownload = {
                    scope.launch {
                        isDownloadingSTT = true
                        sttDownloadProgress = 0f
                        try {
                            VoiceEngineManager.downloadModel(context, voiceLang, "stt") { progress ->
                                sttDownloadProgress = progress
                            }
                            sttDownloadProgress = 1f
                        } catch (e: Exception) {
                            sttDownloadProgress = -1f
                            downloadErrorMessage = e.message
                        }
                        isDownloadingSTT = false
                    }
                }
            )

            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader("MOSS-TTS-Nano 本地语音合成")

            val mossTtsDownloaded = VoiceEngineManager.isMossTtsDownloaded(context)
            val mossTtsSize = VoiceEngineManager.getMossTtsModelSize(context)
            val mossTtsSizeMB = String.format("%.0f", mossTtsSize / 1024f / 1024f)

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGISurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "MOSS-TTS-Nano (0.1B)",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = AGIText
                            )
                            Text(
                                text = if (mossTtsDownloaded) "已安�?($mossTtsSizeMB MB) · 纯CPU运行 · 支持20种语言" else "模型大小�?165MB · 纯CPU运行 · 支持20种语言",
                                fontSize = 12.sp,
                                color = AGITextSecondary
                            )
                        }
                        Switch(
                            checked = useMossTts && mossTtsDownloaded,
                            onCheckedChange = { checked ->
                                if (!mossTtsDownloaded) return@Switch
                                scope.launch {
                                    VoiceEngineManager.setUseMossTts(context, checked)
                                    RuntimeLogger.i("Voice", "MOSS-TTS: $checked")
                                }
                            },
                            enabled = mossTtsDownloaded,
                            colors = SwitchDefaults.colors(checkedTrackColor = AGIPrimary, checkedThumbColor = Color.White)
                        )
                    }

                    if (!mossTtsDownloaded) {
                        if (isDownloadingMossTts) {
                            LinearProgressIndicator(
                                progress = { mossTtsDownloadProgress.coerceAtLeast(0f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = AGIPrimary
                            )
                            Text(
                                text = "下载�?.. ${String.format("%.0f", mossTtsDownloadProgress * 100)}%",
                                fontSize = 12.sp,
                                color = AGITextSecondary
                            )
                        } else {
                            Button(
                                onClick = {
                                    scope.launch {
                                        isDownloadingMossTts = true
                                        mossTtsDownloadProgress = 0f
                                        try {
                                            VoiceEngineManager.downloadMossTtsModel(context) { progress ->
                                                mossTtsDownloadProgress = progress
                                            }
                                            Toast.makeText(context, "MOSS-TTS-Nano 模型下载完成", Toast.LENGTH_SHORT).show()
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "下载失败: ${e.message}", Toast.LENGTH_LONG).show()
                                        }
                                        isDownloadingMossTts = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("下载 MOSS-TTS-Nano 模型")
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = { mossImportLauncher.launch("application/zip") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                enabled = !isImportingMossTts
                            ) {
                                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isImportingMossTts) "导入�?.." else "手动导入模型")
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val exportDir = File(context.cacheDir, "voice_exports")
                                        exportDir.mkdirs()
                                        val exportFile = File(exportDir, "tts_moss_tts_nano_${System.currentTimeMillis()}.zip")
                                        val success = VoiceEngineManager.exportModel(context, "tts", "moss_tts_nano", exportFile)
                                        if (success) {
                                            try {
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    exportFile
                                                )
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    setType("application/zip")
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(
                                                    Intent.createChooser(shareIntent, "分享 MOSS-TTS-Nano 模型")
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "分享失败", Toast.LENGTH_LONG).show()
                                            }
                                        } else {
                                            Toast.makeText(context, "导出失败", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("分享")
                            }
                            OutlinedButton(
                                onClick = {
                                    VoiceEngineManager.deleteMossTtsModel(context)
                                    Toast.makeText(context, "已删�?MOSS-TTS-Nano 模型", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("删除")
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    RuntimeLogger.i("Voice", "TTS test: lang=$voiceLang")
                    VoiceEngineManager.speak(
                        if (voiceLang == VoiceLanguage.CHINESE) "你好，我是AGI，你的AI助手�?
                        else "Hello, I am frankenAI, your AI assistant."
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
            ) {
                Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.voice_test))
            }

            Spacer(modifier = Modifier.height(16.dp))

            SectionHeader(stringResource(R.string.voice_local_models))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { importLauncher.launch("application/zip") },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    enabled = !isImporting
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.voice_import_model))
                }

                OutlinedButton(
                    onClick = { showLocalModels = !showLocalModels },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (showLocalModels) stringResource(R.string.hide_list) else stringResource(R.string.voice_view_local_models, localModels.values.sumOf { it.size }))
                }
            }

            if (isImporting) {
                Spacer(modifier = Modifier.height(8.dp))
                Column {
                    LinearProgressIndicator(
                        progress = { importProgress },
                        modifier = Modifier.fillMaxWidth(),
                        color = AGIPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(stringResource(R.string.voice_importing, (importProgress * 100).toInt()))
                }
            }

            if (showLocalModels) {
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AGISurface),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        if (localModels.isEmpty()) {
                            Text(stringResource(R.string.voice_no_local_models), fontSize = 14.sp, color = AGITextSecondary, modifier = Modifier.padding(vertical = 8.dp))
                        } else {
                            localModels.forEach { (type, models) ->
                                Text(
                                    if (type == "stt") "语音识别 (STT)" else "语音合成 (TTS)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = AGIPrimary,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                                models.forEach { modelId ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(modelId, fontSize = 12.sp, color = AGIText, modifier = Modifier.weight(1f))
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    scope.launch {
                                                        val exportDir = File(context.cacheDir, "voice_exports")
                                                        exportDir.mkdirs()
                                                        val exportFile = File(exportDir, "${type}_${modelId}_${System.currentTimeMillis()}.zip")
                                                        val success = VoiceEngineManager.exportModel(context, type, modelId, exportFile)
                                                        if (success) {
                                                            try {
                                                                val uri = FileProvider.getUriForFile(
                                                                    context,
                                                                    "${context.packageName}.fileprovider",
                                                                    exportFile
                                                                )
                                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                                    setType("application/zip")
                                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                }
                                                                context.startActivity(
                                                                    Intent.createChooser(shareIntent, context.getString(R.string.voice_export_model))
                                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                )
                                                            } catch (e: Exception) {
                                                                Toast.makeText(context, context.getString(R.string.voice_export_failed), Toast.LENGTH_LONG).show()
                                                            }
                                                        } else {
                                                            Toast.makeText(context, context.getString(R.string.voice_export_failed), Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Filled.Share, contentDescription = "导出", tint = AGIPrimary, modifier = Modifier.size(16.dp))
                                            }
                                            IconButton(
                                                onClick = {
                                                    scope.launch {
                                                        val success = VoiceEngineManager.deleteModel(context, type, modelId)
                                                        if (success) {
                                                            localModels = VoiceEngineManager.getLocalModels(context)
                                                            Toast.makeText(context, context.getString(R.string.voice_delete_success), Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            Toast.makeText(context, context.getString(R.string.voice_delete_failed), Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Filled.Delete, contentDescription = "删除", tint = AGIWarning, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (downloadErrorMessage != null) {
        AlertDialog(
            onDismissRequest = { downloadErrorMessage = null },
            title = { Text(stringResource(R.string.model_download_failed)) },
            text = { Text(downloadErrorMessage ?: "") },
            confirmButton = {
                TextButton(onClick = { downloadErrorMessage = null }) {
                    Text(stringResource(R.string.got_it))
                }
            }
        )
    }
}

@Composable
private fun CloudToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium, color = AGIText)
                Text(subtitle, fontSize = 12.sp, color = AGITextSecondary)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(checkedTrackColor = AGIPrimary)
            )
        }
    }
}

@Composable
private fun ModelDownloadCard(
    title: String,
    modelName: String,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    downloadProgress: Float,
    onDownload: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Medium, color = AGIText)
                    Text(
                        modelName,
                        fontSize = 11.sp,
                        color = AGITextSecondary,
                        maxLines = 1
                    )
                }
                if (isDownloaded) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = AGIPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            stringResource(R.string.voice_model_downloaded),
                            fontSize = 12.sp,
                            color = AGIPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else if (!isDownloading) {
                    OutlinedButton(
                        onClick = onDownload,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            Icons.Filled.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.voice_download_model), fontSize = 12.sp)
                    }
                }
            }

            if (isDownloading) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier.size(24.dp),
                        color = AGIPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "${(downloadProgress * 100).toInt()}%",
                        fontSize = 12.sp,
                        color = AGITextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}
