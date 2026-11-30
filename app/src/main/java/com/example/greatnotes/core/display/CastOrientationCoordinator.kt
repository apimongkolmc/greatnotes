package com.example.greatnotes.core.display

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import com.example.greatnotes.core.model.ExternalDisplayMode

/**
 * Unwraps nested [ContextWrapper] layers to locate the hosting [Activity], if any.
 */
tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

/**
 * Represents a user-initiated request to open a specific note/notebook whose document loading
 * runs through the 4-step **Horizontal Casting** sequence when enabled for Default/Locked Cast View.
 */
data class PendingDocumentOpen(
  val documentId: String,
  val initialPageId: String? = null,
  val requestId: Long = 0L,
)

/**
 * Live probe of the actual dimensions currently displayed by the active Screen Sharing /
 * external presentation output.
 */
data class SharedDisplayResolutionProbe(
  val isAvailable: Boolean,
  val actualWidthPx: Int,
  val actualHeightPx: Int,
) {
  val isConfirmedLandscape: Boolean
    get() = isAvailable && actualWidthPx > 0 && actualHeightPx > 0 && actualWidthPx > actualHeightPx
}

/**
 * Controls what the external [GreatnotesPresentationDialog] / Screen Sharing output shows across
 * the 4-step **Horizontal Casting** sequence:
 * - [LIVE_DOCUMENT]: Normal live Cast View canvas (portrait or landscape) or Lock Screen frozen frame.
 * - [MIRROR_PHONE_DURING_ROTATION]: Step 1 & Step 2 — temporarily hides the custom Presentation
 *   window so the casted screen shows the phone screen itself while rotating to horizontal.
 * - [SHARED_LOADING_SCREEN]: Step 3 — Screen Sharing starts in Default/Locked mode displaying the
 *   Document Loading Screen while the device also shows the Document Loading Screen and unlocks
 *   orientation after 1 second.
 */
enum class CastPresentationContentStage {
  LIVE_DOCUMENT,
  MIRROR_PHONE_DURING_ROTATION,
  SHARED_LOADING_SCREEN,
}

/**
 * Exact 4-step **Horizontal Casting** lifecycle phases (active ONLY when the `"Horizontal Casting"`
 * setting is toggled ON and Cast View is in [ExternalDisplayMode.DEFAULT] or [ExternalDisplayMode.LOCKED];
 * never applied when Horizontal Casting is OFF or in [ExternalDisplayMode.DUPLICATE]):
 *
 * 1. [STEP_1_ROTATING_PHONE_HORIZONTAL]: Phone screen rotates horizontal; casted screen mirrors
 *    phone screen; device shows loading screen rotated `-90°` if previously in vertical mode.
 * 2. [STEP_2_CONFIRMING_HORIZONTAL]: App confirms screen is in horizontal mode. If confirmed,
 *    advances to Step 3. If not, waits **0.25s** and retries up to **8 times**.
 * 3. [STEP_3_SCREEN_SHARING_LOADING]: Screen Sharing starts in Default/Locked mode. Both device
 *    and shared display show the Document Loading Screen, document loading starts, and device
 *    orientation unlocks after **1 second** so the phone returns to portrait.
 * 4. [STEP_4_NOTES_LOADED]: Notes are loaded properly and displayed live on both screens.
 */
enum class CastOrientationPhase {
  IDLE,
  STEP_1_ROTATING_PHONE_HORIZONTAL,
  STEP_2_CONFIRMING_HORIZONTAL,
  STEP_3_SCREEN_SHARING_LOADING,
  STEP_4_NOTES_LOADED,
  FAILED_LIMITATION,
}

/**
 * Complete readiness snapshot for verifying phone orientation, document load progress, and
 * connected external display state.
 */
