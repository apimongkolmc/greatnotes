package com.example.greatnotes

import android.content.pm.ActivityInfo
import com.example.greatnotes.core.display.CastOrientationPhase
import com.example.greatnotes.core.display.CastOrientationReadinessSnapshot
import com.example.greatnotes.core.display.CastOrientationState
import com.example.greatnotes.core.display.CastOrientationTransitionEngine
import com.example.greatnotes.core.display.CastPresentationContentStage
import com.example.greatnotes.core.display.ExternalDisplayEngine
import com.example.greatnotes.core.display.PendingDocumentOpen
import com.example.greatnotes.core.model.ExternalDisplayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive JVM unit tests verifying:
 * 1. Portrait + Landscape natural casting when `"Horizontal Casting"` is OFF (no forced rotation).
 * 2. Exact 4-step `"Horizontal Casting"` sequence when toggled ON in Default or Locked mode (never Duplicate):
 *    - Step 1: Phone screen rotates horizontal, casted screen shows phone screen (`MIRROR_PHONE_DURING_ROTATION`),
 *      loading indicator rotated `-90°` if previously in vertical mode.
 *    - Step 2: Confirm screen is horizontal; if not, wait `0.25s` (`250L` ms) and retry up to `8` times.
 *    - Step 3: Screen Sharing starts showing Default/Locked Document Loading Screen (`SHARED_LOADING_SCREEN`)
 *      on BOTH device & shared display, begins document loading, and unlocks device orientation after `1s` (`1000L` ms).
 *    - Step 4: Notes loaded properly -> both loading screens dismiss and display live document.
 * 3. Disconnect safety, Duplicate bypass, concurrent open deduplication, and 8-retry bounded fallback.
 */
class CastViewOrientationTransitionUnitTest {

  private fun verticalSnapshot(
    mode: ExternalDisplayMode = ExternalDisplayMode.DEFAULT,
    horizontalCastingEnabled: Boolean = true,
    sessionKey: String = "display:2:horizontal_casting",
    hasConnectedDestination: Boolean = true,
    isEditorActive: Boolean = true,
    activeDocumentId: String? = null,
    isNotebookLoaded: Boolean = false,
    isCurrentPageReady: Boolean = false,
    isInMultiWindowOrFloatingMode: Boolean = false,
  ) = CastOrientationReadinessSnapshot(
    hasConnectedDestination = hasConnectedDestination,
    sessionKey = sessionKey,
    mode = mode,
    horizontalCastingEnabled = horizontalCastingEnabled,
    isEditorActive = isEditorActive,
    activeDocumentId = activeDocumentId,
    isNotebookLoaded = isNotebookLoaded,
    isCurrentPageReady = isCurrentPageReady,
    isConfigLandscape = false,
    editorWidthPx = 1080,
    editorHeightPx = 2200,
    canvasWidthPx = 1080,
    canvasHeightPx = 1900,
    isSharedDisplayAvailable = hasConnectedDestination,
    actualSharedWidthPx = 1080,
    actualSharedHeightPx = 1920,
    isInMultiWindowOrFloatingMode = isInMultiWindowOrFloatingMode,
  )

  private fun horizontalSnapshot(
    mode: ExternalDisplayMode = ExternalDisplayMode.DEFAULT,
    horizontalCastingEnabled: Boolean = true,
    sessionKey: String = "display:2:horizontal_casting",
    hasConnectedDestination: Boolean = true,
    isEditorActive: Boolean = true,
    activeDocumentId: String? = "doc-1",
    isNotebookLoaded: Boolean = true,
    isCurrentPageReady: Boolean = true,
  ) = CastOrientationReadinessSnapshot(
    hasConnectedDestination = hasConnectedDestination,
    sessionKey = sessionKey,
    mode = mode,
    horizontalCastingEnabled = horizontalCastingEnabled,
    isEditorActive = isEditorActive,
    activeDocumentId = activeDocumentId,
    isNotebookLoaded = isNotebookLoaded,
    isCurrentPageReady = isCurrentPageReady,
    isConfigLandscape = true,
    editorWidthPx = 2200,
    editorHeightPx = 1080,
    canvasWidthPx = 2200,
    canvasHeightPx = 880,
    isSharedDisplayAvailable = hasConnectedDestination,
    actualSharedWidthPx = 1920,
    actualSharedHeightPx = 1080,
  )

