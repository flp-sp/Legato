package dev.legato.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.legato.desktop.data.Track
import dev.legato.desktop.data.displayTitle
import dev.legato.desktop.player.RepeatMode
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlin.math.max

@Composable
fun LegatoDesktopApp() {
    val scope = rememberCoroutineScope()
    val app = remember { AppState(scope) }
    val ui by app.ui.collectAsState()

    LaunchedEffect(Unit) { app.start() }
    DisposableEffect(Unit) { onDispose { app.release() } }

    var selectedPlaylist by remember { mutableStateOf("Geral") }
    var showUploadDialog by remember { mutableStateOf(false) }
    var moveTarget by remember { mutableStateOf<Track?>(null) }
    var deleteTarget by remember { mutableStateOf<Track?>(null) }

    // mantém seleção válida
    LaunchedEffect(ui.playlists) {
        if (ui.playlists.none { it.name == selectedPlaylist }) {
            selectedPlaylist = ui.playlists.firstOrNull()?.name ?: "Geral"
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF7DD3FC), secondary = Color(0xFFA7F3D0))) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize()) {
                Header(ui = ui, onRefresh = app::refresh, onSync = app::syncNow)

                if (ui.uploadMessage != null) {
                    InfoBanner(text = ui.uploadMessage ?: "", onDismiss = app::clearUploadMessage)
                }
                if (ui.trackChangeMessage != null) {
                    InfoBanner(text = ui.trackChangeMessage ?: "", onDismiss = app::clearTrackChangeMessage)
                }
                if (ui.player.error != null) {
                    InfoBanner(text = ui.player.error ?: "", onDismiss = app::clearPlayerError)
                }

                HorizontalDivider()

                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    PlaylistPane(
                        playlists = ui.playlists.map { it.name to it.trackCount },
                        selected = selectedPlaylist,
                        onSelect = { selectedPlaylist = it },
                        modifier = Modifier.width(260.dp).fillMaxHeight()
                    )
                    HorizontalDivider(modifier = Modifier.fillMaxHeight().width(1.dp))
                    TrackPane(
                        playlistName = selectedPlaylist,
                        tracks = app.tracksForPlaylist(selectedPlaylist),
                        canManage = ui.canManageServerActions,
                        canUpload = ui.canUpload,
                        onPlay = { idx -> app.playTrackInPlaylist(selectedPlaylist, idx) },
                        onPlayAll = { app.playPlaylist(selectedPlaylist, shuffle = false) },
                        onShuffle = { app.playPlaylist(selectedPlaylist, shuffle = true) },
                        onUpload = { showUploadDialog = true },
                        onDelete = { deleteTarget = it },
                        onMove = { moveTarget = it },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }

                HorizontalDivider()
                PlayerBar(
                    ui = ui,
                    onPrev = app.player::previous,
                    onToggle = app.player::togglePlayPause,
                    onNext = app.player::next,
                    onSeek = app.player::seekTo,
                    onCycleRepeat = app.player::cycleRepeatMode,
                    onToggleShuffle = app.player::toggleShuffle
                )
            }
        }
    }

    if (ui.promptSync) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Servidor encontrado") },
            text = { Text("Cliente desatualizado. Deseja sincronizar agora? (${ui.pendingCount} item(ns))") },
            confirmButton = { Button(onClick = app::confirmSync) { Text("Sincronizar") } },
            dismissButton = { TextButton(onClick = app::declineSyncForThisLaunch) { Text("Agora não") } }
        )
    }

    if (showUploadDialog) {
        UploadDialog(
            defaultPlaylist = selectedPlaylist,
            playlists = ui.playlists.map { it.name },
            onDismiss = { showUploadDialog = false },
            onPickAndUpload = { playlist ->
                showUploadDialog = false
                val files = pickAudioFiles() ?: return@UploadDialog
                if (files.isNotEmpty()) app.uploadFiles(files, playlist)
            }
        )
    }

    if (moveTarget != null) {
        val track = moveTarget!!
        MoveDialog(
            track = track,
            onDismiss = { moveTarget = null },
            onConfirm = { newPlaylist ->
                moveTarget = null
                app.moveTrack(track.id, newPlaylist)
            }
        )
    }

    if (deleteTarget != null) {
        val track = deleteTarget!!
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Apagar música") },
            text = { Text("Apagar \"${track.displayTitle()}\" do servidor e sincronizar?") },
            confirmButton = { Button(onClick = { deleteTarget = null; app.deleteTrack(track.id) }) { Text("Apagar") } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun Header(ui: UiState, onRefresh: () -> Unit, onSync: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Legato", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                val conn = when {
                    ui.checking -> "Verificando servidor..."
                    ui.serverConnected -> "Servidor: ${ui.serverBaseUrl}"
                    else -> "Servidor não encontrado (offline)"
                }
                Text(conn, style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = onRefresh, enabled = !ui.checking && !ui.syncing) { Text("Atualizar") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onSync, enabled = ui.serverConnected && !ui.syncing && !ui.checking) { Text("Sincronizar") }
        }
        Spacer(Modifier.height(8.dp))
        Text(ui.statusMessage, style = MaterialTheme.typography.bodyMedium)
        if (ui.progress != null) {
            val p = ui.progress
            val detail = buildString {
                append(p.phase)
                if (p.total > 0) append(" (${p.current}/${p.total})")
                p.trackTitle?.let { append(" - $it") }
            }
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        if (ui.pendingCount > 0 && !ui.syncing) {
            Text("Pendências: ${ui.pendingCount}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
private fun InfoBanner(text: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = onDismiss) { Text("OK") }
    }
}

@Composable
private fun PlaylistPane(
    playlists: List<Pair<String, Int>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(12.dp)) {
        Text("Playlists", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(playlists) { _, (name, count) ->
                    val isSel = name == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                            .clickable { onSelect(name) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(name, modifier = Modifier.weight(1f), fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal)
                        Text("$count", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(listState), modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
private fun TrackPane(
    playlistName: String,
    tracks: List<Track>,
    canManage: Boolean,
    canUpload: Boolean,
    onPlay: (Int) -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onUpload: () -> Unit,
    onDelete: (Track) -> Unit,
    onMove: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(playlistName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("${tracks.size} música(s) baixada(s)", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = onPlayAll, enabled = tracks.isNotEmpty()) { Text("Tocar") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onShuffle, enabled = tracks.isNotEmpty()) { Text("Aleatório") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onUpload, enabled = canUpload) { Text("Adicionar") }
        }
        Spacer(Modifier.height(8.dp))
        if (!canManage && !canUpload) {
            Text(
                "Gerenciamento e upload liberam quando o servidor é descoberto e a sincronização é confirmada nesta abertura.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
            Spacer(Modifier.height(6.dp))
        }
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(tracks, key = { _, t -> t.id }) { index, track ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onPlay(index) }.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.displayTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" • ")
                            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { onMove(track) }, enabled = canManage) { Text("Mover") }
                        TextButton(onClick = { onDelete(track) }, enabled = canManage) { Text("Apagar") }
                    }
                    HorizontalDivider()
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(listState), modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
private fun PlayerBar(
    ui: UiState,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit
) {
    val p = ui.player
    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(p.title.ifBlank { "Nada tocando" }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.artist.ifBlank { " " }, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(onClick = onToggleShuffle) { Text(if (p.shuffleEnabled) "Aleatório: ON" else "Aleatório: OFF") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onCycleRepeat) {
                val label = when (p.repeatMode) {
                    RepeatMode.OFF -> "Loop: OFF"
                    RepeatMode.ALL -> "Loop: fila"
                    RepeatMode.ONE -> "Loop: 1"
                }
                Text(label)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(formatMs(p.positionMs), style = MaterialTheme.typography.bodySmall)
            Slider(
                value = if (p.durationMs > 0) p.positionMs.toFloat() / p.durationMs.toFloat() else 0f,
                onValueChange = { frac -> if (p.durationMs > 0) onSeek((frac * p.durationMs).toLong()) },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                enabled = p.durationMs > 0
            )
            Text(formatMs(p.durationMs), style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onPrev) { Text("Anterior") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onToggle) { Text(if (p.isPlaying) "Pausar" else "Tocar") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onNext) { Text("Próxima") }
        }
    }
}

@Composable
private fun UploadDialog(
    defaultPlaylist: String,
    playlists: List<String>,
    onDismiss: () -> Unit,
    onPickAndUpload: (String) -> Unit
) {
    var playlist by remember { mutableStateOf(defaultPlaylist.ifBlank { "Geral" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adicionar músicas") },
        text = {
            Column {
                Text("Escolha a playlist de destino (padrão: Geral) e selecione os arquivos.")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = playlist, onValueChange = { playlist = it }, label = { Text("Playlist") }, singleLine = true)
                if (playlists.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Existentes: ${playlists.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { Button(onClick = { onPickAndUpload(playlist.ifBlank { "Geral" }) }) { Text("Selecionar arquivos") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun MoveDialog(track: Track, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var playlist by remember { mutableStateOf(track.playlistName.ifBlank { "Geral" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mover música") },
        text = {
            Column {
                Text("Nova playlist para \"${track.displayTitle()}\"")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = playlist, onValueChange = { playlist = it }, label = { Text("Playlist") }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = { onConfirm(playlist) }) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

private fun pickAudioFiles(): List<File>? {
    return runCatching {
        val dialog = FileDialog(null as Frame?, "Selecione músicas", FileDialog.LOAD)
        dialog.isMultipleMode = true
        dialog.setFilenameFilter { _, name ->
            val n = name.lowercase()
            n.endsWith(".mp3") || n.endsWith(".flac") || n.endsWith(".m4a") || n.endsWith(".ogg") || n.endsWith(".opus") || n.endsWith(".wav")
        }
        dialog.isVisible = true
        val files = dialog.files?.toList().orEmpty()
        if (files.isEmpty()) null else files
    }.getOrNull()
}

private fun formatMs(ms: Long): String {
    val total = max(0L, ms) / 1000
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}
