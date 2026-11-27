package com.example.data.remote

import com.example.core.crypto.CryptoVault
import com.example.data.preferences.UserPreferencesStore
import com.example.data.preferences.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface PhotosTokenState {
    data object Unconfigured : PhotosTokenState
    data class Valid(
        val source: String,
        val expiresAtMs: Long,
        val accountHint: String = ""
    ) : PhotosTokenState

    data class Expired(
        val previousSource: String,
        val accountHint: String = ""
    ) : PhotosTokenState
}

data class ValidatedTokenInfo(
    val cleanToken: String,
    val expiresAtMs: Long,
    val accountHint: String,
    val scope: String
)

class GooglePhotosTokenManager(
    private val prefsStore: UserPreferencesStore,
    private val httpClient: OkHttpClient = defaultClient(),
    private val tokenInfoUrl: String = DEFAULT_TOKEN_INFO_URL
) {

    fun normalizeBearerToken(raw: String): String {
        var trimmed = raw.trim()
        if (trimmed.startsWith("Bearer ", ignoreCase = true)) {
            trimmed = trimmed.substring(7).trim()
        }
        return trimmed
    }

    fun isSyntacticallyValidToken(token: String): Boolean {
        return token.length >= 20 && token.none { it.isWhitespace() || it.isISOControl() }
    }

    suspend fun validateTokenWithGoogle(
        rawToken: String,
        nowMs: Long = System.currentTimeMillis()
    ): Result<ValidatedTokenInfo> = withContext(Dispatchers.IO) {
        val cleanToken = normalizeBearerToken(rawToken)
        if (!isSyntacticallyValidToken(cleanToken)) {
            return@withContext Result.failure(
                IllegalArgumentException("Formato de token inválido. Pega un token OAuth Bearer válido sin espacios.")
            )
        }

        try {
            // Send token via POST form body (never in URL query parameters) to prevent URL logging leaks.
            val formBody = FormBody.Builder()
                .add("access_token", cleanToken)
                .build()
            val request = Request.Builder()
                .url(tokenInfoUrl)
                .post(formBody)
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val message = if (resp.code == 400 || resp.code == 401) {
                        "Token expirado o rechazado por Google. Genera uno nuevo."
                    } else {
                        "Error al validar token con Google (HTTP ${resp.code})."
                    }
                    return@withContext Result.failure(IllegalStateException(message))
                }

                val json = JSONObject(body.ifBlank { "{}" })
                val scope = json.optString("scope", "")
                if (scope.isNotBlank() &&
                    !scope.contains("photospicker", ignoreCase = true) &&
                    !scope.contains("photoslibrary", ignoreCase = true)
                ) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "El token no incluye permisos de Google Fotos (photospicker.mediaitems.readonly)."
                        )
                    )
                }

                val expiresInSec = json.optString("expires_in", "").toLongOrNull()
                    ?: json.optLong("expires_in", -1L).takeIf { it >= 0L }
                val expEpochSec = json.optString("exp", "").toLongOrNull()
                    ?: json.optLong("exp", -1L).takeIf { it > 0L }

                val expiresAtMs = when {
                    expiresInSec != null -> {
                        if (expiresInSec <= 0L) {
                            return@withContext Result.failure(
                                IllegalStateException("El token ingresado ya expiró.")
                            )
                        }
                        nowMs + (expiresInSec * 1000L)
                    }
                    expEpochSec != null -> {
                        val ms = expEpochSec * 1000L
                        if (ms <= nowMs) {
                            return@withContext Result.failure(
                                IllegalStateException("El token ingresado ya expiró.")
                            )
                        }
                        ms
                    }
                    else -> nowMs + DEFAULT_OAUTH_TTL_MS
                }

                val emailHint = json.optString("email", "")
                Result.success(
                    ValidatedTokenInfo(
                        cleanToken = cleanToken,
                        expiresAtMs = expiresAtMs,
                        accountHint = emailHint,
                        scope = scope
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.localizedMessage ?: "No se pudo verificar el token con Google."
                )
            )
        }
    }

    suspend fun validateAndSaveManualToken(
        rawToken: String,
        nowMs: Long = System.currentTimeMillis()
    ): Result<ValidatedTokenInfo> {
        val result = validateTokenWithGoogle(rawToken, nowMs)
        result.onSuccess { info ->
            saveEncryptedToken(
                cleanToken = info.cleanToken,
                expiresAtMs = info.expiresAtMs,
                source = SOURCE_MANUAL_BEARER,
                accountHint = info.accountHint
            )
        }
        return result
    }

    suspend fun saveDirectOAuthToken(
        rawToken: String,
        accountHint: String = "",
        expiresInSec: Long = DEFAULT_OAUTH_TTL_SEC,
        nowMs: Long = System.currentTimeMillis()
    ): Result<Unit> {
        val cleanToken = normalizeBearerToken(rawToken)
        if (!isSyntacticallyValidToken(cleanToken)) {
            return Result.failure(
                IllegalArgumentException("El token OAuth recibido no es válido.")
            )
        }
        val ttlMs = expiresInSec.coerceAtLeast(120L) * 1000L
        saveEncryptedToken(
            cleanToken = cleanToken,
            expiresAtMs = nowMs + ttlMs,
            source = SOURCE_DIRECT_OAUTH,
            accountHint = accountHint
        )
        return Result.success(Unit)
    }

    private suspend fun saveEncryptedToken(
        cleanToken: String,
        expiresAtMs: Long,
        source: String,
        accountHint: String
    ) {
        val salt = prefsStore.getOrCreateSalt()
        val encrypted = CryptoVault.encryptLocalSecret(cleanToken, salt)
        prefsStore.saveEncryptedPhotosToken(
            encryptedToken = encrypted,
            expiresAtMs = expiresAtMs,
            source = source,
            accountHint = accountHint
        )
    }

    fun evaluateState(
        settings: UserSettings,
        nowMs: Long = System.currentTimeMillis()
    ): PhotosTokenState {
        if (settings.encryptedPhotosToken.isBlank()) {
            return if (settings.manualPhotosModeEnabled) {
                PhotosTokenState.Expired(
                    previousSource = settings.photosTokenSource,
                    accountHint = settings.photosTokenEmailHint
                )
            } else {
                PhotosTokenState.Unconfigured
            }
        }
        val expiredByTime = settings.photosTokenExpiresAtMs > 0L &&
            nowMs + EXPIRY_SKEW_BUFFER_MS >= settings.photosTokenExpiresAtMs
        if (expiredByTime) {
            return PhotosTokenState.Expired(
                previousSource = settings.photosTokenSource,
                accountHint = settings.photosTokenEmailHint
            )
        }
        val decrypted = CryptoVault.decryptLocalSecret(
            payload = settings.encryptedPhotosToken,
            fallbackSaltBase64 = settings.vaultSaltBase64
        )
        if (decrypted.isNullOrBlank()) {
            return PhotosTokenState.Expired(
                previousSource = settings.photosTokenSource,
                accountHint = settings.photosTokenEmailHint
            )
        }
        return PhotosTokenState.Valid(
            source = settings.photosTokenSource.ifBlank { SOURCE_DIRECT_OAUTH },
            expiresAtMs = settings.photosTokenExpiresAtMs,
            accountHint = settings.photosTokenEmailHint
        )
    }

    fun decryptTokenIfValid(
        settings: UserSettings,
        nowMs: Long = System.currentTimeMillis()
    ): String? {
        if (evaluateState(settings, nowMs) !is PhotosTokenState.Valid) return null
        return CryptoVault.decryptLocalSecret(
            payload = settings.encryptedPhotosToken,
            fallbackSaltBase64 = settings.vaultSaltBase64
        )
    }

    suspend fun getUsableAccessToken(nowMs: Long = System.currentTimeMillis()): String? {
        val current = prefsStore.settingsFlow.first()
        if (current.encryptedPhotosToken.isBlank()) return null

        val expiredByTime = current.photosTokenExpiresAtMs > 0L &&
            nowMs + EXPIRY_SKEW_BUFFER_MS >= current.photosTokenExpiresAtMs
        if (expiredByTime) {
            prefsStore.clearPhotosToken(disableManualMode = false)
            return null
        }

        val decrypted = CryptoVault.decryptLocalSecret(
            payload = current.encryptedPhotosToken,
            fallbackSaltBase64 = current.vaultSaltBase64
        )
        if (decrypted.isNullOrBlank()) {
            prefsStore.clearPhotosToken(disableManualMode = false)
            return null
        }
        return decrypted
    }

    suspend fun handleUnauthorizedHttp401() {
        prefsStore.clearPhotosToken(disableManualMode = false)
    }

    suspend fun disconnectToken() {
        prefsStore.clearPhotosToken(disableManualMode = true)
    }

    companion object {
        const val SOURCE_DIRECT_OAUTH = "OAUTH_DIRECT"
        const val SOURCE_MANUAL_BEARER = "MANUAL_TOKEN"
        private const val DEFAULT_TOKEN_INFO_URL = "https://oauth2.googleapis.com/tokeninfo"
        private const val DEFAULT_OAUTH_TTL_SEC = 3500L
        private const val DEFAULT_OAUTH_TTL_MS = DEFAULT_OAUTH_TTL_SEC * 1000L
        private const val EXPIRY_SKEW_BUFFER_MS = 60_000L

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
