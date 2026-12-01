package com.example.greatnotes.core.rendering

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import com.example.greatnotes.core.handwriting.SelectionState
import com.example.greatnotes.core.handwriting.StrokeGeometry
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.HyperlinkObject
import com.example.greatnotes.core.model.ImageObject
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.model.TapeStripObject
import com.example.greatnotes.core.model.TextAlignMode
import com.example.greatnotes.core.model.TextBoxObject
import com.example.greatnotes.core.model.TypedBlock
import com.example.greatnotes.core.model.TypedBlockType
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Shared native Android Canvas renderer for strokes (Pen, Pencil, Highlighter),
 * geometric shapes, images (with crop & opacity), rich text boxes, hyperlinks,
 * and interactive Lasso/Selection overlays. Used by [GreatnotesCanvasView],
 * live Page Thumbnails, and [com.example.greatnotes.core.pdf.PdfEngine] exports.
 */
object CanvasObjectRenderer {

  private val maxImageCacheKb: Int = run {
    val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    min(maxMemoryKb / 10, 32 * 1024).coerceAtLeast(4 * 1024)
  }

  private val imageBitmapCache = object : LruCache<String, Bitmap>(maxImageCacheKb) {
    override fun sizeOf(key: String, value: Bitmap): Int =
      (value.allocationByteCount / 1024).coerceAtLeast(1)
  }

  fun clearImageCache() {
    imageBitmapCache.evictAll()
  }

  private sealed class DrawableItem(val zIndex: Int, val passPriority: Int) {
    class StrokeItem(val stroke: InkStroke) :
      DrawableItem(stroke.zIndex, if (stroke.tool == StrokeToolType.HIGHLIGHTER) 0 else 1)

    class ShapeItem(val shape: ShapeObject) :
      DrawableItem(shape.zIndex, if (shape.tool == StrokeToolType.HIGHLIGHTER) 0 else 1)
    class ImageItem(val image: ImageObject) : DrawableItem(image.zIndex, 1)
    class TextItem(val textBox: TextBoxObject) : DrawableItem(textBox.zIndex, 1)
    class LinkItem(val link: HyperlinkObject) : DrawableItem(link.zIndex, 2)
    class TapeItem(val tape: TapeStripObject) : DrawableItem(tape.zIndex, 3)
  }

  fun drawPageObjects(
    canvas: Canvas,
    payload: PageContentPayload,
    mediaBaseDir: File? = null,
    pageWidthPt: Float = 595f,
    pageHeightPt: Float = 842f,
    visibleWorldBounds: CanvasRect? = null,
  ) {
    if (payload.typedBlocks.isNotEmpty()) {
      drawTypedBlocks(canvas, payload.typedBlocks, pageWidthPt, pageHeightPt)
    }

    val totalCount = payload.strokes.size +
      payload.shapes.size +
      payload.images.size +
      payload.textBoxes.size +
      payload.hyperlinks.size +
      payload.tapes.size
    val items = ArrayList<DrawableItem>(totalCount)
    payload.strokes.forEach { stroke ->
      if (SpatialCuller.strokeVisible(stroke, visibleWorldBounds)) {
        items.add(DrawableItem.StrokeItem(stroke))
      }
    }
    payload.shapes.forEach { shape ->
      if (SpatialCuller.shapeVisible(shape, visibleWorldBounds)) {
        items.add(DrawableItem.ShapeItem(shape))
      }
    }
    payload.images.forEach { image ->
      if (SpatialCuller.imageVisible(image, visibleWorldBounds)) {
        items.add(DrawableItem.ImageItem(image))
      }
    }
    payload.textBoxes.forEach { box ->
      if (SpatialCuller.textBoxVisible(box, visibleWorldBounds)) {
        items.add(DrawableItem.TextItem(box))
      }
    }
    payload.hyperlinks.forEach { link ->
      if (SpatialCuller.hyperlinkVisible(link, visibleWorldBounds)) {
        items.add(DrawableItem.LinkItem(link))
      }
    }
    payload.tapes.forEach { tape ->
      if (SpatialCuller.tapeVisible(tape, visibleWorldBounds)) {
        items.add(DrawableItem.TapeItem(tape))
      }
    }

    items.sortWith(compareBy<DrawableItem> { it.passPriority }.thenBy { it.zIndex })

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    for (item in items) {
      when (item) {
        is DrawableItem.StrokeItem -> drawInkStroke(canvas, item.stroke, paint)
        is DrawableItem.ShapeItem -> drawShape(canvas, item.shape, paint)
        is DrawableItem.ImageItem -> drawImageObject(canvas, item.image, mediaBaseDir, paint)
        is DrawableItem.TextItem -> drawTextBox(canvas, item.textBox, paint)
        is DrawableItem.LinkItem -> drawHyperlink(canvas, item.link, paint)
        is DrawableItem.TapeItem -> drawTapeStrip(canvas, item.tape, paint)
      }
    }
  }

