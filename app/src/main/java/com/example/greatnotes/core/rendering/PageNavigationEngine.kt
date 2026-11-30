package com.example.greatnotes.core.rendering

import android.graphics.Bitmap
import com.example.greatnotes.core.model.EdgeDragDirection
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PageNavigationDirection
import com.example.greatnotes.core.model.ViewportState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Zoom-dependent page layout mode:
 * - [SINGLE_PAGE]: Active at <= 100% zoom. Displays ONLY one centered page at a time and
 *   navigates between existing pages via horizontal swipes (no continuous neighbor strip).
 * - [CONTINUOUS_HORIZONTAL]: Active at >= 101% zoom. Displays pages in a continuous horizontal
 *   arrangement with consistent spacing and allows horizontal scrolling between pages while
 *   keeping vertical panning strictly bounded to the active page (no vertical page scrolling).
 */
enum class PageLayoutMode {
  SINGLE_PAGE,
  CONTINUOUS_HORIZONTAL,
}

/**
 * Lightweight snapshot of an adjacent (previous or next) page so [GreatnotesCanvasView]
 * and Cast View Default mode can render a continuous horizontal multi-page strip at >= 101% zoom
 * with consistent spacing and zero-jump page transitions.
 */
data class AdjacentPageSnapshot(
  val pageId: String,
  val pageIndex: Int,
  val widthPt: Float,
  val heightPt: Float,
  val templateId: String,
  val paperColorArgb: Long,
  val payload: PageContentPayload?,
  val backgroundBitmap: Bitmap? = null,
)

/**
 * Result of applying a single scroll/pan delta in the current zoom-dependent layout mode.
 */
data class ScrollStepResult(
  val viewport: ViewportState,
  val activePageIndex: Int,
  val pageChanged: Boolean,
  val layoutMode: PageLayoutMode = PageLayoutMode.CONTINUOUS_HORIZONTAL,
)

/**
 * Result of evaluating whether an active pan gesture at the document's final boundary
 * is intentionally performing an edge-drag page-creation gesture.
 */
data class EdgeOverscrollEvaluation(
  val direction: EdgeDragDirection = EdgeDragDirection.NONE,
  val progress: Float = 0f,
  val shouldCommit: Boolean = false,
)

/**
 * Snapshot of where the active page stood relative to viewport boundaries when a scroll
 * gesture began (`ACTION_DOWN` or `ACTION_POINTER_DOWN`).
 */
data class GestureStartBoundaryState(
  val startPageIndex: Int,
  val totalPageCount: Int,
  val startViewport: ViewportState,
  val wasAtLeftBoundary: Boolean,
  val wasAtRightBoundary: Boolean,
  val wasAtTopBoundary: Boolean,
  val wasAtBottomBoundary: Boolean,
) {
  val startedOnFinalPage: Boolean
    get() = totalPageCount > 0 && startPageIndex == totalPageCount - 1
}

/**
 * Pure-Kotlin, deterministic engine for Greatnotes v1.0 zoom-dependent page layout,
 * Single Page Mode (<= 100% zoom), Continuous Horizontal Pages Mode (>= 101% zoom),
 * smooth threshold transitions preserving current page & zoom focus, and strict
 * end-of-document boundary edge-drag page creation.
 */
object PageNavigationEngine {

  /** Visual gap in page points (1/72 inch) between adjacent pages in continuous horizontal strip view. */
  const val PAGE_GAP_PT = 28f

  /** Maximum zoom percentage (inclusive) for Single Page Mode. */
  const val SINGLE_PAGE_MAX_ZOOM_PERCENT = 100

  /** Minimum zoom percentage (inclusive) for Continuous Horizontal Pages Mode. */
  const val CONTINUOUS_PAGES_MIN_ZOOM_PERCENT = 101

  /** Standard resting margin in pixels around a page at document boundaries. */
  const val BOUNDARY_REST_MARGIN_PX = 48f

  /** Orthogonal margin in pixels when zoomed in taller than the viewport. */
  const val ORTHOGONAL_MARGIN_PX = 36f

  /** Maximum soft overscroll in pixels allowed at the start of Page 1. */
  const val MAX_START_OVERSCROLL_PX = 68f

  /** Maximum rubber-band overscroll in pixels allowed at the end of the final page. */
  const val MAX_END_OVERSCROLL_PX = 180f

