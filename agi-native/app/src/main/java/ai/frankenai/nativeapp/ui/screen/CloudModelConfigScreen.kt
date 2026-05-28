package ai.frankenai.nativeapp.ui.screen

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.ui.theme.*
import ai.frankenai.nativeapp.llm.cloud.CloudProviderManager
import ai.frankenai.nativeapp.llm.cloud.CloudModelFetcher
import ai.frankenai.nativeapp.llm.cloud.FetchedModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class CloudConfigViewModel(app: Application) : AndroidViewModel(app) {

    private val _savedProviders = MutableStateFlow<List<ai.frankenai.nativeapp.llm.cloud.SavedCloudProvider>>(emptyList())
    val savedProviders: StateFlow<List<ai.frankenai.nativeapp.llm.cloud.SavedCloudProvider>> = _savedProviders.asStateFlow()

    private val _activeProviderId = MutableStateFlow("google")
    val activeProviderId: StateFlow<String> = _activeProviderId.asStateFlow()

    private val _fetchedModels = MutableStateFlow<List<FetchedModel>>(emptyList())
    val fetchedModels: StateFlow<List<FetchedModel>> = _fetchedModels.asStateFlow()

    private val _isFetching = MutableStateFlow(false)
    val isFetching: StateFlow<Boolean> = _isFetching.asStateFlow()

    private val _validationMessage = MutableStateFlow("")
    val validationMessage: StateFlow<String> = _validationMessage.asStateFlow()

    private val _validationIsSuccess = MutableStateFlow(false)
    val validationIsSuccess: StateFlow<Boolean> = _validationIsSuccess.asStateFlow()

    init {
        viewModelScope.launch {
            val context = getApplication<Application>()
            _savedProviders.value = CloudProviderManager.getAllProviders(context)
            _activeProviderId.value = CloudProviderManager.getActiveProviderId(context)
        }
    }

    fun loadProviders() {
        viewModelScope.launch {
            val context = getApplication<Application>()
            _savedProviders.value = CloudProviderManager.getAllProviders(context)
            _activeProviderId.value = CloudProviderManager.getActiveProviderId(context)
        }
    }

    fun fetchModels(providerId: String, apiUrl: String, apiKey: String) {
        viewModelScope.launch {
            _isFetching.value = true
            _validationMessage.value = ""
            try {
                val models = CloudModelFetcher.fetchModels(providerId, apiUrl, apiKey)
                val chatModels = CloudModelFetcher.filterChatModels(models, providerId)
                _fetchedModels.value = chatModels
                if (chatModels.isEmpty()) {
                    _validationMessage.value = "no_chat_models"
                    _validationIsSuccess.value = false
                } else {
                    _validationMessage.value = "fetch_success"
                    _validationIsSuccess.value = true
                    _validationMessageCount.value = chatModels.size
                }
            } catch (e: Exception) {
                _validationMessage.value = "fetch_failed"
                _validationIsSuccess.value = false
                _validationErrorMessage.value = e.message ?: "Unknown error"
                _fetchedModels.value = emptyList()
            } finally {
                _isFetching.value = false
            }
        }
    }

    private var _validationMessageCount = MutableStateFlow(0)
    val validationMessageCount: StateFlow<Int> = _validationMessageCount.asStateFlow()

    private var _validationErrorMessage = MutableStateFlow("")
    val validationErrorMessage: StateFlow<String> = _validationErrorMessage.asStateFlow()

    fun saveProvider(provider: ai.frankenai.nativeapp.llm.cloud.SavedCloudProvider) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            CloudProviderManager.saveProvider(context, provider)
            loadProviders()
        }
    }

    fun setActiveProvider(providerId: String) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            CloudProviderManager.setActiveProviderId(context, providerId)
            _activeProviderId.value = providerId
        }
    }

    fun removeProvider(providerId: String) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            CloudProviderManager.removeProvider(context, providerId)
            loadProviders()
        }
    }

    fun clearValidationMessage() {
        _validationMessage.value = ""
    }
}

class CloudConfigViewModelFactory(private val app: Application) : ViewModelProvider.Factory {
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return CloudConfigViewModel(app) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudModelConfigScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel: CloudConfigViewModel = viewModel(factory = CloudConfigViewModelFactory(context.applicationContext as android.app.Application))

