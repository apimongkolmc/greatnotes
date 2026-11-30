package com.example.greatnotes.feature.workspace

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.adaptive.LocalAdaptiveWindowProfile
import com.example.greatnotes.core.audio.AudioBookmark
import com.example.greatnotes.core.audio.AudioBookmarkSerializer
import com.example.greatnotes.core.audio.AudioPlaybackState
import com.example.greatnotes.core.audio.AudioRecorderState
import com.example.greatnotes.core.storage.AudioRecordingEntity

/**
 * Compact pulsing banner shown below the workspace top bar during active audio recording.
 */
@Composable
fun LiveAudioRecordingBanner(
  recorderState: AudioRecorderState,
  onAddBookmark: () -> Unit,
  onTogglePause: () -> Unit,
  onStopAndSave: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val pulseTransition = rememberInfiniteTransition(label = "rec_pulse")
  val dotAlpha by pulseTransition.animateFloat(
    initialValue = 0.35f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
    label = "rec_dot_alpha",
  )

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 12.dp, vertical = 6.dp)
      .testTag("live_audio_recording_banner"),
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.errorContainer,
    tonalElevation = 2.dp,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier = Modifier
          .size(10.dp)
          .alpha(if (recorderState.isPaused) 0.45f else dotAlpha)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.error),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = if (recorderState.isPaused) "Recording Paused" else "Recording Audio Note",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onErrorContainer,
        )
        Text(
          text = "${AudioBookmarkSerializer.formatDuration(recorderState.elapsedMs)} • ${recorderState.bookmarks.size} bookmarks",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
        )
      }

      FilledTonalIconButton(
        onClick = onAddBookmark,
        modifier = Modifier.size(40.dp).testTag("audio_add_bookmark_button"),
      ) {
        Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Bookmark current page timestamp")
      }
      FilledTonalIconButton(
        onClick = onTogglePause,
        modifier = Modifier.size(40.dp).testTag("audio_pause_resume_button"),
      ) {
        Icon(
          imageVector = if (recorderState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
          contentDescription = if (recorderState.isPaused) "Resume recording" else "Pause recording",
        )
      }
      Button(
        onClick = onStopAndSave,
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.error,
          contentColor = MaterialTheme.colorScheme.onError,
        ),
        modifier = Modifier.testTag("audio_stop_save_button"),
      ) {
        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(4.dp))
        Text("Stop")
      }
    }
  }
}

