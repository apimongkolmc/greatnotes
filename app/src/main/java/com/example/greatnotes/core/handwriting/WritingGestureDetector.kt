package com.example.greatnotes.core.handwriting

import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.StrokePoint
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

sealed interface WritingGestureResult {
  data object None : WritingGestureResult
  data class ScribbleErase(val strokeIdsToErase: Set<String>) : WritingGestureResult
  data class CircleSelect(val selection: SelectionState) : WritingGestureResult
}

/**
 * Conservative writing-gesture recognizer (Scribble-to-Erase & Circle-to-Select).
 * Designed with strict geometric thresholds so normal cursive/print writing is never hijacked.
 */
object WritingGestureDetector {

  fun detect(
    candidatePoints: List<StrokePoint>,
    existingPayload: PageContentPayload,
    scribbleToEraseEnabled: Boolean,
    circleToSelectEnabled: Boolean,
  ): WritingGestureResult {
    if (candidatePoints.size < 10) return WritingGestureResult.None

    val minX = candidatePoints.minOf { it.x }
    val maxX = candidatePoints.maxOf { it.x }
    val minY = candidatePoints.minOf { it.y }
    val maxY = candidatePoints.maxOf { it.y }
    val width = (maxX - minX).coerceAtLeast(1f)
    val height = (maxY - minY).coerceAtLeast(1f)
    val diagonal = hypot(width, height)
    val totalLength = StrokeGeometry.polylineLength(candidatePoints)

    // 1. Scribble-to-Erase: >= 4 sharp direction reversals (>= 125 deg) inside a dense path overlapping ink
    if (scribbleToEraseEnabled && diagonal >= 18f && totalLength >= diagonal * 2.4f) {
      val reversals = countSharpDirectionReversals(candidatePoints)
      if (reversals >= 4) {
        val scribbleBounds = CanvasRect(minX - 4f, minY - 4f, maxX + 4f, maxY + 4f)
        val hitStrokes = existingPayload.strokes
          .filter { !it.isLocked }
          .filter { stroke ->
            val b = StrokeGeometry.strokeBounds(stroke)
            b != null && StrokeGeometry.rectsIntersect(b, scribbleBounds)
          }
          .map { it.id }
          .toSet()

        if (hitStrokes.isNotEmpty()) {
          return WritingGestureResult.ScribbleErase(hitStrokes)
        }
      }
    }

    // 2. Circle-to-Select: large deliberate closed loop enclosing at least 1 existing stroke/shape
    if (circleToSelectEnabled && diagonal >= 52f && totalLength >= diagonal * 2.1f) {
      val first = candidatePoints.first()
      val last = candidatePoints.last()
      val endGap = hypot(last.x - first.x, last.y - first.y)
      if (endGap <= max(diagonal * 0.24f, 22f)) {
        val polygon = candidatePoints.map { Point2D(it.x, it.y) }
        val selection = LassoEngine.selectFreeform(
          payload = existingPayload,
          lassoPolygon = polygon,
          filter = SelectionFilter(includeHandwriting = true, includeShapes = true),
        )
        if (!selection.isEmpty) {
          return WritingGestureResult.CircleSelect(selection)
        }
      }
    }

    return WritingGestureResult.None
  }

  private fun countSharpDirectionReversals(points: List<StrokePoint>): Int {
    // Subsample segments >= 6pt apart to ignore digitizer jitter
    val sampled = mutableListOf(points.first())
    for (i in 1 until points.size) {
      val prev = sampled.last()
      val curr = points[i]
      if (hypot(curr.x - prev.x, curr.y - prev.y) >= 6f) {
        sampled.add(curr)
      }
    }
    if (sampled.size < 4) return 0

    var reversals = 0
    var prevAngle: Float? = null
    for (i in 1 until sampled.size) {
      val angle = atan2(sampled[i].y - sampled[i - 1].y, sampled[i].x - sampled[i - 1].x)
      if (prevAngle != null) {
        var diff = angle - prevAngle
        while (diff > Math.PI) diff -= (2.0 * Math.PI).toFloat()
        while (diff < -Math.PI) diff += (2.0 * Math.PI).toFloat()
        if (abs(diff) >= 2.18f) { // >= 125 degrees reversal
          reversals++
        }
      }
      prevAngle = angle
    }
    return reversals
  }
}
