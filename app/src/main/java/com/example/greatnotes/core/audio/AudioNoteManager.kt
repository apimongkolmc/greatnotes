package com.example.greatnotes.core.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.os.Build
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@JsonClass(generateAdapter = true)
data class AudioBookmark(
  val id: String = UUID.randomUUID().toString(),
  val timestampMs: Long,
  val pageId: String? = null,
  val pageNumber: Int = 1,
  val label: String = "Bookmark",
)

data class AudioRecorderState(
  val isRecording: Boolean = false,
  val isPaused: Boolean = false,
  val activeRecordingId: String? = null,
  val activeDocumentId: String? = null,
  val activePageId: String? = null,
  val relativeFilePath: String? = null,
  val elapsedMs: Long = 0L,
  val bookmarks: List<AudioBookmark> = emptyList(),
  val errorMessage: String? = null,
)

data class AudioPlaybackState(
  val playingRecordingId: String? = null,
  val isPlaying: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val playbackSpeed: Float = 1.0f,
  val errorMessage: String? = null,
)

data class FinishedAudioRecording(
  val recordingId: String,
  val documentId: String,
  val pageId: String?,
  val relativeFilePath: String,
  val durationMs: Long,
  val bookmarks: List<AudioBookmark>,
)

object AudioBookmarkSerializer {
  private val moshi = Moshi.Builder().build()
  private val listType = Types.newParameterizedType(List::class.java, AudioBookmark::class.java)
  private val adapter = moshi.adapter<List<AudioBookmark>>(listType)

  fun toJson(bookmarks: List<AudioBookmark>): String =
    runCatching { adapter.toJson(bookmarks) }.getOrDefault("[]")

  fun fromJson(json: String): List<AudioBookmark> =
    runCatching { adapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())

  fun formatDuration(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
  }
}

/**
 * Native Android MediaRecorder & MediaPlayer controller for Greatnotes Audio Notes.
 * Supports M4A/AAC capture, API 24+ pause/resume, live timestamp bookmarks tied to pages,
 * seekable playback, and variable playback speed (0.75x - 2.0x).
 */