data class CastOrientationReadinessSnapshot(
  val hasConnectedDestination: Boolean,
  val sessionKey: String,
  val mode: ExternalDisplayMode,
  val horizontalCastingEnabled: Boolean = false,
  val isEditorActive: Boolean,
  val isTextDocument: Boolean = false,
  val activeDocumentId: String? = null,
  val isNotebookLoaded: Boolean,
  val isCurrentPageReady: Boolean,
  val isConfigLandscape: Boolean,
  val editorWidthPx: Int,
  val editorHeightPx: Int,
  val canvasWidthPx: Int,
  val canvasHeightPx: Int,
  val hasRenderedLandscapeEditorFrame: Boolean = false,
  val isSharedDisplayAvailable: Boolean = false,
  val actualSharedWidthPx: Int = 0,
  val actualSharedHeightPx: Int = 0,
  val isInMultiWindowOrFloatingMode: Boolean = false,
  val isActivityOrientationControlSupported: Boolean = true,
) {
  /**
   * True when the phone/Greatnotes screen has confirmed horizontal dimensions.
   */
  val isScreenHorizontal: Boolean
    get() = isConfigLandscape && editorWidthPx > editorHeightPx && editorWidthPx > 0 && editorHeightPx > 0

  val actualSharedResolution: SharedDisplayResolutionProbe
    get() = SharedDisplayResolutionProbe(
      isAvailable = isSharedDisplayAvailable,
      actualWidthPx = actualSharedWidthPx,
      actualHeightPx = actualSharedHeightPx,
    )

  val isActualSharedOutputLandscape: Boolean
    get() = actualSharedResolution.isConfirmedLandscape
}

/**
 * Immutable state of the 4-step **Horizontal Casting** controller.
 */
data class CastOrientationState(
  val phase: CastOrientationPhase = CastOrientationPhase.IDLE,
  val initializationId: Long = 0L,
  val activeSessionKey: String? = null,
  val targetDocumentId: String? = null,
  val targetInitialPageId: String? = null,
  val targetRequestId: Long? = null,
  val startedFromVerticalMode: Boolean = false,
  val showDeviceLoadingScreen: Boolean = false,
  val showSharedDisplayLoadingScreen: Boolean = false,
  val presentationContentStage: CastPresentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
  val allowDocumentLoad: Boolean = true,
  val hasTriggeredDocumentLoad: Boolean = false,
  val isRotationLockActive: Boolean = false,
  val hasUnlockedDeviceOrientationInStep3: Boolean = false,
  val savedOriginalRequestedOrientation: Int? = null,
  val horizontalConfirmRetryCount: Int = 0,
  val loadingTextRotationDegrees: Float = 0f,
  val isScreenConfirmedHorizontal: Boolean = false,
  val limitationMessage: String? = null,
) {
  val isInitializationInProgress: Boolean
    get() = phase == CastOrientationPhase.STEP_1_ROTATING_PHONE_HORIZONTAL ||
      phase == CastOrientationPhase.STEP_2_CONFIRMING_HORIZONTAL ||
      phase == CastOrientationPhase.STEP_3_SCREEN_SHARING_LOADING
}

/**
 * Deterministic step result combining updated [state] and exact side effects to perform.
 */
data class CastOrientationStepResult(
  val state: CastOrientationState,
  val requestLandscapeRotationLock: Boolean = false,
  val restoreRequestedOrientation: Int? = null,
  val triggerDocumentLoad: PendingDocumentOpen? = null,
  val scheduleHorizontalRetryDelayMs: Long? = null,
  val scheduleDeviceUnlockDelayMs: Long? = null,
  val consumePendingRequestId: Long? = null,
)

