package dev.legato.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.legato.app.data.local.TrackEntity
import dev.legato.app.data.local.displayTitle
import dev.legato.app.data.remote.TrackChangeRequest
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

data class PlaylistSummary(
    val name: String,
    val trackCount: Int
)

data class UiState(
    val checking: Boolean = true,
    val serverConnected: Boolean = false,
    val serverBaseUrl: String? = null,
    val promptSync: Boolean = false,
    val outdated: Boolean = false,
    val syncing: Boolean = false,
    val statusMessage: String = "Verificando conexão com o servidor...",
    val downloadedTracks: List<TrackEntity> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
    val pendingCount: Int = 0,
    val askedThisLaunch: Boolean = false,
    val progress: SyncProgress? = null,
    val uploading: Boolean = false,
    val uploadMessage: String? = null,
    val player: PlayerUiState = PlayerUiState(),
    val syncConfirmedThisLaunch: Boolean = false,
    val trackChanging: Boolean = false,
    val trackChangeMessage: String? = null
) {
    val canManageServerActions: Boolean
        get() = serverConnected && syncConfirmedThisLaunch && !checking && !syncing && !trackChanging && !uploading

    val canUpload: Boolean
        get() = serverConnected && syncConfirmedThisLaunch && !checking && !syncing && !trackChanging && !uploading
}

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
            if (result == null) {
                _ui.value = _ui.value.copy(
                    checking = false,
                    serverConnected = false,
                    serverBaseUrl = null,
                    promptSync = false,
                    outdated = pendingLocal > 0,
                    statusMessage = if (pendingLocal > 0) "Servidor não encontrado. Há pendências locais." else "Servidor não encontrado. Modo offline.",
                    downloadedTracks = downloaded,
                    playlists = playlists,
                    pendingCount = pendingLocal
                )
                return@launch
            }

            val outdated = result.diff.hasChanges
            val shouldAsk = outdated && !_ui.value.askedThisLaunch
            // Sem diferenças, não há sincronização a confirmar: os controles são liberados.
            // Com diferenças ainda não respondidas, a confirmação é exigida novamente.
            val confirmedThisLaunch = if (shouldAsk) false else (_ui.value.syncConfirmedThisLaunch || !outdated)
            _ui.value = _ui.value.copy(
                checking = false,
                serverConnected = true,
                serverBaseUrl = result.serverBaseUrl,
                syncConfirmedThisLaunch = confirmedThisLaunch,
                promptSync = shouldAsk,
                outdated = outdated,
                statusMessage = if (outdated) "Cliente desatualizado. Sincronização disponível." else "Biblioteca atualizada.",
                downloadedTracks = downloaded,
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
            _ui.value = _ui.value.copy(
                promptSync = false,
                askedThisLaunch = true,
                syncConfirmedThisLaunch = true,
                syncing = true,
                statusMessage = "Sincronizando...",
                progress = null
            )
            runCatching {
                repo.performSync(result) { progress ->
                    _ui.value = _ui.value.copy(progress = progress, statusMessage = progressLabel(progress))
                }
                repo.listDownloadedTracks() to repo.pendingDownloadTracks().size
            }.onSuccess { (downloaded, pending) ->
                _ui.value = _ui.value.copy(
                    syncing = false,
                    outdated = pending > 0,
                    statusMessage = if (pending > 0) "Sync parcial: $pending item(ns) pendente(s)." else "Sincronização concluída.",
                    downloadedTracks = downloaded,
                    playlists = buildPlaylists(downloaded),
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
                    playlists = buildPlaylists(downloaded),
                    pendingCount = pending,
                    statusMessage = "Falha na sincronização: ${it.message ?: "erro desconhecido"}",
                    progress = null
                )
            }
        }
    }

    fun syncNow() {
        if (lastCheck != null) {
            confirmSync()
        } else {
            refresh()
        }
    }

    fun tracksForPlaylist(name: String): List<TrackEntity> {
        return _ui.value.downloadedTracks.filter { it.playlistName == name }
    }

    fun playTrackInPlaylist(playlistName: String, index: Int) {
        val tracks = tracksForPlaylist(playlistName)
        if (index !in tracks.indices) return
        playerRepo.playTracks(tracks, index)
    }

    fun playPlaylist(playlistName: String, shuffle: Boolean) {
        val tracks = tracksForPlaylist(playlistName)
        if (tracks.isEmpty()) return
        if (shuffle) playerRepo.playShuffled(tracks) else playerRepo.playTracks(tracks, 0)
    }

    fun uploadMany(uris: List<Uri>, playlist: String) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(uploading = true, statusMessage = "Enviando músicas...")
            var ok = 0
            val failures = mutableListOf<String>()
            for ((index, uri) in uris.withIndex()) {
                _ui.value = _ui.value.copy(statusMessage = "Enviando ${index + 1}/${uris.size}...")
                runCatching { repo.uploadAudio(uri, playlist) }
                    .onSuccess { ok++ }
                    .onFailure { e -> failures += (e.message ?: "erro desconhecido") }
            }
            val msg = buildString {
                append("Upload concluído: $ok/${uris.size} enviada(s).")
                if (failures.isNotEmpty()) {
                    append(" Falhas: ${failures.size}.")
                    append(" ${failures.first()}")
                } else {
                    append(" Sincronize para baixar no dispositivo.")
                }
            }
            _ui.value = _ui.value.copy(uploading = false, uploadMessage = msg)
            refresh()
        }
    }

    fun clearUploadMessage() { _ui.value = _ui.value.copy(uploadMessage = null) }

    fun deleteTrack(trackId: String) {
        applyTrackChange(TrackChangeRequest(trackId = trackId, operation = "delete"))
    }

    fun moveTrack(trackId: String, playlistName: String) {
        applyTrackChange(
            TrackChangeRequest(
                trackId = trackId,
                operation = "move",
                playlistName = playlistName.trim().ifBlank { "Geral" }
            )
        )
    }

    private fun applyTrackChange(change: TrackChangeRequest) {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(
                trackChanging = true,
                syncing = true,
                statusMessage = "Salvando alteração...",
                progress = null
            )
            var savedOnServer = false
            runCatching {
                val result = repo.applyTrackChange(change)
                savedOnServer = true
                val freshCheck = repo.checkServerAndDiff() ?: error("Servidor não encontrado ao sincronizar")
                val removedIds = freshCheck.diff.removedTracks.map { it.id }.toSet()
                repo.performSync(freshCheck) { progress ->
                    _ui.value = _ui.value.copy(progress = progress, statusMessage = progressLabel(progress))
                }
                Pair(removedIds, result.warning)
            }.onSuccess { (removedIds, warning) ->
                val downloaded = repo.listDownloadedTracks()
                val pending = repo.pendingDownloadTracks().size
                _ui.value = _ui.value.copy(
                    trackChanging = false,
                    syncing = false,
                    syncConfirmedThisLaunch = true,
                    outdated = pending > 0,
                    statusMessage = if (pending > 0) {
                        "Alteração salva. Sync parcial: $pending item(ns) pendente(s)."
                    } else {
                        "Alteração salva e sincronizada."
                    },
                    downloadedTracks = downloaded,
                    playlists = buildPlaylists(downloaded),
                    pendingCount = pending,
                    progress = null,
                    trackChangeMessage = if (warning.isNullOrBlank()) {
                        "Alteração salva e sincronizada."
                    } else {
                        "Alteração salva, mas o servidor avisou: $warning"
                    }
                )
                playerRepo.removeTracksFromQueue(removedIds)
            }.onFailure { error ->
                val downloaded = runCatching { repo.listDownloadedTracks() }.getOrDefault(_ui.value.downloadedTracks)
                val pending = runCatching { repo.pendingDownloadTracks().size }.getOrDefault(_ui.value.pendingCount)
                val detail = error.message ?: "erro desconhecido"
                val message = if (savedOnServer) {
                    "Alteração salva no servidor, mas a sincronização falhou: $detail"
                } else {
                    "Não foi possível salvar a alteração (nenhuma mudança aplicada): $detail"
                }
                _ui.value = _ui.value.copy(
                    trackChanging = false,
                    syncing = false,
                    outdated = pending > 0,
                    downloadedTracks = downloaded,
                    playlists = buildPlaylists(downloaded),
                    pendingCount = pending,
                    statusMessage = message,
                    trackChangeMessage = message,
                    progress = null
                )
            }
        }
    }

    fun clearTrackChangeMessage() { _ui.value = _ui.value.copy(trackChangeMessage = null) }

    override fun onCleared() {
        playerRepo.release()
        super.onCleared()
    }

    private fun buildPlaylists(tracks: List<TrackEntity>): List<PlaylistSummary> {
        val grouped = tracks.groupBy { it.playlistName.ifBlank { "Geral" } }
        val names = (grouped.keys + "Geral").distinct().sortedWith(compareBy({ it != "Geral" }, { it.lowercase() }))
        return names.map { name -> PlaylistSummary(name = name, trackCount = grouped[name]?.size ?: 0) }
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
