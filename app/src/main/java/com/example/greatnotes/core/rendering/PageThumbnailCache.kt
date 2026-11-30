package com.example.greatnotes.core.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.storage.PageEntity
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * Memory-budgeted LRU bitmap cache for sidebar page thumbnails.
 * Avoids re-rasterizing complex vector payloads on every scroll frame while bounding memory usage.
 */
object PageThumbnailCache {

  private val maxCacheKb: Int = run {
    val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    min(maxMemoryKb / 16, 12 * 1024).coerceAtLeast(2 * 1024)
  }

  private val cache = object : LruCache<String, Bitmap>(maxCacheKb) {
    override fun sizeOf(key: String, value: Bitmap): Int =
      (value.allocationByteCount / 1024).coerceAtLeast(1)
  }

  private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

  fun buildKey(page: PageEntity, payload: PageContentPayload?, hasBgBitmap: Boolean): String {
    val payloadVersion = payload?.updatedAtMs ?: 0L
    val objectHash = if (payload != null) {
      payload.strokes.size * 31 + payload.shapes.size * 17 + payload.tapes.size * 13 +
        payload.textBoxes.size * 7 + payload.images.size * 5 + payload.typedBlocks.size * 3
    } else 0
    return "${page.id}|v${page.contentVersion}|u$payloadVersion|h$objectHash|t${page.templateId}|c${page.paperColorArgb}|r${page.rotationDeg}|w${page.widthPt.toInt()}x${page.heightPt.toInt()}|bg$hasBgBitmap"
  }

  fun get(key: String): Bitmap? = cache.get(key)?.takeIf { !it.isRecycled }

  suspend fun getOrRender(
    page: PageEntity,
    payload: PageContentPayload?,
    backgroundBitmap: Bitmap?,
    mediaBaseDir: File?,
    maxWidthPx: Int = 260,
  ): Bitmap = withContext(Dispatchers.Default) {
    val key = buildKey(page, payload, backgroundBitmap != null && !backgroundBitmap.isRecycled)
    get(key)?.let { return@withContext it }

    val safeW = page.widthPt.coerceAtLeast(72f)
    val safeH = page.heightPt.coerceAtLeast(72f)
    val aspect = (safeH / safeW).coerceIn(0.55f, 1.85f)
    val bmpW = maxWidthPx.coerceIn(96, 360)
    val bmpH = (bmpW * aspect).toInt().coerceIn(96, 480)

    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.WHITE)

    canvas.save()
    canvas.scale(bmpW / safeW, bmpH / safeH)
    if (backgroundBitmap != null && !backgroundBitmap.isRecycled) {
      canvas.drawBitmap(
        backgroundBitmap,
        Rect(0, 0, backgroundBitmap.width, backgroundBitmap.height),
        RectF(0f, 0f, safeW, safeH),
        bitmapPaint,
      )
    } else {
      PaperTemplateRenderer.drawPaper(
        canvas = canvas,
        widthPt = safeW,
        heightPt = safeH,
        templateId = page.templateId,
        paperColorArgb = page.paperColorArgb,
      )
    }
    if (payload != null) {
      CanvasObjectRenderer.drawPageObjects(
        canvas = canvas,
        payload = payload,
        mediaBaseDir = mediaBaseDir,
        pageWidthPt = safeW,
        pageHeightPt = safeH,
      )
    }
    canvas.restore()

    cache.put(key, bmp)
    bmp
  }

  fun clear() {
    cache.evictAll()
  }
}
