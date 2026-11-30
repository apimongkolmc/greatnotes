package com.example.greatnotes.core.backup

import com.example.greatnotes.core.storage.AtomicFileStore
import com.example.greatnotes.core.storage.AudioRecordingEntity
import com.example.greatnotes.core.storage.DocumentEntity
import com.example.greatnotes.core.storage.DocumentFeatureRepository
import com.example.greatnotes.core.storage.DocumentSearchFts
import com.example.greatnotes.core.storage.FlashcardEntity
import com.example.greatnotes.core.storage.FolderEntity
import com.example.greatnotes.core.storage.GreatnotesDatabase
import com.example.greatnotes.core.storage.OutlineItemEntity
import com.example.greatnotes.core.storage.PageEntity
import com.example.greatnotes.core.storage.StudyDeckEntity
import com.example.greatnotes.core.storage.TemplateEntity
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@JsonClass(generateAdapter = true)
data class BackupFolderRecord(
  val id: String,
  val parentId: String? = null,
  val name: String,
  val colorArgb: Long = 0xFF2563EBL,
  val iconName: String = "folder",
  val isFavorite: Boolean = false,
  val sortOrder: Int = 0,
  val createdAt: Long = 0L,
  val updatedAt: Long = 0L,
  val deletedAt: Long? = null,
)

@JsonClass(generateAdapter = true)
data class BackupDocumentRecord(
  val id: String,
  val folderId: String? = null,
  val title: String,
  val type: String,
  val coverId: String,
  val defaultTemplateId: String,
  val defaultPaperColorArgb: Long,
  val defaultPageSize: String,
  val defaultOrientation: String,
  val customWidthPt: Float? = null,
  val customHeightPt: Float? = null,
  val sourcePdfRelativePath: String? = null,
  val isFavorite: Boolean = false,
  val isReadOnly: Boolean = false,
  val isShared: Boolean = false,
  val sortOrder: Int = 0,
  val revision: Long = 1L,
  val syncState: String = "LOCAL_ONLY",
  val pageCount: Int = 1,
  val createdAt: Long = 0L,
  val updatedAt: Long = 0L,
  val lastOpenedAt: Long = 0L,
  val deletedAt: Long? = null,
)

