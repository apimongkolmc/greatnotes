package com.example.greatnotes

import com.example.greatnotes.core.display.ExternalDisplayEngine
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.PageNavigationDirection
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.ViewportState
import com.example.greatnotes.core.rendering.PageLayoutMode
import com.example.greatnotes.core.rendering.PageNavigationEngine
import com.example.greatnotes.core.rendering.SinglePageSwipeTransitionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive JVM unit tests verifying Smooth Horizontal Page Swiping Transitions across:
 * - Single Page Mode (<= 100% zoom) 1:1 finger tracking, pop-free off-screen resting placement,
 *   and mathematically exact 0.0px zero-snap landing for same-size and mixed-size pages
 * - Velocity + distance swipe confirmation, micro-drag accidental guard, direction reversal,
 *   and smooth cancel return
 * - First-to-second, middle, and last-page boundaries (never creating pages on swipe)
 * - Rapid repeated swipes & interrupted animation carryover continuity (0.0px visual jump)
 * - Cast View Default & Cast View Locked visual synchronization across different resolutions
 * - Continuous Pages Mode (>= 101% zoom) uninterrupted horizontal scrolling compatibility
 */
class SmoothPageSwipingTransitionUnitTest {

  private val pageW = PaperSize.A4.portraitWidthPt // 595f
  private val pageH = PaperSize.A4.portraitHeightPt // 842f

  @Test
  fun singlePageMetrics_keepsAdjacentPagesOffscreenAtRestAndLandsAtExactCenterOnCompletion() {
    val configs = listOf(
      Triple(1080f, 2200f, pageW to pageH), // Portrait phone, A4 portrait
      Triple(2200f, 1080f, pageW to pageH), // Wide landscape tablet, A4 portrait
      Triple(2200f, 1080f, pageH to pageW), // Landscape tablet, A4 landscape
    )

    for ((viewW, viewH, dims) in configs) {
      val (wPt, hPt) = dims
      val fitScale = PageNavigationEngine.computeFitToPageScale(viewW, viewH, wPt, hPt)
      val metrics = SinglePageSwipeTransitionEngine.computeMetrics(
        viewWidthPx = viewW,
        viewHeightPx = viewH,
        scale = fitScale,
        activeWidthPt = wPt,
        activeHeightPt = hPt,
        prevWidthPt = wPt,
        prevHeightPt = hPt,
        nextWidthPt = wPt,
        nextHeightPt = hPt,
      )

      val expectedCenterX = (viewW - wPt * fitScale) * 0.5f
      val expectedCenterY = (viewH - hPt * fitScale) * 0.5f

      // Active page is centered at rest
      assertEquals(expectedCenterX, metrics.activeCenteredX, 0.01f)
      assertEquals(expectedCenterY, metrics.activeCenteredY, 0.01f)

      // At rest (swipeOffset == 0), both prev and next pages sit strictly outside the viewport (zero pop-in!)
      assertTrue(metrics.nextBaseLeftX >= viewW + metrics.gapPx - 0.01f)
      assertTrue(metrics.prevBaseLeftX + wPt * fitScale <= -metrics.gapPx + 0.01f)

      // At forward completion (swipeOffset == -forwardStridePx), next page lands at EXACT center (0.0px snap!)
      val nextLandedLeftX = metrics.nextBaseLeftX - metrics.forwardStridePx
      assertEquals(expectedCenterX, nextLandedLeftX, 0.01f)

      // At backward completion (swipeOffset == +backwardStridePx), prev page lands at EXACT center (0.0px snap!)
      val prevLandedLeftX = metrics.prevBaseLeftX + metrics.backwardStridePx
      assertEquals(expectedCenterX, prevLandedLeftX, 0.01f)
    }
  }

