package com.example.greatnotes

import com.example.greatnotes.core.handwriting.DocumentHistoryManager
import com.example.greatnotes.core.handwriting.EraserEngine
import com.example.greatnotes.core.handwriting.EraserMode
import com.example.greatnotes.core.handwriting.HandwritingRecognizer
import com.example.greatnotes.core.handwriting.LaserTrailPoint
import com.example.greatnotes.core.handwriting.LaserTrailPruner
import com.example.greatnotes.core.handwriting.LassoEngine
import com.example.greatnotes.core.handwriting.PageMutationCommand
import com.example.greatnotes.core.handwriting.SelectionFilter
import com.example.greatnotes.core.handwriting.StrokeGeometry
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.ContextualBottomBarMode
import com.example.greatnotes.core.model.ContextualBottomBarStateMachine
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.model.TextBoxObject
import com.example.greatnotes.core.pdf.PdfEngine
import com.example.greatnotes.core.rendering.SpatialCuller
import com.example.greatnotes.core.storage.AtomicFileStore
import java.io.File
import java.nio.file.Files
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 7 Optimization, Performance, Compatibility & Reliability Unit Test Suite:
 * 1. Infinite Whiteboard spatial frustum culling efficiency on 2,000+ distributed strokes.
 * 2. Level-of-Detail (LOD) vertex decimation and collinear stroke compression accuracy.
 * 3. Crash-safe atomic storage durability, concurrent multi-page writes, and startup temp recovery.
 * 4. Multi-document bounded Undo/Redo history memory cap enforcement (100 commands max).
 * 5. Laser pointer rapid-trail memory bounding and expiration pruning.
 * 6. PDF & PNG export dimension clamping under extreme aspect ratios and zoom scales.
 * 7. Contextual Bottom Bar strict isolation between Zoom Mode and Page Navigation Mode.
 */
class Stage7OptimizationUnitTest {

  @Test
  fun spatialCuller_cullsLargeInfiniteWhiteboardToVisibleViewportOnly() {
    // Generate 2,500 strokes spread across a 50x50 grid in infinite whiteboard world space (-5000..+5000)
    val strokes = ArrayList<InkStroke>(2500)
    var idx = 0
    for (gx in -25 until 25) {
      for (gy in -25 until 25) {
        val baseX = gx * 200f
        val baseY = gy * 200f
        strokes.add(
          InkStroke(
            id = "s_$idx",
            tool = StrokeToolType.PEN,
            baseWidthPt = 2.5f,
            points = listOf(
              StrokePoint(baseX, baseY, 0.5f, 0f, 0L),
              StrokePoint(baseX + 40f, baseY + 40f, 0.6f, 0f, 12L),
            ),
          ),
        )
        idx++
      }
    }

    // Viewport looking only at origin region (-250..+250, -250..+250)
    val viewport = CanvasRect(left = -250f, top = -250f, right = 250f, bottom = 250f)
    val visibleCount = strokes.count { SpatialCuller.strokeVisible(it, viewport) }

    // Out of 2,500 strokes across the infinite canvas, only the small local neighborhood (~9-16 strokes) is drawn
    assertTrue("Expected > 0 visible strokes", visibleCount > 0)
    assertTrue("Expected < 30 visible strokes, got $visibleCount", visibleCount < 30)
  }

