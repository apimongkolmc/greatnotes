package com.example.greatnotes.core.rendering

import android.graphics.Bitmap
import com.example.greatnotes.core.model.EdgeDragDirection
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PageNavigationDirection
import com.example.greatnotes.core.model.ViewportState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight snapshot of an adjacent (previous or next) page so [GreatnotesCanvasView]
 * can render a continuous Goodnotes-like multi-page strip with consistent spacing and
 * zero-jump page transitions.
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
 * Result of applying a single continuous scroll/pan delta across the multi-page strip.
 */
data class ScrollStepResult(
  val viewport: ViewportState,
  val activePageIndex: Int,
  val pageChanged: Boolean,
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
 * Pure-Kotlin, deterministic engine for Goodnotes-like continuous page scrolling,
 * consistent page spacing/alignment, zoom & orthogonal canvas position preservation,
 * and strict end-of-document boundary page creation.
 */
object PageNavigationEngine {

  /** Visual gap in page points (1/72 inch) between adjacent pages in continuous strip view. */
  const val PAGE_GAP_PT = 28f

  /** Standard resting margin in pixels around a page at document boundaries. */
  const val BOUNDARY_REST_MARGIN_PX = 48f

  /** Orthogonal margin in pixels when zoomed in wider/taller than the viewport. */
  const val ORTHOGONAL_MARGIN_PX = 36f

  /** Maximum soft overscroll in pixels allowed at the start of Page 1. */
  const val MAX_START_OVERSCROLL_PX = 68f

  /** Maximum rubber-band overscroll in pixels allowed at the end of the final page. */
  const val MAX_END_OVERSCROLL_PX = 180f

  /** Extra pull distance in dp past the final page boundary before page-creation preview starts. */
  const val EDGE_DRAG_DEAD_ZONE_DP = 42f

  /** Additional pull distance in dp past the dead zone required to commit a new page. */
  const val EDGE_DRAG_COMMIT_THRESHOLD_DP = 88f

  /** Quick directional swipe distance in dp to navigate to an existing adjacent page. */
  const val QUICK_SWIPE_THRESHOLD_DP = 68f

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
   * Computes the resting start offset (e.g., left edge for Page 1 in horizontal mode,
   * or top edge for Page 1 in vertical mode) for a given viewport dimension and scaled page size.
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
   * Computes the resting end offset (e.g., right edge for the final page in horizontal mode,
   * or bottom edge for the final page in vertical mode).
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
   * Applies a single continuous scroll delta `(dxPx, dyPx)` across the multi-page strip:
   * - Maintains orthogonal alignment (preventing diagonal drift when fitted, while allowing full
   *   2D panning across the page when zoomed in).
   * - Applies rubber-band resistance ONLY at the document's true start boundary (Page 1) and
   *   true end boundary (final page).
   * - Seamlessly transitions `activePageIndex` across existing pages with zero pixel jump while
   *   preserving zoom `scale` and orthogonal canvas position.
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
    direction: PageNavigationDirection,
    isInfiniteCanvas: Boolean,
    prevPageWidthPt: Float = pageWidthPt,
    prevPageHeightPt: Float = pageHeightPt,
    nextPageWidthPt: Float = pageWidthPt,
    nextPageHeightPt: Float = pageHeightPt,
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
      )
    }

    return when (direction) {
      PageNavigationDirection.HORIZONTAL -> applyHorizontalScrollStep(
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
      PageNavigationDirection.VERTICAL -> applyVerticalScrollStep(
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

  private fun applyHorizontalScrollStep(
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

    var nextOffsetY = clampOrthogonalOffset(
      rawOffset = currentViewport.offsetY + dyPx,
      viewDimensionPx = viewHeightPx,
      pageDimensionPt = pageHeightPt,
      scale = scale,
      allowEndOverscroll = isLastPage,
    )

    var nextPageIndex = activePageIndex
    var pageChanged = false
    var currentPageW = pageWidthPt
    var currentPageH = pageHeightPt

    // Check continuous hand-off to existing next page(s)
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
      // Continuous hand-off to existing previous page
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
    )
  }

  private fun applyVerticalScrollStep(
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

    val maxStartY = computeMaxStartOffsetPx(viewHeightPx, pageHeightPt, scale)
    val minEndY = computeMinEndOffsetPx(viewHeightPx, pageHeightPt, scale)

    val effectiveDy = when {
      // Pushing down past Page 1's top boundary
      isFirstPage && currentViewport.offsetY + dyPx > maxStartY && dyPx > 0f -> dyPx * 0.25f
      // Pulling up past the final page's bottom boundary
      isLastPage && currentViewport.offsetY + dyPx < minEndY && dyPx < 0f -> dyPx * 0.35f
      else -> dyPx
    }

    var nextOffsetY = currentViewport.offsetY + effectiveDy
    if (isFirstPage) {
      nextOffsetY = min(nextOffsetY, maxStartY + MAX_START_OVERSCROLL_PX)
    }
    if (isLastPage) {
      nextOffsetY = max(nextOffsetY, minEndY - MAX_END_OVERSCROLL_PX)
    }

    var nextOffsetX = clampOrthogonalOffset(
      rawOffset = currentViewport.offsetX + dxPx,
      viewDimensionPx = viewWidthPx,
      pageDimensionPt = pageWidthPt,
      scale = scale,
      allowEndOverscroll = isLastPage,
    )

    var nextPageIndex = activePageIndex
    var pageChanged = false
    var currentPageW = pageWidthPt
    val currentPageH = pageHeightPt

    val forwardMidpointPt = currentPageH + PAGE_GAP_PT * 0.5f
    val centerPageY = (viewHeightPx * 0.5f - nextOffsetY) / scale
    if (!isLastPage && centerPageY > forwardMidpointPt) {
      val stridePx = (currentPageH + PAGE_GAP_PT) * scale
      nextOffsetY += stridePx
      if (nextPageWidthPt != currentPageW) {
        nextOffsetX += ((currentPageW - nextPageWidthPt) * 0.5f) * scale
      }
      nextPageIndex = activePageIndex + 1
      currentPageW = nextPageWidthPt
      pageChanged = true
      nextOffsetX = clampOrthogonalOffset(
        rawOffset = nextOffsetX,
        viewDimensionPx = viewWidthPx,
        pageDimensionPt = currentPageW,
        scale = scale,
        allowEndOverscroll = nextPageIndex >= totalPageCount - 1,
      )
    } else if (!isFirstPage && centerPageY < -PAGE_GAP_PT * 0.5f) {
      val stridePx = (prevPageHeightPt + PAGE_GAP_PT) * scale
      nextOffsetY -= stridePx
      if (prevPageWidthPt != currentPageW) {
        nextOffsetX += ((currentPageW - prevPageWidthPt) * 0.5f) * scale
      }
      nextPageIndex = activePageIndex - 1
      currentPageW = prevPageWidthPt
      pageChanged = true
      nextOffsetX = clampOrthogonalOffset(
        rawOffset = nextOffsetX,
        viewDimensionPx = viewWidthPx,
        pageDimensionPt = currentPageW,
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

    return EdgeOverscrollEvaluation()
  }

  /**
   * Detects a quick directional swipe between existing pages (`+1` for next page, `-1` for previous
   * page, or `0` if none) when a gesture releases before crossing the continuous scroll midpoint.
   *
   * Never returns a target outside `0 until totalPageCount`.
   */
  fun detectQuickPageSwipe(
    activePageIndex: Int,
    totalPageCount: Int,
    direction: PageNavigationDirection,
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

    return when (direction) {
      PageNavigationDirection.HORIZONTAL -> {
        if (abs(totalDxPx) < swipeThresholdPx || abs(totalDxPx) <= abs(totalDyPx) * 1.35f) {
          0
        } else if (totalDxPx < 0f && startState.wasAtRightBoundary && activePageIndex + 1 < totalPageCount) {
          1
        } else if (totalDxPx > 0f && startState.wasAtLeftBoundary && activePageIndex - 1 >= 0) {
          -1
        } else {
          0
        }
      }
      PageNavigationDirection.VERTICAL -> {
        if (abs(totalDyPx) < swipeThresholdPx || abs(totalDyPx) <= abs(totalDxPx) * 1.35f) {
          0
        } else if (totalDyPx < 0f && startState.wasAtBottomBoundary && activePageIndex + 1 < totalPageCount) {
          1
        } else if (totalDyPx > 0f && startState.wasAtTopBoundary && activePageIndex - 1 >= 0) {
          -1
        } else {
          0
        }
      }
    }
  }

  /**
   * Computes a clean, aligned viewport when switching from one page to another (via swipe, header
   * buttons, or sidebar) while strictly preserving the user's current zoom level (`scale`) and
   * orthogonal canvas offset!
   */
  fun computeAlignedViewportForPageChange(
    currentViewport: ViewportState,
    viewWidthPx: Float,
    viewHeightPx: Float,
    targetPageWidthPt: Float,
    targetPageHeightPt: Float,
    direction: PageNavigationDirection,
    goingForward: Boolean = true,
  ): ViewportState {
    if (viewWidthPx <= 0f || viewHeightPx <= 0f || targetPageWidthPt <= 0f || targetPageHeightPt <= 0f) {
      return currentViewport
    }
    val scale = currentViewport.scale.coerceIn(0.35f, 6.0f)

    return when (direction) {
      PageNavigationDirection.HORIZONTAL -> {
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
        ViewportState(scale = scale, offsetX = alignedX, offsetY = alignedY)
      }
      PageNavigationDirection.VERTICAL -> {
        val maxStartY = computeMaxStartOffsetPx(viewHeightPx, targetPageHeightPt, scale)
        val minEndY = computeMinEndOffsetPx(viewHeightPx, targetPageHeightPt, scale)
        val alignedY = if (goingForward) maxStartY else minEndY
        val alignedX = clampOrthogonalOffset(
          rawOffset = currentViewport.offsetX,
          viewDimensionPx = viewWidthPx,
          pageDimensionPt = targetPageWidthPt,
          scale = scale,
          allowEndOverscroll = false,
        )
        ViewportState(scale = scale, offsetX = alignedX, offsetY = alignedY)
      }
    }
  }

  /**
   * Settles the viewport at the end of a drag gesture so any rubber-band overscroll or partial
   * inter-page gap exposure returns cleanly to valid page bounds while preserving zoom level
   * and any valid in-page zoomed position.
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
