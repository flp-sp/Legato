package dev.legato.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.legato.app.data.local.TrackEntity
import dev.legato.app.data.sync.SyncCheckResult
import dev.legato.app.data.sync.SyncRepository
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
    val askedThisLaunch: Boolean = false
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SyncRepository(app)
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var lastCheck: SyncCheckResult? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(checking = true, statusMessage = "Verificando conexão com o servidor...")
            val downloaded = repo.listDownloadedTracks()
            val result = runCatching { repo.checkServerAndDiff() }.getOrNull()
            lastCheck = result
            if (result == null) {
                _ui.value = _ui.value.copy(
                    checking = false,
                    serverConnected = false,
                    serverBaseUrl = null,
                    promptSync = false,
                    outdated = false,
                    statusMessage = "Servidor não encontrado. Modo offline.",
                    downloadedTracks = downloaded,
                    pendingCount = 0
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
            _ui.value = _ui.value.copy(promptSync = false, askedThisLaunch = true, syncing = true, statusMessage = "Sincronizando...")
            runCatching {
                repo.applyManifest(result)
                // Etapa 3: baixar arquivos e remover locais deletados.
                repo.listDownloadedTracks()
            }.onSuccess { downloaded ->
                val pending = repo.pendingDownloadTracks().size
                _ui.value = _ui.value.copy(
                    syncing = false,
                    outdated = pending > 0,
                    statusMessage = if (pending > 0) "Manifesto atualizado. $pending download(s) pendente(s) (Etapa 3)." else "Sincronização concluída.",
                    downloadedTracks = downloaded,
                    pendingCount = pending
                )
            }.onFailure {
                _ui.value = _ui.value.copy(
                    syncing = false,
                    statusMessage = "Falha na sincronização: ${it.message ?: "erro desconhecido"}"
                )
            }
        }
    }
}
