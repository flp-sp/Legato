package dev.legato.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.legato.app.data.local.TrackEntity
import dev.legato.app.data.local.displayTitle
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegatoApp(vm: MainViewModel) {
    val state by vm.ui.collectAsState()
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    var showUploadDialog by remember { mutableStateOf(false) }
    var pendingUploadUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var trackConfigTarget by remember { mutableStateOf<TrackEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<TrackEntity?>(null) }
    var pendingPlaylistChange by remember { mutableStateOf<TrackEntity?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            pendingUploadUris = uris
            showUploadDialog = true
        }
    }

    SyncPromptDialog(state = state, onConfirm = vm::confirmSync, onDismiss = vm::declineSyncForThisLaunch)
    UploadMessageDialog(message = state.uploadMessage, onDismiss = vm::clearUploadMessage)
    TrackChangeMessageDialog(message = state.trackChangeMessage, onDismiss = vm::clearTrackChangeMessage)

    if (trackConfigTarget != null) {
        TrackConfigDialog(
            track = trackConfigTarget!!,
            onDismiss = { trackConfigTarget = null },
            onDeleteClick = {
                pendingDelete = trackConfigTarget
                trackConfigTarget = null
            },
            onChangePlaylistClick = {
                pendingPlaylistChange = trackConfigTarget
                trackConfigTarget = null
            }
        )
    }
    if (pendingDelete != null) {
        DeleteConfirmDialog(
            track = pendingDelete!!,
            busy = state.trackChanging || state.syncing,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete?.let { vm.deleteTrack(it.id) }
                pendingDelete = null
            }
        )
    }
    if (pendingPlaylistChange != null) {
        ChangePlaylistDialog(
            track = pendingPlaylistChange!!,
            playlists = state.playlists.map { it.name },
            busy = state.trackChanging || state.syncing,
            onDismiss = { pendingPlaylistChange = null },
            onConfirm = { name ->
                pendingPlaylistChange?.let { vm.moveTrack(it.id, name) }
                pendingPlaylistChange = null
            }
        )
    }

    if (showUploadDialog && pendingUploadUris.isNotEmpty()) {
        UploadDialog(
            playlists = state.playlists.map { it.name },
            uploading = state.uploading,
            selectedCount = pendingUploadUris.size,
            onDismiss = { showUploadDialog = false; pendingUploadUris = emptyList() },
            onConfirm = { playlist ->
                val uris = pendingUploadUris
                if (uris.isNotEmpty()) vm.uploadMany(uris, playlist)
                showUploadDialog = false
                pendingUploadUris = emptyList()
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            val showMini = state.player.currentMediaId != null && route != "player"
            if (showMini) {
                MiniPlayerBar(
                    title = state.player.title.ifBlank { "Tocando agora" },
                    artist = state.player.artist.ifBlank { "Legato" },
                    isPlaying = state.player.isPlaying,
                    onOpenPlayer = { nav.navigate("player") { launchSingleTop = true } },
                    onTogglePlayPause = { vm.playerRepo.togglePlayPause() },
                    onNext = { vm.playerRepo.next() }
                )
            }
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.padding(padding)
        ) {
            composable("home") {
                HomeScreen(
                    state = state,
                    onRefresh = vm::refresh,
                    onSyncNow = vm::syncNow,
                    onUploadClick = { picker.launch(arrayOf("audio/*")) },
                    onPlaylistClick = { name ->
                        nav.navigate("playlist/${encodeNavArg(name)}")
                    }
                )
            }
            composable(
                route = "playlist/{name}",
                arguments = listOf(navArgument("name") { type = NavType.StringType })
            ) { entry ->
                val name = decodeNavArg(entry.arguments?.getString("name").orEmpty())
                val tracks = state.downloadedTracks.filter { it.playlistName == name }
                PlaylistScreen(
                    name = name,
                    tracks = tracks,
                    currentTrackId = state.player.currentMediaId,
                    isPlaying = state.player.isPlaying,
                    canManage = state.canManageServerActions,
                    onBack = { nav.popBackStack() },
                    onPlay = { vm.playPlaylist(name, shuffle = false) },
                    onShuffle = { vm.playPlaylist(name, shuffle = true) },
                    onTrackClick = { index -> vm.playTrackInPlaylist(name, index) },
                    onConfigureTrack = { track -> trackConfigTarget = track }
                )
            }
            composable("player") {
                PlayerScreen(
                    state = state,
                    onBack = { nav.popBackStack() },
                    onPlayPause = { vm.playerRepo.togglePlayPause() },
                    onPrevious = { vm.playerRepo.previous() },
                    onNext = { vm.playerRepo.next() },
                    onSeek = { vm.playerRepo.seekTo(it) },
                    onToggleShuffle = { vm.playerRepo.toggleShuffle() },
                    onCycleRepeat = { vm.playerRepo.cycleRepeatMode() }
                )
            }
        }
    }
}

