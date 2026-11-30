package com.example.greatnotes.core.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.rendering.CanvasObjectRenderer
import com.example.greatnotes.core.rendering.PaperTemplateRenderer
import com.example.greatnotes.core.storage.PageEntity
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PdfPageDim(
  val pageIndex: Int,
  val widthPt: Float,
  val heightPt: Float,
)

/**
 * Native Android PDF Engine backed by [PdfRenderer] (for high-clarity page inspection & rendering)
 * and [PdfDocument] (for exporting fully flattened annotated PDFs & PNG pages offline).
 */
object PdfEngine {

  const val MAX_SUPPORTED_PDF_PAGES = 500

  private val renderMutex = Mutex()
  private val maxCacheKb: Int = run {
    val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    min(maxMemoryKb / 8, 48 * 1024).coerceAtLeast(8 * 1024)
  }
  private val bitmapCache = object : LruCache<String, Bitmap>(maxCacheKb) {
    override fun sizeOf(key: String, value: Bitmap): Int =
      (value.allocationByteCount / 1024).coerceAtLeast(1)
  }

  fun clearMemoryCache() {
    bitmapCache.evictAll()
  }

  /**
   * Computes aspect-ratio-preserving pixel dimensions clamped within [minDimensionPx]..[maxDimensionPx]
   * so large or extreme-aspect PDF/whiteboard pages never exhaust memory or stretch during export.
   */
  fun clampExportDimensions(
    widthPt: Float,
    heightPt: Float,
    scale: Float,
    maxDimensionPx: Int = 2400,
    minDimensionPx: Int = 64,
  ): Pair<Int, Int> {
    val safeW = widthPt.coerceAtLeast(1f)
    val safeH = heightPt.coerceAtLeast(1f)
    val safeScale = scale.coerceIn(0.1f, 6f)
    val rawW = safeW * safeScale
    val rawH = safeH * safeScale
    val maxRaw = max(rawW, rawH).coerceAtLeast(1f)
    val clampRatio = min(1f, maxDimensionPx.toFloat() / maxRaw)
    val targetW = (rawW * clampRatio).roundToInt().coerceIn(minDimensionPx, maxDimensionPx)
    val targetH = (rawH * clampRatio).roundToInt().coerceIn(minDimensionPx, maxDimensionPx)
    return targetW to targetH
  }

