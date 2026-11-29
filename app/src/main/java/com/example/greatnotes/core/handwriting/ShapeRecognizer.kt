package com.example.greatnotes.core.handwriting

import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.StrokePoint
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Geometric shape recognizer & explicit shape factory supporting Lines, Arrows,
 * Circles, Ellipses, Squares, Rectangles, Rounded Rectangles, Triangles, Polygons, and Curves.
 */
object ShapeRecognizer {

  fun createExplicitShape(
    type: ShapeType,
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
    strokeColorArgb: Long,
    fillColorArgb: Long?,
    strokeWidthPt: Float,
    zIndex: Int,
  ): ShapeObject {
    val l = min(startX, endX)
    val r = max(startX, endX)
    val t = min(startY, endY)
    val b = max(startY, endY)

    return when (type) {
      ShapeType.LINE, ShapeType.ARROW -> ShapeObject(
        id = UUID.randomUUID().toString(),
        type = type,
        startX = startX,
        startY = startY,
        endX = endX,
        endY = endY,
        strokeColorArgb = strokeColorArgb,
        fillColorArgb = null,
        strokeWidthPt = strokeWidthPt,
        zIndex = zIndex,
      )
      ShapeType.SQUARE, ShapeType.CIRCLE -> {
        val side = max(r - l, b - t).coerceAtLeast(8f)
        val cx = (l + r) * 0.5f
        val cy = (t + b) * 0.5f
        ShapeObject(
          id = UUID.randomUUID().toString(),
          type = type,
          startX = cx - side * 0.5f,
          startY = cy - side * 0.5f,
          endX = cx + side * 0.5f,
          endY = cy + side * 0.5f,
          strokeColorArgb = strokeColorArgb,
          fillColorArgb = fillColorArgb,
          strokeWidthPt = strokeWidthPt,
          zIndex = zIndex,
        )
      }
      ShapeType.TRIANGLE -> ShapeObject(
        id = UUID.randomUUID().toString(),
        type = ShapeType.TRIANGLE,
        startX = l,
        startY = t,
        endX = r,
        endY = b,
        vertices = listOf(
          Point2D((l + r) * 0.5f, t),
          Point2D(r, b),
          Point2D(l, b),
        ),
        strokeColorArgb = strokeColorArgb,
        fillColorArgb = fillColorArgb,
        strokeWidthPt = strokeWidthPt,
        zIndex = zIndex,
      )
      else -> ShapeObject(
        id = UUID.randomUUID().toString(),
        type = type,
        startX = l,
        startY = t,
        endX = r,
        endY = b,
        strokeColorArgb = strokeColorArgb,
        fillColorArgb = fillColorArgb,
        strokeWidthPt = strokeWidthPt,
        zIndex = zIndex,
      )
    }
  }

