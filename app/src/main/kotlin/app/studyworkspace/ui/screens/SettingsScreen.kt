package app.studyworkspace.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.studyworkspace.data.AppViewModel
import app.studyworkspace.data.UiState

/**
 * Provider settings: name, base URL, API key, model id. The key goes to the Android
 * Keystore. Before the first request the student sees what is sent and where.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: UiState, vm: AppViewModel, onBack: () -> Unit) {
    val p = state.saved.provider
    var name by rememberSaveable { mutableStateOf(p?.name ?: "OpenCode Go") }
    var baseUrl by rememberSaveable { mutableStateOf(p?.baseUrl ?: "https://opencode.ai/inference/go") }
    var chatPath by rememberSaveable { mutableStateOf(p?.chatPath ?: "/v1/chat/completions") }
    var modelId by rememberSaveable { mutableStateOf(p?.modelId ?: "") }
    var jsonMode by rememberSaveable { mutableStateOf(p?.jsonMode ?: false) }
    var key by rememberSaveable { mutableStateOf("") }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Settings") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
        )
    }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Model provider", style = MaterialTheme.typography.titleMedium)
            Text("Now using: ${state.modelLabel}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(baseUrl, { baseUrl = it }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                chatPath, { chatPath = it }, label = { Text("Chat path") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Confirm the exact path in your provider's console.") },
            )
            OutlinedTextField(modelId, { modelId = it }, label = { Text("Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                key, { key = it }, label = { Text(if (p != null) "API key (leave empty to keep the saved one)" else "API key") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ask for JSON output (if the model supports it)", modifier = Modifier.weight(1f))
                Switch(checked = jsonMode, onCheckedChange = { jsonMode = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.testConnection(baseUrl, key) }) { Text("Test connection") }
                Button(
                    onClick = { vm.saveProvider(name, baseUrl, chatPath, modelId, jsonMode, key); key = "" },
                    enabled = modelId.isNotBlank() && (key.isNotBlank() || p != null),
                ) { Text("Save") }
            }
            state.connectionTest?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (p != null) TextButton(onClick = vm::removeProvider) { Text("Remove provider and key") }

            Text("What is sent", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
            Text(
                "Your materials stay on this device. For each request, only the passages needed (at most six) and your " +
                    "question or explanation go to the provider above, using your own key.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Session records: ${state.saved.sessions.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
