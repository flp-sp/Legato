package dev.legato.desktop.player

import dev.legato.desktop.data.Track
import dev.legato.desktop.data.displayTitle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedInputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.FloatControl
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread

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
    val volume: Float = 1.0f,
    val error: String? = null
)

/**
 * Player desktop baseado em ffmpeg + JavaSound.
 * Funciona para os formatos suportados pelo ffmpeg (mp3, flac, m4a, ogg, opus, wav).
 */
class DesktopPlayer {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val lock = Any()
    private var queue: List<Track> = emptyList()
    private var index: Int = -1
    private var repeatMode: RepeatMode = RepeatMode.OFF
    private var shuffleEnabled: Boolean = false
    private var volume: Float = 1.0f
    private var error: String? = null

    private var playThread: Thread? = null
    private var process: Process? = null
    private var line: SourceDataLine? = null
    private val playing = AtomicBoolean(false)
    private val stopRequested = AtomicBoolean(false)
    private val positionMs = AtomicLong(0L)
    private val durationMs = AtomicLong(0L)
    private val currentId = AtomicReference<String?>(null)

    fun ensureStarted() { /* sem toolkit externo */ }

    private fun snapshot(): PlayerState = synchronized(lock) {
        PlayerState(
            isPlaying = playing.get(),
            title = currentTrack()?.displayTitle().orEmpty(),
            artist = currentTrack()?.artist.orEmpty(),
            positionMs = positionMs.get(),
            durationMs = durationMs.get(),
            currentTrackId = currentId.get(),
            queue = queue.toList(),
            repeatMode = repeatMode,
            shuffleEnabled = shuffleEnabled,
            volume = volume,
            error = error
        )
    }

    private fun currentTrack(): Track? = queue.getOrNull(index)

    fun playTracks(tracks: List<Track>, startIndex: Int = 0) {
        val (playable, startIdx) = synchronized(lock) {
            val p = tracks.filter { it.isPlayable() }
            if (p.isEmpty()) {
                error = "Nenhuma música baixada disponível para tocar."
                publish(); return
            }
            val selectedId = tracks.getOrNull(startIndex)?.id
            queue = p
            index = p.indexOfFirst { it.id == selectedId }.let { if (it >= 0) it else 0 }
            shuffleEnabled = false
            error = null
            p to index
        }
        openCurrent(autoPlay = true)
    }

    fun playShuffled(tracks: List<Track>) {
        synchronized(lock) {
            val playable = tracks.filter { it.isPlayable() }.shuffled()
            if (playable.isEmpty()) {
                error = "Nenhuma música baixada disponível para tocar."
                publish(); return
            }
            queue = playable
            index = 0
            shuffleEnabled = true
            error = null
        }
        openCurrent(autoPlay = true)
    }

    fun togglePlayPause() {
        val shouldResume = !playing.get()
        if (shouldResume) {
            val track = synchronized(lock) { currentTrack() } ?: return
            // retoma do ponto atual
            val pos = positionMs.get()
            openCurrent(autoPlay = true, seekMs = pos)
        } else {
            pausePlayback()
        }
    }

    fun next() { goNext(userInitiated = true) }

    fun previous() {
        val pos = positionMs.get()
        if (pos > 3000) {
            seekTo(0)
        } else {
            goPrevious()
        }
    }

    fun seekTo(positionMs: Long) {
        val pos = positionMs.coerceAtLeast(0L)
        this.positionMs.set(pos)
        if (playing.get() || synchronized(lock) { currentTrack() } != null) {
            val wasPlaying = playing.get()
            openCurrent(autoPlay = wasPlaying, seekMs = pos)
        } else {
            publish()
        }
    }

