package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_settings")

class UserPreferencesRepository(private val context: Context) {

    private object PreferencesKeys {
        val SELECTED_LANGUAGE = stringPreferencesKey("selected_language_code")
        val RECOGNITION_ENGINE = stringPreferencesKey("recognition_engine")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val AUTO_PUNCTUATION = booleanPreferencesKey("auto_punctuation")
        val HIGH_QUALITY_AUDIO = booleanPreferencesKey("high_quality_audio")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SECURITY_PIN = stringPreferencesKey("security_pin")
        val OFFLINE_PACKS_INITIALIZED = booleanPreferencesKey("offline_packs_initialized")
    }

    val selectedLanguage: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.SELECTED_LANGUAGE] ?: "en-US"
    }

    val recognitionEngine: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.RECOGNITION_ENGINE] ?: "ON_DEVICE_RECOGNIZER"
    }

    val biometricLock: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.BIOMETRIC_LOCK] ?: false
    }

    val autoPunctuation: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.AUTO_PUNCTUATION] ?: true
    }

    val highQualityAudio: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.HIGH_QUALITY_AUDIO] ?: true
    }

    val themeMode: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.THEME_MODE] ?: "system"
    }

    val securityPin: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.SECURITY_PIN]
    }

    suspend fun setLanguage(code: String) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.SELECTED_LANGUAGE] = code
        }
    }

    suspend fun setRecognitionEngine(engine: String) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.RECOGNITION_ENGINE] = engine
        }
    }

    suspend fun setBiometricLock(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.BIOMETRIC_LOCK] = enabled
        }
    }

    suspend fun setAutoPunctuation(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.AUTO_PUNCTUATION] = enabled
        }
    }

    suspend fun setHighQualityAudio(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.HIGH_QUALITY_AUDIO] = enabled
        }
    }

    suspend fun setThemeMode(mode: String) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.THEME_MODE] = mode
        }
    }

    suspend fun setSecurityPin(pin: String?) {
        context.dataStore.edit { prefs ->
            if (pin != null) {
                prefs[PreferencesKeys.SECURITY_PIN] = pin
            } else {
                prefs.remove(PreferencesKeys.SECURITY_PIN)
            }
        }
    }
}
