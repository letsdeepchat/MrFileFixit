package com.mrfilefixit.feature.files.manager

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.mrfilefixit.core.ui.components.IconBadge
import com.mrfilefixit.core.ui.components.PrimaryActionButton
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.files.R
import kotlinx.coroutines.launch

/** The Safe Folder's door: choose a PIN the first time, then unlock with it or with fingerprint / face unlock. */
@Composable
internal fun SafeLock(state: ManagerUiState, viewModel: FileManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var useBiometric by rememberSaveable { mutableStateOf(false) }
    val canBiometric = Biometrics.available(context)
    val promptTitle = stringResource(R.string.files_safe)
    val unlockWithBiometric = {
        Biometrics.prompt(context, promptTitle, onSuccess = viewModel::unlockedSafe)
    }
    LaunchedEffect(state.safeHasPin) {
        if (state.safeHasPin && canBiometric && viewModel.biometricEnabled()) unlockWithBiometric()
    }
    ToolScaffold(title = stringResource(R.string.files_safe), onBack = { viewModel.back() }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = Dimens.CardMaxWidth)
                    .verticalScroll(rememberScrollState())
                    .padding(Dimens.ScreenPadding)
                    .testTag("files_safe_lock"),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            ) {
                SectionCard(Modifier.fillMaxWidth()) {
                    IconBadge(Icons.Filled.Lock)
                    Text(
                        stringResource(if (state.safeHasPin) R.string.files_safe_unlock else R.string.files_safe_setup),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.files_safe_about),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PinField(pin, R.string.files_pin, Modifier.testTag("files_pin")) { pin = it }
                    if (!state.safeHasPin) {
                        PinField(confirm, R.string.files_pin_confirm, Modifier.testTag("files_pin_confirm")) {
                            confirm = it
                        }
                        if (canBiometric) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = Dimens.MinTouchTarget)
                                    .toggleable(useBiometric, role = Role.Switch) { useBiometric = it },
                            ) {
                                Text(stringResource(R.string.files_safe_biometric), modifier = Modifier.weight(1f))
                                Switch(checked = useBiometric, onCheckedChange = null)
                            }
                        }
                        PrimaryActionButton(
                            text = stringResource(R.string.files_safe_create),
                            enabled = PinHasher.isValid(pin) && pin == confirm,
                            onClick = {
                                viewModel.setBiometric(useBiometric)
                                viewModel.setSafePin(pin)
                                pin = ""
                                confirm = ""
                            },
                            modifier = Modifier.testTag("files_safe_create"),
                        )
                    } else {
                        PrimaryActionButton(
                            text = stringResource(R.string.files_safe_open),
                            enabled = PinHasher.isValid(pin),
                            onClick = {
                                viewModel.unlockSafe(pin)
                                pin = ""
                            },
                            modifier = Modifier.testTag("files_safe_open"),
                        )
                        if (canBiometric) {
                            OutlinedButton(
                                onClick = { scope.launch { unlockWithBiometric() } },
                                modifier = Modifier.fillMaxWidth().heightIn(min = Dimens.MinTouchTarget),
                            ) {
                                Icon(Icons.Filled.Fingerprint, contentDescription = null)
                                Text(stringResource(R.string.files_safe_use_biometric))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinField(value: String, label: Int, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(MAX_PIN)) },
        label = { Text(stringResource(label)) },
        supportingText = { Text(stringResource(R.string.files_pin_rule)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = modifier.fillMaxWidth(),
    )
}

/** The phone's own fingerprint or face unlock (Android 10+), with the PIN always there as the other way in. */
internal object Biometrics {
    fun available(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val manager = context.getSystemService(BiometricManager::class.java) ?: return false
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun prompt(context: Context, title: String, onSuccess: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val prompt = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButton(context.getString(R.string.files_safe_use_pin), context.mainExecutor) { _, _ -> }
            .build()
        prompt.authenticate(
            CancellationSignal(),
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onSuccess()
            },
        )
    }
}

private const val MAX_PIN = 8
