package dev.legato.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import dev.legato.app.ui.MainViewModel

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* sem bloqueio no MVP */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureNotificationPermission()
        setContent {
            MaterialTheme {
                LegatoScreen(vm)
            }
        }
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegatoScreen(vm: MainViewModel) {
    val state by vm.ui.collectAsState()
    val player = state.player
    var showUploadDialog by remember { mutableStateOf(false) }
    var uploadPlaylist by remember { mutableStateOf("Geral") }
    var pendingUploadUri by remember { mutableStateOf<Uri?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingUploadUri = uri
            showUploadDialog = true
        }
    }

    if (state.promptSync) {
        AlertDialog(
            onDismissRequest = { vm.declineSyncForThisLaunch() },
            title = { Text("Sincronizar com o servidor?") },
            text = { Text("Servidor encontrado (${state.serverBaseUrl ?: ""}). Deseja sincronizar agora? Esta pergunta aparece uma vez por inicialização.") },
            confirmButton = { Button(onClick = { vm.confirmSync() }) { Text("Sincronizar") } },
            dismissButton = { TextButton(onClick = { vm.declineSyncForThisLaunch() }) { Text("Agora não") } }
        )
    }

    if (showUploadDialog && pendingUploadUri != null) {
        AlertDialog(
            onDismissRequest = { showUploadDialog = false; pendingUploadUri = null },
            title = { Text("Enviar música") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Informe a playlist de destino (padrão: Geral).")
                    OutlinedTextField(
                        value = uploadPlaylist,
                        onValueChange = { uploadPlaylist = it },
                        label = { Text("Playlist") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val uri = pendingUploadUri
                    if (uri != null) vm.upload(uri, uploadPlaylist)
                    showUploadDialog = false
                    pendingUploadUri = null
                }) { Text("Enviar") }
            },
            dismissButton = {
                TextButton(onClick = { showUploadDialog = false; pendingUploadUri = null }) { Text("Cancelar") }
            }
        )
    }

    state.uploadMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { vm.clearUploadMessage() },
            title = { Text("Upload") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { vm.clearUploadMessage() }) { Text("OK") } }
        )
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Legato") }) }) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Status", style = MaterialTheme.typography.titleMedium)
                    Text(state.statusMessage)
                    if (state.outdated) Text("Aviso: cliente desatualizado.", color = MaterialTheme.colorScheme.error)
                    if (state.pendingCount > 0) Text("Pendências de download/sync: ${state.pendingCount}")
                    if (state.syncing) {
                        val p = state.progress
                        if (p != null && p.total > 0) {
                            LinearProgressIndicator(progress = { (p.current.toFloat() / p.total.toFloat()).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                            val bytes = if (p.totalBytes > 0) " (${p.bytesRead / 1024} KB / ${p.totalBytes / 1024} KB)" else ""
                            Text("${p.phase}: ${p.current}/${p.total}$bytes")
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.refresh() }, enabled = !state.checking && !state.syncing) { Text("Verificar conexão") }
                        OutlinedButton(onClick = { vm.playAllShuffled() }, enabled = state.visibleTracks.isNotEmpty()) { Text("Aleatório") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }, enabled = !state.uploading) {
                            Text(if (state.uploading) "Enviando..." else "Enviar música")
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tocando agora", style = MaterialTheme.typography.titleMedium)
                    Text(player.title.ifBlank { "Nada tocando" })
                    Text(player.artist.ifBlank { "Selecione uma música baixada" }, style = MaterialTheme.typography.bodyMedium)

                    var seeking by remember { mutableStateOf(false) }
                    var seekPos by remember { mutableFloatStateOf(0f) }
                    val duration = player.durationMs.coerceAtLeast(0L)
                    val position = if (seeking) seekPos.toLong() else player.positionMs.coerceAtLeast(0L)
                    Slider(
                        value = position.toFloat(),
                        onValueChange = { seeking = true; seekPos = it },
                        onValueChangeFinished = { seeking = false; vm.playerRepo.seekTo(seekPos.toLong()) },
                        valueRange = 0f..(duration.toFloat().coerceAtLeast(1f)),
                        enabled = duration > 0
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatMs(position))
                        Text(formatMs(duration))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.playerRepo.previous() }) { Text("Anterior") }
                        Button(onClick = { vm.playerRepo.togglePlayPause() }) { Text(if (player.isPlaying) "Pausar" else "Tocar") }
                        OutlinedButton(onClick = { vm.playerRepo.next() }) { Text("Próxima") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.playerRepo.cycleRepeatMode() }) { Text(repeatLabel(player.repeatMode)) }
                        OutlinedButton(onClick = { vm.playerRepo.toggleShuffle() }) { Text(if (player.shuffleEnabled) "Shuffle: ON" else "Shuffle: OFF") }
                    }
                }
            }

            Text("Músicas baixadas (offline)", style = MaterialTheme.typography.titleMedium)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.playlists.forEach { pl ->
                    FilterChip(
                        selected = state.selectedPlaylist == pl,
                        onClick = { vm.selectPlaylist(pl) },
                        label = { Text(pl) }
                    )
                }
            }

            if (state.visibleTracks.isEmpty()) {
                Text("Nenhuma música baixada localmente para esta seleção. O cliente só toca músicas baixadas.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(state.visibleTracks, key = { _, t -> t.id }) { index, track ->
                        val playing = player.currentMediaId == track.id
                        Card(modifier = Modifier.fillMaxWidth().clickable { vm.playTrack(index) }) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text((if (playing) "▶ " else "") + track.title, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    listOf(track.artist.ifBlank { "Artista desconhecido" }, track.album.ifBlank { "Álbum desconhecido" }).joinToString(" • "),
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

private fun formatMs(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}

private fun repeatLabel(mode: Int): String = when (mode) {
    Player.REPEAT_MODE_ALL -> "Loop: Playlist"
    Player.REPEAT_MODE_ONE -> "Loop: Música"
    else -> "Loop: Off"
}
