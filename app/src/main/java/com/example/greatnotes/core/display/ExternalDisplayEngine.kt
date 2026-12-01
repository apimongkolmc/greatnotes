package com.example.greatnotes.core.display

import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.ViewportState
import com.example.greatnotes.core.rendering.PageLayoutMode
import com.example.greatnotes.core.rendering.PageNavigationEngine
import com.example.greatnotes.core.rendering.SinglePageHorizontalMetrics
import com.example.greatnotes.core.rendering.SinglePageSwipeTransitionEngine
import com.example.greatnotes.core.rendering.ViewportController
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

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
  val zoomPercent: Int = 100,
  val pageLayoutMode: PageLayoutMode = PageLayoutMode.SINGLE_PAGE,
  val singlePageMetrics: SinglePageHorizontalMetrics? = null,
)

/**
 * Deterministic lifecycle output state for Greatnotes Cast View.
 */
enum class CastLifecycleOutputState {
  DISCONNECTED,
  LIVE_ACTIVE,
  FROZEN_LOCK_SCREEN,
  PRIVACY_SCREEN,
  SUSPENDED_CLEARED,
  DUPLICATE_SYSTEM_MIRROR,
}

/**
 * Pure-Kotlin lifecycle decision describing how Cast View should behave for any combination of
 * Cast View mode, Lock Screen setting, Privacy Mode, foreground/background state, editor visibility,
 * rotation, and connection state.
 */
data class CastLifecycleDecision(
  val outputState: CastLifecycleOutputState,
  val isLockScreenAvailable: Boolean,
  val isLockScreenEffective: Boolean,
  val showPresentationSurface: Boolean,
  val showFrozenIndicatorOnRight: Boolean,
  val acceptLiveFrameUpdates: Boolean,
  val clearAndHidePresentationSurface: Boolean,
  val isPrivacyModeActive: Boolean = false,
)

/**
 * Phase of the Cast View frame-freezing operation:
 * - [NONE]: Normal live casting or no freezing operation active (`"Freezing"` indicator hidden).
 * - [FREEZING_IN_PROGRESS]: Casted output is capturing and freezing the last frame; displays `"Freezing"` in the bottom-right corner.
 * - [FROZEN_COMPLETED]: Immutable frozen frame is held static on the shared display while Greatnotes is minimized or outside the editor;
 *   keeps `"Freezing"` continuously visible in the bottom-right corner until Greatnotes returns to the foreground editor.
 * - [FAILED_OR_INTERRUPTED]: Freezing failed or was interrupted; `"Freezing"` indicator is hidden without falsely indicating completion.
 */
enum class CastFreezingPhase {
  NONE,
  FREEZING_IN_PROGRESS,
  FROZEN_COMPLETED,
  FAILED_OR_INTERRUPTED,
}

/**
 * Independent landscape output stage geometry for Cast View:
 * Ensures the casted output is always rendered in a landscape coordinate stage (`outputWidthPx >= outputHeightPx`),
 * even if the host device later rotates back to portrait after temporary orientation lock release
 * or if a virtual display reports portrait dimensions.
 */
data class CastLandscapeViewport(
  val rawSurfaceWidthPx: Float,
  val rawSurfaceHeightPx: Float,
  val stageLeftPx: Float,
  val stageTopPx: Float,
  val outputWidthPx: Float,
  val outputHeightPx: Float,
  val isHostEditorPortrait: Boolean,
  val isOutputLandscape: Boolean,
)

/**
 * Screen-space bounds and typography metrics for the bottom-right `"Freezing"` indicator
 * rendered while the casted output is undergoing the freezing process.
 * Designed to remain crisp and readable at 480p (`854 × 480`) as well as 720p/1080p/4K.
 */
data class FreezingIndicatorPlacement(
  val leftPx: Float,
  val topPx: Float,
  val rightPx: Float,
  val bottomPx: Float,
  val rightGapPx: Float,
  val bottomGapPx: Float,
  val fontSizePx: Float,
) {
  val widthPx: Float get() = rightPx - leftPx
  val heightPx: Float get() = bottomPx - topPx
  val centerX: Float get() = (leftPx + rightPx) * 0.5f
  val centerY: Float get() = (topPx + bottomPx) * 0.5f
}

