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
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Native Greatnotes 2.0 mathematical instruments rendered directly over the notebook canvas.
 */
enum class MathInstrumentType(
  val displayName: String,
  val shortLabel: String,
) {
  RULER("Ruler", "Ruler"),
  PROTRACTOR("Semi-Circle / Protractor", "Protractor"),
  COMPASS("Compass (วงเวียนใหญ่)", "Compass"),
  TRIANGLE_45("45° Triangle Ruler", "45° Triangle"),
  TRIANGLE_30_60("30°/60° Set Square", "30°/60°"),
}

/**
 * Hit-test region on an active mathematical instrument so dragging/rotating/adjusting handles
 * never triggers accidental handwriting on the underlying page.
 */
enum class MathHitZone {
  NONE,
  MOVE_BODY,
  ROTATE_HANDLE,
  COMPASS_CENTER_HANDLE,
  COMPASS_RADIUS_HANDLE,
  COMPASS_SWEEP_HANDLE,
  PROTRACTOR_ARM_HANDLE,
}

/**
 * Immutable page-space geometry state of an active mathematical instrument.
 */
data class MathInstrumentState(
  val type: MathInstrumentType,
  val centerXPt: Float,
  val centerYPt: Float,
  val rotationDeg: Float = 0f,
  val lengthPt: Float = 340f,
  val widthPt: Float = 56f,
  val radiusPt: Float = 128f,
  val armAngleDeg: Float = 45f,
  val isFlipped: Boolean = false,
  val angleSnappingEnabled: Boolean = true,
  val activeCompassArcStartDeg: Float? = null,
  val activeCompassArcSweepDeg: Float = 0f,
) {
  val radiusCm: Float
    get() = radiusPt / MathInstrumentEngine.POINTS_PER_CM

  val lengthCm: Float
    get() = lengthPt / MathInstrumentEngine.POINTS_PER_CM
}

/**
 * Complete overlay state shared between [com.example.greatnotes.core.rendering.GreatnotesCanvasView]
 * and Cast View ([com.example.greatnotes.core.display.ExternalDisplayFrameSnapshot]).
 */
data class MathInstrumentOverlayState(
  val activeInstrument: MathInstrumentState? = null,
  val activeEdgeHighlightId: Int? = null,
  val liveMeasurementLabel: String? = null,
) {
  val isActive: Boolean
    get() = activeInstrument != null
}

/**
 * Result of snapping a stylus/finger drawing point to a mathematical instrument's guiding edge or arc.
 */
data class MathEdgeSnapResult(
  val snappedX: Float,
  val snappedY: Float,
  val edgeId: Int,
  val distancePt: Float,
  val angleDeg: Float = 0f,
)

/**
 * Committed compass geometry: either a full editable [ShapeObject] circle or a smooth [InkStroke] arc.
 */
data class CompassCommittedGeometry(
  val fullCircleShape: ShapeObject? = null,
  val arcStroke: InkStroke? = null,
)

/**
 * Pure-Kotlin geometry, snapping, hit-testing, and drawing-commitment engine for Greatnotes 2.0's
 * native mathematical instruments (Ruler, Semi-Circle / Protractor, Compass, 45° Triangle Ruler,
 * and 30°/60° Set Square).
 */
object MathInstrumentEngine {

  /** 1 cm in standard PostScript/PDF points (72 pt/in ÷ 2.54 cm/in). */
  const val POINTS_PER_CM: Float = 28.3465f

  const val MIN_RADIUS_PT: Float = 28f
  const val MAX_RADIUS_PT: Float = 290f
  const val DEFAULT_SNAP_STEP_DEG: Float = 15f
  const val DEFAULT_SNAP_TOLERANCE_DEG: Float = 3.5f
  const val FULL_CIRCLE_SWEEP_THRESHOLD_DEG: Float = 348f

