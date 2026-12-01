package com.example.greatnotes.core.handwriting

import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.StrokePoint
import java.util.UUID
import kotlin.math.hypot

data class EraseResult(
  val payload: PageContentPayload,
  val changed: Boolean,
)

/**
 * Accurate Stroke, Partial, and Object eraser.
 * Never removes locked objects or unrelated items outside the eraser path radius.
 */
object EraserEngine {

  fun applyEraser(
    payload: PageContentPayload,
    eraserX: Float,
    eraserY: Float,
    eraserRadiusPt: Float,
    mode: EraserMode,
  ): EraseResult {
    return when (mode) {
      EraserMode.STROKE -> eraseWholeStrokes(payload, eraserX, eraserY, eraserRadiusPt)
      EraserMode.PARTIAL -> erasePartialStrokes(payload, eraserX, eraserY, eraserRadiusPt)
      EraserMode.OBJECT -> eraseObjects(payload, eraserX, eraserY, eraserRadiusPt)
    }
  }

  private fun eraseWholeStrokes(
    payload: PageContentPayload,
    ex: Float,
    ey: Float,
    radius: Float,
  ): EraseResult {
    val remaining = ArrayList<InkStroke>(payload.strokes.size)
    var changed = false
    val eraserRect = CanvasRect(ex - radius, ey - radius, ex + radius, ey + radius)

    for (stroke in payload.strokes) {
      if (stroke.isLocked) {
        remaining.add(stroke)
        continue
      }
      val bounds = StrokeGeometry.strokeBounds(stroke)
      val hit = bounds != null &&
        StrokeGeometry.rectsIntersect(bounds, eraserRect) &&
        strokeIntersectsCircle(stroke, ex, ey, radius + stroke.baseWidthPt * 0.5f)
      if (hit) {
        if (stroke.isShapeSegment) {
          // Option B Partial Shape Erasing: even in default Stroke Eraser mode, shape segments
          // erase only the touched portion and preserve remaining visible portions.
          val threshold = radius + stroke.baseWidthPt * 0.4f
          val segments = splitStrokeOutsideCircle(stroke.points, ex, ey, threshold)
          if (segments.size == 1 && segments.first().size == stroke.points.size) {
            remaining.add(stroke)
          } else {
            changed = true
            segments.forEachIndexed { idx, pts ->
              if (pts.isNotEmpty()) {
                remaining.add(
                  stroke.copy(
                    id = if (idx == 0) stroke.id else UUID.randomUUID().toString(),
                    points = pts,
                  ),
                )
              }
            }
          }
        } else {
          changed = true
        }
      } else {
        remaining.add(stroke)
      }
    }

    // Bug #2 Option B: Shapes are partially erasable just like handwriting & ink
    val shapeErase = partiallyEraseTouchedShapes(
      shapes = payload.shapes,
      ex = ex,
      ey = ey,
      radius = radius,
      eraserRect = eraserRect,
    )
    if (shapeErase.changed) {
      changed = true
      remaining.addAll(shapeErase.addedStrokeSegments)
    }

    return if (changed) {
      EraseResult(
        payload = payload.copy(
          strokes = remaining,
          shapes = shapeErase.remainingShapes,
          updatedAtMs = System.currentTimeMillis(),
        ),
        changed = true,
      )
    } else {
      EraseResult(payload, false)
    }
  }

