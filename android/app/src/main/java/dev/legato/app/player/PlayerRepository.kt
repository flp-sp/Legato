package dev.legato.app.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dev.legato.app.data.local.TrackEntity
import dev.legato.app.data.local.displayTitle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class PlayerUiState(
    val connected: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val currentMediaId: String? = null,
    val queue: List<TrackEntity> = emptyList(),
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleEnabled: Boolean = false
)

class PlayerRepository(private val context: Context) {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
        }
    }

    fun connect() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            publish(c)
        }, MoreExecutors.directExecutor())
    }

    fun release() {
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        _state.value = PlayerUiState()
    }

    fun playTracks(tracks: List<TrackEntity>, startIndex: Int = 0) {
        val c = controller ?: return
        val items = tracks.mapNotNull { it.toMediaItemOrNull() }
        if (items.isEmpty()) return
        val selectedId = tracks.getOrNull(startIndex)?.id
        val mediaIndex = items.indexOfFirst { it.mediaId == selectedId }.coerceAtLeast(0)
        c.setMediaItems(items, mediaIndex, 0L)
        c.prepare()
        c.play()
        _state.value = _state.value.copy(queue = tracks)
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { controller?.seekToNextMediaItem() }
    fun previous() {
        val c = controller ?: return
        if (c.currentPosition > 3000) c.seekTo(0) else c.seekToPreviousMediaItem()
    }

    /**
     * Remove do player as músicas apagadas após uma sync.
     * Se a música atual estiver entre elas, a fila é reconstruída e a próxima
     * música sobrevivente começa a tocar.
     */
    fun removeTracksFromQueue(removedIds: Set<String>) {
        val c = controller ?: return
        if (removedIds.isEmpty()) return
        val queue = _state.value.queue
        if (queue.none { it.id in removedIds }) return

        val currentId = _state.value.currentMediaId
        if (currentId != null && currentId in removedIds) {
            val surviving = queue.filter { it.id !in removedIds && it.toMediaItemOrNull() != null }
            if (surviving.isEmpty()) {
                c.stop()
                c.clearMediaItems()
                _state.value = _state.value.copy(
                    isPlaying = false,
                    currentMediaId = null,
                    title = "",
                    artist = "",
                    positionMs = 0L,
                    durationMs = 0L,
                    queue = emptyList()
                )
                return
            }
            val currentIndex = queue.indexOfFirst { it.id == currentId }
            val nextIndex = surviving.indexOfFirst { track ->
                queue.indexOfFirst { it.id == track.id } > currentIndex
            }
            playTracks(surviving, nextIndex.coerceAtLeast(0))
            return
        }

        for (index in queue.indices.reversed()) {
            if (queue[index].id in removedIds) runCatching { c.removeMediaItem(index) }
        }
        _state.value = _state.value.copy(queue = queue.filterNot { it.id in removedIds })
    }

    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs) }

    fun cycleRepeatMode() {
        val c = controller ?: return
        val next = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        c.repeatMode = next
        publish(c)
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
        publish(c)
    }

    fun playShuffled(tracks: List<TrackEntity>) {
        val c = controller ?: return
        val shuffled = tracks.shuffled().mapNotNull { it.toMediaItemOrNull() }
        if (shuffled.isEmpty()) return
        c.shuffleModeEnabled = false
        c.setMediaItems(shuffled)
        c.prepare()
        c.play()
        _state.value = _state.value.copy(queue = tracks, shuffleEnabled = false)
    }

    private fun publish(player: Player) {
        val duration = player.duration.takeIf { it > 0 } ?: 0L
        _state.value = _state.value.copy(
            connected = true,
            isPlaying = player.isPlaying,
            title = player.mediaMetadata.title?.toString().orEmpty(),
            artist = player.mediaMetadata.artist?.toString().orEmpty(),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            currentMediaId = player.currentMediaItem?.mediaId,
            repeatMode = player.repeatMode,
            shuffleEnabled = player.shuffleModeEnabled
        )
    }
}

private fun TrackEntity.toMediaItemOrNull(): MediaItem? {
    val path = localPath ?: return null
    val file = File(path)
    if (!file.exists()) return null
    val metadata = MediaMetadata.Builder()
        .setTitle(displayTitle())
        .setArtist(artist)
        .setAlbumTitle(album)
        .build()
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(Uri.fromFile(file))
        .setMediaMetadata(metadata)
        .build()
}