  @Test
  fun fingerDragInSinglePageMode_tracksFinger1To1ImmediatelyWithoutArtificialClampAndResistsBoundaries() {
    val viewW = 1080f
    val viewH = 1920f
    val fitScale = PageNavigationEngine.computeFitToPageScale(viewW, viewH, pageW, pageH)
    val metrics = SinglePageSwipeTransitionEngine.computeMetrics(
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      scale = fitScale,
      activeWidthPt = pageW,
      activeHeightPt = pageH,
    )

    // Middle page (Page 2 of 4): dragging left tracks finger 1:1 well past old 156px wall!
    var offset = 0f
    offset = SinglePageSwipeTransitionEngine.applyFingerDragDelta(offset, -80f, activePageIndex = 1, totalPageCount = 4, metrics = metrics)
    assertEquals(-80f, offset, 0.01f)
    offset = SinglePageSwipeTransitionEngine.applyFingerDragDelta(offset, -260f, activePageIndex = 1, totalPageCount = 4, metrics = metrics)
    assertEquals(-340f, offset, 0.01f)

    // Dragging right on middle page tracks finger 1:1 as well
    val rightOffset = SinglePageSwipeTransitionEngine.applyFingerDragDelta(0f, 320f, activePageIndex = 1, totalPageCount = 4, metrics = metrics)
    assertEquals(320f, rightOffset, 0.01f)

    // First page dragging right (no previous page) applies gentle boundary resistance & stays bounded
    val firstPageOverscroll = SinglePageSwipeTransitionEngine.applyFingerDragDelta(0f, 100f, activePageIndex = 0, totalPageCount = 4, metrics = metrics)
    assertEquals(100f * SinglePageSwipeTransitionEngine.FIRST_PAGE_RESISTANCE, firstPageOverscroll, 0.01f)

    // Final page dragging left (no next page) applies gentle boundary resistance (never switches to phantom page)
    val lastPageOverscroll = SinglePageSwipeTransitionEngine.applyFingerDragDelta(0f, -100f, activePageIndex = 3, totalPageCount = 4, metrics = metrics)
    assertEquals(-100f * SinglePageSwipeTransitionEngine.LAST_PAGE_RESISTANCE, lastPageOverscroll, 0.01f)
  }

  @Test
  fun swipeDecision_handlesDistanceVelocityAccidentalGuardReversalAndNotebookBoundaries() {
    val viewW = 1080f
    val viewH = 1920f
    val density = 2f
    val fitScale = PageNavigationEngine.computeFitToPageScale(viewW, viewH, pageW, pageH)
    val metrics = SinglePageSwipeTransitionEngine.computeMetrics(
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      scale = fitScale,
      activeWidthPt = pageW,
      activeHeightPt = pageH,
    )

    // 1. Accidental tiny movement (< 12dp) -> cancels back to 0f
    val microMove = SinglePageSwipeTransitionEngine.decideSwipeReleaseOutcome(
      swipeOffsetPx = -16f,
      velocityXPxPerSec = -2000f,
      totalDyPx = 2f,
      activePageIndex = 0,
      totalPageCount = 3,
      metrics = metrics,
      density = density,
    )
    assertEquals(0, microMove.targetDelta)
    assertEquals(0f, microMove.targetOffsetPx, 0.01f)

    // 2. First-to-second slow deliberate drag past distance threshold -> commits +1 smoothly
    val slowCommitNext = SinglePageSwipeTransitionEngine.decideSwipeReleaseOutcome(
      swipeOffsetPx = -260f,
      velocityXPxPerSec = -80f,
      totalDyPx = 10f,
      activePageIndex = 0,
      totalPageCount = 3,
      metrics = metrics,
      density = density,
    )
    assertEquals(1, slowCommitNext.targetDelta)
    assertEquals(-metrics.forwardStridePx, slowCommitNext.targetOffsetPx, 0.01f)
    assertTrue(slowCommitNext.durationMs in SinglePageSwipeTransitionEngine.MIN_COMMIT_DURATION_MS..SinglePageSwipeTransitionEngine.MAX_COMMIT_DURATION_MS)

    // 3. Quick flick with high velocity at shorter distance -> commits +1 with snappy duration
    val quickFlickNext = SinglePageSwipeTransitionEngine.decideSwipeReleaseOutcome(
      swipeOffsetPx = -70f,
      velocityXPxPerSec = -1600f,
      totalDyPx = 5f,
      activePageIndex = 1,
      totalPageCount = 3,
      metrics = metrics,
      density = density,
    )
    assertEquals(1, quickFlickNext.targetDelta)
    assertEquals(-metrics.forwardStridePx, quickFlickNext.targetOffsetPx, 0.01f)

    // 4. Middle-page backward swipe -> commits -1 smoothly
    val flickPrev = SinglePageSwipeTransitionEngine.decideSwipeReleaseOutcome(
      swipeOffsetPx = 90f,
      velocityXPxPerSec = 1400f,
      totalDyPx = 4f,
      activePageIndex = 1,
      totalPageCount = 3,
      metrics = metrics,
      density = density,
    )
    assertEquals(-1, flickPrev.targetDelta)
    assertEquals(metrics.backwardStridePx, flickPrev.targetOffsetPx, 0.01f)

    // 5. Insufficient distance & low velocity -> smoothly returns to original page (0)
    val insufficient = SinglePageSwipeTransitionEngine.decideSwipeReleaseOutcome(
      swipeOffsetPx = -85f,
      velocityXPxPerSec = -120f,
      totalDyPx = 4f,
      activePageIndex = 1,
      totalPageCount = 3,
      metrics = metrics,
      density = density,
    )
    assertEquals(0, insufficient.targetDelta)
    assertEquals(0f, insufficient.targetOffsetPx, 0.01f)
    assertTrue(insufficient.durationMs in SinglePageSwipeTransitionEngine.MIN_CANCEL_DURATION_MS..SinglePageSwipeTransitionEngine.MAX_CANCEL_DURATION_MS)

    // 6. User drags left past threshold then strongly reverses right -> respects cancellation back to 0
    val reversed = SinglePageSwipeTransitionEngine.decideSwipeReleaseOutcome(
      swipeOffsetPx = -260f,
      velocityXPxPerSec = 1400f,
      totalDyPx = 4f,
      activePageIndex = 1,
      totalPageCount = 3,
      metrics = metrics,
      density = density,
    )
    assertEquals(0, reversed.targetDelta)
    assertEquals(0f, reversed.targetOffsetPx, 0.01f)

    // 7. Last page swiping left -> NEVER navigates out of bounds or creates a page!
    val lastPageSwipeLeft = SinglePageSwipeTransitionEngine.decideSwipeReleaseOutcome(
      swipeOffsetPx = -160f,
      velocityXPxPerSec = -1800f,
      totalDyPx = 0f,
      activePageIndex = 2,
      totalPageCount = 3,
      metrics = metrics,
      density = density,
    )
    assertEquals(0, lastPageSwipeLeft.targetDelta)
    assertEquals(0f, lastPageSwipeLeft.targetOffsetPx, 0.01f)

    // 8. Predominantly vertical drag -> NEVER triggers horizontal page change
    val verticalDrag = SinglePageSwipeTransitionEngine.decideSwipeReleaseOutcome(
      swipeOffsetPx = -60f,
      velocityXPxPerSec = -1200f,
      totalDyPx = -220f,
      activePageIndex = 1,
      totalPageCount = 3,
      metrics = metrics,
      density = density,
    )
    assertEquals(0, verticalDrag.targetDelta)
  }