  /**
   * Analyzes a raw freehand stroke and classifies it into a clean editable [ShapeObject],
   * or returns null if the stroke is too short / ambiguous.
   */
  fun recognize(
    points: List<StrokePoint>,
    strokeColorArgb: Long,
    fillColorArgb: Long?,
    strokeWidthPt: Float,
    zIndex: Int,
  ): ShapeObject? {
    if (points.size < 4) return null
    val totalLength = StrokeGeometry.polylineLength(points)
    if (totalLength < 22f) return null

    val first = points.first()
    val last = points.last()
    val minX = points.minOf { it.x }
    val maxX = points.maxOf { it.x }
    val minY = points.minOf { it.y }
    val maxY = points.maxOf { it.y }
    val width = (maxX - minX).coerceAtLeast(1f)
    val height = (maxY - minY).coerceAtLeast(1f)
    val diagonal = hypot(width, height)
    val endToEndDist = hypot(last.x - first.x, last.y - first.y)

    // 1. Straight Line or Arrow check (open stroke with low perpendicular deviation)
    val isClosed = endToEndDist <= max(diagonal * 0.28f, 24f) && totalLength > diagonal * 1.4f
    if (!isClosed) {
      val straightRatio = endToEndDist / totalLength
      if (straightRatio >= 0.88f) {
        return ShapeObject(
          id = UUID.randomUUID().toString(),
          type = ShapeType.LINE,
          startX = first.x,
          startY = first.y,
          endX = last.x,
          endY = last.y,
          strokeColorArgb = strokeColorArgb,
          fillColorArgb = null,
          strokeWidthPt = strokeWidthPt,
          zIndex = zIndex,
        )
      }

      // Check for an arrow (long straight shaft + hook/barb near the end)
      val simplifiedOpen = StrokeGeometry.douglasPeucker(
        points.map { Point2D(it.x, it.y) },
        epsilon = (diagonal * 0.06f).coerceAtLeast(5f),
      )
      if (simplifiedOpen.size in 3..4) {
        val shaftLen = hypot(
          simplifiedOpen[1].x - simplifiedOpen[0].x,
          simplifiedOpen[1].y - simplifiedOpen[0].y,
        )
        val barbLen = hypot(
          simplifiedOpen[2].x - simplifiedOpen[1].x,
          simplifiedOpen[2].y - simplifiedOpen[1].y,
        )
        if (shaftLen > diagonal * 0.55f && barbLen in (shaftLen * 0.12f)..(shaftLen * 0.45f)) {
          val shaftAngle = atan2(
            simplifiedOpen[1].y - simplifiedOpen[0].y,
            simplifiedOpen[1].x - simplifiedOpen[0].x,
          )
          val barbAngle = atan2(
            simplifiedOpen[2].y - simplifiedOpen[1].y,
            simplifiedOpen[2].x - simplifiedOpen[1].x,
          )
          val diff = abs(normalizeAngleDiff(barbAngle - shaftAngle))
          if (diff > 2.0f) { // sharp backward barb > ~115 deg
            return ShapeObject(
              id = UUID.randomUUID().toString(),
              type = ShapeType.ARROW,
              startX = simplifiedOpen[0].x,
              startY = simplifiedOpen[0].y,
              endX = simplifiedOpen[1].x,
              endY = simplifiedOpen[1].y,
              strokeColorArgb = strokeColorArgb,
              fillColorArgb = null,
              strokeWidthPt = strokeWidthPt,
              zIndex = zIndex,
            )
          }
        }
      }

      // Smooth Open Curve (3-point quadratic arc approximation)
      val midPt = points[points.size / 2]
      return ShapeObject(
        id = UUID.randomUUID().toString(),
        type = ShapeType.CURVE,
        startX = first.x,
        startY = first.y,
        endX = last.x,
        endY = last.y,
        vertices = listOf(Point2D(first.x, first.y), Point2D(midPt.x, midPt.y), Point2D(last.x, last.y)),
        strokeColorArgb = strokeColorArgb,
        fillColorArgb = null,
        strokeWidthPt = strokeWidthPt,
        zIndex = zIndex,
      )
    }

    // 2. Closed Shapes — check Circle / Ellipse fit first using normalized radial variance
    val cx = (minX + maxX) * 0.5f
    val cy = (minY + maxY) * 0.5f
    val rx = (width * 0.5f).coerceAtLeast(1f)
    val ry = (height * 0.5f).coerceAtLeast(1f)
    val radialErrors = points.map { pt ->
      val nx = (pt.x - cx) / rx
      val ny = (pt.y - cy) / ry
      abs(hypot(nx, ny) - 1f)
    }
    val meanRadialErr = radialErrors.average().toFloat()

    // Polygon simplification for Triangle / Rectangle / Square / Polygon
    val raw2D = points.map { Point2D(it.x, it.y) }
    val simplified = StrokeGeometry.douglasPeucker(raw2D, epsilon = (diagonal * 0.085f).coerceAtLeast(6f))
    val uniqueVertices = if (simplified.size > 2 &&
      hypot(simplified.first().x - simplified.last().x, simplified.first().y - simplified.last().y) < diagonal * 0.22f
    ) {
      simplified.dropLast(1)
    } else {
      simplified
    }

    // Triangle (3 vertices)
    if (uniqueVertices.size == 3 && meanRadialErr > 0.10f) {
      return ShapeObject(
        id = UUID.randomUUID().toString(),
        type = ShapeType.TRIANGLE,
        startX = minX,
        startY = minY,
        endX = maxX,
        endY = maxY,
        vertices = uniqueVertices,
        strokeColorArgb = strokeColorArgb,
        fillColorArgb = fillColorArgb,
        strokeWidthPt = strokeWidthPt,
        zIndex = zIndex,
      )
    }

    // Rectangle / Square (4 clear vertices; a rectangle's normalized mean radial error is ~0.148)
    if (uniqueVertices.size == 4 && meanRadialErr > 0.095f) {
      val aspect = min(width, height) / max(width, height)
      return if (aspect >= 0.84f) {
        val side = (width + height) * 0.5f
        ShapeObject(
          id = UUID.randomUUID().toString(),
          type = ShapeType.SQUARE,
          startX = cx - side * 0.5f,
          startY = cy - side * 0.5f,
          endX = cx + side * 0.5f,
          endY = cy + side * 0.5f,
          strokeColorArgb = strokeColorArgb,
          fillColorArgb = fillColorArgb,
          strokeWidthPt = strokeWidthPt,
          zIndex = zIndex,
        )
      } else {
        ShapeObject(
          id = UUID.randomUUID().toString(),
          type = ShapeType.RECTANGLE,
          startX = minX,
          startY = minY,
          endX = maxX,
          endY = maxY,
          strokeColorArgb = strokeColorArgb,
          fillColorArgb = fillColorArgb,
          strokeWidthPt = strokeWidthPt,
          zIndex = zIndex,
        )
      }
    }

    // Circle or Ellipse (low normalized radial error)
    if (meanRadialErr <= 0.16f) {
      val aspect = min(width, height) / max(width, height)
      return if (aspect >= 0.82f) {
        val side = (width + height) * 0.5f
        ShapeObject(
          id = UUID.randomUUID().toString(),
          type = ShapeType.CIRCLE,
          startX = cx - side * 0.5f,
          startY = cy - side * 0.5f,
          endX = cx + side * 0.5f,
          endY = cy + side * 0.5f,
          strokeColorArgb = strokeColorArgb,
          fillColorArgb = fillColorArgb,
          strokeWidthPt = strokeWidthPt,
          zIndex = zIndex,
        )
      } else {
        ShapeObject(
          id = UUID.randomUUID().toString(),
          type = ShapeType.ELLIPSE,
          startX = minX,
          startY = minY,
          endX = maxX,
          endY = maxY,
          strokeColorArgb = strokeColorArgb,
          fillColorArgb = fillColorArgb,
          strokeWidthPt = strokeWidthPt,
          zIndex = zIndex,
        )
      }
    }

    // Polygon (5..8 vertices)
    if (uniqueVertices.size in 5..8) {
      return ShapeObject(
        id = UUID.randomUUID().toString(),
        type = ShapeType.POLYGON,
        startX = minX,
        startY = minY,
        endX = maxX,
        endY = maxY,
        vertices = uniqueVertices,
        strokeColorArgb = strokeColorArgb,
        fillColorArgb = fillColorArgb,
        strokeWidthPt = strokeWidthPt,
        zIndex = zIndex,
      )
    }

    // Fallback to Ellipse for smooth closed loops
    return ShapeObject(
      id = UUID.randomUUID().toString(),
      type = ShapeType.ELLIPSE,
      startX = minX,
      startY = minY,
      endX = maxX,
      endY = maxY,
      strokeColorArgb = strokeColorArgb,
      fillColorArgb = fillColorArgb,
      strokeWidthPt = strokeWidthPt,
      zIndex = zIndex,
    )
  }

  private fun normalizeAngleDiff(rad: Float): Float {
    var a = rad
    while (a > Math.PI) a -= (2.0 * Math.PI).toFloat()
    while (a < -Math.PI) a += (2.0 * Math.PI).toFloat()
    return a
  }
}
