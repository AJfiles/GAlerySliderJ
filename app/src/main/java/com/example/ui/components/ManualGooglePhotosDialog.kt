package com.example.ui.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.auth.GoogleSignInHelper
import com.example.ui.theme.ElectricBlueCloud
import com.example.ui.theme.EmeraldKeep
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.launch

@Composable
fun ManualGooglePhotosDialog(
    isRenewal: Boolean = false,
    onDismiss: () -> Unit,
    onDirectOAuthToken: suspend (token: String) -> Result<Unit>,
    onValidateManualToken: suspend (rawToken: String) -> Result<Unit>,
    onAuthorizedSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var manualTokenInput by remember { mutableStateOf("") }
    var showTokenPlain by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val oauthResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            scope.launch {
                isBusy = true
                errorMessage = null
                val saveRes = runCatching {
                    val authResult = Identity.getAuthorizationClient(context)
                        .getAuthorizationResultFromIntent(result.data)
                    val token = authResult.accessToken
                    if (token.isNullOrBlank()) {
                        Result.failure(IllegalStateException("Google no devolvió un token de acceso."))
                    } else {
                        onDirectOAuthToken(token)
                    }
                }.getOrElse { Result.failure(it) }

                isBusy = false
                saveRes.onSuccess {
                    onAuthorizedSuccess()
                }.onFailure { err ->
                    errorMessage = err.localizedMessage ?: "No se pudo completar la autorización OAuth."
                }
            }
        } else {
            isBusy = false
            errorMessage = "Autorización cancelada. Puedes usar la entrada manual de token."
        }
    }

    Dialog(onDismissRequest = { if (!isBusy) onDismiss() }) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                .testTag("manual_gp_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = ElectricBlueCloud.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            tint = ElectricBlueCloud,
                            modifier = Modifier.padding(9.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isRenewal) "Renovar Google Fotos" else "Plan B · Google Fotos Manual",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Sin Firebase · Calidad original (=d / =dv)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = "Conecta directamente tu biblioteca de Google Fotos usando OAuth sin Firebase o pegando un token Bearer OAuth 2.0 válido.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = EmeraldKeep,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "El token se guarda cifrado localmente con AES-256-GCM y expira automáticamente.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_gp_error_banner")
                    ) {
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Method 1: Direct OAuth without Firebase
                Button(
                    onClick = {
                        val activity = context as? Activity
                        if (activity == null) {
                            errorMessage = "Se requiere Activity para lanzar OAuth directo. Usa el token manual."
                            return@Button
                        }
                        scope.launch {
                            isBusy = true
                            errorMessage = null
                            try {
                                val authResult = GoogleSignInHelper.authorizeGooglePhotosPicker(activity)
                                if (authResult.hasResolution()) {
                                    val sender = authResult.pendingIntent?.intentSender
                                    if (sender != null) {
                                        oauthResolutionLauncher.launch(
                                            IntentSenderRequest.Builder(sender).build()
                                        )
                                    } else {
                                        isBusy = false
                                        errorMessage = "No se pudo abrir el diálogo OAuth de Google."
                                    }
                                } else {
                                    val token = authResult.accessToken
                                    if (token.isNullOrBlank()) {
                                        isBusy = false
                                        errorMessage = "Google no devolvió un token OAuth."
                                    } else {
                                        val saved = onDirectOAuthToken(token)
                                        isBusy = false
                                        saved.onSuccess {
                                            onAuthorizedSuccess()
                                        }.onFailure { err ->
                                            errorMessage = err.localizedMessage ?: "Error al guardar token OAuth."
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                isBusy = false
                                errorMessage = e.localizedMessage
                                    ?: "OAuth directo no disponible en este dispositivo. Usa el token manual."
                            }
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlueCloud,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("manual_gp_oauth_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = "Autorizar con Google (OAuth directo)",
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f))
                    Text(
                        text = "o token manual",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f))
                }

                // Method 2: Manual Bearer Token
                OutlinedTextField(
                    value = manualTokenInput,
                    onValueChange = {
                        manualTokenInput = it
                        if (errorMessage != null) errorMessage = null
                    },
                    label = { Text("Token OAuth 2.0 (Bearer)") },
                    placeholder = { Text("ya29.a0... o Bearer ya29...") },
                    leadingIcon = {
                        Icon(Icons.Outlined.Key, contentDescription = null)
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { showTokenPlain = !showTokenPlain },
                            modifier = Modifier.testTag("manual_gp_toggle_visibility")
                        ) {
                            Icon(
                                imageVector = if (showTokenPlain) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showTokenPlain) "Ocultar token" else "Mostrar token"
                            )
                        }
                    },
                    visualTransformation = if (showTokenPlain) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_gp_token_input")
                )

                Text(
                    text = "Requiere alcance photospicker.mediaitems.readonly. Validamos el token directamente con Google antes de cifrarlo.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            isBusy = true
                            errorMessage = null
                            val res = onValidateManualToken(manualTokenInput)
                            isBusy = false
                            res.onSuccess {
                                manualTokenInput = ""
                                onAuthorizedSuccess()
                            }.onFailure { err ->
                                errorMessage = err.localizedMessage ?: "El token ingresado no es válido."
                            }
                        }
                    },
                    enabled = !isBusy && manualTokenInput.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("manual_gp_validate_button")
                ) {
                    Text("Validar y conectar token")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("manual_gp_cancel_button")
                    ) {
                        Text("Cancelar")
                    }
                }
            }
        }
    }
}
