package com.example.greatnotes.core.rendering

import com.example.greatnotes.core.model.ViewportState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Geometric layout metrics for smooth, connected horizontal page transitions in Single Page Mode
 * (`<= 100%` zoom).
 *
 * Guarantees:
 * - At rest (`swipeOffsetPx == 0f`), ONLY the centered active page is visible; adjacent pages sit
 *   strictly outside the viewport with zero pop-in.
 * - During a swipe or animation (`swipeOffsetPx != 0f`), the outgoing page and incoming page move
 *   together continuously along the horizontal axis with consistent spacing and unchanged scale.
 * - At completion (`swipeOffsetPx == -forwardStridePx` or `+backwardStridePx`), the incoming page
 *   lands on the EXACT resting centered coordinate (`0.0px` jump / zero snap).
 */
data class SinglePageHorizontalMetrics(
  val activeCenteredX: Float,
  val activeCenteredY: Float,
  val forwardStridePx: Float,
  val backwardStridePx: Float,
  val prevBaseLeftX: Float,
  val prevCenteredY: Float,
  val nextBaseLeftX: Float,
  val nextCenteredY: Float,
  val gapPx: Float,
)

/**
 * Decision produced when a user releases a Single Page Mode swipe gesture.
 *
 * @property targetDelta `+1` to advance to next page, `-1` to go to previous page, `0` to smoothly return to active page.
 * @property targetOffsetPx Exact horizontal offset (`-forwardStridePx`, `+backwardStridePx`, or `0f`) to animate toward.
 * @property durationMs Velocity- and distance-adapted smooth easing duration in milliseconds.
 */
data class SinglePageSwipeDecision(
  val targetDelta: Int,
  val targetOffsetPx: Float,
  val durationMs: Long,
) {
  val isCommitNavigation: Boolean
    get() = targetDelta != 0
}

/**
 * Pure-Kotlin deterministic physics & layout engine for smooth, gesture-driven horizontal page
 * swiping in Single Page Mode (`<= 100%` zoom) — shared by both [GreatnotesCanvasView] and
 * Cast View (`ExternalDisplayEngine` / `GreatnotesPresentationDialog`).
 */
object SinglePageSwipeTransitionEngine {

  /** Minimum horizontal gap in pixels between adjacent pages during a slide transition. */
  const val MIN_TRANSITION_GAP_PX = 24f

  /** Minimum drag in dp before a release can trigger navigation (prevents accidental taps/micro-drags). */
  const val MIN_ACCIDENTAL_DRAG_GUARD_DP = 12f

  /** Minimum drag in dp required alongside a high-velocity flick to commit navigation. */
  const val MIN_FLICK_DISTANCE_DP = 18f

  /** Maximum distance threshold in dp to commit a slow deliberate drag. */
  const val MAX_DISTANCE_COMMIT_THRESHOLD_DP = 112f

  /** Fraction of horizontal stride required to commit a slow drag when below [MAX_DISTANCE_COMMIT_THRESHOLD_DP]. */
  const val STRIDE_COMMIT_FRACTION = 0.24f

  /** Minimum horizontal release velocity in dp/sec that qualifies as an intentional flick. */
  const val FLICK_VELOCITY_THRESHOLD_DP_PER_SEC = 420f

  /** Animation duration bounds (ms) for smooth, responsive, non-sluggish page transitions. */
  const val MIN_COMMIT_DURATION_MS = 160L
  const val MAX_COMMIT_DURATION_MS = 290L
  const val MIN_CANCEL_DURATION_MS = 140L
  const val MAX_CANCEL_DURATION_MS = 230L
  const val PROGRAMMATIC_TURN_DURATION_MS = 240L

  /** Boundary resistance factors when no adjacent page exists in the drag direction. */
  const val FIRST_PAGE_RESISTANCE = 0.25f
  const val LAST_PAGE_RESISTANCE = 0.35f