/**
 * Screen-space bounds for the unobtrusive indicator pill on the shared display.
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
 * Pure-Kotlin resolution negotiation, independent landscape output engine, aspect-ratio-preserving layout engine,
 * and Lock Screen / Freezing lifecycle state machine for Greatnotes Cast View.
 *
 * - Independent Landscape Output:
 *   - Shared display output always renders in landscape (`outputWidthPx >= outputHeightPx`), preferring 1920 x 1080 (16:9).
 *   - Editor portrait-to-landscape transition in Default & Locked modes is coordinated separately by [CastOrientationTransitionEngine].
 * - Freezing Indicator:
 *   - Displays `"Freezing"` in the bottom-right corner with a small pixel gap from the right and bottom edges
 *     for the entire duration Lock Screen is actively freezing/holding the shared screen, readable at 480p (`854 × 480`),
 *     and removes `"Freezing"` when returning to the foreground editor (or on failure/disconnection/disable).
 */
object ExternalDisplayEngine {

  const val DEFAULT_PREFERRED_WIDTH: Int = 1920
  const val DEFAULT_PREFERRED_HEIGHT: Int = 1080
  const val DEFAULT_ASPECT_RATIO: Float = 16f / 9f
  const val DEFAULT_MARGIN_FRACTION: Float = 0.03f
  const val APP_SCREEN_SHARING_STATUS_NAME: String = "Screen Sharing to other app"
  const val FREEZING_INDICATOR_LABEL: String = "Freezing"
  const val FROZEN_INDICATOR_LABEL: String = "FROZEN"
  const val FREEZING_INDICATOR_MIN_VISIBLE_MS: Long = 1000L
  const val REFERENCE_480P_WIDTH: Int = 854
  const val REFERENCE_480P_HEIGHT: Int = 480

  /**
   * Lock Screen is available in Default and Locked modes, and strictly unavailable in Duplicate mode.
   */
  fun isLockScreenAvailable(mode: ExternalDisplayMode): Boolean =
    mode == ExternalDisplayMode.DEFAULT || mode == ExternalDisplayMode.LOCKED

  /**
   * Privacy Mode is available in ALL three Cast View modes: Default, Locked, and Duplicate.
   */
  fun isPrivacyModeAvailable(mode: ExternalDisplayMode): Boolean =
    mode == ExternalDisplayMode.DEFAULT ||
      mode == ExternalDisplayMode.LOCKED ||
      mode == ExternalDisplayMode.DUPLICATE

  /**
   * Returns true only when the selected mode supports Lock Screen AND the user has enabled Lock Screen.
   */
  fun isLockScreenEffective(
    mode: ExternalDisplayMode,
    lockScreenEnabled: Boolean,
  ): Boolean = isLockScreenAvailable(mode) && lockScreenEnabled

