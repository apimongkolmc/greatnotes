package com.example.greatnotes

import com.example.greatnotes.core.audio.AudioBookmark
import com.example.greatnotes.core.audio.AudioBookmarkSerializer
import com.example.greatnotes.core.backup.BackupArchiveCodec
import com.example.greatnotes.core.backup.BackupFolderRecord
import com.example.greatnotes.core.backup.GreatnotesBackupManifest
import com.example.greatnotes.core.handwriting.EraserEngine
import com.example.greatnotes.core.handwriting.EraserMode
import com.example.greatnotes.core.handwriting.StrokeGeometry
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.TapeStripObject
import com.example.greatnotes.core.model.TextBoxObject
import com.example.greatnotes.core.model.TypedBlock
import com.example.greatnotes.core.model.TypedBlockType
import com.example.greatnotes.core.rendering.ViewportController
import com.example.greatnotes.core.storage.AtomicFileStore
import com.example.greatnotes.core.storage.FlashcardEntity
import com.example.greatnotes.core.study.Sm2Scheduler
import com.example.greatnotes.core.study.StudyRating
import com.example.greatnotes.core.typedoc.TypedDocumentHelper
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage6AdvancedFeaturesUnitTest {

  @Test
  fun sm2Scheduler_intervalsEaseFloorLapseAndDeckStats() {
    val t0 = 1_700_000_000_000L

    // First GOOD review -> rep 1, 1 day
    val r1 = Sm2Scheduler.scheduleReview(0, 0, 2.5f, StudyRating.GOOD, t0)
    assertEquals(1, r1.repetition)
    assertEquals(1, r1.intervalDays)
    assertEquals(2.5f, r1.easeFactor, 0.01f)

    // Second GOOD review -> rep 2, 6 days
    val r2 = Sm2Scheduler.scheduleReview(r1.repetition, r1.intervalDays, r1.easeFactor, StudyRating.GOOD, t0)
    assertEquals(2, r2.repetition)
    assertEquals(6, r2.intervalDays)

    // Third GOOD review -> rep 3, ~15 days
    val r3 = Sm2Scheduler.scheduleReview(r2.repetition, r2.intervalDays, r2.easeFactor, StudyRating.GOOD, t0)
    assertEquals(3, r3.repetition)
    assertTrue(r3.intervalDays >= 14)

    // AGAIN lapse resets repetition & schedules 10 minutes ahead while clamping ease >= 1.3f
    val lapsed = Sm2Scheduler.scheduleReview(3, 15, 1.32f, StudyRating.AGAIN, t0)
    assertEquals(0, lapsed.repetition)
    assertEquals(0, lapsed.intervalDays)
    assertTrue(lapsed.easeFactor >= 1.3f)
    assertEquals(t0 + 10 * 60_000L, lapsed.nextReviewAtMs)

    // Deck progress stats
    val cards = listOf(
      FlashcardEntity(id = "c1", deckId = "d1", front = "F1", back = "B1", repetition = 0, intervalDays = 0, nextReviewAtMs = t0 - 1000L, lastReviewedAtMs = null),
      FlashcardEntity(id = "c2", deckId = "d1", front = "F2", back = "B2", repetition = 4, intervalDays = 14, nextReviewAtMs = t0 + 86_400_000L, lastReviewedAtMs = t0 - 5000L),
    )
    val stats = Sm2Scheduler.computeDeckStats(cards, nowMs = t0)
    assertEquals(2, stats.totalCards)
    assertEquals(1, stats.dueCards)
    assertEquals(1, stats.masteredCards)
    assertEquals(1, stats.newCards)
  }

  @Test
  fun sm2Scheduler_extractsFlashcardsFromTextBoxesAndTypedBlocks() {
    val payload = PageContentPayload(
      pageId = "p1",
      documentId = "d1",
      textBoxes = listOf(
        TextBoxObject(
          id = "tb1",
          text = "Q: What is the powerhouse of the cell?\nA: Mitochondria\nATP: Adenosine triphosphate",
        ),
      ),
      typedBlocks = listOf(
        TypedBlock(id = "b1", type = TypedBlockType.BULLET, text = "Osmosis => Diffusion of water across a membrane"),
        TypedBlock(id = "b2", type = TypedBlockType.PARAGRAPH, text = "ATP: Duplicate should be deduplicated"),
      ),
    )

    val extracted = Sm2Scheduler.extractFromPageContent(payload)
    assertEquals(3, extracted.size)
    assertEquals("What is the powerhouse of the cell?", extracted[0].front)
    assertEquals("Mitochondria", extracted[0].back)
    assertEquals("ATP", extracted[1].front)
    assertEquals("Osmosis", extracted[2].front)
  }

  @Test
  fun pageContentV3_tapeAndTypedBlocksRoundTripAndV2Compat() = runBlocking {
    val tempDir = Files.createTempDirectory("gn_stage6_test").toFile()
    try {
      val store = AtomicFileStore(tempDir)
      val payload = PageContentPayload(
        pageId = "page_v3",
        documentId = "doc_v3",
        tapes = listOf(
          TapeStripObject(id = "t1", x = 40f, y = 120f, width = 160f, height = 28f, colorArgb = 0xFF7C3AEDL, isRevealed = false, zIndex = 5),
        ),
        typedBlocks = listOf(
          TypedBlock(id = "blk1", type = TypedBlockType.HEADING_1, text = "Lecture 6", isBold = true),
          TypedBlock(id = "blk2", type = TypedBlockType.CHECKLIST, text = "Review flashcards", isChecked = true),
        ),
        plainTextBody = "Lecture 6\n[x] Review flashcards",
      )

      val relPath = store.relativePagePath("doc_v3", "page_v3")
      store.writePageContent(relPath, payload).getOrThrow()
      val restored = store.readPageContent(relPath, "doc_v3", "page_v3").getOrThrow()
      assertEquals(PageContentPayload.CURRENT_SCHEMA_VERSION, restored.schemaVersion)
      assertEquals(1, restored.tapes.size)
      assertEquals("t1", restored.tapes[0].id)
      assertEquals(2, restored.typedBlocks.size)
      assertTrue(restored.typedBlocks[1].isChecked)

      // Legacy v2 payload without tapes/typedBlocks fields should deserialize cleanly
      val v2Path = store.relativePagePath("doc_v2", "page_v2")
      val legacyV2Json = """{"schemaVersion":2,"pageId":"page_v2","documentId":"doc_v2","plainTextBody":"Old note"}"""
      store.writeBytesAtomically(v2Path, legacyV2Json.toByteArray(Charsets.UTF_8)).getOrThrow()
      val migrated = store.readPageContent(v2Path, "doc_v2", "page_v2").getOrThrow()
      assertEquals("Old note", migrated.plainTextBody)
      assertTrue(migrated.tapes.isEmpty())
      assertTrue(migrated.typedBlocks.isEmpty())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun typedDocumentHelper_plainTextMirroringAndWordChecklistStats() {
    val blocks = listOf(
      TypedBlock(id = "1", type = TypedBlockType.HEADING_1, text = "Study Plan"),
      TypedBlock(id = "2", type = TypedBlockType.CHECKLIST, text = "Read chapter four", isChecked = true),
      TypedBlock(id = "3", type = TypedBlockType.CHECKLIST, text = "Practice problems", isChecked = false),
      TypedBlock(id = "4", type = TypedBlockType.DIVIDER),
    )

    val stats = TypedDocumentHelper.computeStats(blocks)
    assertEquals(7, stats.wordCount)
    assertEquals(4, stats.blockCount)
    assertEquals(1, stats.completedChecklistCount)
    assertEquals(2, stats.totalChecklistCount)

    val base = PageContentPayload(pageId = "p1", documentId = "d1")
    val updated = TypedDocumentHelper.applyBlocksToPayload(base, blocks)
    assertTrue(updated.plainTextBody.contains("[x] Read chapter four"))
    assertTrue(updated.plainTextBody.contains("[ ] Practice problems"))
  }

  @Test
  fun viewportController_infiniteCanvasZoomAndFitToRect() {
    val vp = ViewportController(minScale = 0.15f, maxScale = 6.0f)
    vp.centerOnOrigin(1000f, 800f, scale = 1f)
    assertEquals(500f, vp.state.offsetX, 0.5f)
    assertEquals(400f, vp.state.offsetY, 0.5f)
    assertEquals(0f, vp.screenToPageX(500f), 0.5f)

    // Wide zoom out down to 0.15f
    vp.zoomAround(0.10f, 500f, 400f)
    assertEquals(0.15f, vp.state.scale, 0.001f)

    // Content in negative world quadrant
    val payload = PageContentPayload(
      pageId = "wb",
      documentId = "wb_doc",
      shapes = listOf(
        ShapeObject(id = "s1", type = ShapeType.RECTANGLE, startX = -800f, startY = -500f, endX = -200f, endY = -100f),
      ),
    )
    val bounds = StrokeGeometry.computeContentBounds(payload)
    assertNotNull(bounds)
    vp.fitToRect(1000f, 800f, bounds ?: CanvasRect(-800f, -500f, -200f, -100f))
    // Center of shape (-500, -300) should map to screen center (500, 400)
    assertEquals(500f, vp.pageToScreenX(-500f), 1.5f)
    assertEquals(400f, vp.pageToScreenY(-300f), 1.5f)
  }

  @Test
  fun audioBookmarkSerializer_roundTripAndDurationFormatting() {
    val bookmarks = listOf(
      AudioBookmark(id = "bm1", timestampMs = 12_500L, pageId = "p1", pageNumber = 1, label = "Intro"),
      AudioBookmark(id = "bm2", timestampMs = 125_000L, pageId = "p2", pageNumber = 2, label = "Key Formula"),
    )
    val json = AudioBookmarkSerializer.toJson(bookmarks)
    val decoded = AudioBookmarkSerializer.fromJson(json)
    assertEquals(2, decoded.size)
    assertEquals(125_000L, decoded[1].timestampMs)
    assertEquals("00:12", AudioBookmarkSerializer.formatDuration(12_500L))
    assertEquals("02:05", AudioBookmarkSerializer.formatDuration(125_000L))
  }

  @Test
  fun eraserEngine_objectEraserRemovesUnlockedStudyTapeAndKeepsLocked() {
    val unlocked = TapeStripObject(id = "t_open", x = 100f, y = 100f, width = 120f, height = 28f, isLocked = false)
    val locked = TapeStripObject(id = "t_lock", x = 100f, y = 200f, width = 120f, height = 28f, isLocked = true)
    val payload = PageContentPayload(pageId = "p1", documentId = "d1", tapes = listOf(unlocked, locked))

    val r1 = EraserEngine.applyEraser(payload, 150f, 114f, 12f, EraserMode.OBJECT)
    assertTrue(r1.changed)
    assertEquals(1, r1.payload.tapes.size)
    assertEquals("t_lock", r1.payload.tapes.first().id)

    val r2 = EraserEngine.applyEraser(r1.payload, 150f, 214f, 12f, EraserMode.OBJECT)
    assertFalse(r2.changed)
    assertEquals(1, r2.payload.tapes.size)
  }

  @Test
  fun backupArchiveCodec_roundTripsManifestAndBlocksZipSlipPaths() {
    val manifest = GreatnotesBackupManifest(
      appVersion = "1.0.0-prev1",
      folders = listOf(BackupFolderRecord(id = "f1", name = "University")),
    )
    val encoded = BackupArchiveCodec.encodeManifest(manifest)
    val decoded = BackupArchiveCodec.decodeManifest(encoded)
    assertEquals("1.0.0-prev1", decoded.appVersion)
    assertEquals(1, decoded.folders.size)
    assertEquals("University", decoded.folders.first().name)

    // Zip-slip path traversal rejection
    assertEquals("greatnotes_data/pages/p1.json", BackupArchiveCodec.sanitizeRelativePath("greatnotes_data/pages/p1.json"))
    assertEquals(null, BackupArchiveCodec.sanitizeRelativePath("../etc/passwd"))
    assertEquals(null, BackupArchiveCodec.sanitizeRelativePath("greatnotes_data/../../evil.txt"))
    assertEquals(null, BackupArchiveCodec.sanitizeRelativePath("C:/windows/system32"))
  }
}
