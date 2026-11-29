package com.example.greatnotes

import com.example.greatnotes.core.handwriting.EraserEngine
import com.example.greatnotes.core.handwriting.EraserMode
import com.example.greatnotes.core.handwriting.LassoEngine
import com.example.greatnotes.core.handwriting.LayerAction
import com.example.greatnotes.core.handwriting.SelectionFilter
import com.example.greatnotes.core.handwriting.StrokeGeometry
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.HyperlinkObject
import com.example.greatnotes.core.model.ImageObject
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.SaveStatus
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.model.TextAlignMode
import com.example.greatnotes.core.model.TextBoxObject
import com.example.greatnotes.core.storage.AtomicFileStore
import com.example.greatnotes.core.storage.AutoSaveCoordinator
import com.example.greatnotes.core.storage.DocumentDao
import com.example.greatnotes.core.storage.DocumentEntity
import com.example.greatnotes.core.storage.PageDao
import com.example.greatnotes.core.storage.PageEntity
import java.nio.file.Files
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests verifying Stage 5 Document Features:
 * - PageContentPayload v2 serialization & v1 backwards compatibility via AtomicFileStore
 * - Multi-object Lasso selection, filters, transforms, lock/unlock, layer ordering across 5 object types
 * - Reusable Elements snapshot normalization, .gne persistence, and stamping with new IDs
 * - Object Eraser handling of unlocked vs locked text boxes, images, and hyperlinks
 */
class DocumentFeaturesUnitTest {

  private fun sampleRichPayload(): PageContentPayload {
    val stroke = InkStroke(
      id = "s1",
      tool = StrokeToolType.PEN,
      colorArgb = 0xFF171A21L,
      baseWidthPt = 2.6f,
      zIndex = 1,
      points = listOf(StrokePoint(40f, 40f), StrokePoint(80f, 40f)),
    )
    val shape = ShapeObject(
      id = "sh1",
      type = ShapeType.RECTANGLE,
      startX = 100f,
      startY = 100f,
      endX = 180f,
      endY = 160f,
      zIndex = 2,
    )
    val textBox = TextBoxObject(
      id = "tb1",
      x = 200f,
      y = 100f,
      width = 180f,
      height = 60f,
      text = "Stage 5 Rich Text",
      fontFamily = "serif",
      fontSizePt = 18f,
      isBold = true,
      isItalic = true,
      isUnderline = true,
      textAlign = TextAlignMode.CENTER,
      textColorArgb = 0xFF1F4DD8L,
      backgroundColorArgb = 0xFFFFF7C2L,
      borderColorArgb = 0xFFD97706L,
      zIndex = 3,
    )
    val image = ImageObject(
      id = "img1",
      relativePath = "docs/doc-1/media/sample.png",
      x = 120f,
      y = 220f,
      width = 200f,
      height = 140f,
      cropLeft = 0.1f,
      cropTop = 0.05f,
      cropRight = 0.9f,
      cropBottom = 0.95f,
      opacity = 0.85f,
      rotationDeg = 12f,
      zIndex = 4,
    )
    val link = HyperlinkObject(
      id = "lk1",
      x = 200f,
      y = 390f,
      width = 160f,
      height = 34f,
      label = "Go to Page 3",
      targetPageId = "page-3",
      accentColorArgb = 0xFF1F4DD8L,
      zIndex = 5,
    )
    return PageContentPayload(
      pageId = "page-1",
      documentId = "doc-1",
      strokes = listOf(stroke),
      shapes = listOf(shape),
      textBoxes = listOf(textBox),
      images = listOf(image),
      hyperlinks = listOf(link),
    )
  }

