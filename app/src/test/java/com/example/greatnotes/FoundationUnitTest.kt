package com.example.greatnotes

import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PageOrientation
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.rendering.ViewportController
import com.example.greatnotes.core.storage.AtomicFileStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoundationUnitTest {

  @Test
  fun viewportController_screenPageRoundTripAndZoomBounds() {
    val controller = ViewportController(minScale = 0.35f, maxScale = 6.0f)
    controller.fitToPage(
      viewWidthPx = 1200f,
      viewHeightPx = 1600f,
      pageWidthPt = PaperSize.A4.portraitWidthPt,
      pageHeightPt = PaperSize.A4.portraitHeightPt,
    )

    val pageX = 185.5f
    val pageY = 412.25f
    val screenX = controller.pageToScreenX(pageX)
    val screenY = controller.pageToScreenY(pageY)
    assertEquals(pageX, controller.screenToPageX(screenX), 0.01f)
    assertEquals(pageY, controller.screenToPageY(screenY), 0.01f)

    // Zoom focus stays invariant around focal point
    controller.zoomAround(2.0f, screenX, screenY)
    assertEquals(pageX, controller.screenToPageX(screenX), 0.05f)
    assertEquals(pageY, controller.screenToPageY(screenY), 0.05f)

    // Clamp zoom bounds
    controller.zoomAround(100f, screenX, screenY)
    assertEquals(6.0f, controller.state.scale, 0.001f)
  }

  @Test
  fun paperSize_orientationSwapsDimensions() {
    val (pw, ph) = PaperSize.A4.dimensions(PageOrientation.PORTRAIT)
    val (lw, lh) = PaperSize.A4.dimensions(PageOrientation.LANDSCAPE)
    assertEquals(pw, lh, 0.001f)
    assertEquals(ph, lw, 0.001f)
  }

  @Test
  fun atomicFileStore_roundTripAndCrashRecoveryCleansOrphanTempFiles() = runTest {
    val tempRoot = Files.createTempDirectory("greatnotes_test_").toFile()
    try {
      val store = AtomicFileStore(tempRoot)
      val relPath = store.relativePagePath("doc-1", "page-1")
      val payload = PageContentPayload(
        pageId = "page-1",
        documentId = "doc-1",
        strokes = listOf(
          InkStroke(
            id = "s1",
            points = listOf(StrokePoint(10f, 20f, 0.7f, 0.1f, 0L), StrokePoint(30f, 45f, 0.8f, 0.1f, 12L)),
          ),
        ),
      )

      val writeRes = store.writePageContent(relPath, payload)
      assertTrue(writeRes.isSuccess)

      val readRes = store.readPageContent(relPath, "doc-1", "page-1")
      assertTrue(readRes.isSuccess)
      assertEquals(1, readRes.getOrThrow().strokes.size)
      assertEquals(2, readRes.getOrThrow().strokes.first().points.size)

      // Simulate crashed leftover .tmp file
      val orphanTmp = File(store.pagesDir("doc-1"), "page-1.gnp.tmp")
      orphanTmp.writeText("{incomplete json")
      assertTrue(orphanTmp.exists())

      val report = store.runStartupRecovery()
      assertEquals(1, report.orphanedTempFilesCleaned)
      assertTrue(report.corruptedPageFilesDetected.isEmpty())
      assertTrue(!orphanTmp.exists())
    } finally {
      tempRoot.deleteRecursively()
    }
  }
}
