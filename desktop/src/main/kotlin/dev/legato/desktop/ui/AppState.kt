package dev.legato.desktop.ui

import dev.legato.desktop.data.PlaylistSummary
import dev.legato.desktop.data.Store
import dev.legato.desktop.data.SyncCheckResult
import dev.legato.desktop.data.SyncProgress
import dev.legato.desktop.data.SyncRepository
import dev.legato.desktop.data.Track
import dev.legato.desktop.data.TrackChangeRequest
import dev.legato.desktop.data.displayTitle
import dev.legato.desktop.player.DesktopPlayer
import dev.legato.desktop.player.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class UiState(
    val checking: Boolean = true,
    val serverConnected: Boolean = false,
    val serverBaseUrl: String? = null,
    val promptSync: Boolean = false,
    val outdated: Boolean = false,
    val syncing: Boolean = false,
    val statusMessage: String = "Verificando conexão com o servidor...",
    val downloadedTracks: List<Track> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
    val pendingCount: Int = 0,
    val askedThisLaunch: Boolean = false,
    val progress: SyncProgress? = null,
    val uploading: Boolean = false,
    val uploadMessage: String? = null,
    val player: PlayerState = PlayerState(),
    val syncConfirmedThisLaunch: Boolean = false,
    val trackChanging: Boolean = false,
    val trackChangeMessage: String? = null
) {
    val canManageServerActions: Boolean
        get() = serverConnected && syncConfirmedThisLaunch && !checking && !syncing && !trackChanging && !uploading

    val canUpload: Boolean
        get() = serverConnected && syncConfirmedThisLaunch && !checking && !syncing && !trackChanging && !uploading
}

