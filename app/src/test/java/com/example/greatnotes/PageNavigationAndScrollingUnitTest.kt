package com.example.greatnotes

import com.example.greatnotes.core.display.ExternalDisplayEngine
import com.example.greatnotes.core.handwriting.LassoEngine
import com.example.greatnotes.core.handwriting.SelectionFilter
import com.example.greatnotes.core.handwriting.StrokeGeometry
import com.example.greatnotes.core.model.ContextualBottomBarMode
import com.example.greatnotes.core.model.ContextualBottomBarStateMachine
import com.example.greatnotes.core.model.EdgeDragDirection
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PageNavigationDirection
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.model.ViewportState
import com.example.greatnotes.core.rendering.PageLayoutMode
import com.example.greatnotes.core.rendering.PageNavigationEngine
import com.example.greatnotes.core.rendering.ViewportController
import com.example.greatnotes.feature.workspace.EdgeDragMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageNavigationAndScrollingUnitTest {

  private val pageW = PaperSize.A4.portraitWidthPt // 595f
  private val pageH = PaperSize.A4.portraitHeightPt // 842f

  // 1. Zoom-dependent page layout mode switching at exact 100% / 101% threshold
  @Test
  fun zoomDependentLayoutMode_switchesAtExact100To101Threshold() {
    val viewW = 1080f
    val viewH = 1920f
    val fitScale = PageNavigationEngine.computeFitToPageScale(viewW, viewH, pageW, pageH)

    assertEquals(100, PageNavigationEngine.computeZoomPercent(fitScale, fitScale))
    assertEquals(
      PageLayoutMode.SINGLE_PAGE,
      PageNavigationEngine.resolvePageLayoutMode(fitScale * 0.50f, viewW, viewH, pageW, pageH),
    )
    assertEquals(
      PageLayoutMode.SINGLE_PAGE,
      PageNavigationEngine.resolvePageLayoutMode(fitScale, viewW, viewH, pageW, pageH),
    )

    assertEquals(101, PageNavigationEngine.computeZoomPercent(fitScale * 1.01f, fitScale))
    assertEquals(
      PageLayoutMode.CONTINUOUS_HORIZONTAL,
      PageNavigationEngine.resolvePageLayoutMode(fitScale * 1.01f, viewW, viewH, pageW, pageH),
    )
    assertEquals(
      PageLayoutMode.CONTINUOUS_HORIZONTAL,
      PageNavigationEngine.resolvePageLayoutMode(fitScale * 1.75f, viewW, viewH, pageW, pageH),
    )
  }

  // 2. Single Page Mode (<= 100%): centered single page, horizontal swipes only, no continuous adjacent drag
  @Test
  fun singlePageModeAt100PercentOrBelow_centersPageAndUsesHorizontalSwipeOnly() {
    val totalPages = 4
    val viewW = 1080f
    val viewH = 1920f
    val vpController = ViewportController().apply {
      fitToPage(viewW, viewH, pageW, pageH)
    }

    val centered = PageNavigationEngine.computeCenteredSinglePageViewport(
      scale = vpController.state.scale,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
    )
    assertEquals((viewW - pageW * vpController.state.scale) * 0.5f, centered.offsetX, 0.01f)
    assertEquals((viewH - pageH * vpController.state.scale) * 0.5f, centered.offsetY, 0.01f)

    // Continuous drag at 100% in Single Page Mode must NOT silently switch pages mid-drag
    val scrollRes = PageNavigationEngine.applyScrollDelta(
      currentViewport = centered,
      dxPx = -320f,
      dyPx = 0f,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      activePageIndex = 1,
      totalPageCount = totalPages,
      direction = PageNavigationDirection.HORIZONTAL,
      isInfiniteCanvas = false,
    )
    assertFalse(scrollRes.pageChanged)
    assertEquals(1, scrollRes.activePageIndex)

    // Horizontal swipe navigates to next/previous existing page; vertical swipe does NOT switch pages
    val startState = PageNavigationEngine.captureGestureStartBoundaryState(
      activePageIndex = 1,
      totalPageCount = totalPages,
      viewport = centered,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
    )
    val swipeNext = PageNavigationEngine.detectQuickPageSwipe(
      activePageIndex = 1,
      totalPageCount = totalPages,
      direction = PageNavigationDirection.HORIZONTAL,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startState,
      totalDxPx = -220f,
      totalDyPx = -12f,
      density = 2f,
    )
    assertEquals(1, swipeNext)

    val swipePrev = PageNavigationEngine.detectQuickPageSwipe(
      activePageIndex = 1,
      totalPageCount = totalPages,
      direction = PageNavigationDirection.HORIZONTAL,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startState,
      totalDxPx = 220f,
      totalDyPx = 8f,
      density = 2f,
    )
    assertEquals(-1, swipePrev)

    val verticalSwipe = PageNavigationEngine.detectQuickPageSwipe(
      activePageIndex = 1,
      totalPageCount = totalPages,
      direction = PageNavigationDirection.VERTICAL,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startState,
      totalDxPx = 0f,
      totalDyPx = -300f,
      density = 2f,
    )
    assertEquals(0, verticalSwipe)
  }

  // 3. Navigate from Page 1 to an existing Page 2 without creating duplicates
  @Test
  fun navigateFromPage1ToExistingPage2_neverCreatesDuplicatePage_andDisplaysExistingPage2() {
    val totalPages = 2
    val activePageIndex = 0 // On Page 1 while Page 2 already exists

    assertFalse(
      PageNavigationEngine.canCreatePageByEdgeDrag(
        activePageIndex = activePageIndex,
        totalPageCount = totalPages,
        isReadOnly = false,
        isInfiniteCanvas = false,
      ),
    )
    assertFalse(
      EdgeDragMath.canCreatePageAtBoundary(
        activePageIndex = activePageIndex,
        totalPageCount = totalPages,
        isReadOnly = false,
        isInfiniteCanvas = false,
      ),
    )

    val viewW = 1080f
    val viewH = 1920f
    val vpController = ViewportController().apply {
      fitToPage(viewW, viewH, pageW, pageH)
    }
    val startState = PageNavigationEngine.captureGestureStartBoundaryState(
      activePageIndex = activePageIndex,
      totalPageCount = totalPages,
      viewport = vpController.state,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
    )

    // Even if user drags far left (-400px) or far right (+400px) on Page 1, edge-drag overscroll MUST NOT trigger
    val evalDragLeft = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = activePageIndex,
      totalPageCount = totalPages,
      isReadOnly = false,
      isInfiniteCanvas = false,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startState,
      totalDxPx = -400f,
      totalDyPx = 0f,
      density = 2f,
    )
    assertEquals(EdgeDragDirection.NONE, evalDragLeft.direction)
    assertFalse(evalDragLeft.shouldCommit)

    val evalDragRight = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = activePageIndex,
      totalPageCount = totalPages,
      isReadOnly = false,
      isInfiniteCanvas = false,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startState,
      totalDxPx = 400f,
      totalDyPx = 0f,
      density = 2f,
    )
    assertEquals(EdgeDragDirection.NONE, evalDragRight.direction)
    assertFalse(evalDragRight.shouldCommit)

    // Quick swipe from Page 1 moves directly to existing Page 2 (index 1)
    val swipeDelta = PageNavigationEngine.detectQuickPageSwipe(
      activePageIndex = activePageIndex,
      totalPageCount = totalPages,
      direction = PageNavigationDirection.HORIZONTAL,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startState,
      totalDxPx = -220f,
      totalDyPx = -10f,
      density = 2f,
    )
    assertEquals(1, swipeDelta)
    assertEquals(1, activePageIndex + swipeDelta)
  }

  // 4. Continuous Pages Mode (>= 101%): seamless horizontal scrolling forward/backward & NO vertical page scrolling
  @Test
  fun continuousPagesModeAt101PercentOrAbove_scrollsHorizontallyForwardAndBackwardWithNoVerticalPageScrolling() {
    val totalPages = 4
    val viewW = 1200f
    val viewH = 1600f
    val fitScale = PageNavigationEngine.computeFitToPageScale(viewW, viewH, pageW, pageH)
    val zoomedScale = fitScale * 1.45f // 145% -> CONTINUOUS_HORIZONTAL

    assertEquals(
      PageLayoutMode.CONTINUOUS_HORIZONTAL,
      PageNavigationEngine.resolvePageLayoutMode(zoomedScale, viewW, viewH, pageW, pageH),
    )

    var currentIndex = 0
    val customVerticalReadingOffsetY = -180f
    var currentVp = ViewportState(
      scale = zoomedScale,
      offsetX = 0f,
      offsetY = customVerticalReadingOffsetY,
    )

    // Vertical drag MUST NOT transition pages in Continuous Pages Mode (vertical page scrolling disabled!)
    for (step in 1..25) {
      val vRes = PageNavigationEngine.applyScrollDelta(
        currentViewport = currentVp,
        dxPx = 0f,
        dyPx = -140f,
        viewWidthPx = viewW,
        viewHeightPx = viewH,
        pageWidthPt = pageW,
        pageHeightPt = pageH,
        activePageIndex = currentIndex,
        totalPageCount = totalPages,
        direction = PageNavigationDirection.VERTICAL,
        isInfiniteCanvas = false,
      )
      assertFalse(vRes.pageChanged)
      assertEquals(0, vRes.activePageIndex)
    }

    // Scroll continuously horizontally forward from Page 1 (index 0) -> Page 2 -> Page 3 -> Page 4 (index 3)
    for (step in 1..120) {
      val res = PageNavigationEngine.applyScrollDelta(
        currentViewport = currentVp,
        dxPx = -95f,
        dyPx = 0f,
        viewWidthPx = viewW,
        viewHeightPx = viewH,
        pageWidthPt = pageW,
        pageHeightPt = pageH,
        activePageIndex = currentIndex,
        totalPageCount = totalPages,
        direction = PageNavigationDirection.HORIZONTAL,
        isInfiniteCanvas = false,
      )
      currentVp = res.viewport
      currentIndex = res.activePageIndex
      assertEquals(zoomedScale, currentVp.scale, 0.0001f)
      assertEquals(customVerticalReadingOffsetY, currentVp.offsetY, 0.0001f)
    }
    assertEquals(3, currentIndex)

    // Scroll continuously horizontally backward from Page 4 (index 3) -> Page 3 -> Page 2 -> Page 1 (index 0)
    for (step in 1..130) {
      val res = PageNavigationEngine.applyScrollDelta(
        currentViewport = currentVp,
        dxPx = 95f,
        dyPx = 0f,
        viewWidthPx = viewW,
        viewHeightPx = viewH,
        pageWidthPt = pageW,
        pageHeightPt = pageH,
        activePageIndex = currentIndex,
        totalPageCount = totalPages,
        direction = PageNavigationDirection.HORIZONTAL,
        isInfiniteCanvas = false,
      )
      currentVp = res.viewport
      currentIndex = res.activePageIndex
      assertEquals(zoomedScale, currentVp.scale, 0.0001f)
      assertEquals(customVerticalReadingOffsetY, currentVp.offsetY, 0.0001f)
    }
    assertEquals(0, currentIndex)
  }

  // 5. Smooth automatic transition across 100% <-> 101% preserves current page and zoom focus
  @Test
  fun transitionAcross100To101Threshold_preservesCurrentPageAndZoomFocusWithoutJump() {
    val viewW = 1080f
    val viewH = 1920f
    val fitScale = PageNavigationEngine.computeFitToPageScale(viewW, viewH, pageW, pageH)
    val startCentered = PageNavigationEngine.computeCenteredSinglePageViewport(
      scale = fitScale,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
    )

    // Zoom in across 100% -> 140% around viewport center -> switches to CONTINUOUS_HORIZONTAL preserving focus
    val vpController = ViewportController().apply { restore(startCentered) }
    vpController.setScaleAround(fitScale * 1.40f, viewW * 0.5f, viewH * 0.5f)
    val zoomedIn = PageNavigationEngine.adjustViewportAfterZoom(
      newViewport = vpController.state,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      isInfiniteCanvas = false,
    )
    assertEquals(
      PageLayoutMode.CONTINUOUS_HORIZONTAL,
      PageNavigationEngine.resolvePageLayoutMode(zoomedIn.scale, viewW, viewH, pageW, pageH),
    )
    assertEquals(fitScale * 1.40f, zoomedIn.scale, 0.001f)

    // Zoom back down to 100% -> automatically returns to centered SINGLE_PAGE mode
    vpController.setScaleAround(fitScale, viewW * 0.5f, viewH * 0.5f)
    val zoomedOutTo100 = PageNavigationEngine.adjustViewportAfterZoom(
      newViewport = vpController.state,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      isInfiniteCanvas = false,
    )
    assertEquals(
      PageLayoutMode.SINGLE_PAGE,
      PageNavigationEngine.resolvePageLayoutMode(zoomedOutTo100.scale, viewW, viewH, pageW, pageH),
    )
    assertEquals((viewW - pageW * fitScale) * 0.5f, zoomedOutTo100.offsetX, 0.05f)
    assertEquals((viewH - pageH * fitScale) * 0.5f, zoomedOutTo100.offsetY, 0.05f)
  }

  // 6. Reach the final page during a multi-page scroll without creating duplicates
  @Test
  fun reachingFinalPageDuringScrollGesture_neverTriggersAccidentalPageCreation() {
    val totalPages = 3
    val viewW = 1080f
    val viewH = 1920f
    val vpController = ViewportController().apply {
      fitToPage(viewW, viewH, pageW, pageH)
    }

    val startStateOnPage2 = PageNavigationEngine.captureGestureStartBoundaryState(
      activePageIndex = 1,
      totalPageCount = totalPages,
      viewport = vpController.state,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
    )
    assertFalse(startStateOnPage2.startedOnFinalPage)

    val evaluation = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = 2,
      totalPageCount = totalPages,
      isReadOnly = false,
      isInfiniteCanvas = false,
      didNavigateDuringGesture = true,
      didScaleDuringGesture = false,
      startState = startStateOnPage2,
      totalDxPx = -500f,
      totalDyPx = 0f,
      density = 2f,
    )
    assertEquals(EdgeDragDirection.NONE, evaluation.direction)
    assertEquals(0f, evaluation.progress, 0.001f)
    assertFalse(evaluation.shouldCommit)
  }

  // 7. Intentionally create a new page on the final page using edge drag (Right & Down), cancel discards preview
  @Test
  fun intentionalEdgeDragOnFinalPageBoundary_previewsAndCommitsOrCancelsCleanly() {
    val totalPages = 2
    val finalPageIndex = 1
    val viewW = 1080f
    val viewH = 1920f
    val vpController = ViewportController().apply {
      fitToPage(viewW, viewH, pageW, pageH)
    }

    assertTrue(
      PageNavigationEngine.canCreatePageByEdgeDrag(
        activePageIndex = finalPageIndex,
        totalPageCount = totalPages,
        isReadOnly = false,
        isInfiniteCanvas = false,
      ),
    )

    val startStateOnFinalPage = PageNavigationEngine.captureGestureStartBoundaryState(
      activePageIndex = finalPageIndex,
      totalPageCount = totalPages,
      viewport = vpController.state,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
    )
    assertTrue(startStateOnFinalPage.startedOnFinalPage)
    assertTrue(startStateOnFinalPage.wasAtRightBoundary)
    assertTrue(startStateOnFinalPage.wasAtBottomBoundary)

    // Small drag within dead zone -> no preview, no commit
    val smallPull = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = finalPageIndex,
      totalPageCount = totalPages,
      isReadOnly = false,
      isInfiniteCanvas = false,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startStateOnFinalPage,
      totalDxPx = -50f,
      totalDyPx = 0f,
      density = 2f,
    )
    assertEquals(EdgeDragDirection.NONE, smallPull.direction)
    assertFalse(smallPull.shouldCommit)

    // Mid pull past dead zone -> shows RIGHT preview; releasing early cancels without creating a page
    val midPullRight = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = finalPageIndex,
      totalPageCount = totalPages,
      isReadOnly = false,
      isInfiniteCanvas = false,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startStateOnFinalPage,
      totalDxPx = -170f,
      totalDyPx = 0f,
      density = 2f,
    )
    assertEquals(EdgeDragDirection.RIGHT, midPullRight.direction)
    assertTrue(midPullRight.progress in 0.2f..0.9f)
    assertFalse(midPullRight.shouldCommit)

    // Full intentional pull beyond right boundary -> commits RIGHT page creation
    val fullPullRight = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = finalPageIndex,
      totalPageCount = totalPages,
      isReadOnly = false,
      isInfiniteCanvas = false,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startStateOnFinalPage,
      totalDxPx = -300f,
      totalDyPx = 0f,
      density = 2f,
    )
    assertEquals(EdgeDragDirection.RIGHT, fullPullRight.direction)
    assertTrue(fullPullRight.progress >= 1.0f)
    assertTrue(fullPullRight.shouldCommit)

    // When configured HORIZONTAL, pulling beyond bottom boundary MUST NOT trigger creation
    val ignoredDownInHorizontal = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = finalPageIndex,
      totalPageCount = totalPages,
      isReadOnly = false,
      isInfiniteCanvas = false,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startStateOnFinalPage,
      totalDxPx = 0f,
      totalDyPx = -300f,
      density = 2f,
      direction = PageNavigationDirection.HORIZONTAL,
    )
    assertEquals(EdgeDragDirection.NONE, ignoredDownInHorizontal.direction)
    assertFalse(ignoredDownInHorizontal.shouldCommit)

    // When configured VERTICAL, pulling beyond bottom boundary commits DOWN page creation
    val fullPullDown = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = finalPageIndex,
      totalPageCount = totalPages,
      isReadOnly = false,
      isInfiniteCanvas = false,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startStateOnFinalPage,
      totalDxPx = 0f,
      totalDyPx = -300f,
      density = 2f,
      direction = PageNavigationDirection.VERTICAL,
    )
    assertEquals(EdgeDragDirection.DOWN, fullPullDown.direction)
    assertTrue(fullPullDown.progress >= 1.0f)
    assertTrue(fullPullDown.shouldCommit)

    // When configured VERTICAL, pulling beyond right boundary MUST NOT trigger creation
    val ignoredRightInVertical = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = finalPageIndex,
      totalPageCount = totalPages,
      isReadOnly = false,
      isInfiniteCanvas = false,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startStateOnFinalPage,
      totalDxPx = -300f,
      totalDyPx = 0f,
      density = 2f,
      direction = PageNavigationDirection.VERTICAL,
    )
    assertEquals(EdgeDragDirection.NONE, ignoredRightInVertical.direction)
    assertFalse(ignoredRightInVertical.shouldCommit)

    // Dragging backward toward Page 1 on the final page MUST NOT trigger creation
    val backwardDrag = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = finalPageIndex,
      totalPageCount = totalPages,
      isReadOnly = false,
      isInfiniteCanvas = false,
      didNavigateDuringGesture = false,
      didScaleDuringGesture = false,
      startState = startStateOnFinalPage,
      totalDxPx = 300f,
      totalDyPx = 0f,
      density = 2f,
    )
    assertEquals(EdgeDragDirection.NONE, backwardDrag.direction)
    assertFalse(backwardDrag.shouldCommit)
  }

  // 8. Cast View follows Single Page (<=100%) vs Continuous Horizontal (>=101%) in Default mode,
  // and strictly Single Page Mode in Locked mode regardless of host zoom.
  @Test
  fun castViewLayoutMode_matchesZoomInDefaultMode_andAlwaysUsesSinglePageInLockedMode() {
    val hostW = 1200f
    val hostH = 1800f
    val hostFit = PageNavigationEngine.computeFitToPageScale(hostW, hostH, pageW, pageH)

    // Default mode at 100% -> Single Page Mode
    val defaultAt100 = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.DEFAULT,
      hostViewport = ViewportState(scale = hostFit, offsetX = 0f, offsetY = 0f),
      hostCanvasWidthPx = hostW,
      hostCanvasHeightPx = hostH,
    )
    assertEquals(100, defaultAt100.zoomPercent)
    assertEquals(PageLayoutMode.SINGLE_PAGE, defaultAt100.pageLayoutMode)

    // Default mode at 150% -> Continuous Horizontal Pages Mode
    val defaultAt150 = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.DEFAULT,
      hostViewport = ViewportState(scale = hostFit * 1.50f, offsetX = -120f, offsetY = -80f),
      hostCanvasWidthPx = hostW,
      hostCanvasHeightPx = hostH,
    )
    assertEquals(150, defaultAt150.zoomPercent)
    assertEquals(PageLayoutMode.CONTINUOUS_HORIZONTAL, defaultAt150.pageLayoutMode)

    // Locked mode with host zoomed to 250% -> ALWAYS 100% Single Page Mode
    val lockedAtHost250 = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.LOCKED,
      hostViewport = ViewportState(scale = hostFit * 2.50f, offsetX = -320f, offsetY = -200f),
      hostCanvasWidthPx = hostW,
      hostCanvasHeightPx = hostH,
    )
    assertTrue(lockedAtHost250.isLockedTo100Percent)
    assertEquals(100, lockedAtHost250.zoomPercent)
    assertEquals(PageLayoutMode.SINGLE_PAGE, lockedAtHost250.pageLayoutMode)
  }

  // 9. Contextual Bottom Bar mode isolation & inactivity auto-hide timer
  @Test
  fun contextualBottomBar_zoomInteractionActivatesZoomModeOnly_andAutoHideTimerResetsOnInteraction() {
    val machine = ContextualBottomBarStateMachine(autoHideDelayMs = 3000L)
    assertEquals(ContextualBottomBarMode.HIDDEN, machine.mode)

    // Zoom interaction activates ZOOM mode (never PAGE_NAVIGATION)
    assertEquals(ContextualBottomBarMode.ZOOM, machine.onZoomInteraction(1000L))
    // Undo/Redo preserves ZOOM mode and resets inactivity timer
    assertEquals(ContextualBottomBarMode.ZOOM, machine.onUndoRedoInteraction(3200L))
    assertEquals(ContextualBottomBarMode.ZOOM, machine.evaluateTimeout(5500L))
    // After 3000ms of inactivity since 3200L -> hides automatically
    assertEquals(ContextualBottomBarMode.HIDDEN, machine.evaluateTimeout(6250L))

    // Page navigation interaction activates PAGE_NAVIGATION mode
    assertEquals(ContextualBottomBarMode.PAGE_NAVIGATION, machine.onPageNavigationInteraction(7000L))
    assertEquals(ContextualBottomBarMode.PAGE_NAVIGATION, machine.evaluateTimeout(9500L))
    assertEquals(ContextualBottomBarMode.HIDDEN, machine.evaluateTimeout(10100L))
  }

  // 10. Verify handwriting and lasso operations remain unaffected
  @Test
  fun handwritingAndLassoOperations_remainUnaffectedByPageNavigationSystem() {
    val rawPoints = listOf(
      StrokePoint(80f, 120f, pressure = 0.5f),
      StrokePoint(120f, 130f, pressure = 0.6f),
      StrokePoint(160f, 145f, pressure = 0.7f),
      StrokePoint(210f, 160f, pressure = 0.65f),
    )
    val smoothed = StrokeGeometry.smoothPoints(rawPoints, smoothingFactor = 0.35f)
    val compressed = StrokeGeometry.compressStrokePoints(smoothed)
    assertTrue(compressed.size >= 2)

    val stroke = InkStroke(
      id = "stroke_page_1",
      tool = StrokeToolType.PEN,
      colorArgb = 0xFF171A21L,
      baseWidthPt = 2.6f,
      points = compressed,
    )
    val payload = PageContentPayload(
      pageId = "p1",
      documentId = "doc1",
      strokes = listOf(stroke),
    )

    val lassoPolygon = listOf(
      Point2D(60f, 100f),
      Point2D(240f, 100f),
      Point2D(240f, 190f),
      Point2D(60f, 190f),
    )
    val selection = LassoEngine.selectFreeform(payload, lassoPolygon, SelectionFilter())
    assertFalse(selection.isEmpty)
    assertTrue("stroke_page_1" in selection.strokeIds)

    val translated = LassoEngine.translateSelection(payload, selection, dx = 35f, dy = -20f)
    val movedFirst = translated.strokes.first().points.first()
    assertNotNull(movedFirst)
    assertEquals(rawPoints.first().x + 35f, movedFirst.x, 0.5f)
    assertEquals(rawPoints.first().y - 20f, movedFirst.y, 0.5f)
  }
}