  @Test
  fun pageContentV2_roundTripAndV1BackwardsCompatibility() = runBlocking {
    val tempRoot = Files.createTempDirectory("greatnotes_stage5_test").toFile()
    try {
      val store = AtomicFileStore(tempRoot)
      val payload = sampleRichPayload()
      val relPath = store.relativePagePath("doc-1", "page-1")

      assertTrue(store.writePageContent(relPath, payload).isSuccess)
      val loaded = store.readPageContent(relPath, "doc-1", "page-1").getOrThrow()

      assertEquals(PageContentPayload.CURRENT_SCHEMA_VERSION, loaded.schemaVersion)
      assertEquals(1, loaded.textBoxes.size)
      assertEquals("Stage 5 Rich Text", loaded.textBoxes.first().text)
      assertEquals(TextAlignMode.CENTER, loaded.textBoxes.first().textAlign)
      assertEquals(1, loaded.images.size)
      assertEquals(0.85f, loaded.images.first().opacity, 0.001f)
      assertEquals(0.1f, loaded.images.first().cropLeft, 0.001f)
      assertEquals(1, loaded.hyperlinks.size)
      assertEquals("page-3", loaded.hyperlinks.first().targetPageId)

      // Backwards compatibility: v1 JSON payload without textBoxes/images/hyperlinks fields
      val v1Path = store.relativePagePath("doc-1", "legacy-page")
      val v1File = store.resolveRelative(v1Path)
      v1File.parentFile?.mkdirs()
      v1File.writeText(
        """{"schemaVersion":1,"pageId":"legacy-page","documentId":"doc-1","strokes":[],"shapes":[],"plainTextBody":"hello","updatedAtMs":1000}""",
      )
      val legacyLoaded = store.readPageContent(v1Path, "doc-1", "legacy-page").getOrThrow()
      assertEquals(1, legacyLoaded.schemaVersion)
      assertTrue(legacyLoaded.textBoxes.isEmpty())
      assertTrue(legacyLoaded.images.isEmpty())
      assertTrue(legacyLoaded.hyperlinks.isEmpty())
      assertEquals("hello", legacyLoaded.plainTextBody)
    } finally {
      tempRoot.deleteRecursively()
    }
  }

  @Test
  fun lassoEngine_filtersTransformLockAndLayerAcrossAllFiveObjectTypes() {
    val payload = sampleRichPayload()
    val fullRect = CanvasRect(0f, 0f, 500f, 500f)

    // Filter only text + links
    val filteredSel = LassoEngine.selectRectangle(
      payload = payload,
      rect = fullRect,
      filter = SelectionFilter(
        includeHandwriting = false,
        includeShapes = false,
        includeText = true,
        includeImages = false,
        includeLinks = true,
      ),
    )
    assertEquals(2, filteredSel.count)
    assertEquals(setOf("tb1"), filteredSel.textBoxIds)
    assertEquals(setOf("lk1"), filteredSel.hyperlinkIds)

    // Select all 5 types
    val allSel = LassoEngine.selectRectangle(payload, fullRect, SelectionFilter())
    assertEquals(5, allSel.count)

    // Translate all objects by (+20, +30)
    val translated = LassoEngine.translateSelection(payload, allSel, dx = 20f, dy = 30f)
    assertEquals(220f, translated.textBoxes.first().x, 0.01f)
    assertEquals(130f, translated.textBoxes.first().y, 0.01f)
    assertEquals(140f, translated.images.first().x, 0.01f)
    assertEquals(250f, translated.images.first().y, 0.01f)
    assertEquals(220f, translated.hyperlinks.first().x, 0.01f)
    assertEquals(420f, translated.hyperlinks.first().y, 0.01f)

    // Bring textBox to front above hyperlink (zIndex 5 -> 6)
    val textOnlySel = LassoEngine.buildSelectionState(translated, textBoxIds = setOf("tb1"))
    val reordered = LassoEngine.applyLayerAction(translated, textOnlySel, LayerAction.BRING_TO_FRONT)
    assertTrue(reordered.textBoxes.first().zIndex > reordered.hyperlinks.first().zIndex)

    // Lock textBox and verify delete respects lock
    val locked = LassoEngine.setSelectionLocked(reordered, textOnlySel, locked = true)
    assertTrue(locked.textBoxes.first().isLocked)
    val afterDeleteAttempt = LassoEngine.deleteSelection(locked, textOnlySel)
    assertEquals(1, afterDeleteAttempt.textBoxes.size)
  }