  fun createDefault(
    type: MathInstrumentType,
    pageWidthPt: Float,
    pageHeightPt: Float,
  ): MathInstrumentState {
    val cx = pageWidthPt * 0.5f
    val cy = pageHeightPt * 0.48f
    return when (type) {
      MathInstrumentType.RULER -> MathInstrumentState(
        type = type,
        centerXPt = cx,
        centerYPt = cy,
        rotationDeg = 0f,
        lengthPt = (pageWidthPt * 0.68f).coerceIn(240f, 460f),
        widthPt = 58f,
      )
      MathInstrumentType.PROTRACTOR -> MathInstrumentState(
        type = type,
        centerXPt = cx,
        centerYPt = cy + 36f,
        rotationDeg = 0f,
        radiusPt = (min(pageWidthPt, pageHeightPt) * 0.27f).coerceIn(110f, 190f),
        armAngleDeg = 45f,
      )
      MathInstrumentType.COMPASS -> MathInstrumentState(
        type = type,
        centerXPt = cx,
        centerYPt = cy,
        rotationDeg = 0f,
        radiusPt = (min(pageWidthPt, pageHeightPt) * 0.19f).coerceIn(72f, 150f),
        armAngleDeg = 25f,
      )
      MathInstrumentType.TRIANGLE_45 -> MathInstrumentState(
        type = type,
        centerXPt = cx - 95f,
        centerYPt = cy + 85f,
        rotationDeg = 0f,
        lengthPt = (min(pageWidthPt, pageHeightPt) * 0.36f).coerceIn(160f, 260f),
      )
      MathInstrumentType.TRIANGLE_30_60 -> MathInstrumentState(
        type = type,
        centerXPt = cx - 105f,
        centerYPt = cy + 70f,
        rotationDeg = 0f,
        lengthPt = (min(pageWidthPt, pageHeightPt) * 0.42f).coerceIn(180f, 290f),
      )
    }
  }

  fun normalizeAngle(deg: Float): Float {
    var d = deg % 360f
    if (d < 0f) d += 360f
    return d
  }

  fun shortestSignedDeltaDeg(fromDeg: Float, toDeg: Float): Float {
    var diff = (toDeg - fromDeg) % 360f
    if (diff > 180f) diff -= 360f
    if (diff < -180f) diff += 360f
    return diff
  }

  fun snapAngleDegrees(
    rawDeg: Float,
    snappingEnabled: Boolean,
    snapStepDeg: Float = DEFAULT_SNAP_STEP_DEG,
    snapToleranceDeg: Float = DEFAULT_SNAP_TOLERANCE_DEG,
  ): Float {
    val norm = normalizeAngle(rawDeg)
    if (!snappingEnabled || snapStepDeg <= 0f) return norm
    val nearest = (norm / snapStepDeg).roundToInt() * snapStepDeg
    val diff = abs(shortestSignedDeltaDeg(norm, nearest))
    return if (diff <= snapToleranceDeg) normalizeAngle(nearest) else norm
  }

  fun measureDistanceCm(x1: Float, y1: Float, x2: Float, y2: Float): Float =
    hypot(x2 - x1, y2 - y1) / POINTS_PER_CM

  fun localToPage(instrument: MathInstrumentState, localX: Float, localY: Float): Point2D {
    val rad = Math.toRadians(instrument.rotationDeg.toDouble())
    val c = cos(rad).toFloat()
    val s = sin(rad).toFloat()
    return Point2D(
      x = instrument.centerXPt + localX * c - localY * s,
      y = instrument.centerYPt + localX * s + localY * c,
    )
  }

  fun pageToLocal(instrument: MathInstrumentState, pageX: Float, pageY: Float): Point2D {
    val dx = pageX - instrument.centerXPt
    val dy = pageY - instrument.centerYPt
    val rad = Math.toRadians(-instrument.rotationDeg.toDouble())
    val c = cos(rad).toFloat()
    val s = sin(rad).toFloat()
    return Point2D(
      x = dx * c - dy * s,
      y = dx * s + dy * c,
    )
  }