  /** Maximum tactile horizontal drag feedback in Single Page Mode before release. */
  const val MAX_SINGLE_PAGE_SWIPE_FEEDBACK_PX = 156f

  /** Extra pull distance in dp past the final page boundary before page-creation preview starts. */
  const val EDGE_DRAG_DEAD_ZONE_DP = 42f

  /** Additional pull distance in dp past the dead zone required to commit a new page. */
  const val EDGE_DRAG_COMMIT_THRESHOLD_DP = 88f

  /** Quick directional swipe distance in dp to navigate to an existing adjacent page. */
  const val QUICK_SWIPE_THRESHOLD_DP = 68f

  /**
   * Computes the 100% baseline fit-to-page scale for a viewport and page size.
   */
  fun computeFitToPageScale(
    viewWidthPx: Float,
    viewHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
    marginPx: Float = BOUNDARY_REST_MARGIN_PX,
  ): Float = ViewportController.computeFitScale(
    viewWidthPx = viewWidthPx,
    viewHeightPx = viewHeightPx,
    pageWidthPt = pageWidthPt,
    pageHeightPt = pageHeightPt,
    marginPx = marginPx,
  )

  /**
   * Computes normalized zoom percentage where 100% equals the page's fit-to-page baseline scale.
   */
  fun computeZoomPercent(
    scale: Float,
    fitScale: Float,
  ): Int {
    val ratio = if (fitScale > 0f) scale / fitScale else scale
    return (ratio * 100f).roundToInt().coerceIn(15, 600)
  }

  /**
   * Resolves the zoom-dependent page layout mode:
   * - `<= 100%` -> [PageLayoutMode.SINGLE_PAGE]
   * - `>= 101%` -> [PageLayoutMode.CONTINUOUS_HORIZONTAL]
   */
  fun resolvePageLayoutMode(zoomPercent: Int): PageLayoutMode =
    if (zoomPercent >= CONTINUOUS_PAGES_MIN_ZOOM_PERCENT) {
      PageLayoutMode.CONTINUOUS_HORIZONTAL
    } else {
      PageLayoutMode.SINGLE_PAGE
    }

  /**
   * Resolves the zoom-dependent page layout mode from raw viewport scale and fit-to-page baseline scale.
   */
  fun resolvePageLayoutMode(scale: Float, fitScale: Float): PageLayoutMode =
    resolvePageLayoutMode(computeZoomPercent(scale, fitScale))

  /**
   * Resolves the zoom-dependent page layout mode directly from viewport and page dimensions.
   */
  fun resolvePageLayoutMode(
    scale: Float,
    viewWidthPx: Float,
    viewHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
  ): PageLayoutMode {
    if (viewWidthPx <= 0f || viewHeightPx <= 0f || pageWidthPt <= 0f || pageHeightPt <= 0f) {
      return resolvePageLayoutMode((scale * 100f).roundToInt())
    }
    val fitScale = computeFitToPageScale(viewWidthPx, viewHeightPx, pageWidthPt, pageHeightPt)
    return resolvePageLayoutMode(scale, fitScale)
  }

  /**
   * Computes a cleanly centered viewport for Single Page Mode (<= 100% zoom).
   */
  fun computeCenteredSinglePageViewport(
    scale: Float,
    viewWidthPx: Float,
    viewHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
  ): ViewportState {
    val clampedScale = scale.coerceIn(0.35f, 6.0f)
    if (viewWidthPx <= 0f || viewHeightPx <= 0f || pageWidthPt <= 0f || pageHeightPt <= 0f) {
      return ViewportState(scale = clampedScale)
    }
    return ViewportState(
      scale = clampedScale,
      offsetX = (viewWidthPx - pageWidthPt * clampedScale) * 0.5f,
      offsetY = (viewHeightPx - pageHeightPt * clampedScale) * 0.5f,
    )
  }

