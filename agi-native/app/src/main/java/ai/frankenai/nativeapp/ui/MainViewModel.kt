package ai.frankenai.nativeapp.ui

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ai.frankenai.nativeapp.agiDataStore

class MainViewModel(private val appContext: Context) : ViewModel() {

    private val onboardedKey = booleanPreferencesKey("is_onboarded")
    private val riskAcceptedKey = booleanPreferencesKey("risk_accepted")

    val isOnboarded = appContext.agiDataStore.data
        .map { it[onboardedKey] ?: false }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val isRiskAccepted = appContext.agiDataStore.data
        .map { it[riskAcceptedKey] ?: false }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setOnboarded(value: Boolean) {
        viewModelScope.launch {
            appContext.agiDataStore.edit { it[onboardedKey] = value }
        }
    }

    fun setRiskAccepted(value: Boolean) {
        viewModelScope.launch {
            appContext.agiDataStore.edit { it[riskAcceptedKey] = value }
        }
    }
}
