package com.example.greatnotes.core.handwriting

import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure-Kotlin geometry utilities for stroke smoothing, pressure/tilt width modulation,
 * bounding boxes, distance hit-testing, and Douglas-Peucker simplification.
 */
object StrokeGeometry {

  /**
   * Applies light, corner-preserving exponential smoothing so handwriting feels fluid
   * without rounding out sharp letters or numerals.
   */
  fun smoothPoints(points: List<StrokePoint>, smoothingFactor: Float): List<StrokePoint> {
    if (points.size <= 2 || smoothingFactor <= 0.02f) return points
    val alpha = (1f - smoothingFactor.coerceIn(0f, 0.72f) * 0.65f).coerceIn(0.35f, 1f)
    val result = ArrayList<StrokePoint>(points.size)
    result.add(points.first())
    var sx = points.first().x
    var sy = points.first().y
    for (i in 1 until points.lastIndex) {
      val pt = points[i]
      sx = sx + (pt.x - sx) * alpha
      sy = sy + (pt.y - sy) * alpha
      result.add(pt.copy(x = sx, y = sy))
    }
    result.add(points.last())
    return result
  }

  /**
   * Computes natural variable stroke width from hardware pressure, tilt, and tool type.
   */
  fun computeSegmentWidth(
    tool: StrokeToolType,
    baseWidthPt: Float,
    pressure: Float,
    tiltRad: Float,
  ): Float {
    val p = pressure.coerceIn(0.08f, 1.0f)
    return when (tool) {
      StrokeToolType.PEN -> {
        val factor = 0.58f + p * 0.84f
        (baseWidthPt * factor).coerceAtLeast(0.6f)
      }
      StrokeToolType.PENCIL -> {
        val tiltFactor = 1f + (abs(tiltRad).coerceIn(0f, 1.2f) * 1.15f)
        val pressureFactor = 0.65f + p * 0.65f
        (baseWidthPt * pressureFactor * tiltFactor).coerceAtLeast(0.6f)
      }
      StrokeToolType.HIGHLIGHTER -> baseWidthPt
    }
  }

  fun strokeBounds(stroke: InkStroke): CanvasRect? {
    if (stroke.points.isEmpty()) return null
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    for (pt in stroke.points) {
      if (pt.x < minX) minX = pt.x
      if (pt.y < minY) minY = pt.y
      if (pt.x > maxX) maxX = pt.x
      if (pt.y > maxY) maxY = pt.y
    }
    val pad = stroke.baseWidthPt * 0.5f
    return CanvasRect(minX - pad, minY - pad, maxX + pad, maxY + pad)
  }

  fun shapeBounds(shape: ShapeObject): CanvasRect {
    if (shape.vertices.isNotEmpty()) {
      var minX = Float.POSITIVE_INFINITY
      var minY = Float.POSITIVE_INFINITY
      var maxX = Float.NEGATIVE_INFINITY
      var maxY = Float.NEGATIVE_INFINITY
      for (v in shape.vertices) {
        if (v.x < minX) minX = v.x
        if (v.y < minY) minY = v.y
        if (v.x > maxX) maxX = v.x
        if (v.y > maxY) maxY = v.y
      }
      val pad = shape.strokeWidthPt * 0.5f
      return CanvasRect(minX - pad, minY - pad, maxX + pad, maxY + pad)
    }
    val pad = shape.strokeWidthPt * 0.5f
    return CanvasRect(
      left = min(shape.startX, shape.endX) - pad,
      top = min(shape.startY, shape.endY) - pad,
      right = max(shape.startX, shape.endX) + pad,
      bottom = max(shape.startY, shape.endY) + pad,
    )
  }

  fun textBoxBounds(box: com.example.greatnotes.core.model.TextBoxObject): CanvasRect =
    CanvasRect(box.x, box.y, box.x + box.width, box.y + box.height)

  fun imageBounds(img: com.example.greatnotes.core.model.ImageObject): CanvasRect =
    CanvasRect(img.x, img.y, img.x + img.width, img.y + img.height)

  fun hyperlinkBounds(link: com.example.greatnotes.core.model.HyperlinkObject): CanvasRect =
    CanvasRect(link.x, link.y, link.x + link.width, link.y + link.height)

  fun tapeBounds(tape: com.example.greatnotes.core.model.TapeStripObject): CanvasRect =
    CanvasRect(tape.x, tape.y, tape.x + tape.width, tape.y + tape.height)

  fun computeContentBounds(payload: com.example.greatnotes.core.model.PageContentPayload): CanvasRect? {
    val rects = ArrayList<CanvasRect>(
      payload.strokes.size + payload.shapes.size + payload.textBoxes.size +
        payload.images.size + payload.hyperlinks.size + payload.tapes.size,
    )
    payload.strokes.forEach { strokeBounds(it)?.let(rects::add) }
    payload.shapes.forEach { rects.add(shapeBounds(it)) }
    payload.textBoxes.forEach { rects.add(textBoxBounds(it)) }
    payload.images.forEach { rects.add(imageBounds(it)) }
    payload.hyperlinks.forEach { rects.add(hyperlinkBounds(it)) }
    payload.tapes.forEach { rects.add(tapeBounds(it)) }
    return unionBounds(rects)
  }