  /**
   * Smoothly adjusts the viewport after any zoom operation (pinch, zoom buttons, Ctrl+scroll,
   * Fit, or 100% reset) across the 100% / 101% layout threshold:
   * - At `<= 100%` ([PageLayoutMode.SINGLE_PAGE]): keeps the single active page cleanly centered
   *   in the available canvas area with zero off-screen drift or accidental page changes.
   * - At `>= 101%` ([PageLayoutMode.CONTINUOUS_HORIZONTAL]): preserves the exact zoom focus and
   *   canvas position while clamping vertical bounds to the active page so no vertical page jump occurs.
   */
  fun adjustViewportAfterZoom(
    newViewport: ViewportState,
    viewWidthPx: Float,
    viewHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
    isInfiniteCanvas: Boolean,
  ): ViewportState {
    if (isInfiniteCanvas || viewWidthPx <= 0f || viewHeightPx <= 0f || pageWidthPt <= 0f || pageHeightPt <= 0f) {
      return newViewport
    }
    val layoutMode = resolvePageLayoutMode(
      scale = newViewport.scale,
      viewWidthPx = viewWidthPx,
      viewHeightPx = viewHeightPx,
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
    )
    return when (layoutMode) {
      PageLayoutMode.SINGLE_PAGE -> computeCenteredSinglePageViewport(
        scale = newViewport.scale,
        viewWidthPx = viewWidthPx,
        viewHeightPx = viewHeightPx,
        pageWidthPt = pageWidthPt,
        pageHeightPt = pageHeightPt,
      )
      PageLayoutMode.CONTINUOUS_HORIZONTAL -> {
        val scale = newViewport.scale.coerceIn(0.35f, 6.0f)
        val clampedY = clampOrthogonalOffset(
          rawOffset = newViewport.offsetY,
          viewDimensionPx = viewHeightPx,
          pageDimensionPt = pageHeightPt,
          scale = scale,
          allowEndOverscroll = false,
        )
        val maxStartX = computeMaxStartOffsetPx(viewWidthPx, pageWidthPt, scale)
        val minEndX = computeMinEndOffsetPx(viewWidthPx, pageWidthPt, scale)
        val clampedX = newViewport.offsetX.coerceIn(
          min(minEndX, maxStartX) - MAX_END_OVERSCROLL_PX,
          max(minEndX, maxStartX) + MAX_START_OVERSCROLL_PX,
        )
        ViewportState(
          scale = scale,
          offsetX = clampedX,
          offsetY = clampedY,
        )
      }
    }
  }

  /**
   * Returns true ONLY when the user is on the final page of a non-empty, editable,
   * paged document. Scrolling on Page 1 when Page 2 exists returns `false`.
   */
  fun canCreatePageByEdgeDrag(
    activePageIndex: Int,
    totalPageCount: Int,
    isReadOnly: Boolean,
    isInfiniteCanvas: Boolean,
  ): Boolean {
    if (isInfiniteCanvas || isReadOnly || totalPageCount <= 0) return false
    return activePageIndex == totalPageCount - 1
  }

  /**
   * Computes the resting start offset (left edge for a page in horizontal arrangement).
   */
  fun computeMaxStartOffsetPx(
    viewDimensionPx: Float,
    pageDimensionPt: Float,
    scale: Float,
    marginPx: Float = BOUNDARY_REST_MARGIN_PX,
  ): Float {
    val scaledPage = pageDimensionPt * scale
    return if (scaledPage <= viewDimensionPx - marginPx * 2f) {
      (viewDimensionPx - scaledPage) * 0.5f
    } else {
      marginPx
    }
  }

  /**
   * Computes the resting end offset (right edge for a page in horizontal arrangement).
   */
  fun computeMinEndOffsetPx(
    viewDimensionPx: Float,
    pageDimensionPt: Float,
    scale: Float,
    marginPx: Float = BOUNDARY_REST_MARGIN_PX,
  ): Float {
    val scaledPage = pageDimensionPt * scale
    return if (scaledPage <= viewDimensionPx - marginPx * 2f) {
      (viewDimensionPx - scaledPage) * 0.5f
    } else {
      viewDimensionPx - scaledPage - marginPx
    }
  }