  /**
   * Returns the two drawing straight edges (top and bottom) of a [MathInstrumentType.RULER].
   */
  fun rulerEdges(instrument: MathInstrumentState): List<Pair<Point2D, Point2D>> {
    val halfL = instrument.lengthPt * 0.5f
    val halfW = instrument.widthPt * 0.5f
    val topStart = localToPage(instrument, -halfL, -halfW)
    val topEnd = localToPage(instrument, halfL, -halfW)
    val bottomStart = localToPage(instrument, -halfL, halfW)
    val bottomEnd = localToPage(instrument, halfL, halfW)
    return listOf(topStart to topEnd, bottomStart to bottomEnd)
  }

  /**
   * Returns the 3 vertices of a Triangle Ruler in page space:
   * `(rightAngleVertex, horizontalLegEnd, verticalLegEnd)`.
   */
  fun triangleVertices(instrument: MathInstrumentState): Triple<Point2D, Point2D, Point2D> {
    val flipSign = if (instrument.isFlipped) -1f else 1f
    val legA = instrument.lengthPt
    val legB = if (instrument.type == MathInstrumentType.TRIANGLE_30_60) {
      instrument.lengthPt / sqrt(3f)
    } else {
      instrument.lengthPt
    }
    val origin = localToPage(instrument, 0f, 0f)
    val horizEnd = localToPage(instrument, flipSign * legA, 0f)
    val vertEnd = localToPage(instrument, 0f, -legB)
    return Triple(origin, horizEnd, vertEnd)
  }

  fun triangleEdges(instrument: MathInstrumentState): List<Pair<Point2D, Point2D>> {
    val (v0, v1, v2) = triangleVertices(instrument)
    return listOf(v0 to v1, v0 to v2, v1 to v2)
  }

  fun rotationHandlePosition(instrument: MathInstrumentState): Point2D = when (instrument.type) {
    MathInstrumentType.RULER -> localToPage(instrument, instrument.lengthPt * 0.5f - 18f, 0f)
    MathInstrumentType.PROTRACTOR -> localToPage(instrument, instrument.radiusPt * 0.72f, -18f)
    MathInstrumentType.COMPASS -> compassRadiusHandlePosition(instrument)
    MathInstrumentType.TRIANGLE_45, MathInstrumentType.TRIANGLE_30_60 -> {
      val flipSign = if (instrument.isFlipped) -1f else 1f
      val legB = if (instrument.type == MathInstrumentType.TRIANGLE_30_60) {
        instrument.lengthPt / sqrt(3f)
      } else {
        instrument.lengthPt
      }
      localToPage(instrument, flipSign * instrument.lengthPt * 0.24f, -legB * 0.24f)
    }
  }

  fun protractorArmTipPosition(instrument: MathInstrumentState): Point2D {
    val clampedDeg = instrument.armAngleDeg.coerceIn(0f, 180f)
    val rad = Math.toRadians(clampedDeg.toDouble())
    // 0° points right (+X), 90° points up (-Y), 180° points left (-X)
    val lx = (cos(rad) * instrument.radiusPt).toFloat()
    val ly = (-sin(rad) * instrument.radiusPt).toFloat()
    return localToPage(instrument, lx, ly)
  }

  fun compassSweepHandlePosition(instrument: MathInstrumentState): Point2D {
    val rad = Math.toRadians(instrument.armAngleDeg.toDouble())
    return Point2D(
      x = instrument.centerXPt + (cos(rad) * instrument.radiusPt).toFloat(),
      y = instrument.centerYPt + (sin(rad) * instrument.radiusPt).toFloat(),
    )
  }

  fun compassRadiusHandlePosition(instrument: MathInstrumentState): Point2D {
    val rad = Math.toRadians((instrument.armAngleDeg + 180f).toDouble())
    return Point2D(
      x = instrument.centerXPt + (cos(rad) * (instrument.radiusPt * 0.62f).coerceAtLeast(30f)).toFloat(),
      y = instrument.centerYPt + (sin(rad) * (instrument.radiusPt * 0.62f).coerceAtLeast(30f)).toFloat(),
    )
  }