/**
 * Pure-Kotlin deterministic state machine implementing the exact 4-step **Horizontal Casting** flow:
 *
 * When `"Horizontal Casting"` is ON and casting is active in [ExternalDisplayMode.DEFAULT] or
 * [ExternalDisplayMode.LOCKED] (never in [ExternalDisplayMode.DUPLICATE]):
 *
 * 1. **Phone Screen goes Horizontal**: Casted screen shows the phone screen
 *    ([CastPresentationContentStage.MIRROR_PHONE_DURING_ROTATION]). Device loading indicator is
 *    rotated **-90°** (`-90f`) if previously in vertical/portrait mode.
 * 2. **Confirm screen is on horizontal mode**: If confirmed horizontal, advances to Step 3.
 *    Otherwise waits **0.25 seconds (`250L` ms)** and retries up to **8 times**.
 * 3. **Screen Sharing starts**: Cast View Default/Locked presentation starts showing the
 *    **Document Loading Screen** on BOTH device and shared display, notebook loading begins, and
 *    device orientation unlocks after **1 second (`1000L` ms)** to return to portrait.
 * 4. **Notes Loaded Properly**: Once orientation unlock and document loading finish, both loading
 *    screens dismiss and the notes display live.
 */
object CastOrientationTransitionEngine {

  const val LOADING_TEXT_LABEL: String = "Loading"
  const val STEP_1_2_ROTATING_SUBTITLE: String = "Switching screen to horizontal…"
  const val STEP_3_LOADING_DOCUMENT_SUBTITLE: String = "Loading document…"

  /** Rotated -90° when entering Horizontal Casting from vertical/portrait mode. */
  const val LOADING_TEXT_ROTATION_DEGREES: Float = -90f

  /** Exact retry interval (0.25 seconds) while confirming horizontal orientation in Step 2. */
  const val HORIZONTAL_CONFIRM_RETRY_DELAY_MS: Long = 250L

  /** Exact maximum retry attempts (8 times) in Step 2. */
  const val MAX_HORIZONTAL_CONFIRM_RETRIES: Int = 8

  /** Exact delay (1 second) in Step 3 before unlocking device orientation back to portrait. */
  const val STEP_3_DEVICE_UNLOCK_DELAY_MS: Long = 1000L

  const val TARGET_LANDSCAPE_ORIENTATION: Int = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

  const val MULTI_WINDOW_LIMITATION_MESSAGE: String =
    "Horizontal Casting rotation is unavailable in split-screen or floating windows. Notes opened directly."

  const val OS_POLICY_LIMITATION_MESSAGE: String =
    "This device prevented rotating to horizontal mode automatically. Notes opened directly."

  const val HORIZONTAL_CONFIRM_TIMEOUT_MESSAGE: String =
    "Screen did not confirm horizontal mode after 8 checks. Opening notes directly."

  /**
   * Horizontal Casting flow applies ONLY when `"Horizontal Casting"` is toggled ON AND
   * Cast View mode is [ExternalDisplayMode.DEFAULT] or [ExternalDisplayMode.LOCKED] (never DUPLICATE).
   */
  fun requiresHorizontalCastingFlow(
    mode: ExternalDisplayMode,
    horizontalCastingEnabled: Boolean,
  ): Boolean = horizontalCastingEnabled &&
    (mode == ExternalDisplayMode.DEFAULT || mode == ExternalDisplayMode.LOCKED)