  /**
   * Captures boundary contact flags at the start of a scroll gesture so that:
   * 1. Zoomed-in panning inside the interior of a page never accidentally triggers edge-drag creation.
   * 2. Intentional edge-drag page creation only begins when the final page was already at its
   *    trailing boundary at gesture start.
   */
  fun captureGestureStartBoundaryState(
    activePageIndex: Int,
    totalPageCount: Int,
    viewport: ViewportState,
    viewWidthPx: Float,
    viewHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
    tolerancePx: Float = 28f,
  ): GestureStartBoundaryState {
    val layoutMode = resolvePageLayoutMode(
      scale = viewport.scale,
      viewWidthPx = viewWidthPx,
      viewHeightPx = viewHeightPx,
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
    )
    if (layoutMode == PageLayoutMode.SINGLE_PAGE) {
      // At <= 100% zoom the entire single page fits centered in the canvas, so all page edges are visible.
      return GestureStartBoundaryState(
        startPageIndex = activePageIndex,
        totalPageCount = totalPageCount,
        startViewport = viewport,
        wasAtLeftBoundary = true,
        wasAtRightBoundary = true,
        wasAtTopBoundary = true,
        wasAtBottomBoundary = true,
      )
    }

    val maxLeft = computeMaxStartOffsetPx(viewWidthPx, pageWidthPt, viewport.scale)
    val minRight = computeMinEndOffsetPx(viewWidthPx, pageWidthPt, viewport.scale)
    val maxTop = computeMaxStartOffsetPx(viewHeightPx, pageHeightPt, viewport.scale)
    val minBottom = computeMinEndOffsetPx(viewHeightPx, pageHeightPt, viewport.scale)

    return GestureStartBoundaryState(
      startPageIndex = activePageIndex,
      totalPageCount = totalPageCount,
      startViewport = viewport,
      wasAtLeftBoundary = viewport.offsetX >= maxLeft - tolerancePx,
      wasAtRightBoundary = viewport.offsetX <= minRight + tolerancePx,
      wasAtTopBoundary = viewport.offsetY >= maxTop - tolerancePx,
      wasAtBottomBoundary = viewport.offsetY <= minBottom + tolerancePx,
    )
  }

  /**
   * Applies a single scroll/pan delta `(dxPx, dyPx)` using the zoom-dependent layout mode:
   * - At `<= 100%` ([PageLayoutMode.SINGLE_PAGE]): displays one centered page with tactile horizontal
   *   swipe feedback only (never transitions continuously to an adjacent page; swipe release switches
   *   pages cleanly via [detectQuickPageSwipe]).
   * - At `>= 101%` ([PageLayoutMode.CONTINUOUS_HORIZONTAL]): continuous horizontal scrolling between
   *   existing pages with consistent [PAGE_GAP_PT] spacing, preserving zoom and vertical canvas position.
   *   Vertical scrolling NEVER switches pages — vertical panning remains strictly within the active page.
   */
  fun applyScrollDelta(
    currentViewport: ViewportState,
    dxPx: Float,
    dyPx: Float,
    viewWidthPx: Float,
    viewHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
    activePageIndex: Int,
    totalPageCount: Int,
    direction: PageNavigationDirection = PageNavigationDirection.HORIZONTAL,
    isInfiniteCanvas: Boolean,
    prevPageWidthPt: Float = pageWidthPt,
    prevPageHeightPt: Float = pageHeightPt,
    nextPageWidthPt: Float = pageWidthPt,
    nextPageHeightPt: Float = pageHeightPt,
    layoutModeOverride: PageLayoutMode? = null,
  ): ScrollStepResult {
    val scale = currentViewport.scale.coerceAtLeast(0.15f)
    if (isInfiniteCanvas || totalPageCount <= 0 || viewWidthPx <= 0f || viewHeightPx <= 0f) {
      return ScrollStepResult(
        viewport = currentViewport.copy(
          offsetX = currentViewport.offsetX + dxPx,
          offsetY = currentViewport.offsetY + dyPx,
        ),
        activePageIndex = activePageIndex,
        pageChanged = false,
        layoutMode = PageLayoutMode.CONTINUOUS_HORIZONTAL,
      )
    }

    val effectiveLayoutMode = layoutModeOverride ?: resolvePageLayoutMode(
      scale = scale,
      viewWidthPx = viewWidthPx,
      viewHeightPx = viewHeightPx,
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
    )

    return when (effectiveLayoutMode) {
      PageLayoutMode.SINGLE_PAGE -> applySinglePageDragStep(
        currentViewport = currentViewport,
        dxPx = dxPx,
        dyPx = dyPx,
        viewWidthPx = viewWidthPx,
        viewHeightPx = viewHeightPx,
        pageWidthPt = pageWidthPt,
        pageHeightPt = pageHeightPt,
        activePageIndex = activePageIndex,
        totalPageCount = totalPageCount,
        scale = scale,
        direction = direction,
        prevPageWidthPt = prevPageWidthPt,
        prevPageHeightPt = prevPageHeightPt,
        nextPageWidthPt = nextPageWidthPt,
        nextPageHeightPt = nextPageHeightPt,
      )
      PageLayoutMode.CONTINUOUS_HORIZONTAL -> applyContinuousHorizontalScrollStep(
        currentViewport = currentViewport,
        dxPx = dxPx,
        dyPx = dyPx,
        viewWidthPx = viewWidthPx,
        viewHeightPx = viewHeightPx,
        pageWidthPt = pageWidthPt,
        pageHeightPt = pageHeightPt,
        activePageIndex = activePageIndex,
        totalPageCount = totalPageCount,
        scale = scale,
        prevPageWidthPt = prevPageWidthPt,
        prevPageHeightPt = prevPageHeightPt,
        nextPageWidthPt = nextPageWidthPt,
        nextPageHeightPt = nextPageHeightPt,
      )
    }
  }

