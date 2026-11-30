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
 * Snapshot of a live connected Cast View destination (external presentation display or
 * virtual display for screen sharing to another app).
 */
data class ConnectedExternalDisplay(
  val displayId: Int,
  val name: String,
  val rawDeviceName: String,
  val widthPx: Int,
  val heightPx: Int,
  val refreshRateHz: Float,
  val isPreferredFullHd: Boolean,
  val preferredModeId: Int?,
  val aspectRatio: Float,
  val connectionTypeLabel: String,
  val isAppScreenSharing: Boolean,
)

/**
 * Pure-Kotlin transform output for rendering a document page in Cast View
 * without stretching or distorting document proportions.
 */
data class ExternalDisplayViewportResult(
  val scale: Float,
  val offsetX: Float,
  val offsetY: Float,
  val baseFitScale: Float,
  val effectiveZoomMultiplier: Float,
  val isZoomSynchronizedWithHost: Boolean,
  val isLockedTo100Percent: Boolean,
  val aspectRatioPreserved: Boolean = true,
)

/**
 * Deterministic lifecycle output state for Greatnotes Cast View.
 */
enum class CastLifecycleOutputState {
  DISCONNECTED,
  LIVE_ACTIVE,
  FROZEN_LOCK_SCREEN,
  SUSPENDED_CLEARED,
  DUPLICATE_SYSTEM_MIRROR,
}

/**
 * Pure-Kotlin lifecycle decision describing how Cast View should behave for any combination of
 * Cast View mode, Lock Screen setting, foreground/background state, editor visibility, rotation,
 * and connection state.
 */
data class CastLifecycleDecision(
  val outputState: CastLifecycleOutputState,
  val isLockScreenAvailable: Boolean,
  val isLockScreenEffective: Boolean,
  val showPresentationSurface: Boolean,
  val showFrozenIndicatorOnRight: Boolean,
  val acceptLiveFrameUpdates: Boolean,
  val clearAndHidePresentationSurface: Boolean,
)

/**
 * Screen-space bounds for the unobtrusive `FROZEN` indicator pill rendered on the right side
 * of the shared display while Lock Screen is active and Greatnotes is backgrounded or outside the editor.
 */
data class FrozenBadgePlacement(
  val leftPx: Float,
  val topPx: Float,
  val rightPx: Float,
  val bottomPx: Float,
) {
  val widthPx: Float get() = rightPx - leftPx
  val heightPx: Float get() = bottomPx - topPx
  val centerX: Float get() = (leftPx + rightPx) * 0.5f
  val centerY: Float get() = (topPx + bottomPx) * 0.5f
}

/**
 * Pure-Kotlin resolution negotiation, aspect-ratio-preserving layout engine,
 * and Lock Screen lifecycle state machine for Greatnotes Cast View.
 *
 * - Preferred default external-display resolution: 1920 x 1080 (Full HD, 16:9).
 * - Gracefully adapts to the receiver's actual supported resolution whenever Full HD is unavailable.
 * - Mode 1 ([ExternalDisplayMode.DEFAULT]): Hides toolbars, synchronizes zoom and canvas position
 *   with the tablet/host device, and shows live editing actions. Lock Screen is available.
 * - Mode 2 ([ExternalDisplayMode.LOCKED]): Locks shared-screen zoom to 100%, hides toolbars,
 *   keeps tablet as control device, and shows live editing actions. Lock Screen is available.
 * - Mode 3 ([ExternalDisplayMode.DUPLICATE]): Mirrors the entire device screen including toolbars.
 *   Lock Screen is NOT available.
 */
object ExternalDisplayEngine {

  const val DEFAULT_PREFERRED_WIDTH: Int = 1920
  const val DEFAULT_PREFERRED_HEIGHT: Int = 1080
  const val DEFAULT_ASPECT_RATIO: Float = 16f / 9f
  const val DEFAULT_MARGIN_FRACTION: Float = 0.03f
  const val APP_SCREEN_SHARING_STATUS_NAME: String = "Screen Sharing to other app"
  const val FROZEN_INDICATOR_LABEL: String = "FROZEN"