  @Test
  fun elementsSnapshot_normalizePersistAndStampProducesFreshUnlockedIds() = runBlocking {
    val tempRoot = Files.createTempDirectory("greatnotes_elements_test").toFile()
    try {
      val store = AtomicFileStore(tempRoot)
      val payload = sampleRichPayload()
      val sel = LassoEngine.buildSelectionState(
        payload = payload,
        shapeIds = setOf("sh1"),
        textBoxIds = setOf("tb1"),
      )

      val snapshot = LassoEngine.toElementSnapshot(payload, sel)
      assertNotNull(snapshot)
      val relPath = store.relativeElementPath("elem-1")
      assertTrue(store.writeElementSnapshot(relPath, snapshot!!).isSuccess)
      val restoredSnapshot = store.readElementSnapshot(relPath).getOrThrow()

      val emptyPage = PageContentPayload(pageId = "page-2", documentId = "doc-1")
      val (stampedPage, stampedSel) = LassoEngine.stampElementSnapshot(
        payload = emptyPage,
        snapshot = restoredSnapshot,
        targetCenterX = 300f,
        targetCenterY = 400f,
      )

      assertEquals(1, stampedPage.shapes.size)
      assertEquals(1, stampedPage.textBoxes.size)
      assertEquals(2, stampedSel.count)
      assertNotEquals("sh1", stampedPage.shapes.first().id)
      assertNotEquals("tb1", stampedPage.textBoxes.first().id)
      assertFalse(stampedPage.textBoxes.first().isLocked)
      val bounds = checkNotNull(stampedSel.bounds)
      assertEquals(300f, bounds.centerX, 2f)
      assertEquals(400f, bounds.centerY, 2f)
    } finally {
      tempRoot.deleteRecursively()
    }
  }

  @Test
  fun objectEraser_erasesUnlockedDocumentObjectsAndProtectsLockedObjects() {
    val payload = sampleRichPayload()

    // Erase unlocked textBox at its center (290, 130)
    val textEraseResult = EraserEngine.applyEraser(payload, eraserX = 290f, eraserY = 130f, eraserRadiusPt = 14f, mode = EraserMode.OBJECT)
    assertTrue(textEraseResult.changed)
    assertTrue(textEraseResult.payload.textBoxes.isEmpty())
    assertEquals(1, textEraseResult.payload.images.size)

    // Lock the image, then try to erase it at its center (220, 290)
    val imgSel = LassoEngine.buildSelectionState(textEraseResult.payload, imageIds = setOf("img1"))
    val withLockedImage = LassoEngine.setSelectionLocked(textEraseResult.payload, imgSel, locked = true)
    val lockedAttempt = EraserEngine.applyEraser(withLockedImage, eraserX = 220f, eraserY = 290f, eraserRadiusPt = 16f, mode = EraserMode.OBJECT)
    assertFalse(lockedAttempt.changed)
    assertEquals(1, lockedAttempt.payload.images.size)

    // Erase unlocked hyperlink at its center (280, 407)
    val linkEraseResult = EraserEngine.applyEraser(lockedAttempt.payload, eraserX = 280f, eraserY = 407f, eraserRadiusPt = 14f, mode = EraserMode.OBJECT)
    assertTrue(linkEraseResult.changed)
    assertTrue(linkEraseResult.payload.hyperlinks.isEmpty())
  }

