package com.example.greatnotes.core.display

import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.ViewportState
import kotlin.math.abs
import kotlin.math.min

/**
 * Candidate display mode reported by an external receiver (Miracast, USB-C HDMI/DP, Cast virtual display).
 */
data class DisplayModeCandidate(
  val modeId: Int,
  val widthPx: Int,
  val heightPx: Int,
  val refreshRateHz: Float,
) {
  val aspectRatio: Float
    get() = if (heightPx > 0) widthPx.toFloat() / heightPx.toFloat() else ExternalDisplayEngine.DEFAULT_ASPECT_RATIO

  val pixelCount: Long
    get() = widthPx.toLong() * heightPx.toLong()
}

/**
 * Snapshot of a live connected external presentation display.
 */
data class ConnectedExternalDisplay(
  val displayId: Int,
  val name: String,
  val widthPx: Int,
  val heightPx: Int,
  val refreshRateHz: Float,
  val isPreferredFullHd: Boolean,
  val preferredModeId: Int?,
  val aspectRatio: Float,
  val connectionTypeLabel: String,
)

/**
 * Pure-Kotlin transform output for rendering a document page on an external display
 * without stretching or distorting document proportions.
 */
data class ExternalDisplayViewportResult(
  val scale: Float,
  val offsetX: Float,
  val offsetY: Float,
  val baseFitScale: Float,
  val effectiveZoomMultiplier: Float,
  val isZoomLockedToHost: Boolean,
  val aspectRatioPreserved: Boolean = true,
)

/**
 * Pure-Kotlin resolution negotiation and aspect-ratio-preserving layout engine
 * for Wireless Display & Presentation (Section 15).
 *
 * Preferred default external-display resolution: 1920 x 1080 (Full HD, 16:9).
 * Gracefully adapts to the receiver's actual supported resolution whenever Full HD is unavailable.
 */
object ExternalDisplayEngine {

  const val DEFAULT_PREFERRED_WIDTH: Int = 1920
  const val DEFAULT_PREFERRED_HEIGHT: Int = 1080
  const val DEFAULT_ASPECT_RATIO: Float = 16f / 9f
  const val MIN_EXTERNAL_ZOOM: Float = 0.5f
  const val MAX_EXTERNAL_ZOOM: Float = 4.0f
  const val DEFAULT_MARGIN_FRACTION: Float = 0.03f

  /**
   * Selects the best supported receiver display mode:
   * 1. Exact 1920 x 1080 (Full HD, 16:9), preferring ~60Hz when multiple refresh rates exist.
   * 2. Otherwise, the closest 16:9 mode to 1920 x 1080 pixel count.
   * 3. Otherwise, the highest-resolution mode reported by the receiver.
   */
  fun selectPreferredDisplayMode(candidates: List<DisplayModeCandidate>): DisplayModeCandidate? {
    val valid = candidates.filter { it.widthPx > 0 && it.heightPx > 0 }
    if (valid.isEmpty()) return null

    // 1. Exact 1920x1080 Full HD preferred default
    val fullHdMatches = valid.filter {
      it.widthPx == DEFAULT_PREFERRED_WIDTH && it.heightPx == DEFAULT_PREFERRED_HEIGHT
    }
    if (fullHdMatches.isNotEmpty()) {
      return fullHdMatches.minWith(
        compareBy<DisplayModeCandidate> { abs(it.refreshRateHz - 60f) }
          .thenByDescending { it.refreshRateHz },
      )
    }

    // 2. Closest 16:9 mode supported by receiver
    val targetPixels = DEFAULT_PREFERRED_WIDTH.toLong() * DEFAULT_PREFERRED_HEIGHT.toLong()
    val widescreen16x9 = valid.filter { abs(it.aspectRatio - DEFAULT_ASPECT_RATIO) <= 0.04f }
    if (widescreen16x9.isNotEmpty()) {
      return widescreen16x9.minWith(
        compareBy<DisplayModeCandidate> { abs(it.pixelCount - targetPixels) }
          .thenBy { abs(it.refreshRateHz - 60f) },
      )
    }

    // 3. Receiver has non-16:9 geometry — adapt cleanly to highest available resolution
    return valid.maxWith(
      compareBy<DisplayModeCandidate> { it.pixelCount }
        .thenByDescending { it.refreshRateHz },
    )
  }