  /**
   * Step 1: User opens a note.
   * - If Horizontal Casting is OFF, not casting, or in Duplicate mode -> opens note immediately
   *   with natural portrait/landscape casting (no rotation lock, no 4-step delay).
   * - If Horizontal Casting is ON and casting in Default/Locked -> enters Step 1: requests
   *   horizontal orientation, mirrors phone screen on casted output, and rotates `"Loading"`
   *   by `-90°` if previously in vertical mode.
   */
  fun beginManualNoteOpen(
    currentState: CastOrientationState,
    pendingOpen: PendingDocumentOpen,
    snapshot: CastOrientationReadinessSnapshot,
    currentActivityRequestedOrientation: Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
  ): CastOrientationStepResult {
    if (currentState.isInitializationInProgress && currentState.targetRequestId == pendingOpen.requestId) {
      return CastOrientationStepResult(state = currentState)
    }

    val shouldRunFlow = snapshot.hasConnectedDestination &&
      requiresHorizontalCastingFlow(snapshot.mode, snapshot.horizontalCastingEnabled)

    if (!shouldRunFlow) {
      val restore = if (currentState.isRotationLockActive) {
        currentState.savedOriginalRequestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      } else null
      return CastOrientationStepResult(
        state = CastOrientationState(
          phase = CastOrientationPhase.IDLE,
          initializationId = currentState.initializationId + 1L,
          activeSessionKey = null,
          targetDocumentId = pendingOpen.documentId,
          targetInitialPageId = pendingOpen.initialPageId,
          targetRequestId = pendingOpen.requestId,
          showDeviceLoadingScreen = false,
          showSharedDisplayLoadingScreen = false,
          presentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
          allowDocumentLoad = true,
          hasTriggeredDocumentLoad = true,
          isRotationLockActive = false,
          savedOriginalRequestedOrientation = null,
          isScreenConfirmedHorizontal = snapshot.isScreenHorizontal,
        ),
        restoreRequestedOrientation = restore,
        triggerDocumentLoad = pendingOpen,
        consumePendingRequestId = pendingOpen.requestId,
      )
    }

    if (!snapshot.isScreenHorizontal &&
      (snapshot.isInMultiWindowOrFloatingMode || !snapshot.isActivityOrientationControlSupported)
    ) {
      val msg = if (snapshot.isInMultiWindowOrFloatingMode) {
        MULTI_WINDOW_LIMITATION_MESSAGE
      } else {
        OS_POLICY_LIMITATION_MESSAGE
      }
      val restore = if (currentState.isRotationLockActive) {
        currentState.savedOriginalRequestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      } else null
      return CastOrientationStepResult(
        state = CastOrientationState(
          phase = CastOrientationPhase.FAILED_LIMITATION,
          initializationId = currentState.initializationId + 1L,
          activeSessionKey = snapshot.sessionKey,
          targetDocumentId = pendingOpen.documentId,
          targetInitialPageId = pendingOpen.initialPageId,
          targetRequestId = pendingOpen.requestId,
          showDeviceLoadingScreen = false,
          showSharedDisplayLoadingScreen = false,
          presentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
          allowDocumentLoad = true,
          hasTriggeredDocumentLoad = true,
          isRotationLockActive = false,
          savedOriginalRequestedOrientation = null,
          isScreenConfirmedHorizontal = false,
          limitationMessage = msg,
        ),
        restoreRequestedOrientation = restore,
        triggerDocumentLoad = pendingOpen,
        consumePendingRequestId = pendingOpen.requestId,
      )
    }

    val nextInitId = currentState.initializationId + 1L
    val savedOriginal = currentState.savedOriginalRequestedOrientation ?: currentActivityRequestedOrientation
    val wasVertical = !snapshot.isScreenHorizontal

    // Step 1 — Phone screen goes horizontal; casted screen mirrors phone screen;
    // loading text is rotated -90° if previously in vertical mode.
    return CastOrientationStepResult(
      state = CastOrientationState(
        phase = CastOrientationPhase.STEP_1_ROTATING_PHONE_HORIZONTAL,
        initializationId = nextInitId,
        activeSessionKey = snapshot.sessionKey,
        targetDocumentId = pendingOpen.documentId,
        targetInitialPageId = pendingOpen.initialPageId,
        targetRequestId = pendingOpen.requestId,
        startedFromVerticalMode = wasVertical,
        showDeviceLoadingScreen = true,
        showSharedDisplayLoadingScreen = false,
        presentationContentStage = CastPresentationContentStage.MIRROR_PHONE_DURING_ROTATION,
        allowDocumentLoad = false,
        hasTriggeredDocumentLoad = false,
        isRotationLockActive = true,
        hasUnlockedDeviceOrientationInStep3 = false,
        savedOriginalRequestedOrientation = savedOriginal,
        horizontalConfirmRetryCount = 0,
        loadingTextRotationDegrees = if (wasVertical) LOADING_TEXT_ROTATION_DEGREES else 0f,
        isScreenConfirmedHorizontal = snapshot.isScreenHorizontal,
        limitationMessage = null,
      ),
      requestLandscapeRotationLock = true,
    )
  }