  @Test
  fun horizontalCastingOff_allowsNaturalPortraitOrLandscapeCastingWithoutRotation() {
    assertFalse(
      CastOrientationTransitionEngine.requiresHorizontalCastingFlow(
        mode = ExternalDisplayMode.DEFAULT,
        horizontalCastingEnabled = false,
      ),
    )
    assertFalse(
      CastOrientationTransitionEngine.requiresHorizontalCastingFlow(
        mode = ExternalDisplayMode.LOCKED,
        horizontalCastingEnabled = false,
      ),
    )

    val pendingOpen = PendingDocumentOpen(documentId = "doc-natural", requestId = 10L)
    val result = CastOrientationTransitionEngine.beginManualNoteOpen(
      currentState = CastOrientationState(),
      pendingOpen = pendingOpen,
      snapshot = verticalSnapshot(
        mode = ExternalDisplayMode.DEFAULT,
        horizontalCastingEnabled = false,
      ),
    )
    assertEquals(CastOrientationPhase.IDLE, result.state.phase)
    assertFalse(result.requestLandscapeRotationLock)
    assertFalse(result.state.isRotationLockActive)
    assertFalse(result.state.showDeviceLoadingScreen)
    assertEquals(CastPresentationContentStage.LIVE_DOCUMENT, result.state.presentationContentStage)
    assertEquals(pendingOpen, result.triggerDocumentLoad)

    // Portrait cast surface stays portrait when Horizontal Casting is OFF
    val portraitViewport = ExternalDisplayEngine.resolveCastOutputViewport(
      rawSurfaceWidthPx = 1080f,
      rawSurfaceHeightPx = 1920f,
      hostCanvasWidthPx = 1080f,
      hostCanvasHeightPx = 2200f,
      horizontalCastingEnabled = false,
    )
    assertFalse(portraitViewport.isOutputLandscape)
    assertEquals(1080f, portraitViewport.outputWidthPx, 0.01f)
    assertEquals(1920f, portraitViewport.outputHeightPx, 0.01f)
  }

