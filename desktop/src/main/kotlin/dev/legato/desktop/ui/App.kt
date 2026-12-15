package dev.legato.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.legato.desktop.data.Track
import dev.legato.desktop.data.displayTitle
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

private sealed class Screen {
    data object Home : Screen()
    data object Player : Screen()
}

@Composable
fun LegatoDesktopApp() {
    val scope = rememberCoroutineScope()
    val app = remember { AppState(scope) }
    val ui by app.ui.collectAsState()

    LaunchedEffect(Unit) { app.start() }
    DisposableEffect(Unit) { onDispose { app.release() } }

    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var selectedPlaylist by remember { mutableStateOf("Geral") }
    var showUploadDialog by remember { mutableStateOf(false) }
    var configTarget by remember { mutableStateOf<Track?>(null) }
    var deleteTarget by remember { mutableStateOf<Track?>(null) }
    var moveTarget by remember { mutableStateOf<Track?>(null) }

    // Garante seleção válida (Geral por padrão)
    LaunchedEffect(ui.playlists) {
        if (ui.playlists.none { it.name == selectedPlaylist }) {
            selectedPlaylist = ui.playlists.firstOrNull { it.name == "Geral" }?.name
                ?: ui.playlists.firstOrNull()?.name
                ?: "Geral"
        }
    }

    LegatoTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    val showMini = ui.player.currentTrackId != null && screen !is Screen.Player
                    if (showMini) {
                        MiniPlayerBar(
                            state = ui,
                            onOpenPlayer = { screen = Screen.Player },
                            onTogglePlayPause = { app.player.togglePlayPause() },
                            onPrevious = { app.player.previous() },
                            onNext = { app.player.next() },
                            onToggleShuffle = { app.player.toggleShuffle() },
                            onCycleRepeat = { app.player.cycleRepeatMode() },
                            onVolumeChange = { app.setVolume(it) }
                        )
                    }
                }
            ) { padding ->
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                    when (screen) {
                        is Screen.Home -> HomeScreen(
                            state = ui,
                            selectedPlaylist = selectedPlaylist,
                            tracks = app.tracksForPlaylist(selectedPlaylist),
                            onSelectPlaylist = { selectedPlaylist = it },
                            onRefresh = app::refresh,
                            onSyncNow = app::syncNow,
                            onUploadClick = { showUploadDialog = true },
                            onPlay = { app.playPlaylist(selectedPlaylist, shuffle = false) },
                            onShuffle = { app.playPlaylist(selectedPlaylist, shuffle = true) },
                            onTrackClick = { index -> app.playTrackInPlaylist(selectedPlaylist, index) },
                            onConfigureTrack = { configTarget = it }
                        )

                        is Screen.Player -> PlayerScreen(
                            state = ui,
                            onBack = { screen = Screen.Home },
                            onPlayPause = { app.player.togglePlayPause() },
                            onPrevious = { app.player.previous() },
                            onNext = { app.player.next() },
                            onSeek = { app.player.seekTo(it) },
                            onToggleShuffle = { app.player.toggleShuffle() },
                            onCycleRepeat = { app.player.cycleRepeatMode() },
                            onVolumeChange = { app.setVolume(it) }
                        )
                    }
                }
            }
        }
    }

    if (ui.promptSync) {
        SyncPromptDialog(
            server = ui.serverBaseUrl,
            pendingCount = ui.pendingCount,
            onConfirm = app::confirmSync,
            onDismiss = app::declineSyncForThisLaunch
        )
    }

    if (ui.uploadMessage != null) {
        MessageDialog(title = "Upload", message = ui.uploadMessage ?: "", onDismiss = app::clearUploadMessage)
    }
    if (ui.trackChangeMessage != null) {
        MessageDialog(title = "Gerenciar música", message = ui.trackChangeMessage ?: "", onDismiss = app::clearTrackChangeMessage)
    }
    if (ui.player.error != null) {
        MessageDialog(title = "Reprodução", message = ui.player.error ?: "", onDismiss = app::clearPlayerError)
    }

    if (showUploadDialog) {
        UploadDialog(
            playlists = ui.playlists.map { it.name },
            uploading = ui.uploading,
            onDismiss = { if (!ui.uploading) showUploadDialog = false },
            onPickAndUpload = { playlist ->
                val files = pickAudioFiles() ?: return@UploadDialog
                if (files.isNotEmpty()) {
                    showUploadDialog = false
                    app.uploadFiles(files, playlist)
                }
            }
        )
    }

    if (configTarget != null) {
        val track = configTarget!!
        TrackConfigDialog(
            track = track,
            onDismiss = { configTarget = null },
            onDelete = { configTarget = null; deleteTarget = track },
            onMove = { configTarget = null; moveTarget = track }
        )
    }

    if (deleteTarget != null) {
        val track = deleteTarget!!
        DeleteConfirmDialog(
            track = track,
            busy = ui.trackChanging || ui.syncing,
            onDismiss = { if (!ui.trackChanging) deleteTarget = null },
            onConfirm = { app.deleteTrack(track.id); deleteTarget = null }
        )
    }

    if (moveTarget != null) {
        val track = moveTarget!!
        ChangePlaylistDialog(
            track = track,
            playlists = ui.playlists.map { it.name },
            busy = ui.trackChanging || ui.syncing,
            onDismiss = { if (!ui.trackChanging) moveTarget = null },
            onConfirm = { playlist -> app.moveTrack(track.id, playlist); moveTarget = null }
        )
    }
}

