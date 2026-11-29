package com.example.greatnotes.core.storage

import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.SaveStatus
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates debounced background autosaving and explicit lifecycle flushes.
 * Never reports Saved until the atomic disk write + Room metadata update succeed,
 * and never self-cancels the active debounce coroutine during flush.
 */
class AutoSaveCoordinator(
  private val fileStore: AtomicFileStore,
  private val pageDao: PageDao,
  private val documentDao: DocumentDao,
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
  private val debounceMs: Long = 750L,
) {
  private data class PendingSave(
    val relativePath: String,
    val payload: PageContentPayload,
  )

  private val pendingByPageId = ConcurrentHashMap<String, PendingSave>()
  private val debounceJobs = ConcurrentHashMap<String, Job>()
  private val saveMutex = Mutex()

  private val _saveStatus = MutableStateFlow<SaveStatus>(SaveStatus.Idle)
  val saveStatus: StateFlow<SaveStatus> = _saveStatus.asStateFlow()

  fun schedulePageSave(relativePath: String, payload: PageContentPayload) {
    pendingByPageId[payload.pageId] = PendingSave(relativePath, payload)
    _saveStatus.value = SaveStatus.Saving

    debounceJobs[payload.pageId]?.cancel()
    debounceJobs[payload.pageId] = scope.launch {
      delay(debounceMs)
      flushPage(payload.pageId)
    }
  }

  suspend fun flushPage(pageId: String): Result<Unit> = saveMutex.withLock {
    val callerJob = currentCoroutineContext()[Job]
    val scheduledJob = debounceJobs.remove(pageId)
    if (scheduledJob != null && scheduledJob != callerJob) {
      scheduledJob.cancel()
    }
    val pending = pendingByPageId.remove(pageId) ?: return Result.success(Unit)
    return persistPending(pending)
  }

  suspend fun flushAll(): Result<Unit> = saveMutex.withLock {
    val callerJob = currentCoroutineContext()[Job]
    debounceJobs.values.forEach { job ->
      if (job != callerJob) job.cancel()
    }
    debounceJobs.clear()
    val snapshot = pendingByPageId.values.toList()
    pendingByPageId.clear()

    var firstFailure: Throwable? = null
    for (item in snapshot) {
      val res = persistPending(item)
      if (res.isFailure && firstFailure == null) {
        firstFailure = res.exceptionOrNull()
      }
    }
    return if (firstFailure != null) Result.failure(firstFailure) else Result.success(Unit)
  }

  fun flushAllAsync() {
    scope.launch { flushAll() }
  }

  private suspend fun persistPending(pending: PendingSave): Result<Unit> {
    _saveStatus.value = SaveStatus.Saving
    val writeResult = fileStore.writePageContent(pending.relativePath, pending.payload)
    return writeResult.fold(
      onSuccess = { savedAt ->
        runCatching {
          pageDao.markSaved(pending.payload.pageId, savedAt)
          val count = pageDao.getPagesForDocument(pending.payload.documentId).size
          documentDao.touchDocument(pending.payload.documentId, count, savedAt)
          _saveStatus.value = SaveStatus.Saved(savedAt)
        }.onFailure { err ->
          _saveStatus.value = SaveStatus.Error(err.localizedMessage ?: "Failed to update index")
        }
      },
      onFailure = { err ->
        // Preserve failed payload for retry unless a newer edit has already superseded it
        pendingByPageId.putIfAbsent(pending.payload.pageId, pending)
        _saveStatus.value = SaveStatus.Error(err.localizedMessage ?: "Failed to save page")
        Result.failure(err)
      },
    )
  }
}