  private fun applySinglePageDragStep(
    currentViewport: ViewportState,
    dxPx: Float,
    dyPx: Float,
    viewWidthPx: Float,
    viewHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
    activePageIndex: Int,
    totalPageCount: Int,
    scale: Float,
    direction: PageNavigationDirection = PageNavigationDirection.HORIZONTAL,
    prevPageWidthPt: Float = pageWidthPt,
    prevPageHeightPt: Float = pageHeightPt,
    nextPageWidthPt: Float = pageWidthPt,
    nextPageHeightPt: Float = pageHeightPt,
  ): ScrollStepResult {
    val isLastPage = activePageIndex >= totalPageCount - 1
    val metrics = SinglePageSwipeTransitionEngine.computeMetrics(
      viewWidthPx = viewWidthPx,
      viewHeightPx = viewHeightPx,
      scale = scale,
      activeWidthPt = pageWidthPt,
      activeHeightPt = pageHeightPt,
      prevWidthPt = prevPageWidthPt,
      prevHeightPt = prevPageHeightPt,
      nextWidthPt = nextPageWidthPt,
      nextHeightPt = nextPageHeightPt,
    )

    val currentSwipeOffsetPx = currentViewport.offsetX - metrics.activeCenteredX
    val nextSwipeOffsetPx = SinglePageSwipeTransitionEngine.applyFingerDragDelta(
      currentSwipeOffsetPx = currentSwipeOffsetPx,
      dxPx = dxPx,
      activePageIndex = activePageIndex,
      totalPageCount = totalPageCount,
      metrics = metrics,
    )
    val nextOffsetX = metrics.activeCenteredX + nextSwipeOffsetPx

    // Keep single page centered vertically; allow subtle upward pull ONLY on final page when VERTICAL creation is configured
    val nextOffsetY = if (isLastPage &&
      direction == PageNavigationDirection.VERTICAL &&
      (currentViewport.offsetY + dyPx < metrics.activeCenteredY || dyPx < 0f)
    ) {
      (currentViewport.offsetY + dyPx * 0.25f).coerceIn(metrics.activeCenteredY - 84f, metrics.activeCenteredY)
    } else {
      metrics.activeCenteredY
    }

    return ScrollStepResult(
      viewport = ViewportState(
        scale = scale,
        offsetX = nextOffsetX,
        offsetY = nextOffsetY,
      ),
      activePageIndex = activePageIndex,
      pageChanged = false,
      layoutMode = PageLayoutMode.SINGLE_PAGE,
    )
  }