  /**
   * Lock Screen is available in Default and Locked modes, and strictly unavailable in Duplicate mode.
   */
  fun isLockScreenAvailable(mode: ExternalDisplayMode): Boolean =
    mode == ExternalDisplayMode.DEFAULT || mode == ExternalDisplayMode.LOCKED

  /**
   * Returns true only when the selected mode supports Lock Screen AND the user has enabled Lock Screen.
   */
  fun isLockScreenEffective(
    mode: ExternalDisplayMode,
    lockScreenEnabled: Boolean,
  ): Boolean = isLockScreenAvailable(mode) && lockScreenEnabled

  /**
   * Computes the deterministic Cast View output state across all mode, Lock Screen, and lifecycle transitions.
   */
  fun resolveLifecycleDecision(
    hasConnectedDestination: Boolean,
    mode: ExternalDisplayMode,
    lockScreenEnabled: Boolean,
    isAppInForeground: Boolean,
    isEditorActive: Boolean,
    isChangingConfigurations: Boolean = false,
    isActivityFinishing: Boolean = false,
    hasRenderedValidFrame: Boolean = true,
  ): CastLifecycleDecision {
    val available = isLockScreenAvailable(mode)
    val effective = isLockScreenEffective(mode, lockScreenEnabled)

    if (!hasConnectedDestination || isActivityFinishing) {
      return CastLifecycleDecision(
        outputState = CastLifecycleOutputState.DISCONNECTED,
        isLockScreenAvailable = available,
        isLockScreenEffective = effective,
        showPresentationSurface = false,
        showFrozenIndicatorOnRight = false,
        acceptLiveFrameUpdates = false,
        clearAndHidePresentationSurface = true,
      )
    }

    if (mode == ExternalDisplayMode.DUPLICATE) {
      return CastLifecycleDecision(
        outputState = CastLifecycleOutputState.DUPLICATE_SYSTEM_MIRROR,
        isLockScreenAvailable = false,
        isLockScreenEffective = false,
        showPresentationSurface = false,
        showFrozenIndicatorOnRight = false,
        acceptLiveFrameUpdates = false,
        clearAndHidePresentationSurface = true,
      )
    }

    // Device rotation / configuration changes keep the active foreground session alive without false suspension
    val effectivelyInForegroundEditor = (isAppInForeground || isChangingConfigurations) && isEditorActive

    if (effectivelyInForegroundEditor) {
      return CastLifecycleDecision(
        outputState = CastLifecycleOutputState.LIVE_ACTIVE,
        isLockScreenAvailable = available,
        isLockScreenEffective = effective,
        showPresentationSurface = true,
        showFrozenIndicatorOnRight = false,
        acceptLiveFrameUpdates = true,
        clearAndHidePresentationSurface = false,
      )
    }

    // App entered background (minimized / switched apps) or user left the editor without closing Greatnotes
    return if (effective && hasRenderedValidFrame) {
      CastLifecycleDecision(
        outputState = CastLifecycleOutputState.FROZEN_LOCK_SCREEN,
        isLockScreenAvailable = available,
        isLockScreenEffective = true,
        showPresentationSurface = true,
        showFrozenIndicatorOnRight = true,
        acceptLiveFrameUpdates = false,
        clearAndHidePresentationSurface = false,
      )
    } else {
      CastLifecycleDecision(
        outputState = CastLifecycleOutputState.SUSPENDED_CLEARED,
        isLockScreenAvailable = available,
        isLockScreenEffective = effective,
        showPresentationSurface = false,
        showFrozenIndicatorOnRight = false,
        acceptLiveFrameUpdates = false,
        clearAndHidePresentationSurface = true,
      )
    }
  }