@Composable
private fun SyncPromptDialog(state: UiState, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    if (!state.promptSync) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sincronizar com o servidor?") },
        text = { Text("Servidor encontrado (${state.serverBaseUrl ?: ""}). Deseja sincronizar agora? Esta pergunta aparece uma vez por inicialização.") },
        confirmButton = { Button(onClick = onConfirm) { Text("Sincronizar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Agora não") } }
    )
}

@Composable
private fun UploadMessageDialog(message: String?, onDismiss: () -> Unit) {
    if (message == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Upload") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UploadDialog(
    playlists: List<String>,
    uploading: Boolean,
    selectedCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val options = (listOf("Geral") + playlists).filter { it.isNotBlank() }.distinct()
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf("Geral") }
    var creatingNew by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!uploading) onDismiss() },
        title = { Text("Enviar música") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (selectedCount == 1) "1 música selecionada. Escolha a playlist de destino."
                    else "$selectedCount músicas selecionadas. Escolha a playlist de destino."
                )
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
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
                                onClick = {
                                    selected = name
                                    creatingNew = false
                                    expanded = false
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Criar nova playlist…") },
                            onClick = {
                                creatingNew = true
                                expanded = false
                            }
                        )
                    }
                }
                if (creatingNew) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("Nome da nova playlist") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = if (creatingNew) newPlaylistName.trim().ifBlank { "Geral" } else selected
                    onConfirm(target)
                },
                enabled = !uploading
            ) { Text(if (uploading) "Enviando..." else "Enviar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !uploading) { Text("Cancelar") }
        }
    )
}

@Composable
private fun TrackChangeMessageDialog(message: String?, onDismiss: () -> Unit) {
    if (message == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gerenciar música") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } }
    )
}

@Composable
private fun TrackConfigDialog(
    track: TrackEntity,
    onDismiss: () -> Unit,
    onDeleteClick: () -> Unit,
    onChangePlaylistClick: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(track.displayTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = { Text("Escolha o que deseja fazer com esta música.") },
        confirmButton = {
            TextButton(onClick = onChangePlaylistClick) { Text("Mudar playlist") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDeleteClick) { Text("Deletar") }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
}

@Composable
private fun DeleteConfirmDialog(
    track: TrackEntity,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Apagar música?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("\"${track.displayTitle()}\" será removida do servidor e do dispositivo após a sincronização.")
                if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = !busy) {
                Text(if (busy) "Apagando..." else "Apagar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChangePlaylistDialog(
    track: TrackEntity,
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Música: ${track.displayTitle()}")
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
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
                                onClick = {
                                    selected = name
                                    creatingNew = false
                                    expanded = false
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Criar nova playlist…") },
                            onClick = {
                                creatingNew = true
                                expanded = false
                            }
                        )
                    }
                }
                if (creatingNew) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("Nome da nova playlist") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = if (creatingNew) newPlaylistName.trim() else selected
                    if (target.isNotBlank()) onConfirm(target)
                },
                enabled = !busy && (!creatingNew || newPlaylistName.isNotBlank())
            ) {
                Text(if (busy) "Salvando..." else "Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") }
        }
    )
}
