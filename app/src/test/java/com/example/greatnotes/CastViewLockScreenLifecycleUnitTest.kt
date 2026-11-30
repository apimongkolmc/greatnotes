package com.example.greatnotes

import com.example.greatnotes.core.display.CastFreezingPhase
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
 * Comprehensive verification tests for Cast View Lock Screen, Freezing Indicator lifecycle,
 * and foreground/background lifecycle behavior across Default, Locked, and Duplicate modes.
 */
class CastViewLockScreenLifecycleUnitTest {

  @Test
  fun defaultMode_lockScreenEnabled_showsFreezingWhileInProgressAndRemovesItOnceCompleted() {
    assertTrue(ExternalDisplayEngine.isLockScreenAvailable(ExternalDisplayMode.DEFAULT))
    assertTrue(ExternalDisplayEngine.isLockScreenEffective(ExternalDisplayMode.DEFAULT, lockScreenEnabled = true))

    // 1. Active in foreground editor -> LIVE_ACTIVE, no Freezing indicator
    val liveDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = true,
      isEditorActive = true,
      hasRenderedValidFrame = true,
      freezingPhase = CastFreezingPhase.NONE,
    )
    assertEquals(CastLifecycleOutputState.LIVE_ACTIVE, liveDecision.outputState)
    assertTrue(liveDecision.showPresentationSurface)
    assertFalse(liveDecision.showFrozenIndicatorOnRight)
    assertTrue(liveDecision.acceptLiveFrameUpdates)
    assertFalse(liveDecision.clearAndHidePresentationSurface)

