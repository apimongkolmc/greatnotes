package com.example.greatnotes

import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.ContextualBottomBarMode
import com.example.greatnotes.core.model.ContextualBottomBarStateMachine
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageNavigationDirection
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.TapeStripObject
import com.example.greatnotes.core.model.ToolbarDockPosition
import com.example.greatnotes.core.rendering.SpatialCuller
import com.example.greatnotes.core.storage.GreatnotesSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage3FoundationUnitTest {

  @Test
  fun contextualBottomBarStateMachine_enforcesModeIsolationAndAutoHideTimer() {
    val sm = ContextualBottomBarStateMachine(autoHideDelayMs = 3000L)
    assertEquals(ContextualBottomBarMode.HIDDEN, sm.mode)

    // Zoom triggers ZOOM mode, never PAGE_NAVIGATION
    assertEquals(ContextualBottomBarMode.ZOOM, sm.onZoomInteraction(nowMs = 1000L))
    assertFalse(sm.shouldAutoHide(nowMs = 3500L))

    // Undo/Redo extends timer while preserving ZOOM mode
    assertEquals(ContextualBottomBarMode.ZOOM, sm.onUndoRedoInteraction(nowMs = 3500L))
    assertFalse(sm.shouldAutoHide(nowMs = 6000L))
    assertTrue(sm.shouldAutoHide(nowMs = 6500L))
    assertEquals(ContextualBottomBarMode.HIDDEN, sm.evaluateTimeout(nowMs = 6500L))

    // Page navigation triggers PAGE_NAVIGATION mode and hides after inactivity
    assertEquals(ContextualBottomBarMode.PAGE_NAVIGATION, sm.onPageNavigationInteraction(nowMs = 10_000L))
    assertEquals(ContextualBottomBarMode.PAGE_NAVIGATION, sm.evaluateTimeout(nowMs = 12_999L))
    assertEquals(ContextualBottomBarMode.HIDDEN, sm.evaluateTimeout(nowMs = 13_000L))
  }

  @Test
  fun spatialCuller_filtersOutOffscreenInfiniteCanvasObjectsAndKeepsIntersectingOnes() {
    val viewport = CanvasRect(left = 0f, top = 0f, right = 600f, bottom = 800f)

    val insideStroke = InkStroke(
      id = "s_in",
      points = listOf(StrokePoint(100f, 100f), StrokePoint(220f, 240f)),
    )
    val outsideStroke = InkStroke(
      id = "s_out",
      points = listOf(StrokePoint(-1500f, -1500f), StrokePoint(-1200f, -1200f)),
    )
    val crossingShape = ShapeObject(
      id = "sh_cross",
      type = ShapeType.RECTANGLE,
      startX = -100f,
      startY = 200f,
      endX = 50f,
      endY = 300f,
    )
    val farTape = TapeStripObject(
      id = "t_far",
      x = 2400f,
      y = 1800f,
      width = 120f,
      height = 30f,
    )

    assertTrue(SpatialCuller.strokeVisible(insideStroke, viewport))
    assertFalse(SpatialCuller.strokeVisible(outsideStroke, viewport))
    assertTrue(SpatialCuller.shapeVisible(crossingShape, viewport))
    assertFalse(SpatialCuller.tapeVisible(farTape, viewport))
    // Null viewport disables culling (used for full-page PDF export)
    assertTrue(SpatialCuller.strokeVisible(outsideStroke, null))
    assertTrue(SpatialCuller.tapeVisible(farTape, null))
  }

  @Test
  fun greatnotesSettings_hasSafeStage3LocalFirstDefaults() {
    val defaults = GreatnotesSettings()
    assertEquals(ToolbarDockPosition.TOP, defaults.toolbarDockPosition)
    assertFalse(defaults.toolbarCollapsed)
    assertEquals(PageNavigationDirection.HORIZONTAL, defaults.pageNavigationDirection)
    assertEquals(1200L, defaults.laserFadeDurationMs)
    assertEquals(ExternalDisplayMode.PRESENTATION, defaults.externalDisplayMode)
  }
}