  private fun applyContinuousHorizontalScrollStep(
    currentViewport: ViewportState,
    dxPx: Float,
    dyPx: Float,
    viewWidthPx: Float,
    viewHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
    activePageIndex: Int,
    totalPageCount: Int,
    scale: Float,
    prevPageWidthPt: Float,
    prevPageHeightPt: Float,
    nextPageWidthPt: Float,
    nextPageHeightPt: Float,
  ): ScrollStepResult {
    val isFirstPage = activePageIndex <= 0
    val isLastPage = activePageIndex >= totalPageCount - 1

    val maxStartX = computeMaxStartOffsetPx(viewWidthPx, pageWidthPt, scale)
    val minEndX = computeMinEndOffsetPx(viewWidthPx, pageWidthPt, scale)

    val effectiveDx = when {
      // Pushing right past Page 1's left boundary
      isFirstPage && currentViewport.offsetX + dxPx > maxStartX && dxPx > 0f -> dxPx * 0.25f
      // Pulling left past the final page's right boundary
      isLastPage && currentViewport.offsetX + dxPx < minEndX && dxPx < 0f -> dxPx * 0.35f
      else -> dxPx
    }

    var nextOffsetX = currentViewport.offsetX + effectiveDx
    if (isFirstPage) {
      nextOffsetX = min(nextOffsetX, maxStartX + MAX_START_OVERSCROLL_PX)
    }
    if (isLastPage) {
      nextOffsetX = max(nextOffsetX, minEndX - MAX_END_OVERSCROLL_PX)
    }

    // Vertical panning stays strictly within the active page's vertical bounds — NEVER scrolls vertically to another page!
    var nextOffsetY = clampOrthogonalOffset(
      rawOffset = currentViewport.offsetY + dyPx,
      viewDimensionPx = viewHeightPx,
      pageDimensionPt = pageHeightPt,
      scale = scale,
      allowEndOverscroll = isLastPage,
    )

    var nextPageIndex = activePageIndex
    var pageChanged = false
    val currentPageW = pageWidthPt
    var currentPageH = pageHeightPt

    // Continuous horizontal hand-off to existing next/previous page
    val forwardMidpointPt = currentPageW + PAGE_GAP_PT * 0.5f
    val centerPageX = (viewWidthPx * 0.5f - nextOffsetX) / scale
    if (!isLastPage && centerPageX > forwardMidpointPt) {
      val stridePx = (currentPageW + PAGE_GAP_PT) * scale
      nextOffsetX += stridePx
      if (nextPageHeightPt != currentPageH) {
        nextOffsetY += ((currentPageH - nextPageHeightPt) * 0.5f) * scale
      }
      nextPageIndex = activePageIndex + 1
      currentPageH = nextPageHeightPt
      pageChanged = true
      nextOffsetY = clampOrthogonalOffset(
        rawOffset = nextOffsetY,
        viewDimensionPx = viewHeightPx,
        pageDimensionPt = currentPageH,
        scale = scale,
        allowEndOverscroll = nextPageIndex >= totalPageCount - 1,
      )
    } else if (!isFirstPage && centerPageX < -PAGE_GAP_PT * 0.5f) {
      val stridePx = (prevPageWidthPt + PAGE_GAP_PT) * scale
      nextOffsetX -= stridePx
      if (prevPageHeightPt != currentPageH) {
        nextOffsetY += ((currentPageH - prevPageHeightPt) * 0.5f) * scale
      }
      nextPageIndex = activePageIndex - 1
      currentPageH = prevPageHeightPt
      pageChanged = true
      nextOffsetY = clampOrthogonalOffset(
        rawOffset = nextOffsetY,
        viewDimensionPx = viewHeightPx,
        pageDimensionPt = currentPageH,
        scale = scale,
        allowEndOverscroll = false,
      )
    }

    return ScrollStepResult(
      viewport = ViewportState(
        scale = scale,
        offsetX = nextOffsetX,
        offsetY = nextOffsetY,
      ),
      activePageIndex = nextPageIndex,
      pageChanged = pageChanged,
      layoutMode = PageLayoutMode.CONTINUOUS_HORIZONTAL,
    )
  }

  private fun clampOrthogonalOffset(
    rawOffset: Float,
    viewDimensionPx: Float,
    pageDimensionPt: Float,
    scale: Float,
    allowEndOverscroll: Boolean,
  ): Float {
    val scaledPage = pageDimensionPt * scale
    val endAllowance = if (allowEndOverscroll) 96f else 24f
    return if (scaledPage <= viewDimensionPx - ORTHOGONAL_MARGIN_PX * 2f) {
      val centered = (viewDimensionPx - scaledPage) * 0.5f
      rawOffset.coerceIn(centered - endAllowance, centered + 24f)
    } else {
      val minOffset = viewDimensionPx - scaledPage - ORTHOGONAL_MARGIN_PX - endAllowance
      val maxOffset = ORTHOGONAL_MARGIN_PX + 24f
      rawOffset.coerceIn(minOffset, maxOffset)
    }
  }

