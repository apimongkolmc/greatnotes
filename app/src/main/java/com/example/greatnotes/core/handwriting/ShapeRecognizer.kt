package com.example.greatnotes.core.handwriting

import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Geometric shape recognizer & explicit shape factory supporting Lines, Arrows,
 * Circles, Ellipses, Squares, Rectangles, Rounded Rectangles, Triangles, Polygons, and Curves
 * across Pen, Pencil, and Highlighter tools.
 */
object ShapeRecognizer {

  const val DEFAULT_HOLD_THRESHOLD_MS: Long = 500L
  const val MIN_HOLD_THRESHOLD_MS: Long = 300L
  const val MAX_HOLD_THRESHOLD_MS: Long = 1000L

  fun defaultAlphaForTool(tool: StrokeToolType): Float =
    if (tool == StrokeToolType.HIGHLIGHTER) 0.34f else 1f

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
    tool: StrokeToolType = StrokeToolType.PEN,
    alpha: Float = defaultAlphaForTool(tool),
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
        alpha = alpha,
        zIndex = zIndex,
        tool = tool,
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
          alpha = alpha,
          zIndex = zIndex,
          tool = tool,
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
        alpha = alpha,
        zIndex = zIndex,
        tool = tool,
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
        alpha = alpha,
        zIndex = zIndex,
        tool = tool,
      )
    }
  }

  /**
   * Analyzes a raw freehand stroke and classifies it into a clean editable [ShapeObject],
   * preserving the originating [tool] (Pen, Pencil, or Highlighter) and [alpha],
   * or returns null if the stroke is too short / ambiguous.
   */
  fun recognize(
    points: List<StrokePoint>,
    strokeColorArgb: Long,
    fillColorArgb: Long?,
    strokeWidthPt: Float,
    zIndex: Int,
    tool: StrokeToolType = StrokeToolType.PEN,
    alpha: Float = defaultAlphaForTool(tool),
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
          alpha = alpha,
          zIndex = zIndex,
          tool = tool,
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
              alpha = alpha,
              zIndex = zIndex,
              tool = tool,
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
        alpha = alpha,
        zIndex = zIndex,
        tool = tool,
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
        alpha = alpha,
        zIndex = zIndex,
        tool = tool,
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
          alpha = alpha,
          zIndex = zIndex,
          tool = tool,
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
          alpha = alpha,
          zIndex = zIndex,
          tool = tool,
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
          alpha = alpha,
          zIndex = zIndex,
          tool = tool,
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
          alpha = alpha,
          zIndex = zIndex,
          tool = tool,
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
        alpha = alpha,
        zIndex = zIndex,
        tool = tool,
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
      alpha = alpha,
      zIndex = zIndex,
      tool = tool,
    )
  }

  private fun normalizeAngleDiff(rad: Float): Float {
    var a = rad
    while (a > Math.PI) a -= (2.0 * Math.PI).toFloat()
    while (a < -Math.PI) a += (2.0 * Math.PI).toFloat()
    return a
  }
}

/**
 * Pure-Kotlin geometric outline sampler that converts any [ShapeObject] into high-resolution
 * editable [InkStroke] outlines (`isShapeSegment = true`), preserving its tool style (Pen, Pencil,
 * or Highlighter), color, stroke width, alpha, z-index, and rotation so Option B partial shape
 * erasing can cleanly remove ONLY the erased portion while keeping remaining segments intact.
 */
object ShapeGeometrySampler {