@Composable
private fun SyncPromptDialog(server: String?, pendingCount: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sincronizar com o servidor?") },
        text = { Text("Servidor encontrado (${server ?: ""}). Deseja sincronizar agora?${if (pendingCount > 0) " ($pendingCount item(ns))" else ""}\n\nEsta pergunta aparece uma vez por inicialização.") },
        confirmButton = { Button(onClick = onConfirm) { Text("Sincronizar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Agora não") } }
    )
}

@Composable
private fun MessageDialog(title: String, message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UploadDialog(
    playlists: List<String>,
    uploading: Boolean,
    onDismiss: () -> Unit,
    onPickAndUpload: (String) -> Unit
) {
    val options = (listOf("Geral") + playlists).filter { it.isNotBlank() }.distinct()
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf("Geral") }
    var creatingNew by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enviar música") },
        text = {
            Column {
                Text("Escolha a playlist de destino. Depois selecione uma ou mais músicas.")
                Spacer(modifier = Modifier.height(12.dp))
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (!uploading) expanded = it }) {
                    OutlinedTextField(
                        value = selected,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Playlist") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        options.forEach { name ->
                            DropdownMenuItem(
                                text = { Text(name) },
                                onClick = { selected = name; creatingNew = false; expanded = false }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Criar nova playlist…") },
                            onClick = { creatingNew = true; selected = "Criar nova playlist…"; expanded = false }
                        )
                    }
                }
                if (creatingNew) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("Nome da nova playlist") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (uploading) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = if (creatingNew) newPlaylistName.trim().ifBlank { "Geral" } else selected
                    onPickAndUpload(target)
                },
                enabled = !uploading
            ) { Text(if (uploading) "Enviando..." else "Selecionar arquivos") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !uploading) { Text("Cancelar") } }
    )
}

