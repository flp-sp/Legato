package dev.legato.desktop.player

import dev.legato.desktop.data.Track
import dev.legato.desktop.data.displayTitle
import javafx.application.Platform
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class RepeatMode { OFF, ALL, ONE }

data class PlayerState(
    val isPlaying: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val currentTrackId: String? = null,
    val queue: List<Track> = emptyList(),
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val error: String? = null
)

class DesktopPlayer {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val started = AtomicBoolean(false)
    private var mediaPlayer: MediaPlayer? = null
    private var queue: List<Track> = emptyList()
    private var index: Int = -1
    private var repeatMode: RepeatMode = RepeatMode.OFF
    private var shuffleEnabled: Boolean = false
    private var error: String? = null

    fun ensureStarted() {
        if (started.get()) return
        synchronized(this) {
            if (started.get()) return
            val latch = CountDownLatch(1)
            try {
                Platform.startup { latch.countDown() }
            } catch (_: IllegalStateException) {
                // Toolkit já iniciado
                latch.countDown()
            }
            runCatching { latch.await(5, TimeUnit.SECONDS) }
            runCatching { Platform.setImplicitExit(false) }
            started.set(true)
        }
    }

    private fun snapshot(): PlayerState = PlayerState(
        isPlaying = mediaPlayer?.status == MediaPlayer.Status.PLAYING,
        title = currentTrack()?.displayTitle().orEmpty(),
        artist = currentTrack()?.artist.orEmpty(),
        positionMs = mediaPlayer?.currentTime?.toMillis()?.toLong() ?: 0L,
        durationMs = mediaPlayer?.totalDuration?.toMillis()?.takeIf { !it.isNaN() && it > 0 }?.toLong() ?: 0L,
        currentTrackId = currentTrack()?.id,
        queue = queue.toList(),
        repeatMode = repeatMode,
        shuffleEnabled = shuffleEnabled,
        error = error
    )

    private fun currentTrack(): Track? = queue.getOrNull(index)

    fun playTracks(tracks: List<Track>, startIndex: Int = 0) {
        ensureStarted()
        runFx {
            val playable = tracks.filter { it.isPlayable() }
            if (playable.isEmpty()) {
                error = "Nenhuma música baixada disponível para tocar."
                publish(); return@runFx
            }
            val selectedId = tracks.getOrNull(startIndex)?.id
            queue = playable
            index = playable.indexOfFirst { it.id == selectedId }.let { if (it >= 0) it else 0 }
            shuffleEnabled = false
            openCurrent(autoPlay = true)
        }
    }

    fun playShuffled(tracks: List<Track>) {
        ensureStarted()
        runFx {
            val playable = tracks.filter { it.isPlayable() }.shuffled()
            if (playable.isEmpty()) {
                error = "Nenhuma música baixada disponível para tocar."
                publish(); return@runFx
            }
            queue = playable
            index = 0
            shuffleEnabled = true
            openCurrent(autoPlay = true)
        }
    }

    fun togglePlayPause() = runFx {
        val p = mediaPlayer ?: return@runFx
        when (p.status) {
            MediaPlayer.Status.PLAYING -> p.pause()
            MediaPlayer.Status.PAUSED, MediaPlayer.Status.READY, MediaPlayer.Status.STOPPED, MediaPlayer.Status.UNKNOWN -> p.play()
            MediaPlayer.Status.HALTED -> openCurrent(autoPlay = true)
            else -> {}
        }
        publish()
    }

    fun next() = runFx { goNext(userInitiated = true) }

    fun previous() = runFx {
        val p = mediaPlayer
        if (p != null && p.currentTime.toMillis() > 3000) {
            p.seek(Duration.ZERO)
            publish()
        } else {
            goPrevious()
        }
    }

    fun seekTo(positionMs: Long) = runFx {
        mediaPlayer?.seek(Duration.millis(positionMs.toDouble().coerceAtLeast(0.0)))
        publish()
    }