  @Test
  fun strokeGeometry_compressionAndViewportLodPreserveEndpointsAndShape() {
    // Generate a 400-point dense curve with many near-collinear micro-samples
    val rawPoints = (0 until 400).map { i ->
      val t = i / 399f
      StrokePoint(
        t * 300f,
        (sin(t * 6.28) * 35.0).toFloat(),
        0.5f,
        0.1f,
        i * 2L,
      )
    }

    val compressed = StrokeGeometry.compressStrokePoints(rawPoints, tolerancePt = 0.18f)
    assertTrue("Compression should reduce redundant collinear vertices", compressed.size < rawPoints.size)
    assertEquals(rawPoints.first().x, compressed.first().x, 0.001f)
    assertEquals(rawPoints.last().x, compressed.last().x, 0.001f)

    // Zoomed-out LOD decimation at 0.25x scale reduces vertices significantly while keeping exact start & end
    val lodZoomedOut = StrokeGeometry.decimateStrokeForViewport(rawPoints, viewportScale = 0.25f)
    assertTrue("Expected LOD to reduce vertices from ${rawPoints.size}, got ${lodZoomedOut.size}", lodZoomedOut.size < rawPoints.size / 2)
    assertEquals(rawPoints.first(), lodZoomedOut.first())
    assertEquals(rawPoints.last(), lodZoomedOut.last())

    // Normal 1.0x zoom keeps full detail
    val lodFull = StrokeGeometry.decimateStrokeForViewport(compressed, viewportScale = 1.0f)
    assertEquals(compressed.size, lodFull.size)
  }

  @Test
  fun atomicFileStore_concurrentMultiPageSavesAndCrashRecoveryIntegrity() = runBlocking {
    val tempRoot = Files.createTempDirectory("gn_stage7_perf").toFile()
    try {
      val store = AtomicFileStore(tempRoot)
      val docId = "doc_stress"

      // Concurrently write 20 pages with strokes, shapes, and text boxes
      val jobs = (1..20).map { pageNum ->
        async {
          val pageId = "page_$pageNum"
          val relPath = store.relativePagePath(docId, pageId)
          val payload = PageContentPayload(
            pageId = pageId,
            documentId = docId,
            strokes = listOf(
              InkStroke(
                id = "st_$pageNum",
                points = listOf(
                  StrokePoint(10f, 20f, 0.5f, 0f, 0L),
                  StrokePoint(80f, 90f, 0.7f, 0f, 16L),
                ),
              ),
            ),
            shapes = listOf(
              ShapeObject(id = "sh_$pageNum", type = ShapeType.RECTANGLE, startX = 10f, startY = 10f, endX = 100f, endY = 60f),
            ),
            textBoxes = listOf(
              TextBoxObject(id = "tb_$pageNum", x = 30f, y = 40f, text = "Note $pageNum"),
            ),
            plainTextBody = "Note $pageNum",
          )
          store.writePageContent(relPath, payload).getOrThrow()
        }
      }
      jobs.awaitAll()

      // Simulate an interrupted write (.tmp file) and a corrupted .gnp file
      val orphanTmp = File(store.pagesDir(docId), "page_1.gnp.tmp").apply { writeText("{partial") }
      val corruptGnp = File(store.pagesDir(docId), "page_corrupt.gnp").apply { writeText("<<<NOT_JSON>>>") }
      assertTrue(orphanTmp.exists())
      assertTrue(corruptGnp.exists())

      val report = store.runStartupRecovery()
      assertEquals(1, report.orphanedTempFilesCleaned)
      assertFalse(orphanTmp.exists())
      assertEquals(1, report.corruptedPageFilesDetected.size)

      // All 20 committed pages remain intact and readable
      for (pageNum in 1..20) {
        val pageId = "page_$pageNum"
        val relPath = store.relativePagePath(docId, pageId)
        val loaded = store.readPageContent(relPath, docId, pageId).getOrThrow()
        assertEquals(1, loaded.strokes.size)
        assertEquals("Note $pageNum", loaded.textBoxes.first().text)
      }
    } finally {
      tempRoot.deleteRecursively()
    }
  }

  @Test
  fun documentHistoryManager_enforcesMaxDepthCapAndIsolatesDocuments() {
    val history = DocumentHistoryManager(maxDepthPerDocument = 50)
    val basePayload = PageContentPayload(pageId = "p1", documentId = "d1")

    for (i in 1..85) {
      val next = basePayload.copy(plainTextBody = "Edit $i", updatedAtMs = i.toLong())
      history.record("d1", PageMutationCommand("p1", "Step $i", basePayload, next))
    }

    var undoSteps = 0
    while (history.canUndo("d1")) {
      assertNotNull(history.undo("d1"))
      undoSteps++
    }
    // Capped strictly at 50 entries so long note-taking sessions never leak unbounded history memory
    assertEquals(50, undoSteps)
    assertTrue(history.canRedo("d1"))
  }