  @Test
  fun autoSaveCoordinator_debouncedFlushWritesToDiskWithoutSelfCancelling() = runBlocking {
    val tempRoot = Files.createTempDirectory("greatnotes_autosave_regression").toFile()
    val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val store = AtomicFileStore(tempRoot)
      var markedSavedPageId: String? = null
      var touchedDocumentId: String? = null
      var touchedPageCount = -1

      val fakePageDao = object : PageDao {
        override fun observePagesForDocument(documentId: String): Flow<List<PageEntity>> = emptyFlow()
        override suspend fun getPagesForDocument(documentId: String): List<PageEntity> = listOf(
          PageEntity(
            id = "page-1",
            documentId = documentId,
            pageIndex = 0,
            templateId = "ruled_narrow",
            widthPt = 595f,
            heightPt = 842f,
            contentFilePath = store.relativePagePath(documentId, "page-1"),
          ),
        )
        override suspend fun getById(pageId: String): PageEntity? = null
        override suspend fun getAllPages(): List<PageEntity> = emptyList()
        override suspend fun upsert(page: PageEntity) {}
        override suspend fun upsertAll(pages: List<PageEntity>) {}
        override suspend fun markSaved(pageId: String, now: Long) { markedSavedPageId = pageId }
        override suspend fun setBookmarked(pageId: String, bookmarked: Boolean) {}
        override suspend fun deletePage(pageId: String) {}
      }

      val fakeDocDao = object : DocumentDao {
        override fun observeDocumentsInFolder(folderId: String?): Flow<List<DocumentEntity>> = emptyFlow()
        override fun observeAllActiveDocuments(): Flow<List<DocumentEntity>> = emptyFlow()
        override fun observeFavoriteDocuments(): Flow<List<DocumentEntity>> = emptyFlow()
        override fun observeRecentDocuments(): Flow<List<DocumentEntity>> = emptyFlow()
        override fun observeSharedDocuments(): Flow<List<DocumentEntity>> = emptyFlow()
        override fun observeTrashedDocuments(): Flow<List<DocumentEntity>> = emptyFlow()
        override fun observeById(documentId: String): Flow<DocumentEntity?> = emptyFlow()
        override suspend fun getById(documentId: String): DocumentEntity? = null
        override suspend fun getAllTrashed(): List<DocumentEntity> = emptyList()
        override suspend fun getAllDocuments(): List<DocumentEntity> = emptyList()
        override suspend fun setShared(documentId: String, shared: Boolean, now: Long) {}
        override suspend fun getActiveInFolder(folderId: String): List<DocumentEntity> = emptyList()
        override suspend fun upsert(document: DocumentEntity) {}
        override suspend fun update(document: DocumentEntity) {}
        override suspend fun reparentDocuments(oldFolderId: String, newFolderId: String?, now: Long) {}
        override suspend fun trashDocumentsInFolder(folderId: String, deletedAt: Long) {}
        override suspend fun moveToTrash(documentId: String, deletedAt: Long) {}
        override suspend fun restoreFromTrash(documentId: String, now: Long) {}
        override suspend fun markOpened(documentId: String, now: Long) {}
        override suspend fun touchDocument(documentId: String, pageCount: Int, now: Long) {
          touchedDocumentId = documentId
          touchedPageCount = pageCount
        }
        override suspend fun deletePermanently(documentId: String) {}
        override suspend fun emptyTrashedDocuments() {}
      }

      val coordinator = AutoSaveCoordinator(
        fileStore = store,
        pageDao = fakePageDao,
        documentDao = fakeDocDao,
        scope = testScope,
        debounceMs = 60L,
      )

      val payload = sampleRichPayload()
      val relPath = store.relativePagePath("doc-1", "page-1")
      coordinator.schedulePageSave(relPath, payload)

      // Wait for debounce timer to trigger flushPage on its own coroutine without self-cancelling
      var waitedMs = 0L
      while (coordinator.saveStatus.value !is SaveStatus.Saved && waitedMs < 1500L) {
        delay(30L)
        waitedMs += 30L
      }

      assertTrue("Expected SaveStatus.Saved, got ${coordinator.saveStatus.value}", coordinator.saveStatus.value is SaveStatus.Saved)
      assertEquals("page-1", markedSavedPageId)
      assertEquals("doc-1", touchedDocumentId)
      assertEquals(1, touchedPageCount)
      assertTrue(store.resolveRelative(relPath).exists())
      val loaded = store.readPageContent(relPath, "doc-1", "page-1").getOrThrow()
      assertEquals("Stage 5 Rich Text", loaded.textBoxes.first().text)
    } finally {
      testScope.cancel()
      tempRoot.deleteRecursively()
    }
  }

  @Test
  fun lassoEngine_rotateRectanglePreservesDimensionsAndRotatedHitTestWorks() {
    val rect = ShapeObject(
      id = "rect-1",
      type = ShapeType.RECTANGLE,
      startX = 100f,
      startY = 100f,
      endX = 200f, // width = 100
      endY = 160f, // height = 60
      strokeWidthPt = 2f,
      zIndex = 1,
    )
    val payload = PageContentPayload(pageId = "p1", documentId = "d1", shapes = listOf(rect))
    val sel = LassoEngine.buildSelectionState(payload, shapeIds = setOf("rect-1"))

    // Rotate 90 degrees around center (150, 130)
    val rotatedPayload = LassoEngine.rotateSelection(payload, sel, deltaDegrees = 90f, pivotX = 150f, pivotY = 130f)
    val rotated = rotatedPayload.shapes.first()

    // Unrotated width/height must remain 100x60 while rotationDeg becomes 90°
    assertEquals(100f, abs(rotated.endX - rotated.startX), 0.01f)
    assertEquals(60f, abs(rotated.endY - rotated.startY), 0.01f)
    assertEquals(90f, rotated.rotationDeg, 0.01f)

    // After 90° rotation around (150, 130), the 100pt-wide box spans vertically from y=80 to y=180 and horizontally x=120..180
    assertTrue(StrokeGeometry.shapeHitTest(rotated, x = 150f, y = 80f, tolerancePt = 6f))
    assertTrue(StrokeGeometry.shapeHitTest(rotated, x = 180f, y = 130f, tolerancePt = 6f))
    // Old unrotated far-right edge (200, 130) is now outside the rotated rectangle
    assertFalse(StrokeGeometry.shapeHitTest(rotated, x = 200f, y = 130f, tolerancePt = 4f))
  }

  @Test
  fun lassoEngine_selectAtPointSelectsTopMostFilteredObject() {
    val rotatedBox = TextBoxObject(
      id = "tb-rot",
      x = 100f,
      y = 100f,
      width = 120f,
      height = 40f,
      text = "Rotated Box",
      rotationDeg = 90f, // Centered at (160, 120), spans x=140..180, y=60..180
      zIndex = 2,
    )
    val underlyingImage = ImageObject(
      id = "img-under",
      relativePath = "docs/d1/media/pic.png",
      x = 120f,
      y = 80f,
      width = 80f,
      height = 80f,
      zIndex = 1,
    )
    val payload = PageContentPayload(
      pageId = "p1",
      documentId = "d1",
      textBoxes = listOf(rotatedBox),
      images = listOf(underlyingImage),
    )

    // Tapping (160, 68) hits the rotated text box top extension (which is outside the unrotated y=100..140 box)
    val hitText = LassoEngine.selectAtPoint(payload, x = 160f, y = 68f, filter = SelectionFilter(), tolerancePt = 4f)
    assertEquals(setOf("tb-rot"), hitText.textBoxIds)

    // When text filter is disabled, tapping the overlapping center (160, 120) selects the underlying image
    val hitImage = LassoEngine.selectAtPoint(
      payload,
      x = 160f,
      y = 120f,
      filter = SelectionFilter(includeText = false, includeImages = true),
      tolerancePt = 4f,
    )
    assertEquals(setOf("img-under"), hitImage.imageIds)
    assertTrue(hitImage.textBoxIds.isEmpty())
  }
}