  fun rectHitTest(rect: CanvasRect, x: Float, y: Float, tolerancePt: Float = 4f): Boolean =
    x in (rect.left - tolerancePt)..(rect.right + tolerancePt) &&
      y in (rect.top - tolerancePt)..(rect.bottom + tolerancePt)

  fun rotatedRectHitTest(
    rect: CanvasRect,
    rotationDeg: Float,
    x: Float,
    y: Float,
    tolerancePt: Float = 4f,
  ): Boolean {
    if (abs(rotationDeg) < 0.01f) return rectHitTest(rect, x, y, tolerancePt)
    val local = rotatePoint(x, y, rect.centerX, rect.centerY, -rotationDeg * kotlin.math.PI / 180.0)
    return rectHitTest(rect, local.x, local.y, tolerancePt)
  }

  fun unionBounds(rects: List<CanvasRect>): CanvasRect? {
    if (rects.isEmpty()) return null
    var l = Float.POSITIVE_INFINITY
    var t = Float.POSITIVE_INFINITY
    var r = Float.NEGATIVE_INFINITY
    var b = Float.NEGATIVE_INFINITY
    for (rect in rects) {
      if (rect.left < l) l = rect.left
      if (rect.top < t) t = rect.top
      if (rect.right > r) r = rect.right
      if (rect.bottom > b) b = rect.bottom
    }
    return CanvasRect(l, t, r, b)
  }

  fun rectsIntersect(a: CanvasRect, b: CanvasRect): Boolean =
    a.left <= b.right && a.right >= b.left && a.top <= b.bottom && a.bottom >= b.top