class AudioNoteManager(
  private val appContext: Context,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _recorderState = MutableStateFlow(AudioRecorderState())
  val recorderState: StateFlow<AudioRecorderState> = _recorderState.asStateFlow()

  private val _playbackState = MutableStateFlow(AudioPlaybackState())
  val playbackState: StateFlow<AudioPlaybackState> = _playbackState.asStateFlow()

  private var mediaRecorder: MediaRecorder? = null
  private var recorderTickerJob: Job? = null
  private var recordSegmentStartMs: Long = 0L
  private var accumulatedRecordedMs: Long = 0L

  private var mediaPlayer: MediaPlayer? = null
  private var playbackTickerJob: Job? = null

  fun startRecording(
    documentId: String,
    pageId: String?,
    recordingId: String,
    relativePath: String,
    outputFile: File,
  ): Result<Unit> {
    if (_recorderState.value.isRecording) return Result.failure(IllegalStateException("Already recording"))
    stopPlayback()

    return runCatching {
      outputFile.parentFile?.mkdirs()
      val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(appContext)
      } else {
        @Suppress("DEPRECATION")
        MediaRecorder()
      }
      recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
      recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
      recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
      recorder.setAudioEncodingBitRate(96_000)
      recorder.setAudioSamplingRate(44_100)
      recorder.setOutputFile(outputFile.absolutePath)
      recorder.prepare()
      recorder.start()

      mediaRecorder = recorder
      accumulatedRecordedMs = 0L
      recordSegmentStartMs = System.currentTimeMillis()
      _recorderState.value = AudioRecorderState(
        isRecording = true,
        isPaused = false,
        activeRecordingId = recordingId,
        activeDocumentId = documentId,
        activePageId = pageId,
        relativeFilePath = relativePath,
        elapsedMs = 0L,
        bookmarks = emptyList(),
      )
      startRecorderTicker()
    }.onFailure { err ->
      releaseRecorderOnly()
      _recorderState.update { it.copy(errorMessage = err.localizedMessage ?: "Unable to start microphone recording") }
    }
  }

  fun togglePauseRecording() {
    val state = _recorderState.value
    val recorder = mediaRecorder ?: return
    if (!state.isRecording) return
    runCatching {
      if (!state.isPaused) {
        recorder.pause()
        accumulatedRecordedMs += (System.currentTimeMillis() - recordSegmentStartMs).coerceAtLeast(0L)
        _recorderState.update { it.copy(isPaused = true, elapsedMs = accumulatedRecordedMs) }
      } else {
        recorder.resume()
        recordSegmentStartMs = System.currentTimeMillis()
        _recorderState.update { it.copy(isPaused = false) }
      }
    }
  }

  fun addLiveBookmark(pageId: String?, pageNumber: Int, label: String? = null) {
    val state = _recorderState.value
    if (!state.isRecording) return
    val currentMs = currentRecordingElapsedMs()
    val bookmark = AudioBookmark(
      timestampMs = currentMs,
      pageId = pageId,
      pageNumber = pageNumber,
      label = label?.trim()?.takeIf { it.isNotEmpty() }
        ?: "Page $pageNumber @ ${AudioBookmarkSerializer.formatDuration(currentMs)}",
    )
    _recorderState.update { it.copy(bookmarks = it.bookmarks + bookmark) }
  }

  fun stopRecording(): FinishedAudioRecording? {
    val state = _recorderState.value
    if (!state.isRecording) return null

    val totalDurationMs = currentRecordingElapsedMs().coerceAtLeast(500L)
    runCatching { mediaRecorder?.stop() }
    releaseRecorderOnly()

    val finished = if (state.activeRecordingId != null && state.activeDocumentId != null && state.relativeFilePath != null) {
      FinishedAudioRecording(
        recordingId = state.activeRecordingId,
        documentId = state.activeDocumentId,
        pageId = state.activePageId,
        relativeFilePath = state.relativeFilePath,
        durationMs = totalDurationMs,
        bookmarks = state.bookmarks,
      )
    } else null

    _recorderState.value = AudioRecorderState()
    return finished
  }

  fun playOrToggle(recordingId: String, audioFile: File, startAtMs: Long? = null): Result<Unit> {
    if (_recorderState.value.isRecording) {
      return Result.failure(IllegalStateException("Stop recording before playing audio."))
    }
    val current = _playbackState.value
    if (current.playingRecordingId == recordingId && mediaPlayer != null) {
      return runCatching {
        val player = mediaPlayer!!
        if (startAtMs != null) {
          player.seekTo(startAtMs.toInt().coerceIn(0, player.duration.coerceAtLeast(0)))
          if (!player.isPlaying) player.start()
          _playbackState.update { it.copy(isPlaying = true, positionMs = startAtMs) }
          startPlaybackTicker()
        } else if (player.isPlaying) {
          player.pause()
          _playbackState.update { it.copy(isPlaying = false, positionMs = player.currentPosition.toLong()) }
        } else {
          player.start()
          _playbackState.update { it.copy(isPlaying = true) }
          startPlaybackTicker()
        }
      }
    }

    stopPlayback()
    if (!audioFile.exists()) {
      return Result.failure(IllegalStateException("Audio file not found on disk."))
    }

    return runCatching {
      val speed = _playbackState.value.playbackSpeed
      val player = MediaPlayer().apply {
        setDataSource(audioFile.absolutePath)
        prepare()
        if (startAtMs != null && startAtMs > 0L) {
          seekTo(startAtMs.toInt().coerceIn(0, duration.coerceAtLeast(0)))
        }
        applySpeed(this, speed)
        setOnCompletionListener {
          _playbackState.update { st -> st.copy(isPlaying = false, positionMs = st.durationMs) }
          playbackTickerJob?.cancel()
        }
        start()
      }
      mediaPlayer = player
      _playbackState.value = AudioPlaybackState(
        playingRecordingId = recordingId,
        isPlaying = true,
        positionMs = player.currentPosition.toLong(),
        durationMs = player.duration.toLong().coerceAtLeast(1L),
        playbackSpeed = speed,
      )
      startPlaybackTicker()
    }.onFailure { err ->
      stopPlayback()
      _playbackState.update { it.copy(errorMessage = err.localizedMessage ?: "Unable to play audio") }
    }
  }

  fun seekTo(positionMs: Long) {
    val player = mediaPlayer ?: return
    val clamped = positionMs.coerceIn(0L, player.duration.toLong().coerceAtLeast(0L))
    runCatching {
      player.seekTo(clamped.toInt())
      _playbackState.update { it.copy(positionMs = clamped) }
    }
  }

  fun cyclePlaybackSpeed() {
    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    val current = _playbackState.value.playbackSpeed
    val nextIdx = (speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.05f } + 1) % speeds.size
    val nextSpeed = speeds[nextIdx]
    mediaPlayer?.let { applySpeed(it, nextSpeed) }
    _playbackState.update { it.copy(playbackSpeed = nextSpeed) }
  }

  fun stopPlayback() {
    playbackTickerJob?.cancel()
    playbackTickerJob = null
    runCatching {
      mediaPlayer?.stop()
    }
    runCatching {
      mediaPlayer?.release()
    }
    mediaPlayer = null
    val speed = _playbackState.value.playbackSpeed
    _playbackState.value = AudioPlaybackState(playbackSpeed = speed)
  }

  fun release() {
    if (_recorderState.value.isRecording) {
      stopRecording()
    }
    stopPlayback()
  }

  private fun applySpeed(player: MediaPlayer, speed: Float) {
    runCatching {
      val params: PlaybackParams = player.playbackParams
      params.speed = speed
      player.playbackParams = params
    }
  }

  private fun currentRecordingElapsedMs(): Long {
    val state = _recorderState.value
    if (!state.isRecording) return 0L
    return if (state.isPaused) {
      accumulatedRecordedMs
    } else {
      accumulatedRecordedMs + (System.currentTimeMillis() - recordSegmentStartMs).coerceAtLeast(0L)
    }
  }

  private fun startRecorderTicker() {
    recorderTickerJob?.cancel()
    recorderTickerJob = scope.launch {
      while (isActive && _recorderState.value.isRecording) {
        _recorderState.update { it.copy(elapsedMs = currentRecordingElapsedMs()) }
        delay(250L)
      }
    }
  }

  private fun startPlaybackTicker() {
    playbackTickerJob?.cancel()
    playbackTickerJob = scope.launch {
      while (isActive) {
        val player = mediaPlayer ?: break
        val playing = runCatching { player.isPlaying }.getOrDefault(false)
        if (!playing) break
        val pos = runCatching { player.currentPosition.toLong() }.getOrDefault(0L)
        _playbackState.update { it.copy(positionMs = pos, isPlaying = true) }
        delay(200L)
      }
    }
  }

  private fun releaseRecorderOnly() {
    recorderTickerJob?.cancel()
    recorderTickerJob = null
    runCatching { mediaRecorder?.reset() }
    runCatching { mediaRecorder?.release() }
    mediaRecorder = null
  }
}