/**
 * Modal bottom sheet for managing Audio Notes attached to the current document:
 * start/stop recordings, seekable playback with variable speed, and synchronized page bookmarks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioNotesSheet(
  recordings: List<AudioRecordingEntity>,
  recorderState: AudioRecorderState,
  playbackState: AudioPlaybackState,
  micPermissionDenied: Boolean,
  activePageId: String? = null,
  pageNumberById: Map<String, Int> = emptyMap(),
  onRequestStartRecording: () -> Unit,
  onAddLiveBookmark: () -> Unit,
  onTogglePauseRecording: () -> Unit,
  onStopAndSaveRecording: () -> Unit,
  onPlayOrToggle: (AudioRecordingEntity, Long?) -> Unit,
  onSeek: (Long) -> Unit,
  onCycleSpeed: () -> Unit,
  onJumpToBookmark: (AudioRecordingEntity, AudioBookmark) -> Unit,
  onRenameRecording: (String, String) -> Unit,
  onDeleteRecording: (AudioRecordingEntity) -> Unit,
  onDismiss: () -> Unit,
) {
  var renameTarget by remember { mutableStateOf<AudioRecordingEntity?>(null) }
  var renameText by remember { mutableStateOf("") }
  var filterCurrentPageOnly by remember { mutableStateOf(false) }

  val displayedRecordings = remember(recordings, filterCurrentPageOnly, activePageId) {
    if (!filterCurrentPageOnly || activePageId == null) {
      recordings
    } else {
      recordings.filter { rec ->
        rec.pageId == activePageId ||
          AudioBookmarkSerializer.fromJson(rec.bookmarksJson).any { it.pageId == activePageId }
      }
    }
  }

  val windowProfile = LocalAdaptiveWindowProfile.current
  val maxRecordingListHeight = (windowProfile.heightDp * 0.44f).coerceIn(136f, 320f).dp

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .then(if (windowProfile.isCompactHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier)
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "Audio Notes",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        }

        if (!recorderState.isRecording) {
          Button(
            onClick = onRequestStartRecording,
            modifier = Modifier.testTag("audio_start_recording_button"),
          ) {
            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text("Record")
          }
        }
      }

      if (micPermissionDenied) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Text(
            text = "Microphone permission is required to record audio notes. Grant permission when prompted or enable it in Android Settings.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      if (recorderState.isRecording) {
        LiveAudioRecordingBanner(
          recorderState = recorderState,
          onAddBookmark = onAddLiveBookmark,
          onTogglePause = onTogglePauseRecording,
          onStopAndSave = onStopAndSaveRecording,
          modifier = Modifier.padding(0.dp),
        )
      }

      if (recordings.isNotEmpty() && activePageId != null) {
        val currentPageNum = pageNumberById[activePageId]
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          FilterChip(
            selected = !filterCurrentPageOnly,
            onClick = { filterCurrentPageOnly = false },
            label = { Text("All Document (${recordings.size})") },
            modifier = Modifier.testTag("audio_filter_all_doc"),
          )
          FilterChip(
            selected = filterCurrentPageOnly,
            onClick = { filterCurrentPageOnly = true },
            label = { Text(if (currentPageNum != null) "Page $currentPageNum Only" else "This Page") },
            modifier = Modifier.testTag("audio_filter_this_page"),
          )
        }
      }

      if (displayedRecordings.isEmpty() && !recorderState.isRecording) {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
          Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              Icons.Rounded.Mic,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(34.dp),
            )
            Text(
              text = if (filterCurrentPageOnly && recordings.isNotEmpty()) {
                "No recordings linked to this page"
              } else {
                "No audio recordings yet"
              },
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Record lectures or voice memos alongside your pages and drop timestamp bookmarks to jump straight back.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp, max = maxRecordingListHeight),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(displayedRecordings, key = { it.id }) { rec ->
            val isActive = playbackState.playingRecordingId == rec.id
            val isPlaying = isActive && playbackState.isPlaying
            val bookmarks = remember(rec.bookmarksJson) {
              AudioBookmarkSerializer.fromJson(rec.bookmarksJson)
            }
            val linkedPageNum = rec.pageId?.let { pageNumberById[it] }
            val durationMs = if (isActive && playbackState.durationMs > 0L) playbackState.durationMs else rec.durationMs.coerceAtLeast(1000L)
            val positionMs = if (isActive) playbackState.positionMs.coerceIn(0L, durationMs) else 0L

            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(20.dp),
              color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f) else MaterialTheme.colorScheme.surfaceContainerLow,
              tonalElevation = if (isActive) 2.dp else 0.dp,
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  FilledTonalIconButton(
                    onClick = { onPlayOrToggle(rec, null) },
                    modifier = Modifier.size(44.dp).testTag("audio_play_${rec.id}"),
                  ) {
                    Icon(
                      imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                      contentDescription = if (isPlaying) "Pause audio" else "Play audio",
                    )
                  }

                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = rec.title,
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    val pageSuffix = linkedPageNum?.let { " • Page $it" } ?: ""
                    Text(
                      text = "${AudioBookmarkSerializer.formatDuration(positionMs)} / ${AudioBookmarkSerializer.formatDuration(durationMs)}$pageSuffix • ${bookmarks.size} bookmarks",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }

                  if (isActive) {
                    FilledTonalButton(
                      onClick = onCycleSpeed,
                      modifier = Modifier.testTag("audio_speed_button"),
                    ) {
                      Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(14.dp))
                      Spacer(Modifier.size(4.dp))
                      Text("${playbackState.playbackSpeed}x")
                    }
                  }

                  IconButton(
                    onClick = {
                      renameTarget = rec
                      renameText = rec.title
                    },
                    modifier = Modifier.size(40.dp),
                  ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Rename recording")
                  }
                  IconButton(
                    onClick = { onDeleteRecording(rec) },
                    modifier = Modifier.size(40.dp),
                  ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete recording")
                  }
                }

                if (isActive) {
                  Slider(
                    value = positionMs.toFloat(),
                    onValueChange = { onSeek(it.toLong()) },
                    valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                    modifier = Modifier.fillMaxWidth(),
                  )
                }

                if (bookmarks.isNotEmpty()) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    bookmarks.forEach { bm ->
                      AssistChip(
                        onClick = { onJumpToBookmark(rec, bm) },
                        label = {
                          Text("${AudioBookmarkSerializer.formatDuration(bm.timestampMs)} • P.${bm.pageNumber}")
                        },
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      Text(
        text = "Recordings are saved locally as M4A audio linked to your notebook and pages. Keep Greatnotes in the foreground during long recordings; automatic speech transcription is not enabled.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }

  renameTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { renameTarget = null },
      title = { Text("Rename Audio Note") },
      text = {
        OutlinedTextField(
          value = renameText,
          onValueChange = { renameText = it },
          singleLine = true,
          label = { Text("Recording title") },
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            onRenameRecording(target.id, renameText)
            renameTarget = null
          },
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
      },
    )
  }
}