  /**
   * Splits intersected strokes and shapes cleanly at points inside the eraser radius into
   * independent visible sub-strokes while leaving all unaffected strokes and shapes untouched.
   */
  private fun erasePartialStrokes(
    payload: PageContentPayload,
    ex: Float,
    ey: Float,
    radius: Float,
  ): EraseResult {
    val outputStrokes = ArrayList<InkStroke>(payload.strokes.size)
    var changed = false
    val eraserRect = CanvasRect(ex - radius, ey - radius, ex + radius, ey + radius)

    for (stroke in payload.strokes) {
      if (stroke.isLocked) {
        outputStrokes.add(stroke)
        continue
      }
      val bounds = StrokeGeometry.strokeBounds(stroke)
      if (bounds == null || !StrokeGeometry.rectsIntersect(bounds, eraserRect)) {
        outputStrokes.add(stroke)
        continue
      }

      val threshold = radius + stroke.baseWidthPt * 0.4f
      val segments = splitStrokeOutsideCircle(stroke.points, ex, ey, threshold)
      if (segments.size == 1 && segments.first().size == stroke.points.size) {
        outputStrokes.add(stroke)
      } else {
        changed = true
        segments.forEachIndexed { idx, pts ->
          if (pts.isNotEmpty()) {
            outputStrokes.add(
              stroke.copy(
                id = if (idx == 0) stroke.id else UUID.randomUUID().toString(),
                points = pts,
              ),
            )
          }
        }
      }
    }

    // Option B Partial Shape Erasing: erase only the portion touched by the Eraser
    val shapeErase = partiallyEraseTouchedShapes(
      shapes = payload.shapes,
      ex = ex,
      ey = ey,
      radius = radius,
      eraserRect = eraserRect,
    )
    if (shapeErase.changed) {
      changed = true
      outputStrokes.addAll(shapeErase.addedStrokeSegments)
    }

    return if (changed) {
      EraseResult(
        payload = payload.copy(
          strokes = outputStrokes,
          shapes = shapeErase.remainingShapes,
          updatedAtMs = System.currentTimeMillis(),
        ),
        changed = true,
      )
    } else {
      EraseResult(payload, false)
    }
  }

  private data class PartialShapeEraseResult(
    val remainingShapes: List<ShapeObject>,
    val addedStrokeSegments: List<InkStroke>,
    val changed: Boolean,
  )

  private fun partiallyEraseTouchedShapes(
    shapes: List<ShapeObject>,
    ex: Float,
    ey: Float,
    radius: Float,
    eraserRect: CanvasRect,
  ): PartialShapeEraseResult {
    if (shapes.isEmpty()) {
      return PartialShapeEraseResult(shapes, emptyList(), changed = false)
    }

    val remainingShapes = ArrayList<ShapeObject>(shapes.size)
    val addedSegments = ArrayList<InkStroke>()
    var changed = false

    for (shape in shapes) {
      if (shape.isLocked) {
        remainingShapes.add(shape)
        continue
      }
      val bounds = StrokeGeometry.shapeBounds(shape)
      if (!StrokeGeometry.rectsIntersect(bounds, eraserRect)) {
        remainingShapes.add(shape)
        continue
      }

      val sampledOutlines = ShapeGeometrySampler.sampleShapeToStrokes(shape)
      val threshold = radius + shape.strokeWidthPt * 0.45f
      var shapeTouched = false
      val keptSegmentsForShape = ArrayList<InkStroke>()

      for (outline in sampledOutlines) {
        val segments = splitStrokeOutsideCircle(outline.points, ex, ey, threshold)
        if (segments.size == 1 && segments.first().size == outline.points.size) {
          keptSegmentsForShape.add(outline)
        } else {
          shapeTouched = true
          segments.forEach { pts ->
            if (pts.isNotEmpty()) {
              keptSegmentsForShape.add(
                outline.copy(
                  id = UUID.randomUUID().toString(),
                  points = pts,
                  isShapeSegment = true,
                ),
              )
            }
          }
        }
      }

      if (shapeTouched) {
        changed = true
        addedSegments.addAll(keptSegmentsForShape)
      } else {
        remainingShapes.add(shape)
      }
    }

    return PartialShapeEraseResult(
      remainingShapes = if (changed) remainingShapes else shapes,
      addedStrokeSegments = addedSegments,
      changed = changed,
    )
  }