  /**
   * Step 2 — Confirm the screen is on horizontal mode:
   * - If confirmed horizontal (`snapshot.isScreenHorizontal == true`): advances to **Step 3**
   *   (Screen Sharing starts in Default/Locked mode showing Document Loading Screen on BOTH
   *   device and shared display, starts loading the note, and schedules 1-second device
   *   orientation unlock).
   * - If NOT yet horizontal: waits **0.25 seconds (`250L` ms)** and retries up to **8 times**.
   * - After 8 failed retries: aborts cleanly without hanging, unlocks orientation, and opens note.
   */
  fun evaluateHorizontalConfirmationCheck(
    currentState: CastOrientationState,
    snapshot: CastOrientationReadinessSnapshot,
  ): CastOrientationStepResult {
    if (currentState.phase != CastOrientationPhase.STEP_1_ROTATING_PHONE_HORIZONTAL &&
      currentState.phase != CastOrientationPhase.STEP_2_CONFIRMING_HORIZONTAL
    ) {
      return CastOrientationStepResult(state = currentState)
    }

    if (!snapshot.hasConnectedDestination ||
      !requiresHorizontalCastingFlow(snapshot.mode, snapshot.horizontalCastingEnabled)
    ) {
      return onSharedDisplayDisconnectedOrDisabled(currentState, snapshot)
    }

    // Confirmed horizontal -> Step 3: Screen Sharing starts + Document Loading Screen on both + 1s unlock!
    if (snapshot.isScreenHorizontal) {
      val pendingLoad = if (!currentState.hasTriggeredDocumentLoad && currentState.targetDocumentId != null) {
        PendingDocumentOpen(
          documentId = currentState.targetDocumentId,
          initialPageId = currentState.targetInitialPageId,
          requestId = currentState.targetRequestId ?: currentState.initializationId,
        )
      } else null

      return CastOrientationStepResult(
        state = currentState.copy(
          phase = CastOrientationPhase.STEP_3_SCREEN_SHARING_LOADING,
          showDeviceLoadingScreen = true,
          showSharedDisplayLoadingScreen = true,
          presentationContentStage = CastPresentationContentStage.SHARED_LOADING_SCREEN,
          allowDocumentLoad = true,
          hasTriggeredDocumentLoad = true,
          isRotationLockActive = true,
          hasUnlockedDeviceOrientationInStep3 = false,
          loadingTextRotationDegrees = 0f,
          isScreenConfirmedHorizontal = true,
          limitationMessage = null,
        ),
        triggerDocumentLoad = pendingLoad,
        scheduleDeviceUnlockDelayMs = STEP_3_DEVICE_UNLOCK_DELAY_MS,
      )
    }

    // Not horizontal yet -> retry up to 8 times with 0.25s delay
    val nextRetryCount = currentState.horizontalConfirmRetryCount + 1
    if (nextRetryCount > MAX_HORIZONTAL_CONFIRM_RETRIES) {
      return handleLimitationAbort(currentState, snapshot, HORIZONTAL_CONFIRM_TIMEOUT_MESSAGE)
    }

    return CastOrientationStepResult(
      state = currentState.copy(
        phase = CastOrientationPhase.STEP_2_CONFIRMING_HORIZONTAL,
        showDeviceLoadingScreen = true,
        showSharedDisplayLoadingScreen = false,
        presentationContentStage = CastPresentationContentStage.MIRROR_PHONE_DURING_ROTATION,
        allowDocumentLoad = false,
        hasTriggeredDocumentLoad = false,
        isRotationLockActive = true,
        horizontalConfirmRetryCount = nextRetryCount,
        loadingTextRotationDegrees = if (currentState.startedFromVerticalMode) LOADING_TEXT_ROTATION_DEGREES else 0f,
        isScreenConfirmedHorizontal = false,
      ),
      scheduleHorizontalRetryDelayMs = HORIZONTAL_CONFIRM_RETRY_DELAY_MS,
    )
  }