  /**
   * Determines which part of the active mathematical instrument was touched.
   * Deliberately leaves thin exterior margins near drawing edges open ([MathHitZone.NONE]) so
   * users can place their stylus right along a Ruler/Triangle/Protractor/Compass edge to draw.
   */
  fun hitTest(
    instrument: MathInstrumentState,
    pageX: Float,
    pageY: Float,
    viewportScale: Float,
  ): MathHitZone {
    val safeScale = viewportScale.coerceAtLeast(0.35f)
    val handleHitRadius = (24f / safeScale).coerceIn(14f, 38f)

    when (instrument.type) {
      MathInstrumentType.COMPASS -> {
        val sweepTip = compassSweepHandlePosition(instrument)
        if (hypot(pageX - sweepTip.x, pageY - sweepTip.y) <= handleHitRadius * 1.15f) {
          return MathHitZone.COMPASS_SWEEP_HANDLE
        }
        val radiusHandle = compassRadiusHandlePosition(instrument)
        if (hypot(pageX - radiusHandle.x, pageY - radiusHandle.y) <= handleHitRadius) {
          return MathHitZone.COMPASS_RADIUS_HANDLE
        }
        if (hypot(pageX - instrument.centerXPt, pageY - instrument.centerYPt) <= handleHitRadius * 1.15f) {
          return MathHitZone.COMPASS_CENTER_HANDLE
        }
        // Check if touching along the compass hinged legs (between center and sweep tip)
        val distToLeg = StrokeGeometry.distancePointToSegment(
          pageX,
          pageY,
          instrument.centerXPt,
          instrument.centerYPt,
          sweepTip.x,
          sweepTip.y,
        )
        if (distToLeg <= (14f / safeScale).coerceIn(8f, 22f)) {
          return MathHitZone.MOVE_BODY
        }
        return MathHitZone.NONE
      }

      MathInstrumentType.PROTRACTOR -> {
        val armTip = protractorArmTipPosition(instrument)
        if (hypot(pageX - armTip.x, pageY - armTip.y) <= handleHitRadius) {
          return MathHitZone.PROTRACTOR_ARM_HANDLE
        }
        val rotHandle = rotationHandlePosition(instrument)
        if (hypot(pageX - rotHandle.x, pageY - rotHandle.y) <= handleHitRadius) {
          return MathHitZone.ROTATE_HANDLE
        }
        val local = pageToLocal(instrument, pageX, pageY)
        val distFromOrigin = hypot(local.x, local.y)
        val edgeClearance = (8f / safeScale).coerceIn(4f, 12f)
        // Semi-circle body lies in local y <= 0, radius <= R (leave thin rim clearance for arc/baseline drawing)
        if (local.y <= -edgeClearance && distFromOrigin <= (instrument.radiusPt - edgeClearance)) {
          return MathHitZone.MOVE_BODY
        }
        return MathHitZone.NONE
      }

      MathInstrumentType.RULER -> {
        val rotHandle = rotationHandlePosition(instrument)
        if (hypot(pageX - rotHandle.x, pageY - rotHandle.y) <= handleHitRadius) {
          return MathHitZone.ROTATE_HANDLE
        }
        val local = pageToLocal(instrument, pageX, pageY)
        val halfL = instrument.lengthPt * 0.5f
        val halfW = instrument.widthPt * 0.5f
        val edgeClearance = (6f / safeScale).coerceIn(3f, 10f)
        if (abs(local.x) <= halfL && abs(local.y) <= (halfW - edgeClearance).coerceAtLeast(10f)) {
          return MathHitZone.MOVE_BODY
        }
        return MathHitZone.NONE
      }

      MathInstrumentType.TRIANGLE_45, MathInstrumentType.TRIANGLE_30_60 -> {
        val rotHandle = rotationHandlePosition(instrument)
        if (hypot(pageX - rotHandle.x, pageY - rotHandle.y) <= handleHitRadius) {
          return MathHitZone.ROTATE_HANDLE
        }
        val (v0, v1, v2) = triangleVertices(instrument)
        if (pointInTriangle(pageX, pageY, v0, v1, v2)) {
          // Leave a thin 7pt border along all 3 edges so drawing along any edge snaps cleanly
          val edgeClearance = (7f / safeScale).coerceIn(3.5f, 11f)
          val minEdgeDist = minOf(
            StrokeGeometry.distancePointToSegment(pageX, pageY, v0.x, v0.y, v1.x, v1.y),
            StrokeGeometry.distancePointToSegment(pageX, pageY, v0.x, v0.y, v2.x, v2.y),
            StrokeGeometry.distancePointToSegment(pageX, pageY, v1.x, v1.y, v2.x, v2.y),
          )
          if (minEdgeDist > edgeClearance) {
            return MathHitZone.MOVE_BODY
          }
        }
        return MathHitZone.NONE
      }
    }
  }

