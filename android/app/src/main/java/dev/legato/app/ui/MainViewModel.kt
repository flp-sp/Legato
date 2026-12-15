package dev.legato.app.ui

import android.app.Application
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
    val pendingCount: Int = 0,
    val askedThisLaunch: Boolean = false,
    val progress: SyncProgress? = null,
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
            playerRepo.state.collect { p ->
                _ui.value = _ui.value.copy(player = p)
            }
        }
        viewModelScope.launch {
            while (true) {
                // Atualiza posição da barra enquanto toca
                val c = playerRepo
                val p = c.state.value
                if (p.connected && p.isPlaying) {
                    _ui.value = _ui.value.copy(player = c.state.value)
                }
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
            if (result == null) {
                _ui.value = _ui.value.copy(
                    checking = false,
                    serverConnected = false,
                    serverBaseUrl = null,
                    promptSync = false,
                    outdated = pendingLocal > 0,
                    statusMessage = if (pendingLocal > 0) "Servidor não encontrado. Há pendências locais." else "Servidor não encontrado. Modo offline.",
                    downloadedTracks = downloaded,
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
                _ui.value = _ui.value.copy(
                    syncing = false,
                    outdated = pending > 0,
                    statusMessage = if (pending > 0) "Sync parcial: $pending item(ns) pendente(s)." else "Sincronização concluída.",
                    downloadedTracks = downloaded,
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
                    pendingCount = pending,
                    statusMessage = "Falha na sincronização: ${it.message ?: "erro desconhecido"}",
                    progress = null
                )
            }
        }
    }

    fun playTrack(index: Int) {
        playerRepo.playTracks(_ui.value.downloadedTracks, index)
    }

    fun playAllShuffled() {
        playerRepo.playShuffled(_ui.value.downloadedTracks)
    }

    override fun onCleared() {
        playerRepo.release()
        super.onCleared()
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