    val savedProviders by viewModel.savedProviders.collectAsState()
    val activeProviderId by viewModel.activeProviderId.collectAsState()
    val fetchedModels by viewModel.fetchedModels.collectAsState()
    val isFetching by viewModel.isFetching.collectAsState()
    val validationMessage by viewModel.validationMessage.collectAsState()
    val validationIsSuccess by viewModel.validationIsSuccess.collectAsState()
    val validationMessageCount by viewModel.validationMessageCount.collectAsState()
    val validationErrorMessage by viewModel.validationErrorMessage.collectAsState()

    var showAddProviderDialog by remember { mutableStateOf(false) }
    var selectedProviderForConfig by remember { mutableStateOf<CloudProvider?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.cloud_model_config_title), color = AGIText) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
        )

        Column(modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(R.string.configured_providers),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = AGIText,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            if (savedProviders.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AGISurface),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Box(modifier = Modifier.padding(24.dp)) {
                        Text(
                            stringResource(R.string.no_providers_configured),
                            color = AGITextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            } else {
                savedProviders.forEach { provider ->
                    ProviderConfigCard(
                        provider = provider,
                        isActive = provider.id == activeProviderId,
                        onActivate = { viewModel.setActiveProvider(provider.id) },
                        onEdit = {
                            val builtinProvider = CLOUD_PROVIDERS.find { it.id == provider.id }
                            if (builtinProvider != null) {
                                selectedProviderForConfig = builtinProvider
                                showAddProviderDialog = true
                            }
                        },
                        onRemove = { viewModel.removeProvider(provider.id) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = { showAddProviderDialog = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.add_model_provider))
            }
        }
    }

    if (showAddProviderDialog) {
        AddProviderDialog(
            viewModel = viewModel,
            preselectedProvider = selectedProviderForConfig,
            onDismiss = {
                showAddProviderDialog = false
                selectedProviderForConfig = null
            }
        )
    }

    if (validationMessage.isNotEmpty()) {
        val displayMessage = when (validationMessage) {
            "fetch_success" -> stringResource(R.string.fetch_success, validationMessageCount)
            "fetch_failed" -> stringResource(R.string.fetch_failed, validationErrorMessage)
            "no_chat_models" -> stringResource(R.string.no_chat_models)
            else -> validationMessage
        }
        LaunchedEffect(validationMessage) {
            kotlinx.coroutines.delay(3000)
            viewModel.clearValidationMessage()
        }
        Snackbar(
            modifier = Modifier.padding(16.dp),
            containerColor = if (validationIsSuccess) AGISuccess.copy(alpha = 0.9f) else AGIError.copy(alpha = 0.9f),
            contentColor = if (validationIsSuccess) Color.White else Color.White
        ) {
            Text(displayMessage)
        }
    }
}

@Composable
private fun ProviderConfigCard(
    provider: ai.frankenai.nativeapp.llm.cloud.SavedCloudProvider,
    isActive: Boolean,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) AGIPrimary.copy(alpha = 0.15f) else AGISurface
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            provider.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = AGIText
                        )
                        if (isActive) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Badge(
                                containerColor = AGISuccess,
                                content = { Text(stringResource(R.string.in_use), fontSize = 10.sp, color = AGIBackground) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        provider.selectedModel,
                        fontSize = 12.sp,
                        color = AGITextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "API: ${provider.apiUrl}",
                        fontSize = 10.sp,
                        color = AGITextSecondary.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isActive) {
                    OutlinedButton(
                        onClick = onActivate,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIPrimary)
                    ) {
                        Text(stringResource(R.string.activate))
                    }
                }
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIText)
                ) {
                    Text(stringResource(R.string.edit))
                }
                OutlinedButton(
                    onClick = onRemove,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIError)
                ) {
                    Text(stringResource(R.string.delete))
                }
            }
        }
    }
}

