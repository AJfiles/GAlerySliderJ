package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.crypto.CryptoVault
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "kuro_gallery_prefs")

enum class PerformanceMode(val label: String, val thumbSizePx: Int, val prefetchItems: Int) {
    BATTERY_SAVER("Ahorro de Batería", 240, 8),
    BALANCED("Equilibrado", 360, 16),
    HIGH_PERFORMANCE("Alto Rendimiento", 520, 28)
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.OLED_DARK,
    val performanceMode: PerformanceMode = PerformanceMode.BALANCED,
    val autoSyncWifiOnly: Boolean = false,
    val encryptionEnabled: Boolean = true,
    val localOnlyMode: Boolean = false,
    val hasPromptedMediaAccess: Boolean = false,
    val hasSeenSliderIntro: Boolean = false,
    val manualPhotosModeEnabled: Boolean = false,
    val encryptedPhotosToken: String = "",
    val photosTokenExpiresAtMs: Long = 0L,
    val photosTokenSource: String = "",
    val photosTokenEmailHint: String = "",
    val savedTreeUris: Set<String> = emptySet(),
    val vaultSaltBase64: String = "",
    val lastSyncEpochMs: Long = 0L
)

class UserPreferencesStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PERFORMANCE_MODE = stringPreferencesKey("performance_mode")
        val AUTO_SYNC_WIFI_ONLY = booleanPreferencesKey("auto_sync_wifi_only")
        val ENCRYPTION_ENABLED = booleanPreferencesKey("encryption_enabled")
        val LOCAL_ONLY_MODE = booleanPreferencesKey("local_only_mode")
        val HAS_PROMPTED_MEDIA_ACCESS = booleanPreferencesKey("has_prompted_media_access")
        val HAS_SEEN_SLIDER_INTRO = booleanPreferencesKey("has_seen_slider_intro")
        val MANUAL_PHOTOS_MODE = booleanPreferencesKey("manual_photos_mode")
        val ENCRYPTED_PHOTOS_TOKEN = stringPreferencesKey("encrypted_photos_token")
        val PHOTOS_TOKEN_EXPIRES_MS = longPreferencesKey("photos_token_expires_ms")
        val PHOTOS_TOKEN_SOURCE = stringPreferencesKey("photos_token_source")
        val PHOTOS_TOKEN_EMAIL_HINT = stringPreferencesKey("photos_token_email_hint")
        val SAVED_TREE_URIS = stringSetPreferencesKey("saved_tree_uris")
        val VAULT_SALT = stringPreferencesKey("vault_salt")
        val LAST_SYNC_MS = longPreferencesKey("last_sync_ms")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val theme = ThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: ThemeMode.OLED_DARK
        val perf = PerformanceMode.entries.firstOrNull { it.name == prefs[Keys.PERFORMANCE_MODE] }
            ?: PerformanceMode.BALANCED
        UserSettings(
            themeMode = theme,
            performanceMode = perf,
            autoSyncWifiOnly = prefs[Keys.AUTO_SYNC_WIFI_ONLY] ?: false,
            encryptionEnabled = prefs[Keys.ENCRYPTION_ENABLED] ?: true,
            localOnlyMode = prefs[Keys.LOCAL_ONLY_MODE] ?: false,
            hasPromptedMediaAccess = prefs[Keys.HAS_PROMPTED_MEDIA_ACCESS] ?: false,
            hasSeenSliderIntro = prefs[Keys.HAS_SEEN_SLIDER_INTRO] ?: false,
            manualPhotosModeEnabled = prefs[Keys.MANUAL_PHOTOS_MODE] ?: false,
            encryptedPhotosToken = prefs[Keys.ENCRYPTED_PHOTOS_TOKEN] ?: "",
            photosTokenExpiresAtMs = prefs[Keys.PHOTOS_TOKEN_EXPIRES_MS] ?: 0L,
            photosTokenSource = prefs[Keys.PHOTOS_TOKEN_SOURCE] ?: "",
            photosTokenEmailHint = prefs[Keys.PHOTOS_TOKEN_EMAIL_HINT] ?: "",
            savedTreeUris = prefs[Keys.SAVED_TREE_URIS] ?: emptySet(),
            vaultSaltBase64 = prefs[Keys.VAULT_SALT] ?: "",
            lastSyncEpochMs = prefs[Keys.LAST_SYNC_MS] ?: 0L
        )
    }

    suspend fun getOrCreateSalt(): String {
        val current = context.dataStore.data.first()[Keys.VAULT_SALT]
        if (!current.isNullOrBlank()) return current
        val generated = CryptoVault.generateSaltBase64()
        context.dataStore.edit { it[Keys.VAULT_SALT] = generated }
        return generated
    }

    suspend fun setVaultSalt(salt: String) {
        if (salt.isBlank()) return
        context.dataStore.edit { it[Keys.VAULT_SALT] = salt }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setPerformanceMode(mode: PerformanceMode) {
        context.dataStore.edit { it[Keys.PERFORMANCE_MODE] = mode.name }
    }

    suspend fun setAutoSyncWifiOnly(wifiOnly: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SYNC_WIFI_ONLY] = wifiOnly }
    }

    suspend fun setEncryptionEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENCRYPTION_ENABLED] = enabled }
    }

    suspend fun setLocalOnlyMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LOCAL_ONLY_MODE] = enabled }
    }

    suspend fun setHasPromptedMediaAccess(prompted: Boolean) {
        context.dataStore.edit { it[Keys.HAS_PROMPTED_MEDIA_ACCESS] = prompted }
    }

    suspend fun setHasSeenSliderIntro(seen: Boolean) {
        context.dataStore.edit { it[Keys.HAS_SEEN_SLIDER_INTRO] = seen }
    }

    suspend fun addTreeUri(uri: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SAVED_TREE_URIS] ?: emptySet()
            prefs[Keys.SAVED_TREE_URIS] = current + uri
        }
    }

    suspend fun removeTreeUri(uri: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SAVED_TREE_URIS] ?: emptySet()
            prefs[Keys.SAVED_TREE_URIS] = current - uri
        }
    }

    suspend fun setLastSyncMs(epochMs: Long) {
        context.dataStore.edit { it[Keys.LAST_SYNC_MS] = epochMs }
    }

    suspend fun setManualPhotosModeEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MANUAL_PHOTOS_MODE] = enabled }
    }

    suspend fun saveEncryptedPhotosToken(
        encryptedToken: String,
        expiresAtMs: Long,
        source: String,
        accountHint: String
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ENCRYPTED_PHOTOS_TOKEN] = encryptedToken
            prefs[Keys.PHOTOS_TOKEN_EXPIRES_MS] = expiresAtMs
            prefs[Keys.PHOTOS_TOKEN_SOURCE] = source
            prefs[Keys.PHOTOS_TOKEN_EMAIL_HINT] = accountHint
            prefs[Keys.MANUAL_PHOTOS_MODE] = true
        }
    }

    suspend fun clearPhotosToken(disableManualMode: Boolean = true) {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.ENCRYPTED_PHOTOS_TOKEN)
            prefs.remove(Keys.PHOTOS_TOKEN_EXPIRES_MS)
            prefs.remove(Keys.PHOTOS_TOKEN_EMAIL_HINT)
            if (disableManualMode) {
                prefs.remove(Keys.PHOTOS_TOKEN_SOURCE)
                prefs[Keys.MANUAL_PHOTOS_MODE] = false
            }
        }
    }
}
