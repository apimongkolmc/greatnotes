package com.example.greatnotes.core.display

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Surface
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.PrivacyScreenBackgroundPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Live observable state of Greatnotes Cast View, including Lock Screen availability
 * and foreground/background lifecycle state.
 *
 * Cast View activates automatically whenever a supported external display or app screen-sharing
 * destination is connected — there is no manual "Start Sharing" button.
 */
data class ExternalDisplayManagerState(
  val connectedDisplays: List<ConnectedExternalDisplay> = emptyList(),
  val activeDisplayId: Int? = null,
  val isCastViewActive: Boolean = false,
  val isLockScreenEnabled: Boolean = false,
  val isLockScreenAvailable: Boolean = true,
  val isFrozenOnSharedDisplay: Boolean = false,
  val isFreezingIndicatorVisible: Boolean = false,
  val freezingPhase: CastFreezingPhase = CastFreezingPhase.NONE,
  val isSuspendedInBackground: Boolean = false,
  val lifecycleOutputState: CastLifecycleOutputState = CastLifecycleOutputState.DISCONNECTED,
  val statusNote: String? = null,
  val isSharedSurfaceInitializedInLandscape: Boolean = false,
  val sharedSurfaceWidthPx: Int = 0,
  val sharedSurfaceHeightPx: Int = 0,
  val actualSharedWidthPx: Int = 0,
  val actualSharedHeightPx: Int = 0,
  val isActualSharedDisplayLandscape: Boolean = false,
  val presentationContentStage: CastPresentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
  val orientationLimitationNote: String? = null,
  val isPrivacyModeEnabled: Boolean = false,
  val privacyBackgroundPreset: PrivacyScreenBackgroundPreset = PrivacyScreenBackgroundPreset.BLACK,
) {
  val activeDisplay: ConnectedExternalDisplay?
    get() = connectedDisplays.firstOrNull { it.displayId == activeDisplayId }
      ?: connectedDisplays.firstOrNull()

  val activeDestinationTitle: String
    get() = activeDisplay?.name ?: "No sharing destination connected"
}

/**
 * Built-in Cast View controller backed by Android [DisplayManager] with full Lock Screen,
 * Independent Landscape Output, and Freezing Indicator lifecycle management.
 *
 * - Automatically activates Cast View as soon as an external display (Miracast, wired USB-C
 *   DisplayPort/HDMI where hardware supports it, or Google Cast presentation display) or an
 *   app screen-sharing virtual display connects.
 * - No manual "Start Sharing" button is required.
 * - Independent Landscape Output:
 *   - Editor in Portrait -> Casted output in Landscape.
 *   - Editor in Landscape -> Casted output in Landscape.
 * - Freezing Indicator Lifecycle:
 *   - Displays `"Freezing"` in the bottom-right corner while the casted output is undergoing the
 *     freezing process ([CastFreezingPhase.FREEZING_IN_PROGRESS]) for at least
 *     [ExternalDisplayEngine.FREEZING_INDICATOR_MIN_VISIBLE_MS] so it never blinks away in 0.1s.
 *   - Captures an immutable offscreen landscape bitmap and removes `"Freezing"` once freezing
 *     completes ([CastFreezingPhase.FROZEN_COMPLETED]).
 *   - Safely aborts without falsely indicating completion if freezing fails or is interrupted
 *     ([CastFreezingPhase.FAILED_OR_INTERRUPTED]).
 */
