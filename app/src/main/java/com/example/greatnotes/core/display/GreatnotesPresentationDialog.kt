package com.example.greatnotes.core.display

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.Display
import android.view.View
import android.view.ViewGroup
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.greatnotes.core.handwriting.LaserTrailPoint
import com.example.greatnotes.core.handwriting.LaserTrailPruner
import com.example.greatnotes.core.handwriting.LassoMode
import com.example.greatnotes.core.handwriting.SelectionState
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.TapeStripObject
import com.example.greatnotes.core.model.ViewportState
import com.example.greatnotes.core.rendering.CanvasObjectRenderer
import com.example.greatnotes.core.rendering.PaperTemplateRenderer
import com.example.ui.theme.GreatnotesPaperColors
import java.io.File
import kotlin.math.floor

/**
 * Real-time transient editing state captured directly from [com.example.greatnotes.core.rendering.GreatnotesCanvasView]
 * while the user is actively writing, drawing shapes, dragging study tape, erasing, or manipulating Lasso selections.
 */
data class LiveCanvasEditingOverlay(
  val inProgressPayload: PageContentPayload? = null,
  val wetInkStroke: InkStroke? = null,
  val snappedShapePreview: ShapeObject? = null,
  val previewTapeStrip: TapeStripObject? = null,
  val isErasing: Boolean = false,
  val eraserX: Float = -1000f,
  val eraserY: Float = -1000f,
  val eraserRadiusPt: Float = 16f,
  val lassoMarqueePoints: List<Point2D> = emptyList(),
  val lassoMode: LassoMode = LassoMode.FREEFORM,
  val activeSelection: SelectionState = SelectionState(),
)

/**
 * Snapshot of the active document page pushed to Cast View.
 * Contains document content, live in-progress editing actions (wet ink, live erasing, lasso
 * selection/marquee, object transforms), and ephemeral laser marks — never Greatnotes toolbars.
 */
data class ExternalDisplayFrameSnapshot(
  val pageWidthPt: Float = PaperSize.A4.portraitWidthPt,
  val pageHeightPt: Float = PaperSize.A4.portraitHeightPt,
  val templateId: String = PaperTemplateType.RULED.id,
  val paperColorArgb: Long = GreatnotesPaperColors.WARM_IVORY,
  val isWhiteboard: Boolean = false,
  val payload: PageContentPayload = PageContentPayload(pageId = "", documentId = ""),
  val liveEditingOverlay: LiveCanvasEditingOverlay = LiveCanvasEditingOverlay(),
  val backgroundBitmap: Bitmap? = null,
  val mediaBaseDir: File? = null,
  val hostViewport: ViewportState = ViewportState(),
  val hostCanvasWidthPx: Float = 0f,
  val hostCanvasHeightPx: Float = 0f,
  val laserTrail: List<LaserTrailPoint> = emptyList(),
  val laserFadeDurationMs: Long = 1400L,
  val isFrozen: Boolean = false,
  val isSuspendedBlank: Boolean = false,
) {
  /**
   * Produces an immutable frozen snapshot of the last successfully rendered Greatnotes frame
   * for Cast View Lock Screen mode, stripping transient cursors/trails so the shared display
   * stays completely static while Greatnotes is in the background.
   */
  fun toFrozenLockScreenSnapshot(): ExternalDisplayFrameSnapshot = copy(
    payload = liveEditingOverlay.inProgressPayload ?: payload,
    liveEditingOverlay = LiveCanvasEditingOverlay(),
    laserTrail = emptyList(),
    isFrozen = true,
    isSuspendedBlank = false,
  )
}

/**
 * Native Android secondary-display Presentation window (android.app.Presentation) for Cast View.
 *
 * Activates automatically when a supported destination is connected in Default or Locked mode.
 * Renders clean page content + live in-progress editing actions (wet pen/pencil/highlighter strokes,
 * live erasing, lasso marquee & selection transforms) + temporary Laser Pointer marks.
 * Attempts preferred 1920x1080 Full HD (16:9) mode when supported by the receiver.
 */