  fun sampleShapeToStrokes(
    shape: ShapeObject,
    spacingPt: Float = 3.0f,
  ): List<InkStroke> {
    val step = spacingPt.coerceIn(1.5f, 8f)
    val l = min(shape.startX, shape.endX)
    val r = max(shape.startX, shape.endX)
    val t = min(shape.startY, shape.endY)
    val b = max(shape.startY, shape.endY)
    val cx = (l + r) * 0.5f
    val cy = (t + b) * 0.5f
    val applyRotation = shape.rotationDeg != 0f &&
      shape.vertices.isEmpty() &&
      shape.type != ShapeType.LINE &&
      shape.type != ShapeType.ARROW

    val rawPolylines: List<List<Point2D>> = when (shape.type) {
      ShapeType.LINE -> listOf(
        sampleSegment(Point2D(shape.startX, shape.startY), Point2D(shape.endX, shape.endY), step),
      )

      ShapeType.ARROW -> {
        val shaft = sampleSegment(Point2D(shape.startX, shape.startY), Point2D(shape.endX, shape.endY), step)
        val angle = atan2(shape.endY - shape.startY, shape.endX - shape.startX)
        val headLen = (shape.strokeWidthPt * 4.5f).coerceIn(10f, 26f)
        val spread = 0.48
        val tip = Point2D(shape.endX, shape.endY)
        val barbLeft = Point2D(
          shape.endX - headLen * cos(angle - spread).toFloat(),
          shape.endY - headLen * sin(angle - spread).toFloat(),
        )
        val barbRight = Point2D(
          shape.endX - headLen * cos(angle + spread).toFloat(),
          shape.endY - headLen * sin(angle + spread).toFloat(),
        )
        listOf(
          shaft,
          sampleSegment(tip, barbLeft, step),
          sampleSegment(tip, barbRight, step),
        )
      }

      ShapeType.RECTANGLE, ShapeType.SQUARE -> {
        val corners = listOf(
          Point2D(l, t),
          Point2D(r, t),
          Point2D(r, b),
          Point2D(l, b),
        )
        listOf(sampleClosedPolygon(corners, step))
      }

      ShapeType.ROUNDED_RECTANGLE -> {
        val corner = (min(r - l, b - t) * 0.16f).coerceIn(6f, 24f)
        listOf(sampleRoundedRect(l, t, r, b, corner, step))
      }

      ShapeType.CIRCLE, ShapeType.ELLIPSE -> {
        val rx = ((r - l) * 0.5f).coerceAtLeast(1f)
        val ry = ((b - t) * 0.5f).coerceAtLeast(1f)
        val approxPerimeter = (PI * (3.0 * (rx + ry) - kotlin.math.sqrt(((3.0 * rx + ry) * (rx + 3.0 * ry))))).toFloat()
        val steps = (approxPerimeter / step).toInt().coerceIn(36, 240)
        val pts = ArrayList<Point2D>(steps + 1)
        for (i in 0..steps) {
          val a = (i.toDouble() / steps.toDouble()) * 2.0 * PI
          pts.add(Point2D(cx + (rx * cos(a)).toFloat(), cy + (ry * sin(a)).toFloat()))
        }
        listOf(pts)
      }

      ShapeType.TRIANGLE, ShapeType.POLYGON -> {
        val verts = if (shape.vertices.size >= 3) {
          shape.vertices
        } else {
          listOf(Point2D((l + r) * 0.5f, t), Point2D(r, b), Point2D(l, b))
        }
        listOf(sampleClosedPolygon(verts, step))
      }

      ShapeType.CURVE -> {
        val verts = shape.vertices
        if (verts.size >= 3) {
          listOf(sampleQuadraticCurve(verts[0], verts[1], verts[2], step))
        } else {
          listOf(sampleSegment(Point2D(shape.startX, shape.startY), Point2D(shape.endX, shape.endY), step))
        }
      }
    }

    return rawPolylines.mapNotNull { polyline ->
      if (polyline.size < 2) return@mapNotNull null
      val transformed = if (applyRotation) {
        val rad = Math.toRadians(shape.rotationDeg.toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        polyline.map { p ->
          val dx = p.x - cx
          val dy = p.y - cy
          Point2D(cx + dx * cosR - dy * sinR, cy + dx * sinR + dy * cosR)
        }
      } else {
        polyline
      }
      InkStroke(
        id = UUID.randomUUID().toString(),
        tool = shape.tool,
        colorArgb = shape.strokeColorArgb,
        baseWidthPt = shape.strokeWidthPt,
        alpha = shape.alpha,
        zIndex = shape.zIndex,
        isLocked = shape.isLocked,
        points = transformed.mapIndexed { idx, p ->
          StrokePoint(x = p.x, y = p.y, pressure = 0.5f, tilt = 0f, dtMs = idx * 2L)
        },
        isShapeSegment = true,
      )
    }
  }

  private fun sampleSegment(a: Point2D, b: Point2D, step: Float): List<Point2D> {
    val len = hypot(b.x - a.x, b.y - a.y)
    val count = (len / step).toInt().coerceAtLeast(1)
    val out = ArrayList<Point2D>(count + 1)
    for (i in 0..count) {
      val f = i.toFloat() / count.toFloat()
      out.add(Point2D(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f))
    }
    return out
  }

  private fun sampleClosedPolygon(vertices: List<Point2D>, step: Float): List<Point2D> {
    if (vertices.size < 2) return vertices
    val out = ArrayList<Point2D>()
    for (i in vertices.indices) {
      val a = vertices[i]
      val b = vertices[(i + 1) % vertices.size]
      val seg = sampleSegment(a, b, step)
      if (out.isEmpty()) {
        out.addAll(seg)
      } else {
        out.addAll(seg.drop(1))
      }
    }
    return out
  }

  private fun sampleRoundedRect(
    l: Float,
    t: Float,
    r: Float,
    b: Float,
    radius: Float,
    step: Float,
  ): List<Point2D> {
    val cr = radius.coerceIn(0f, min((r - l) * 0.5f, (b - t) * 0.5f))
    val out = ArrayList<Point2D>()

    fun append(pts: List<Point2D>) {
      if (out.isEmpty()) out.addAll(pts) else out.addAll(pts.drop(1))
    }

    fun arc(acx: Float, acy: Float, startRad: Double, endRad: Double): List<Point2D> {
      val arcLen = abs(endRad - startRad).toFloat() * cr
      val count = (arcLen / step).toInt().coerceAtLeast(4)
      return (0..count).map { i ->
        val a = startRad + (endRad - startRad) * (i.toDouble() / count.toDouble())
        Point2D(acx + (cr * cos(a)).toFloat(), acy + (cr * sin(a)).toFloat())
      }
    }

    append(sampleSegment(Point2D(l + cr, t), Point2D(r - cr, t), step))
    append(arc(r - cr, t + cr, -PI * 0.5, 0.0))
    append(sampleSegment(Point2D(r, t + cr), Point2D(r, b - cr), step))
    append(arc(r - cr, b - cr, 0.0, PI * 0.5))
    append(sampleSegment(Point2D(r - cr, b), Point2D(l + cr, b), step))
    append(arc(l + cr, b - cr, PI * 0.5, PI))
    append(sampleSegment(Point2D(l, b - cr), Point2D(l, t + cr), step))
    append(arc(l + cr, t + cr, PI, PI * 1.5))
    return out
  }

  private fun sampleQuadraticCurve(p0: Point2D, p1: Point2D, p2: Point2D, step: Float): List<Point2D> {
    val approxLen = hypot(p1.x - p0.x, p1.y - p0.y) + hypot(p2.x - p1.x, p2.y - p1.y)
    val count = (approxLen / step).toInt().coerceIn(12, 160)
    return (0..count).map { i ->
      val t = i.toFloat() / count.toFloat()
      val omt = 1f - t
      val x = omt * omt * p0.x + 2f * omt * t * p1.x + t * t * p2.x
      val y = omt * omt * p0.y + 2f * omt * t * p1.y + t * t * p2.y
      Point2D(x, y)
    }
  }
}