  /**
   * Snaps a live drawing point to the nearest edge or circular arc of [instrument] when within
   * [snapTolerancePt]. When [lockedEdgeId] is non-null, keeps the stroke smoothly locked to that
   * same guiding edge throughout the drag so straight lines and arcs stay mathematically crisp.
   */
  fun snapDrawingPoint(
    instrument: MathInstrumentState,
    pageX: Float,
    pageY: Float,
    lockedEdgeId: Int? = null,
    snapTolerancePt: Float = 18f,
  ): MathEdgeSnapResult? {
    return when (instrument.type) {
      MathInstrumentType.RULER -> snapToSegmentList(
        edges = rulerEdges(instrument),
        pageX = pageX,
        pageY = pageY,
        lockedEdgeId = lockedEdgeId,
        snapTolerancePt = snapTolerancePt,
      )

      MathInstrumentType.TRIANGLE_45, MathInstrumentType.TRIANGLE_30_60 -> snapToSegmentList(
        edges = triangleEdges(instrument),
        pageX = pageX,
        pageY = pageY,
        lockedEdgeId = lockedEdgeId,
        snapTolerancePt = snapTolerancePt,
      )

      MathInstrumentType.PROTRACTOR -> {
        val local = pageToLocal(instrument, pageX, pageY)
        val r = instrument.radiusPt
        val distOrigin = hypot(local.x, local.y).coerceAtLeast(0.001f)

        // Edge 0: curved 0..180° semi-circle rim
        val rawDeg = Math.toDegrees(atan2((-local.y).toDouble(), local.x.toDouble())).toFloat()
        val inUpperHalf = local.y <= snapTolerancePt
        val clampedRimDeg = rawDeg.coerceIn(0f, 180f)
        val rimRad = Math.toRadians(clampedRimDeg.toDouble())
        val rimPage = localToPage(instrument, (cos(rimRad) * r).toFloat(), (-sin(rimRad) * r).toFloat())
        val rimDist = hypot(pageX - rimPage.x, pageY - rimPage.y)

        // Edge 1: straight flat baseline (-R..+R along y=0)
        val baseStart = localToPage(instrument, -r, 0f)
        val baseEnd = localToPage(instrument, r, 0f)
        val baseSnap = projectOntoSegment(pageX, pageY, baseStart, baseEnd, edgeId = 1)

        // Edge 2: interactive angle measurement ray (origin -> armTip)
        val originPage = localToPage(instrument, 0f, 0f)
        val armTipPage = protractorArmTipPosition(instrument)
        val raySnap = projectOntoSegment(pageX, pageY, originPage, armTipPage, edgeId = 2)

        when (lockedEdgeId) {
          0 -> MathEdgeSnapResult(rimPage.x, rimPage.y, edgeId = 0, distancePt = rimDist, angleDeg = clampedRimDeg)
          1 -> baseSnap
          2 -> raySnap
          else -> {
            val candidates = buildList {
              if (inUpperHalf && rimDist <= snapTolerancePt && distOrigin >= r * 0.55f) {
                add(MathEdgeSnapResult(rimPage.x, rimPage.y, edgeId = 0, distancePt = rimDist, angleDeg = clampedRimDeg))
              }
              if (baseSnap.distancePt <= snapTolerancePt) add(baseSnap)
              if (raySnap.distancePt <= snapTolerancePt) add(raySnap)
            }
            candidates.minByOrNull { it.distancePt }
          }
        }
      }

      MathInstrumentType.COMPASS -> {
        val dx = pageX - instrument.centerXPt
        val dy = pageY - instrument.centerYPt
        val dist = hypot(dx, dy).coerceAtLeast(0.001f)
        val radialError = abs(dist - instrument.radiusPt)
        if (lockedEdgeId == 0 || radialError <= snapTolerancePt) {
          val scale = instrument.radiusPt / dist
          val angleDeg = normalizeAngle(Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat())
          MathEdgeSnapResult(
            snappedX = instrument.centerXPt + dx * scale,
            snappedY = instrument.centerYPt + dy * scale,
            edgeId = 0,
            distancePt = radialError,
            angleDeg = angleDeg,
          )
        } else {
          null
        }
      }
    }
  }