    fun cycleRepeatMode() {
        repeatMode = when (repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        publish()
    }

    fun toggleShuffle() = runFx {
        shuffleEnabled = !shuffleEnabled
        if (shuffleEnabled && queue.size > 1) {
            val current = currentTrack()
            val rest = queue.filterIndexed { i, _ -> i != index }.shuffled()
            queue = listOfNotNull(current) + rest
            index = if (current == null) -1 else 0
        }
        publish()
    }

    fun removeTracksFromQueue(removedIds: Set<String>) = runFx {
        if (removedIds.isEmpty() || queue.none { it.id in removedIds }) return@runFx
        val currentId = currentTrack()?.id
        if (currentId != null && currentId in removedIds) {
            val surviving = queue.filter { it.id !in removedIds && it.isPlayable() }
            if (surviving.isEmpty()) {
                stopAndClear(); return@runFx
            }
            val currentIdxInOld = queue.indexOfFirst { it.id == currentId }
            val nextIdx = surviving.indexOfFirst { t -> queue.indexOfFirst { it.id == t.id } > currentIdxInOld }
            queue = surviving
            index = if (nextIdx >= 0) nextIdx else 0
            openCurrent(autoPlay = true)
            return@runFx
        }
        val newQueue = queue.filterNot { it.id in removedIds }
        val newIndex = newQueue.indexOfFirst { it.id == currentId }.let { if (it >= 0) it else index.coerceIn(-1, (newQueue.size - 1).coerceAtLeast(-1)) }
        queue = newQueue
        index = newIndex
        publish()
    }

    fun release() = runFx {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.dispose() }
        mediaPlayer = null
        queue = emptyList()
        index = -1
        publish()
        runCatching { Platform.exit() }
    }

    fun clearError() { error = null; publish() }

    private fun openCurrent(autoPlay: Boolean) {
        val track = currentTrack() ?: run { stopAndClear(); return }
        val file = track.localPath?.let { File(it) }
        if (file == null || !file.exists()) {
            error = "Arquivo local ausente: ${track.displayTitle()}"
            publish()
            goNext(userInitiated = false)
            return
        }
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.dispose() }
        try {
            val media = Media(file.toURI().toString())
            val player = MediaPlayer(media)
            mediaPlayer = player
            error = null
            player.setOnReady {
                publish()
                if (autoPlay) runCatching { player.play() }
                publish()
            }
            player.setOnEndOfMedia {
                when (repeatMode) {
                    RepeatMode.ONE -> {
                        player.seek(Duration.ZERO)
                        player.play()
                    }
                    else -> goNext(userInitiated = false)
                }
                publish()
            }
            player.setOnError {
                error = "Erro ao tocar: ${track.displayTitle()} (${player.error?.message ?: "formato não suportado"})"
                publish()
                goNext(userInitiated = false)
            }
            player.currentTimeProperty().addListener { _, _, _ -> publish() }
            player.statusProperty().addListener { _, _, _ -> publish() }
            if (autoPlay) runCatching { player.play() }
            publish()
        } catch (e: Exception) {
            error = "Não foi possível abrir: ${track.displayTitle()} (${e.message ?: "erro"})"
            publish()
            goNext(userInitiated = false)
        }
    }

    private fun goNext(userInitiated: Boolean) {
        if (queue.isEmpty()) { stopAndClear(); return }
        val nextIndex = index + 1
        if (nextIndex < queue.size) {
            index = nextIndex
            openCurrent(autoPlay = true)
        } else if (repeatMode == RepeatMode.ALL && queue.isNotEmpty()) {
            index = 0
            openCurrent(autoPlay = true)
        } else {
            stopAndClear()
        }
    }

    private fun goPrevious() {
        if (queue.isEmpty()) { stopAndClear(); return }
        val prev = index - 1
        index = if (prev >= 0) prev else if (repeatMode == RepeatMode.ALL) queue.lastIndex else 0
        openCurrent(autoPlay = true)
    }

    private fun stopAndClear() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.dispose() }
        mediaPlayer = null
        queue = emptyList()
        index = -1
        publish()
    }

    private fun publish() { _state.value = snapshot() }

    private fun runFx(block: () -> Unit) {
        ensureStarted()
        if (Platform.isFxApplicationThread()) block() else Platform.runLater { runCatching { block() } }
    }
}

private fun Track.isPlayable(): Boolean {
    val p = localPath ?: return false
    return File(p).exists()
}
