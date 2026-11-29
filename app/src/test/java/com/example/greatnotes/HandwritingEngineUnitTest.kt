package com.example.greatnotes

import com.example.greatnotes.core.handwriting.DocumentHistoryManager
import com.example.greatnotes.core.handwriting.EraserEngine
import com.example.greatnotes.core.handwriting.EraserMode
import com.example.greatnotes.core.handwriting.LassoEngine
import com.example.greatnotes.core.handwriting.LayerAction
import com.example.greatnotes.core.handwriting.PageMutationCommand
import com.example.greatnotes.core.handwriting.SelectionFilter
import com.example.greatnotes.core.handwriting.ShapeRecognizer
import com.example.greatnotes.core.handwriting.StrokeGeometry
import com.example.greatnotes.core.handwriting.WritingGestureDetector
import com.example.greatnotes.core.handwriting.WritingGestureResult
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingEngineUnitTest {

  private fun horizontalStroke(
    id: String,
    y: Float,
    startX: Float = 0f,
    endX: Float = 200f,
    steps: Int = 20,
    locked: Boolean = false,
    zIndex: Int = 1,
  ): InkStroke {
    val pts = (0..steps).map { i ->
      val t = i.toFloat() / steps
      StrokePoint(x = startX + (endX - startX) * t, y = y, pressure = 0.6f, tilt = 0f, dtMs = i * 5L)
    }
    return InkStroke(
      id = id,
      tool = StrokeToolType.PEN,
      colorArgb = 0xFF171A21L,
      baseWidthPt = 2.6f,
      zIndex = zIndex,
      isLocked = locked,
      points = pts,
    )
  }

  @Test
  fun strokeGeometry_smoothingAndPressureTiltModulation() {
    val raw = listOf(
      StrokePoint(0f, 0f, 0.5f, 0f, 0),
      StrokePoint(10f, 4f, 0.5f, 0f, 10),
      StrokePoint(20f, -4f, 0.5f, 0f, 20),
      StrokePoint(30f, 0f, 0.5f, 0f, 30),
    )
    val smoothed = StrokeGeometry.smoothPoints(raw, 0.5f)
    assertEquals(raw.size, smoothed.size)
    assertEquals(raw.first(), smoothed.first())
    assertEquals(raw.last(), smoothed.last())
    assertTrue("Smoothed interior point should have reduced jitter", kotlin.math.abs(smoothed[1].y) < 4f)

    val lightPen = StrokeGeometry.computeSegmentWidth(StrokeToolType.PEN, 3f, 0.2f, 0f)
    val heavyPen = StrokeGeometry.computeSegmentWidth(StrokeToolType.PEN, 3f, 0.95f, 0f)
    assertTrue("Heavier stylus pressure should widen pen strokes", heavyPen > lightPen)

    val uprightPencil = StrokeGeometry.computeSegmentWidth(StrokeToolType.PENCIL, 2.5f, 0.6f, 0f)
    val tiltedPencil = StrokeGeometry.computeSegmentWidth(StrokeToolType.PENCIL, 2.5f, 0.6f, 0.9f)
    assertTrue("Higher stylus tilt should widen pencil shading", tiltedPencil > uprightPencil)

    val hiA = StrokeGeometry.computeSegmentWidth(StrokeToolType.HIGHLIGHTER, 14f, 0.1f, 0f)
    val hiB = StrokeGeometry.computeSegmentWidth(StrokeToolType.HIGHLIGHTER, 14f, 1.0f, 0.8f)
    assertEquals(hiA, hiB, 0.001f)
  }

  @Test
  fun eraserEngine_strokePartialAndObjectModesRespectLocks() {
    val s1 = horizontalStroke("s1", y = 50f, startX = 0f, endX = 200f)
    val lockedStroke = horizontalStroke("s_locked", y = 50f, startX = 0f, endX = 200f, locked = true)
    val shape = ShapeObject(
      id = "sh1",
      type = ShapeType.RECTANGLE,
      startX = 80f,
      startY = 120f,
      endX = 160f,
      endY = 180f,
      strokeColorArgb = 0xFF1F4DD8L,
      fillColorArgb = 0xFF1F4DD8L,
      strokeWidthPt = 2.5f,
      zIndex = 2,
    )
    val payload = PageContentPayload(pageId = "p1", documentId = "d1", strokes = listOf(s1, lockedStroke), shapes = listOf(shape))

    // 1. Partial erase in the middle of s1 should split s1 into 2 sub-strokes & keep lockedStroke intact
    val partialRes = EraserEngine.applyEraser(payload, eraserX = 100f, eraserY = 50f, eraserRadiusPt = 18f, mode = EraserMode.PARTIAL)
    assertTrue(partialRes.changed)
    val unlockedCount = partialRes.payload.strokes.count { !it.isLocked }
    assertEquals("Partial erase across middle should split 1 stroke into 2 sub-strokes", 2, unlockedCount)
    assertTrue("Locked stroke must remain untouched", partialRes.payload.strokes.any { it.id == "s_locked" })

    // 2. Whole-stroke erase removes s1 completely while preserving lockedStroke
    val strokeRes = EraserEngine.applyEraser(payload, eraserX = 100f, eraserY = 50f, eraserRadiusPt = 12f, mode = EraserMode.STROKE)
    assertTrue(strokeRes.changed)
    assertEquals(1, strokeRes.payload.strokes.size)
    assertEquals("s_locked", strokeRes.payload.strokes.first().id)

    // 3. Object erase removes filled shape without touching distant strokes
    val objRes = EraserEngine.applyEraser(payload, eraserX = 120f, eraserY = 150f, eraserRadiusPt = 10f, mode = EraserMode.OBJECT)
    assertTrue(objRes.changed)
    assertTrue(objRes.payload.shapes.isEmpty())
    assertEquals(2, objRes.payload.strokes.size)
  }

  @Test
  fun shapeRecognizer_classifiesCoreGeometricShapes() {
    // Line
    val linePts = (0..15).map { i -> StrokePoint(i * 10f, 50f + (if (i % 2 == 0) 0.5f else -0.5f), 0.5f, 0f, i * 4L) }
    val line = ShapeRecognizer.recognize(linePts, 0xFF000000L, null, 2.5f, 1)
    assertNotNull(line)
    assertEquals(ShapeType.LINE, line!!.type)

    // Circle
    val circlePts = (0..36).map { i ->
      val a = (i.toDouble() / 36.0) * 2.0 * PI
      StrokePoint((100.0 + 60.0 * cos(a)).toFloat(), (100.0 + 60.0 * sin(a)).toFloat(), 0.5f, 0f, i * 4L)
    }
    val circle = ShapeRecognizer.recognize(circlePts, 0xFF000000L, null, 2.5f, 1)
    assertNotNull(circle)
    assertEquals(ShapeType.CIRCLE, circle!!.type)

    // Ellipse
    val ellipsePts = (0..36).map { i ->
      val a = (i.toDouble() / 36.0) * 2.0 * PI
      StrokePoint((150.0 + 100.0 * cos(a)).toFloat(), (100.0 + 42.0 * sin(a)).toFloat(), 0.5f, 0f, i * 4L)
    }
    val ellipse = ShapeRecognizer.recognize(ellipsePts, 0xFF000000L, null, 2.5f, 1)
    assertNotNull(ellipse)
    assertEquals(ShapeType.ELLIPSE, ellipse!!.type)

    // Rectangle
    val rectCorners = listOf(
      Point2D(20f, 20f),
      Point2D(220f, 20f),
      Point2D(220f, 110f),
      Point2D(20f, 110f),
      Point2D(20f, 20f),
    )
    val rectPts = interpolatePolygon(rectCorners, stepsPerEdge = 8)
    val rect = ShapeRecognizer.recognize(rectPts, 0xFF000000L, null, 2.5f, 1)
    assertNotNull(rect)
    assertEquals(ShapeType.RECTANGLE, rect!!.type)

    // Triangle
    val triCorners = listOf(
      Point2D(100f, 10f),
      Point2D(190f, 170f),
      Point2D(10f, 170f),
      Point2D(100f, 10f),
    )
    val triPts = interpolatePolygon(triCorners, stepsPerEdge = 8)
    val tri = ShapeRecognizer.recognize(triPts, 0xFF000000L, null, 2.5f, 1)
    assertNotNull(tri)
    assertEquals(ShapeType.TRIANGLE, tri!!.type)
  }

  @Test
  fun lassoEngine_selectFilterTransformClipboardLockAndLayers() {
    val s1 = horizontalStroke("s1", y = 50f, startX = 20f, endX = 80f, zIndex = 1)
    val sh1 = ShapeObject(
      id = "sh1",
      type = ShapeType.SQUARE,
      startX = 30f,
      startY = 30f,
      endX = 90f,
      endY = 90f,
      strokeColorArgb = 0xFF171A21L,
      strokeWidthPt = 2f,
      zIndex = 2,
    )
    val payload = PageContentPayload(pageId = "p1", documentId = "d1", strokes = listOf(s1), shapes = listOf(sh1))

    // Filter shapes out -> selects only stroke
    val handwritingOnly = LassoEngine.selectRectangle(
      payload,
      CanvasRect(0f, 0f, 120f, 120f),
      SelectionFilter(includeHandwriting = true, includeShapes = false),
    )
    assertEquals(setOf("s1"), handwritingOnly.strokeIds)
    assertTrue(handwritingOnly.shapeIds.isEmpty())

    // Select both
    val both = LassoEngine.selectRectangle(payload, CanvasRect(0f, 0f, 120f, 120f), SelectionFilter())
    assertEquals(2, both.count)

    // Translate
    val moved = LassoEngine.translateSelection(payload, both, dx = 30f, dy = 15f)
    assertEquals(50f, moved.strokes.first().points.first().x, 0.01f)
    assertEquals(65f, moved.strokes.first().points.first().y, 0.01f)
    assertEquals(60f, moved.shapes.first().startX, 0.01f)

    // Copy & Paste
    val clip = LassoEngine.extractClipboard(moved, both)
    val (pastedPayload, pastedSel) = LassoEngine.pasteClipboard(moved, clip, offsetPt = 20f)
    assertEquals(2, pastedPayload.strokes.size)
    assertEquals(2, pastedPayload.shapes.size)
    assertEquals(2, pastedSel.count)

    // Lock prevents delete
    val lockedPayload = LassoEngine.setSelectionLocked(payload, both, locked = true)
    val afterDeleteAttempt = LassoEngine.deleteSelection(lockedPayload, both)
    assertEquals(1, afterDeleteAttempt.strokes.size)
    assertEquals(1, afterDeleteAttempt.shapes.size)

    // Layer ordering: bring s1 to front -> zIndex > sh1.zIndex
    val frontPayload = LassoEngine.applyLayerAction(payload, handwritingOnly, LayerAction.BRING_TO_FRONT)
    val s1Z = frontPayload.strokes.first { it.id == "s1" }.zIndex
    val sh1Z = frontPayload.shapes.first { it.id == "sh1" }.zIndex
    assertTrue("Bring to front must place s1 above sh1", s1Z > sh1Z)
  }

  @Test
  fun writingGestureDetector_scribbleEraseCircleSelectAndNoFalsePositives() {
    val existing = horizontalStroke("target", y = 100f, startX = 60f, endX = 160f)
    val payload = PageContentPayload(pageId = "p1", documentId = "d1", strokes = listOf(existing))

    // 1. Dense zig-zag scribble directly over existing stroke -> ScribbleErase
    val scribble = mutableListOf<StrokePoint>()
    var t = 0L
    for (pass in 0 until 6) {
      val fromX = if (pass % 2 == 0) 65f else 150f
      val toX = if (pass % 2 == 0) 150f else 65f
      val y = 94f + pass * 3f
      for (step in 0..4) {
        val frac = step / 4f
        scribble.add(StrokePoint(fromX + (toX - fromX) * frac, y, 0.5f, 0f, t))
        t += 5L
      }
    }
    val scribbleResult = WritingGestureDetector.detect(scribble, payload, scribbleToEraseEnabled = true, circleToSelectEnabled = true)
    assertTrue(scribbleResult is WritingGestureResult.ScribbleErase)
    assertTrue("target" in (scribbleResult as WritingGestureResult.ScribbleErase).strokeIdsToErase)

    // 2. Deliberate closed circle enclosing existing stroke -> CircleSelect
    val loopPts = (0..36).map { i ->
      val a = (i.toDouble() / 36.0) * 2.0 * PI
      StrokePoint((110.0 + 75.0 * cos(a)).toFloat(), (100.0 + 45.0 * sin(a)).toFloat(), 0.5f, 0f, i * 5L)
    }
    val circleResult = WritingGestureDetector.detect(loopPts, payload, scribbleToEraseEnabled = true, circleToSelectEnabled = true)
    assertTrue(circleResult is WritingGestureResult.CircleSelect)
    assertTrue("target" in (circleResult as WritingGestureResult.CircleSelect).selection.strokeIds)

    // 3. Normal short stroke must NOT trigger either gesture
    val normalLetter = (0..12).map { i -> StrokePoint(300f + i * 2f, 200f + (i % 3) * 1.5f, 0.5f, 0f, i * 5L) }
    val noneResult = WritingGestureDetector.detect(normalLetter, payload, scribbleToEraseEnabled = true, circleToSelectEnabled = true)
    assertEquals(WritingGestureResult.None, noneResult)
  }

  @Test
  fun documentHistoryManager_multiLevelUndoRedoAndIsolation() {
    val history = DocumentHistoryManager(maxDepthPerDocument = 5)
    val p0 = PageContentPayload(pageId = "p1", documentId = "docA")
    val p1 = p0.copy(strokes = listOf(horizontalStroke("s1", 10f)))
    val p2 = p1.copy(strokes = p1.strokes + horizontalStroke("s2", 20f))

    history.record("docA", PageMutationCommand("p1", "Add s1", p0, p1))
    history.record("docA", PageMutationCommand("p1", "Add s2", p1, p2))

    assertTrue(history.canUndo("docA"))
    assertFalse(history.canRedo("docA"))
    assertFalse("Other document history must be isolated", history.canUndo("docB"))

    val u1 = history.undo("docA")
    assertEquals("Add s2", u1?.description)
    assertEquals(1, u1?.before?.strokes?.size)
    assertTrue(history.canRedo("docA"))

    val u2 = history.undo("docA")
    assertEquals("Add s1", u2?.description)
    assertEquals(0, u2?.before?.strokes?.size)
    assertFalse(history.canUndo("docA"))

    val r1 = history.redo("docA")
    assertEquals("Add s1", r1?.description)
    assertEquals(1, r1?.after?.strokes?.size)

    // New mutation after undo must clear redo stack
    val p3 = p1.copy(strokes = p1.strokes + horizontalStroke("s3", 30f))
    history.record("docA", PageMutationCommand("p1", "Add s3", p1, p3))
    assertFalse(history.canRedo("docA"))
  }

  private fun interpolatePolygon(corners: List<Point2D>, stepsPerEdge: Int): List<StrokePoint> {
    val out = mutableListOf<StrokePoint>()
    var t = 0L
    for (i in 0 until corners.lastIndex) {
      val a = corners[i]
      val b = corners[i + 1]
      for (s in 0 until stepsPerEdge) {
        val f = s.toFloat() / stepsPerEdge
        out.add(StrokePoint(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f, 0.5f, 0f, t))
        t += 5L
      }
    }
    val last = corners.last()
    out.add(StrokePoint(last.x, last.y, 0.5f, 0f, t))
    return out
  }
}