  /**
   * Resolves the output stage geometry for Cast View:
   * - When [horizontalCastingEnabled] is `false` (default): Cast View adapts naturally to BOTH
   *   **portrait and landscape** displays using the receiver's full dimensions without forcing a
   *   landscape-only letterbox.
   * - When [horizontalCastingEnabled] is `true`: keeps a horizontal 16:9 landscape stage even if
   *   a virtual surface reports portrait dimensions.
   */
  fun resolveCastOutputViewport(
    rawSurfaceWidthPx: Float,
    rawSurfaceHeightPx: Float,
    hostCanvasWidthPx: Float = 0f,
    hostCanvasHeightPx: Float = 0f,
    horizontalCastingEnabled: Boolean = false,
  ): CastLandscapeViewport {
    val safeRawW = rawSurfaceWidthPx.coerceAtLeast(1f)
    val safeRawH = rawSurfaceHeightPx.coerceAtLeast(1f)
    val isHostPortrait = hostCanvasHeightPx >= hostCanvasWidthPx

    if (!horizontalCastingEnabled || safeRawW >= safeRawH) {
      return CastLandscapeViewport(
        rawSurfaceWidthPx = safeRawW,
        rawSurfaceHeightPx = safeRawH,
        stageLeftPx = 0f,
        stageTopPx = 0f,
        outputWidthPx = safeRawW,
        outputHeightPx = safeRawH,
        isHostEditorPortrait = isHostPortrait,
        isOutputLandscape = safeRawW >= safeRawH,
      )
    }

    // Horizontal Casting enabled on a portrait virtual surface: fit a centered 16:9 landscape stage
    val stageW = safeRawW
    val stageH = (safeRawW / DEFAULT_ASPECT_RATIO).coerceIn(1f, safeRawH)
    val stageTop = (safeRawH - stageH) * 0.5f
    return CastLandscapeViewport(
      rawSurfaceWidthPx = safeRawW,
      rawSurfaceHeightPx = safeRawH,
      stageLeftPx = 0f,
      stageTopPx = stageTop,
      outputWidthPx = stageW,
      outputHeightPx = stageH,
      isHostEditorPortrait = isHostPortrait,
      isOutputLandscape = stageW >= stageH,
    )
  }

  /**
   * Compatibility helper resolving a landscape-constrained output stage (equivalent to
   * [resolveCastOutputViewport] with `horizontalCastingEnabled = true`).
   */
  fun resolveLandscapeOutputViewport(
    rawSurfaceWidthPx: Float,
    rawSurfaceHeightPx: Float,
    hostCanvasWidthPx: Float = 0f,
    hostCanvasHeightPx: Float = 0f,
  ): CastLandscapeViewport = resolveCastOutputViewport(
    rawSurfaceWidthPx = rawSurfaceWidthPx,
    rawSurfaceHeightPx = rawSurfaceHeightPx,
    hostCanvasWidthPx = hostCanvasWidthPx,
    hostCanvasHeightPx = hostCanvasHeightPx,
    horizontalCastingEnabled = true,
  )

  /**
   * Returns true for the entire time Lock Screen is freezing or holding a frozen frame on the shared display
   * ([CastFreezingPhase.FREEZING_IN_PROGRESS] and [CastFreezingPhase.FROZEN_COMPLETED]), preventing the
   * indicator from blinking briefly and disappearing while the shared screen is still frozen.
   * Returns false when live rendering resumes ([CastFreezingPhase.NONE]) or if freezing failed/was interrupted
   * ([CastFreezingPhase.FAILED_OR_INTERRUPTED]).
   */
  fun shouldShowFreezingIndicator(phase: CastFreezingPhase): Boolean =
    phase == CastFreezingPhase.FREEZING_IN_PROGRESS || phase == CastFreezingPhase.FROZEN_COMPLETED

  /**
   * Computes how many milliseconds remain before the active freezing operation may remove the
   * `"Freezing"` indicator, guaranteeing the indicator never blinks away in ~0.1s during an
   * Android `ON_PAUSE` -> `ON_STOP` transition while still completing promptly once captured.
   */
  fun computeRemainingFreezingDelayMs(
    startedAtMs: Long,
    nowMs: Long,
    minVisibleDurationMs: Long = FREEZING_INDICATOR_MIN_VISIBLE_MS,
  ): Long {
    if (minVisibleDurationMs <= 0L) return 0L
    val elapsedMs = (nowMs - startedAtMs).coerceAtLeast(0L)
    return (minVisibleDurationMs - elapsedMs).coerceAtLeast(0L)
  }