class AppState(
    private val scope: CoroutineScope,
    private val store: Store = Store(),
    private val repo: SyncRepository = SyncRepository(store = store),
    val player: DesktopPlayer = DesktopPlayer()
) {
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var lastCheck: SyncCheckResult? = null
    private var playerJob: Job? = null

    fun start() {
        playerJob?.cancel()
        val savedVolume = runCatching { store.getState("player_volume")?.toFloat() }.getOrNull()
        if (savedVolume != null) player.setVolume(savedVolume.coerceIn(0f, 1f))
        playerJob = scope.launch {
            player.state.collect { p -> _ui.value = _ui.value.copy(player = p) }
        }
        refresh()
    }

    fun refresh() {
        scope.launch {
            _ui.value = _ui.value.copy(checking = true, statusMessage = "Verificando conexão com o servidor...", progress = null)
            val downloaded = withContext(Dispatchers.IO) { repo.listDownloadedTracks() }
            val pendingLocal = withContext(Dispatchers.IO) { repo.pendingDownloadTracks().size }
            val result = withContext(Dispatchers.IO) { runCatching { repo.checkServerAndDiff() }.getOrNull() }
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
        scope.launch {
            _ui.value = _ui.value.copy(promptSync = false, askedThisLaunch = true, syncConfirmedThisLaunch = true, syncing = true, statusMessage = "Sincronizando...", progress = null)
            runCatching {
                withContext(Dispatchers.IO) {
                    repo.performSync(result) { progress ->
                        _ui.value = _ui.value.copy(progress = progress, statusMessage = progressLabel(progress))
                    }
                }
                withContext(Dispatchers.IO) { repo.listDownloadedTracks() to repo.pendingDownloadTracks().size }
            }.onSuccess { (downloaded, pending) ->
                lastCheck = null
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
                val (downloaded, pending) = withContext(Dispatchers.IO) {
                    runCatching { repo.listDownloadedTracks() }.getOrDefault(_ui.value.downloadedTracks) to
                        runCatching { repo.pendingDownloadTracks().size }.getOrDefault(_ui.value.pendingCount)
                }
                _ui.value = _ui.value.copy(
                    syncing = false, outdated = pending > 0, downloadedTracks = downloaded,
                    playlists = buildPlaylists(downloaded), pendingCount = pending,
                    statusMessage = "Falha na sincronização: ${it.message ?: "erro desconhecido"}", progress = null
                )
            }
        }
    }

    fun syncNow() {
        if (lastCheck != null) confirmSync() else refresh()
    }

    fun tracksForPlaylist(name: String): List<Track> = _ui.value.downloadedTracks.filter { it.playlistName == name }

    fun playTrackInPlaylist(playlistName: String, index: Int) {
        val tracks = tracksForPlaylist(playlistName)
        if (index !in tracks.indices) return
        player.playTracks(tracks, index)
    }

    fun playPlaylist(playlistName: String, shuffle: Boolean) {
        val tracks = tracksForPlaylist(playlistName)
        if (tracks.isEmpty()) return
        if (shuffle) player.playShuffled(tracks) else player.playTracks(tracks, 0)
    }

    fun uploadFiles(files: List<File>, playlist: String) {
        if (files.isEmpty()) return
        scope.launch {
            _ui.value = _ui.value.copy(uploading = true, statusMessage = "Enviando músicas...")
            var ok = 0
            val failures = mutableListOf<String>()
            for ((index, file) in files.withIndex()) {
                _ui.value = _ui.value.copy(statusMessage = "Enviando ${index + 1}/${files.size}...")
                runCatching { withContext(Dispatchers.IO) { repo.uploadAudio(file, playlist) } }
                    .onSuccess { ok++ }
                    .onFailure { e -> failures += (e.message ?: "erro desconhecido") }
            }
            val msg = buildString {
                append("Upload concluído: $ok/${files.size} enviada(s).")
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
        applyTrackChange(TrackChangeRequest(trackId = trackId, operation = "move", playlistName = playlistName.trim().ifBlank { "Geral" }))
    }

    private fun applyTrackChange(change: TrackChangeRequest) {
        scope.launch {
            _ui.value = _ui.value.copy(trackChanging = true, syncing = true, statusMessage = "Salvando alteração...", progress = null)
            var savedOnServer = false
            runCatching {
                val result = withContext(Dispatchers.IO) { repo.applyTrackChange(change) }
                savedOnServer = true
                val freshCheck = withContext(Dispatchers.IO) { repo.checkServerAndDiff() } ?: error("Servidor não encontrado ao sincronizar")
                val removedIds = freshCheck.diff.removedTracks.map { it.id }.toSet()
                withContext(Dispatchers.IO) {
                    repo.performSync(freshCheck) { progress ->
                        _ui.value = _ui.value.copy(progress = progress, statusMessage = progressLabel(progress))
                    }
                }
                Pair(removedIds, result.warning)
            }.onSuccess { (removedIds, warning) ->
                lastCheck = null
                val (downloaded, pending) = withContext(Dispatchers.IO) { repo.listDownloadedTracks() to repo.pendingDownloadTracks().size }
                _ui.value = _ui.value.copy(
                    trackChanging = false, syncing = false, syncConfirmedThisLaunch = true, outdated = pending > 0,
                    statusMessage = if (pending > 0) "Alteração salva. Sync parcial: $pending item(ns) pendente(s)." else "Alteração salva e sincronizada.",
                    downloadedTracks = downloaded, playlists = buildPlaylists(downloaded), pendingCount = pending, progress = null,
                    trackChangeMessage = if (warning.isNullOrBlank()) "Alteração salva e sincronizada." else "Alteração salva, mas o servidor avisou: $warning"
                )
                player.removeTracksFromQueue(removedIds)
            }.onFailure { error ->
                if (savedOnServer) lastCheck = null
                val (downloaded, pending) = withContext(Dispatchers.IO) {
                    runCatching { repo.listDownloadedTracks() }.getOrDefault(_ui.value.downloadedTracks) to
                        runCatching { repo.pendingDownloadTracks().size }.getOrDefault(_ui.value.pendingCount)
                }
                val detail = error.message ?: "erro desconhecido"
                val message = if (savedOnServer) "Alteração salva no servidor, mas a sincronização falhou: $detail" else "Não foi possível salvar a alteração (nenhuma mudança aplicada): $detail"
                _ui.value = _ui.value.copy(trackChanging = false, syncing = false, outdated = pending > 0, downloadedTracks = downloaded,
                    playlists = buildPlaylists(downloaded), pendingCount = pending, statusMessage = message, trackChangeMessage = message, progress = null)
            }
        }
    }

    fun clearTrackChangeMessage() { _ui.value = _ui.value.copy(trackChangeMessage = null) }
    fun clearPlayerError() { player.clearError() }
    fun setVolume(value: Float) {
        player.setVolume(value)
        runCatching { store.setState("player_volume", value.coerceIn(0f, 1f).toString()) }
    }

    fun release() { player.release() }

    private fun buildPlaylists(tracks: List<Track>): List<PlaylistSummary> {
        val grouped = tracks.groupBy { it.playlistName.ifBlank { "Geral" } }
        val names = (grouped.keys + "Geral").distinct().sortedWith(compareBy({ it != "Geral" }, { it.lowercase() }))
        return names.map { name -> PlaylistSummary(name = name, trackCount = grouped[name]?.size ?: 0) }
    }

    private fun progressLabel(p: SyncProgress): String {
        val base = when { p.total > 0 -> "${p.phase} (${p.current}/${p.total})"; else -> p.phase }
        val track = p.trackTitle?.let { " - $it" }.orEmpty()
        return base + track
    }
}