    // 2. Freezing in progress -> FROZEN_LOCK_SCREEN with bottom-right "Freezing" indicator visible
    val freezingInProgressDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
      freezingPhase = CastFreezingPhase.FREEZING_IN_PROGRESS,
    )
    assertEquals(CastLifecycleOutputState.FROZEN_LOCK_SCREEN, freezingInProgressDecision.outputState)
    assertTrue(freezingInProgressDecision.showPresentationSurface)
    assertTrue(freezingInProgressDecision.showFrozenIndicatorOnRight)
    assertFalse(freezingInProgressDecision.acceptLiveFrameUpdates)
    assertFalse(freezingInProgressDecision.clearAndHidePresentationSurface)

    // 3. Freezing completed -> FROZEN_LOCK_SCREEN keeps "Freezing" indicator continuously visible until foreground return
    val frozenCompletedDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
      freezingPhase = CastFreezingPhase.FROZEN_COMPLETED,
    )
    assertEquals(CastLifecycleOutputState.FROZEN_LOCK_SCREEN, frozenCompletedDecision.outputState)
    assertTrue(frozenCompletedDecision.showPresentationSurface)
    assertTrue(frozenCompletedDecision.showFrozenIndicatorOnRight)
    assertFalse(frozenCompletedDecision.acceptLiveFrameUpdates)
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
  fun lockedMode_lockScreenEnabled_minimizingFreezesLocked100PercentFrameAndRemovesFreezingIndicatorOnCompletion() {
    assertTrue(ExternalDisplayEngine.isLockScreenAvailable(ExternalDisplayMode.LOCKED))
    assertTrue(ExternalDisplayEngine.isLockScreenEffective(ExternalDisplayMode.LOCKED, lockScreenEnabled = true))

    val freezingInProgress = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.LOCKED,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
      freezingPhase = CastFreezingPhase.FREEZING_IN_PROGRESS,
    )
    assertEquals(CastLifecycleOutputState.FROZEN_LOCK_SCREEN, freezingInProgress.outputState)
    assertTrue(freezingInProgress.showPresentationSurface)
    assertTrue(freezingInProgress.showFrozenIndicatorOnRight)

    val frozenCompleted = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.LOCKED,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
      freezingPhase = CastFreezingPhase.FROZEN_COMPLETED,
    )
    assertEquals(CastLifecycleOutputState.FROZEN_LOCK_SCREEN, frozenCompleted.outputState)
    assertTrue(frozenCompleted.showPresentationSurface)
    assertTrue(frozenCompleted.showFrozenIndicatorOnRight)
    assertFalse(frozenCompleted.acceptLiveFrameUpdates)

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
  fun backgroundTransitions_freezingInProgress_thenCompleted_thenReturnToGreatnotesResumesLive() {
    // Step 1: Active editing in Default mode with Lock Screen enabled
    val step1Live = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = true,
      isEditorActive = true,
      freezingPhase = CastFreezingPhase.NONE,
    )
    assertEquals(CastLifecycleOutputState.LIVE_ACTIVE, step1Live.outputState)
    assertFalse(step1Live.showFrozenIndicatorOnRight)

    // Step 2a: Freezing in progress -> shows "Freezing" indicator
    val step2aFreezing = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      freezingPhase = CastFreezingPhase.FREEZING_IN_PROGRESS,
    )
    assertEquals(CastLifecycleOutputState.FROZEN_LOCK_SCREEN, step2aFreezing.outputState)
    assertTrue(step2aFreezing.showFrozenIndicatorOnRight)
    assertFalse(step2aFreezing.acceptLiveFrameUpdates)

    // Step 2b: Freezing completed -> keeps "Freezing" indicator continuously visible while holding frozen frame
    val step2bFrozenDone = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      freezingPhase = CastFreezingPhase.FROZEN_COMPLETED,
    )
    assertEquals(CastLifecycleOutputState.FROZEN_LOCK_SCREEN, step2bFrozenDone.outputState)
    assertTrue(step2bFrozenDone.showFrozenIndicatorOnRight)
    assertFalse(step2bFrozenDone.acceptLiveFrameUpdates)

    // Step 3: Return to Greatnotes foreground editor -> live rendering resumed
    val step3Returned = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = true,
      isEditorActive = true,
      freezingPhase = CastFreezingPhase.NONE,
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

    val freezingSnapshot = liveSnapshot.toFreezingInProgressSnapshot()
    assertTrue(freezingSnapshot.isFrozen)
    assertEquals(CastFreezingPhase.FREEZING_IN_PROGRESS, freezingSnapshot.freezingPhase)
    assertTrue(ExternalDisplayEngine.shouldShowFreezingIndicator(freezingSnapshot.freezingPhase))

    val frozen = liveSnapshot.toFrozenLockScreenSnapshot()
    assertTrue(frozen.isFrozen)
    assertEquals(CastFreezingPhase.FROZEN_COMPLETED, frozen.freezingPhase)
    assertTrue(ExternalDisplayEngine.shouldShowFreezingIndicator(frozen.freezingPhase))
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
  fun disconnectingExternalDisplayOrFailedFreezing_terminatesCleanlyWithoutFalseCompletion() {
    val failedFreezingDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
      freezingPhase = CastFreezingPhase.FAILED_OR_INTERRUPTED,
    )
    assertEquals(CastLifecycleOutputState.SUSPENDED_CLEARED, failedFreezingDecision.outputState)
    assertFalse(failedFreezingDecision.showFrozenIndicatorOnRight)
    assertTrue(failedFreezingDecision.clearAndHidePresentationSurface)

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
  }

  @Test
  fun deviceRotationAndConfigurationChanges_preserveCastSessionAndDoNotTriggerFalseBackgroundSuspension() {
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
  fun freezingIndicatorPlacement_isPositionedInBottomRightCornerWithSmallPixelGapAndReadableAt480p() {
    assertEquals("Freezing", ExternalDisplayEngine.FREEZING_INDICATOR_LABEL)

    val bounds480p = ExternalDisplayEngine.computeFreezingIndicatorBounds(
      displayWidthPx = 854f,
      displayHeightPx = 480f,
    )
    // Positioned in bottom-right corner with small pixel gap from right and bottom edges, readable at 480p
    assertTrue(bounds480p.rightGapPx in 6f..16f)
    assertTrue(bounds480p.bottomGapPx in 6f..16f)
    assertEquals(854f - bounds480p.rightGapPx, bounds480p.rightPx, 0.01f)
    assertEquals(480f - bounds480p.bottomGapPx, bounds480p.bottomPx, 0.01f)
    assertTrue(bounds480p.fontSizePx >= 12f)
    assertTrue(bounds480p.centerX > 854f * 0.80f)
    assertTrue(bounds480p.centerY > 480f * 0.85f)
  }

  @Test
  fun freezingIndicatorMinVisibleDuration_enforcesAtLeastOneSecondAndPreventsBriefBlink() {
    assertEquals(1000L, ExternalDisplayEngine.FREEZING_INDICATOR_MIN_VISIBLE_MS)
    // Snapshot captured in 50ms -> must still keep "Freezing" visible for 950ms
    assertEquals(950L, ExternalDisplayEngine.computeRemainingFreezingDelayMs(startedAtMs = 1000L, nowMs = 1050L))
    // Snapshot captured in 100ms -> must still keep "Freezing" visible for 900ms
    assertEquals(900L, ExternalDisplayEngine.computeRemainingFreezingDelayMs(startedAtMs = 1000L, nowMs = 1100L))
    // Snapshot took >= 1000ms -> no extra delay needed
    assertEquals(0L, ExternalDisplayEngine.computeRemainingFreezingDelayMs(startedAtMs = 1000L, nowMs = 2000L))
    assertEquals(0L, ExternalDisplayEngine.computeRemainingFreezingDelayMs(startedAtMs = 1000L, nowMs = 2400L))
  }
}