  fun distancePointToSegment(
    px: Float,
    py: Float,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
  ): Float {
    val dx = x2 - x1
    val dy = y2 - y1
    val lenSq = dx * dx + dy * dy
    if (lenSq < 1e-6f) return hypot(px - x1, py - y1)
    val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0f, 1f)
    val projX = x1 + t * dx
    val projY = y1 + t * dy
    return hypot(px - projX, py - projY)
  }

  fun polylineLength(points: List<StrokePoint>): Float {
    if (points.size < 2) return 0f
    var sum = 0f
    for (i in 1 until points.size) {
      sum += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
    }
    return sum
  }

  fun douglasPeucker(points: List<Point2D>, epsilon: Float): List<Point2D> {
    if (points.size <= 2) return points
    var maxDist = 0f
    var splitIndex = 0
    val start = points.first()
    val end = points.last()
    for (i in 1 until points.lastIndex) {
      val d = distancePointToSegment(points[i].x, points[i].y, start.x, start.y, end.x, end.y)
      if (d > maxDist) {
        maxDist = d
        splitIndex = i
      }
    }
    return if (maxDist > epsilon) {
      val left = douglasPeucker(points.subList(0, splitIndex + 1), epsilon)
      val right = douglasPeucker(points.subList(splitIndex, points.size), epsilon)
      left.dropLast(1) + right
    } else {
      listOf(start, end)
    }
  }

  /**
   * Level-of-Detail (LOD) vertex decimation for rendering very long strokes when zoomed out.
   * Preserves start/end points and visual shape while reducing vertex count at low viewport scales.
   */
  fun decimateStrokeForViewport(
    points: List<StrokePoint>,
    viewportScale: Float = 1.0f,
  ): List<StrokePoint> {
    val safeScale = viewportScale.coerceAtLeast(0.15f)
    if (points.size <= 48 || safeScale >= 0.85f) return points
    val minGapPt = (0.75f / safeScale).coerceIn(0.6f, 4.5f)
    val out = ArrayList<StrokePoint>(points.size / 2 + 2)
    val first = points.first()
    out.add(first)
    var lastX = first.x
    var lastY = first.y
    for (i in 1 until points.lastIndex) {
      val pt = points[i]
      if (hypot(pt.x - lastX, pt.y - lastY) >= minGapPt) {
        out.add(pt)
        lastX = pt.x
        lastY = pt.y
      }
    }
    out.add(points.last())
    return out
  }

  /**
   * Compresses near-collinear redundant samples on stroke commit while preserving pressure, tilt,
   * and sharp handwriting corners so large notebooks stay compact on disk and fast to render.
   */
  fun compressStrokePoints(
    points: List<StrokePoint>,
    tolerancePt: Float = 0.22f,
  ): List<StrokePoint> {
    if (points.size <= 4 || tolerancePt <= 0f) return points
    val out = ArrayList<StrokePoint>(points.size)
    out.add(points.first())
    var anchor = points.first()
    for (i in 1 until points.lastIndex) {
      val curr = points[i]
      val next = points[i + 1]
      val perpDist = distancePointToSegment(curr.x, curr.y, anchor.x, anchor.y, next.x, next.y)
      val pressureDelta = abs(curr.pressure - anchor.pressure)
      if (perpDist >= tolerancePt || pressureDelta >= 0.08f || hypot(curr.x - anchor.x, curr.y - anchor.y) >= 8f) {
        out.add(curr)
        anchor = curr
      }
    }
    out.add(points.last())
    return out
  }

  fun rotatePoint(x: Float, y: Float, cx: Float, cy: Float, angleRad: Double): Point2D {
    val dx = x - cx
    val dy = y - cy
    val c = cos(angleRad)
    val s = sin(angleRad)
    return Point2D(
      x = (cx + dx * c - dy * s).toFloat(),
      y = (cy + dx * s + dy * c).toFloat(),
    )
  }

  fun shapeHitTest(shape: ShapeObject, x: Float, y: Float, tolerancePt: Float): Boolean {
    val cx = (shape.startX + shape.endX) * 0.5f
    val cy = (shape.startY + shape.endY) * 0.5f
    val needsUnrotate = abs(shape.rotationDeg) >= 0.01f &&
      shape.vertices.isEmpty() &&
      shape.type != ShapeType.LINE &&
      shape.type != ShapeType.ARROW
    val testPt = if (needsUnrotate) {
      rotatePoint(x, y, cx, cy, -shape.rotationDeg * kotlin.math.PI / 180.0)
    } else {
      Point2D(x, y)
    }
    val tx = testPt.x
    val ty = testPt.y

    val bounds = shapeBounds(shape)
    val expanded = CanvasRect(
      bounds.left - tolerancePt,
      bounds.top - tolerancePt,
      bounds.right + tolerancePt,
      bounds.bottom + tolerancePt,
    )
    if (tx < expanded.left || tx > expanded.right || ty < expanded.top || ty > expanded.bottom) {
      return false
    }

    return when (shape.type) {
      ShapeType.LINE, ShapeType.ARROW -> {
        distancePointToSegment(tx, ty, shape.startX, shape.startY, shape.endX, shape.endY) <=
          tolerancePt + shape.strokeWidthPt * 0.5f
      }
      ShapeType.TRIANGLE, ShapeType.POLYGON, ShapeType.CURVE -> {
        val verts = shape.vertices
        if (verts.size < 2) return true
        val closed = shape.type != ShapeType.CURVE
        val count = if (closed) verts.size else verts.size - 1
        for (i in 0 until count) {
          val a = verts[i]
          val b = verts[(i + 1) % verts.size]
          if (distancePointToSegment(tx, ty, a.x, a.y, b.x, b.y) <= tolerancePt + shape.strokeWidthPt * 0.5f) {
            return true
          }
        }
        shape.fillColorArgb != null && closed && pointInPolygon(tx, ty, verts)
      }
      ShapeType.CIRCLE, ShapeType.ELLIPSE -> {
        val rx = (abs(shape.endX - shape.startX) * 0.5f).coerceAtLeast(1f)
        val ry = (abs(shape.endY - shape.startY) * 0.5f).coerceAtLeast(1f)
        val norm = hypot((tx - cx) / rx, (ty - cy) / ry)
        if (shape.fillColorArgb != null) norm <= 1.15f
        else abs(norm - 1f) * min(rx, ry) <= tolerancePt + shape.strokeWidthPt * 0.5f
      }
      else -> {
        val l = min(shape.startX, shape.endX)
        val r = max(shape.startX, shape.endX)
        val t = min(shape.startY, shape.endY)
        val b = max(shape.startY, shape.endY)
        if (shape.fillColorArgb != null) {
          tx in (l - tolerancePt)..(r + tolerancePt) && ty in (t - tolerancePt)..(b + tolerancePt)
        } else {
          val tol = tolerancePt + shape.strokeWidthPt * 0.5f
          val nearTop = distancePointToSegment(tx, ty, l, t, r, t) <= tol
          val nearBottom = distancePointToSegment(tx, ty, l, b, r, b) <= tol
          val nearLeft = distancePointToSegment(tx, ty, l, t, l, b) <= tol
          val nearRight = distancePointToSegment(tx, ty, r, t, r, b) <= tol
          nearTop || nearBottom || nearLeft || nearRight
        }
      }
    }
  }

  fun pointInPolygon(px: Float, py: Float, polygon: List<Point2D>): Boolean {
    if (polygon.size < 3) return false
    var inside = false
    var j = polygon.lastIndex
    for (i in polygon.indices) {
      val xi = polygon[i].x
      val yi = polygon[i].y
      val xj = polygon[j].x
      val yj = polygon[j].y
      val intersects = ((yi > py) != (yj > py)) &&
        (px < (xj - xi) * (py - yi) / ((yj - yi).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + xi)
      if (intersects) inside = !inside
      j = i
    }
    return inside
  }
}
