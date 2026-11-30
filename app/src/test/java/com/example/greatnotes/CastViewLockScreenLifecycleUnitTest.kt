package com.example.greatnotes

import com.example.greatnotes.core.display.CastLifecycleOutputState
import com.example.greatnotes.core.display.ExternalDisplayEngine
import com.example.greatnotes.core.display.ExternalDisplayFrameSnapshot
import com.example.greatnotes.core.display.LiveCanvasEditingOverlay
import com.example.greatnotes.core.handwriting.LaserTrailPoint
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.model.ViewportState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive verification tests for Cast View Lock Screen and foreground/background lifecycle
 * behavior across Default, Locked, and Duplicate modes.
 */
class CastViewLockScreenLifecycleUnitTest {

  @Test
  fun defaultMode_lockScreenEnabled_minimizingOrLeavingEditorFreezesFrameWithRightSideFrozenIndicator() {
    assertTrue(ExternalDisplayEngine.isLockScreenAvailable(ExternalDisplayMode.DEFAULT))
    assertTrue(ExternalDisplayEngine.isLockScreenEffective(ExternalDisplayMode.DEFAULT, lockScreenEnabled = true))

    // 1. Active in foreground editor -> LIVE_ACTIVE, no FROZEN badge
    val liveDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = true,
      isEditorActive = true,
      hasRenderedValidFrame = true,
    )
    assertEquals(CastLifecycleOutputState.LIVE_ACTIVE, liveDecision.outputState)
    assertTrue(liveDecision.showPresentationSurface)
    assertFalse(liveDecision.showFrozenIndicatorOnRight)
    assertTrue(liveDecision.acceptLiveFrameUpdates)
    assertFalse(liveDecision.clearAndHidePresentationSurface)

