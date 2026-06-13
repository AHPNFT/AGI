package ai.frankenai.desktop.ui.screen

import ai.frankenai.desktop.ui.theme.AppColors
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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

import ai.frankenai.desktop.llm.CloudProvider
import ai.frankenai.desktop.llm.CloudProviderManager
import ai.frankenai.desktop.util.string
import ai.frankenai.desktop.llm.LlmConfig
import ai.frankenai.desktop.util.Strings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation

@Composable
internal fun ModelTab(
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
                    AnimatedVisibility(
                        visible = cloudEnabled,
                        enter = expandVertically(spring(dampingRatio = 0.6f, stiffness = 300f)) + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(string("provider"), style = MaterialTheme.typography.labelLarge)
                            ProviderSelector(providers = providers, selectedId = selectedProviderId, onSelect = onProviderChange)
                            OutlinedTextField(value = apiUrl, onValueChange = onApiUrlChange, label = { Text(string("api_url")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.small)
                            OutlinedTextField(value = apiKey, onValueChange = onApiKeyChange, label = { Text(string("api_key")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { IconButton(onClick = { onShowApiKeyChange(!showApiKey) }) { Icon(if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null) } }, shape = MaterialTheme.shapes.small)
                            OutlinedTextField(value = cloudModel, onValueChange = onModelChange, label = { Text(string("model_name")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.small)
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}