  /**
   * Builds a clean committed circle [ShapeObject] (for full ~360° sweeps) or curved [InkStroke] arc
   * from a Compass sweep, preserving active tool appearance, color, stroke width, and opacity.
   */
  fun buildCompassCommittedGeometry(
    centerXPt: Float,
    centerYPt: Float,
    radiusPt: Float,
    startAngleDeg: Float,
    sweepAngleDeg: Float,
    tool: StrokeToolType,
    colorArgb: Long,
    strokeWidthPt: Float,
    zIndex: Int,
  ): CompassCommittedGeometry {
    val safeRadius = radiusPt.coerceIn(MIN_RADIUS_PT, MAX_RADIUS_PT)
    val alpha = ShapeRecognizer.defaultAlphaForTool(tool)

    if (abs(sweepAngleDeg) >= FULL_CIRCLE_SWEEP_THRESHOLD_DEG) {
      val shape = ShapeObject(
        id = UUID.randomUUID().toString(),
        type = ShapeType.CIRCLE,
        startX = centerXPt - safeRadius,
        startY = centerYPt - safeRadius,
        endX = centerXPt + safeRadius,
        endY = centerYPt + safeRadius,
        strokeColorArgb = colorArgb,
        fillColorArgb = null,
        strokeWidthPt = strokeWidthPt,
        alpha = alpha,
        zIndex = zIndex,
        tool = tool,
      )
      return CompassCommittedGeometry(fullCircleShape = shape)
    }

    val absSweep = abs(sweepAngleDeg).coerceAtLeast(2f)
    val steps = max(12, ((absSweep / 360f) * 96f).roundToInt())
    val points = ArrayList<StrokePoint>(steps + 1)
    for (i in 0..steps) {
      val t = i.toFloat() / steps.toFloat()
      val angleDeg = startAngleDeg + sweepAngleDeg * t
      val rad = Math.toRadians(angleDeg.toDouble())
      points.add(
        StrokePoint(
          x = centerXPt + (cos(rad) * safeRadius).toFloat(),
          y = centerYPt + (sin(rad) * safeRadius).toFloat(),
          pressure = 0.65f,
          dtMs = i * 4L,
        ),
      )
    }
    val stroke = InkStroke(
      id = UUID.randomUUID().toString(),
      tool = tool,
      colorArgb = colorArgb,
      baseWidthPt = strokeWidthPt,
      alpha = alpha,
      zIndex = zIndex,
      points = points,
      isShapeSegment = true,
    )
    return CompassCommittedGeometry(arcStroke = stroke)
  }

