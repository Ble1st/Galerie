package de.ble1st.galerie.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebDavSettingsScreen(viewModel: WebDavSettingsViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    var passwordVisible by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun withCleartextGuard(action: () -> Unit) {
        if (state.isCleartext && !state.cleartextConfirmed) {
            pendingAction = action
        } else {
            action()
        }
    }

    pendingAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            icon = { Icon(Icons.Filled.Warning, contentDescription = null) },
            title = { Text("Unverschlüsselte Verbindung") },
            text = {
                Text(
                    "Diese Adresse beginnt mit http:// statt https:// – Benutzername und Passwort " +
                        "würden unverschlüsselt übers Netz gehen. Das ist nur für einen selbstgehosteten " +
                        "Server im eigenen, vertrauenswürdigen WLAN vertretbar. Trotzdem fortfahren?",
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.confirmCleartext()
                    pendingAction = null
                    action()
                }) { Text("Verstanden, fortfahren") }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingAction = null }) { Text("Abbrechen") }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("WebDAV-Einstellungen") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                "Zugangsdaten werden nur auf diesem Gerät gespeichert; das Passwort liegt " +
                    "verschlüsselt über den Android-Keystore ab, niemals im Klartext.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 16.dp),
            )

            OutlinedTextField(
                value = state.serverUrl,
                onValueChange = viewModel::updateServerUrl,
                label = { Text("Server-Adresse (https://...)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.username,
                onValueChange = viewModel::updateUsername,
                label = { Text("Benutzername") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            OutlinedTextField(
                value = state.password,
                onValueChange = viewModel::updatePassword,
                label = { Text("Passwort") },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (passwordVisible) "Passwort verbergen" else "Passwort anzeigen",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            OutlinedTextField(
                value = state.remoteFolder,
                onValueChange = viewModel::updateRemoteFolder,
                label = { Text("Zielordner auf dem Server") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.padding(end = 12.dp)) {
                    Text("Standort vor Upload entfernen", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Entfernt GPS-Tags aus dem EXIF-Header von Fotos, bevor sie hochgeladen werden.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = state.stripLocationOnUpload, onCheckedChange = viewModel::updateStripLocation)
            }

            Row(modifier = Modifier.padding(top = 20.dp)) {
                OutlinedButton(onClick = { withCleartextGuard(viewModel::testConnection) }, enabled = !state.testing) {
                    Text(if (state.testing) "Teste…" else "Verbindung testen")
                }
                Button(
                    onClick = { withCleartextGuard(viewModel::save) },
                    modifier = Modifier.padding(start = 12.dp),
                ) { Text("Speichern") }
            }

            state.testResult?.let {
                Text(it, modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium)
            }
            if (state.saved) {
                Text(
                    "Gespeichert.",
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