  /**
   * Evaluates whether a canvas drag gesture is intentionally pulling beyond the final page's
   * right or bottom boundary to create a new page.
   *
   * Strictly enforces:
   * 1. Current page MUST be the final page (`activePageIndex == totalPageCount - 1`).
   * 2. Gesture MUST have started on the final page (`startState.startedOnFinalPage`).
   * 3. Gesture MUST NOT have navigated between pages during this drag (`!didNavigateDuringGesture`).
   * 4. Final page MUST have already been resting at its right/bottom boundary when the gesture started.
   * 5. User MUST pull beyond the boundary past `deadZonePx` + `commitThresholdPx`.
   */
  fun evaluateEdgeDragOverscroll(
    activePageIndex: Int,
    totalPageCount: Int,
    isReadOnly: Boolean,
    isInfiniteCanvas: Boolean,
    didNavigateDuringGesture: Boolean,
    didScaleDuringGesture: Boolean,
    startState: GestureStartBoundaryState?,
    totalDxPx: Float,
    totalDyPx: Float,
    density: Float,
    direction: PageNavigationDirection = PageNavigationDirection.HORIZONTAL,
  ): EdgeOverscrollEvaluation {
    if (!canCreatePageByEdgeDrag(activePageIndex, totalPageCount, isReadOnly, isInfiniteCanvas)) {
      return EdgeOverscrollEvaluation()
    }
    if (didNavigateDuringGesture || didScaleDuringGesture || startState == null || !startState.startedOnFinalPage) {
      return EdgeOverscrollEvaluation()
    }
    if (startState.startPageIndex != activePageIndex) {
      return EdgeOverscrollEvaluation()
    }

    val safeDensity = density.coerceIn(1f, 3.5f)
    val deadZonePx = EDGE_DRAG_DEAD_ZONE_DP * safeDensity
    val thresholdPx = EDGE_DRAG_COMMIT_THRESHOLD_DP * safeDensity

    when (direction) {
      PageNavigationDirection.HORIZONTAL -> {
        // Pulling beyond the right edge of the final page (finger drags left: totalDxPx < 0)
        val pullPastRightPx = -totalDxPx
        if (startState.wasAtRightBoundary &&
          pullPastRightPx > deadZonePx &&
          abs(totalDxPx) > abs(totalDyPx) * 1.35f
        ) {
          val progress = ((pullPastRightPx - deadZonePx) / thresholdPx).coerceIn(0f, 1.25f)
          return EdgeOverscrollEvaluation(
            direction = EdgeDragDirection.RIGHT,
            progress = progress,
            shouldCommit = progress >= 1.0f,
          )
        }
      }
      PageNavigationDirection.VERTICAL -> {
        // Pulling beyond the bottom edge of the final page (finger drags up: totalDyPx < 0)
        val pullPastBottomPx = -totalDyPx
        if (startState.wasAtBottomBoundary &&
          pullPastBottomPx > deadZonePx &&
          abs(totalDyPx) > abs(totalDxPx) * 1.35f
        ) {
          val progress = ((pullPastBottomPx - deadZonePx) / thresholdPx).coerceIn(0f, 1.25f)
          return EdgeOverscrollEvaluation(
            direction = EdgeDragDirection.DOWN,
            progress = progress,
            shouldCommit = progress >= 1.0f,
          )
        }
      }
    }

    return EdgeOverscrollEvaluation()
  }

  /**
   * Detects a horizontal swipe between existing pages (`+1` for next page, `-1` for previous page,
   * or `0` if none). Works in BOTH Single Page Mode (<= 100%) and Continuous Horizontal Mode (>= 101%).
   *
   * Vertical swipes NEVER navigate between pages (no vertical page scrolling).
   * Never returns a target outside `0 until totalPageCount`.
   */
  fun detectQuickPageSwipe(
    activePageIndex: Int,
    totalPageCount: Int,
    direction: PageNavigationDirection = PageNavigationDirection.HORIZONTAL,
    didNavigateDuringGesture: Boolean,
    didScaleDuringGesture: Boolean,
    startState: GestureStartBoundaryState?,
    totalDxPx: Float,
    totalDyPx: Float,
    density: Float,
  ): Int {
    if (didNavigateDuringGesture || didScaleDuringGesture || totalPageCount <= 1 || startState == null) {
      return 0
    }
    val swipeThresholdPx = QUICK_SWIPE_THRESHOLD_DP * density.coerceIn(1f, 3.5f)
    if (abs(totalDxPx) < swipeThresholdPx || abs(totalDxPx) <= abs(totalDyPx) * 1.35f) {
      return 0
    }
    return when {
      totalDxPx < 0f && startState.wasAtRightBoundary && activePageIndex + 1 < totalPageCount -> 1
      totalDxPx > 0f && startState.wasAtLeftBoundary && activePageIndex - 1 >= 0 -> -1
      else -> 0
    }
  }