  /**
   * Computes exact horizontal coordinates and forward/backward strides for the active, previous,
   * and next pages so transitions are completely pop-free at rest and land with `0.0px` snap.
   */
  fun computeMetrics(
    viewWidthPx: Float,
    viewHeightPx: Float,
    scale: Float,
    activeWidthPt: Float,
    activeHeightPt: Float,
    prevWidthPt: Float = activeWidthPt,
    prevHeightPt: Float = activeHeightPt,
    nextWidthPt: Float = activeWidthPt,
    nextHeightPt: Float = activeHeightPt,
  ): SinglePageHorizontalMetrics {
    val safeViewW = viewWidthPx.coerceAtLeast(1f)
    val safeViewH = viewHeightPx.coerceAtLeast(1f)
    val safeScale = scale.coerceAtLeast(0.15f)
    val activeScaledW = activeWidthPt.coerceAtLeast(1f) * safeScale
    val activeScaledH = activeHeightPt.coerceAtLeast(1f) * safeScale
    val prevScaledW = prevWidthPt.coerceAtLeast(1f) * safeScale
    val prevScaledH = prevHeightPt.coerceAtLeast(1f) * safeScale
    val nextScaledW = nextWidthPt.coerceAtLeast(1f) * safeScale
    val nextScaledH = nextHeightPt.coerceAtLeast(1f) * safeScale

    val activeCenteredX = (safeViewW - activeScaledW) * 0.5f
    val activeCenteredY = (safeViewH - activeScaledH) * 0.5f
    val prevCenteredX = (safeViewW - prevScaledW) * 0.5f
    val prevCenteredY = (safeViewH - prevScaledH) * 0.5f
    val nextCenteredX = (safeViewW - nextScaledW) * 0.5f
    val nextCenteredY = (safeViewH - nextScaledH) * 0.5f

    val gapPx = max(PageNavigationEngine.PAGE_GAP_PT * safeScale, MIN_TRANSITION_GAP_PX)

    // Forward stride: next page sits strictly off-screen right at rest AND clear of active page,
    // and lands at EXACTLY nextCenteredX when swipeOffsetPx == -forwardStridePx.
    val nextOffscreenRight = (safeViewW - nextCenteredX) + gapPx
    val nextClearOfActive = (activeCenteredX + activeScaledW + gapPx) - nextCenteredX
    val forwardStridePx = max(nextOffscreenRight, nextClearOfActive).coerceAtLeast(1f)

    // Backward stride: prev page sits strictly off-screen left at rest AND clear of active page,
    // and lands at EXACTLY prevCenteredX when swipeOffsetPx == +backwardStridePx.
    val prevOffscreenLeft = (prevCenteredX + prevScaledW) + gapPx
    val prevClearOfActive = (prevCenteredX + prevScaledW + gapPx) - activeCenteredX
    val backwardStridePx = max(prevOffscreenLeft, prevClearOfActive).coerceAtLeast(1f)

    return SinglePageHorizontalMetrics(
      activeCenteredX = activeCenteredX,
      activeCenteredY = activeCenteredY,
      forwardStridePx = forwardStridePx,
      backwardStridePx = backwardStridePx,
      prevBaseLeftX = prevCenteredX - backwardStridePx,
      prevCenteredY = prevCenteredY,
      nextBaseLeftX = nextCenteredX + forwardStridePx,
      nextCenteredY = nextCenteredY,
      gapPx = gapPx,
    )
  }

  /**
   * Applies an incremental horizontal finger movement [dxPx] in Single Page Mode.
   *
   * - Tracks the finger **1:1** (`1.0f`) whenever an existing neighbor page lies in the drag direction.
   * - Applies gentle rubber-band resistance ONLY at notebook boundaries (Page 1 dragging right or
   *   Final Page dragging left) so edge-drag page creation works cleanly without accidental triggers.
   */
  fun applyFingerDragDelta(
    currentSwipeOffsetPx: Float,
    dxPx: Float,
    activePageIndex: Int,
    totalPageCount: Int,
    metrics: SinglePageHorizontalMetrics,
  ): Float {
    val hasPrev = activePageIndex > 0
    val hasNext = activePageIndex < totalPageCount - 1
    val candidate = currentSwipeOffsetPx + dxPx

    val damping = when {
      !hasPrev && candidate > 0f && dxPx > 0f -> FIRST_PAGE_RESISTANCE
      !hasNext && candidate < 0f && dxPx < 0f -> LAST_PAGE_RESISTANCE
      else -> 1.0f
    }

    val minOffset = if (hasNext) -metrics.forwardStridePx else -PageNavigationEngine.MAX_END_OVERSCROLL_PX
    val maxOffset = if (hasPrev) metrics.backwardStridePx else PageNavigationEngine.MAX_START_OVERSCROLL_PX

    return (currentSwipeOffsetPx + dxPx * damping).coerceIn(minOffset, maxOffset)
  }

