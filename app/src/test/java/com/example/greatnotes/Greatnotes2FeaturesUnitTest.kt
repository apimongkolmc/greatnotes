package com.example.greatnotes

import com.example.greatnotes.core.display.CastFreezingPhase
import com.example.greatnotes.core.display.CastLifecycleOutputState
import com.example.greatnotes.core.display.ExternalDisplayEngine
import com.example.greatnotes.core.display.ExternalDisplayFrameSnapshot
import com.example.greatnotes.core.handwriting.DocumentHistoryManager
import com.example.greatnotes.core.handwriting.EraserEngine
import com.example.greatnotes.core.handwriting.EraserMode
import com.example.greatnotes.core.handwriting.LaserOverlaySnapshot
import com.example.greatnotes.core.handwriting.LaserPointerMode
import com.example.greatnotes.core.handwriting.PageMutationCommand
import com.example.greatnotes.core.handwriting.ShapeRecognizer
import com.example.greatnotes.core.handwriting.SharedLaserTimerEngine
import com.example.greatnotes.core.handwriting.ToolColorPresets
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.FloatingToolbarRepositionSession
import com.example.greatnotes.core.model.FloatingToolbarSnapBounds
import com.example.greatnotes.core.model.FloatingToolbarSnapEngine
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PrivacyScreenBackgroundPreset
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.model.ToolbarDockPosition
import com.example.greatnotes.feature.library.HomeHeaderActionSlot
import com.example.greatnotes.feature.library.HomeHeaderDensity
import com.example.greatnotes.feature.library.HomeHeaderLayoutEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Greatnotes2FeaturesUnitTest {

  // region 1. Laser Pointer 2.0 (Customizable Color, PowerPoint Dot, Writable, Shared 5s Timer)

  @Test
  fun laserPointer_supportsCustomizableColorsBeyondClassicRed() {
    assertTrue("Laser presets should provide multiple customizable colours", ToolColorPresets.laserColors.size >= 6)
    val customCyan = 0xFF00E5FFL
    val state = SharedLaserTimerEngine.updatePointerDot(
      current = LaserOverlaySnapshot(),
      pageX = 180f,
      pageY = 240f,
      colorArgb = customCyan,
      nowMs = 1_000L,
    )
    assertEquals(LaserPointerMode.POINTER, state.mode)
    assertNotNull(state.pointerDot)
    assertEquals(customCyan, state.pointerDot?.colorArgb)
    assertEquals(180f, state.pointerDot?.pageX)
    assertEquals(240f, state.pointerDot?.pageY)
    assertTrue("Pointer dot mode must not create writable strokes", state.writablePoints.isEmpty())

    val cleared = SharedLaserTimerEngine.clearPointerDot(state, nowMs = 1_250L)
    assertNull("Pointer dot clears cleanly on release", cleared.pointerDot)
  }

  @Test
  fun writableLaser_sharedFiveSecondTimer_resetsOnNewStrokeAndClearsAllTogether() {
    val startMs = 10_000L
    val blueLaser = 0xFF3B82F6L
    val emeraldLaser = 0xFF22C55EL

    // Stroke 1 starts the 5-second shared timer
    var state = SharedLaserTimerEngine.startWritableStroke(
      current = LaserOverlaySnapshot(),
      pageX = 50f,
      pageY = 60f,
      colorArgb = blueLaser,
      nowMs = startMs,
    )
    state = SharedLaserTimerEngine.continueWritableStroke(state, 90f, 110f, blueLaser, startMs + 100L)
    state = SharedLaserTimerEngine.finishWritableStroke(state, startMs + 200L)

    assertEquals(2, state.writablePoints.size)
    assertEquals(startMs + 200L, state.sharedTimerResetAtMs)
    assertFalse(state.isActivelyWriting)
    assertNull("Active tip dot hides once finger lifts", state.pointerDot)

    // At 4.0 seconds after stroke 1 finished (still under 5s), stroke 1 is still fully visible
    val midTime = startMs + 4_200L
    assertFalse(SharedLaserTimerEngine.isWritableMarksExpired(state, midTime))
    assertEquals(1f, SharedLaserTimerEngine.sharedMarksAlpha(state, midTime), 0.001f)

    // Stroke 2 begins at 4.0s after stroke 1 finished — resets the shared timer to 5s while KEEPING stroke 1!
    state = SharedLaserTimerEngine.startWritableStroke(state, 200f, 220f, emeraldLaser, midTime)
    state = SharedLaserTimerEngine.continueWritableStroke(state, 250f, 260f, emeraldLaser, midTime + 150L)
    state = SharedLaserTimerEngine.finishWritableStroke(state, midTime + 300L)

    val stroke2EndMs = midTime + 300L // startMs + 4_500L
    assertEquals("All previous strokes must remain visible when timer resets", 4, state.writablePoints.size)
    assertEquals(blueLaser, state.writablePoints[0].colorArgb)
    assertEquals(emeraldLaser, state.writablePoints[2].colorArgb)
    assertEquals(stroke2EndMs, state.sharedTimerResetAtMs)

    // At 8.5s after stroke 1 ended (4.0s after stroke 2 ended):
    // Even though stroke 1 is 8.5s old, BOTH strokes stay visible because they share ONE 5-second timer!
    val checkBothVisibleMs = stroke2EndMs + 4_000L
    assertFalse(SharedLaserTimerEngine.isWritableMarksExpired(state, checkBothVisibleMs))
    val stillBoth = SharedLaserTimerEngine.pruneIfExpired(state, checkBothVisibleMs)
    assertEquals(4, stillBoth.writablePoints.size)
    assertEquals(1f, SharedLaserTimerEngine.sharedMarksAlpha(stillBoth, checkBothVisibleMs), 0.001f)

    // Exactly 5.0 seconds after stroke 2 ended with no new writing: ALL marks disappear together!
    val expiryMs = stroke2EndMs + SharedLaserTimerEngine.SHARED_TIMER_MS
    assertTrue(SharedLaserTimerEngine.isWritableMarksExpired(state, expiryMs))
    val clearedAll = SharedLaserTimerEngine.pruneIfExpired(state, expiryMs)
    assertTrue("All visible writable laser marks must disappear together after 5s", clearedAll.writablePoints.isEmpty())
    assertEquals(0f, SharedLaserTimerEngine.sharedMarksAlpha(clearedAll, expiryMs), 0.001f)
  }

  @Test
  fun writableLaser_activeWritingNeverExpiresMidStrokeAndNeverMutatesPermanentContent() {
    val permanentPayload = PageContentPayload(pageId = "page-1", documentId = "doc-1")
    val state = SharedLaserTimerEngine.startWritableStroke(
      current = LaserOverlaySnapshot(),
      pageX = 10f,
      pageY = 10f,
      colorArgb = 0xFFEC4899L,
      nowMs = 1_000L,
    )
    // Even if a single stroke lasts 8 seconds continuously, active writing must not expire mid-stroke
    assertFalse(SharedLaserTimerEngine.isWritableMarksExpired(state, nowMs = 9_000L))
    assertEquals(SharedLaserTimerEngine.SHARED_TIMER_MS, SharedLaserTimerEngine.remainingTimerMs(state, nowMs = 9_000L))

    val castSnapshot = ExternalDisplayFrameSnapshot(
      payload = permanentPayload,
      laserOverlay = state,
    )
    assertTrue("Permanent notebook payload must remain completely unmodified", castSnapshot.payload.strokes.isEmpty())
    assertEquals(1, castSnapshot.laserOverlay.writablePoints.size)

    val frozen = castSnapshot.toFrozenLockScreenSnapshot()
    assertTrue("Frozen Cast View snapshot clears transient laser overlay", frozen.laserOverlay.isEmpty)
  }

  // endregion

  // region 2. Bug #1 — Hold & Drop Floating Toolbar (8 Snap Positions + Auto-Collapse/Restore)

  @Test
  fun floatingToolbar_supportsExactEightPredefinedSnapPositionsAndLegacyMigration() {
    assertEquals(
      listOf(
        ToolbarDockPosition.TOP,
        ToolbarDockPosition.BOTTOM,
        ToolbarDockPosition.TOP_LEFT,
        ToolbarDockPosition.TOP_RIGHT,
        ToolbarDockPosition.CENTER_LEFT,
        ToolbarDockPosition.CENTER_RIGHT,
        ToolbarDockPosition.BOTTOM_LEFT,
        ToolbarDockPosition.BOTTOM_RIGHT,
      ),
      ToolbarDockPosition.entries,
    )
    // Safe migration for pre-2.0 stored preferences + new center-edge positions
    assertEquals(ToolbarDockPosition.TOP_LEFT, ToolbarDockPosition.fromStoredName("LEFT_CORNER"))
    assertEquals(ToolbarDockPosition.TOP_RIGHT, ToolbarDockPosition.fromStoredName("RIGHT_CORNER"))
    assertEquals(ToolbarDockPosition.CENTER_LEFT, ToolbarDockPosition.fromStoredName("CENTER_LEFT"))
    assertEquals(ToolbarDockPosition.CENTER_RIGHT, ToolbarDockPosition.fromStoredName("CENTER_RIGHT"))
    assertEquals(ToolbarDockPosition.BOTTOM_LEFT, ToolbarDockPosition.fromStoredName("BOTTOM_LEFT"))
    assertEquals(ToolbarDockPosition.BOTTOM_RIGHT, ToolbarDockPosition.fromStoredName("BOTTOM_RIGHT"))
    assertEquals(ToolbarDockPosition.TOP, ToolbarDockPosition.fromStoredName(null))
    assertEquals(ToolbarDockPosition.TOP, ToolbarDockPosition.fromStoredName("UNKNOWN"))
  }

  @Test
  fun floatingToolbarSnapEngine_resolvesNearestOfEightPositionsAcrossPhoneAndTabletBounds() {
    val phonePortrait = FloatingToolbarSnapBounds(
      containerWidthPx = 1080f,
      containerHeightPx = 1920f,
      insetLeftPx = 24f,
      insetTopPx = 24f,
      insetRightPx = 24f,
      insetBottomPx = 160f,
    )
    assertEquals(8, FloatingToolbarSnapEngine.computeSnapPoints(phonePortrait).size)
    assertEquals(
      ToolbarDockPosition.TOP_LEFT,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(120f, 150f, phonePortrait),
    )
    assertEquals(
      ToolbarDockPosition.TOP,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(540f, 120f, phonePortrait),
    )
    assertEquals(
      ToolbarDockPosition.TOP_RIGHT,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(960f, 140f, phonePortrait),
    )
    assertEquals(
      ToolbarDockPosition.CENTER_LEFT,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(110f, 900f, phonePortrait),
    )
    assertEquals(
      ToolbarDockPosition.CENTER_RIGHT,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(970f, 900f, phonePortrait),
    )
    assertEquals(
      ToolbarDockPosition.BOTTOM_LEFT,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(130f, 1650f, phonePortrait),
    )
    assertEquals(
      ToolbarDockPosition.BOTTOM,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(540f, 1700f, phonePortrait),
    )
    assertEquals(
      ToolbarDockPosition.BOTTOM_RIGHT,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(980f, 1680f, phonePortrait),
    )

    // Tablet landscape bounds
    val tabletLandscape = FloatingToolbarSnapBounds(
      containerWidthPx = 2560f,
      containerHeightPx = 1440f,
      insetLeftPx = 32f,
      insetTopPx = 32f,
      insetRightPx = 32f,
      insetBottomPx = 120f,
    )
    assertEquals(8, FloatingToolbarSnapEngine.computeSnapPoints(tabletLandscape).size)
    assertEquals(
      ToolbarDockPosition.CENTER_LEFT,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(160f, 680f, tabletLandscape),
    )
    assertEquals(
      ToolbarDockPosition.CENTER_RIGHT,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(2400f, 680f, tabletLandscape),
    )
    assertEquals(
      ToolbarDockPosition.BOTTOM_RIGHT,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(2350f, 1280f, tabletLandscape),
    )
    assertEquals(
      ToolbarDockPosition.TOP_LEFT,
      FloatingToolbarSnapEngine.resolveNearestSnapPosition(210f, 150f, tabletLandscape),
    )
  }

  @Test
  fun floatingToolbarSnapEngine_clampsDragOffsetsAndAdaptsCenterEdgeAndCornerOrientation() {
    val bounds = FloatingToolbarSnapBounds(
      containerWidthPx = 1000f,
      containerHeightPx = 1600f,
      insetLeftPx = 20f,
      insetTopPx = 20f,
      insetRightPx = 20f,
      insetBottomPx = 120f,
    )
    val (clampedX, clampedY) = FloatingToolbarSnapEngine.clampDragOffset(
      baseLeftPx = 300f,
      baseTopPx = 20f,
      toolbarWidthPx = 400f,
      toolbarHeightPx = 80f,
      rawDeltaXPx = -900f,
      rawDeltaYPx = 2500f,
      bounds = bounds,
    )
    // Clamped left must stay >= safeLeft (20f), clamped bottom <= safeBottom (1480f)
    assertEquals(20f, 300f + clampedX, 0.01f)
    assertEquals(1400f, 20f + clampedY, 0.01f)

    // Corner orientation adapts cleanly between narrow phone and wide tablet
    assertTrue(FloatingToolbarSnapEngine.shouldUseVerticalLayout(ToolbarDockPosition.TOP_LEFT, availableWidthDp = 411f))
    assertFalse(FloatingToolbarSnapEngine.shouldUseVerticalLayout(ToolbarDockPosition.TOP, availableWidthDp = 411f))
    assertFalse(FloatingToolbarSnapEngine.shouldUseVerticalLayout(ToolbarDockPosition.TOP_LEFT, availableWidthDp = 960f))

    // Center-left and Center-right edges ALWAYS lay out vertically to hug the edge without obstructing content
    assertTrue(FloatingToolbarSnapEngine.shouldUseVerticalLayout(ToolbarDockPosition.CENTER_LEFT, availableWidthDp = 411f))
    assertTrue(FloatingToolbarSnapEngine.shouldUseVerticalLayout(ToolbarDockPosition.CENTER_RIGHT, availableWidthDp = 1280f))
  }

  @Test
  fun floatingToolbarRepositionSession_autoCollapsesDuringDragAndRestoresPriorState() {
    // Case A: Toolbar was EXPANDED before drag -> auto-collapses while dragging -> restores EXPANDED on drop
    val idle = FloatingToolbarRepositionSession()
    assertFalse(idle.effectiveCollapsed(persistedCollapsed = false))

    val draggingFromExpanded = idle.beginDrag(currentPersistedCollapsed = false)
    assertTrue(draggingFromExpanded.isDragging)
    assertTrue("Expanded toolbar must auto-collapse during drag", draggingFromExpanded.effectiveCollapsed(false))

    val (finishedFromExpanded, restoredExpanded) = draggingFromExpanded.finishDrag()
    assertFalse(finishedFromExpanded.isDragging)
    assertFalse("Must restore expanded state after repositioning", restoredExpanded)
    assertFalse(finishedFromExpanded.effectiveCollapsed(restoredExpanded))

    // Case B: Toolbar was COLLAPSED before drag -> stays collapsed during drag -> restores COLLAPSED on drop
    val draggingFromCollapsed = idle.beginDrag(currentPersistedCollapsed = true)
    assertTrue(draggingFromCollapsed.isDragging)
    assertTrue(draggingFromCollapsed.effectiveCollapsed(true))

    val (finishedFromCollapsed, restoredCollapsed) = draggingFromCollapsed.finishDrag()
    assertFalse(finishedFromCollapsed.isDragging)
    assertTrue("Must preserve collapsed state after repositioning", restoredCollapsed)
    assertTrue(finishedFromCollapsed.effectiveCollapsed(restoredCollapsed))
  }

  // endregion

  // region 3. Bug #2 — Partial Shape Erasing (Option B) & Multi-Tool Shape Recognition

  @Test
  fun shapeRecognizer_supportsPenPencilAndHighlighterPreservingToolVisualAppearance() {
    // Generate a clean circle stroke (36 points around radius 60 centered at (200, 200))
    val circlePoints = (0..36).map { i ->
      val angle = (2.0 * PI * i) / 36.0
      StrokePoint(
        x = (200.0 + 60.0 * cos(angle)).toFloat(),
        y = (200.0 + 60.0 * sin(angle)).toFloat(),
        pressure = 0.7f,
        dtMs = i * 10L,
      )
    }

    val penShape = ShapeRecognizer.recognize(
      points = circlePoints,
      strokeColorArgb = 0xFF111827L,
      fillColorArgb = null,
      strokeWidthPt = 2.8f,
      zIndex = 1,
      tool = StrokeToolType.PEN,
    )
    assertNotNull("Pen circle should be recognized", penShape)
    assertEquals(ShapeType.CIRCLE, penShape!!.type)
    assertEquals(StrokeToolType.PEN, penShape.tool)
    assertEquals(1.0f, penShape.alpha, 0.001f)

    val pencilShape = ShapeRecognizer.recognize(
      points = circlePoints,
      strokeColorArgb = 0xFF374151L,
      fillColorArgb = null,
      strokeWidthPt = 3.2f,
      zIndex = 2,
      tool = StrokeToolType.PENCIL,
    )
    assertNotNull("Pencil circle should be recognized", pencilShape)
    assertEquals(ShapeType.CIRCLE, pencilShape!!.type)
    assertEquals(StrokeToolType.PENCIL, pencilShape.tool)
    assertEquals(1.0f, pencilShape.alpha, 0.001f)

    val highlighterLinePoints = (0..12).map { i ->
      StrokePoint(
        x = 60f + i * 18f,
        y = 140f,
        pressure = 0.6f,
        dtMs = i * 12L,
      )
    }
    val highlighterShape = ShapeRecognizer.recognize(
      points = highlighterLinePoints,
      strokeColorArgb = 0xFFFACC15L,
      fillColorArgb = null,
      strokeWidthPt = 14f,
      zIndex = 3,
      tool = StrokeToolType.HIGHLIGHTER,
    )
    assertNotNull("Highlighter straight line should be recognized", highlighterShape)
    assertEquals(ShapeType.LINE, highlighterShape!!.type)
    assertEquals(StrokeToolType.HIGHLIGHTER, highlighterShape.tool)
    assertEquals(
      "Highlighter recognized shape must preserve translucent alpha",
      0.34f,
      highlighterShape.alpha,
      0.01f,
    )
  }

  @Test
  fun eraserEngine_optionBPartialShapeErasing_erasesOnlyTouchedPortionAndSupportsRepeatedPassesAndUndo() {
    val lineShape = ShapeRecognizer.createExplicitShape(
      type = ShapeType.LINE,
      startX = 100f,
      startY = 200f,
      endX = 300f,
      endY = 200f,
      strokeColorArgb = 0xFF2563EBL,
      fillColorArgb = null,
      strokeWidthPt = 3.0f,
      zIndex = 4,
      tool = StrokeToolType.PENCIL,
    )
    val lockedCircle = ShapeRecognizer.createExplicitShape(
      type = ShapeType.CIRCLE,
      startX = 150f,
      startY = 150f,
      endX = 250f,
      endY = 250f,
      strokeColorArgb = 0xFF16A34AL,
      fillColorArgb = null,
      strokeWidthPt = 2.5f,
      zIndex = 5,
      tool = StrokeToolType.PEN,
    ).copy(isLocked = true)

    val initialPayload = PageContentPayload(
      pageId = "page-1",
      documentId = "doc-1",
      shapes = listOf(lineShape, lockedCircle),
    )

    // Pass 1: Erase ONLY the middle of the line (x = 200, y = 200, radius = 20) using default STROKE eraser mode
    val pass1 = EraserEngine.applyEraser(
      payload = initialPayload,
      eraserX = 200f,
      eraserY = 200f,
      eraserRadiusPt = 20f,
      mode = EraserMode.STROKE,
    )
    assertTrue("Touching shape must trigger Option B partial erase", pass1.changed)
    assertEquals("Locked shape must stay untouched; touched unlocked shape converted to partial segments", 1, pass1.payload.shapes.size)
    assertEquals(lockedCircle.id, pass1.payload.shapes.first().id)
    assertEquals("Line erased in the middle must split into left & right visible segments", 2, pass1.payload.strokes.size)
    assertTrue("All resulting segments must be flagged as shape segments", pass1.payload.strokes.all { it.isShapeSegment })
    assertTrue("Tool & color must be preserved on remaining shape segments", pass1.payload.strokes.all {
      it.tool == StrokeToolType.PENCIL && it.colorArgb == 0xFF2563EBL
    })

    // Confirm no remaining points lie inside the erased circle (200, 200, r = 20)
    val allRemainingPoints = pass1.payload.strokes.flatMap { it.points }
    assertTrue(allRemainingPoints.none { hypot(it.x - 200f, it.y - 200f) <= 20f })
    assertTrue("Left untouched portion near x=100 must remain", allRemainingPoints.any { it.x <= 110f })
    assertTrue("Right untouched portion near x=300 must remain", allRemainingPoints.any { it.x >= 290f })

    // Pass 2: Erase a portion of ONLY the right segment (x = 260, y = 200, r = 12) — left segment must remain intact
    val pass2 = EraserEngine.applyEraser(
      payload = pass1.payload,
      eraserX = 260f,
      eraserY = 200f,
      eraserRadiusPt = 12f,
      mode = EraserMode.STROKE,
    )
    assertTrue("Repeated pass on shape segment must stay Option B partial", pass2.changed)
    assertTrue("Left segment must remain intact after erasing part of right segment", pass2.payload.strokes.any { s ->
      s.points.any { it.x <= 110f }
    })
    assertTrue("Far-right tip beyond x=280 must still remain", pass2.payload.strokes.any { s ->
      s.points.any { it.x >= 285f }
    })

    // Undo / Redo integration restores original ShapeObject cleanly
    val history = DocumentHistoryManager()
    history.record(
      documentId = "doc-1",
      command = PageMutationCommand(
        pageId = "page-1",
        description = "Partial erase shape",
        before = initialPayload,
        after = pass1.payload,
      ),
    )
    val undone = history.undo("doc-1")
    assertNotNull(undone)
    assertEquals(2, undone!!.before.shapes.size)
    assertTrue(undone.before.strokes.isEmpty())

    val redone = history.redo("doc-1")
    assertNotNull(redone)
    assertEquals(2, redone!!.after.strokes.size)
  }

  @Test
  fun eraserEngine_optionBPartialMode_partiallyErasesCirclePreservingRemainingArc() {
    val circle = ShapeRecognizer.createExplicitShape(
      type = ShapeType.CIRCLE,
      startX = 100f,
      startY = 100f,
      endX = 220f,
      endY = 220f,
      strokeColorArgb = 0xFFDC2626L,
      fillColorArgb = null,
      strokeWidthPt = 3f,
      zIndex = 1,
      tool = StrokeToolType.HIGHLIGHTER,
    )
    val payload = PageContentPayload(pageId = "p1", documentId = "d1", shapes = listOf(circle))

    // Touch only the top edge of the circle at (160, 100) with radius 18
    val erased = EraserEngine.applyEraser(
      payload = payload,
      eraserX = 160f,
      eraserY = 100f,
      eraserRadiusPt = 18f,
      mode = EraserMode.PARTIAL,
    )
    assertTrue(erased.changed)
    assertTrue(erased.payload.shapes.isEmpty())
    assertTrue("Untouched arc of circle must remain visible", erased.payload.strokes.isNotEmpty())
    assertTrue(erased.payload.strokes.all {
      it.isShapeSegment && it.tool == StrokeToolType.HIGHLIGHTER && it.alpha < 0.5f
    })
    // Bottom of the circle at (160, 220) must still be present
    assertTrue(erased.payload.strokes.flatMap { it.points }.any { it.y >= 210f })
  }

  // endregion

  // region 4. Part 2 — Cast View Privacy Mode & 6 Predefined Background Color Presets

  @Test
  fun castViewPrivacyMode_availableAcrossAllThreeModesAndOverridesLockScreen() {
    // Privacy Mode must be available in Default, Locked, AND Duplicate modes
    assertTrue(ExternalDisplayEngine.isPrivacyModeAvailable(ExternalDisplayMode.DEFAULT))
    assertTrue(ExternalDisplayEngine.isPrivacyModeAvailable(ExternalDisplayMode.LOCKED))
    assertTrue(ExternalDisplayEngine.isPrivacyModeAvailable(ExternalDisplayMode.DUPLICATE))

    for (mode in ExternalDisplayMode.entries) {
      val activePrivacy = ExternalDisplayEngine.resolveLifecycleDecision(
        hasConnectedDestination = true,
        mode = mode,
        lockScreenEnabled = true,
        isAppInForeground = true,
        isEditorActive = true,
        privacyModeEnabled = true,
      )
      assertEquals("Mode $mode must output PRIVACY_SCREEN when Privacy Mode is ON", CastLifecycleOutputState.PRIVACY_SCREEN, activePrivacy.outputState)
      assertTrue(activePrivacy.isPrivacyModeActive)
      assertTrue(activePrivacy.showPresentationSurface)
      assertFalse("No live notebook frames may push while Privacy Mode is ON", activePrivacy.acceptLiveFrameUpdates)
      assertFalse("Freezing indicator must not appear while Privacy Mode is ON", activePrivacy.showFrozenIndicatorOnRight)
    }

    // Strict Priority: When BOTH Lock Screen AND Privacy Mode are ON and app enters background,
    // Privacy Screen MUST take priority over Frozen Lock Screen (never show frozen notebook frames!)
    val backgroundWithBothEnabled = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = false,
      hasRenderedValidFrame = true,
      freezingPhase = CastFreezingPhase.FROZEN_COMPLETED,
      privacyModeEnabled = true,
    )
    assertEquals(CastLifecycleOutputState.PRIVACY_SCREEN, backgroundWithBothEnabled.outputState)
    assertTrue(backgroundWithBothEnabled.isPrivacyModeActive)
    assertFalse(backgroundWithBothEnabled.isLockScreenEffective)
    assertFalse(backgroundWithBothEnabled.showFrozenIndicatorOnRight)

    // Returning to normal Cast View restores the previous mode cleanly
    val restoredDefault = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = true,
      isEditorActive = true,
      privacyModeEnabled = false,
    )
    assertEquals(CastLifecycleOutputState.LIVE_ACTIVE, restoredDefault.outputState)
    assertFalse(restoredDefault.isPrivacyModeActive)
    assertTrue(restoredDefault.acceptLiveFrameUpdates)

    val restoredDuplicate = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DUPLICATE,
      lockScreenEnabled = false,
      isAppInForeground = true,
      isEditorActive = true,
      privacyModeEnabled = false,
    )
    assertEquals(CastLifecycleOutputState.DUPLICATE_SYSTEM_MIRROR, restoredDuplicate.outputState)
    assertFalse(restoredDuplicate.isPrivacyModeActive)
  }

  @Test
  fun privacyScreenBackgroundPresets_enforcesExactSixCuratedPresetsWithReadableContrast() {
    assertEquals(
      listOf(
        PrivacyScreenBackgroundPreset.WHITE,
        PrivacyScreenBackgroundPreset.BLACK,
        PrivacyScreenBackgroundPreset.BLUE,
        PrivacyScreenBackgroundPreset.LIGHT_BLUE,
        PrivacyScreenBackgroundPreset.GRAY,
        PrivacyScreenBackgroundPreset.PURPLE,
      ),
      PrivacyScreenBackgroundPreset.entries,
    )

    // Light backgrounds use dark foreground text; dark backgrounds use light foreground text
    assertTrue(PrivacyScreenBackgroundPreset.WHITE.isLightBackground)
    assertTrue(PrivacyScreenBackgroundPreset.LIGHT_BLUE.isLightBackground)
    assertFalse(PrivacyScreenBackgroundPreset.BLACK.isLightBackground)
    assertFalse(PrivacyScreenBackgroundPreset.BLUE.isLightBackground)
    assertFalse(PrivacyScreenBackgroundPreset.GRAY.isLightBackground)
    assertFalse(PrivacyScreenBackgroundPreset.PURPLE.isLightBackground)

    assertEquals(0xFF0F172AL, PrivacyScreenBackgroundPreset.WHITE.foregroundColorArgb)
    assertEquals(0xFF0F172AL, PrivacyScreenBackgroundPreset.LIGHT_BLUE.foregroundColorArgb)
    assertEquals(0xFFF8FAFCL, PrivacyScreenBackgroundPreset.BLACK.foregroundColorArgb)
    assertEquals(0xFFF8FAFCL, PrivacyScreenBackgroundPreset.PURPLE.foregroundColorArgb)

    // Persistence round-trip & safe fallback
    assertEquals(PrivacyScreenBackgroundPreset.BLUE, PrivacyScreenBackgroundPreset.fromStoredName("BLUE"))
    assertEquals(PrivacyScreenBackgroundPreset.LIGHT_BLUE, PrivacyScreenBackgroundPreset.fromStoredName("LIGHT_BLUE"))
    assertEquals(PrivacyScreenBackgroundPreset.BLACK, PrivacyScreenBackgroundPreset.fromStoredName(null))
    assertEquals(PrivacyScreenBackgroundPreset.BLACK, PrivacyScreenBackgroundPreset.fromStoredName("CUSTOM_HEX"))
  }

  // endregion

  // region 5. Home Screen Upgrade (No Bottom Nav + Exact [Search] [New] [Settings] Header)

  @Test
  fun homeHeader_enforcesExactTopRightOrderAndResponsiveDensityAcrossDeviceSizes() {
    assertEquals(
      listOf(
        HomeHeaderActionSlot.SEARCH,
        HomeHeaderActionSlot.NEW,
        HomeHeaderActionSlot.SETTINGS,
      ),
      HomeHeaderLayoutEngine.topRightActionOrder,
    )

    // Compact phone portrait
    val compactPhone = HomeHeaderLayoutEngine.resolveHeaderDensity(widthDp = 360f, heightDp = 780f, fontScale = 1.0f)
    assertEquals(HomeHeaderDensity.COMPACT_PHONE, compactPhone)
    assertFalse(HomeHeaderLayoutEngine.showActionLabels(compactPhone))
    assertEquals("New", HomeHeaderLayoutEngine.newButtonLabel(compactPhone))

    // Standard phone portrait
    val standardPhone = HomeHeaderLayoutEngine.resolveHeaderDensity(widthDp = 412f, heightDp = 915f, fontScale = 1.0f)
    assertEquals(HomeHeaderDensity.STANDARD_PHONE, standardPhone)
    assertFalse(HomeHeaderLayoutEngine.showActionLabels(standardPhone))
    assertEquals("New", HomeHeaderLayoutEngine.newButtonLabel(standardPhone))

    // Tablet / Chromebook / Expanded layout
    val tablet = HomeHeaderLayoutEngine.resolveHeaderDensity(widthDp = 1024f, heightDp = 768f, fontScale = 1.0f)
    assertEquals(HomeHeaderDensity.TABLET_AND_DESKTOP, tablet)
    assertTrue(HomeHeaderLayoutEngine.showActionLabels(tablet))
    assertEquals("New Notebook", HomeHeaderLayoutEngine.newButtonLabel(tablet))

    // High font scale on mid-width window gracefully steps down to avoid clipping
    val largeFontSplitWindow = HomeHeaderLayoutEngine.resolveHeaderDensity(widthDp = 460f, heightDp = 720f, fontScale = 1.35f)
    assertEquals(HomeHeaderDensity.COMPACT_PHONE, largeFontSplitWindow)
  }

  // endregion
}