  /**
   * Step 3 (1-second timer) — Unlocks device orientation after 1 second so the phone can return
   * to portrait while Screen Sharing continues displaying Default/Locked output.
   * If the notebook has already finished loading, immediately advances to **Step 4**.
   */
  fun onStep3DeviceUnlockTimerElapsed(
    currentState: CastOrientationState,
    snapshot: CastOrientationReadinessSnapshot,
  ): CastOrientationStepResult {
    if (currentState.phase != CastOrientationPhase.STEP_3_SCREEN_SHARING_LOADING) {
      return CastOrientationStepResult(state = currentState)
    }

    val restore = if (currentState.isRotationLockActive) {
      currentState.savedOriginalRequestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    } else null

    val notesReady = isNoteLoadedProperly(currentState, snapshot)
    return if (notesReady) {
      CastOrientationStepResult(
        state = currentState.copy(
          phase = CastOrientationPhase.STEP_4_NOTES_LOADED,
          showDeviceLoadingScreen = false,
          showSharedDisplayLoadingScreen = false,
          presentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
          allowDocumentLoad = true,
          hasTriggeredDocumentLoad = true,
          isRotationLockActive = false,
          hasUnlockedDeviceOrientationInStep3 = true,
          savedOriginalRequestedOrientation = null,
          limitationMessage = null,
        ),
        restoreRequestedOrientation = restore,
        consumePendingRequestId = currentState.targetRequestId,
      )
    } else {
      CastOrientationStepResult(
        state = currentState.copy(
          phase = CastOrientationPhase.STEP_3_SCREEN_SHARING_LOADING,
          showDeviceLoadingScreen = true,
          showSharedDisplayLoadingScreen = true,
          presentationContentStage = CastPresentationContentStage.SHARED_LOADING_SCREEN,
          isRotationLockActive = false,
          hasUnlockedDeviceOrientationInStep3 = true,
          savedOriginalRequestedOrientation = null,
        ),
        restoreRequestedOrientation = restore,
      )
    }
  }

