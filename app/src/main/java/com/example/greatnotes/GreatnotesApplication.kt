package com.example.greatnotes

import android.app.Application
import com.example.greatnotes.core.audio.AudioNoteManager
import com.example.greatnotes.core.audio.AudioNotesRepository
import com.example.greatnotes.core.backup.BackupManager
import com.example.greatnotes.core.storage.AtomicFileStore
import com.example.greatnotes.core.storage.AutoSaveCoordinator
import com.example.greatnotes.core.storage.DocumentFeatureRepository
import com.example.greatnotes.core.storage.GreatnotesDatabase
import com.example.greatnotes.core.storage.LibraryRepository
import com.example.greatnotes.core.storage.RecoveryReport
import com.example.greatnotes.core.storage.SettingsRepository
import com.example.greatnotes.core.study.StudyRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  val database: GreatnotesDatabase = GreatnotesDatabase.getInstance(application)
  val fileStore: AtomicFileStore = AtomicFileStore(application.filesDir)
  val settingsRepository: SettingsRepository = SettingsRepository(application)
  val libraryRepository: LibraryRepository = LibraryRepository(database, fileStore)
  val documentFeatureRepository: DocumentFeatureRepository = DocumentFeatureRepository(database, fileStore)
  val audioNotesRepository: AudioNotesRepository = AudioNotesRepository(database, fileStore)
  val audioNoteManager: AudioNoteManager = AudioNoteManager(application)
  val studyRepository: StudyRepository = StudyRepository(database)
  val backupManager: BackupManager = BackupManager(database, fileStore, documentFeatureRepository)
  val autoSaveCoordinator: AutoSaveCoordinator = AutoSaveCoordinator(
    fileStore = fileStore,
    pageDao = database.pageDao(),
    documentDao = database.documentDao(),
    scope = appScope,
  )

  private val _recoveryReport = MutableStateFlow<RecoveryReport?>(null)
  val recoveryReport: StateFlow<RecoveryReport?> = _recoveryReport.asStateFlow()

  init {
    appScope.launch {
      libraryRepository.seedBuiltInTemplatesIfNeeded()
      documentFeatureRepository.seedBuiltInElementsIfNeeded()
      val report = libraryRepository.runStartupRecovery()
      if (report.orphanedTempFilesCleaned > 0 || report.corruptedPageFilesDetected.isNotEmpty()) {
        _recoveryReport.value = report
      }
    }
  }

  fun dismissRecoveryNotice() {
    _recoveryReport.value = null
  }
}

class GreatnotesApplication : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
  }
}