  suspend fun inspectPdf(pdfFile: File): Result<List<PdfPageDim>> = withContext(Dispatchers.IO) {
    renderMutex.withLock {
      runCatching {
        if (!pdfFile.exists() || pdfFile.length() == 0L) {
          throw IllegalStateException("PDF file is empty or unreadable.")
        }
        val dims = mutableListOf<PdfPageDim>()
        try {
          ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
              if (renderer.pageCount <= 0) {
                throw IllegalStateException("This PDF contains no pages.")
              }
              if (renderer.pageCount > MAX_SUPPORTED_PDF_PAGES) {
                throw IllegalStateException(
                  "This PDF has ${renderer.pageCount} pages, which exceeds the $MAX_SUPPORTED_PDF_PAGES-page offline import limit.",
                )
              }
              for (i in 0 until renderer.pageCount) {
                renderer.openPage(i).use { page ->
                  dims.add(
                    PdfPageDim(
                      pageIndex = i,
                      widthPt = page.width.toFloat().coerceIn(72f, 4096f),
                      heightPt = page.height.toFloat().coerceIn(72f, 4096f),
                    ),
                  )
                }
              }
            }
          }
        } catch (sec: SecurityException) {
          throw IllegalStateException(
            "This PDF is password-protected or encrypted and cannot be opened.",
            sec,
          )
        } catch (io: IOException) {
          throw IllegalStateException(
            "This PDF file is corrupted or uses an unsupported format.",
            io,
          )
        }
        dims
      }
    }
  }

  suspend fun renderPdfPageBitmap(
    pdfFile: File,
    pageIndex: Int,
    scale: Float = 1.75f,
    maxDimensionPx: Int = 2048,
  ): Bitmap? = withContext(Dispatchers.IO) {
    val cacheKey = "${pdfFile.absolutePath}#p$pageIndex#s${(scale * 10).toInt()}"
    bitmapCache.get(cacheKey)?.let { cached ->
      if (!cached.isRecycled) return@withContext cached
    }

    renderMutex.withLock {
      bitmapCache.get(cacheKey)?.let { cached ->
        if (!cached.isRecycled) return@withLock cached
      }
      if (!pdfFile.exists()) return@withLock null
      runCatching {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { renderer ->
            if (pageIndex !in 0 until renderer.pageCount) return@runCatching null
            renderer.openPage(pageIndex).use { page ->
              val (targetW, targetH) = clampExportDimensions(
                widthPt = page.width.toFloat(),
                heightPt = page.height.toFloat(),
                scale = scale,
                maxDimensionPx = maxDimensionPx,
                minDimensionPx = 64,
              )

              val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
              bmp.eraseColor(Color.WHITE)
              page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              bitmapCache.put(cacheKey, bmp)
              bmp
            }
          }
        }
      }.getOrNull()
    }
  }

  suspend fun loadTemplateBackgroundBitmap(
    templateFile: File,
    mimeType: String?,
  ): Bitmap? = withContext(Dispatchers.IO) {
    if (!templateFile.exists()) return@withContext null
    val isPdf = mimeType?.contains("pdf", ignoreCase = true) == true ||
      templateFile.extension.equals("pdf", ignoreCase = true)
    if (isPdf) {
      return@withContext renderPdfPageBitmap(templateFile, pageIndex = 0, scale = 1.6f)
    }

    val cacheKey = "tpl#${templateFile.absolutePath}"
    bitmapCache.get(cacheKey)?.let { cached ->
      if (!cached.isRecycled) return@withContext cached
    }
    runCatching {
      val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(templateFile.absolutePath, boundsOpts)
      var sample = 1
      while (boundsOpts.outWidth / sample > 2048 || boundsOpts.outHeight / sample > 2048) {
        sample *= 2
      }
      val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
      BitmapFactory.decodeFile(templateFile.absolutePath, decodeOpts)?.also { bmp ->
        bitmapCache.put(cacheKey, bmp)
      }
    }.getOrNull()
  }

  /**
   * Exports all provided [pages] with their annotations (ink, shapes, images, text boxes, hyperlinks)
   * into a flattened PDF written directly to [outputStream].
   */
  suspend fun exportDocumentToPdf(
    outputStream: OutputStream,
    pages: List<PageEntity>,
    payloadsByPageId: Map<String, PageContentPayload>,
    sourcePdfFile: File?,
    customTemplateFilesById: Map<String, Pair<File, String?>>,
    mediaBaseDir: File,
  ): Result<Int> = withContext(Dispatchers.IO) {
    runCatching {
      val pdfDoc = PdfDocument()
      val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
      try {
        pages.forEachIndexed { idx, page ->
          val pageW = page.widthPt.toInt().coerceAtLeast(72)
          val pageH = page.heightPt.toInt().coerceAtLeast(72)
          val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
          val pdfPage = pdfDoc.startPage(pageInfo)
          val canvas = pdfPage.canvas

          // Layer 0: Underlying PDF page OR custom template OR vector procedural paper
          val bgBitmap: Bitmap? = when {
            page.pdfSourcePageIndex != null && sourcePdfFile != null && sourcePdfFile.exists() ->
              renderPdfPageBitmap(sourcePdfFile, page.pdfSourcePageIndex, scale = 2.0f)
            customTemplateFilesById.containsKey(page.templateId) -> {
              val (file, mime) = customTemplateFilesById.getValue(page.templateId)
              loadTemplateBackgroundBitmap(file, mime)
            }
            else -> null
          }

          if (bgBitmap != null && !bgBitmap.isRecycled) {
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(
              bgBitmap,
              Rect(0, 0, bgBitmap.width, bgBitmap.height),
              RectF(0f, 0f, page.widthPt, page.heightPt),
              paint,
            )
          } else {
            PaperTemplateRenderer.drawPaper(
              canvas = canvas,
              widthPt = page.widthPt,
              heightPt = page.heightPt,
              templateId = page.templateId,
              paperColorArgb = page.paperColorArgb,
            )
          }

          // Layer 1: Committed strokes, shapes, images, text boxes, hyperlinks
          val payload = payloadsByPageId[page.id]
          if (payload != null) {
            CanvasObjectRenderer.drawPageObjects(
              canvas = canvas,
              payload = payload,
              mediaBaseDir = mediaBaseDir,
              pageWidthPt = page.widthPt,
              pageHeightPt = page.heightPt,
            )
          }

          pdfDoc.finishPage(pdfPage)
        }
        pdfDoc.writeTo(outputStream)
        outputStream.flush()
        pages.size
      } finally {
        pdfDoc.close()
      }
    }
  }

  /**
   * Exports a single annotated page to a crisp PNG image.
   */
  suspend fun exportPageToPng(
    outputStream: OutputStream,
    page: PageEntity,
    payload: PageContentPayload?,
    sourcePdfFile: File?,
    customTemplateFile: Pair<File, String?>?,
    mediaBaseDir: File,
    scale: Float = 2.0f,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val (targetW, targetH) = clampExportDimensions(
        widthPt = page.widthPt,
        heightPt = page.heightPt,
        scale = scale,
        maxDimensionPx = 2400,
        minDimensionPx = 256,
      )
      val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
      val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
      try {
        val canvas = Canvas(bmp)
        canvas.scale(targetW / page.widthPt, targetH / page.heightPt)

        val bgBitmap: Bitmap? = when {
          page.pdfSourcePageIndex != null && sourcePdfFile != null && sourcePdfFile.exists() ->
            renderPdfPageBitmap(sourcePdfFile, page.pdfSourcePageIndex, scale = 2.0f)
          customTemplateFile != null ->
            loadTemplateBackgroundBitmap(customTemplateFile.first, customTemplateFile.second)
          else -> null
        }

        if (bgBitmap != null && !bgBitmap.isRecycled) {
          canvas.drawColor(Color.WHITE)
          canvas.drawBitmap(
            bgBitmap,
            Rect(0, 0, bgBitmap.width, bgBitmap.height),
            RectF(0f, 0f, page.widthPt, page.heightPt),
            paint,
          )
        } else {
          PaperTemplateRenderer.drawPaper(
            canvas = canvas,
            widthPt = page.widthPt,
            heightPt = page.heightPt,
            templateId = page.templateId,
            paperColorArgb = page.paperColorArgb,
          )
        }

        if (payload != null) {
          CanvasObjectRenderer.drawPageObjects(
            canvas = canvas,
            payload = payload,
            mediaBaseDir = mediaBaseDir,
            pageWidthPt = page.widthPt,
            pageHeightPt = page.heightPt,
          )
        }

        bmp.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
        outputStream.flush()
      } finally {
        bmp.recycle()
      }
    }
  }
}
