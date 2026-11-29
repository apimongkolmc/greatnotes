package com.example.greatnotes.core.audio

import com.example.greatnotes.core.storage.AtomicFileStore
import com.example.greatnotes.core.storage.AudioRecordingEntity
import com.example.greatnotes.core.storage.GreatnotesDatabase
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Local persistence repository for document-linked Audio Notes and timestamp bookmarks.
 */
class AudioNotesRepository(
  database: GreatnotesDatabase,
  val fileStore: AtomicFileStore,
) {
  private val audioDao = database.audioDao()

  fun observeForDocument(documentId: String): Flow<List<AudioRecordingEntity>> =
    audioDao.observeForDocument(documentId)

  fun prepareOutputFile(documentId: String, recordingId: String): Pair<String, File> {
    val relPath = fileStore.relativeAudioPath(documentId, recordingId)
    val file = fileStore.resolveRelative(relPath)
    file.parentFile?.mkdirs()
    return relPath to file
  }

  fun resolveAudioFile(recording: AudioRecordingEntity): File =
    fileStore.resolveRelative(recording.relativeFilePath)

  suspend fun saveFinishedRecording(finished: FinishedAudioRecording): AudioRecordingEntity =
    withContext(Dispatchers.IO) {
      val now = System.currentTimeMillis()
      val timeLabel = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(now))
      val entity = AudioRecordingEntity(
        id = finished.recordingId,
        documentId = finished.documentId,
        pageId = finished.pageId,
        title = "Audio Note • $timeLabel",
        relativeFilePath = finished.relativeFilePath,
        durationMs = finished.durationMs,
        bookmarksJson = AudioBookmarkSerializer.toJson(finished.bookmarks),
        createdAt = now,
      )
      audioDao.upsert(entity)
      entity
    }

  suspend fun renameRecording(recordingId: String, newTitle: String) = withContext(Dispatchers.IO) {
    val clean = newTitle.trim()
    if (clean.isNotEmpty()) {
      audioDao.rename(recordingId, clean)
    }
  }

  suspend fun addBookmarkToRecording(
    recording: AudioRecordingEntity,
    bookmark: AudioBookmark,
  ) = withContext(Dispatchers.IO) {
    val updated = (AudioBookmarkSerializer.fromJson(recording.bookmarksJson) + bookmark)
      .sortedBy { it.timestampMs }
    audioDao.updateBookmarks(recording.id, AudioBookmarkSerializer.toJson(updated))
  }

  suspend fun deleteRecording(recording: AudioRecordingEntity) = withContext(Dispatchers.IO) {
    audioDao.deleteById(recording.id)
    runCatching { fileStore.resolveRelative(recording.relativeFilePath).delete() }
  }
}