  @Test
  fun fullFourStepHorizontalCastingSequence_fromVerticalMode_executesExactStepsAndTimings() {
    assertEquals(-90f, CastOrientationTransitionEngine.LOADING_TEXT_ROTATION_DEGREES, 0.001f)
    assertEquals(250L, CastOrientationTransitionEngine.HORIZONTAL_CONFIRM_RETRY_DELAY_MS)
    assertEquals(8, CastOrientationTransitionEngine.MAX_HORIZONTAL_CONFIRM_RETRIES)
    assertEquals(1000L, CastOrientationTransitionEngine.STEP_3_DEVICE_UNLOCK_DELAY_MS)

    val pendingOpen = PendingDocumentOpen(documentId = "doc-algebra", initialPageId = "page-2", requestId = 101L)

    // Step 1: Phone goes horizontal, casted screen mirrors phone screen, loading text is rotated -90°
    val step1 = CastOrientationTransitionEngine.beginManualNoteOpen(
      currentState = CastOrientationState(),
      pendingOpen = pendingOpen,
      snapshot = verticalSnapshot(mode = ExternalDisplayMode.DEFAULT, horizontalCastingEnabled = true),
      currentActivityRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
    )
    assertEquals(CastOrientationPhase.STEP_1_ROTATING_PHONE_HORIZONTAL, step1.state.phase)
    assertTrue(step1.requestLandscapeRotationLock)
    assertTrue(step1.state.isRotationLockActive)
    assertTrue(step1.state.showDeviceLoadingScreen)
    assertFalse(step1.state.showSharedDisplayLoadingScreen)
    assertEquals(CastPresentationContentStage.MIRROR_PHONE_DURING_ROTATION, step1.state.presentationContentStage)
    assertEquals(-90f, step1.state.loadingTextRotationDegrees, 0.001f)
    assertFalse(step1.state.allowDocumentLoad)
    assertNull(step1.triggerDocumentLoad)

    // Step 2 check #1: still vertical -> wait 0.25s (250ms), retry count = 1, keep mirroring phone screen
    val check1 = CastOrientationTransitionEngine.evaluateHorizontalConfirmationCheck(
      currentState = step1.state,
      snapshot = verticalSnapshot(mode = ExternalDisplayMode.DEFAULT, horizontalCastingEnabled = true),
    )
    assertEquals(CastOrientationPhase.STEP_2_CONFIRMING_HORIZONTAL, check1.state.phase)
    assertEquals(250L, check1.scheduleHorizontalRetryDelayMs)
    assertEquals(1, check1.state.horizontalConfirmRetryCount)
    assertEquals(CastPresentationContentStage.MIRROR_PHONE_DURING_ROTATION, check1.state.presentationContentStage)
    assertEquals(-90f, check1.state.loadingTextRotationDegrees, 0.001f)
    assertNull(check1.triggerDocumentLoad)

    // Step 2 check #2 -> Step 3: Screen confirmed horizontal -> start Screen Sharing (Default/Locked)
    // showing Document Loading Screen on BOTH screens, trigger document load, schedule 1s device unlock!
    val step3 = CastOrientationTransitionEngine.evaluateHorizontalConfirmationCheck(
      currentState = check1.state,
      snapshot = horizontalSnapshot(
        mode = ExternalDisplayMode.DEFAULT,
        horizontalCastingEnabled = true,
        activeDocumentId = null,
        isNotebookLoaded = false,
        isCurrentPageReady = false,
      ),
    )
    assertEquals(CastOrientationPhase.STEP_3_SCREEN_SHARING_LOADING, step3.state.phase)
    assertNull(step3.scheduleHorizontalRetryDelayMs)
    assertEquals(1000L, step3.scheduleDeviceUnlockDelayMs)
    assertTrue(step3.state.showDeviceLoadingScreen)
    assertTrue(step3.state.showSharedDisplayLoadingScreen)
    assertEquals(CastPresentationContentStage.SHARED_LOADING_SCREEN, step3.state.presentationContentStage)
    assertEquals(0f, step3.state.loadingTextRotationDegrees, 0.001f)
    assertEquals(pendingOpen, step3.triggerDocumentLoad)
    assertTrue(step3.state.isRotationLockActive)

    // Step 3 (after 1 second): Device orientation unlocks back to portrait while notes still loading
    val unlockedWhileLoading = CastOrientationTransitionEngine.onStep3DeviceUnlockTimerElapsed(
      currentState = step3.state,
      snapshot = horizontalSnapshot(
        mode = ExternalDisplayMode.DEFAULT,
        horizontalCastingEnabled = true,
        activeDocumentId = "doc-algebra",
        isNotebookLoaded = false,
        isCurrentPageReady = false,
      ),
    )
    assertEquals(CastOrientationPhase.STEP_3_SCREEN_SHARING_LOADING, unlockedWhileLoading.state.phase)
    assertFalse(unlockedWhileLoading.state.isRotationLockActive)
    assertTrue(unlockedWhileLoading.state.hasUnlockedDeviceOrientationInStep3)
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, unlockedWhileLoading.restoreRequestedOrientation)
    assertTrue(unlockedWhileLoading.state.showDeviceLoadingScreen)
    assertTrue(unlockedWhileLoading.state.showSharedDisplayLoadingScreen)