  /**
   * Reconciles ongoing Step 3 -> Step 4 completion, disconnects, mode switches, or toggling
   * Horizontal Casting OFF mid-session.
   */
  fun reconcile(
    currentState: CastOrientationState,
    snapshot: CastOrientationReadinessSnapshot,
    currentActivityRequestedOrientation: Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
  ): CastOrientationStepResult {
    val shouldManage = snapshot.hasConnectedDestination &&
      snapshot.isEditorActive &&
      requiresHorizontalCastingFlow(snapshot.mode, snapshot.horizontalCastingEnabled)

    if (!shouldManage) {
      return onSharedDisplayDisconnectedOrDisabled(currentState, snapshot)
    }

    val sameSession = currentState.activeSessionKey == snapshot.sessionKey

    if (sameSession && currentState.phase == CastOrientationPhase.STEP_4_NOTES_LOADED) {
      return CastOrientationStepResult(
        state = currentState.copy(
          showDeviceLoadingScreen = false,
          showSharedDisplayLoadingScreen = false,
          presentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
          isRotationLockActive = false,
          isScreenConfirmedHorizontal = snapshot.isScreenHorizontal,
        ),
      )
    }

    if (sameSession && currentState.phase == CastOrientationPhase.FAILED_LIMITATION) {
      return CastOrientationStepResult(
        state = currentState.copy(
          showDeviceLoadingScreen = false,
          showSharedDisplayLoadingScreen = false,
          presentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
          isRotationLockActive = false,
          isScreenConfirmedHorizontal = snapshot.isScreenHorizontal,
        ),
      )
    }

    // Step 1 / Step 2: if screen already became horizontal during composition, allow check loop to advance
    if (currentState.phase == CastOrientationPhase.STEP_1_ROTATING_PHONE_HORIZONTAL ||
      currentState.phase == CastOrientationPhase.STEP_2_CONFIRMING_HORIZONTAL
    ) {
      if (snapshot.isInMultiWindowOrFloatingMode) {
        return handleLimitationAbort(currentState, snapshot, MULTI_WINDOW_LIMITATION_MESSAGE)
      }
      if (snapshot.isScreenHorizontal) {
        return evaluateHorizontalConfirmationCheck(currentState, snapshot)
      }
      return CastOrientationStepResult(
        state = currentState.copy(
          loadingTextRotationDegrees = if (currentState.startedFromVerticalMode) LOADING_TEXT_ROTATION_DEGREES else 0f,
          isScreenConfirmedHorizontal = false,
        ),
      )
    }

    // Step 3: once 1-second device unlock has fired AND notes have loaded properly -> Step 4!
    if (currentState.phase == CastOrientationPhase.STEP_3_SCREEN_SHARING_LOADING) {
      if (currentState.hasUnlockedDeviceOrientationInStep3 && isNoteLoadedProperly(currentState, snapshot)) {
        return CastOrientationStepResult(
          state = currentState.copy(
            phase = CastOrientationPhase.STEP_4_NOTES_LOADED,
            showDeviceLoadingScreen = false,
            showSharedDisplayLoadingScreen = false,
            presentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
            allowDocumentLoad = true,
            hasTriggeredDocumentLoad = true,
            isRotationLockActive = false,
            savedOriginalRequestedOrientation = null,
            limitationMessage = null,
          ),
          consumePendingRequestId = currentState.targetRequestId,
        )
      }
      return CastOrientationStepResult(state = currentState)
    }

    // IDLE while already viewing an open note and user just connected cast / enabled Horizontal Casting
    if (snapshot.isInMultiWindowOrFloatingMode || !snapshot.isActivityOrientationControlSupported) {
      val msg = if (snapshot.isInMultiWindowOrFloatingMode) {
        MULTI_WINDOW_LIMITATION_MESSAGE
      } else {
        OS_POLICY_LIMITATION_MESSAGE
      }
      return CastOrientationStepResult(
        state = CastOrientationState(
          phase = CastOrientationPhase.FAILED_LIMITATION,
          initializationId = currentState.initializationId + 1L,
          activeSessionKey = snapshot.sessionKey,
          targetDocumentId = snapshot.activeDocumentId,
          showDeviceLoadingScreen = false,
          showSharedDisplayLoadingScreen = false,
          presentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
          allowDocumentLoad = true,
          hasTriggeredDocumentLoad = true,
          isRotationLockActive = false,
          limitationMessage = msg,
        ),
      )
    }

    val savedOriginal = currentState.savedOriginalRequestedOrientation ?: currentActivityRequestedOrientation
    val wasVertical = !snapshot.isScreenHorizontal
    return CastOrientationStepResult(
      state = CastOrientationState(
        phase = CastOrientationPhase.STEP_1_ROTATING_PHONE_HORIZONTAL,
        initializationId = currentState.initializationId + 1L,
        activeSessionKey = snapshot.sessionKey,
        targetDocumentId = snapshot.activeDocumentId,
        startedFromVerticalMode = wasVertical,
        showDeviceLoadingScreen = true,
        showSharedDisplayLoadingScreen = false,
        presentationContentStage = CastPresentationContentStage.MIRROR_PHONE_DURING_ROTATION,
        allowDocumentLoad = false,
        hasTriggeredDocumentLoad = snapshot.activeDocumentId != null && snapshot.isNotebookLoaded,
        isRotationLockActive = true,
        hasUnlockedDeviceOrientationInStep3 = false,
        savedOriginalRequestedOrientation = savedOriginal,
        horizontalConfirmRetryCount = 0,
        loadingTextRotationDegrees = if (wasVertical) LOADING_TEXT_ROTATION_DEGREES else 0f,
        isScreenConfirmedHorizontal = snapshot.isScreenHorizontal,
        limitationMessage = null,
      ),
      requestLandscapeRotationLock = true,
    )
  }