class GreatnotesPresentationDialog(
  outerContext: Context,
  display: Display,
  private val preferredDisplayModeId: Int?,
) : Presentation(outerContext, display) {

  private val pageCanvasView = ExternalPageCanvasView(context)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    window?.let { win ->
      if (preferredDisplayModeId != null) {
        val attrs = win.attributes
        attrs.preferredDisplayModeId = preferredDisplayModeId
        win.attributes = attrs
      }
      WindowCompat.setDecorFitsSystemWindows(win, false)
      val insetsController = WindowInsetsControllerCompat(win, win.decorView)
      insetsController.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      insetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    setContentView(
      pageCanvasView,
      ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      ),
    )
  }

  fun updateContent(
    snapshot: ExternalDisplayFrameSnapshot,
    mode: ExternalDisplayMode,
  ) {
    pageCanvasView.updateFrame(snapshot, mode)
  }

  /**
   * Clears the presentation surface buffer immediately before hiding/dismissing when Lock Screen
   * is disabled so a stale notebook frame is never left visible.
   */
  fun clearSurface() {
    pageCanvasView.clearSurface()
  }
}

/**
 * Clean, toolbar-free Canvas View rendered on the Cast View destination in Default & Locked modes.
 */
private class ExternalPageCanvasView(context: Context) : View(context) {

  private var frame: ExternalDisplayFrameSnapshot = ExternalDisplayFrameSnapshot()
  private var displayMode: ExternalDisplayMode = ExternalDisplayMode.DEFAULT