    fun cycleRepeatMode() {
        synchronized(lock) {
            repeatMode = when (repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
        }
        publish()
    }

    fun toggleShuffle() {
        synchronized(lock) {
            shuffleEnabled = !shuffleEnabled
            if (shuffleEnabled && queue.size > 1) {
                val current = currentTrack()
                val rest = queue.filterIndexed { i, _ -> i != index }.shuffled()
                queue = listOfNotNull(current) + rest
                index = if (current == null) -1 else 0
            }
        }
        publish()
    }

    fun setVolume(value: Float) {
        val v = value.coerceIn(0f, 1f)
        synchronized(lock) { volume = v }
        applyVolume(line, v)
        publish()
    }

    fun removeTracksFromQueue(removedIds: Set<String>) {
        if (removedIds.isEmpty()) return
        val action = synchronized(lock) {
            if (queue.none { it.id in removedIds }) return
            val current = currentTrack()?.id
            if (current != null && current in removedIds) {
                val surviving = queue.filter { it.id !in removedIds && it.isPlayable() }
                if (surviving.isEmpty()) {
                    queue = emptyList(); index = -1
                    "clear"
                } else {
                    val currentIdxInOld = queue.indexOfFirst { it.id == current }
                    val nextIdx = surviving.indexOfFirst { t -> queue.indexOfFirst { it.id == t.id } > currentIdxInOld }
                    queue = surviving
                    index = if (nextIdx >= 0) nextIdx else 0
                    "restart"
                }
            } else {
                val newQueue = queue.filterNot { it.id in removedIds }
                val newIndex = newQueue.indexOfFirst { it.id == current }.let { if (it >= 0) it else index.coerceIn(-1, (newQueue.size - 1).coerceAtLeast(-1)) }
                queue = newQueue
                index = newIndex
                "none"
            }
        }
        when (action) {
            "clear" -> stopAndClear()
            "restart" -> openCurrent(autoPlay = true)
            else -> publish()
        }
    }

    fun release() {
        stopPlayback()
        synchronized(lock) {
            queue = emptyList(); index = -1
        }
        publish()
    }

    fun clearError() { synchronized(lock) { error = null }; publish() }

    private fun openCurrent(autoPlay: Boolean, seekMs: Long = 0L) {
        val track = synchronized(lock) { currentTrack() } ?: run { stopAndClear(); return }
        val file = track.localPath?.let { File(it) }
        if (file == null || !file.exists()) {
            synchronized(lock) { error = "Arquivo local ausente: ${track.displayTitle()}" }
            publish()
            goNext(userInitiated = false)
            return
        }
        stopPlayback()
        currentId.set(track.id)
        positionMs.set(seekMs)
        durationMs.set(probeDurationMs(file))
        synchronized(lock) { error = null }
        if (!autoPlay) { publish(); return }

        stopRequested.set(false)
        playing.set(true)
        publish()

        val t = thread(name = "legato-player", isDaemon = true) {
            var endedNaturally = false
            try {
                val cmd = mutableListOf(
                    "ffmpeg", "-v", "quiet", "-nostdin",
                    "-ss", String.format(java.util.Locale.US, "%.3f", seekMs / 1000.0),
                    "-i", file.absolutePath,
                    "-vn",
                    "-f", "s16le", "-acodec", "pcm_s16le", "-ac", "2", "-ar", "44100",
                    "-"
                )
                val pb = ProcessBuilder(cmd)
                pb.redirectErrorStream(false)
                val proc = pb.start()
                process = proc
                proc.errorStream.close() // não precisamos, evita bloqueio

                val format = AudioFormat(44100f, 16, 2, true, false)
                val info = DataLine.Info(SourceDataLine::class.java, format)
                val out = (AudioSystem.getLine(info) as SourceDataLine)
                line = out
                out.open(format)
                applyVolume(out, synchronized(lock) { volume })
                out.start()

                val bytesPerMs = (44100.0 * 2.0 * 2.0) / 1000.0
                var bytesTotal = (seekMs * bytesPerMs).toLong()
                val buf = ByteArray(8192)
                BufferedInputStream(proc.inputStream).use { input ->
                    while (!stopRequested.get()) {
                        val n = input.read(buf)
                        if (n < 0) { endedNaturally = true; break }
                        out.write(buf, 0, n)
                        bytesTotal += n
                        positionMs.set((bytesTotal / bytesPerMs).toLong())
                        // publica posição de tempos em tempos (barato o suficiente)
                        _state.value = snapshot()
                    }
                }
                if (!stopRequested.get()) {
                    runCatching { out.drain() }
                }
                runCatching { out.stop() }
                runCatching { out.close() }
                runCatching { proc.waitFor(500, TimeUnit.MILLISECONDS) }
                runCatching { proc.destroyForcibly() }
            } catch (e: Exception) {
                if (!stopRequested.get()) {
                    synchronized(lock) { error = "Erro ao tocar: ${track.displayTitle()} (${e.message ?: "falha no ffmpeg/áudio"})" }
                }
            } finally {
                val wasStop = stopRequested.get()
                playing.set(false)
                if (process != null) runCatching { process?.destroyForcibly() }
                process = null
                line = null
                if (!wasStop && endedNaturally) {
                    onTrackEnded()
                } else {
                    publish()
                }
            }
        }
        playThread = t
    }

    private fun onTrackEnded() {
        val mode = synchronized(lock) { repeatMode }
        if (mode == RepeatMode.ONE) {
            openCurrent(autoPlay = true, seekMs = 0L)
            return
        }
        goNext(userInitiated = false)
    }

    private fun pausePlayback() {
        stopRequested.set(true)
        playing.set(false)
        runCatching { line?.stop() }
        runCatching { process?.destroyForcibly() }
        // não zera posição
        publish()
    }

    private fun stopPlayback() {
        stopRequested.set(true)
        playing.set(false)
        runCatching { line?.stop() }
        runCatching { line?.close() }
        runCatching { process?.destroyForcibly() }
        runCatching { playThread?.join(500) }
        playThread = null
        process = null
        line = null
    }

    private fun goNext(userInitiated: Boolean) {
        val hasNext = synchronized(lock) {
            if (queue.isEmpty()) return@synchronized false
            val nextIndex = index + 1
            when {
                nextIndex < queue.size -> { index = nextIndex; true }
                repeatMode == RepeatMode.ALL && queue.isNotEmpty() -> { index = 0; true }
                else -> false
            }
        }
        if (hasNext) openCurrent(autoPlay = true) else stopAndClear()
    }

    private fun goPrevious() {
        synchronized(lock) {
            if (queue.isEmpty()) { index = -1; return }
            val prev = index - 1
            index = if (prev >= 0) prev else if (repeatMode == RepeatMode.ALL) queue.lastIndex else 0
        }
        openCurrent(autoPlay = true)
    }

    private fun stopAndClear() {
        stopPlayback()
        synchronized(lock) {
            queue = emptyList()
            index = -1
        }
        currentId.set(null)
        positionMs.set(0L)
        durationMs.set(0L)
        publish()
    }

    private fun publish() { _state.value = snapshot() }
}

private fun Track.isPlayable(): Boolean {
    val p = localPath ?: return false
    return File(p).exists()
}

private fun applyVolume(line: SourceDataLine?, volume: Float) {
    if (line == null) return
    val v = volume.coerceIn(0f, 1f)
    runCatching {
        if (line.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
            val control = line.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
            val min = control.minimum
            val max = control.maximum
            // volume linear 0..1 -> dB (evita -inf em 0)
            val gain = if (v <= 0.0001f) min else (20.0 * kotlin.math.log10(v.toDouble())).toFloat().coerceIn(min, max)
            control.value = gain
        } else if (line.isControlSupported(FloatControl.Type.VOLUME)) {
            val control = line.getControl(FloatControl.Type.VOLUME) as FloatControl
            control.value = control.minimum + (control.maximum - control.minimum) * v
        }
    }
}

private fun probeDurationMs(file: File): Long {
    return runCatching {
        val cmd = listOf(
            "ffprobe", "-v", "error",
            "-show_entries", "format=duration",
            "-of", "default=noprint_wrappers=1:nokey=1",
            file.absolutePath
        )
        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText().trim()
        proc.waitFor(2, TimeUnit.SECONDS)
        val seconds = out.toDoubleOrNull() ?: return@runCatching 0L
        (seconds * 1000.0).toLong().coerceAtLeast(0L)
    }.getOrDefault(0L)
}
