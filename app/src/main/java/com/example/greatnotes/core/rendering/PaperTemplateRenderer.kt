package com.example.greatnotes.core.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.greatnotes.core.model.PaperTemplateType

/**
 * Procedural vector paper renderer operating in page-point coordinates (1 pt = 1/72 in).
 * Automatically adapts rule/grid line contrast to light or dark paper colors,
 * completely independent of the Android application theme.
 */
object PaperTemplateRenderer {

  private fun isDarkPaper(paperColorArgb: Long): Boolean {
    val colorInt = paperColorArgb.toInt()
    val r = Color.red(colorInt)
    val g = Color.green(colorInt)
    val b = Color.blue(colorInt)
    val luminance = (0.299 * r + 0.587 * g + 0.114 * b)
    return luminance < 110.0
  }

  fun drawPaper(
    canvas: Canvas,
    widthPt: Float,
    heightPt: Float,
    templateId: String,
    paperColorArgb: Long,
  ) {
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = paperColorArgb.toInt()
    }
    canvas.drawRect(0f, 0f, widthPt, heightPt, bgPaint)

    val darkPaper = isDarkPaper(paperColorArgb)
    val lineColor = if (darkPaper) Color.argb(46, 214, 224, 245) else Color.argb(48, 72, 102, 148)
    val majorLineColor = if (darkPaper) Color.argb(88, 214, 224, 245) else Color.argb(92, 58, 86, 134)
    val marginColor = if (darkPaper) Color.argb(120, 240, 128, 128) else Color.argb(120, 214, 76, 86)

    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 0.75f
      color = lineColor
    }
    val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.15f
      color = majorLineColor
    }
    val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.1f
      color = marginColor
    }

    when (PaperTemplateType.fromId(templateId)) {
      PaperTemplateType.BLANK -> Unit
      PaperTemplateType.RULED -> drawRuled(canvas, widthPt, heightPt, 24f, 64f, true, linePaint, marginPaint)
      PaperTemplateType.WIDE_RULED -> drawRuled(canvas, widthPt, heightPt, 28f, 68f, true, linePaint, marginPaint)
      PaperTemplateType.COLLEGE_RULED -> drawRuled(canvas, widthPt, heightPt, 20.5f, 60f, true, linePaint, marginPaint)
      PaperTemplateType.NARROW_RULED -> drawRuled(canvas, widthPt, heightPt, 16.5f, 52f, false, linePaint, marginPaint)
      PaperTemplateType.GRID -> drawGrid(canvas, widthPt, heightPt, 18f, linePaint, majorPaint, 0)
      PaperTemplateType.SMALL_GRID -> drawGrid(canvas, widthPt, heightPt, 12f, linePaint, majorPaint, 0)
      PaperTemplateType.GRAPH_ENGINEERING -> drawGrid(canvas, widthPt, heightPt, 12f, linePaint, majorPaint, 5)
      PaperTemplateType.DOT_GRID -> drawDotGrid(canvas, widthPt, heightPt, 18f, majorLineColor)
      PaperTemplateType.CORNELL -> drawCornell(canvas, widthPt, heightPt, linePaint, majorPaint, marginPaint)
      PaperTemplateType.MUSIC -> drawMusicStaff(canvas, widthPt, heightPt, majorPaint)
      PaperTemplateType.PLANNER_WEEKLY -> drawWeeklyPlanner(canvas, widthPt, heightPt, linePaint, majorPaint)
      PaperTemplateType.CALENDAR_MONTHLY -> drawMonthlyCalendar(canvas, widthPt, heightPt, linePaint, majorPaint)
    }
  }

  private fun drawRuled(
    canvas: Canvas,
    w: Float,
    h: Float,
    spacing: Float,
    topMargin: Float,
    withMargin: Boolean,
    linePaint: Paint,
    marginPaint: Paint,
  ) {
    var y = topMargin
    while (y < h - 24f) {
      canvas.drawLine(0f, y, w, y, linePaint)
      y += spacing
    }
    if (withMargin) {
      val marginX = (w * 0.13f).coerceIn(48f, 92f)
      canvas.drawLine(marginX, 0f, marginX, h, marginPaint)
    }
  }

  private fun drawGrid(
    canvas: Canvas,
    w: Float,
    h: Float,
    step: Float,
    minorPaint: Paint,
    majorPaint: Paint,
    majorEvery: Int,
  ) {
    var ix = 0
    var x = step
    while (x < w) {
      ix++
      val p = if (majorEvery > 0 && ix % majorEvery == 0) majorPaint else minorPaint
      canvas.drawLine(x, 0f, x, h, p)
      x += step
    }
    var iy = 0
    var y = step
    while (y < h) {
      iy++
      val p = if (majorEvery > 0 && iy % majorEvery == 0) majorPaint else minorPaint
      canvas.drawLine(0f, y, w, y, p)
      y += step
    }
  }

  private fun drawDotGrid(canvas: Canvas, w: Float, h: Float, step: Float, dotColor: Int) {
    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = dotColor
    }
    var y = step
    while (y < h - step * 0.5f) {
      var x = step
      while (x < w - step * 0.5f) {
        canvas.drawCircle(x, y, 1.15f, dotPaint)
        x += step
      }
      y += step
    }
  }

  private fun drawCornell(
    canvas: Canvas,
    w: Float,
    h: Float,
    linePaint: Paint,
    majorPaint: Paint,
    marginPaint: Paint,
  ) {
    val headerY = h * 0.11f
    val footerY = h * 0.82f
    val cueX = w * 0.28f

    var y = headerY + 22f
    while (y < footerY) {
      canvas.drawLine(cueX, y, w - 24f, y, linePaint)
      y += 22f
    }
    var sy = footerY + 24f
    while (sy < h - 24f) {
      canvas.drawLine(24f, sy, w - 24f, sy, linePaint)
      sy += 22f
    }

    canvas.drawLine(24f, headerY, w - 24f, headerY, majorPaint)
    canvas.drawLine(24f, footerY, w - 24f, footerY, majorPaint)
    canvas.drawLine(cueX, headerY, cueX, footerY, marginPaint)
  }

  private fun drawMusicStaff(canvas: Canvas, w: Float, h: Float, staffPaint: Paint) {
    val padX = 36f
    val lineGap = 6.5f
    val staffHeight = lineGap * 4f
    val staffGap = 38f
    var y = 64f
    while (y + staffHeight < h - 36f) {
      for (i in 0 until 5) {
        val ly = y + i * lineGap
        canvas.drawLine(padX, ly, w - padX, ly, staffPaint)
      }
      y += staffHeight + staffGap
    }
  }

  private fun drawWeeklyPlanner(
    canvas: Canvas,
    w: Float,
    h: Float,
    linePaint: Paint,
    majorPaint: Paint,
  ) {
    val pad = 32f
    val topHeader = 76f
    val innerW = w - pad * 2f
    val innerH = h - topHeader - pad
    val cols = 2
    val rows = 4
    val cellW = innerW / cols
    val cellH = innerH / rows

    canvas.drawLine(pad, topHeader - 12f, w - pad, topHeader - 12f, majorPaint)
    for (r in 0 until rows) {
      for (c in 0 until cols) {
        val left = pad + c * cellW + 4f
        val top = topHeader + r * cellH + 4f
        val right = pad + (c + 1) * cellW - 4f
        val bottom = topHeader + (r + 1) * cellH - 4f
        canvas.drawRoundRect(left, top, right, bottom, 8f, 8f, majorPaint)
        var ly = top + 28f
        while (ly < bottom - 8f) {
          canvas.drawLine(left + 10f, ly, right - 10f, ly, linePaint)
          ly += 20f
        }
      }
    }
  }

  private fun drawMonthlyCalendar(
    canvas: Canvas,
    w: Float,
    h: Float,
    linePaint: Paint,
    majorPaint: Paint,
  ) {
    val pad = 30f
    val top = 84f
    val cols = 7
    val rows = 5
    val gridW = w - pad * 2f
    val gridH = h - top - pad
    val colW = gridW / cols
    val rowH = gridH / rows

    canvas.drawRect(pad, top, pad + gridW, top + gridH, majorPaint)
    for (c in 1 until cols) {
      val x = pad + c * colW
      canvas.drawLine(x, top, x, top + gridH, linePaint)
    }
    for (r in 1 until rows) {
      val y = top + r * rowH
      canvas.drawLine(pad, y, pad + gridW, y, linePaint)
    }
  }
}