  /**
   * Computes the bottom-right placement and 480p-readable font size for the `"Freezing"` indicator.
   *
   * - Positioned in the **bottom-right corner** of the casted output.
   * - Leaves a small pixel gap from the right edge and a small pixel gap from the bottom edge
   *   (`10px` at 480p `854 × 480`, scaling gently for higher resolutions).
   * - Maintains clear legibility at 480p (`14px` bold text at `854 × 480`) with compact padding
   *   so it does not obscure notebook content.
   */
  fun computeFreezingIndicatorBounds(
    displayWidthPx: Float,
    displayHeightPx: Float,
    measuredLabelWidthPx: Float = 0f,
    measuredTextHeightPx: Float = 0f,
  ): FreezingIndicatorPlacement {
    val safeW = displayWidthPx.coerceAtLeast(320f)
    val safeH = displayHeightPx.coerceAtLeast(240f)
    val shortEdge = min(safeW, safeH)
    // Scale relative to 480p (shortEdge = 480px -> scale = 1.0f)
    val scaleFrom480p = (shortEdge / REFERENCE_480P_HEIGHT.toFloat()).coerceIn(0.85f, 2.25f)

    val fontSizePx = (14.5f * scaleFrom480p).coerceAtLeast(12.5f)
    val rightGapPx = (12f * scaleFrom480p).coerceIn(8f, 26f)
    val bottomGapPx = (12f * scaleFrom480p).coerceIn(8f, 26f)
    val horizontalPadPx = (12f * scaleFrom480p).coerceAtLeast(9f)
    val verticalPadPx = (6.5f * scaleFrom480p).coerceAtLeast(5f)
    val iconAllowancePx = (18f * scaleFrom480p).coerceAtLeast(14f)

    val effectiveLabelWidth = if (measuredLabelWidthPx > 0f) {
      measuredLabelWidthPx
    } else {
      FREEZING_INDICATOR_LABEL.length * fontSizePx * 0.58f
    }
    val effectiveTextHeight = if (measuredTextHeightPx > 0f) {
      measuredTextHeightPx
    } else {
      fontSizePx * 1.2f
    }

    val pillWidth = (effectiveLabelWidth + iconAllowancePx + horizontalPadPx * 2f).coerceAtLeast(86f * scaleFrom480p)
    val pillHeight = (effectiveTextHeight + verticalPadPx * 2f).coerceAtLeast(28f * scaleFrom480p)

    val right = safeW - rightGapPx
    val left = (right - pillWidth).coerceAtLeast(rightGapPx)
    val bottom = safeH - bottomGapPx
    val top = (bottom - pillHeight).coerceAtLeast(bottomGapPx)

    return FreezingIndicatorPlacement(
      leftPx = left,
      topPx = top,
      rightPx = right,
      bottomPx = bottom,
      rightGapPx = rightGapPx,
      bottomGapPx = bottomGapPx,
      fontSizePx = fontSizePx,
    )
  }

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
    freezingPhase: CastFreezingPhase = CastFreezingPhase.FROZEN_COMPLETED,
    privacyModeEnabled: Boolean = false,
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
        isPrivacyModeActive = false,
      )
    }

    // Privacy Mode takes strict priority over ALL modes (Default, Locked, Duplicate) and over
    // Lock Screen — never display frozen notebook frames or live notes while Privacy Mode is ON.
    if (privacyModeEnabled && isPrivacyModeAvailable(mode)) {
      return CastLifecycleDecision(
        outputState = CastLifecycleOutputState.PRIVACY_SCREEN,
        isLockScreenAvailable = available,
        isLockScreenEffective = false,
        showPresentationSurface = true,
        showFrozenIndicatorOnRight = false,
        acceptLiveFrameUpdates = false,
        clearAndHidePresentationSurface = false,
        isPrivacyModeActive = true,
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
        isPrivacyModeActive = false,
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
    val canHoldFrozenFrame = effective && hasRenderedValidFrame &&
      freezingPhase != CastFreezingPhase.FAILED_OR_INTERRUPTED
    return if (canHoldFrozenFrame) {
      CastLifecycleDecision(
        outputState = CastLifecycleOutputState.FROZEN_LOCK_SCREEN,
        isLockScreenAvailable = available,
        isLockScreenEffective = true,
        showPresentationSurface = true,
        // Show indicator while freezing is in progress; remove once freezing has completed
        showFrozenIndicatorOnRight = shouldShowFreezingIndicator(freezingPhase),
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
   * Backwards-compatible placement wrapper delegating to [computeFreezingIndicatorBounds]
   * in the bottom-right corner with a small pixel gap from the right and bottom edges.
   */
  fun computeFrozenIndicatorBounds(
    displayWidthPx: Float,
    displayHeightPx: Float,
    labelWidthPx: Float,
    textHeightPx: Float,
  ): FrozenBadgePlacement {
    val placement = computeFreezingIndicatorBounds(
      displayWidthPx = displayWidthPx,
      displayHeightPx = displayHeightPx,
      measuredLabelWidthPx = labelWidthPx,
      measuredTextHeightPx = textHeightPx,
    )
    return FrozenBadgePlacement(
      leftPx = placement.leftPx,
      topPx = placement.topPx,
      rightPx = placement.rightPx,
      bottomPx = placement.bottomPx,
    )
  }

  /**
   * Selects the best supported receiver display mode:
   * - When [preferLandscape] is `true` (Horizontal Casting): prefers landscape 1920×1080 modes.
   * - When [preferLandscape] is `false` (default portrait/landscape casting): respects the
   *   receiver's natural orientation while preferring crisp Full HD / highest available resolution.
   */
  fun selectPreferredDisplayMode(
    candidates: List<DisplayModeCandidate>,
    preferLandscape: Boolean = false,
  ): DisplayModeCandidate? {
    val valid = candidates.filter { it.widthPx > 0 && it.heightPx > 0 }
    if (valid.isEmpty()) return null
    val pool = if (preferLandscape) {
      valid.filter { it.widthPx >= it.heightPx }.ifEmpty { valid }
    } else {
      valid
    }

    // 1. Exact 1920x1080 Full HD match (or 1080x1920 when portrait display without forced landscape)
    val fullHdMatches = pool.filter {
      (it.widthPx == DEFAULT_PREFERRED_WIDTH && it.heightPx == DEFAULT_PREFERRED_HEIGHT) ||
        (!preferLandscape && it.widthPx == DEFAULT_PREFERRED_HEIGHT && it.heightPx == DEFAULT_PREFERRED_WIDTH)
    }
    if (fullHdMatches.isNotEmpty()) {
      return fullHdMatches.minWith(
        compareBy<DisplayModeCandidate> { abs(it.refreshRateHz - 60f) }
          .thenByDescending { it.refreshRateHz },
      )
    }

    // 2. Closest 16:9 (or 9:16 when not forcing landscape) mode to Full HD pixel count
    val targetPixels = DEFAULT_PREFERRED_WIDTH.toLong() * DEFAULT_PREFERRED_HEIGHT.toLong()
    val widescreenMatches = pool.filter {
      abs(it.aspectRatio - DEFAULT_ASPECT_RATIO) <= 0.04f ||
        (!preferLandscape && abs(it.aspectRatio - (1f / DEFAULT_ASPECT_RATIO)) <= 0.04f)
    }
    if (widescreenMatches.isNotEmpty()) {
      return widescreenMatches.minWith(
        compareBy<DisplayModeCandidate> { abs(it.pixelCount - targetPixels) }
          .thenBy { abs(it.refreshRateHz - 60f) },
      )
    }

    // 3. Adapt cleanly to highest available resolution
    return pool.maxWith(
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
    singlePageTransitionProgress: Float = 0f,
    prevPageWidthPt: Float = pageWidthPt,
    prevPageHeightPt: Float = pageHeightPt,
    nextPageWidthPt: Float = pageWidthPt,
    nextPageHeightPt: Float = pageHeightPt,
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
        // Mode 1 (Default): Synchronized zooming, canvas position, smooth horizontal swipe transitions,
        // and zoom-dependent page layout with host device:
        // - <= 100% zoom -> SINGLE_PAGE (active page centered; slides smoothly with host swipe progress)
        // - >= 101% zoom -> CONTINUOUS_HORIZONTAL (continuous horizontal pages synchronized with host focus)
        val hostFitScale = computeHostFitScale(hostCanvasWidthPx, hostCanvasHeightPx, safePageW, safePageH)
        val rawHostZoom = if (hostFitScale > 0f && hostViewport.scale > 0f) {
          hostViewport.scale / hostFitScale
        } else {
          1.0f
        }
        val effectiveMultiplier = rawHostZoom.coerceIn(0.35f, 6.0f)
        val zoomPercent = (effectiveMultiplier * 100f).roundToInt().coerceIn(15, 600)
        val pageLayoutMode = PageNavigationEngine.resolvePageLayoutMode(zoomPercent)
        val scale = baseFitScale * effectiveMultiplier

        val singleMetrics = if (pageLayoutMode == PageLayoutMode.SINGLE_PAGE) {
          SinglePageSwipeTransitionEngine.computeMetrics(
            viewWidthPx = safeDisplayW,
            viewHeightPx = safeDisplayH,
            scale = scale,
            activeWidthPt = safePageW,
            activeHeightPt = safePageH,
            prevWidthPt = prevPageWidthPt,
            prevHeightPt = prevPageHeightPt,
            nextWidthPt = nextPageWidthPt,
            nextHeightPt = nextPageHeightPt,
          )
        } else null

        val (offsetX, offsetY) = if (pageLayoutMode == PageLayoutMode.SINGLE_PAGE && singleMetrics != null) {
          val swipeShiftPx = SinglePageSwipeTransitionEngine.denormalizeProgressToOffsetPx(
            normalizedProgress = singlePageTransitionProgress,
            metrics = singleMetrics,
          )
          (singleMetrics.activeCenteredX + swipeShiftPx) to singleMetrics.activeCenteredY
        } else {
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
          ((safeDisplayW * 0.5f) - (focalPageX * scale)) to ((safeDisplayH * 0.5f) - (focalPageY * scale))
        }

        ExternalDisplayViewportResult(
          scale = scale,
          offsetX = offsetX,
          offsetY = offsetY,
          baseFitScale = baseFitScale,
          effectiveZoomMultiplier = effectiveMultiplier,
          isZoomSynchronizedWithHost = true,
          isLockedTo100Percent = false,
          aspectRatioPreserved = true,
          zoomPercent = zoomPercent,
          pageLayoutMode = pageLayoutMode,
          singlePageMetrics = singleMetrics,
        )
      }

      ExternalDisplayMode.LOCKED,
      ExternalDisplayMode.DUPLICATE,
      -> {
        // Mode 2 (Locked): Lock shared-screen zoom to exactly 100% (1.0x full-page fit),
        // ALWAYS using Single Page Mode centered without stretching, while syncing smooth horizontal turns.
        val scale = baseFitScale
        val singleMetrics = SinglePageSwipeTransitionEngine.computeMetrics(
          viewWidthPx = safeDisplayW,
          viewHeightPx = safeDisplayH,
          scale = scale,
          activeWidthPt = safePageW,
          activeHeightPt = safePageH,
          prevWidthPt = prevPageWidthPt,
          prevHeightPt = prevPageHeightPt,
          nextWidthPt = nextPageWidthPt,
          nextHeightPt = nextPageHeightPt,
        )
        val swipeShiftPx = SinglePageSwipeTransitionEngine.denormalizeProgressToOffsetPx(
          normalizedProgress = singlePageTransitionProgress,
          metrics = singleMetrics,
        )
        val offsetX = singleMetrics.activeCenteredX + swipeShiftPx
        val offsetY = singleMetrics.activeCenteredY

        ExternalDisplayViewportResult(
          scale = scale,
          offsetX = offsetX,
          offsetY = offsetY,
          baseFitScale = baseFitScale,
          effectiveZoomMultiplier = 1.0f,
          isZoomSynchronizedWithHost = false,
          isLockedTo100Percent = true,
          aspectRatioPreserved = true,
          zoomPercent = 100,
          pageLayoutMode = PageLayoutMode.SINGLE_PAGE,
          singlePageMetrics = singleMetrics,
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
    return ViewportController.computeFitScale(
      viewWidthPx = hostCanvasWidthPx,
      viewHeightPx = hostCanvasHeightPx,
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
    )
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