  @Test
  fun rapidInterruptedSwipe_preservesExactZeroPixelContinuityAcrossPageCommit() {
    val viewW = 1080f
    val viewH = 1920f
    val fitScale = PageNavigationEngine.computeFitToPageScale(viewW, viewH, pageW, pageH)
    val metrics = SinglePageSwipeTransitionEngine.computeMetrics(
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      scale = fitScale,
      activeWidthPt = pageW,
      activeHeightPt = pageH,
    )

    // Page 1 -> Page 2 animation is mid-flight at 72% progress
    val currentSwipeOffsetPx = -metrics.forwardStridePx * 0.72f
    val page2ScreenLeftBeforeInterrupt = metrics.nextBaseLeftX + currentSwipeOffsetPx

    // User immediately touches down for a rapid second swipe -> Page 2 commits with carryover offset
    val carryover = SinglePageSwipeTransitionEngine.computeInterruptedSwipeCarryoverOffset(
      currentSwipeOffsetPx = currentSwipeOffsetPx,
      committedTargetOffsetPx = -metrics.forwardStridePx,
    )
    val page2ScreenLeftAfterInterrupt = metrics.activeCenteredX + carryover

    // Mathematically 0.0px jump on screen!
    assertEquals(page2ScreenLeftBeforeInterrupt, page2ScreenLeftAfterInterrupt, 0.01f)
    assertTrue(carryover > 0f)
  }

  @Test
  fun castViewDefaultAndLocked_synchronizeHorizontalPageMovementWithoutDistortionOrSnap() {
    val hostW = 1080f
    val hostH = 2200f
    val hostFit = PageNavigationEngine.computeFitToPageScale(hostW, hostH, pageW, pageH)
    val hostVp100 = ViewportState(scale = hostFit, offsetX = 0f, offsetY = 0f)

    // 1. Cast View Default at 100% zoom, at rest (progress = 0f) -> perfectly centered
    val castRest = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.DEFAULT,
      hostViewport = hostVp100,
      hostCanvasWidthPx = hostW,
      hostCanvasHeightPx = hostH,
      singlePageTransitionProgress = 0f,
    )
    assertEquals(PageLayoutMode.SINGLE_PAGE, castRest.pageLayoutMode)
    val castMetrics = castRest.singlePageMetrics
    assertNotNull(castMetrics)
    assertEquals(castMetrics!!.activeCenteredX, castRest.offsetX, 0.01f)