  private fun eraseObjects(
    payload: PageContentPayload,
    ex: Float,
    ey: Float,
    radius: Float,
  ): EraseResult {
    // Check study tape -> hyperlinks -> text boxes -> images -> shapes -> fallback strokes
    val keptTapes = payload.tapes.filterNot {
      !it.isLocked && StrokeGeometry.rectHitTest(StrokeGeometry.tapeBounds(it), ex, ey, radius)
    }
    if (keptTapes.size != payload.tapes.size) {
      return EraseResult(payload.copy(tapes = keptTapes, updatedAtMs = System.currentTimeMillis()), true)
    }

    val keptLinks = payload.hyperlinks.filterNot { !it.isLocked && StrokeGeometry.rectHitTest(StrokeGeometry.hyperlinkBounds(it), ex, ey, radius) }
    if (keptLinks.size != payload.hyperlinks.size) {
      return EraseResult(payload.copy(hyperlinks = keptLinks, updatedAtMs = System.currentTimeMillis()), true)
    }

    val keptText = payload.textBoxes.filterNot {
      !it.isLocked && StrokeGeometry.rotatedRectHitTest(StrokeGeometry.textBoxBounds(it), it.rotationDeg, ex, ey, radius)
    }
    if (keptText.size != payload.textBoxes.size) {
      return EraseResult(payload.copy(textBoxes = keptText, updatedAtMs = System.currentTimeMillis()), true)
    }

    val keptImages = payload.images.filterNot {
      !it.isLocked && StrokeGeometry.rotatedRectHitTest(StrokeGeometry.imageBounds(it), it.rotationDeg, ex, ey, radius)
    }
    if (keptImages.size != payload.images.size) {
      return EraseResult(payload.copy(images = keptImages, updatedAtMs = System.currentTimeMillis()), true)
    }

    val keptShapes = ArrayList<ShapeObject>(payload.shapes.size)
    var shapeChanged = false
    for (shape in payload.shapes) {
      if (!shape.isLocked && StrokeGeometry.shapeHitTest(shape, ex, ey, radius)) {
        shapeChanged = true
      } else {
        keptShapes.add(shape)
      }
    }
    if (shapeChanged) {
      return EraseResult(
        payload = payload.copy(shapes = keptShapes, updatedAtMs = System.currentTimeMillis()),
        changed = true,
      )
    }
    return eraseWholeStrokes(payload, ex, ey, radius)
  }

  fun strokeIntersectsCircle(stroke: InkStroke, cx: Float, cy: Float, radius: Float): Boolean {
    val pts = stroke.points
    if (pts.isEmpty()) return false
    if (pts.size == 1) return hypot(pts[0].x - cx, pts[0].y - cy) <= radius
    for (i in 1 until pts.size) {
      val d = StrokeGeometry.distancePointToSegment(
        cx,
        cy,
        pts[i - 1].x,
        pts[i - 1].y,
        pts[i].x,
        pts[i].y,
      )
      if (d <= radius) return true
    }
    return false
  }

  internal fun splitStrokeOutsideCircle(
    points: List<StrokePoint>,
    cx: Float,
    cy: Float,
    radius: Float,
  ): List<List<StrokePoint>> {
    if (points.isEmpty()) return emptyList()
    if (points.size == 1) {
      return if (hypot(points[0].x - cx, points[0].y - cy) <= radius) emptyList() else listOf(points)
    }

    val chunks = mutableListOf<MutableList<StrokePoint>>()
    var current = mutableListOf<StrokePoint>()

    for (i in points.indices) {
      val pt = points[i]
      val inside = hypot(pt.x - cx, pt.y - cy) <= radius
      val segHits = i > 0 && !inside &&
        StrokeGeometry.distancePointToSegment(cx, cy, points[i - 1].x, points[i - 1].y, pt.x, pt.y) <= radius

      if (inside) {
        if (current.isNotEmpty()) {
          chunks.add(current)
          current = mutableListOf()
        }
      } else {
        if (segHits && current.isNotEmpty()) {
          chunks.add(current)
          current = mutableListOf()
        }
        current.add(pt)
      }
    }
    if (current.isNotEmpty()) chunks.add(current)
    return chunks
  }
}