  /**
   * Computes a clean, aligned viewport when switching from one page to another (via swipe,
   * header buttons, contextual bar, or sidebar) while strictly preserving the user's current
   * zoom level (`scale`) and respecting Single Page vs Continuous Horizontal layout mode!
   */
  fun computeAlignedViewportForPageChange(
    currentViewport: ViewportState,
    viewWidthPx: Float,
    viewHeightPx: Float,
    targetPageWidthPt: Float,
    targetPageHeightPt: Float,
    direction: PageNavigationDirection = PageNavigationDirection.HORIZONTAL,
    goingForward: Boolean = true,
  ): ViewportState {
    if (viewWidthPx <= 0f || viewHeightPx <= 0f || targetPageWidthPt <= 0f || targetPageHeightPt <= 0f) {
      return currentViewport
    }
    val scale = currentViewport.scale.coerceIn(0.35f, 6.0f)
    val layoutMode = resolvePageLayoutMode(
      scale = scale,
      viewWidthPx = viewWidthPx,
      viewHeightPx = viewHeightPx,
      pageWidthPt = targetPageWidthPt,
      pageHeightPt = targetPageHeightPt,
    )

    if (layoutMode == PageLayoutMode.SINGLE_PAGE) {
      return computeCenteredSinglePageViewport(
        scale = scale,
        viewWidthPx = viewWidthPx,
        viewHeightPx = viewHeightPx,
        pageWidthPt = targetPageWidthPt,
        pageHeightPt = targetPageHeightPt,
      )
    }

    val maxStartX = computeMaxStartOffsetPx(viewWidthPx, targetPageWidthPt, scale)
    val minEndX = computeMinEndOffsetPx(viewWidthPx, targetPageWidthPt, scale)
    val alignedX = if (goingForward) maxStartX else minEndX
    val alignedY = clampOrthogonalOffset(
      rawOffset = currentViewport.offsetY,
      viewDimensionPx = viewHeightPx,
      pageDimensionPt = targetPageHeightPt,
      scale = scale,
      allowEndOverscroll = false,
    )
    return ViewportState(scale = scale, offsetX = alignedX, offsetY = alignedY)
  }

  /**
   * Settles the viewport at the end of a drag gesture so any rubber-band overscroll returns
   * cleanly to valid page bounds while preserving zoom level and active layout mode:
   * - Single Page Mode (<= 100%): centers the active page cleanly.
   * - Continuous Horizontal Mode (>= 101%): clamps within active page bounds without altering zoom.
   */
  fun settleViewportToPageBounds(
    currentViewport: ViewportState,
    viewWidthPx: Float,
    viewHeightPx: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
    isInfiniteCanvas: Boolean,
  ): ViewportState {
    if (isInfiniteCanvas || viewWidthPx <= 0f || viewHeightPx <= 0f || pageWidthPt <= 0f || pageHeightPt <= 0f) {
      return currentViewport
    }
    val scale = currentViewport.scale.coerceIn(0.35f, 6.0f)
    val layoutMode = resolvePageLayoutMode(
      scale = scale,
      viewWidthPx = viewWidthPx,
      viewHeightPx = viewHeightPx,
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
    )
    if (layoutMode == PageLayoutMode.SINGLE_PAGE) {
      return computeCenteredSinglePageViewport(
        scale = scale,
        viewWidthPx = viewWidthPx,
        viewHeightPx = viewHeightPx,
        pageWidthPt = pageWidthPt,
        pageHeightPt = pageHeightPt,
      )
    }

    val maxStartX = computeMaxStartOffsetPx(viewWidthPx, pageWidthPt, scale)
    val minEndX = computeMinEndOffsetPx(viewWidthPx, pageWidthPt, scale)
    val maxStartY = computeMaxStartOffsetPx(viewHeightPx, pageHeightPt, scale)
    val minEndY = computeMinEndOffsetPx(viewHeightPx, pageHeightPt, scale)

    val settledX = currentViewport.offsetX.coerceIn(min(minEndX, maxStartX), max(minEndX, maxStartX))
    val settledY = currentViewport.offsetY.coerceIn(min(minEndY, maxStartY), max(minEndY, maxStartY))

    return ViewportState(
      scale = scale,
      offsetX = settledX,
      offsetY = settledY,
    )
  }
}
