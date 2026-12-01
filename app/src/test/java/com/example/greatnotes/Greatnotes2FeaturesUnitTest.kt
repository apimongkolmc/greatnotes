package com.example.greatnotes

import com.example.greatnotes.core.display.ExternalDisplayFrameSnapshot
import com.example.greatnotes.core.handwriting.LaserOverlaySnapshot
import com.example.greatnotes.core.handwriting.LaserPointerMode
import com.example.greatnotes.core.handwriting.SharedLaserTimerEngine
import com.example.greatnotes.core.handwriting.ToolColorPresets
import com.example.greatnotes.core.model.FloatingToolbarSnapBounds
import com.example.greatnotes.core.model.FloatingToolbarSnapEngine
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.ToolbarDockPosition
import com.example.greatnotes.feature.library.HomeHeaderActionSlot
import com.example.greatnotes.feature.library.HomeHeaderDensity
import com.example.greatnotes.feature.library.HomeHeaderLayoutEngine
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
    var state = SharedLaserTimerEngine.startWritableStroke(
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

  // region 2. Hold & Drop Floating Toolbar (6 Snap Positions + Persistence Compatibility)

  @Test
  fun floatingToolbar_supportsExactSixPredefinedSnapPositionsAndLegacyMigration() {
    assertEquals(
      listOf(
        ToolbarDockPosition.TOP,
        ToolbarDockPosition.BOTTOM,
        ToolbarDockPosition.TOP_LEFT,
        ToolbarDockPosition.TOP_RIGHT,
        ToolbarDockPosition.BOTTOM_LEFT,
        ToolbarDockPosition.BOTTOM_RIGHT,
      ),
      ToolbarDockPosition.entries,
    )
    // Safe migration for pre-2.0 stored preferences
    assertEquals(ToolbarDockPosition.TOP_LEFT, ToolbarDockPosition.fromStoredName("LEFT_CORNER"))
    assertEquals(ToolbarDockPosition.TOP_RIGHT, ToolbarDockPosition.fromStoredName("RIGHT_CORNER"))
    assertEquals(ToolbarDockPosition.BOTTOM_LEFT, ToolbarDockPosition.fromStoredName("BOTTOM_LEFT"))
    assertEquals(ToolbarDockPosition.BOTTOM_RIGHT, ToolbarDockPosition.fromStoredName("BOTTOM_RIGHT"))
    assertEquals(ToolbarDockPosition.TOP, ToolbarDockPosition.fromStoredName(null))
    assertEquals(ToolbarDockPosition.TOP, ToolbarDockPosition.fromStoredName("UNKNOWN"))
  }

  @Test
  fun floatingToolbarSnapEngine_resolvesNearestOfSixPositionsAcrossPhoneAndTabletBounds() {
    val phonePortrait = FloatingToolbarSnapBounds(
      containerWidthPx = 1080f,
      containerHeightPx = 1920f,
      insetLeftPx = 24f,
      insetTopPx = 24f,
      insetRightPx = 24f,
      insetBottomPx = 160f,
    )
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
    assertEquals(6, FloatingToolbarSnapEngine.computeSnapPoints(tabletLandscape).size)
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
  fun floatingToolbarSnapEngine_clampsDragOffsetsInsideSafeBoundsAndAdaptsCornerOrientation() {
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
  }

  // endregion

  // region 3. Home Screen Upgrade (No Bottom Nav + Exact [Search] [New] [Settings] Header)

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