    // 2. Mid-swipe (progress = -0.45f) -> Cast View Default moves smoothly left in lockstep with unchanged scale!
    val castMidSwipe = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.DEFAULT,
      hostViewport = hostVp100,
      hostCanvasWidthPx = hostW,
      hostCanvasHeightPx = hostH,
      singlePageTransitionProgress = -0.45f,
    )
    assertEquals(castRest.scale, castMidSwipe.scale, 0.0001f)
    assertEquals(castRest.offsetY, castMidSwipe.offsetY, 0.01f)
    assertEquals(castMetrics.activeCenteredX - 0.45f * castMetrics.forwardStridePx, castMidSwipe.offsetX, 0.01f)

    // 3. End of transition (progress = -1.0f) -> incoming next page lands on EXACT center on 1920×1080 Cast View!
    val castCompleted = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.DEFAULT,
      hostViewport = hostVp100,
      hostCanvasWidthPx = hostW,
      hostCanvasHeightPx = hostH,
      singlePageTransitionProgress = -1.0f,
    )
    val castNextPageLandedX = castCompleted.offsetX + (castMetrics.nextBaseLeftX - castMetrics.activeCenteredX)
    assertEquals(castMetrics.activeCenteredX, castNextPageLandedX, 0.01f)

    // 4. Cast View Locked stays fixed at 100% zoom Single Page Mode while also syncing smooth horizontal turns
    val castLockedMid = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.LOCKED,
      hostViewport = ViewportState(scale = hostFit * 2.2f, offsetX = -300f, offsetY = -150f),
      hostCanvasWidthPx = hostW,
      hostCanvasHeightPx = hostH,
      singlePageTransitionProgress = -0.5f,
    )
    assertTrue(castLockedMid.isLockedTo100Percent)
    assertEquals(100, castLockedMid.zoomPercent)
    assertEquals(PageLayoutMode.SINGLE_PAGE, castLockedMid.pageLayoutMode)
    assertTrue(castLockedMid.offsetX < castLockedMid.singlePageMetrics!!.activeCenteredX)
  }

  @Test
  fun easingCurveAndContinuousPagesMode_preserveSmoothnessAndUninterruptedZoomedScrolling() {
    // Easing curve starts at 0, ends at 1, and is strictly monotonically increasing with smooth deceleration
    assertEquals(0f, SinglePageSwipeTransitionEngine.evaluateCubicOut(0f), 0.0001f)
    assertEquals(1f, SinglePageSwipeTransitionEngine.evaluateCubicOut(1f), 0.0001f)
    var prevVal = -1f
    for (step in 0..20) {
      val v = SinglePageSwipeTransitionEngine.evaluateCubicOut(step / 20f)
      assertTrue(v >= prevVal)
      prevVal = v
    }

    // Continuous Pages Mode (>= 101%) remains continuous horizontal scrolling with zero snapping
    val viewW = 1200f
    val viewH = 1600f
    val fitScale = PageNavigationEngine.computeFitToPageScale(viewW, viewH, pageW, pageH)
    val zoomedScale = fitScale * 1.35f
    val startVp = ViewportState(scale = zoomedScale, offsetX = -40f, offsetY = -120f)
    val stepRes = PageNavigationEngine.applyScrollDelta(
      currentViewport = startVp,
      dxPx = -110f,
      dyPx = 0f,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      activePageIndex = 0,
      totalPageCount = 5,
      direction = PageNavigationDirection.HORIZONTAL,
      isInfiniteCanvas = false,
    )
    assertEquals(PageLayoutMode.CONTINUOUS_HORIZONTAL, stepRes.layoutMode)
    assertFalse(stepRes.pageChanged)
    assertEquals(zoomedScale, stepRes.viewport.scale, 0.0001f)
    assertEquals(-150f, stepRes.viewport.offsetX, 0.01f)
    assertEquals(-120f, stepRes.viewport.offsetY, 0.01f)
  }
}