@Composable
private fun TrackConfigDialog(track: Track, onDismiss: () -> Unit, onDelete: () -> Unit, onMove: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(track.displayTitle(), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        text = { Text("Escolha o que deseja fazer com esta música.") },
        confirmButton = { TextButton(onClick = onMove) { Text("Mudar playlist") } },
        dismissButton = {
            androidx.compose.foundation.layout.Row {
                TextButton(onClick = onDelete) { Text("Deletar") }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
}

@Composable
private fun DeleteConfirmDialog(track: Track, busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Apagar música?") },
        text = {
            Column {
                Text("\"${track.displayTitle()}\" será removida do servidor e do dispositivo após a sincronização.")
                if (busy) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { Button(onClick = onConfirm, enabled = !busy) { Text(if (busy) "Apagando..." else "Apagar") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChangePlaylistDialog(
    track: Track,
    playlists: List<String>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val options = (listOf("Geral") + playlists).filter { it.isNotBlank() }.distinct()
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(track.playlistName.ifBlank { "Geral" }) }
    var creatingNew by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Mudar playlist") },
        text = {
            Column {
                Text("Música: ${track.displayTitle()}")
                Spacer(modifier = Modifier.height(12.dp))
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (!busy) expanded = it }) {
                    OutlinedTextField(
                        value = selected,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Playlist") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = !busy).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        options.forEach { name ->
                            DropdownMenuItem(text = { Text(name) }, onClick = { selected = name; creatingNew = false; expanded = false })
                        }
                        DropdownMenuItem(text = { Text("Criar nova playlist…") }, onClick = { creatingNew = true; selected = "Criar nova playlist…"; expanded = false })
                    }
                }
                if (creatingNew) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(value = newPlaylistName, onValueChange = { newPlaylistName = it }, label = { Text("Nome da nova playlist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (busy) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = if (creatingNew) newPlaylistName.trim().ifBlank { "Geral" } else selected
                    onConfirm(target)
                },
                enabled = !busy
            ) { Text(if (busy) "Salvando..." else "Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") } }
    )
}

private fun pickAudioFiles(): List<File>? {
    val os = System.getProperty("os.name").lowercase()
    return when {
        os.contains("linux") -> pickAudioFilesLinux() ?: pickAudioFilesSwing()
        else -> pickAudioFilesSwing()
    }
}

private fun pickAudioFilesLinux(): List<File>? {
    // Tenta explorador nativo do Linux (zenity/kdialog)
    val zenity = runCatching {
        val proc = ProcessBuilder(
            "zenity", "--file-selection", "--multiple",
            "--separator=\n",
            "--title=Selecione músicas",
            "--file-filter=Áudio | *.mp3 *.flac *.m4a *.ogg *.opus *.wav",
            "--file-filter=Todos os arquivos | *"
        ).start()
        val out = proc.inputStream.bufferedReader().readText().trim()
        val err = proc.errorStream.bufferedReader().readText().trim()
        val code = proc.waitFor()
        if (code == 0) {
            out.lines().map { it.trim() }.filter { it.isNotBlank() }.map { File(it) }.filter { it.exists() }
        } else {
            // código != 0 normalmente é cancelamento; se zenity não rodou de verdade, lança para fallback
            val combined = (err + out).lowercase()
            if (combined.contains("not found") || combined.contains("no such file")) error("zenity indisponível")
            emptyList()
        }
    }.getOrNull()
    if (zenity != null) return zenity.ifEmpty { null }

    val kdialog = runCatching {
        val proc = ProcessBuilder(
            "kdialog", "--getopenfilename", System.getProperty("user.home"),
            "Audio (*.mp3 *.flac *.m4a *.ogg *.opus *.wav)", "--multiple", "--title", "Selecione músicas"
        ).start()
        val out = proc.inputStream.bufferedReader().readText().trim()
        val err = proc.errorStream.bufferedReader().readText().trim()
        val code = proc.waitFor()
        if (code == 0) {
            out.split('\n').map { it.trim() }.filter { it.isNotBlank() }.map { File(it) }.filter { it.exists() }
        } else {
            val combined = (err + out).lowercase()
            if (combined.contains("not found") || combined.contains("no such file")) error("kdialog indisponível")
            emptyList()
        }
    }.getOrNull()
    if (kdialog != null) return kdialog.ifEmpty { null }
    return null
}

private fun pickAudioFilesSwing(): List<File>? {
    return runCatching {
        runCatching { javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName()) }
        val chooser = javax.swing.JFileChooser().apply {
            dialogTitle = "Selecione músicas"
            isMultiSelectionEnabled = true
            fileSelectionMode = javax.swing.JFileChooser.FILES_ONLY
            fileFilter = javax.swing.filechooser.FileNameExtensionFilter(
                "Áudio (*.mp3, *.flac, *.m4a, *.ogg, *.opus, *.wav)",
                "mp3", "flac", "m4a", "ogg", "opus", "wav"
            )
        }
        val result = chooser.showOpenDialog(null)
        if (result != javax.swing.JFileChooser.APPROVE_OPTION) return@runCatching null
        val files = chooser.selectedFiles?.toList().orEmpty()
        if (files.isEmpty()) null else files
    }.getOrNull()
}
