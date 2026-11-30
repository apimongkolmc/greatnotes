package com.example.greatnotes

import com.example.greatnotes.core.handwriting.LassoEngine
import com.example.greatnotes.core.handwriting.SelectionFilter
import com.example.greatnotes.core.handwriting.StrokeGeometry
import com.example.greatnotes.core.model.EdgeDragDirection
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PageNavigationDirection
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.model.ViewportState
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

  // 1. Navigate from Page 1 to an existing Page 2 without creating duplicates
  @Test
  fun navigateFromPage1ToExistingPage2_neverCreatesDuplicatePage_andDisplaysExistingPage2() {
    val totalPages = 2
    val activePageIndex = 0 // On Page 1 while Page 2 already exists

    // Edge-drag page creation must be strictly disabled on Page 1 when Page 2 exists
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

    // Quick swipe or continuous scroll from Page 1 moves directly to existing Page 2 (index 1)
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

  // 2 & 3. Continuous scroll through multiple existing pages (1 -> 2 -> 3 -> 4) and back (4 -> 3 -> 2 -> 1)
  @Test
  fun continuousScroll_forwardAndBackwardAcrossMultiplePages_isSeamlessWithZeroJump() {
    val totalPages = 4
    val viewW = 1200f
    val viewH = 1600f
    val vpController = ViewportController().apply {
      fitToPage(viewW, viewH, pageW, pageH)
    }

    var currentIndex = 0
    var currentVp = vpController.state
    val initialScale = currentVp.scale
    val initialOffsetY = currentVp.offsetY

    // Scroll continuously forward from Page 1 (index 0) through Page 2, Page 3, to Page 4 (index 3)
    for (step in 1..60) {
      val res = PageNavigationEngine.applyScrollDelta(
        currentViewport = currentVp,
        dxPx = -85f,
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
      // Zoom scale and orthogonal Y position must remain preserved throughout
      assertEquals(initialScale, currentVp.scale, 0.0001f)
      assertEquals(initialOffsetY, currentVp.offsetY, 0.0001f)
    }

    // Reached final existing page (Page 4, index 3) without exceeding totalPages
    assertEquals(3, currentIndex)

    // Now scroll continuously backward from Page 4 (index 3) all the way back to Page 1 (index 0)
    for (step in 1..65) {
      val res = PageNavigationEngine.applyScrollDelta(
        currentViewport = currentVp,
        dxPx = 85f,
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
      assertEquals(initialScale, currentVp.scale, 0.0001f)
      assertEquals(initialOffsetY, currentVp.offsetY, 0.0001f)
    }

    // Back at Page 1 (index 0) and clamped cleanly on settle
    assertEquals(0, currentIndex)
    val settled = PageNavigationEngine.settleViewportToPageBounds(
      currentViewport = currentVp,
      viewWidthPx = viewW,
      viewHeightPx = viewH,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      isInfiniteCanvas = false,
    )
    val expectedCenterX = (viewW - pageW * initialScale) * 0.5f
    assertEquals(expectedCenterX, settled.offsetX, 0.01f)
  }

  // 4. Reach the final page during a multi-page scroll without creating duplicates
  @Test
  fun reachingFinalPageDuringScrollGesture_neverTriggersAccidentalPageCreation() {
    val totalPages = 3
    val viewW = 1080f
    val viewH = 1920f
    val vpController = ViewportController().apply {
      fitToPage(viewW, viewH, pageW, pageH)
    }

    // Gesture starts on Page 2 (index 1) and scrolls into Page 3 (index 2, the final page)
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

    // Even after reaching activePageIndex = 2 during the same gesture, evaluateEdgeDragOverscroll must refuse to fire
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

  // 5. Intentionally create a new page on the final page using the designated edge gesture (Right and Down)
  @Test
  fun intentionalEdgeDragOnFinalPageBoundary_previewsAndCommitsNewPage() {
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

    // Mid pull past dead zone -> shows RIGHT preview, not yet ready to commit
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

    // Full intentional pull beyond bottom boundary -> commits DOWN page creation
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
    )
    assertEquals(EdgeDragDirection.DOWN, fullPullDown.direction)
    assertTrue(fullPullDown.progress >= 1.0f)
    assertTrue(fullPullDown.shouldCommit)

    // Dragging backward (rightward / downward) toward Page 1 on the final page MUST NOT trigger creation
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

  // 6. Different zoom levels & screen orientations (Portrait & Landscape, Horizontal & Vertical)
  @Test
  fun scrollingAcrossZoomLevelsAndOrientations_preservesZoomScaleAndOrthogonalCanvasPosition() {
    val totalPages = 3
    // 1. Portrait (1080 x 1920) with Vertical navigation at 2.4x deep zoom (page width 1428px > screen 1080px)
    val portraitW = 1080f
    val portraitH = 1920f
    val deepZoomScale = 2.4f
    val customHorizontalReadingOffsetX = -140f // User panned to a specific column while zoomed wider than screen

    val minEndYPortrait = PageNavigationEngine.computeMinEndOffsetPx(portraitH, pageH, deepZoomScale)
    var vp = ViewportState(
      scale = deepZoomScale,
      offsetX = customHorizontalReadingOffsetX,
      offsetY = minEndYPortrait,
    )
    var pageIdx = 0

    // Scroll down into Page 2 in Vertical mode
    for (step in 1..20) {
      val res = PageNavigationEngine.applyScrollDelta(
        currentViewport = vp,
        dxPx = 0f,
        dyPx = -120f,
        viewWidthPx = portraitW,
        viewHeightPx = portraitH,
        pageWidthPt = pageW,
        pageHeightPt = pageH,
        activePageIndex = pageIdx,
        totalPageCount = totalPages,
        direction = PageNavigationDirection.VERTICAL,
        isInfiniteCanvas = false,
      )
      vp = res.viewport
      pageIdx = res.activePageIndex
      if (res.pageChanged) break
    }

    assertEquals(1, pageIdx)
    // Zoom level (2.4x) and horizontal reading position (-140f) are strictly preserved!
    assertEquals(deepZoomScale, vp.scale, 0.0001f)
    assertEquals(customHorizontalReadingOffsetX, vp.offsetX, 0.0001f)

    // 2. Landscape (1920 x 1080) with Horizontal navigation at 2.4x deep zoom (page height 1891.2px > screen 1080px)
    val landscapeW = 1920f
    val landscapeH = 1080f
    val customVerticalReadingOffsetY = -220f
    val minEndXLandscape = PageNavigationEngine.computeMinEndOffsetPx(landscapeW, pageW, deepZoomScale)
    var landscapeVp = ViewportState(
      scale = deepZoomScale,
      offsetX = minEndXLandscape,
      offsetY = customVerticalReadingOffsetY,
    )
    var landscapePageIdx = 0
    for (step in 1..20) {
      val res = PageNavigationEngine.applyScrollDelta(
        currentViewport = landscapeVp,
        dxPx = -120f,
        dyPx = 0f,
        viewWidthPx = landscapeW,
        viewHeightPx = landscapeH,
        pageWidthPt = pageW,
        pageHeightPt = pageH,
        activePageIndex = landscapePageIdx,
        totalPageCount = totalPages,
        direction = PageNavigationDirection.HORIZONTAL,
        isInfiniteCanvas = false,
      )
      landscapeVp = res.viewport
      landscapePageIdx = res.activePageIndex
      if (res.pageChanged) break
    }
    assertEquals(1, landscapePageIdx)
    assertEquals(deepZoomScale, landscapeVp.scale, 0.0001f)
    assertEquals(customVerticalReadingOffsetY, landscapeVp.offsetY, 0.0001f)

    // 3. Also verify computeAlignedViewportForPageChange preserves zoom and orthogonal offset
    val alignedNext = PageNavigationEngine.computeAlignedViewportForPageChange(
      currentViewport = vp,
      viewWidthPx = portraitW,
      viewHeightPx = portraitH,
      targetPageWidthPt = pageW,
      targetPageHeightPt = pageH,
      direction = PageNavigationDirection.VERTICAL,
      goingForward = true,
    )
    assertEquals(deepZoomScale, alignedNext.scale, 0.0001f)
    assertEquals(customHorizontalReadingOffsetX, alignedNext.offsetX, 0.0001f)
  }

  // 7. Verify handwriting and lasso operations remain unaffected
  @Test
  fun handwritingAndLassoOperations_remainUnaffectedByScrollingEnhancements() {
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

    // Freeform lasso around the handwriting stroke selects and translates it accurately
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