  /**
   * Stamps the protractor's current measured angle (0° baseline ray + measurement ray + angle arc)
   * into real editable [InkStroke]s so users can construct exact angles directly onto the page.
   */
  fun buildProtractorAngleConstruction(
    instrument: MathInstrumentState,
    tool: StrokeToolType,
    colorArgb: Long,
    strokeWidthPt: Float,
    baseZIndex: Int,
  ): List<InkStroke> {
    val alpha = ShapeRecognizer.defaultAlphaForTool(tool)
    val origin = localToPage(instrument, 0f, 0f)
    val baseEnd = localToPage(instrument, instrument.radiusPt, 0f)
    val rayEnd = protractorArmTipPosition(instrument)
    val angleDeg = instrument.armAngleDeg.coerceIn(0f, 180f)

    fun segmentStroke(p1: Point2D, p2: Point2D, z: Int): InkStroke {
      val steps = max(8, (hypot(p2.x - p1.x, p2.y - p1.y) / 4f).roundToInt())
      val pts = (0..steps).map { i ->
        val t = i.toFloat() / steps.toFloat()
        StrokePoint(
          x = p1.x + (p2.x - p1.x) * t,
          y = p1.y + (p2.y - p1.y) * t,
          pressure = 0.65f,
        )
      }
      return InkStroke(
        id = UUID.randomUUID().toString(),
        tool = tool,
        colorArgb = colorArgb,
        baseWidthPt = strokeWidthPt,
        alpha = alpha,
        zIndex = z,
        points = pts,
        isShapeSegment = true,
      )
    }

    val arcR = (instrument.radiusPt * 0.32f).coerceIn(18f, 52f)
    val arcSteps = max(8, (angleDeg / 4f).roundToInt())
    val arcPts = (0..arcSteps).map { i ->
      val deg = (angleDeg * i) / arcSteps.toFloat()
      val rad = Math.toRadians(deg.toDouble())
      val pt = localToPage(instrument, (cos(rad) * arcR).toFloat(), (-sin(rad) * arcR).toFloat())
      StrokePoint(x = pt.x, y = pt.y, pressure = 0.6f)
    }
    val arcStroke = InkStroke(
      id = UUID.randomUUID().toString(),
      tool = tool,
      colorArgb = colorArgb,
      baseWidthPt = (strokeWidthPt * 0.8f).coerceAtLeast(1.2f),
      alpha = alpha,
      zIndex = baseZIndex + 2,
      points = arcPts,
      isShapeSegment = true,
    )

    return listOf(
      segmentStroke(origin, baseEnd, baseZIndex),
      segmentStroke(origin, rayEnd, baseZIndex + 1),
      arcStroke,
    )
  }

  private fun snapToSegmentList(
    edges: List<Pair<Point2D, Point2D>>,
    pageX: Float,
    pageY: Float,
    lockedEdgeId: Int?,
    snapTolerancePt: Float,
  ): MathEdgeSnapResult? {
    if (lockedEdgeId != null && lockedEdgeId in edges.indices) {
      val (a, b) = edges[lockedEdgeId]
      return projectOntoSegment(pageX, pageY, a, b, edgeId = lockedEdgeId)
    }
    var best: MathEdgeSnapResult? = null
    edges.forEachIndexed { idx, (a, b) ->
      val projected = projectOntoSegment(pageX, pageY, a, b, edgeId = idx)
      if (projected.distancePt <= snapTolerancePt && (best == null || projected.distancePt < best!!.distancePt)) {
        best = projected
      }
    }
    return best
  }

  private fun projectOntoSegment(
    px: Float,
    py: Float,
    a: Point2D,
    b: Point2D,
    edgeId: Int,
  ): MathEdgeSnapResult {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lenSq = dx * dx + dy * dy
    val t = if (lenSq <= 0.0001f) {
      0f
    } else {
      (((px - a.x) * dx + (py - a.y) * dy) / lenSq).coerceIn(0f, 1f)
    }
    val sx = a.x + dx * t
    val sy = a.y + dy * t
    val dist = hypot(px - sx, py - sy)
    val edgeAngle = normalizeAngle(Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat())
    return MathEdgeSnapResult(
      snappedX = sx,
      snappedY = sy,
      edgeId = edgeId,
      distancePt = dist,
      angleDeg = edgeAngle,
    )
  }

  private fun pointInTriangle(
    px: Float,
    py: Float,
    a: Point2D,
    b: Point2D,
    c: Point2D,
  ): Boolean {
    fun sign(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float): Float =
      (x1 - x3) * (y2 - y3) - (x2 - x3) * (y1 - y3)

    val d1 = sign(px, py, a.x, a.y, b.x, b.y)
    val d2 = sign(px, py, b.x, b.y, c.x, c.y)
    val d3 = sign(px, py, c.x, c.y, a.x, a.y)
    val hasNeg = (d1 < 0f) || (d2 < 0f) || (d3 < 0f)
    val hasPos = (d1 > 0f) || (d2 > 0f) || (d3 > 0f)
    return !(hasNeg && hasPos)
  }
}