  /**
   * Converts a raw horizontal swipe offset in pixels into normalized progress in `[-1f, +1f]`:
   * - `-1f`: completely transitioned to next page
   * - `0f`: centered on active page
   * - `+1f`: completely transitioned to previous page
   *
   * Used to synchronize Cast View Default (and Locked) seamlessly regardless of resolution differences.
   */
  fun normalizeProgress(
    swipeOffsetPx: Float,
    metrics: SinglePageHorizontalMetrics,
  ): Float {
    if (abs(swipeOffsetPx) < 0.25f) return 0f
    return if (swipeOffsetPx < 0f) {
      (swipeOffsetPx / metrics.forwardStridePx).coerceIn(-1f, 0f)
    } else {
      (swipeOffsetPx / metrics.backwardStridePx).coerceIn(0f, 1f)
    }
  }

  /**
   * Converts a normalized progress value (`[-1f, +1f]`) back into screen pixels on any target surface
   * (such as a 1920×1080 Cast View external presentation stage).
   */
  fun denormalizeProgressToOffsetPx(
    normalizedProgress: Float,
    metrics: SinglePageHorizontalMetrics,
  ): Float {
    val clamped = normalizedProgress.coerceIn(-1f, 1f)
    if (abs(clamped) < 0.0005f) return 0f
    return if (clamped < 0f) {
      clamped * metrics.forwardStridePx
    } else {
      clamped * metrics.backwardStridePx
    }
  }

  /**
   * Evaluates gesture release using BOTH drag distance and horizontal finger velocity.
   *
   * - Small movements below [MIN_ACCIDENTAL_DRAG_GUARD_DP] always cancel cleanly back to `0f`.
   * - Never navigates outside `0 until totalPageCount` (never creates a new page).
   * - If confirmed, targets exact `-forwardStridePx` (`+1`) or `+backwardStridePx` (`-1`).
   * - If insufficient, targets `0f` (`0`) to smoothly glide back to the active page.
   */
  fun decideSwipeReleaseOutcome(
    swipeOffsetPx: Float,
    velocityXPxPerSec: Float,
    totalDyPx: Float,
    activePageIndex: Int,
    totalPageCount: Int,
    metrics: SinglePageHorizontalMetrics,
    density: Float,
  ): SinglePageSwipeDecision {
    val safeDensity = density.coerceIn(1f, 3.5f)
    val hasPrev = activePageIndex > 0
    val hasNext = activePageIndex < totalPageCount - 1

    val minGuardPx = MIN_ACCIDENTAL_DRAG_GUARD_DP * safeDensity
    val minFlickDistPx = MIN_FLICK_DISTANCE_DP * safeDensity
    val velocityThresholdPxPerSec = FLICK_VELOCITY_THRESHOLD_DP_PER_SEC * safeDensity

    val absOffset = abs(swipeOffsetPx)
    // Guard against accidental micro-movements or predominantly vertical drags (e.g., bottom edge drag)
    val isPredominantlyVertical = abs(totalDyPx) > absOffset * 1.4f && absOffset < metrics.forwardStridePx * 0.25f

    if (absOffset < minGuardPx || isPredominantlyVertical || totalPageCount <= 1) {
      return SinglePageSwipeDecision(
        targetDelta = 0,
        targetOffsetPx = 0f,
        durationMs = computeCancelDurationMs(absOffset, max(metrics.forwardStridePx, metrics.backwardStridePx)),
      )
    }

    // Swiping left -> Next page (+1)
    if (swipeOffsetPx < 0f && hasNext) {
      val distanceThreshold = min(metrics.forwardStridePx * STRIDE_COMMIT_FRACTION, MAX_DISTANCE_COMMIT_THRESHOLD_DP * safeDensity)
      val passedDistance = absOffset >= distanceThreshold
      val passedFlick = velocityXPxPerSec <= -velocityThresholdPxPerSec && absOffset >= minFlickDistPx
      // If user actively reversed direction with strong opposing velocity near the end, respect the reversal!
      val reversedBack = velocityXPxPerSec >= velocityThresholdPxPerSec * 1.15f && absOffset < metrics.forwardStridePx * 0.65f
      if ((passedDistance || passedFlick) && !reversedBack) {
        val remaining = abs(-metrics.forwardStridePx - swipeOffsetPx)
        return SinglePageSwipeDecision(
          targetDelta = 1,
          targetOffsetPx = -metrics.forwardStridePx,
          durationMs = computeCommitDurationMs(remaining, metrics.forwardStridePx, abs(velocityXPxPerSec)),
        )
      }
    }

    // Swiping right -> Previous page (-1)
    if (swipeOffsetPx > 0f && hasPrev) {
      val distanceThreshold = min(metrics.backwardStridePx * STRIDE_COMMIT_FRACTION, MAX_DISTANCE_COMMIT_THRESHOLD_DP * safeDensity)
      val passedDistance = absOffset >= distanceThreshold
      val passedFlick = velocityXPxPerSec >= velocityThresholdPxPerSec && absOffset >= minFlickDistPx
      val reversedBack = velocityXPxPerSec <= -velocityThresholdPxPerSec * 1.15f && absOffset < metrics.backwardStridePx * 0.65f
      if ((passedDistance || passedFlick) && !reversedBack) {
        val remaining = abs(metrics.backwardStridePx - swipeOffsetPx)
        return SinglePageSwipeDecision(
          targetDelta = -1,
          targetOffsetPx = metrics.backwardStridePx,
          durationMs = computeCommitDurationMs(remaining, metrics.backwardStridePx, abs(velocityXPxPerSec)),
        )
      }
    }

    val refStride = if (swipeOffsetPx < 0f) metrics.forwardStridePx else metrics.backwardStridePx
    return SinglePageSwipeDecision(
      targetDelta = 0,
      targetOffsetPx = 0f,
      durationMs = computeCancelDurationMs(absOffset, refStride),
    )
  }

