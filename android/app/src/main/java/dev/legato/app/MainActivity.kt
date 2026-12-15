package dev.legato.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.legato.app.ui.MainViewModel

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                LegatoScreen(vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegatoScreen(vm: MainViewModel) {
    val state by vm.ui.collectAsState()

    if (state.promptSync) {
        AlertDialog(
            onDismissRequest = { vm.declineSyncForThisLaunch() },
            title = { Text("Sincronizar com o servidor?") },
            text = {
                Text("Servidor encontrado (${state.serverBaseUrl ?: ""}). Deseja sincronizar agora? Esta pergunta aparece uma vez por inicialização.")
            },
            confirmButton = {
                Button(onClick = { vm.confirmSync() }) { Text("Sincronizar") }
            },
            dismissButton = {
                TextButton(onClick = { vm.declineSyncForThisLaunch() }) { Text("Agora não") }
            }
        )
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Legato") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Status", style = MaterialTheme.typography.titleMedium)
                    Text(state.statusMessage)
                    if (state.outdated) {
                        Text("Aviso: cliente desatualizado.", color = MaterialTheme.colorScheme.error)
                    }
                    if (state.pendingCount > 0) {
                        Text("Pendências de download/sync: ${state.pendingCount}")
                    }
                    if (state.syncing) {
                        val p = state.progress
                        if (p != null && p.total > 0) {
                            LinearProgressIndicator(
                                progress = { (p.current.toFloat() / p.total.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            val bytes = if (p.totalBytes > 0) " (${p.bytesRead / 1024} KB / ${p.totalBytes / 1024} KB)" else ""
                            Text("${p.phase}: ${p.current}/${p.total}$bytes")
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.refresh() }, enabled = !state.checking && !state.syncing) {
                            Text("Verificar conexão")
                        }
                    }
                }
            }

            Text("Músicas baixadas (offline)", style = MaterialTheme.typography.titleMedium)
            if (state.downloadedTracks.isEmpty()) {
                Text("Nenhuma música baixada localmente. O cliente só toca músicas baixadas.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.downloadedTracks, key = { it.id }) { track ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(track.title, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    listOf(track.artist.ifBlank { "Artista desconhecido" }, track.album.ifBlank { "Álbum desconhecido" })
                                        .joinToString(" • "),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(track.playlistName, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
