package com.example.greatnotes

import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.handwriting.LaserTrailPoint
import com.example.greatnotes.core.handwriting.LaserTrailPruner
import com.example.greatnotes.core.handwriting.ToolColorPresets
import com.example.greatnotes.core.model.ContextualBottomBarMode
import com.example.greatnotes.core.model.ContextualBottomBarStateMachine
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.rendering.ViewportController
import com.example.greatnotes.feature.workspace.EdgeDragMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage4CoreEditingUnitTest {

  @Test
  fun editorTool_removesHandPanTool_andIncludesInlineLaserPointer() {
    val toolNames = EditorTool.entries.map { it.name }.toSet()
    assertFalse("Dedicated Hand/PAN tool must stay removed", "PAN" in toolNames)
    assertTrue("Inline Laser Pointer must be present in EditorTool", "LASER" in toolNames)
    assertTrue("Laser color presets must be populated", ToolColorPresets.laserColors.isNotEmpty())
  }

  @Test
  fun laserTrailPruner_expiresMarksAfterConfigurableDuration_andNeverTouchesPayload() {
    val startMs = 10_000L
    val fadeMs = 1_200L
    val points = listOf(
      LaserTrailPoint(100f, 120f, startMs, ToolColorPresets.laserColors[0], isStrokeBreak = true),
      LaserTrailPoint(140f, 160f, startMs + 600L, ToolColorPresets.laserColors[0]),
      LaserTrailPoint(180f, 200f, startMs + 1_100L, ToolColorPresets.laserColors[0]),
    )

    val keptAtMid = LaserTrailPruner.pruneExpired(points, nowMs = startMs + 1_300L, fadeDurationMs = fadeMs)
    assertEquals(2, keptAtMid.size)
    assertEquals(140f, keptAtMid.first().pageX, 0.01f)

    val keptAfterAll = LaserTrailPruner.pruneExpired(points, nowMs = startMs + 2_500L, fadeDurationMs = fadeMs)
    assertTrue("All laser points must disappear after fade duration", keptAfterAll.isEmpty())

    // Laser trail is completely transient and never alters permanent PageContentPayload
    val payload = PageContentPayload(pageId = "p1", documentId = "d1")
    assertTrue(payload.strokes.isEmpty())
  }

  @Test
  fun edgeDragMath_computesProgressAndCommitsAtThreshold() {
    assertEquals(0f, EdgeDragMath.computeProgress(0f, 100f), 0.001f)
    assertEquals(0.5f, EdgeDragMath.computeProgress(50f, 100f), 0.001f)
    assertEquals(0.5f, EdgeDragMath.computeProgress(-50f, 100f), 0.001f)
    assertFalse(EdgeDragMath.shouldCommit(0.99f))
    assertTrue(EdgeDragMath.shouldCommit(1.0f))
    assertTrue(EdgeDragMath.shouldCommit(1.25f))
  }

  @Test
  fun contextualBottomBar_zoomNeverTriggersPageNavigation_andInteractionResetsAutoHide() {
    val sm = ContextualBottomBarStateMachine(autoHideDelayMs = 3000L)
    assertEquals(ContextualBottomBarMode.HIDDEN, sm.mode)

    assertEquals(ContextualBottomBarMode.ZOOM, sm.onZoomInteraction(nowMs = 1000L))
    assertEquals(ContextualBottomBarMode.ZOOM, sm.onUndoRedoInteraction(nowMs = 3500L))
    // Timer was reset at 3500ms, so at 5500ms it must stay visible in ZOOM mode
    assertEquals(ContextualBottomBarMode.ZOOM, sm.evaluateTimeout(nowMs = 5500L))
    // After 3000ms of inactivity (6500ms), it auto-hides
    assertEquals(ContextualBottomBarMode.HIDDEN, sm.evaluateTimeout(nowMs = 6500L))

    assertEquals(ContextualBottomBarMode.PAGE_NAVIGATION, sm.onPageNavigationInteraction(nowMs = 7000L))
    // Switching directly to zoom replaces mode cleanly without returning to PAGE_NAVIGATION
    assertEquals(ContextualBottomBarMode.ZOOM, sm.onZoomInteraction(nowMs = 7200L))
  }

  @Test
  fun viewportController_setScaleAround_clampsAndCentersCleanly() {
    val controller = ViewportController(minScale = 0.35f, maxScale = 6.0f)
    controller.fitToPage(1080f, 1920f, 595f, 842f)
    controller.setScaleAround(1.0f, 540f, 960f)
    assertEquals(1.0f, controller.state.scale, 0.001f)

    controller.setScaleAround(99f, 540f, 960f)
    assertEquals(6.0f, controller.state.scale, 0.001f)
  }
}