  fun isPreferredFullHd(widthPx: Int, heightPx: Int): Boolean =
    widthPx == DEFAULT_PREFERRED_WIDTH && heightPx == DEFAULT_PREFERRED_HEIGHT

  /**
   * Computes a uniform-scale (zero-stretch) canvas transform for rendering a page
   * or infinite whiteboard on an external display.
   *
   * - [ExternalDisplayMode.PRESENTATION]: External display cannot independently zoom;
   *   Android host device controls zoom & focal panning.
   * - [ExternalDisplayMode.HIDE_TOOLBARS]: External display shows only clean page content
   *   and supports independent external zoom scaling.
   */
  fun computePageTransform(
    displayWidthPx: Float,
    displayHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
    mode: ExternalDisplayMode,
    hostViewport: ViewportState,
    hostCanvasWidthPx: Float,
    hostCanvasHeightPx: Float,
    externalZoomScale: Float = 1.0f,
    isWhiteboard: Boolean = false,
  ): ExternalDisplayViewportResult {
    val safeDisplayW = displayWidthPx.coerceAtLeast(1f)
    val safeDisplayH = displayHeightPx.coerceAtLeast(1f)
    val safePageW = pageWidthPt.coerceAtLeast(1f)
    val safePageH = pageHeightPt.coerceAtLeast(1f)

    if (isWhiteboard) {
      return computeWhiteboardTransform(
        displayWidthPx = safeDisplayW,
        displayHeightPx = safeDisplayH,
        mode = mode,
        hostViewport = hostViewport,
        hostCanvasWidthPx = hostCanvasWidthPx,
        hostCanvasHeightPx = hostCanvasHeightPx,
        externalZoomScale = externalZoomScale,
      )
    }

    val marginPx = min(safeDisplayW, safeDisplayH) * DEFAULT_MARGIN_FRACTION
    val availW = (safeDisplayW - marginPx * 2f).coerceAtLeast(1f)
    val availH = (safeDisplayH - marginPx * 2f).coerceAtLeast(1f)
    val baseFitScale = min(availW / safePageW, availH / safePageH)

    return when (mode) {
      ExternalDisplayMode.PRESENTATION -> {
        // Host device controls zoom & pan; external display cannot independently zoom.
        val hostFitScale = computeHostFitScale(hostCanvasWidthPx, hostCanvasHeightPx, safePageW, safePageH)
        val rawHostZoom = if (hostFitScale > 0f && hostViewport.scale > 0f) {
          hostViewport.scale / hostFitScale
        } else {
          1.0f
        }
        val effectiveMultiplier = rawHostZoom.coerceIn(0.6f, 5.0f)
        val scale = baseFitScale * effectiveMultiplier

        // Project the host device's viewport center into page coordinates so presenter panning mirrors cleanly
        val focalPageX = if (hostCanvasWidthPx > 0f && hostViewport.scale > 0f) {
          ((hostCanvasWidthPx * 0.5f) - hostViewport.offsetX) / hostViewport.scale
        } else {
          safePageW * 0.5f
        }
        val focalPageY = if (hostCanvasHeightPx > 0f && hostViewport.scale > 0f) {
          ((hostCanvasHeightPx * 0.5f) - hostViewport.offsetY) / hostViewport.scale
        } else {
          safePageH * 0.5f
        }

        val clampedFocalX = if (effectiveMultiplier <= 1.03f) {
          safePageW * 0.5f
        } else {
          focalPageX.coerceIn(0f, safePageW)
        }
        val clampedFocalY = if (effectiveMultiplier <= 1.03f) {
          safePageH * 0.5f
        } else {
          focalPageY.coerceIn(0f, safePageH)
        }

        val offsetX = (safeDisplayW * 0.5f) - (clampedFocalX * scale)
        val offsetY = (safeDisplayH * 0.5f) - (clampedFocalY * scale)

        ExternalDisplayViewportResult(
          scale = scale,
          offsetX = offsetX,
          offsetY = offsetY,
          baseFitScale = baseFitScale,
          effectiveZoomMultiplier = effectiveMultiplier,
          isZoomLockedToHost = true,
          aspectRatioPreserved = true,
        )
      }

      ExternalDisplayMode.HIDE_TOOLBARS,
      ExternalDisplayMode.ENTIRE_SCREEN,
      -> {
        // Hide Toolbars supports independent external display zoom centered on the document page
        val clampedZoom = externalZoomScale.coerceIn(MIN_EXTERNAL_ZOOM, MAX_EXTERNAL_ZOOM)
        val scale = baseFitScale * clampedZoom
        val renderedW = safePageW * scale
        val renderedH = safePageH * scale
        val offsetX = (safeDisplayW - renderedW) * 0.5f
        val offsetY = (safeDisplayH - renderedH) * 0.5f

        ExternalDisplayViewportResult(
          scale = scale,
          offsetX = offsetX,
          offsetY = offsetY,
          baseFitScale = baseFitScale,
          effectiveZoomMultiplier = clampedZoom,
          isZoomLockedToHost = false,
          aspectRatioPreserved = true,
        )
      }
    }
  }

