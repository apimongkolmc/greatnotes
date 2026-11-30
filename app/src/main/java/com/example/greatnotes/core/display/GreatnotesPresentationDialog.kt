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
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.model.ViewportState
import com.example.greatnotes.core.rendering.CanvasObjectRenderer
import com.example.greatnotes.core.rendering.PaperTemplateRenderer
import com.example.ui.theme.GreatnotesPaperColors
import java.io.File
import kotlin.math.floor

/**
 * Snapshot of the active document page pushed to an external presentation display.
 * Contains only document content and ephemeral laser marks — never toolbars or editing controls.
 */
data class ExternalDisplayFrameSnapshot(
  val pageWidthPt: Float = PaperSize.A4.portraitWidthPt,
  val pageHeightPt: Float = PaperSize.A4.portraitHeightPt,
  val templateId: String = PaperTemplateType.RULED.id,
  val paperColorArgb: Long = GreatnotesPaperColors.WARM_IVORY,
  val isWhiteboard: Boolean = false,
  val payload: PageContentPayload = PageContentPayload(pageId = "", documentId = ""),
  val backgroundBitmap: Bitmap? = null,
  val mediaBaseDir: File? = null,
  val hostViewport: ViewportState = ViewportState(),
  val hostCanvasWidthPx: Float = 0f,
  val hostCanvasHeightPx: Float = 0f,
  val laserTrail: List<LaserTrailPoint> = emptyList(),
  val laserFadeDurationMs: Long = 1400L,
)

/**
 * Native Android secondary-display Presentation window (android.app.Presentation).
 *
 * Renders ONLY clean page content (paper template / PDF + vector ink/shapes/objects + live
 * temporary laser pointer marks) onto connected Miracast, wired USB-C HDMI/DisplayPort, or
 * Android presentation displays. Attempts preferred 1920x1080 Full HD mode when supported by the
 * receiver and hides system UI where Android permits.
 */
class GreatnotesPresentationDialog(
  outerContext: Context,
  display: Display,
  private val preferredDisplayModeId: Int?,
) : Presentation(outerContext, display) {

  private val pageCanvasView = ExternalPageCanvasView(context)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // Request preferred 1920x1080 Full HD display mode when supported by the connected receiver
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
    externalZoomScale: Float,
  ) {
    pageCanvasView.updateFrame(snapshot, mode, externalZoomScale)
  }
}

/**
 * Clean, chrome-free Canvas View rendered on the external presentation display.
 * No Greatnotes toolbars, editing handles, or navigation controls are drawn here.
 */
private class ExternalPageCanvasView(context: Context) : View(context) {

  private var frame: ExternalDisplayFrameSnapshot = ExternalDisplayFrameSnapshot()
  private var displayMode: ExternalDisplayMode = ExternalDisplayMode.PRESENTATION
  private var externalZoomScale: Float = 1.0f

  private val matteSurroundColor = Color.parseColor("#111318")
  private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(95, 0, 0, 0)
  }
  private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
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

  fun updateFrame(
    snapshot: ExternalDisplayFrameSnapshot,
    mode: ExternalDisplayMode,
    zoomScale: Float,
  ) {
    frame = snapshot
    displayMode = mode
    externalZoomScale = zoomScale
    invalidate()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    if (width <= 0 || height <= 0) return

    val transform = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = width.toFloat(),
      displayHeightPx = height.toFloat(),
      pageWidthPt = frame.pageWidthPt,
      pageHeightPt = frame.pageHeightPt,
      mode = displayMode,
      hostViewport = frame.hostViewport,
      hostCanvasWidthPx = frame.hostCanvasWidthPx,
      hostCanvasHeightPx = frame.hostCanvasHeightPx,
      externalZoomScale = externalZoomScale,
      isWhiteboard = frame.isWhiteboard,
    )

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
        payload = frame.payload,
        mediaBaseDir = frame.mediaBaseDir,
        visibleWorldBounds = visibleBounds,
      )
      drawLaserOverlay(canvas, transform.scale)
      canvas.restore()
      return
    }

    // Matte dark presentation surround preserves focus and avoids distorting page aspect ratio
    canvas.drawColor(matteSurroundColor)

    canvas.save()
    canvas.translate(transform.offsetX, transform.offsetY)
    canvas.scale(transform.scale, transform.scale)

    // Subtle elevation shadow under the document sheet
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

    // Layer 0: Underlying PDF / Custom Template Bitmap OR Procedural Vector Paper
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

    // Layer 1: Vector-sharp document objects (handwriting, shapes, images, text, hyperlinks, study tape)
    CanvasObjectRenderer.drawPageObjects(
      canvas = canvas,
      payload = frame.payload,
      mediaBaseDir = frame.mediaBaseDir,
    )

    canvas.restore()

    // Layer 2: Ephemeral Laser Pointer trail visible on external display (never saved)
    drawLaserOverlay(canvas, transform.scale)

    canvas.restore()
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
    val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = lineColor
      strokeWidth = (1f / scale).coerceIn(0.6f, 3.2f)
    }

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

    // Continue smooth fade-out animation until all laser points expire
    postInvalidateOnAnimation()
  }
}