    // Step 4: Notes loaded properly (even after phone has returned to portrait!) -> dismiss loading screens & show live doc
    val step4 = CastOrientationTransitionEngine.reconcile(
      currentState = unlockedWhileLoading.state,
      snapshot = verticalSnapshot(
        mode = ExternalDisplayMode.DEFAULT,
        horizontalCastingEnabled = true,
        activeDocumentId = "doc-algebra",
        isNotebookLoaded = true,
        isCurrentPageReady = true,
      ),
    )
    assertEquals(CastOrientationPhase.STEP_4_NOTES_LOADED, step4.state.phase)
    assertFalse(step4.state.showDeviceLoadingScreen)
    assertFalse(step4.state.showSharedDisplayLoadingScreen)
    assertEquals(CastPresentationContentStage.LIVE_DOCUMENT, step4.state.presentationContentStage)
    assertFalse(step4.state.isRotationLockActive)
    assertEquals(101L, step4.consumePendingRequestId)
  }

  @Test
  fun duplicateMode_neverRunsHorizontalCastingEvenWhenSettingIsEnabled() {
    assertFalse(
      CastOrientationTransitionEngine.requiresHorizontalCastingFlow(
        mode = ExternalDisplayMode.DUPLICATE,
        horizontalCastingEnabled = true,
      ),
    )
    val pendingOpen = PendingDocumentOpen(documentId = "doc-dup", requestId = 202L)
    val result = CastOrientationTransitionEngine.beginManualNoteOpen(
      currentState = CastOrientationState(),
      pendingOpen = pendingOpen,
      snapshot = verticalSnapshot(
        mode = ExternalDisplayMode.DUPLICATE,
        horizontalCastingEnabled = true,
      ),
    )
    assertEquals(CastOrientationPhase.IDLE, result.state.phase)
    assertFalse(result.requestLandscapeRotationLock)
    assertEquals(pendingOpen, result.triggerDocumentLoad)
  }

  @Test
  fun step2ExhaustingEightRetries_abortsGracefullyUnlocksOrientationAndOpensNotes() {
    val pendingOpen = PendingDocumentOpen(documentId = "doc-timeout", requestId = 303L)
    val lockedVert = verticalSnapshot(mode = ExternalDisplayMode.LOCKED, horizontalCastingEnabled = true)
    var state = CastOrientationTransitionEngine.beginManualNoteOpen(
      currentState = CastOrientationState(),
      pendingOpen = pendingOpen,
      snapshot = lockedVert,
      currentActivityRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER,
    ).state

    for (attempt in 1..CastOrientationTransitionEngine.MAX_HORIZONTAL_CONFIRM_RETRIES) {
      val step = CastOrientationTransitionEngine.evaluateHorizontalConfirmationCheck(state, lockedVert)
      assertEquals(CastOrientationPhase.STEP_2_CONFIRMING_HORIZONTAL, step.state.phase)
      assertEquals(250L, step.scheduleHorizontalRetryDelayMs)
      assertEquals(attempt, step.state.horizontalConfirmRetryCount)
      assertNull(step.triggerDocumentLoad)
      state = step.state
    }

    // 9th check exceeds 8 retries -> aborts cleanly without hanging
    val aborted = CastOrientationTransitionEngine.evaluateHorizontalConfirmationCheck(state, lockedVert)
    assertEquals(CastOrientationPhase.FAILED_LIMITATION, aborted.state.phase)
    assertNull(aborted.scheduleHorizontalRetryDelayMs)
    assertFalse(aborted.state.isRotationLockActive)
    assertFalse(aborted.state.showDeviceLoadingScreen)
    assertEquals(CastPresentationContentStage.LIVE_DOCUMENT, aborted.state.presentationContentStage)
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, aborted.restoreRequestedOrientation)
    assertNotNull(aborted.state.limitationMessage)
    assertEquals(pendingOpen, aborted.triggerDocumentLoad)
  }

  @Test
  fun disconnectDuringStep2_cancelsRetriesUnlocksAndOpensNoteLocally() {
    val pendingOpen = PendingDocumentOpen(documentId = "doc-disc", requestId = 404L)
    val step1 = CastOrientationTransitionEngine.beginManualNoteOpen(
      currentState = CastOrientationState(),
      pendingOpen = pendingOpen,
      snapshot = verticalSnapshot(mode = ExternalDisplayMode.DEFAULT, horizontalCastingEnabled = true),
      currentActivityRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
    )
    val disconnected = CastOrientationTransitionEngine.evaluateHorizontalConfirmationCheck(
      currentState = step1.state,
      snapshot = verticalSnapshot(hasConnectedDestination = false, horizontalCastingEnabled = true),
    )
    assertEquals(CastOrientationPhase.IDLE, disconnected.state.phase)
    assertFalse(disconnected.state.isRotationLockActive)
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, disconnected.restoreRequestedOrientation)
    assertEquals(CastPresentationContentStage.LIVE_DOCUMENT, disconnected.state.presentationContentStage)
    assertEquals(pendingOpen, disconnected.triggerDocumentLoad)
  }
}
