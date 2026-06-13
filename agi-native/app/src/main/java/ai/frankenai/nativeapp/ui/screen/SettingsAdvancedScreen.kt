package ai.frankenai.nativeapp.ui.screen

import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.agent.permissions.RootCheckResult
import ai.frankenai.nativeapp.agent.permissions.RootManager
import ai.frankenai.nativeapp.agiDataStore
import ai.frankenai.nativeapp.ui.theme.AGIAccent
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISurface
import ai.frankenai.nativeapp.ui.theme.AGIText
import ai.frankenai.nativeapp.ui.theme.AGITextSecondary
import ai.frankenai.nativeapp.ui.theme.AGIWarning
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAdvancedScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = remember { CoroutineScope(Dispatchers.IO + SupervisorJob()) }
    val scrollState = rememberScrollState()

    var adbPathValue by remember { mutableStateOf("") }
    var adbDeviceValue by remember { mutableStateOf("") }
    var showAdbTutorial by remember { mutableStateOf(false) }

    val isDeviceRooted = RootManager.isDeviceRooted()
    val rootGranted = remember { RootManager.requestRootAccess() }
    val hasRootAccess = rootGranted is RootCheckResult.Granted

    LaunchedEffect(Unit) {
        val prefs = context.agiDataStore.data.first()
        adbPathValue = prefs[stringPreferencesKey("adb_binary_path")] ?: ""
        adbDeviceValue = prefs[stringPreferencesKey("adb_device_address")] ?: ""
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.advanced_settings), color = AGIText) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
        )

        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.root_permission_title),
                fontWeight = FontWeight.Bold,
                color = AGIText,
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                if (hasRootAccess) stringResource(R.string.root_already_granted)
                else if (isDeviceRooted) stringResource(R.string.root_available_not_granted_desc)
                else stringResource(R.string.root_not_available_desc),
                color = AGITextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            Card(
                modifier = Modifier.fillMaxWidth().clickable {
                    if (isDeviceRooted && !hasRootAccess) {
                        RootManager.requestRootAccess()
                    }
                },
                colors = CardDefaults.cardColors(
                    containerColor = if (hasRootAccess) AGIPrimary.copy(alpha = 0.08f) else AGIWarning.copy(alpha = 0.08f)
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Security, contentDescription = null, tint = if (hasRootAccess) AGIPrimary else AGIWarning, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.root_permission), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIText)
                        Text(stringResource(R.string.root_permission_desc), fontSize = 12.sp, color = AGITextSecondary)
                    }
                    Text(
                        if (hasRootAccess) stringResource(R.string.granted) else if (isDeviceRooted) stringResource(R.string.not_granted) else stringResource(R.string.unavailable),
                        color = if (hasRootAccess) AGIPrimary else AGIWarning,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                "ADB 无线调试配置",
                fontWeight = FontWeight.Bold,
                color = AGIText,
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "通过 ADB 无线调试，frankenAI 可以远程控制设备。需要填�?ADB 路径和设备地址两个数值�?,
                color = AGITextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            Card(
                modifier = Modifier.fillMaxWidth().clickable { showAdbTutorial = true },
                colors = CardDefaults.cardColors(containerColor = AGIPrimary.copy(alpha = 0.08f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Help, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.adb_tutorial_button), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIPrimary)
                        Text(stringResource(R.string.adb_tutorial_button_desc), fontSize = 12.sp, color = AGITextSecondary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGISurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.adb_path_title), color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = adbPathValue,
                        onValueChange = { adbPathValue = it },
                        label = { Text(stringResource(R.string.adb_path_hint_text), color = AGITextSecondary, fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AGIPrimary,
                            unfocusedBorderColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
                            focusedTextColor = AGIText,
                            unfocusedTextColor = AGIText,
                            cursorColor = AGIPrimary
                        ),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGISurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.adb_device_title), color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = adbDeviceValue,
                        onValueChange = { adbDeviceValue = it },
                        label = { Text(stringResource(R.string.adb_device_hint_text), color = AGITextSecondary, fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AGIPrimary,
                            unfocusedBorderColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
                            focusedTextColor = AGIText,
                            unfocusedTextColor = AGIText,
                            cursorColor = AGIPrimary
                        ),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    scope.launch {
                        context.agiDataStore.edit {
                            it[stringPreferencesKey("adb_binary_path")] = adbPathValue
                            it[stringPreferencesKey("adb_device_address")] = adbDeviceValue
                        }
                        Toast.makeText(context, "ADB配置已保�?, Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("保存ADB配置")
            }
        }
    }

    if (showAdbTutorial) {
        AdbTutorialDialog(onDismiss = { showAdbTutorial = false })
    }
}

@Composable
private fun AdbTutorialDialog(onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ADB 无线调试教程") },
        text = {
            Column {
                Text(
                    """
1. 在手机上打开"开发者选项"
2. 开�?无线调试"
3. 点击"无线调试"进入详情�?
4. 点击"使用配对码配对设�?
5. 记下显示的IP地址和端口号（如 192.168.1.100:12345�?
6. 在上�?设备地址"栏填写该IP和端口号

注意：ADB路径通常留空即可，系统会使用默认的ADB�?
                    """.trimIndent(),
                    fontSize = 14.sp,
                    color = AGITextSecondary
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("知道�?)
            }
        }
    )
}
