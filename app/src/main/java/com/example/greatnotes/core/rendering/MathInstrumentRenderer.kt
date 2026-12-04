package com.example.greatnotes.core.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.example.greatnotes.core.handwriting.MathInstrumentEngine
import com.example.greatnotes.core.handwriting.MathInstrumentOverlayState
import com.example.greatnotes.core.handwriting.MathInstrumentState
import com.example.greatnotes.core.handwriting.MathInstrumentType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared native Android Canvas renderer for Greatnotes 2.0's Mathematical Instruments
 * (Ruler, Semi-Circle / Protractor, Compass, 45° Triangle Ruler, 30°/60° Set Square).
 *
 * Used identically on BOTH:
 * - [GreatnotesCanvasView] on the host tablet/phone (always visible when an instrument is active)
 * - [com.example.greatnotes.core.display.GreatnotesPresentationDialog] on Cast View ONLY when
 *   the Settings toggle `"Show/Hide Writing Tools"` is enabled.
 */
object MathInstrumentRenderer {

  private val bodyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(198, 241, 246, 255)
  }
  private val bodyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    color = Color.argb(220, 30, 64, 175)
  }
  private val edgeHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    color = Color.argb(245, 37, 99, 235)
  }
  private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    color = Color.argb(215, 30, 41, 59)
  }
  private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(235, 15, 23, 42)
    textAlign = Paint.Align.CENTER
    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
  }
  private val subLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(200, 51, 65, 85)
    textAlign = Paint.Align.CENTER
    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
  }
  private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(242, 37, 99, 235)
  }
  private val handleAccentFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(242, 217, 119, 6)
  }
  private val handleDrawFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(242, 22, 163, 74)
  }
  private val handleRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    color = Color.WHITE
  }
  private val dashedGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    color = Color.argb(145, 37, 99, 235)
  }
  private val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    color = Color.argb(235, 217, 119, 6)
  }
  private val compassArmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    color = Color.argb(235, 30, 41, 59)
  }
  private val compassPreviewArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    color = Color.argb(225, 22, 163, 74)
  }
  private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(228, 15, 23, 42)
  }
  private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE
    textAlign = Paint.Align.CENTER
    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
  }

  fun drawOverlay(
    canvas: Canvas,
    overlay: MathInstrumentOverlayState,
    viewportScale: Float,
    showInteractiveHandles: Boolean = true,
  ) {
    val instrument = overlay.activeInstrument ?: return
    val invScale = 1f / viewportScale.coerceAtLeast(0.35f)

    when (instrument.type) {
      MathInstrumentType.RULER -> drawRuler(
        canvas = canvas,
        instrument = instrument,
        highlightedEdgeId = overlay.activeEdgeHighlightId,
        invScale = invScale,
        showHandles = showInteractiveHandles,
      )
      MathInstrumentType.PROTRACTOR -> drawProtractor(
        canvas = canvas,
        instrument = instrument,
        highlightedEdgeId = overlay.activeEdgeHighlightId,
        invScale = invScale,
        showHandles = showInteractiveHandles,
      )
      MathInstrumentType.COMPASS -> drawCompass(
        canvas = canvas,
        instrument = instrument,
        invScale = invScale,
        showHandles = showInteractiveHandles,
      )
      MathInstrumentType.TRIANGLE_45, MathInstrumentType.TRIANGLE_30_60 -> drawTriangleRuler(
        canvas = canvas,
        instrument = instrument,
        highlightedEdgeId = overlay.activeEdgeHighlightId,
        invScale = invScale,
        showHandles = showInteractiveHandles,
      )
    }

    overlay.liveMeasurementLabel?.let { label ->
      drawReadoutBadge(
        canvas = canvas,
        cx = instrument.centerXPt,
        cy = instrument.centerYPt - (if (instrument.type == MathInstrumentType.PROTRACTOR) instrument.radiusPt + 20f else 48f),
        text = label,
        invScale = invScale,
      )
    }
  }

  private fun drawRuler(
    canvas: Canvas,
    instrument: MathInstrumentState,
    highlightedEdgeId: Int?,
    invScale: Float,
    showHandles: Boolean,
  ) {
    val halfL = instrument.lengthPt * 0.5f
    val halfW = instrument.widthPt * 0.5f
    val rect = RectF(-halfL, -halfW, halfL, halfW)

    canvas.save()
    canvas.translate(instrument.centerXPt, instrument.centerYPt)
    canvas.rotate(instrument.rotationDeg)

    bodyStrokePaint.strokeWidth = (1.35f * invScale).coerceIn(0.8f, 2.5f)
    canvas.drawRoundRect(rect, 5f, 5f, bodyFillPaint)
    canvas.drawRoundRect(rect, 5f, 5f, bodyStrokePaint)

    // Highlight active drawing edge when snapping
    edgeHighlightPaint.strokeWidth = (2.8f * invScale).coerceIn(1.6f, 4.5f)
    if (highlightedEdgeId == 0) {
      canvas.drawLine(-halfL, -halfW, halfL, -halfW, edgeHighlightPaint)
    } else if (highlightedEdgeId == 1) {
      canvas.drawLine(-halfL, halfW, halfL, halfW, edgeHighlightPaint)
    }

    // Metric markings (cm + mm) along both top and bottom edges
    val totalMm = ((instrument.lengthPt / MathInstrumentEngine.POINTS_PER_CM) * 10f).toInt()
    val mmStepPt = MathInstrumentEngine.POINTS_PER_CM / 10f
    tickPaint.strokeWidth = (0.9f * invScale).coerceIn(0.55f, 1.8f)
    labelPaint.textSize = (8.5f * invScale).coerceIn(6.5f, 12.5f)

    for (mm in 0..totalMm) {
      val x = -halfL + mm * mmStepPt
      if (x > halfL) break
      val isCm = mm % 10 == 0
      val isHalfCm = mm % 5 == 0
      val tickLen = when {
        isCm -> 13f
        isHalfCm -> 9f
        else -> 5f
      }
      canvas.drawLine(x, -halfW, x, -halfW + tickLen, tickPaint)
      canvas.drawLine(x, halfW, x, halfW - tickLen, tickPaint)
      if (isCm && x < halfL - 10f) {
        val cm = mm / 10
        canvas.drawText(cm.toString(), x + (if (cm == 0) 4f else 0f), -halfW + tickLen + 9f, labelPaint)
      }
    }

    // Center angle indicator pill
    val angleText = "${instrument.rotationDeg.roundToInt()}°"
    drawReadoutBadge(canvas, 0f, 4f, angleText, invScale, compact = true)

    // Rotation grip handle on right end
    if (showHandles) {
      drawHandleDot(
        canvas = canvas,
        cx = halfL - 18f,
        cy = 0f,
        radius = (9.5f * invScale).coerceIn(7f, 16f),
        fillPaint = handleFillPaint,
        invScale = invScale,
        glyph = "↻",
      )
    }

    canvas.restore()
  }

  private fun drawProtractor(
    canvas: Canvas,
    instrument: MathInstrumentState,
    highlightedEdgeId: Int?,
    invScale: Float,
    showHandles: Boolean,
  ) {
    val r = instrument.radiusPt
    val innerR = r * 0.56f
    val outerOval = RectF(-r, -r, r, r)
    val innerOval = RectF(-innerR, -innerR, innerR, innerR)

    canvas.save()
    canvas.translate(instrument.centerXPt, instrument.centerYPt)
    canvas.rotate(instrument.rotationDeg)

    // Translucent acrylic semi-circle ring + baseline bar
    val outerPath = Path().apply {
      addArc(outerOval, 180f, 180f)
      lineTo(r, 0f)
      lineTo(-r, 0f)
      close()
    }
    val cutoutPath = Path().apply {
      addArc(innerOval, 180f, 180f)
      lineTo(innerR, -14f)
      lineTo(-innerR, -14f)
      close()
    }
    outerPath.op(cutoutPath, Path.Op.DIFFERENCE)

    bodyStrokePaint.strokeWidth = (1.35f * invScale).coerceIn(0.8f, 2.5f)
    canvas.drawPath(outerPath, bodyFillPaint)
    canvas.drawPath(outerPath, bodyStrokePaint)

    // Origin crosshair
    tickPaint.strokeWidth = (1.1f * invScale).coerceIn(0.7f, 2f)
    canvas.drawLine(-10f, 0f, 10f, 0f, tickPaint)
    canvas.drawLine(0f, -10f, 0f, 4f, tickPaint)

    // Degree markings every 1° / 5° / 10°
    labelPaint.textSize = (7.5f * invScale).coerceIn(5.8f, 11f)
    for (deg in 0..180) {
      if (deg % 2 != 0 && deg % 5 != 0) continue
      val rad = Math.toRadians(deg.toDouble())
      val cosA = cos(rad).toFloat()
      val sinA = sin(rad).toFloat()
      val isMajor = deg % 10 == 0
      val isMid = deg % 5 == 0
      val tickLen = when {
        isMajor -> 12f
        isMid -> 8f
        else -> 4.5f
      }
      tickPaint.strokeWidth = (if (isMajor) 1.15f else 0.7f) * invScale.coerceIn(0.6f, 1.8f)
      canvas.drawLine(cosA * r, -sinA * r, cosA * (r - tickLen), -sinA * (r - tickLen), tickPaint)

      if (deg % 30 == 0) {
        val labelR = r - 22f
        canvas.drawText("$deg°", cosA * labelR, -sinA * labelR + 3f, labelPaint)
      }
    }

    // Active edge highlight
    edgeHighlightPaint.strokeWidth = (2.8f * invScale).coerceIn(1.6f, 4.5f)
    when (highlightedEdgeId) {
      0 -> canvas.drawArc(outerOval, 180f, 180f, false, edgeHighlightPaint)
      1 -> canvas.drawLine(-r, 0f, r, 0f, edgeHighlightPaint)
    }

    // Interactive Angle Measurement Ray
    val armDeg = instrument.armAngleDeg.coerceIn(0f, 180f)
    val armRad = Math.toRadians(armDeg.toDouble())
    val armTipX = (cos(armRad) * r).toFloat()
    val armTipY = (-sin(armRad) * r).toFloat()
    rayPaint.strokeWidth = (if (highlightedEdgeId == 2) 3.0f else 2.0f) * invScale.coerceIn(0.7f, 2.2f)
    canvas.drawLine(0f, 0f, armTipX, armTipY, rayPaint)

    // Inner angle arc preview
    val arcR = r * 0.28f
    val arcOval = RectF(-arcR, -arcR, arcR, arcR)
    canvas.drawArc(arcOval, 0f, -armDeg, false, rayPaint)

    drawReadoutBadge(
      canvas = canvas,
      cx = 0f,
      cy = -innerR * 0.56f,
      text = "${String.format("%.1f", armDeg)}°",
      invScale = invScale,
      compact = true,
    )

    if (showHandles) {
      // Angle ray handle
      drawHandleDot(
        canvas = canvas,
        cx = armTipX,
        cy = armTipY,
        radius = (9.5f * invScale).coerceIn(7f, 16f),
        fillPaint = handleAccentFillPaint,
        invScale = invScale,
        glyph = "∠",
      )
      // Rotate handle
      drawHandleDot(
        canvas = canvas,
        cx = r * 0.72f,
        cy = -18f,
        radius = (9f * invScale).coerceIn(6.5f, 15f),
        fillPaint = handleFillPaint,
        invScale = invScale,
        glyph = "↻",
      )
    }

    canvas.restore()
  }

  private fun drawCompass(
    canvas: Canvas,
    instrument: MathInstrumentState,
    invScale: Float,
    showHandles: Boolean,
  ) {
    val cx = instrument.centerXPt
    val cy = instrument.centerYPt
    val r = instrument.radiusPt

    // Orbit guide circle
    dashedGuidePaint.strokeWidth = (1.35f * invScale).coerceIn(0.8f, 2.4f)
    dashedGuidePaint.pathEffect = DashPathEffect(floatArrayOf(7f * invScale, 5f * invScale), 0f)
    canvas.drawCircle(cx, cy, r, dashedGuidePaint)
    dashedGuidePaint.pathEffect = null

    // Active live arc sweep preview while sweeping
    val sweepStart = instrument.activeCompassArcStartDeg
    if (sweepStart != null && abs(instrument.activeCompassArcSweepDeg) > 0.5f) {
      compassPreviewArcPaint.strokeWidth = (3.0f * invScale).coerceIn(1.8f, 5f)
      val arcOval = RectF(cx - r, cy - r, cx + r, cy + r)
      canvas.drawArc(arcOval, sweepStart, instrument.activeCompassArcSweepDeg, false, compassPreviewArcPaint)
    }

    val sweepTip = MathInstrumentEngine.compassSweepHandlePosition(instrument)
    val radiusHandle = MathInstrumentEngine.compassRadiusHandlePosition(instrument)

    // Hinged metallic compass apex (drawn above midpoint between center needle & pencil tip)
    val midX = (cx + sweepTip.x) * 0.5f
    val midY = (cy + sweepTip.y) * 0.5f
    val perpLen = (r * 0.65f).coerceIn(48f, 115f)
    val apexX = midX
    val apexY = midY - perpLen

    compassArmPaint.strokeWidth = (3.2f * invScale).coerceIn(2f, 5.2f)
    canvas.drawLine(apexX, apexY, cx, cy, compassArmPaint)
    canvas.drawLine(apexX, apexY, sweepTip.x, sweepTip.y, compassArmPaint)

    // Radius line connecting center needle to pencil tip
    tickPaint.strokeWidth = (1.1f * invScale).coerceIn(0.7f, 2f)
    canvas.drawLine(cx, cy, sweepTip.x, sweepTip.y, tickPaint)

    // Hinge crown circle
    handleRingPaint.strokeWidth = (1.8f * invScale).coerceIn(1f, 3f)
    canvas.drawCircle(apexX, apexY, (6.5f * invScale).coerceIn(4.5f, 11f), handleFillPaint)
    canvas.drawCircle(apexX, apexY, (6.5f * invScale).coerceIn(4.5f, 11f), handleRingPaint)

    // Live radius / sweep readout
    val readout = if (sweepStart != null && abs(instrument.activeCompassArcSweepDeg) > 1f) {
      "r=${String.format("%.1f", instrument.radiusCm)}cm • ${abs(instrument.activeCompassArcSweepDeg).roundToInt()}°"
    } else {
      "r=${String.format("%.1f", instrument.radiusCm)}cm"
    }
    drawReadoutBadge(canvas, midX, midY - 14f * invScale.coerceIn(0.7f, 1.5f), readout, invScale, compact = true)

    // Center pivot crosshair
    val crossR = (10f * invScale).coerceIn(6f, 16f)
    canvas.drawLine(cx - crossR, cy, cx + crossR, cy, bodyStrokePaint)
    canvas.drawLine(cx, cy - crossR, cx, cy + crossR, bodyStrokePaint)

    if (showHandles) {
      // Center needle handle (drag to move pivot)
      drawHandleDot(
        canvas = canvas,
        cx = cx,
        cy = cy,
        radius = (9.5f * invScale).coerceIn(7f, 16f),
        fillPaint = handleFillPaint,
        invScale = invScale,
        glyph = "+",
      )
      // Radius adjuster handle (drag to resize radius)
      drawHandleDot(
        canvas = canvas,
        cx = radiusHandle.x,
        cy = radiusHandle.y,
        radius = (9f * invScale).coerceIn(6.5f, 15f),
        fillPaint = handleAccentFillPaint,
        invScale = invScale,
        glyph = "↔",
      )
      // Sweep pencil tip handle (drag around circle to draw arc/circle!)
      drawHandleDot(
        canvas = canvas,
        cx = sweepTip.x,
        cy = sweepTip.y,
        radius = (11f * invScale).coerceIn(8f, 18f),
        fillPaint = handleDrawFillPaint,
        invScale = invScale,
        glyph = "✎",
      )
    }
  }

  private fun drawTriangleRuler(
    canvas: Canvas,
    instrument: MathInstrumentState,
    highlightedEdgeId: Int?,
    invScale: Float,
    showHandles: Boolean,
  ) {
    val flipSign = if (instrument.isFlipped) -1f else 1f
    val legA = instrument.lengthPt
    val legB = if (instrument.type == MathInstrumentType.TRIANGLE_30_60) {
      instrument.lengthPt / sqrt(3f)
    } else {
      instrument.lengthPt
    }

    canvas.save()
    canvas.translate(instrument.centerXPt, instrument.centerYPt)
    canvas.rotate(instrument.rotationDeg)

    val outerPath = Path().apply {
      moveTo(0f, 0f)
      lineTo(flipSign * legA, 0f)
      lineTo(0f, -legB)
      close()
    }
    // Inner drafting cutout triangle
    val insetA = legA * 0.24f
    val insetB = legB * 0.24f
    val innerPath = Path().apply {
      moveTo(flipSign * insetA * 0.7f, -insetB * 0.7f)
      lineTo(flipSign * (legA - insetA * 1.45f), -insetB * 0.7f)
      lineTo(flipSign * insetA * 0.7f, -(legB - insetB * 1.45f))
      close()
    }
    outerPath.op(innerPath, Path.Op.DIFFERENCE)

    bodyStrokePaint.strokeWidth = (1.35f * invScale).coerceIn(0.8f, 2.5f)
    canvas.drawPath(outerPath, bodyFillPaint)
    canvas.drawPath(outerPath, bodyStrokePaint)

    // Highlight active snapped edge
    edgeHighlightPaint.strokeWidth = (2.8f * invScale).coerceIn(1.6f, 4.5f)
    when (highlightedEdgeId) {
      0 -> canvas.drawLine(0f, 0f, flipSign * legA, 0f, edgeHighlightPaint)
      1 -> canvas.drawLine(0f, 0f, 0f, -legB, edgeHighlightPaint)
      2 -> canvas.drawLine(flipSign * legA, 0f, 0f, -legB, edgeHighlightPaint)
    }

    // Metric markings along horizontal leg and vertical leg
    val mmStep = MathInstrumentEngine.POINTS_PER_CM / 10f
    tickPaint.strokeWidth = (0.85f * invScale).coerceIn(0.55f, 1.6f)
    val horizMm = ((legA / MathInstrumentEngine.POINTS_PER_CM) * 10f).toInt()
    for (mm in 0..horizMm) {
      val x = flipSign * mm * mmStep
      if (abs(x) > legA) break
      val len = if (mm % 10 == 0) 10f else if (mm % 5 == 0) 7f else 4f
      canvas.drawLine(x, 0f, x, -len, tickPaint)
    }
    val vertMm = ((legB / MathInstrumentEngine.POINTS_PER_CM) * 10f).toInt()
    for (mm in 0..vertMm) {
      val y = -mm * mmStep
      if (abs(y) > legB) break
      val len = if (mm % 10 == 0) 10f else if (mm % 5 == 0) 7f else 4f
      canvas.drawLine(0f, y, flipSign * len, y, tickPaint)
    }

    // Corner angle labels
    labelPaint.textSize = (8.5f * invScale).coerceIn(6.5f, 12f)
    val angleA = if (instrument.type == MathInstrumentType.TRIANGLE_30_60) "30°" else "45°"
    val angleB = if (instrument.type == MathInstrumentType.TRIANGLE_30_60) "60°" else "45°"
    canvas.drawText("90°", flipSign * 16f, -10f, labelPaint)
    canvas.drawText(angleA, flipSign * (legA - 28f), -10f, labelPaint)
    canvas.drawText(angleB, flipSign * 16f, -(legB - 24f), labelPaint)

    if (showHandles) {
      drawHandleDot(
        canvas = canvas,
        cx = flipSign * legA * 0.24f,
        cy = -legB * 0.24f,
        radius = (9f * invScale).coerceIn(6.5f, 15f),
        fillPaint = handleFillPaint,
        invScale = invScale,
        glyph = "↻",
      )
    }

    canvas.restore()
  }

  private fun drawHandleDot(
    canvas: Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    fillPaint: Paint,
    invScale: Float,
    glyph: String,
  ) {
    handleRingPaint.strokeWidth = (1.8f * invScale).coerceIn(1f, 3f)
    canvas.drawCircle(cx, cy, radius, fillPaint)
    canvas.drawCircle(cx, cy, radius, handleRingPaint)
    badgeTextPaint.textSize = (radius * 1.15f).coerceIn(7f, 18f)
    val fm = badgeTextPaint.fontMetrics
    val baseline = cy - (fm.ascent + fm.descent) * 0.5f
    canvas.drawText(glyph, cx, baseline, badgeTextPaint)
  }

  private fun drawReadoutBadge(
    canvas: Canvas,
    cx: Float,
    cy: Float,
    text: String,
    invScale: Float,
    compact: Boolean = false,
  ) {
    badgeTextPaint.textSize = ((if (compact) 9.5f else 11.5f) * invScale).coerceIn(7.5f, 16f)
    val textW = badgeTextPaint.measureText(text)
    val fm = badgeTextPaint.fontMetrics
    val textH = (fm.descent - fm.ascent).coerceAtLeast(badgeTextPaint.textSize)
    val padX = (if (compact) 7f else 10f) * invScale.coerceIn(0.75f, 1.5f)
    val padY = (if (compact) 3.5f else 5f) * invScale.coerceIn(0.75f, 1.5f)
    val rect = RectF(
      cx - textW * 0.5f - padX,
      cy - textH * 0.5f - padY,
      cx + textW * 0.5f + padX,
      cy + textH * 0.5f + padY,
    )
    canvas.drawRoundRect(rect, rect.height() * 0.5f, rect.height() * 0.5f, badgeBgPaint)
    val baseline = rect.centerY() - (fm.ascent + fm.descent) * 0.5f
    canvas.drawText(text, rect.centerX(), baseline, badgeTextPaint)
  }
}