  private fun computeWhiteboardTransform(
    displayWidthPx: Float,
    displayHeightPx: Float,
    mode: ExternalDisplayMode,
    hostViewport: ViewportState,
    hostCanvasWidthPx: Float,
    hostCanvasHeightPx: Float,
    externalZoomScale: Float,
  ): ExternalDisplayViewportResult {
    val hostW = hostCanvasWidthPx.coerceAtLeast(1f)
    val hostH = hostCanvasHeightPx.coerceAtLeast(1f)
    val baseFitScale = min(displayWidthPx / hostW, displayHeightPx / hostH).coerceIn(0.25f, 4f)
    val hostScale = hostViewport.scale.coerceAtLeast(0.15f)
    val focalWorldX = ((hostW * 0.5f) - hostViewport.offsetX) / hostScale
    val focalWorldY = ((hostH * 0.5f) - hostViewport.offsetY) / hostScale

    val isLocked = mode == ExternalDisplayMode.PRESENTATION
    val multiplier = if (isLocked) 1.0f else externalZoomScale.coerceIn(MIN_EXTERNAL_ZOOM, MAX_EXTERNAL_ZOOM)
    val finalScale = (hostScale * baseFitScale * multiplier).coerceIn(0.15f, 6.0f)

    return ExternalDisplayViewportResult(
      scale = finalScale,
      offsetX = (displayWidthPx * 0.5f) - (focalWorldX * finalScale),
      offsetY = (displayHeightPx * 0.5f) - (focalWorldY * finalScale),
      baseFitScale = baseFitScale,
      effectiveZoomMultiplier = multiplier,
      isZoomLockedToHost = isLocked,
      aspectRatioPreserved = true,
    )
  }

  private fun computeHostFitScale(
    hostCanvasWidthPx: Float,
    hostCanvasHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
  ): Float {
    if (hostCanvasWidthPx <= 0f || hostCanvasHeightPx <= 0f) return 0f
    val marginPx = 48f
    val availW = (hostCanvasWidthPx - marginPx * 2f).coerceAtLeast(64f)
    val availH = (hostCanvasHeightPx - marginPx * 2f).coerceAtLeast(64f)
    return min(availW / pageWidthPt, availH / pageHeightPt)
  }

  /**
   * Produces an honest, user-readable connection label based on Android display metadata.
   */
  fun classifyConnectionType(displayName: String, isWifiOrVirtual: Boolean): String {
    val lower = displayName.lowercase()
    return when {
      lower.contains("miracast") || lower.contains("wfd") || lower.contains("smart view") ->
        "Miracast / Wireless Display"
      lower.contains("chromecast") || lower.contains("google cast") || lower.contains("cast") ->
        "Google Cast / Wireless Display"
      lower.contains("hdmi") || lower.contains("displayport") || lower.contains("usb") ->
        "Wired USB-C / HDMI Display"
      lower.contains("wifi") || isWifiOrVirtual -> "Android Screen Sharing / Virtual Display"
      else -> "External Presentation Display"
    }
  }
}
