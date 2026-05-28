package ai.frankenai.nativeapp

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

val Context.agiDataStore by preferencesDataStore(name = "agi_settings")