@Composable
private fun AddProviderDialog(
    viewModel: CloudConfigViewModel,
    preselectedProvider: CloudProvider? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedProvider by remember { mutableStateOf(preselectedProvider) }
    var apiKey by remember { mutableStateOf("") }
    var selectedModel by remember { mutableStateOf("") }
    var showModelPicker by remember { mutableStateOf(false) }

    val fetchedModels by viewModel.fetchedModels.collectAsState()
    val isFetching by viewModel.isFetching.collectAsState()
    val validationMessage by viewModel.validationMessage.collectAsState()
    val validationIsSuccess by viewModel.validationIsSuccess.collectAsState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.add_model_provider), color = AGIPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (selectedProvider == null) {
                    Text(stringResource(R.string.select_provider), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIText)
                    CLOUD_PROVIDERS.forEach { provider ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { selectedProvider = provider },
                            colors = CardDefaults.cardColors(
                                containerColor = if (selectedProvider?.id == provider.id) AGIPrimary.copy(alpha = 0.1f) else AGISurface
                            ),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(provider.iconEmoji, fontSize = 24.sp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(provider.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIText)
                                    Text(provider.description, fontSize = 12.sp, color = AGITextSecondary)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(selectedProvider!!.iconEmoji, fontSize = 24.sp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(selectedProvider!!.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIText)
                            Text(selectedProvider!!.apiUrl, fontSize = 10.sp, color = AGITextSecondary)
                        }
                        TextButton(onClick = { selectedProvider = null }) {
                            Text(stringResource(R.string.change), color = AGIPrimary, fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(stringResource(R.string.enter_api_key), color = AGITextSecondary) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AGIPrimary,
                            unfocusedBorderColor = AGISurfaceVariant,
                            focusedTextColor = AGIText,
                            unfocusedTextColor = AGIText,
                            cursorColor = AGIPrimary
                        ),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        singleLine = true
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (selectedProvider != null && apiKey.isNotEmpty()) {
                                    viewModel.fetchModels(selectedProvider!!.id, selectedProvider!!.apiUrl, apiKey)
                                }
                            },
                            enabled = !isFetching && apiKey.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
                        ) {
                            if (isFetching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = AGIBackground
                                )
                            } else {
                                Text(stringResource(R.string.fetch_models))
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(selectedProvider!!.apiKeyUrl))
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIPrimary)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.get_api_key))
                        }
                    }

                    if (validationMessage.isNotEmpty()) {
                        val displayMessage = when (validationMessage) {
                            "fetch_success" -> stringResource(R.string.fetch_success, viewModel.validationMessageCount.value)
                            "fetch_failed" -> stringResource(R.string.fetch_failed, viewModel.validationErrorMessage.value)
                            "no_chat_models" -> stringResource(R.string.no_chat_models)
                            else -> validationMessage
                        }
                        Text(
                            displayMessage,
                            fontSize = 12.sp,
                            color = if (validationIsSuccess) AGISuccess else AGIError,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (fetchedModels.isNotEmpty()) {
                        Text(stringResource(R.string.select_model), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIText)
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { showModelPicker = true },
                            colors = CardDefaults.cardColors(containerColor = AGISurface),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.selected_model_label), fontSize = 12.sp, color = AGITextSecondary)
                                    Text(
                                        if (selectedModel.isEmpty()) stringResource(R.string.tap_to_select_model) else selectedModel,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selectedModel.isEmpty()) AGITextSecondary else AGIText
                                    )
                                }
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = AGIText)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel), color = AGITextSecondary)
                }
                Button(
                    onClick = {
                        if (selectedProvider != null && apiKey.isNotEmpty() && selectedModel.isNotEmpty()) {
                            viewModel.saveProvider(
                                ai.frankenai.nativeapp.llm.cloud.SavedCloudProvider(
                                    id = selectedProvider!!.id,
                                    name = selectedProvider!!.name,
                                    apiUrl = selectedProvider!!.apiUrl,
                                    apiKey = apiKey,
                                    selectedModel = selectedModel
                                )
                            )
                            viewModel.setActiveProvider(selectedProvider!!.id)
                            onDismiss()
                        }
                    },
                    enabled = selectedProvider != null && apiKey.isNotEmpty() && selectedModel.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
                ) {
                    Text(stringResource(R.string.save_and_use))
                }
            }
        }
    )

    if (showModelPicker && fetchedModels.isNotEmpty()) {
        ModelPickerDialog(
            models = fetchedModels,
            onDismiss = { showModelPicker = false },
            onSelect = { model ->
                selectedModel = model
                showModelPicker = false
            }
        )
    }
}

@Composable
private fun ModelPickerDialog(
    models: List<FetchedModel>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.select_model), color = AGIPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 400.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(models) { model ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(model.id) },
                        colors = CardDefaults.cardColors(containerColor = AGISurface),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            model.id,
                            modifier = Modifier.padding(12.dp),
                            fontSize = 14.sp,
                            color = AGIText
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = AGITextSecondary)
            }
        }
    )
}