  fun isNoteLoadedProperly(
    state: CastOrientationState,
    snapshot: CastOrientationReadinessSnapshot,
  ): Boolean {
    val targetDocMatches = state.targetDocumentId == null || snapshot.activeDocumentId == state.targetDocumentId
    return targetDocMatches && snapshot.isNotebookLoaded && snapshot.isCurrentPageReady
  }

  /**
   * Safely handles Screen Sharing disconnection, switching to Duplicate mode, or toggling
   * Horizontal Casting OFF at any point during initialization.
   */
  fun onSharedDisplayDisconnectedOrDisabled(
    currentState: CastOrientationState,
    snapshot: CastOrientationReadinessSnapshot,
  ): CastOrientationStepResult {
    val restore = if (currentState.isRotationLockActive) {
      currentState.savedOriginalRequestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    } else null
    val pendingFallback = if (!currentState.hasTriggeredDocumentLoad && currentState.targetDocumentId != null) {
      PendingDocumentOpen(
        documentId = currentState.targetDocumentId,
        initialPageId = currentState.targetInitialPageId,
        requestId = currentState.targetRequestId ?: currentState.initializationId,
      )
    } else null

    return CastOrientationStepResult(
      state = CastOrientationState(
        phase = CastOrientationPhase.IDLE,
        initializationId = currentState.initializationId + 1L,
        activeSessionKey = null,
        targetDocumentId = currentState.targetDocumentId,
        targetInitialPageId = currentState.targetInitialPageId,
        targetRequestId = null,
        showDeviceLoadingScreen = false,
        showSharedDisplayLoadingScreen = false,
        presentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
        allowDocumentLoad = true,
        hasTriggeredDocumentLoad = pendingFallback != null || currentState.hasTriggeredDocumentLoad,
        isRotationLockActive = false,
        hasUnlockedDeviceOrientationInStep3 = false,
        savedOriginalRequestedOrientation = null,
        horizontalConfirmRetryCount = 0,
        isScreenConfirmedHorizontal = snapshot.isScreenHorizontal,
        limitationMessage = null,
      ),
      restoreRequestedOrientation = restore,
      triggerDocumentLoad = pendingFallback,
      consumePendingRequestId = currentState.targetRequestId,
    )
  }

  private fun handleLimitationAbort(
    currentState: CastOrientationState,
    snapshot: CastOrientationReadinessSnapshot,
    message: String,
  ): CastOrientationStepResult {
    val restore = if (currentState.isRotationLockActive) {
      currentState.savedOriginalRequestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    } else null
    val fallbackLoad = if (!currentState.hasTriggeredDocumentLoad && currentState.targetDocumentId != null) {
      PendingDocumentOpen(
        documentId = currentState.targetDocumentId,
        initialPageId = currentState.targetInitialPageId,
        requestId = currentState.targetRequestId ?: currentState.initializationId,
      )
    } else null
    return CastOrientationStepResult(
      state = currentState.copy(
        phase = CastOrientationPhase.FAILED_LIMITATION,
        showDeviceLoadingScreen = false,
        showSharedDisplayLoadingScreen = false,
        presentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
        allowDocumentLoad = true,
        hasTriggeredDocumentLoad = true,
        isRotationLockActive = false,
        hasUnlockedDeviceOrientationInStep3 = true,
        savedOriginalRequestedOrientation = null,
        isScreenConfirmedHorizontal = snapshot.isScreenHorizontal,
        limitationMessage = message,
      ),
      restoreRequestedOrientation = restore,
      triggerDocumentLoad = fallbackLoad,
      consumePendingRequestId = currentState.targetRequestId,
    )
  }
}