  fun drawTapeStrip(
    canvas: Canvas,
    tape: TapeStripObject,
    paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG),
  ) {
    val rect = RectF(tape.x, tape.y, tape.x + tape.width, tape.y + tape.height)
    val baseColor = tape.colorArgb.toInt()
    val r = Color.red(baseColor)
    val g = Color.green(baseColor)
    val b = Color.blue(baseColor)
    val corner = 6f

    if (tape.isRevealed) {
      // Peeled/revealed state: faint tinted outline so underlying answer is fully legible
      paint.reset()
      paint.isAntiAlias = true
      paint.style = Paint.Style.FILL
      paint.color = Color.argb(26, r, g, b)
      canvas.drawRoundRect(rect, corner, corner, paint)

      paint.style = Paint.Style.STROKE
      paint.color = Color.argb(148, r, g, b)
      paint.strokeWidth = 1.4f
      paint.pathEffect = DashPathEffect(floatArrayOf(6f, 5f), 0f)
      canvas.drawRoundRect(rect, corner, corner, paint)
      paint.pathEffect = null
    } else {
      // Opaque masking tape strip with subtle tactile hatching & corner peel accent
      paint.reset()
      paint.isAntiAlias = true
      paint.style = Paint.Style.FILL
      paint.color = Color.argb(246, r, g, b)
      canvas.drawRoundRect(rect, corner, corner, paint)

      // Subtle diagonal stripe pattern inside clip
      canvas.save()
      val clipPath = Path().apply { addRoundRect(rect, corner, corner, Path.Direction.CW) }
      canvas.clipPath(clipPath)
      paint.style = Paint.Style.STROKE
      paint.color = Color.argb(42, 255, 255, 255)
      paint.strokeWidth = 2.2f
      val step = 12f
      var sx = rect.left - rect.height()
      while (sx < rect.right + rect.height()) {
        canvas.drawLine(sx, rect.bottom, sx + rect.height(), rect.top, paint)
        sx += step
      }
      canvas.restore()

      // Small peel-tab triangle at top-right
      val tab = min(10f, min(rect.width(), rect.height()) * 0.36f)
      val tabPath = Path().apply {
        moveTo(rect.right - tab, rect.top)
        lineTo(rect.right, rect.top)
        lineTo(rect.right, rect.top + tab)
        close()
      }
      paint.style = Paint.Style.FILL
      paint.color = Color.argb(95, 255, 255, 255)
      canvas.drawPath(tabPath, paint)

      // Crisp border
      paint.style = Paint.Style.STROKE
      paint.color = Color.argb(190, (r * 0.72f).toInt(), (g * 0.72f).toInt(), (b * 0.72f).toInt())
      paint.strokeWidth = 1.1f
      canvas.drawRoundRect(rect, corner, corner, paint)
    }
  }

  fun drawTypedBlocks(
    canvas: Canvas,
    blocks: List<TypedBlock>,
    pageWidthPt: Float = 595f,
    pageHeightPt: Float = 842f,
  ) {
    val marginX = 48f
    val contentWidth = (pageWidthPt - marginX * 2f).toInt().coerceAtLeast(120)
    var y = 48f
    var numberedIdx = 0
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    for (block in blocks) {
      if (y > pageHeightPt - 36f) break
      if (block.type == TypedBlockType.NUMBERED) numberedIdx++ else numberedIdx = 0

      if (block.type == TypedBlockType.DIVIDER) {
        bgPaint.reset()
        bgPaint.isAntiAlias = true
        bgPaint.color = Color.argb(110, 120, 128, 146)
        bgPaint.strokeWidth = 1.2f
        canvas.drawLine(marginX, y + 8f, pageWidthPt - marginX, y + 8f, bgPaint)
        y += 20f
        continue
      }

      val prefix = when (block.type) {
        TypedBlockType.BULLET -> "•  "
        TypedBlockType.NUMBERED -> "$numberedIdx.  "
        TypedBlockType.CHECKLIST -> if (block.isChecked) "☑  " else "☐  "
        else -> ""
      }
      val displayText = prefix + block.text
      if (displayText.isBlank()) {
        y += 14f
        continue
      }

      val textSizePt = when (block.type) {
        TypedBlockType.HEADING_1 -> 22f
        TypedBlockType.HEADING_2 -> 17f
        TypedBlockType.CODE -> 12f
        else -> 13.5f
      }
      val isBold = block.isBold || block.type == TypedBlockType.HEADING_1 || block.type == TypedBlockType.HEADING_2
      val isItalic = block.isItalic || block.type == TypedBlockType.QUOTE
      val styleFlags = when {
        isBold && isItalic -> Typeface.BOLD_ITALIC
        isBold -> Typeface.BOLD
        isItalic -> Typeface.ITALIC
        else -> Typeface.NORMAL
      }
      val family = if (block.type == TypedBlockType.CODE) Typeface.MONOSPACE else Typeface.SANS_SERIF

      val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = textSizePt
        typeface = Typeface.create(family, styleFlags)
        color = when {
          block.type == TypedBlockType.CHECKLIST && block.isChecked -> Color.parseColor("#6B7280")
          block.type == TypedBlockType.QUOTE -> Color.parseColor("#374151")
          else -> Color.parseColor("#171A21")
        }
        isStrikeThruText = block.type == TypedBlockType.CHECKLIST && block.isChecked
      }

      val indentLeft = when (block.type) {
        TypedBlockType.QUOTE -> 14f
        TypedBlockType.CODE -> 10f
        else -> 0f
      }
      val availW = (contentWidth - indentLeft.toInt() * 2).coerceAtLeast(80)
      val layout = StaticLayout.Builder
        .obtain(displayText, 0, displayText.length, textPaint, availW)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(2.5f, 1.15f)
        .setIncludePad(false)
        .build()

      val blockHeight = layout.height.toFloat()
      val padY = if (block.type == TypedBlockType.CODE || block.type == TypedBlockType.QUOTE) 8f else 2f

      val bgColor = when {
        block.highlightColorArgb != null -> block.highlightColorArgb.toInt()
        block.type == TypedBlockType.CODE -> Color.parseColor("#EEF1F7")
        block.type == TypedBlockType.QUOTE -> Color.parseColor("#F4F1EA")
        else -> null
      }
      if (bgColor != null) {
        bgPaint.reset()
        bgPaint.isAntiAlias = true
        bgPaint.style = Paint.Style.FILL
        bgPaint.color = bgColor
        canvas.drawRoundRect(
          RectF(marginX - 4f, y - padY, pageWidthPt - marginX + 4f, y + blockHeight + padY),
          6f,
          6f,
          bgPaint,
        )
      }
      if (block.type == TypedBlockType.QUOTE) {
        bgPaint.reset()
        bgPaint.isAntiAlias = true
        bgPaint.style = Paint.Style.FILL
        bgPaint.color = Color.parseColor("#1F4DD8")
        canvas.drawRoundRect(
          RectF(marginX, y - padY + 2f, marginX + 4f, y + blockHeight + padY - 2f),
          2f,
          2f,
          bgPaint,
        )
      }

      canvas.save()
      canvas.translate(marginX + indentLeft, y)
      layout.draw(canvas)
      canvas.restore()

      val gapAfter = when (block.type) {
        TypedBlockType.HEADING_1 -> 14f
        TypedBlockType.HEADING_2 -> 10f
        TypedBlockType.CODE, TypedBlockType.QUOTE -> 14f
        else -> 8f
      }
      y += blockHeight + padY + gapAfter
    }
  }

  fun drawImageObject(
    canvas: Canvas,
    image: ImageObject,
    mediaBaseDir: File?,
    paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG),
  ) {
    val bmp = loadCachedImageBitmap(mediaBaseDir, image.relativePath)
    val dst = RectF(image.x, image.y, image.x + image.width, image.y + image.height)

    canvas.save()
    if (image.rotationDeg != 0f) {
      canvas.rotate(image.rotationDeg, dst.centerX(), dst.centerY())
    }

    if (bmp != null && !bmp.isRecycled) {
      val srcLeft = (image.cropLeft.coerceIn(0f, 0.95f) * bmp.width).toInt()
      val srcTop = (image.cropTop.coerceIn(0f, 0.95f) * bmp.height).toInt()
      val srcRight = (image.cropRight.coerceIn(image.cropLeft + 0.05f, 1f) * bmp.width).toInt().coerceAtLeast(srcLeft + 1)
      val srcBottom = (image.cropBottom.coerceIn(image.cropTop + 0.05f, 1f) * bmp.height).toInt().coerceAtLeast(srcTop + 1)
      paint.reset()
      paint.isAntiAlias = true
      paint.isFilterBitmap = true
      paint.alpha = (image.opacity.coerceIn(0.05f, 1f) * 255f).toInt()
      canvas.drawBitmap(bmp, Rect(srcLeft, srcTop, srcRight, srcBottom), dst, paint)
    } else {
      // Clean frame fallback if media file is unavailable
      paint.reset()
      paint.isAntiAlias = true
      paint.style = Paint.Style.FILL
      paint.color = Color.argb(40, 120, 130, 150)
      canvas.drawRoundRect(dst, 6f, 6f, paint)
      paint.style = Paint.Style.STROKE
      paint.color = Color.argb(140, 100, 110, 130)
      paint.strokeWidth = 1.4f
      canvas.drawRoundRect(dst, 6f, 6f, paint)
    }

    canvas.restore()
  }

  private fun loadCachedImageBitmap(mediaBaseDir: File?, relativePath: String): Bitmap? {
    if (mediaBaseDir == null || relativePath.isBlank()) return null
    val file = File(mediaBaseDir, relativePath)
    val key = file.absolutePath
    imageBitmapCache.get(key)?.let { cached ->
      if (!cached.isRecycled) return cached
    }
    if (!file.exists()) return null
    return runCatching {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, bounds)
      var sample = 1
      while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) {
        sample *= 2
      }
      val opts = BitmapFactory.Options().apply { inSampleSize = sample }
      BitmapFactory.decodeFile(file.absolutePath, opts)?.also { bmp ->
        imageBitmapCache.put(key, bmp)
      }
    }.getOrNull()
  }

  fun drawTextBox(
    canvas: Canvas,
    box: TextBoxObject,
    paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG),
  ) {
    val rect = RectF(box.x, box.y, box.x + box.width, box.y + box.height)
    canvas.save()
    if (box.rotationDeg != 0f) {
      canvas.rotate(box.rotationDeg, rect.centerX(), rect.centerY())
    }

    box.backgroundColorArgb?.let { bg ->
      paint.reset()
      paint.isAntiAlias = true
      paint.style = Paint.Style.FILL
      paint.color = bg.toInt()
      canvas.drawRoundRect(rect, 8f, 8f, paint)
    }

    box.borderColorArgb?.let { border ->
      paint.reset()
      paint.isAntiAlias = true
      paint.style = Paint.Style.STROKE
      paint.color = border.toInt()
      paint.strokeWidth = 1.4f
      canvas.drawRoundRect(rect, 8f, 8f, paint)
    }

    val styleFlags = when {
      box.isBold && box.isItalic -> Typeface.BOLD_ITALIC
      box.isBold -> Typeface.BOLD
      box.isItalic -> Typeface.ITALIC
      else -> Typeface.NORMAL
    }
    val baseFamily = when (box.fontFamily.lowercase()) {
      "serif" -> Typeface.SERIF
      "mono" -> Typeface.MONOSPACE
      else -> Typeface.SANS_SERIF
    }

    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = box.textColorArgb.toInt()
      textSize = box.fontSizePt.coerceIn(8f, 72f)
      typeface = Typeface.create(baseFamily, styleFlags)
      isUnderlineText = box.isUnderline
    }

    val align = when (box.textAlign) {
      TextAlignMode.LEFT -> Layout.Alignment.ALIGN_NORMAL
      TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
      TextAlignMode.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
    }

    val pad = 8f
    val innerWidth = (box.width - pad * 2f).toInt().coerceAtLeast(24)
    val content = box.text.ifBlank { "Text" }
    val staticLayout = StaticLayout.Builder
      .obtain(content, 0, content.length, textPaint, innerWidth)
      .setAlignment(align)
      .setIncludePad(false)
      .build()

    canvas.save()
    canvas.clipRect(rect)
    canvas.translate(box.x + pad, box.y + pad)
    staticLayout.draw(canvas)
    canvas.restore()
    canvas.restore()
  }

  fun drawHyperlink(
    canvas: Canvas,
    link: HyperlinkObject,
    paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG),
  ) {
    val rect = RectF(link.x, link.y, link.x + link.width, link.y + link.height)
    val accent = link.accentColorArgb.toInt()

    // Soft tinted pill background
    paint.reset()
    paint.isAntiAlias = true
    paint.style = Paint.Style.FILL
    paint.color = Color.argb(30, Color.red(accent), Color.green(accent), Color.blue(accent))
    canvas.drawRoundRect(rect, rect.height() * 0.45f, rect.height() * 0.45f, paint)

    // Pill border
    paint.style = Paint.Style.STROKE
    paint.color = accent
    paint.strokeWidth = 1.35f
    canvas.drawRoundRect(rect, rect.height() * 0.45f, rect.height() * 0.45f, paint)

    // Link label with directional badge prefix
    val prefix = if (link.targetPageId != null) "↪ " else "↗ "
    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = accent
      textSize = (link.height * 0.42f).coerceIn(10f, 18f)
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      isUnderlineText = true
    }
    val label = prefix + link.label.ifBlank { "Link" }
    val textY = rect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f

    canvas.save()
    canvas.clipRect(rect.left + 8f, rect.top, rect.right - 8f, rect.bottom)
    canvas.drawText(label, rect.left + 12f, textY, textPaint)
    canvas.restore()
  }

  fun drawInkStroke(canvas: Canvas, stroke: InkStroke, paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)) {
    val pts = stroke.points
    if (pts.isEmpty()) return

    paint.reset()
    paint.isAntiAlias = true
    paint.color = stroke.colorArgb.toInt()
    val alphaInt = (stroke.alpha.coerceIn(0.05f, 1f) * 255f).toInt()
    paint.alpha = alphaInt
    paint.strokeJoin = Paint.Join.ROUND

    when (stroke.tool) {
      StrokeToolType.HIGHLIGHTER -> {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.SQUARE
        paint.strokeWidth = stroke.baseWidthPt
        if (pts.size == 1) {
          paint.style = Paint.Style.FILL
          val r = stroke.baseWidthPt * 0.5f
          canvas.drawRect(pts[0].x - r, pts[0].y - r, pts[0].x + r, pts[0].y + r, paint)
        } else {
          canvas.drawPath(buildSmoothPath(pts), paint)
        }
      }

      StrokeToolType.PENCIL -> {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        if (pts.size == 1) {
          paint.style = Paint.Style.FILL
          paint.alpha = (alphaInt * 0.72f).toInt()
          canvas.drawCircle(pts[0].x, pts[0].y, stroke.baseWidthPt * 0.5f, paint)
        } else {
          for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            val avgPressure = (a.pressure + b.pressure) * 0.5f
            val avgTilt = (a.tilt + b.tilt) * 0.5f
            val segW = StrokeGeometry.computeSegmentWidth(StrokeToolType.PENCIL, stroke.baseWidthPt, avgPressure, avgTilt)
            paint.strokeWidth = segW * 1.18f
            paint.alpha = (alphaInt * (0.28f + avgPressure * 0.24f)).toInt().coerceIn(28, 165)
            canvas.drawLine(a.x, a.y, b.x, b.y, paint)

            paint.strokeWidth = (segW * 0.62f).coerceAtLeast(0.55f)
            paint.alpha = (alphaInt * (0.50f + avgPressure * 0.35f)).toInt().coerceIn(55, 225)
            val jitter = if (i % 2 == 0) 0.28f else -0.28f
            canvas.drawLine(a.x + jitter, a.y - jitter, b.x - jitter, b.y + jitter, paint)
          }
        }
      }

      StrokeToolType.PEN -> {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        if (pts.size == 1) {
          paint.style = Paint.Style.FILL
          val w = StrokeGeometry.computeSegmentWidth(StrokeToolType.PEN, stroke.baseWidthPt, pts[0].pressure, pts[0].tilt)
          canvas.drawCircle(pts[0].x, pts[0].y, w * 0.5f, paint)
        } else {
          val minP = pts.minOf { it.pressure }
          val maxP = pts.maxOf { it.pressure }
          if (maxP - minP > 0.06f) {
            for (i in 1 until pts.size) {
              val a = pts[i - 1]
              val b = pts[i]
              val w = StrokeGeometry.computeSegmentWidth(StrokeToolType.PEN, stroke.baseWidthPt, (a.pressure + b.pressure) * 0.5f, 0f)
              paint.strokeWidth = w
              canvas.drawLine(a.x, a.y, b.x, b.y, paint)
            }
          } else {
            paint.strokeWidth = StrokeGeometry.computeSegmentWidth(StrokeToolType.PEN, stroke.baseWidthPt, pts[0].pressure, 0f)
            canvas.drawPath(buildSmoothPath(pts), paint)
          }
        }
      }
    }
  }

  fun drawShape(canvas: Canvas, shape: ShapeObject, paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)) {
    val l = min(shape.startX, shape.endX)
    val r = max(shape.startX, shape.endX)
    val t = min(shape.startY, shape.endY)
    val b = max(shape.startY, shape.endY)
    val cx = (l + r) * 0.5f
    val cy = (t + b) * 0.5f

    canvas.save()
    if (shape.rotationDeg != 0f && shape.vertices.isEmpty() && shape.type != ShapeType.LINE && shape.type != ShapeType.ARROW) {
      canvas.rotate(shape.rotationDeg, cx, cy)
    }

    val strokeAlpha = (shape.alpha.coerceIn(0.05f, 1f) * 255f).toInt()
    shape.fillColorArgb?.let { fillArgb ->
      paint.reset()
      paint.isAntiAlias = true
      paint.style = Paint.Style.FILL
      paint.color = fillArgb.toInt()
      paint.alpha = (strokeAlpha * 0.28f).toInt().coerceIn(20, 180)
      drawShapeGeometry(canvas, shape, l, t, r, b, paint, isFill = true)
    }

    when (shape.tool) {
      StrokeToolType.PENCIL -> {
        // Textured graphite pencil look: wide soft graphite body + crisper slightly offset core
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = shape.strokeColorArgb.toInt()
        paint.strokeWidth = shape.strokeWidthPt * 1.18f
        paint.alpha = (strokeAlpha * 0.42f).toInt().coerceIn(32, 175)
        drawShapeGeometry(canvas, shape, l, t, r, b, paint, isFill = false)

        canvas.save()
        canvas.translate(0.32f, -0.32f)
        paint.strokeWidth = (shape.strokeWidthPt * 0.64f).coerceAtLeast(0.65f)
        paint.alpha = (strokeAlpha * 0.72f).toInt().coerceIn(60, 230)
        drawShapeGeometry(canvas, shape, l, t, r, b, paint, isFill = false)
        canvas.restore()
      }

      StrokeToolType.HIGHLIGHTER -> {
        // Translucent highlighter look with broad square stroke caps
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.SQUARE
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = shape.strokeColorArgb.toInt()
        paint.alpha = strokeAlpha.coerceAtMost(130)
        paint.strokeWidth = shape.strokeWidthPt
        drawShapeGeometry(canvas, shape, l, t, r, b, paint, isFill = false)
      }

      StrokeToolType.PEN -> {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = shape.strokeColorArgb.toInt()
        paint.alpha = strokeAlpha
        paint.strokeWidth = shape.strokeWidthPt
        drawShapeGeometry(canvas, shape, l, t, r, b, paint, isFill = false)
      }
    }
    canvas.restore()
  }

  private fun drawShapeGeometry(
    canvas: Canvas,
    shape: ShapeObject,
    l: Float,
    t: Float,
    r: Float,
    b: Float,
    paint: Paint,
    isFill: Boolean,
  ) {
    when (shape.type) {
      ShapeType.LINE -> if (!isFill) canvas.drawLine(shape.startX, shape.startY, shape.endX, shape.endY, paint)
      ShapeType.ARROW -> if (!isFill) {
        canvas.drawLine(shape.startX, shape.startY, shape.endX, shape.endY, paint)
        val angle = atan2(shape.endY - shape.startY, shape.endX - shape.startX)
        val headLen = (shape.strokeWidthPt * 4.5f).coerceIn(10f, 26f)
        val spread = 0.48
        canvas.drawLine(shape.endX, shape.endY, shape.endX - headLen * cos(angle - spread).toFloat(), shape.endY - headLen * sin(angle - spread).toFloat(), paint)
        canvas.drawLine(shape.endX, shape.endY, shape.endX - headLen * cos(angle + spread).toFloat(), shape.endY - headLen * sin(angle + spread).toFloat(), paint)
      }
      ShapeType.RECTANGLE, ShapeType.SQUARE -> canvas.drawRect(l, t, r, b, paint)
      ShapeType.ROUNDED_RECTANGLE -> {
        val corner = (min(r - l, b - t) * 0.16f).coerceIn(6f, 24f)
        canvas.drawRoundRect(RectF(l, t, r, b), corner, corner, paint)
      }
      ShapeType.CIRCLE, ShapeType.ELLIPSE -> canvas.drawOval(RectF(l, t, r, b), paint)
      ShapeType.TRIANGLE, ShapeType.POLYGON -> {
        val verts = shape.vertices
        if (verts.size >= 3) {
          val path = Path().apply {
            moveTo(verts[0].x, verts[0].y)
            for (i in 1 until verts.size) lineTo(verts[i].x, verts[i].y)
            close()
          }
          canvas.drawPath(path, paint)
        }
      }
      ShapeType.CURVE -> if (!isFill) {
        val verts = shape.vertices
        if (verts.size >= 3) {
          val path = Path().apply {
            moveTo(verts[0].x, verts[0].y)
            quadTo(verts[1].x, verts[1].y, verts[2].x, verts[2].y)
          }
          canvas.drawPath(path, paint)
        } else {
          canvas.drawLine(shape.startX, shape.startY, shape.endX, shape.endY, paint)
        }
      }
    }
  }

  fun drawSelectionOverlay(canvas: Canvas, selection: SelectionState, viewportScale: Float) {
    val bounds = selection.bounds ?: return
    val invScale = (1f / viewportScale.coerceAtLeast(0.25f))
    val pad = 8f * invScale

    val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      color = Color.parseColor("#1F4DD8")
      strokeWidth = 1.8f * invScale
      pathEffect = DashPathEffect(floatArrayOf(8f * invScale, 6f * invScale), 0f)
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = Color.argb(24, 31, 77, 216)
    }

    val rect = RectF(bounds.left - pad, bounds.top - pad, bounds.right + pad, bounds.bottom + pad)
    canvas.drawRoundRect(rect, 6f * invScale, 6f * invScale, fillPaint)
    canvas.drawRoundRect(rect, 6f * invScale, 6f * invScale, boxPaint)

    val handleRadius = 8f * invScale
    val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = Color.WHITE
    }
    val handleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      color = Color.parseColor("#1F4DD8")
      strokeWidth = 2.2f * invScale
    }

    canvas.drawCircle(rect.right, rect.bottom, handleRadius, handleFill)
    canvas.drawCircle(rect.right, rect.bottom, handleRadius, handleStroke)

    val rotX = rect.centerX()
    val rotY = rect.top - 22f * invScale
    canvas.drawLine(rect.centerX(), rect.top, rotX, rotY + handleRadius, handleStroke)
    canvas.drawCircle(rotX, rotY, handleRadius, handleFill)
    canvas.drawCircle(rotX, rotY, handleRadius, handleStroke)
  }

  fun drawLassoMarquee(canvas: Canvas, points: List<Point2D>, isRectangle: Boolean, viewportScale: Float) {
    if (points.size < 2) return
    val invScale = (1f / viewportScale.coerceAtLeast(0.25f))
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      color = Color.parseColor("#1F4DD8")
      strokeWidth = 1.8f * invScale
      pathEffect = DashPathEffect(floatArrayOf(7f * invScale, 5f * invScale), 0f)
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = Color.argb(26, 31, 77, 216)
    }

    if (isRectangle) {
      val a = points.first()
      val b = points.last()
      val r = RectF(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
      canvas.drawRect(r, fillPaint)
      canvas.drawRect(r, paint)
    } else {
      val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
      }
      canvas.drawPath(path, fillPaint)
      canvas.drawPath(path, paint)
    }
  }

  private fun buildSmoothPath(pts: List<com.example.greatnotes.core.model.StrokePoint>): Path {
    val path = Path()
    path.moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) {
      val prev = pts[i - 1]
      val curr = pts[i]
      path.quadTo(prev.x, prev.y, (prev.x + curr.x) * 0.5f, (prev.y + curr.y) * 0.5f)
    }
    val last = pts.last()
    path.lineTo(last.x, last.y)
    return path
  }
}