class ExternalDisplayManager(
  private val context: Context,
) {
  private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
  private val mainHandler = Handler(Looper.getMainLooper())

  private val _state = MutableStateFlow(ExternalDisplayManagerState())
  val state: StateFlow<ExternalDisplayManagerState> = _state.asStateFlow()

  private var activePresentation: GreatnotesPresentationDialog? = null
  private var activeMode: ExternalDisplayMode = ExternalDisplayMode.DEFAULT
  private var lockScreenEnabled: Boolean = false
  private var horizontalCastingEnabled: Boolean = false
  private var privacyModeEnabled: Boolean = false
  private var privacyBackgroundPreset: PrivacyScreenBackgroundPreset = PrivacyScreenBackgroundPreset.BLACK
  private var isAppInForeground: Boolean = true
  private var isAppPaused: Boolean = false
  private var isEditorActive: Boolean = false
  private var isChangingConfigurations: Boolean = false
  private var isActivityFinishing: Boolean = false
  private var hasRenderedValidFrame: Boolean = false
  private var freezingPhase: CastFreezingPhase = CastFreezingPhase.NONE
  private var freezingStartedAtMs: Long = 0L
  private var pendingFreezeCompletionRunnable: Runnable? = null

  private val effectivelyInForeground: Boolean
    get() = isAppInForeground && !isAppPaused

  private var latestSnapshot: ExternalDisplayFrameSnapshot = ExternalDisplayFrameSnapshot()
  private var frozenSnapshot: ExternalDisplayFrameSnapshot? = null
  private var presentationContentStage: CastPresentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT
  private var liveSinglePageTransitionProgress: Float = 0f
  private var pendingCommittedTransitionPageIndex: Int? = null
  private var isRegistered: Boolean = false

  val activeFrozenSnapshot: ExternalDisplayFrameSnapshot?
    get() = frozenSnapshot

  val currentLiveSnapshot: ExternalDisplayFrameSnapshot
    get() = latestSnapshot

  val currentFreezingPhase: CastFreezingPhase
    get() = freezingPhase

  private val displayListener = object : DisplayManager.DisplayListener {
    override fun onDisplayAdded(displayId: Int) {
      refreshDisplaysAndAutoActivate()
    }

    override fun onDisplayRemoved(displayId: Int) {
      if (_state.value.activeDisplayId == displayId) {
        cancelPendingFreezeCompletion()
        val interrupted = freezingPhase == CastFreezingPhase.FREEZING_IN_PROGRESS
        clearFrozenSnapshot(
          nextPhase = if (interrupted) CastFreezingPhase.FAILED_OR_INTERRUPTED else CastFreezingPhase.NONE,
        )
        clearAndDismissPresentationWindow()
      }
      refreshDisplaysAndAutoActivate()
    }

    override fun onDisplayChanged(displayId: Int) {
      refreshDisplaysAndAutoActivate()
    }
  }

  fun startMonitoring(
    initialMode: ExternalDisplayMode = activeMode,
    initialLockScreenEnabled: Boolean = lockScreenEnabled,
    initialHorizontalCastingEnabled: Boolean = horizontalCastingEnabled,
    initialPrivacyModeEnabled: Boolean = privacyModeEnabled,
    initialPrivacyBackgroundPreset: PrivacyScreenBackgroundPreset = privacyBackgroundPreset,
  ) {
    val changed = !isRegistered ||
      activeMode != initialMode ||
      lockScreenEnabled != initialLockScreenEnabled ||
      horizontalCastingEnabled != initialHorizontalCastingEnabled ||
      privacyModeEnabled != initialPrivacyModeEnabled ||
      privacyBackgroundPreset != initialPrivacyBackgroundPreset
    activeMode = initialMode
    lockScreenEnabled = initialLockScreenEnabled
    horizontalCastingEnabled = initialHorizontalCastingEnabled
    privacyModeEnabled = initialPrivacyModeEnabled
    privacyBackgroundPreset = initialPrivacyBackgroundPreset
    if (!isRegistered) {
      displayManager.registerDisplayListener(displayListener, mainHandler)
      isRegistered = true
    }
    if (changed) {
      refreshDisplaysAndAutoActivate()
    }
  }

  fun updateHorizontalCastingEnabled(enabled: Boolean) {
    if (horizontalCastingEnabled == enabled) return
    horizontalCastingEnabled = enabled
    refreshDisplaysAndAutoActivate()
  }

  fun updatePrivacyModeEnabled(enabled: Boolean) {
    if (privacyModeEnabled == enabled) return
    privacyModeEnabled = enabled
    if (enabled) {
      // Privacy Mode strictly overrides Lock Screen; clear any frozen frame immediately
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
    }
    reconcilePresentationLifecycle()
  }

  fun updatePrivacyBackgroundPreset(preset: PrivacyScreenBackgroundPreset) {
    if (privacyBackgroundPreset == preset) return
    privacyBackgroundPreset = preset
    _state.update { it.copy(privacyBackgroundPreset = preset) }
    if (privacyModeEnabled) {
      reconcilePresentationLifecycle()
    }
  }

  fun refreshDisplays() {
    refreshDisplaysAndAutoActivate()
  }

  private fun cancelPendingFreezeCompletion() {
    pendingFreezeCompletionRunnable?.let { mainHandler.removeCallbacks(it) }
    pendingFreezeCompletionRunnable = null
  }

  private fun clearFrozenSnapshot(nextPhase: CastFreezingPhase = CastFreezingPhase.NONE) {
    cancelPendingFreezeCompletion()
    val oldBitmap = frozenSnapshot?.frozenBitmap
    frozenSnapshot = null
    freezingPhase = nextPhase
    freezingStartedAtMs = 0L
    if (oldBitmap != null && !oldBitmap.isRecycled) {
      // Delay recycling by one frame so the presentation surface never draws a recycled bitmap mid-transition
      mainHandler.post {
        if (frozenSnapshot?.frozenBitmap !== oldBitmap && !oldBitmap.isRecycled) {
          runCatching { oldBitmap.recycle() }
        }
      }
    }
  }

  /**
   * Begins the frame-freezing process (`"Freezing"` indicator visible in bottom-right corner),
   * captures a clean immutable landscape bitmap, and transitions to [CastFreezingPhase.FROZEN_COMPLETED]
   * while keeping the bottom-right `"Freezing"` indicator continuously visible for the ENTIRE duration
   * the shared display remains frozen (until Greatnotes returns to the foreground editor).
   *
   * If no valid frame exists or Lock Screen is not effective, marks the operation as
   * [CastFreezingPhase.FAILED_OR_INTERRUPTED] without falsely indicating completion.
   */
  fun beginFreezingOperation(): Boolean {
    if (!ExternalDisplayEngine.isLockScreenEffective(activeMode, lockScreenEnabled) || !hasRenderedValidFrame) {
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.FAILED_OR_INTERRUPTED)
      return false
    }
    // If already frozen or actively freezing, keep the captured frozen frame & "Freezing" indicator intact
    if ((freezingPhase == CastFreezingPhase.FREEZING_IN_PROGRESS ||
        freezingPhase == CastFreezingPhase.FROZEN_COMPLETED) &&
      frozenSnapshot != null
    ) {
      return true
    }

    cancelPendingFreezeCompletion()
    freezingStartedAtMs = SystemClock.elapsedRealtime()
    val capturedBitmap = runCatching {
      activePresentation?.captureCleanLandscapeBitmap(latestSnapshot, activeMode)
    }.getOrNull()

    val oldBitmap = frozenSnapshot?.frozenBitmap
    val inProgress = latestSnapshot.toFreezingInProgressSnapshot(capturedFrozenBitmap = capturedBitmap)
    frozenSnapshot = inProgress
    freezingPhase = CastFreezingPhase.FREEZING_IN_PROGRESS
    if (oldBitmap != null && oldBitmap !== capturedBitmap && !oldBitmap.isRecycled) {
      mainHandler.post {
        if (frozenSnapshot?.frozenBitmap !== oldBitmap && !oldBitmap.isRecycled) {
          runCatching { oldBitmap.recycle() }
        }
      }
    }

    // Push the frozen frame with the bottom-right "Freezing" indicator immediately BEFORE ON_STOP pauses drawing
    val target = _state.value.activeDisplay
    val shown = if (target != null) {
      showOrUpdatePresentationWindow(
        target = target,
        mode = activeMode,
        snapshot = inProgress,
      )
    } else {
      false
    }

    _state.update {
      it.copy(
        isCastViewActive = if (target != null) shown else it.isCastViewActive,
        isFrozenOnSharedDisplay = true,
        isFreezingIndicatorVisible = true,
        freezingPhase = CastFreezingPhase.FREEZING_IN_PROGRESS,
        lifecycleOutputState = if (target != null) CastLifecycleOutputState.FROZEN_LOCK_SCREEN else it.lifecycleOutputState,
        statusNote = target?.let { t -> "${t.name} • ${activeMode.displayName} Mode • Freezing" } ?: it.statusNote,
      )
    }

    // Complete bitmap capture state cleanly while KEEPING the bottom-right "Freezing" indicator visible
    scheduleFreezeCompletion()
    return true
  }

  private fun scheduleFreezeCompletion() {
    cancelPendingFreezeCompletion()
    val delayMs = ExternalDisplayEngine.computeRemainingFreezingDelayMs(
      startedAtMs = freezingStartedAtMs,
      nowMs = SystemClock.elapsedRealtime(),
    )
    val runnable = Runnable {
      pendingFreezeCompletionRunnable = null
      val stillNeedsFrozen = ExternalDisplayEngine.isLockScreenEffective(activeMode, lockScreenEnabled) &&
        (!effectivelyInForeground || !isEditorActive) &&
        !isChangingConfigurations &&
        !isActivityFinishing &&
        _state.value.activeDisplay != null
      if (freezingPhase == CastFreezingPhase.FREEZING_IN_PROGRESS && stillNeedsFrozen) {
        if (completeFreezingOperation()) {
          reconcilePresentationLifecycle()
        }
      }
    }
    pendingFreezeCompletionRunnable = runnable
    mainHandler.postDelayed(runnable, delayMs)
  }

  /**
   * Marks the immutable frozen frame capture as [CastFreezingPhase.FROZEN_COMPLETED] while keeping
   * BOTH the static landscape frame AND the bottom-right `"Freezing"` indicator continuously visible
   * until Greatnotes returns to the foreground editor.
   */
  fun completeFreezingOperation(): Boolean {
    cancelPendingFreezeCompletion()
    if (freezingPhase == CastFreezingPhase.FAILED_OR_INTERRUPTED || !hasRenderedValidFrame) {
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.FAILED_OR_INTERRUPTED)
      return false
    }
    val base = frozenSnapshot ?: latestSnapshot
    val completed = base.toFrozenLockScreenSnapshot(
      phase = CastFreezingPhase.FROZEN_COMPLETED,
      capturedFrozenBitmap = base.frozenBitmap,
    )
    frozenSnapshot = completed
    freezingPhase = CastFreezingPhase.FROZEN_COMPLETED
    return true
  }

  /**
   * Handles a failed or interrupted freezing operation by clearing the `"Freezing"` indicator
   * without falsely indicating frozen completion.
   */
  fun failOrInterruptFreezingOperation() {
    clearFrozenSnapshot(nextPhase = CastFreezingPhase.FAILED_OR_INTERRUPTED)
    reconcilePresentationLifecycle()
  }

  private fun refreshDisplaysAndAutoActivate() {
    val presentationDisplays = runCatching {
      displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
    }.getOrDefault(emptyArray())

    val allSecondaryDisplays = if (presentationDisplays.isNotEmpty()) {
      presentationDisplays.toList()
    } else {
      runCatching {
        displayManager.displays.filter { it.displayId != android.view.Display.DEFAULT_DISPLAY }
      }.getOrDefault(emptyList())
    }

    val mapped = allSecondaryDisplays.map { display ->
      val mode = display.mode
      val supportedCandidates = display.supportedModes.map { m ->
        DisplayModeCandidate(
          modeId = m.modeId,
          widthPx = m.physicalWidth,
          heightPx = m.physicalHeight,
          refreshRateHz = m.refreshRate,
        )
      }
      val preferred = ExternalDisplayEngine.selectPreferredDisplayMode(
        candidates = supportedCandidates,
        preferLandscape = horizontalCastingEnabled,
      )
      val widthPx = preferred?.widthPx ?: mode.physicalWidth
      val heightPx = preferred?.heightPx ?: mode.physicalHeight
      val refreshHz = preferred?.refreshRateHz ?: mode.refreshRate
      val rawName = display.name.orEmpty()
      val isAppShare = ExternalDisplayEngine.isAppScreenShareDestination(rawName)
      val formattedName = ExternalDisplayEngine.formatDestinationDisplayName(
        rawDisplayName = rawName,
        isAppScreenSharing = isAppShare,
        displayId = display.displayId,
      )

      ConnectedExternalDisplay(
        displayId = display.displayId,
        name = formattedName,
        rawDeviceName = rawName.ifBlank { formattedName },
        widthPx = widthPx,
        heightPx = heightPx,
        refreshRateHz = refreshHz,
        isPreferredFullHd = ExternalDisplayEngine.isPreferredFullHd(widthPx, heightPx),
        preferredModeId = preferred?.modeId,
        aspectRatio = if (heightPx > 0) widthPx.toFloat() / heightPx.toFloat() else ExternalDisplayEngine.DEFAULT_ASPECT_RATIO,
        connectionTypeLabel = ExternalDisplayEngine.classifyConnectionType(rawName, isAppShare),
        isAppScreenSharing = isAppShare,
      )
    }

    val currentTarget = mapped.firstOrNull { it.displayId == _state.value.activeDisplayId }
      ?: mapped.firstOrNull()

    if (currentTarget == null) {
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
      clearAndDismissPresentationWindow()
      val available = ExternalDisplayEngine.isLockScreenAvailable(activeMode)
      _state.update {
        it.copy(
          connectedDisplays = emptyList(),
          activeDisplayId = null,
          isCastViewActive = false,
          isLockScreenEnabled = lockScreenEnabled,
          isLockScreenAvailable = available,
          isFrozenOnSharedDisplay = false,
          isFreezingIndicatorVisible = false,
          freezingPhase = CastFreezingPhase.NONE,
          isSuspendedInBackground = false,
          lifecycleOutputState = CastLifecycleOutputState.DISCONNECTED,
          statusNote = null,
        )
      }
      return
    }

    _state.update {
      it.copy(
        connectedDisplays = mapped,
        activeDisplayId = currentTarget.displayId,
      )
    }

    reconcilePresentationLifecycle(targetOverride = currentTarget)
  }

  /**
   * Selects a specific connected destination when multiple displays are attached.
   * Cast View transitions automatically to the selected destination without a manual Start button.
   */
  fun selectDestination(displayId: Int) {
    val target = _state.value.connectedDisplays.firstOrNull { it.displayId == displayId } ?: return
    _state.update { it.copy(activeDisplayId = target.displayId) }
    reconcilePresentationLifecycle(targetOverride = target)
  }

  fun updateMode(mode: ExternalDisplayMode) {
    if (activeMode == mode) return
    activeMode = mode
    if (!ExternalDisplayEngine.isLockScreenAvailable(mode)) {
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
    }
    reconcilePresentationLifecycle()
  }

  fun updateLockScreenEnabled(enabled: Boolean) {
    if (lockScreenEnabled == enabled) return
    lockScreenEnabled = enabled
    if (!enabled) {
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
    } else if (!privacyModeEnabled &&
      (!effectivelyInForeground || !isEditorActive) &&
      ExternalDisplayEngine.isLockScreenEffective(activeMode, enabled) &&
      hasRenderedValidFrame &&
      frozenSnapshot == null
    ) {
      beginFreezingOperation()
    }
    reconcilePresentationLifecycle()
  }

  fun setOrientationLimitationNote(note: String?) {
    if (_state.value.orientationLimitationNote == note) return
    _state.update { it.copy(orientationLimitationNote = note) }
  }

  /**
   * Controls the external display presentation content stage across the 6-step landscape
   * initialization sequence:
   * - [CastPresentationContentStage.STANDBY_WAITING_FOR_LANDSCAPE] (Steps 2–4)
   * - [CastPresentationContentStage.SHARED_LOADING_SCREEN] (Stage B, Step 5 — only after landscape confirmed!)
   * - [CastPresentationContentStage.LIVE_DOCUMENT] (Step 6 & live casting)
   */
  fun setPresentationContentStage(stage: CastPresentationContentStage) {
    if (presentationContentStage == stage && _state.value.presentationContentStage == stage) return
    presentationContentStage = stage
    _state.update { it.copy(presentationContentStage = stage) }
    reconcilePresentationLifecycle()
  }

  /**
   * Actively inspects the **actual** live resolution currently being displayed by the active
   * Screen Sharing / external display output.
   *
   * Never relies on device orientation, Activity orientation, requested display dimensions,
   * or virtual 16:9 aspect-ratio projection.
   */
  @Suppress("DEPRECATION")
  fun inspectActualSharedDisplayResolution(): SharedDisplayResolutionProbe {
    val activeTarget = _state.value.activeDisplay
    val rawDisplay = activeTarget?.let { displayManager.getDisplay(it.displayId) }
    if (activeTarget == null || rawDisplay == null || !rawDisplay.isValid) {
      updateActualSharedResolutionState(isAvailable = false, rawW = 0, rawH = 0)
      return SharedDisplayResolutionProbe(isAvailable = false, actualWidthPx = 0, actualHeightPx = 0)
    }

    // 1. Prefer the live rendered surface dimensions of our attached Presentation window if laid out
    val presentationDims = activePresentation
      ?.takeIf { it.isShowing && it.display.displayId == activeTarget.displayId }
      ?.getActualSurfaceDimensions()
    if (presentationDims != null && presentationDims.first > 0 && presentationDims.second > 0) {
      val (w, h) = presentationDims
      updateActualSharedResolutionState(isAvailable = true, rawW = w, rawH = h)
      return SharedDisplayResolutionProbe(isAvailable = true, actualWidthPx = w, actualHeightPx = h)
    }

    // 2. Otherwise inspect actual current oriented Display metrics from Android DisplayManager
    val realMetrics = DisplayMetrics()
    val gotMetrics = runCatching {
      rawDisplay.getRealMetrics(realMetrics)
    }.isSuccess
    if (gotMetrics && realMetrics.widthPixels > 0 && realMetrics.heightPixels > 0) {
      updateActualSharedResolutionState(
        isAvailable = true,
        rawW = realMetrics.widthPixels,
        rawH = realMetrics.heightPixels,
      )
      return SharedDisplayResolutionProbe(
        isAvailable = true,
        actualWidthPx = realMetrics.widthPixels,
        actualHeightPx = realMetrics.heightPixels,
      )
    }

    // 3. Fallback: actual current mode adjusted for display rotation
    val currentMode = runCatching { rawDisplay.mode }.getOrNull()
    if (currentMode != null && currentMode.physicalWidth > 0 && currentMode.physicalHeight > 0) {
      val rotation = runCatching { rawDisplay.rotation }.getOrDefault(Surface.ROTATION_0)
      val rotated = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
      val w = if (rotated) currentMode.physicalHeight else currentMode.physicalWidth
      val h = if (rotated) currentMode.physicalWidth else currentMode.physicalHeight
      updateActualSharedResolutionState(isAvailable = true, rawW = w, rawH = h)
      return SharedDisplayResolutionProbe(isAvailable = true, actualWidthPx = w, actualHeightPx = h)
    }

    // Uninitialized / unavailable dimensions must NEVER be treated as landscape
    updateActualSharedResolutionState(isAvailable = false, rawW = 0, rawH = 0)
    return SharedDisplayResolutionProbe(isAvailable = false, actualWidthPx = 0, actualHeightPx = 0)
  }

  private fun updateActualSharedResolutionState(
    isAvailable: Boolean,
    rawW: Int,
    rawH: Int,
  ) {
    val probe = SharedDisplayResolutionProbe(
      isAvailable = isAvailable,
      actualWidthPx = rawW,
      actualHeightPx = rawH,
    )
    _state.update { current ->
      current.copy(
        actualSharedWidthPx = rawW,
        actualSharedHeightPx = rawH,
        isActualSharedDisplayLandscape = probe.isConfirmedLandscape,
        sharedSurfaceWidthPx = rawW,
        sharedSurfaceHeightPx = rawH,
        isSharedSurfaceInitializedInLandscape = probe.isConfirmedLandscape,
      )
    }
  }

  /**
   * Called when the user enters or leaves the Workspace Editor screen without closing Greatnotes.
   */
  fun onEditorVisibilityChanged(isVisible: Boolean) {
    if (isEditorActive == isVisible) return
    isEditorActive = isVisible
    if (!isVisible &&
      !privacyModeEnabled &&
      ExternalDisplayEngine.isLockScreenEffective(activeMode, lockScreenEnabled) &&
      hasRenderedValidFrame &&
      frozenSnapshot == null
    ) {
      beginFreezingOperation()
    } else if (isVisible && effectivelyInForeground) {
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
    }
    reconcilePresentationLifecycle()
  }

  /**
   * Called when the host Activity enters ON_START.
   */
  fun onHostActivityStarted() {
    isAppInForeground = true
    isChangingConfigurations = false
    isActivityFinishing = false
  }

  /**
   * Called when the host Activity enters ON_RESUME (returned to foreground).
   * Removes the `"Freezing"` indicator and resumes live rendering immediately.
   */
  fun onHostActivityForegrounded() {
    isAppInForeground = true
    isAppPaused = false
    isChangingConfigurations = false
    isActivityFinishing = false
    if (isEditorActive) {
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
    }
    reconcilePresentationLifecycle()
  }

  /**
   * Called when the host Activity enters ON_PAUSE.
   * Immediately marks the app paused so intervening `updateFrame()` or `onDisplayChanged()`
   * callbacks between `ON_PAUSE` and `ON_STOP` can never wipe out the frozen frame or `"Freezing"` indicator.
   */
  fun onHostActivityPaused(
    changingConfigurations: Boolean,
    finishing: Boolean,
  ) {
    isChangingConfigurations = changingConfigurations
    isActivityFinishing = finishing
    if (finishing) {
      isAppPaused = true
      isAppInForeground = false
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
      clearAndDismissPresentationWindow()
      reconcilePresentationLifecycle()
      return
    }
    if (changingConfigurations) {
      // Orientation transition or config change: keep Cast View alive without false background freeze
      return
    }
    isAppPaused = true
    if (!privacyModeEnabled &&
      ExternalDisplayEngine.isLockScreenEffective(activeMode, lockScreenEnabled) &&
      hasRenderedValidFrame
    ) {
      if (frozenSnapshot == null) {
        beginFreezingOperation()
      }
    }
    reconcilePresentationLifecycle()
  }

  /**
   * Called when the host Activity enters ON_STOP (minimized via Home, switched apps, or device screen locked).
   * Preserves the frozen Lock Screen frame and its bottom-right `"Freezing"` indicator continuously
   * until Greatnotes returns to the foreground, or clears/hides the surface when Lock Screen is disabled.
   */
  fun onHostActivityStopped(
    changingConfigurations: Boolean,
    finishing: Boolean,
  ) {
    isChangingConfigurations = changingConfigurations
    isActivityFinishing = finishing
    if (changingConfigurations) {
      // Device rotation or window resize: keep active state without false background suspension
      return
    }
    if (finishing) {
      isAppPaused = true
      isAppInForeground = false
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
      clearAndDismissPresentationWindow()
      reconcilePresentationLifecycle()
      return
    }
    isAppPaused = true
    isAppInForeground = false
    if (!privacyModeEnabled &&
      ExternalDisplayEngine.isLockScreenEffective(activeMode, lockScreenEnabled) &&
      hasRenderedValidFrame
    ) {
      if (frozenSnapshot == null) {
        beginFreezingOperation()
      } else if (freezingPhase == CastFreezingPhase.FREEZING_IN_PROGRESS && pendingFreezeCompletionRunnable == null) {
        scheduleFreezeCompletion()
      }
    }
    reconcilePresentationLifecycle()
  }

  /**
   * Called when the host Activity enters ON_DESTROY.
   */
  fun onHostActivityDestroyed(
    changingConfigurations: Boolean,
    finishing: Boolean,
  ) {
    isChangingConfigurations = changingConfigurations
    isActivityFinishing = finishing
    if (finishing || !changingConfigurations) {
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
      release()
    }
  }

  /**
   * Fast-path 60fps synchronization of Single Page Mode horizontal swipe/animation progress
   * (`-1f .. +1f`) directly to the active external Presentation without Compose recomposition.
   *
   * When [committedTargetPageIndex] is provided, holds the endpoint (`-1f` or `+1f`) until
   * [updateFrame] delivers the matching [ExternalDisplayFrameSnapshot.activePageIndex], preventing
   * any 1-frame page mismatch between the editor and the shared display.
   */
  fun updateSinglePageTransitionProgress(
    progress: Float,
    committedTargetPageIndex: Int? = null,
  ) {
    val clamped = progress.coerceIn(-1f, 1f)
    if (committedTargetPageIndex != null) {
      pendingCommittedTransitionPageIndex = committedTargetPageIndex
      liveSinglePageTransitionProgress = clamped
    } else if (pendingCommittedTransitionPageIndex == null || kotlin.math.abs(clamped) < 0.0008f) {
      if (kotlin.math.abs(clamped) < 0.0008f && pendingCommittedTransitionPageIndex == null) {
        liveSinglePageTransitionProgress = 0f
      } else {
        liveSinglePageTransitionProgress = clamped
      }
    }

    val syncedSnapshot = latestSnapshot.copy(singlePageTransitionProgress = liveSinglePageTransitionProgress)
    latestSnapshot = syncedSnapshot
    val stateNow = _state.value
    if (stateNow.isCastViewActive &&
      !stateNow.isPrivacyModeEnabled &&
      !stateNow.isFrozenOnSharedDisplay &&
      presentationContentStage == CastPresentationContentStage.LIVE_DOCUMENT
    ) {
      activePresentation?.updateContent(
        snapshot = syncedSnapshot.copy(presentationStage = presentationContentStage),
        mode = activeMode,
      )
    }
  }

  fun updateFrame(
    snapshot: ExternalDisplayFrameSnapshot,
    mode: ExternalDisplayMode,
    lockScreen: Boolean = lockScreenEnabled,
    horizontalCasting: Boolean = horizontalCastingEnabled,
  ) {
    activeMode = mode
    lockScreenEnabled = lockScreen
    horizontalCastingEnabled = horizontalCasting

    // Atomically release held endpoint progress the instant the matching destination page arrives
    val pendingTarget = pendingCommittedTransitionPageIndex
    if (pendingTarget != null && snapshot.activePageIndex == pendingTarget) {
      pendingCommittedTransitionPageIndex = null
      liveSinglePageTransitionProgress = 0f
    } else if (pendingTarget == null && snapshot.activePageIndex != latestSnapshot.activePageIndex) {
      liveSinglePageTransitionProgress = 0f
    }

    // Always record the latest notebook snapshot in memory so returning to the foreground
    // immediately synchronizes the shared display with current notebook state.
    val cleanLiveSnapshot = snapshot.copy(
      isFrozen = false,
      freezingPhase = CastFreezingPhase.NONE,
      isSuspendedBlank = false,
      frozenBitmap = null,
      singlePageTransitionProgress = liveSinglePageTransitionProgress,
      horizontalCastingEnabled = horizontalCastingEnabled,
    )
    latestSnapshot = cleanLiveSnapshot
    if (cleanLiveSnapshot.payload.pageId.isNotEmpty() || cleanLiveSnapshot.isWhiteboard) {
      hasRenderedValidFrame = true
    }

    reconcilePresentationLifecycle()
  }

  private fun reconcilePresentationLifecycle(
    targetOverride: ConnectedExternalDisplay? = null,
  ) {
    val target = targetOverride ?: _state.value.activeDisplay
    val decision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = target != null,
      mode = activeMode,
      lockScreenEnabled = lockScreenEnabled,
      isAppInForeground = effectivelyInForeground,
      isEditorActive = isEditorActive,
      isChangingConfigurations = isChangingConfigurations,
      isActivityFinishing = isActivityFinishing,
      hasRenderedValidFrame = hasRenderedValidFrame,
      freezingPhase = freezingPhase,
      privacyModeEnabled = privacyModeEnabled,
    )

    if (target == null || decision.outputState == CastLifecycleOutputState.DISCONNECTED) {
      clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
      clearAndDismissPresentationWindow()
      _state.update {
        it.copy(
          isCastViewActive = false,
          isLockScreenEnabled = lockScreenEnabled,
          isLockScreenAvailable = decision.isLockScreenAvailable,
          isFrozenOnSharedDisplay = false,
          isFreezingIndicatorVisible = false,
          freezingPhase = CastFreezingPhase.NONE,
          isSuspendedInBackground = false,
          lifecycleOutputState = CastLifecycleOutputState.DISCONNECTED,
          statusNote = null,
          isPrivacyModeEnabled = privacyModeEnabled,
          privacyBackgroundPreset = privacyBackgroundPreset,
        )
      }
      return
    }

    when (decision.outputState) {
      CastLifecycleOutputState.PRIVACY_SCREEN -> {
        clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
        // Push a sanitized privacy-only snapshot containing ZERO notebook content or bitmaps
        val privacyFrame = ExternalDisplayFrameSnapshot(
          isPrivacyModeActive = true,
          privacyBackgroundPreset = privacyBackgroundPreset,
        )
        val shown = showOrUpdatePresentationWindow(
          target = target,
          mode = activeMode,
          snapshot = privacyFrame,
        )
        _state.update {
          it.copy(
            activeDisplayId = target.displayId,
            isCastViewActive = shown,
            isLockScreenEnabled = lockScreenEnabled,
            isLockScreenAvailable = decision.isLockScreenAvailable,
            isFrozenOnSharedDisplay = false,
            isFreezingIndicatorVisible = false,
            freezingPhase = CastFreezingPhase.NONE,
            isSuspendedInBackground = false,
            lifecycleOutputState = CastLifecycleOutputState.PRIVACY_SCREEN,
            isPrivacyModeEnabled = true,
            privacyBackgroundPreset = privacyBackgroundPreset,
            statusNote = if (shown) {
              "${target.name} • Privacy Mode Active (${privacyBackgroundPreset.displayName}) — Notebook hidden"
            } else {
              "${target.name} • Privacy Mode requested (requires an Android Presentation display)"
            },
          )
        }
      }

      CastLifecycleOutputState.DUPLICATE_SYSTEM_MIRROR -> {
        clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
        clearAndDismissPresentationWindow()
        _state.update {
          it.copy(
            activeDisplayId = target.displayId,
            isCastViewActive = true,
            isLockScreenEnabled = lockScreenEnabled,
            isLockScreenAvailable = false,
            isFrozenOnSharedDisplay = false,
            isFreezingIndicatorVisible = false,
            freezingPhase = CastFreezingPhase.NONE,
            isSuspendedInBackground = false,
            lifecycleOutputState = CastLifecycleOutputState.DUPLICATE_SYSTEM_MIRROR,
            isPrivacyModeEnabled = false,
            privacyBackgroundPreset = privacyBackgroundPreset,
            statusNote = "${target.name} • Duplicate Mode (mirroring entire screen; Lock Screen unavailable)",
          )
        }
      }

      CastLifecycleOutputState.SUSPENDED_CLEARED -> {
        val keepFailed = freezingPhase == CastFreezingPhase.FAILED_OR_INTERRUPTED
        clearFrozenSnapshot(
          nextPhase = if (keepFailed) CastFreezingPhase.FAILED_OR_INTERRUPTED else CastFreezingPhase.NONE,
        )
        clearAndDismissPresentationWindow()
        _state.update {
          it.copy(
            activeDisplayId = target.displayId,
            isCastViewActive = false,
            isLockScreenEnabled = lockScreenEnabled,
            isLockScreenAvailable = decision.isLockScreenAvailable,
            isFrozenOnSharedDisplay = false,
            isFreezingIndicatorVisible = false,
            freezingPhase = freezingPhase,
            isSuspendedInBackground = true,
            lifecycleOutputState = CastLifecycleOutputState.SUSPENDED_CLEARED,
            statusNote = "${target.name} • Suspended while Greatnotes is in the background",
          )
        }
      }

      CastLifecycleOutputState.FROZEN_LOCK_SCREEN -> {
        if (frozenSnapshot == null) {
          beginFreezingOperation()
        } else if (freezingPhase == CastFreezingPhase.FREEZING_IN_PROGRESS && pendingFreezeCompletionRunnable == null) {
          scheduleFreezeCompletion()
        }
        val frozen = frozenSnapshot ?: return
        val shown = showOrUpdatePresentationWindow(
          target = target,
          mode = activeMode,
          snapshot = frozen,
        )
        val indicatorVisible = ExternalDisplayEngine.shouldShowFreezingIndicator(freezingPhase)
        _state.update {
          it.copy(
            activeDisplayId = target.displayId,
            isCastViewActive = shown,
            isLockScreenEnabled = lockScreenEnabled,
            isLockScreenAvailable = decision.isLockScreenAvailable,
            isFrozenOnSharedDisplay = true,
            isFreezingIndicatorVisible = indicatorVisible,
            freezingPhase = freezingPhase,
            isSuspendedInBackground = false,
            lifecycleOutputState = CastLifecycleOutputState.FROZEN_LOCK_SCREEN,
            statusNote = if (indicatorVisible) {
              "${target.name} • ${activeMode.displayName} Mode • Freezing…"
            } else {
              "${target.name} • ${activeMode.displayName} Mode • Lock Screen Frozen"
            },
          )
        }
      }

      CastLifecycleOutputState.LIVE_ACTIVE -> {
        clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
        // Horizontal Casting Step 1 & Step 2: temporarily dismiss Presentation so casted screen shows the phone screen!
        if (presentationContentStage == CastPresentationContentStage.MIRROR_PHONE_DURING_ROTATION) {
          clearAndDismissPresentationWindow()
          _state.update {
            it.copy(
              activeDisplayId = target.displayId,
              isCastViewActive = true,
              isLockScreenEnabled = lockScreenEnabled,
              isLockScreenAvailable = decision.isLockScreenAvailable,
              isFrozenOnSharedDisplay = false,
              isFreezingIndicatorVisible = false,
              freezingPhase = CastFreezingPhase.NONE,
              isSuspendedInBackground = false,
              lifecycleOutputState = CastLifecycleOutputState.LIVE_ACTIVE,
              presentationContentStage = presentationContentStage,
              statusNote = "${target.name} • Switching phone to horizontal (mirroring phone screen)…",
            )
          }
          return
        }

        val liveFrame = latestSnapshot.copy(
          isFrozen = false,
          freezingPhase = CastFreezingPhase.NONE,
          isSuspendedBlank = false,
          presentationStage = presentationContentStage,
          frozenBitmap = null,
          horizontalCastingEnabled = horizontalCastingEnabled,
        )
        val shown = showOrUpdatePresentationWindow(
          target = target,
          mode = activeMode,
          snapshot = liveFrame,
        )
        val lockSuffix = if (decision.isLockScreenEffective) " • Lock Screen Ready" else ""
        val orientationLabel = if (target.widthPx >= target.heightPx) "Landscape" else "Portrait"
        _state.update {
          it.copy(
            activeDisplayId = target.displayId,
            isCastViewActive = shown,
            isLockScreenEnabled = lockScreenEnabled,
            isLockScreenAvailable = decision.isLockScreenAvailable,
            isFrozenOnSharedDisplay = false,
            isFreezingIndicatorVisible = false,
            freezingPhase = CastFreezingPhase.NONE,
            isSuspendedInBackground = false,
            lifecycleOutputState = CastLifecycleOutputState.LIVE_ACTIVE,
            presentationContentStage = presentationContentStage,
            isPrivacyModeEnabled = false,
            privacyBackgroundPreset = privacyBackgroundPreset,
            statusNote = if (shown) {
              when (presentationContentStage) {
                CastPresentationContentStage.MIRROR_PHONE_DURING_ROTATION ->
                  "${target.name} • Switching phone to horizontal…"
                CastPresentationContentStage.SHARED_LOADING_SCREEN ->
                  "${target.name} • ${activeMode.displayName} Mode • Loading document…"
                CastPresentationContentStage.LIVE_DOCUMENT ->
                  "${target.name} • ${activeMode.displayName} Mode (${target.widthPx}×${target.heightPx} $orientationLabel)$lockSuffix"
              }
            } else {
              "${target.name} connected (using system screen mirroring)"
            },
          )
        }
      }

      CastLifecycleOutputState.DISCONNECTED -> Unit
    }
  }

  private fun showOrUpdatePresentationWindow(
    target: ConnectedExternalDisplay,
    mode: ExternalDisplayMode,
    snapshot: ExternalDisplayFrameSnapshot,
  ): Boolean {
    val rawDisplay = displayManager.getDisplay(target.displayId)
    if (rawDisplay == null || !rawDisplay.isValid) {
      clearAndDismissPresentationWindow()
      return false
    }

    val existing = activePresentation
    if (existing != null && existing.display.displayId == target.displayId && existing.isShowing) {
      existing.updateContent(snapshot, mode)
      return true
    }

    clearAndDismissPresentationWindow()

    val created = runCatching {
      GreatnotesPresentationDialog(
        outerContext = context,
        display = rawDisplay,
        preferredDisplayModeId = target.preferredModeId,
        onActualSurfaceDimensionsChanged = { rawW, rawH ->
          updateActualSharedResolutionState(isAvailable = true, rawW = rawW, rawH = rawH)
        },
      ).also { dialog ->
        dialog.setOnDismissListener {
          if (activePresentation === dialog) {
            activePresentation = null
            updateActualSharedResolutionState(isAvailable = false, rawW = 0, rawH = 0)
          }
        }
        dialog.show()
        dialog.updateContent(snapshot, mode)
      }
    }.getOrNull()

    activePresentation = created
    return created != null
  }

  private fun clearAndDismissPresentationWindow() {
    val existing = activePresentation
    activePresentation = null
    updateActualSharedResolutionState(isAvailable = false, rawW = 0, rawH = 0)
    runCatching {
      existing?.clearSurface()
      existing?.dismiss()
    }
  }

  fun release() {
    clearFrozenSnapshot(nextPhase = CastFreezingPhase.NONE)
    clearAndDismissPresentationWindow()
    if (isRegistered) {
      runCatching { displayManager.unregisterDisplayListener(displayListener) }
      isRegistered = false
    }
  }

  companion object {
    /**
     * Opens Android's native Cast / Wireless Display settings screen (with safe fallback to Display
     * Settings) so users can connect or disconnect Miracast, Google Cast screen sharing, or external monitors.
     */
    fun openSystemWirelessDisplaySettings(context: Context): Boolean {
      val intents = listOf(
        Intent(Settings.ACTION_CAST_SETTINGS),
        Intent(Settings.ACTION_DISPLAY_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
      )
      for (intent in intents) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching { context.startActivity(intent) }.isSuccess
        if (launched) return true
      }
      return false
    }
  }
}
