package com.example.greatnotes

import com.example.greatnotes.core.handwriting.HandwritingRecognizer
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.pdf.PdfEngine
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests for Stage 5 Documents deliverables:
 * - Offline geometric handwriting recognition (single & multi-stroke printed glyphs, word/line grouping, highlighter filtering)
 * - Safe optional handwriting-to-text conversion (non-destructive default vs explicit replace with lock protection)
 * - Aspect-ratio-preserving PDF/PNG export dimension clamping
 */
class Stage5DocumentsUnitTest {

  private fun strokeOf(
    id: String,
    points: List<Pair<Float, Float>>,
    tool: StrokeToolType = StrokeToolType.PEN,
    isLocked: Boolean = false,
  ): InkStroke = InkStroke(
    id = id,
    tool = tool,
    colorArgb = 0xFF171A21L,
    baseWidthPt = 2.4f,
    points = points.map { (x, y) -> StrokePoint(x, y) },
    isLocked = isLocked,
  )

  private fun circleStroke(id: String, cx: Float, cy: Float, radius: Float): InkStroke {
    val pts = (0..18).map { idx ->
      val angle = -Math.PI / 2.0 + (2.0 * Math.PI * idx / 18.0)
      (cx + radius * cos(angle).toFloat()) to (cy + radius * sin(angle).toFloat())
    }
    return strokeOf(id, pts)
  }

  @Test
  fun handwritingRecognizer_recognizesPrintedCharactersAndSpacing() {
    // Letter 'I' (vertical bar at x=40, y=40..100)
    val letterI = strokeOf("i1", listOf(40f to 40f, 40f to 70f, 40f to 100f))
    // Letter 'O' (closed oval at x=75..125, y=40..100)
    val letterO = circleStroke("o1", cx = 100f, cy = 70f, radius = 26f)
    // Wide word gap -> Letter 'L' (x=210..255, y=40..100)
    val letterL = strokeOf("l1", listOf(210f to 40f, 210f to 70f, 210f to 100f, 232f to 100f, 255f to 100f))
    // Second line -> Letter 'T' (2 strokes at y=180..240)
    val tTop = strokeOf("t1", listOf(40f to 180f, 70f to 180f, 100f to 180f))
    val tStem = strokeOf("t2", listOf(70f to 180f, 70f to 210f, 70f to 240f))

    val result = HandwritingRecognizer.recognizeStrokes(listOf(letterI, letterO, letterL, tTop, tStem))
    assertFalse(result.isEmpty)
    assertEquals(5, result.strokeCount)
    assertTrue("Expected confidence > 0.5, got ${result.confidence}", result.confidence > 0.5f)

    val lines = result.text.lines()
    assertEquals("Expected two recognized lines, got: ${result.text}", 2, lines.size)
    assertTrue("Expected word space on line 1, got: ${lines[0]}", lines[0].contains(' '))
    assertEquals("IO L", lines[0])
    assertEquals("T", lines[1])
  }

  @Test
  fun handwritingRecognizer_ignoresHighlighterAndEmptyPages() {
    val highlighterStroke = strokeOf(
      id = "hl1",
      points = listOf(40f to 40f, 140f to 40f),
      tool = StrokeToolType.HIGHLIGHTER,
    )
    val payload = PageContentPayload(
      pageId = "p1",
      documentId = "d1",
      strokes = listOf(highlighterStroke),
    )

    val result = HandwritingRecognizer.recognizePage(payload)
    assertTrue(result.isEmpty)
    assertEquals(0, result.strokeCount)
    assertEquals(0f, result.confidence, 0.001f)
  }

  @Test
  fun handwritingConversion_keepsOriginalInkByDefaultAndRespectsReplaceAndLocks() {
    val s1 = strokeOf("s1", listOf(50f to 50f, 50f to 110f))
    val sLocked = strokeOf("s_locked", listOf(90f to 50f, 90f to 110f), isLocked = true)
    val sOther = strokeOf("s_other", listOf(220f to 50f, 220f to 110f))
    val payload = PageContentPayload(
      pageId = "p1",
      documentId = "d1",
      strokes = listOf(s1, sLocked, sOther),
    )

    // 1. Non-destructive conversion (Keep Ink)
    val (keptPayload, keptBox) = HandwritingRecognizer.applyHandwritingConversion(
      payload = payload,
      selectedStrokeIds = setOf("s1", "s_locked"),
      convertedText = "Hello Notes",
      replaceOriginalStrokes = false,
      nextZIndex = 10,
      textColorArgb = 0xFF1F4DD8L,
      nowMs = 1234L,
    )
    assertNotNull(keptBox)
    assertEquals(3, keptPayload.strokes.size)
    assertEquals(1, keptPayload.textBoxes.size)
    assertEquals("Hello Notes", keptBox!!.text)
    assertTrue("Keep-ink text box should be positioned below original strokes", keptBox.y > 110f)

    // 2. Explicit replace conversion removes unlocked selected strokes, keeps locked & unselected strokes
    val (replacedPayload, replacedBox) = HandwritingRecognizer.applyHandwritingConversion(
      payload = payload,
      selectedStrokeIds = setOf("s1", "s_locked"),
      convertedText = "Replaced Text",
      replaceOriginalStrokes = true,
      nextZIndex = 11,
      textColorArgb = 0xFF171A21L,
      nowMs = 2345L,
    )
    assertNotNull(replacedBox)
    assertEquals(setOf("s_locked", "s_other"), replacedPayload.strokes.map { it.id }.toSet())
    assertEquals(1, replacedPayload.textBoxes.size)
    assertEquals(50f, replacedBox!!.y, 2f)
  }

  @Test
  fun pdfEngine_clampExportDimensionsPreservesAspectRatio() {
    // 16:9 wide whiteboard at 2x scale exceeds 2400px max -> clamped to 2400 x 1350
    val (wWide, hWide) = PdfEngine.clampExportDimensions(
      widthPt = 1920f,
      heightPt = 1080f,
      scale = 2.0f,
      maxDimensionPx = 2400,
      minDimensionPx = 256,
    )
    assertEquals(2400, wWide)
    assertEquals(1350, hWide)

    // Standard A4 portrait (595 x 842) at 2x scale stays within 2400px -> 1190 x 1684
    val (wA4, hA4) = PdfEngine.clampExportDimensions(
      widthPt = 595f,
      heightPt = 842f,
      scale = 2.0f,
      maxDimensionPx = 2400,
      minDimensionPx = 256,
    )
    assertEquals(1190, wA4)
    assertEquals(1684, hA4)
  }
}