    // 2. Minimized via Home or switched to another app -> FROZEN_LOCK_SCREEN with right-side FROZEN indicator
    val minimizedDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
    )
    assertEquals(CastLifecycleOutputState.FROZEN_LOCK_SCREEN, minimizedDecision.outputState)
    assertTrue(minimizedDecision.showPresentationSurface)
    assertTrue(minimizedDecision.showFrozenIndicatorOnRight)
    assertFalse(minimizedDecision.acceptLiveFrameUpdates)
    assertFalse(minimizedDecision.clearAndHidePresentationSurface)

    // 3. Left editor to Library/Settings without closing Greatnotes -> FROZEN_LOCK_SCREEN
    val leftEditorDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = true,
      isEditorActive = false,
      hasRenderedValidFrame = true,
    )
    assertEquals(CastLifecycleOutputState.FROZEN_LOCK_SCREEN, leftEditorDecision.outputState)
    assertTrue(leftEditorDecision.showPresentationSurface)
    assertTrue(leftEditorDecision.showFrozenIndicatorOnRight)
    assertFalse(leftEditorDecision.acceptLiveFrameUpdates)
  }

  @Test
  fun defaultMode_lockScreenDisabled_minimizingSuspendsOutputAndClearsSurfaceWithoutStaleContent() {
    assertTrue(ExternalDisplayEngine.isLockScreenAvailable(ExternalDisplayMode.DEFAULT))
    assertFalse(ExternalDisplayEngine.isLockScreenEffective(ExternalDisplayMode.DEFAULT, lockScreenEnabled = false))

    val minimizedDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = false,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
    )
    assertEquals(CastLifecycleOutputState.SUSPENDED_CLEARED, minimizedDecision.outputState)
    assertFalse(minimizedDecision.showPresentationSurface)
    assertFalse(minimizedDecision.showFrozenIndicatorOnRight)
    assertFalse(minimizedDecision.acceptLiveFrameUpdates)
    assertTrue(minimizedDecision.clearAndHidePresentationSurface)

    // Returning to foreground editor automatically resumes Cast View
    val resumedDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = false,
      isAppInForeground = true,
      isEditorActive = true,
      hasRenderedValidFrame = true,
    )
    assertEquals(CastLifecycleOutputState.LIVE_ACTIVE, resumedDecision.outputState)
    assertTrue(resumedDecision.showPresentationSurface)
    assertTrue(resumedDecision.acceptLiveFrameUpdates)
  }

  @Test
  fun lockedMode_lockScreenEnabled_minimizingFreezesLocked100PercentFrameWithRightSideFrozenIndicator() {
    assertTrue(ExternalDisplayEngine.isLockScreenAvailable(ExternalDisplayMode.LOCKED))
    assertTrue(ExternalDisplayEngine.isLockScreenEffective(ExternalDisplayMode.LOCKED, lockScreenEnabled = true))

    val frozenDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.LOCKED,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
    )
    assertEquals(CastLifecycleOutputState.FROZEN_LOCK_SCREEN, frozenDecision.outputState)
    assertTrue(frozenDecision.showPresentationSurface)
    assertTrue(frozenDecision.showFrozenIndicatorOnRight)
    assertFalse(frozenDecision.acceptLiveFrameUpdates)

    // Locked mode transform remains locked to 100% (1.0x fit) while preserving aspect ratio
    val lockedTransform = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = 595f,
      pageHeightPt = 842f,
      mode = ExternalDisplayMode.LOCKED,
      hostViewport = ViewportState(scale = 2.75f, offsetX = -320f, offsetY = -410f),
      hostCanvasWidthPx = 1600f,
      hostCanvasHeightPx = 2200f,
    )
    assertTrue(lockedTransform.isLockedTo100Percent)
    assertEquals(1.0f, lockedTransform.effectiveZoomMultiplier, 0.0001f)
  }

  @Test
  fun lockedMode_lockScreenDisabled_minimizingSuspendsOutputAndClearsSurface() {
    val suspendedDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.LOCKED,
      lockScreenEnabled = false,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
    )
    assertEquals(CastLifecycleOutputState.SUSPENDED_CLEARED, suspendedDecision.outputState)
    assertFalse(suspendedDecision.showPresentationSurface)
    assertFalse(suspendedDecision.showFrozenIndicatorOnRight)
    assertTrue(suspendedDecision.clearAndHidePresentationSurface)
  }

  @Test
  fun duplicateMode_lockScreenIsStrictlyUnavailableAndFollowsStandardDeviceScreenMirroring() {
    assertFalse(ExternalDisplayEngine.isLockScreenAvailable(ExternalDisplayMode.DUPLICATE))
    assertFalse(ExternalDisplayEngine.isLockScreenEffective(ExternalDisplayMode.DUPLICATE, lockScreenEnabled = true))
    assertFalse(ExternalDisplayEngine.isLockScreenEffective(ExternalDisplayMode.DUPLICATE, lockScreenEnabled = false))

    // Even if lockScreenEnabled boolean was previously true in preferences, Duplicate mode marks Lock Screen unavailable
    val foregroundDuplicate = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DUPLICATE,
      lockScreenEnabled = true,
      isAppInForeground = true,
      isEditorActive = true,
      hasRenderedValidFrame = true,
    )
    assertEquals(CastLifecycleOutputState.DUPLICATE_SYSTEM_MIRROR, foregroundDuplicate.outputState)
    assertFalse(foregroundDuplicate.isLockScreenAvailable)
    assertFalse(foregroundDuplicate.isLockScreenEffective)
    assertFalse(foregroundDuplicate.showPresentationSurface)
    assertFalse(foregroundDuplicate.showFrozenIndicatorOnRight)

    val backgroundDuplicate = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DUPLICATE,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
    )
    assertEquals(CastLifecycleOutputState.DUPLICATE_SYSTEM_MIRROR, backgroundDuplicate.outputState)
    assertFalse(backgroundDuplicate.isLockScreenAvailable)
    assertFalse(backgroundDuplicate.isLockScreenEffective)
    assertFalse(backgroundDuplicate.showFrozenIndicatorOnRight)
  }

  @Test
  fun backgroundTransitions_minimizeHome_switchApps_returnToGreatnotes_resumesLiveAndRemovesFrozenIndicator() {
    // Step 1: Active editing in Default mode with Lock Screen enabled
    val step1Live = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = true,
      isEditorActive = true,
    )
    assertEquals(CastLifecycleOutputState.LIVE_ACTIVE, step1Live.outputState)
    assertFalse(step1Live.showFrozenIndicatorOnRight)

    // Step 2: Minimize with Home button / switch to another app
    val step2Minimized = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
    )
    assertEquals(CastLifecycleOutputState.FROZEN_LOCK_SCREEN, step2Minimized.outputState)
    assertTrue(step2Minimized.showFrozenIndicatorOnRight)
    assertFalse(step2Minimized.acceptLiveFrameUpdates)

    // Step 3: Return to Greatnotes foreground editor -> FROZEN removed, live rendering resumed
    val step3Returned = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = true,
      isEditorActive = true,
    )
    assertEquals(CastLifecycleOutputState.LIVE_ACTIVE, step3Returned.outputState)
    assertFalse(step3Returned.showFrozenIndicatorOnRight)
    assertTrue(step3Returned.acceptLiveFrameUpdates)
    assertTrue(step3Returned.isLockScreenEffective)
  }

  @Test
  fun frozenLockScreenSnapshot_stripsTransientOverlaysAndPreservesLastCommittedPageFrame() {
    val committedStroke = InkStroke(
      id = "stroke-1",
      tool = StrokeToolType.PEN,
      colorArgb = 0xFF1F4DD8L,
      baseWidthPt = 2.6f,
      points = listOf(
        StrokePoint(10f, 10f, 0.5f, 0f, 0L),
        StrokePoint(40f, 45f, 0.7f, 0f, 12L),
      ),
    )
    val transientWetStroke = committedStroke.copy(id = "wet-stroke-2")
    val liveSnapshot = ExternalDisplayFrameSnapshot(
      pageWidthPt = 595f,
      pageHeightPt = 842f,
      payload = PageContentPayload(
        pageId = "page-1",
        documentId = "doc-1",
        strokes = listOf(committedStroke),
      ),
      liveEditingOverlay = LiveCanvasEditingOverlay(
        wetInkStroke = transientWetStroke,
        isErasing = true,
        eraserX = 120f,
        eraserY = 180f,
      ),
      hostViewport = ViewportState(scale = 1.65f, offsetX = -110f, offsetY = -85f),
      laserTrail = listOf(
        LaserTrailPoint(pageX = 100f, pageY = 120f, timestampMs = 1000L, colorArgb = 0xFFEF4444L),
      ),
    )

    val frozen = liveSnapshot.toFrozenLockScreenSnapshot()
    assertTrue(frozen.isFrozen)
    assertFalse(frozen.isSuspendedBlank)
    assertEquals(1, frozen.payload.strokes.size)
    assertEquals("stroke-1", frozen.payload.strokes.first().id)
    assertEquals(null, frozen.liveEditingOverlay.wetInkStroke)
    assertFalse(frozen.liveEditingOverlay.isErasing)
    assertTrue(frozen.laserTrail.isEmpty())
    assertEquals(1.65f, frozen.hostViewport.scale, 0.0001f)
    assertEquals(-110f, frozen.hostViewport.offsetX, 0.0001f)
  }

  @Test
  fun disconnectingExternalDisplayOrEndingAppScreenSharingWhileMinimized_terminatesSessionCleanlyAndReconnectsFresh() {
    // Disconnecting external display or ending app screen sharing while minimized
    val disconnectedWhileMinimized = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = false,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
    )
    assertEquals(CastLifecycleOutputState.DISCONNECTED, disconnectedWhileMinimized.outputState)
    assertFalse(disconnectedWhileMinimized.showPresentationSurface)
    assertFalse(disconnectedWhileMinimized.showFrozenIndicatorOnRight)
    assertTrue(disconnectedWhileMinimized.clearAndHidePresentationSurface)

    // Reconnecting after session ends while Greatnotes is in foreground editor starts fresh live session
    val reconnectedInForeground = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = true,
      isEditorActive = true,
    )
    assertEquals(CastLifecycleOutputState.LIVE_ACTIVE, reconnectedInForeground.outputState)
    assertTrue(reconnectedInForeground.showPresentationSurface)
    assertFalse(reconnectedInForeground.showFrozenIndicatorOnRight)

    // Closing the app (isActivityFinishing = true) always disconnects and clears the presentation surface
    val appClosedDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      isActivityFinishing = true,
    )
    assertEquals(CastLifecycleOutputState.DISCONNECTED, appClosedDecision.outputState)
    assertTrue(appClosedDecision.clearAndHidePresentationSurface)
  }

  @Test
  fun deviceRotationAndConfigurationChanges_preserveCastSessionAndDoNotTriggerFalseBackgroundSuspension() {
    // Rotating device with Lock Screen disabled must NOT falsely suspend or clear Cast View
    val rotatingLockDisabled = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = false,
      isAppInForeground = false,
      isEditorActive = true,
      isChangingConfigurations = true,
    )
    assertEquals(CastLifecycleOutputState.LIVE_ACTIVE, rotatingLockDisabled.outputState)
    assertTrue(rotatingLockDisabled.showPresentationSurface)
    assertFalse(rotatingLockDisabled.clearAndHidePresentationSurface)

    // Rotating device with Lock Screen enabled must NOT falsely flash the FROZEN indicator
    val rotatingLockEnabled = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.LOCKED,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      isChangingConfigurations = true,
    )
    assertEquals(CastLifecycleOutputState.LIVE_ACTIVE, rotatingLockEnabled.outputState)
    assertTrue(rotatingLockEnabled.showPresentationSurface)
    assertFalse(rotatingLockEnabled.showFrozenIndicatorOnRight)
  }

  @Test
  fun frozenIndicatorPlacement_isPositionedUnobtrusivelyOnRightSideOfSharedDisplay() {
    assertEquals("FROZEN", ExternalDisplayEngine.FROZEN_INDICATOR_LABEL)

    val bounds1080p = ExternalDisplayEngine.computeFrozenIndicatorBounds(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      labelWidthPx = 64f,
      textHeightPx = 16f,
    )
    // Must be on the right side of the shared screen and unobtrusive in size
    assertTrue(bounds1080p.centerX > 1920f * 0.85f)
    assertTrue(bounds1080p.rightPx <= 1920f - 16f)
    assertTrue(bounds1080p.widthPx < 1920f * 0.12f)
    assertTrue(bounds1080p.heightPx < 1080f * 0.08f)
    assertEquals(540f, bounds1080p.centerY, 1.0f)
  }
}