  /**
   * Computes adaptive, responsive ease-out duration for a committing page slide.
   */
  fun computeCommitDurationMs(
    remainingDistancePx: Float,
    stridePx: Float,
    speedPxPerSec: Float,
  ): Long {
    val safeStride = stridePx.coerceAtLeast(1f)
    val distanceRatio = (remainingDistancePx / safeStride).coerceIn(0.05f, 1.0f)
    val baseDurationMs = MIN_COMMIT_DURATION_MS + (MAX_COMMIT_DURATION_MS - MIN_COMMIT_DURATION_MS) * distanceRatio
    val velocityFactor = if (speedPxPerSec > 400f) {
      val kinematicMs = (remainingDistancePx / speedPxPerSec) * 1000f * 1.35f
      min(baseDurationMs, max(MIN_COMMIT_DURATION_MS.toFloat(), kinematicMs))
    } else {
      baseDurationMs
    }
    return velocityFactor.roundToLong().coerceIn(MIN_COMMIT_DURATION_MS, MAX_COMMIT_DURATION_MS)
  }

  /**
   * Computes adaptive ease-out duration for returning a cancelled swipe back to center (`0f`).
   */
  fun computeCancelDurationMs(
    currentDisplacementPx: Float,
    stridePx: Float,
  ): Long {
    val safeStride = stridePx.coerceAtLeast(1f)
    val ratio = (abs(currentDisplacementPx) / safeStride).coerceIn(0f, 1f)
    val raw = MIN_CANCEL_DURATION_MS + (MAX_CANCEL_DURATION_MS - MIN_CANCEL_DURATION_MS) * ratio
    return raw.roundToLong().coerceIn(MIN_CANCEL_DURATION_MS, MAX_CANCEL_DURATION_MS)
  }

  /**
   * Smooth cubic ease-out curve (`1 - (1 - t)^3`) — natural deceleration with no abrupt starts,
   * stops, bounce, or artificial distortion.
   */
  fun evaluateCubicOut(fraction: Float): Float {
    val t = fraction.coerceIn(0f, 1f)
    return 1f - (1f - t).pow(3)
  }

  /**
   * Computes the exact carryover horizontal offset when a committing page animation is interrupted
   * mid-flight by a rapid subsequent swipe, guaranteeing `0.0px` visual jump on screen.
   *
   * Example: Page 1 -> Page 2 (`target = -1000`), interrupted at `-760` -> Page 2 commits as active,
   * carryover offset = `-760 - (-1000) = +240` (Page 2 remains at the exact same screen pixel!).
   */
  fun computeInterruptedSwipeCarryoverOffset(
    currentSwipeOffsetPx: Float,
    committedTargetOffsetPx: Float,
  ): Float = currentSwipeOffsetPx - committedTargetOffsetPx

  /**
   * Builds a [ViewportState] representing the active page displaced horizontally by [swipeOffsetPx]
   * from its centered resting position while preserving exact scale and vertical centering.
   */
  fun buildSinglePageViewport(
    scale: Float,
    metrics: SinglePageHorizontalMetrics,
    swipeOffsetPx: Float,
    verticalOffsetPx: Float = metrics.activeCenteredY,
  ): ViewportState = ViewportState(
    scale = scale,
    offsetX = metrics.activeCenteredX + swipeOffsetPx,
    offsetY = verticalOffsetPx,
  )
}
