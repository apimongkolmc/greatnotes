package com.example.greatnotes

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.storage.AtomicFileStore
import com.example.greatnotes.core.storage.AutoSaveCoordinator
import com.example.greatnotes.core.storage.CreateNotebookRequest
import com.example.greatnotes.core.storage.GreatnotesDatabase
import com.example.greatnotes.core.storage.LibraryRepository
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FoundationRobolectricTest {

  private lateinit var db: GreatnotesDatabase
  private lateinit var tempDir: java.io.File
  private lateinit var fileStore: AtomicFileStore
  private lateinit var repository: LibraryRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, GreatnotesDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    tempDir = Files.createTempDirectory("greatnotes_robo_").toFile()
    fileStore = AtomicFileStore(tempDir)
    repository = LibraryRepository(db, fileStore)
  }

  @After
  fun tearDown() {
    db.close()
    tempDir.deleteRecursively()
  }

  @Test
  fun folderDocumentCrud_trashRestore_and_autoSaveFlush() = runTest {
    val folder = repository.createFolder("Linear Algebra", null, 0xFF2563EBL)
    val doc = repository.createDocument(
      CreateNotebookRequest(
        title = "Eigenvalues Notes",
        folderId = folder.id,
        type = DocumentType.NOTEBOOK,
      ),
    )

    val docsInFolder = repository.observeDocumentsIn(folder.id).first()
    assertEquals(1, docsInFolder.size)
    assertEquals("Eigenvalues Notes", docsInFolder.first().title)

    // Deleting folder without trashContainedDocs moves document safely to parent (root)
    repository.moveFolderToTrash(folder.id, trashContainedDocuments = false)
    val rootDocs = repository.observeDocumentsIn(null).first()
    assertEquals(1, rootDocs.size)
    assertEquals(doc.id, rootDocs.first().id)

    // Move document to trash and restore
    repository.moveDocumentToTrash(doc.id)
    assertEquals(1, repository.observeTrashedDocuments().first().size)
    repository.restoreDocument(doc.id)
    assertEquals(0, repository.observeTrashedDocuments().first().size)

    // Autosave coordinator flushes strokes atomically and updates page version
    val page = repository.getPagesForDocument(doc.id).first()
    val coordinator = AutoSaveCoordinator(
      fileStore = fileStore,
      pageDao = db.pageDao(),
      documentDao = db.documentDao(),
      debounceMs = 10_000L,
    )
    val stroke = InkStroke(id = "st-1", points = listOf(StrokePoint(42f, 84f, 0.9f, 0f, 0L)))
    coordinator.schedulePageSave(
      page.contentFilePath,
      PageContentPayload(pageId = page.id, documentId = doc.id, strokes = listOf(stroke)),
    )
    val flushResult = coordinator.flushAll()
    assertTrue(flushResult.isSuccess)

    val reloaded = repository.readPageContent(page).getOrThrow()
    assertEquals(1, reloaded.strokes.size)
    assertEquals("st-1", reloaded.strokes.first().id)

    // FTS search finds document by title
    val hits = repository.searchLocal("Eigenvalues")
    assertTrue(hits.any { it.documentId == doc.id })

    // Duplicate preserves strokes
    val duplicated = repository.duplicateDocument(doc.id)
    assertNotNull(duplicated)
    val dupPage = repository.getPagesForDocument(duplicated!!.id).first()
    val dupContent = repository.readPageContent(dupPage).getOrThrow()
    assertEquals(1, dupContent.strokes.size)
  }
}