  /**
   * Computes a small, unobtrusive placement for the `FROZEN` indicator pill on the right side
   * of the shared screen.
   */
  fun computeFrozenIndicatorBounds(
    displayWidthPx: Float,
    displayHeightPx: Float,
    labelWidthPx: Float,
    textHeightPx: Float,
  ): FrozenBadgePlacement {
    val safeW = displayWidthPx.coerceAtLeast(320f)
    val safeH = displayHeightPx.coerceAtLeast(240f)
    val scale = (min(safeW, safeH) / 1080f).coerceIn(0.65f, 1.8f)

    val horizontalPadding = 16f * scale
    val verticalPadding = 8f * scale
    val dotDiameter = 8f * scale
    val dotSpacing = 8f * scale
    val rightMargin = 24f * scale

    val pillWidth = horizontalPadding * 2f + dotDiameter + dotSpacing + labelWidthPx.coerceAtLeast(44f * scale)
    val pillHeight = (textHeightPx + verticalPadding * 2f).coerceAtLeast(30f * scale)

    val right = safeW - rightMargin
    val left = (right - pillWidth).coerceAtLeast(rightMargin)
    // Position unobtrusively on the right side (vertically centered along the right edge)
    val top = (safeH - pillHeight) * 0.5f
    val bottom = top + pillHeight

    return FrozenBadgePlacement(
      leftPx = left,
      topPx = top,
      rightPx = right,
      bottomPx = bottom,
    )
  }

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
   * or infinite whiteboard in Cast View.
   *
   * - [ExternalDisplayMode.DEFAULT]: Synchronized zooming and canvas position with the host tablet.
   * - [ExternalDisplayMode.LOCKED]: Shared-screen zoom locked to exactly 100% (1.0x fit), centered cleanly.
   * - [ExternalDisplayMode.DUPLICATE]: Mirrors entire screen (no separate presentation transform needed).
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
      )
    }

    val marginPx = min(safeDisplayW, safeDisplayH) * DEFAULT_MARGIN_FRACTION
    val availW = (safeDisplayW - marginPx * 2f).coerceAtLeast(1f)
    val availH = (safeDisplayH - marginPx * 2f).coerceAtLeast(1f)
    val baseFitScale = min(availW / safePageW, availH / safePageH)

    return when (mode) {
      ExternalDisplayMode.DEFAULT -> {
        // Mode 1 (Default): Synchronized zooming and canvas position with the tablet/host device.
        val hostFitScale = computeHostFitScale(hostCanvasWidthPx, hostCanvasHeightPx, safePageW, safePageH)
        val rawHostZoom = if (hostFitScale > 0f && hostViewport.scale > 0f) {
          hostViewport.scale / hostFitScale
        } else {
          1.0f
        }
        val effectiveMultiplier = rawHostZoom.coerceIn(0.35f, 6.0f)
        val scale = baseFitScale * effectiveMultiplier

        // Project the host device's viewport center into page coordinates so pan & zoom synchronize seamlessly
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

        val offsetX = (safeDisplayW * 0.5f) - (focalPageX * scale)
        val offsetY = (safeDisplayH * 0.5f) - (focalPageY * scale)

        ExternalDisplayViewportResult(
          scale = scale,
          offsetX = offsetX,
          offsetY = offsetY,
          baseFitScale = baseFitScale,
          effectiveZoomMultiplier = effectiveMultiplier,
          isZoomSynchronizedWithHost = true,
          isLockedTo100Percent = false,
          aspectRatioPreserved = true,
        )
      }

      ExternalDisplayMode.LOCKED,
      ExternalDisplayMode.DUPLICATE,
      -> {
        // Mode 2 (Locked): Lock shared-screen zoom to exactly 100% (1.0x full-page fit), centered without stretching.
        val scale = baseFitScale
        val renderedW = safePageW * scale
        val renderedH = safePageH * scale
        val offsetX = (safeDisplayW - renderedW) * 0.5f
        val offsetY = (safeDisplayH - renderedH) * 0.5f

        ExternalDisplayViewportResult(
          scale = scale,
          offsetX = offsetX,
          offsetY = offsetY,
          baseFitScale = baseFitScale,
          effectiveZoomMultiplier = 1.0f,
          isZoomSynchronizedWithHost = false,
          isLockedTo100Percent = true,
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
  ): ExternalDisplayViewportResult {
    val hostW = hostCanvasWidthPx.coerceAtLeast(1f)
    val hostH = hostCanvasHeightPx.coerceAtLeast(1f)
    val baseFitScale = min(displayWidthPx / hostW, displayHeightPx / hostH).coerceIn(0.25f, 4f)
    val hostScale = hostViewport.scale.coerceAtLeast(0.15f)
    val focalWorldX = ((hostW * 0.5f) - hostViewport.offsetX) / hostScale
    val focalWorldY = ((hostH * 0.5f) - hostViewport.offsetY) / hostScale

    val isLocked = mode == ExternalDisplayMode.LOCKED
    val effectiveMultiplier = if (isLocked) 1.0f else hostScale
    val finalScale = (baseFitScale * effectiveMultiplier).coerceIn(0.15f, 6.0f)

    return ExternalDisplayViewportResult(
      scale = finalScale,
      offsetX = (displayWidthPx * 0.5f) - (focalWorldX * finalScale),
      offsetY = (displayHeightPx * 0.5f) - (focalWorldY * finalScale),
      baseFitScale = baseFitScale,
      effectiveZoomMultiplier = if (isLocked) 1.0f else hostScale,
      isZoomSynchronizedWithHost = !isLocked,
      isLockedTo100Percent = isLocked,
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
   * Determines whether a connected presentation/virtual display represents screen sharing
   * to another app (e.g. MediaProjection / virtual screen-share surface).
   */
  fun isAppScreenShareDestination(
    rawDisplayName: String,
    ownerPackageName: String? = null,
  ): Boolean {
    if (!ownerPackageName.isNullOrBlank()) return true
    val lower = rawDisplayName.lowercase()
    // Hardware/TV receivers (HDMI, DisplayPort, Miracast, Chromecast) are external displays;
    // virtual/app capture surfaces are screen-sharing to another app.
    if (lower.contains("hdmi") || lower.contains("displayport") || lower.contains("miracast") ||
      lower.contains("chromecast") || lower.contains("google cast") || lower.contains("smart view")
    ) {
      return false
    }
    return lower.contains("screen") ||
      lower.contains("share") ||
      lower.contains("virtual") ||
      lower.contains("projection") ||
      lower.contains("capture") ||
      lower.contains("meet") ||
      lower.contains("zoom") ||
      lower.contains("teams") ||
      lower.contains("discord") ||
      lower.contains("webex") ||
      lower.contains("recorder")
  }

  /**
   * Formats the display status name shown in Cast View:
   * When sharing to another app, returns exact string `"Screen Sharing to other app"`.
   * Otherwise returns the external display's name.
   */
  fun formatDestinationDisplayName(
    rawDisplayName: String,
    isAppScreenSharing: Boolean,
    displayId: Int = 1,
  ): String {
    if (isAppScreenSharing) {
      return APP_SCREEN_SHARING_STATUS_NAME
    }
    return rawDisplayName.trim().ifEmpty { "External Display #$displayId" }
  }

  /**
   * Produces an honest, user-readable connection label based on Android display metadata.
   */
  fun classifyConnectionType(
    displayName: String,
    isAppScreenSharing: Boolean,
  ): String {
    if (isAppScreenSharing) {
      return APP_SCREEN_SHARING_STATUS_NAME
    }
    val lower = displayName.lowercase()
    return when {
      lower.contains("miracast") || lower.contains("wfd") || lower.contains("smart view") ->
        "Miracast Wireless Display"
      lower.contains("chromecast") || lower.contains("google cast") || lower.contains("cast") ->
        "Google Cast / Wireless Display"
      lower.contains("hdmi") || lower.contains("displayport") || lower.contains("usb") ->
        "Wired USB-C / HDMI Display"
      else -> "External Display"
    }
  }
}