  private val matteSurroundColor = Color.parseColor("#111318")
  private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(95, 0, 0, 0)
  }
  private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
  private val eraserCursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    color = Color.parseColor("#1F4DD8")
    strokeWidth = 1.6f
  }
  private val eraserCursorFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(34, 31, 77, 216)
  }
  private val laserGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }
  private val laserCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }
  private val laserDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
  }
  private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val frozenPillFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(216, 17, 24, 39)
  }
  private val frozenPillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 1.5f
    color = Color.argb(145, 255, 255, 255)
  }
  private val frozenDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.parseColor("#F59E0B")
  }
  private val frozenTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#F9FAFB")
    isFakeBoldText = true
    letterSpacing = 0.08f
  }

  fun updateFrame(
    snapshot: ExternalDisplayFrameSnapshot,
    mode: ExternalDisplayMode,
  ) {
    frame = snapshot
    displayMode = mode
    invalidate()
  }

  fun clearSurface() {
    frame = ExternalDisplayFrameSnapshot(isSuspendedBlank = true)
    invalidate()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    if (width <= 0 || height <= 0) return

    if (frame.isSuspendedBlank) {
      canvas.drawColor(matteSurroundColor)
      return
    }

    val transform = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = width.toFloat(),
      displayHeightPx = height.toFloat(),
      pageWidthPt = frame.pageWidthPt,
      pageHeightPt = frame.pageHeightPt,
      mode = displayMode,
      hostViewport = frame.hostViewport,
      hostCanvasWidthPx = frame.hostCanvasWidthPx,
      hostCanvasHeightPx = frame.hostCanvasHeightPx,
      isWhiteboard = frame.isWhiteboard,
    )

    val effectivePayload = frame.liveEditingOverlay.inProgressPayload ?: frame.payload

    if (frame.isWhiteboard) {
      canvas.drawColor(frame.paperColorArgb.toInt())
      canvas.save()
      canvas.translate(transform.offsetX, transform.offsetY)
      canvas.scale(transform.scale, transform.scale)

      val visibleBounds = CanvasRect(
        left = -transform.offsetX / transform.scale,
        top = -transform.offsetY / transform.scale,
        right = (width - transform.offsetX) / transform.scale,
        bottom = (height - transform.offsetY) / transform.scale,
      )
      drawInfiniteBackground(canvas, visibleBounds, transform.scale)
      CanvasObjectRenderer.drawPageObjects(
        canvas = canvas,
        payload = effectivePayload,
        mediaBaseDir = frame.mediaBaseDir,
        visibleWorldBounds = visibleBounds,
      )
      if (!frame.isFrozen) {
        drawLiveEditingOverlay(canvas, transform.scale)
        drawLaserOverlay(canvas, transform.scale)
      }
      canvas.restore()
      if (frame.isFrozen) {
        drawFrozenIndicatorOnRight(canvas)
      }
      return
    }

    canvas.drawColor(matteSurroundColor)

    canvas.save()
    canvas.translate(transform.offsetX, transform.offsetY)
    canvas.scale(transform.scale, transform.scale)

    canvas.drawRoundRect(
      4f,
      6f,
      frame.pageWidthPt + 4f,
      frame.pageHeightPt + 6f,
      4f,
      4f,
      shadowPaint,
    )

    canvas.save()
    canvas.clipRect(0f, 0f, frame.pageWidthPt, frame.pageHeightPt)

    val bgBmp = frame.backgroundBitmap
    if (bgBmp != null && !bgBmp.isRecycled) {
      canvas.drawColor(Color.WHITE)
      canvas.drawBitmap(
        bgBmp,
        Rect(0, 0, bgBmp.width, bgBmp.height),
        RectF(0f, 0f, frame.pageWidthPt, frame.pageHeightPt),
        bitmapPaint,
      )
    } else {
      PaperTemplateRenderer.drawPaper(
        canvas = canvas,
        widthPt = frame.pageWidthPt,
        heightPt = frame.pageHeightPt,
        templateId = frame.templateId,
        paperColorArgb = frame.paperColorArgb,
      )
    }

    CanvasObjectRenderer.drawPageObjects(
      canvas = canvas,
      payload = effectivePayload,
      mediaBaseDir = frame.mediaBaseDir,
      pageWidthPt = frame.pageWidthPt,
      pageHeightPt = frame.pageHeightPt,
    )

    // Active wet-ink stroke, snapped shape preview, or live study tape drag inside page bounds
    if (!frame.isFrozen) {
      val overlay = frame.liveEditingOverlay
      when {
        overlay.snappedShapePreview != null -> CanvasObjectRenderer.drawShape(canvas, overlay.snappedShapePreview)
        overlay.previewTapeStrip != null -> CanvasObjectRenderer.drawTapeStrip(canvas, overlay.previewTapeStrip)
        overlay.wetInkStroke != null -> CanvasObjectRenderer.drawInkStroke(canvas, overlay.wetInkStroke)
      }
    }

    canvas.restore()

    if (!frame.isFrozen) {
      // Live Lasso marquee, selection bounding box & handles, and live eraser cursor
      drawLiveInteractiveOverlays(canvas, transform.scale)

      // Ephemeral Laser Pointer trail visible in Cast View
      drawLaserOverlay(canvas, transform.scale)
    }

    canvas.restore()

    if (frame.isFrozen) {
      drawFrozenIndicatorOnRight(canvas)
    }
  }

  /**
   * Draws a small, unobtrusive `FROZEN` indicator pill on the right side of the shared screen
   * while Lock Screen is active and Greatnotes is in the background or outside the editor.
   */
  private fun drawFrozenIndicatorOnRight(canvas: Canvas) {
    val minDim = kotlin.math.min(width.toFloat(), height.toFloat()).coerceAtLeast(240f)
    val scale = (minDim / 1080f).coerceIn(0.65f, 1.8f)
    frozenTextPaint.textSize = 14f * scale
    frozenPillStrokePaint.strokeWidth = (1.25f * scale).coerceAtLeast(1f)

    val label = ExternalDisplayEngine.FROZEN_INDICATOR_LABEL
    val labelWidth = frozenTextPaint.measureText(label)
    val fontMetrics = frozenTextPaint.fontMetrics
    val textHeight = (fontMetrics.descent - fontMetrics.ascent).coerceAtLeast(12f * scale)

    val bounds = ExternalDisplayEngine.computeFrozenIndicatorBounds(
      displayWidthPx = width.toFloat(),
      displayHeightPx = height.toFloat(),
      labelWidthPx = labelWidth,
      textHeightPx = textHeight,
    )

    val cornerRadius = bounds.heightPx * 0.5f
    val rect = RectF(bounds.leftPx, bounds.topPx, bounds.rightPx, bounds.bottomPx)
    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, frozenPillFillPaint)
    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, frozenPillStrokePaint)

    val horizontalPadding = 16f * scale
    val dotRadius = 4f * scale
    val dotSpacing = 8f * scale
    val dotCx = bounds.leftPx + horizontalPadding + dotRadius
    val dotCy = bounds.centerY
    canvas.drawCircle(dotCx, dotCy, dotRadius, frozenDotPaint)

    val textX = dotCx + dotRadius + dotSpacing
    val textBaselineY = bounds.centerY - (fontMetrics.ascent + fontMetrics.descent) * 0.5f
    canvas.drawText(label, textX, textBaselineY, frozenTextPaint)
  }

  private fun drawLiveEditingOverlay(canvas: Canvas, vpScale: Float) {
    val overlay = frame.liveEditingOverlay
    when {
      overlay.snappedShapePreview != null -> CanvasObjectRenderer.drawShape(canvas, overlay.snappedShapePreview)
      overlay.previewTapeStrip != null -> CanvasObjectRenderer.drawTapeStrip(canvas, overlay.previewTapeStrip)
      overlay.wetInkStroke != null -> CanvasObjectRenderer.drawInkStroke(canvas, overlay.wetInkStroke)
    }
    drawLiveInteractiveOverlays(canvas, vpScale)
  }

  private fun drawLiveInteractiveOverlays(canvas: Canvas, vpScale: Float) {
    val overlay = frame.liveEditingOverlay
    if (overlay.lassoMarqueePoints.size >= 2) {
      CanvasObjectRenderer.drawLassoMarquee(
        canvas = canvas,
        points = overlay.lassoMarqueePoints,
        isRectangle = overlay.lassoMode == LassoMode.RECTANGLE,
        viewportScale = vpScale,
      )
    }
    if (!overlay.activeSelection.isEmpty) {
      CanvasObjectRenderer.drawSelectionOverlay(canvas, overlay.activeSelection, vpScale)
    }
    if (overlay.isErasing) {
      canvas.drawCircle(overlay.eraserX, overlay.eraserY, overlay.eraserRadiusPt, eraserCursorFillPaint)
      canvas.drawCircle(overlay.eraserX, overlay.eraserY, overlay.eraserRadiusPt, eraserCursorPaint)
    }
  }

  private fun drawInfiniteBackground(canvas: Canvas, bounds: CanvasRect, scale: Float) {
    val step = when {
      scale < 0.30f -> 96f
      scale < 0.60f -> 48f
      else -> 28f
    }
    val startX = floor(bounds.left / step) * step
    val startY = floor(bounds.top / step) * step
    val isDarkPaper = Color.red(frame.paperColorArgb.toInt()) < 90
    val lineColor = if (isDarkPaper) Color.argb(42, 226, 232, 240) else Color.argb(40, 72, 85, 112)
    gridPaint.reset()
    gridPaint.isAntiAlias = true
    gridPaint.color = lineColor
    gridPaint.strokeWidth = (1f / scale).coerceIn(0.6f, 3.2f)

    when (frame.templateId) {
      PaperTemplateType.GRID.id, PaperTemplateType.SMALL_GRID.id, PaperTemplateType.GRAPH_ENGINEERING.id -> {
        var x = startX
        while (x <= bounds.right) {
          canvas.drawLine(x, bounds.top, x, bounds.bottom, gridPaint)
          x += step
        }
        var y = startY
        while (y <= bounds.bottom) {
          canvas.drawLine(bounds.left, y, bounds.right, y, gridPaint)
          y += step
        }
      }
      PaperTemplateType.BLANK.id -> Unit
      else -> {
        gridPaint.style = Paint.Style.FILL
        val dotRadius = (1.6f / scale).coerceIn(1.0f, 3.8f)
        var y = startY
        while (y <= bounds.bottom) {
          var x = startX
          while (x <= bounds.right) {
            canvas.drawCircle(x, y, dotRadius, gridPaint)
            x += step
          }
          y += step
        }
      }
    }
  }

  private fun drawLaserOverlay(canvas: Canvas, vpScale: Float) {
    val trail = frame.laserTrail
    if (trail.isEmpty()) return

    val now = System.currentTimeMillis()
    val activeTrail = LaserTrailPruner.pruneExpired(trail, now, frame.laserFadeDurationMs)
    if (activeTrail.isEmpty()) return

    val baseScale = vpScale.coerceAtLeast(0.35f)
    val glowWidth = (15f / baseScale).coerceIn(5f, 26f)
    val coreWidth = (4.8f / baseScale).coerceIn(2f, 9.5f)

    for (i in 1 until activeTrail.size) {
      val prev = activeTrail[i - 1]
      val curr = activeTrail[i]
      if (curr.isStrokeBreak) continue
      val alphaNorm = LaserTrailPruner.alphaForPoint(curr, now, frame.laserFadeDurationMs)
      if (alphaNorm <= 0.01f) continue

      val baseColor = curr.colorArgb.toInt()
      val r = Color.red(baseColor)
      val g = Color.green(baseColor)
      val b = Color.blue(baseColor)

      laserGlowPaint.color = Color.argb((alphaNorm * 98f).toInt().coerceIn(0, 255), r, g, b)
      laserGlowPaint.strokeWidth = glowWidth * (0.45f + 0.55f * alphaNorm)
      canvas.drawLine(prev.pageX, prev.pageY, curr.pageX, curr.pageY, laserGlowPaint)

      laserCorePaint.color = Color.argb((alphaNorm * 248f).toInt().coerceIn(0, 255), r, g, b)
      laserCorePaint.strokeWidth = coreWidth * (0.5f + 0.5f * alphaNorm)
      canvas.drawLine(prev.pageX, prev.pageY, curr.pageX, curr.pageY, laserCorePaint)
    }

    val head = activeTrail.last()
    val headAlpha = LaserTrailPruner.alphaForPoint(head, now, frame.laserFadeDurationMs)
    if (headAlpha > 0.02f) {
      val baseColor = head.colorArgb.toInt()
      val r = Color.red(baseColor)
      val g = Color.green(baseColor)
      val b = Color.blue(baseColor)
      val haloRadius = (13f / baseScale).coerceIn(5f, 22f)
      val dotRadius = (4.8f / baseScale).coerceIn(2.2f, 8.5f)

      laserDotPaint.color = Color.argb((headAlpha * 115f).toInt().coerceIn(0, 255), r, g, b)
      canvas.drawCircle(head.pageX, head.pageY, haloRadius, laserDotPaint)

      laserDotPaint.color = Color.argb((headAlpha * 255f).toInt().coerceIn(0, 255), r, g, b)
      canvas.drawCircle(head.pageX, head.pageY, dotRadius, laserDotPaint)

      laserDotPaint.color = Color.argb((headAlpha * 240f).toInt().coerceIn(0, 255), 255, 255, 255)
      canvas.drawCircle(head.pageX, head.pageY, dotRadius * 0.45f, laserDotPaint)
    }

    postInvalidateOnAnimation()
  }
}