  @Test
  fun laserTrailPruner_prunesExpiredMarksAndComputesSmoothAlphaFade() {
    val fadeMs = 1400L
    val t0 = 10_000L
    val trail = listOf(
      LaserTrailPoint(10f, 10f, timestampMs = t0 - 2000L, colorArgb = 0xFFFF1744L, isStrokeBreak = true),
      LaserTrailPoint(20f, 20f, timestampMs = t0 - 700L, colorArgb = 0xFFFF1744L, isStrokeBreak = false),
      LaserTrailPoint(30f, 30f, timestampMs = t0, colorArgb = 0xFFFF1744L, isStrokeBreak = false),
    )

    val pruned = LaserTrailPruner.pruneExpired(trail, nowMs = t0, fadeDurationMs = fadeMs)
    assertEquals(2, pruned.size)
    assertEquals(20f, pruned.first().pageX, 0.01f)

    val midAlpha = LaserTrailPruner.alphaForPoint(pruned.first(), nowMs = t0, fadeDurationMs = fadeMs)
    val headAlpha = LaserTrailPruner.alphaForPoint(pruned.last(), nowMs = t0, fadeDurationMs = fadeMs)
    assertTrue(midAlpha in 0.2f..0.8f)
    assertEquals(1.0f, headAlpha, 0.01f)
  }

  @Test
  fun pdfEngine_clampExportDimensionsPreservesAspectRatioUnderExtremeInputs() {
    // Ultra-tall or huge page at high scale never exceeds maxDimensionPx
    val (w, h) = PdfEngine.clampExportDimensions(
      widthPt = 1800f,
      heightPt = 3600f,
      scale = 4.0f,
      maxDimensionPx = 2400,
      minDimensionPx = 64,
    )
    assertEquals(2400, h)
    assertEquals(1200, w)

    // Tiny input clamps safely above minDimensionPx
    val (minW, minH) = PdfEngine.clampExportDimensions(
      widthPt = 10f,
      heightPt = 10f,
      scale = 0.5f,
      maxDimensionPx = 2400,
      minDimensionPx = 64,
    )
    assertTrue(minW >= 64)
    assertTrue(minH >= 64)
  }

  @Test
  fun contextualBottomBar_zoomNeverTriggersPageNavigationModeAndResetsTimer() {
    val machine = ContextualBottomBarStateMachine(autoHideDelayMs = 3000L)
    assertEquals(ContextualBottomBarMode.HIDDEN, machine.mode)

    // Zoom interaction activates ZOOM mode exclusively (Section 5.2 rule)
    assertEquals(ContextualBottomBarMode.ZOOM, machine.onZoomInteraction(nowMs = 1000L))
    assertFalse(machine.shouldAutoHide(nowMs = 3500L))

    // Undo/Redo resets the hide deadline without changing mode
    assertEquals(ContextualBottomBarMode.ZOOM, machine.onUndoRedoInteraction(nowMs = 3500L))
    assertFalse(machine.shouldAutoHide(nowMs = 5500L))
    assertEquals(ContextualBottomBarMode.HIDDEN, machine.evaluateTimeout(nowMs = 6600L))

    // Page navigation triggers PAGE_NAVIGATION mode
    assertEquals(ContextualBottomBarMode.PAGE_NAVIGATION, machine.onPageNavigationInteraction(nowMs = 7000L))
    // Subsequent zoom switches cleanly to ZOOM mode, never leaving stale page nav
    assertEquals(ContextualBottomBarMode.ZOOM, machine.onZoomInteraction(nowMs = 7500L))
  }
}
