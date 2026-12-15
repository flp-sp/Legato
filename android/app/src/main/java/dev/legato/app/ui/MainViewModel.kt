package dev.legato.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.legato.app.data.local.TrackEntity
import dev.legato.app.data.sync.SyncCheckResult
import dev.legato.app.data.sync.SyncProgress
import dev.legato.app.data.sync.SyncRepository
import dev.legato.app.player.PlayerRepository
import dev.legato.app.player.PlayerUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class UiState(
    val checking: Boolean = true,
    val serverConnected: Boolean = false,
    val serverBaseUrl: String? = null,
    val promptSync: Boolean = false,
    val outdated: Boolean = false,
    val syncing: Boolean = false,
    val statusMessage: String = "Verificando conexão com o servidor...",
    val downloadedTracks: List<TrackEntity> = emptyList(),
    val visibleTracks: List<TrackEntity> = emptyList(),
    val playlists: List<String> = listOf("Todas", "Geral"),
    val selectedPlaylist: String = "Todas",
    val pendingCount: Int = 0,
    val askedThisLaunch: Boolean = false,
    val progress: SyncProgress? = null,
    val uploading: Boolean = false,
    val uploadMessage: String? = null,
    val player: PlayerUiState = PlayerUiState()
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SyncRepository(app)
    val playerRepo = PlayerRepository(app)
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var lastCheck: SyncCheckResult? = null

    init {
        playerRepo.connect()
        viewModelScope.launch {
            playerRepo.state.collect { p -> _ui.value = _ui.value.copy(player = p) }
        }
        viewModelScope.launch {
            while (true) {
                val p = playerRepo.state.value
                if (p.connected && p.isPlaying) _ui.value = _ui.value.copy(player = p)
                delay(500)
            }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(checking = true, statusMessage = "Verificando conexão com o servidor...", progress = null)
            val downloaded = repo.listDownloadedTracks()
            val pendingLocal = repo.pendingDownloadTracks().size
            val result = runCatching { repo.checkServerAndDiff() }.getOrNull()
            lastCheck = result
            val playlists = buildPlaylists(downloaded)
            val visible = filterTracks(downloaded, _ui.value.selectedPlaylist)
            if (result == null) {
                _ui.value = _ui.value.copy(
                    checking = false,
                    serverConnected = false,
                    serverBaseUrl = null,
                    promptSync = false,
                    outdated = pendingLocal > 0,
                    statusMessage = if (pendingLocal > 0) "Servidor não encontrado. Há pendências locais." else "Servidor não encontrado. Modo offline.",
                    downloadedTracks = downloaded,
                    visibleTracks = visible,
                    playlists = playlists,
                    pendingCount = pendingLocal
                )
                return@launch
            }

            val outdated = result.diff.hasChanges
            val shouldAsk = outdated && !_ui.value.askedThisLaunch
            _ui.value = _ui.value.copy(
                checking = false,
                serverConnected = true,
                serverBaseUrl = result.serverBaseUrl,
                promptSync = shouldAsk,
                outdated = outdated,
                statusMessage = if (outdated) "Cliente desatualizado. Sincronização disponível." else "Biblioteca atualizada.",
                downloadedTracks = downloaded,
                visibleTracks = visible,
                playlists = playlists,
                pendingCount = result.diff.newTracks.size + result.diff.changedTracks.size
            )
        }
    }

    fun declineSyncForThisLaunch() {
        _ui.value = _ui.value.copy(
            promptSync = false,
            askedThisLaunch = true,
            statusMessage = if (_ui.value.outdated) "Cliente desatualizado (sync adiada nesta abertura)." else _ui.value.statusMessage
        )
    }

    fun confirmSync() {
        val result = lastCheck ?: return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(promptSync = false, askedThisLaunch = true, syncing = true, statusMessage = "Sincronizando...", progress = null)
            runCatching {
                repo.performSync(result) { progress ->
                    _ui.value = _ui.value.copy(progress = progress, statusMessage = progressLabel(progress))
                }
                repo.listDownloadedTracks() to repo.pendingDownloadTracks().size
            }.onSuccess { (downloaded, pending) ->
                val playlists = buildPlaylists(downloaded)
                _ui.value = _ui.value.copy(
                    syncing = false,
                    outdated = pending > 0,
                    statusMessage = if (pending > 0) "Sync parcial: $pending item(ns) pendente(s)." else "Sincronização concluída.",
                    downloadedTracks = downloaded,
                    visibleTracks = filterTracks(downloaded, _ui.value.selectedPlaylist),
                    playlists = playlists,
                    pendingCount = pending,
                    progress = null
                )
            }.onFailure {
                val downloaded = repo.listDownloadedTracks()
                val pending = repo.pendingDownloadTracks().size
                _ui.value = _ui.value.copy(
                    syncing = false,
                    outdated = pending > 0,
                    downloadedTracks = downloaded,
                    visibleTracks = filterTracks(downloaded, _ui.value.selectedPlaylist),
                    playlists = buildPlaylists(downloaded),
                    pendingCount = pending,
                    statusMessage = "Falha na sincronização: ${it.message ?: "erro desconhecido"}",
                    progress = null
                )
            }
        }
    }

    fun selectPlaylist(playlist: String) {
        _ui.value = _ui.value.copy(
            selectedPlaylist = playlist,
            visibleTracks = filterTracks(_ui.value.downloadedTracks, playlist)
        )
    }

    fun playTrack(index: Int) {
        val tracks = _ui.value.visibleTracks
        playerRepo.playTracks(tracks, index)
    }

    fun playAllShuffled() {
        playerRepo.playShuffled(_ui.value.visibleTracks)
    }

    fun upload(uri: Uri, playlist: String) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(uploading = true, uploadMessage = "Enviando música...")
            runCatching { repo.uploadAudio(uri, playlist) }
                .onSuccess {
                    _ui.value = _ui.value.copy(uploading = false, uploadMessage = "Upload concluído. Sincronize para baixar no dispositivo.")
                    refresh()
                }
                .onFailure {
                    _ui.value = _ui.value.copy(uploading = false, uploadMessage = "Falha no upload: ${it.message ?: "erro desconhecido"}")
                }
        }
    }

    fun clearUploadMessage() { _ui.value = _ui.value.copy(uploadMessage = null) }

    override fun onCleared() {
        playerRepo.release()
        super.onCleared()
    }

    private fun buildPlaylists(tracks: List<TrackEntity>): List<String> {
        val names = tracks.map { it.playlistName.ifBlank { "Geral" } }.distinct().sorted()
        return listOf("Todas") + if (names.isEmpty()) listOf("Geral") else names
    }

    private fun filterTracks(tracks: List<TrackEntity>, playlist: String): List<TrackEntity> {
        return if (playlist == "Todas") tracks else tracks.filter { it.playlistName == playlist }
    }

    private fun progressLabel(p: SyncProgress): String {
        val base = when {
            p.total > 0 -> "${p.phase} (${p.current}/${p.total})"
            else -> p.phase
        }
        val track = p.trackTitle?.let { " - $it" }.orEmpty()
        return base + track
    }
}