@JsonClass(generateAdapter = true)
data class BackupPageRecord(
  val id: String,
  val documentId: String,
  val pageIndex: Int,
  val widthPt: Float,
  val heightPt: Float,
  val rotationDeg: Int = 0,
  val templateId: String,
  val paperColorArgb: Long,
  val pdfSourcePageIndex: Int? = null,
  val isBookmarked: Boolean = false,
  val contentFilePath: String,
  val thumbnailPath: String? = null,
  val contentVersion: Long = 1L,
  val updatedAt: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class BackupOutlineRecord(
  val id: String,
  val documentId: String,
  val parentOutlineId: String? = null,
  val pageId: String? = null,
  val title: String,
  val sortOrder: Int = 0,
)

@JsonClass(generateAdapter = true)
data class BackupTemplateRecord(
  val id: String,
  val name: String,
  val category: String,
  val filePath: String? = null,
  val mimeType: String? = null,
  val widthPt: Float,
  val heightPt: Float,
  val createdAt: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class BackupAudioRecord(
  val id: String,
  val documentId: String,
  val pageId: String? = null,
  val title: String,
  val relativeFilePath: String,
  val durationMs: Long = 0L,
  val bookmarksJson: String = "[]",
  val createdAt: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class BackupStudyDeckRecord(
  val id: String,
  val documentId: String? = null,
  val title: String,
  val description: String = "",
  val createdAt: Long = 0L,
  val updatedAt: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class BackupFlashcardRecord(
  val id: String,
  val deckId: String,
  val pageId: String? = null,
  val front: String,
  val back: String,
  val hint: String = "",
  val repetition: Int = 0,
  val intervalDays: Int = 0,
  val easeFactor: Float = 2.5f,
  val nextReviewAtMs: Long = 0L,
  val lastReviewedAtMs: Long? = null,
  val createdAt: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class GreatnotesBackupManifest(
  val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
  val appVersion: String = "1.0.0-prev5",
  val createdAtMs: Long = System.currentTimeMillis(),
  val folders: List<BackupFolderRecord> = emptyList(),
  val documents: List<BackupDocumentRecord> = emptyList(),
  val pages: List<BackupPageRecord> = emptyList(),
  val outlines: List<BackupOutlineRecord> = emptyList(),
  val customTemplates: List<BackupTemplateRecord> = emptyList(),
  val audioRecordings: List<BackupAudioRecord> = emptyList(),
  val studyDecks: List<BackupStudyDeckRecord> = emptyList(),
  val flashcards: List<BackupFlashcardRecord> = emptyList(),
) {
  companion object {
    const val CURRENT_SCHEMA_VERSION = 1
    const val MANIFEST_ENTRY_NAME = "manifest.json"
    const val FILES_PREFIX = "files/"
  }
}

data class BackupSummary(
  val folderCount: Int,
  val documentCount: Int,
  val pageCount: Int,
  val audioCount: Int,
  val flashcardCount: Int,
  val filesBundled: Int,
)

/**
 * Pure-Kotlin serializer and path guard for Greatnotes editable `.gnbackup` ZIP archives.
 */
object BackupArchiveCodec {
  private val moshi: Moshi = Moshi.Builder()
    .addLast(KotlinJsonAdapterFactory())
    .build()
  private val manifestAdapter = moshi.adapter(GreatnotesBackupManifest::class.java)

  fun encodeManifest(manifest: GreatnotesBackupManifest): ByteArray =
    manifestAdapter.toJson(manifest).toByteArray(Charsets.UTF_8)

  fun decodeManifest(bytes: ByteArray): GreatnotesBackupManifest =
    manifestAdapter.fromJson(bytes.toString(Charsets.UTF_8))
      ?: throw IllegalArgumentException("Invalid or empty Greatnotes backup manifest.")

  /**
   * Validates that a relative path extracted from a ZIP entry cannot escape the app storage root.
   */
  fun sanitizeRelativePath(rawRelative: String): String? {
    val normalized = rawRelative.replace('\\', '/').trimStart('/')
    if (normalized.isEmpty()) return null
    val segments = normalized.split('/')
    if (segments.any { it.isEmpty() || it == "." || it == ".." || it.contains(':') }) {
      return null
    }
    return normalized
  }
}

/**
 * Complete, editable local backup & restore engine for Greatnotes.
 * Preserves full notebook hierarchy, vector ink/shapes/tapes/typed blocks, imported PDFs,
 * embedded images, outlines, audio notes, and SM-2 flashcard progress.
 */
class BackupManager(
  private val database: GreatnotesDatabase,
  private val fileStore: AtomicFileStore,
  private val featureRepository: DocumentFeatureRepository,
) {

  suspend fun exportFullBackup(outputStream: OutputStream): Result<BackupSummary> = withContext(Dispatchers.IO) {
    runCatching {
      val folders = database.folderDao().getAllFolders()
      val documents = database.documentDao().getAllDocuments()
      val pages = database.pageDao().getAllPages()
      val outlines = database.outlineDao().getAllOutlines()
      val customTemplates = database.templateDao().getAllCustomTemplates()
      val audioRecordings = database.audioDao().getAllRecordings()
      val decks = database.studyDao().getAllDecks()
      val cards = database.studyDao().getAllCards()

      val manifest = GreatnotesBackupManifest(
        folders = folders.map {
          BackupFolderRecord(
            id = it.id, parentId = it.parentId, name = it.name, colorArgb = it.colorArgb,
            iconName = it.iconName, isFavorite = it.isFavorite, sortOrder = it.sortOrder,
            createdAt = it.createdAt, updatedAt = it.updatedAt, deletedAt = it.deletedAt,
          )
        },
        documents = documents.map {
          BackupDocumentRecord(
            id = it.id, folderId = it.folderId, title = it.title, type = it.type,
            coverId = it.coverId, defaultTemplateId = it.defaultTemplateId,
            defaultPaperColorArgb = it.defaultPaperColorArgb, defaultPageSize = it.defaultPageSize,
            defaultOrientation = it.defaultOrientation, customWidthPt = it.customWidthPt,
            customHeightPt = it.customHeightPt, sourcePdfRelativePath = it.sourcePdfRelativePath,
            isFavorite = it.isFavorite, isReadOnly = it.isReadOnly, isShared = it.isShared,
            sortOrder = it.sortOrder, revision = it.revision, syncState = it.syncState,
            pageCount = it.pageCount, createdAt = it.createdAt, updatedAt = it.updatedAt,
            lastOpenedAt = it.lastOpenedAt, deletedAt = it.deletedAt,
          )
        },
        pages = pages.map {
          BackupPageRecord(
            id = it.id, documentId = it.documentId, pageIndex = it.pageIndex,
            widthPt = it.widthPt, heightPt = it.heightPt, rotationDeg = it.rotationDeg,
            templateId = it.templateId, paperColorArgb = it.paperColorArgb,
            pdfSourcePageIndex = it.pdfSourcePageIndex, isBookmarked = it.isBookmarked,
            contentFilePath = it.contentFilePath, thumbnailPath = it.thumbnailPath,
            contentVersion = it.contentVersion, updatedAt = it.updatedAt,
          )
        },
        outlines = outlines.map {
          BackupOutlineRecord(
            id = it.id, documentId = it.documentId, parentOutlineId = it.parentOutlineId,
            pageId = it.pageId, title = it.title, sortOrder = it.sortOrder,
          )
        },
        customTemplates = customTemplates.map {
          BackupTemplateRecord(
            id = it.id, name = it.name, category = it.category, filePath = it.filePath,
            mimeType = it.mimeType, widthPt = it.widthPt, heightPt = it.heightPt,
            createdAt = it.createdAt,
          )
        },
        audioRecordings = audioRecordings.map {
          BackupAudioRecord(
            id = it.id, documentId = it.documentId, pageId = it.pageId, title = it.title,
            relativeFilePath = it.relativeFilePath, durationMs = it.durationMs,
            bookmarksJson = it.bookmarksJson, createdAt = it.createdAt,
          )
        },
        studyDecks = decks.map {
          BackupStudyDeckRecord(
            id = it.id, documentId = it.documentId, title = it.title,
            description = it.description, createdAt = it.createdAt, updatedAt = it.updatedAt,
          )
        },
        flashcards = cards.map {
          BackupFlashcardRecord(
            id = it.id, deckId = it.deckId, pageId = it.pageId, front = it.front,
            back = it.back, hint = it.hint, repetition = it.repetition,
            intervalDays = it.intervalDays, easeFactor = it.easeFactor,
            nextReviewAtMs = it.nextReviewAtMs, lastReviewedAtMs = it.lastReviewedAtMs,
            createdAt = it.createdAt,
          )
        },
      )

      var filesBundled = 0
      ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
        zos.putNextEntry(ZipEntry(GreatnotesBackupManifest.MANIFEST_ENTRY_NAME))
        zos.write(BackupArchiveCodec.encodeManifest(manifest))
        zos.closeEntry()

        // Bundle every file under AtomicFileStore.baseDir (docs, pages, PDFs, media, templates, audio)
        val dataRoot = fileStore.baseDir
        if (dataRoot.exists() && dataRoot.isDirectory) {
          dataRoot.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".tmp") }
            .forEach { file ->
              val relFromBaseDir = file.relativeTo(dataRoot).path.replace('\\', '/')
              val safeRel = BackupArchiveCodec.sanitizeRelativePath(relFromBaseDir)
              if (safeRel != null) {
                zos.putNextEntry(ZipEntry(GreatnotesBackupManifest.FILES_PREFIX + safeRel))
                file.inputStream().use { input -> input.copyTo(zos) }
                zos.closeEntry()
                filesBundled++
              }
            }
        }
      }

      BackupSummary(
        folderCount = folders.size,
        documentCount = documents.size,
        pageCount = pages.size,
        audioCount = audioRecordings.size,
        flashcardCount = cards.size,
        filesBundled = filesBundled,
      )
    }
  }

  suspend fun restoreBackup(inputStream: InputStream): Result<BackupSummary> = withContext(Dispatchers.IO) {
    runCatching {
      var manifest: GreatnotesBackupManifest? = null
      var filesRestored = 0

      ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          if (!entry.isDirectory) {
            val name = entry.name
            when {
              name == GreatnotesBackupManifest.MANIFEST_ENTRY_NAME -> {
                val out = ByteArrayOutputStream()
                zis.copyTo(out)
                manifest = BackupArchiveCodec.decodeManifest(out.toByteArray())
              }
              name.startsWith(GreatnotesBackupManifest.FILES_PREFIX) -> {
                val rawRel = name.removePrefix(GreatnotesBackupManifest.FILES_PREFIX)
                val safeRel = BackupArchiveCodec.sanitizeRelativePath(rawRel)
                if (safeRel != null) {
                  val out = ByteArrayOutputStream()
                  zis.copyTo(out)
                  fileStore.writeBytesAtomically(safeRel, out.toByteArray()).getOrThrow()
                  filesRestored++
                }
              }
            }
          }
          zis.closeEntry()
          entry = zis.nextEntry
        }
      }

      val restored = manifest
        ?: throw IllegalArgumentException("Backup file is missing manifest.json.")

      // Upsert in foreign-key-safe topological order
      restored.folders.forEach { f ->
        database.folderDao().upsert(
          FolderEntity(
            id = f.id, parentId = f.parentId, name = f.name, colorArgb = f.colorArgb,
            iconName = f.iconName, isFavorite = f.isFavorite, sortOrder = f.sortOrder,
            createdAt = f.createdAt, updatedAt = f.updatedAt, deletedAt = f.deletedAt,
          ),
        )
      }

      restored.documents.forEach { d ->
        database.documentDao().upsert(
          DocumentEntity(
            id = d.id, folderId = d.folderId, title = d.title, type = d.type,
            coverId = d.coverId, defaultTemplateId = d.defaultTemplateId,
            defaultPaperColorArgb = d.defaultPaperColorArgb, defaultPageSize = d.defaultPageSize,
            defaultOrientation = d.defaultOrientation, customWidthPt = d.customWidthPt,
            customHeightPt = d.customHeightPt, sourcePdfRelativePath = d.sourcePdfRelativePath,
            isFavorite = d.isFavorite, isReadOnly = d.isReadOnly, isShared = d.isShared,
            sortOrder = d.sortOrder, revision = d.revision, syncState = d.syncState,
            pageCount = d.pageCount, createdAt = d.createdAt, updatedAt = d.updatedAt,
            lastOpenedAt = d.lastOpenedAt, deletedAt = d.deletedAt,
          ),
        )
        database.searchDao().deleteForDocumentAndType(d.id, "TITLE")
        database.searchDao().insertEntry(
          DocumentSearchFts(documentId = d.id, pageId = "", sourceType = "TITLE", content = d.title),
        )
      }

      restored.pages.forEach { p ->
        database.pageDao().upsert(
          PageEntity(
            id = p.id, documentId = p.documentId, pageIndex = p.pageIndex,
            widthPt = p.widthPt, heightPt = p.heightPt, rotationDeg = p.rotationDeg,
            templateId = p.templateId, paperColorArgb = p.paperColorArgb,
            pdfSourcePageIndex = p.pdfSourcePageIndex, isBookmarked = p.isBookmarked,
            contentFilePath = p.contentFilePath, thumbnailPath = p.thumbnailPath,
            contentVersion = p.contentVersion, updatedAt = p.updatedAt,
          ),
        )
        // Re-index restored page content for offline FTS4 search
        val payload = fileStore.readPageContent(p.contentFilePath, p.documentId, p.id).getOrNull()
        if (payload != null) {
          featureRepository.indexPageTextBoxes(p.documentId, p.id, payload)
        }
      }

      restored.documents.forEach { d ->
        database.searchDao().deleteForDocumentAndType(d.id, "OUTLINE")
      }
      restored.outlines.forEach { o ->
        database.outlineDao().upsert(
          OutlineItemEntity(
            id = o.id, documentId = o.documentId, parentOutlineId = o.parentOutlineId,
            pageId = o.pageId, title = o.title, sortOrder = o.sortOrder,
          ),
        )
        database.searchDao().insertEntry(
          DocumentSearchFts(
            documentId = o.documentId,
            pageId = o.pageId ?: "",
            sourceType = "OUTLINE",
            content = o.title,
          ),
        )
      }

      restored.customTemplates.forEach { t ->
        database.templateDao().upsert(
          TemplateEntity(
            id = t.id, name = t.name, category = t.category, isBuiltIn = false,
            filePath = t.filePath, mimeType = t.mimeType, widthPt = t.widthPt,
            heightPt = t.heightPt, createdAt = t.createdAt,
          ),
        )
      }

      restored.audioRecordings.forEach { a ->
        database.audioDao().upsert(
          AudioRecordingEntity(
            id = a.id, documentId = a.documentId, pageId = a.pageId, title = a.title,
            relativeFilePath = a.relativeFilePath, durationMs = a.durationMs,
            bookmarksJson = a.bookmarksJson, createdAt = a.createdAt,
          ),
        )
      }

      restored.studyDecks.forEach { deck ->
        database.studyDao().upsertDeck(
          StudyDeckEntity(
            id = deck.id, documentId = deck.documentId, title = deck.title,
            description = deck.description, createdAt = deck.createdAt, updatedAt = deck.updatedAt,
          ),
        )
      }

      restored.flashcards.forEach { card ->
        database.studyDao().upsertCard(
          FlashcardEntity(
            id = card.id, deckId = card.deckId, pageId = card.pageId, front = card.front,
            back = card.back, hint = card.hint, repetition = card.repetition,
            intervalDays = card.intervalDays, easeFactor = card.easeFactor,
            nextReviewAtMs = card.nextReviewAtMs, lastReviewedAtMs = card.lastReviewedAtMs,
            createdAt = card.createdAt,
          ),
        )
      }

      BackupSummary(
        folderCount = restored.folders.size,
        documentCount = restored.documents.size,
        pageCount = restored.pages.size,
        audioCount = restored.audioRecordings.size,
        flashcardCount = restored.flashcards.size,
        filesBundled = filesRestored,
      )
    }
  }

  suspend fun clearExportCache(cacheDir: File): Long = withContext(Dispatchers.IO) {
    val exportsDir = File(cacheDir, "exports")
    if (!exportsDir.exists()) return@withContext 0L
    var freed = 0L
    exportsDir.walkTopDown().filter { it.isFile }.forEach { f ->
      freed += f.length()
      f.delete()
    }
    freed
  }
}
