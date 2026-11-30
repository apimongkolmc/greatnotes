package com.example.greatnotes.core.display

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.example.greatnotes.core.model.ExternalDisplayMode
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
  val isSuspendedInBackground: Boolean = false,
  val lifecycleOutputState: CastLifecycleOutputState = CastLifecycleOutputState.DISCONNECTED,
  val statusNote: String? = null,
) {
  val activeDisplay: ConnectedExternalDisplay?
    get() = connectedDisplays.firstOrNull { it.displayId == activeDisplayId }
      ?: connectedDisplays.firstOrNull()

  val activeDestinationTitle: String
    get() = activeDisplay?.name ?: "No sharing destination connected"
}

/**
 * Built-in Cast View controller backed by Android [DisplayManager] with full Lock Screen
 * and Activity/Editor lifecycle management.
 *
 * - Automatically activates Cast View as soon as an external display (Miracast, wired USB-C
 *   DisplayPort/HDMI where hardware supports it, or Google Cast presentation display) or an
 *   app screen-sharing virtual display connects.
 * - No manual "Start Sharing" button is required.
 * - Disconnecting an external display or ending screen sharing to another app automatically
 *   ends that Cast View session (including when Greatnotes is minimized).
 * - Supports all three Cast View modes across external displays and app screen sharing:
 *   1. [ExternalDisplayMode.DEFAULT] (Toolbar-free, synchronized zoom & canvas position, live editing; Lock Screen available)
 *   2. [ExternalDisplayMode.LOCKED] (Toolbar-free, locked 100% zoom, live editing; Lock Screen available)
 *   3. [ExternalDisplayMode.DUPLICATE] (Full device screen mirroring including Greatnotes toolbars; Lock Screen unavailable)
 * - Correctly handles foreground/background/editor transitions:
 *   - When Lock Screen is enabled (Default or Locked mode): freezes the last rendered Greatnotes frame
 *     with a small `FROZEN` indicator on the right side of the shared screen when minimized, switching apps,
 *     or leaving the editor, ignoring background changes until Greatnotes returns to the foreground editor.
 *   - When Lock Screen is disabled (Default or Locked mode): clears and suspends the external presentation
 *     surface immediately upon entering the background or leaving the editor so no stale notebook frame
 *     is ever left visible, and automatically resumes when returning to the foreground editor.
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
  private var isAppInForeground: Boolean = true
  private var isEditorActive: Boolean = false
  private var isChangingConfigurations: Boolean = false
  private var isActivityFinishing: Boolean = false
  private var hasRenderedValidFrame: Boolean = false

  private var latestSnapshot: ExternalDisplayFrameSnapshot = ExternalDisplayFrameSnapshot()
  private var frozenSnapshot: ExternalDisplayFrameSnapshot? = null
  private var isRegistered: Boolean = false

  val activeFrozenSnapshot: ExternalDisplayFrameSnapshot?
    get() = frozenSnapshot

  val currentLiveSnapshot: ExternalDisplayFrameSnapshot
    get() = latestSnapshot

  private val displayListener = object : DisplayManager.DisplayListener {
    override fun onDisplayAdded(displayId: Int) {
      refreshDisplaysAndAutoActivate()
    }

    override fun onDisplayRemoved(displayId: Int) {
      if (_state.value.activeDisplayId == displayId) {
        frozenSnapshot = null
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
  ) {
    activeMode = initialMode
    lockScreenEnabled = initialLockScreenEnabled
    if (!isRegistered) {
      displayManager.registerDisplayListener(displayListener, mainHandler)
      isRegistered = true
    }
    refreshDisplaysAndAutoActivate()
  }

  fun refreshDisplays() {
    refreshDisplaysAndAutoActivate()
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
      val preferred = ExternalDisplayEngine.selectPreferredDisplayMode(supportedCandidates)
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
      frozenSnapshot = null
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
    activeMode = mode
    if (!ExternalDisplayEngine.isLockScreenAvailable(mode)) {
      frozenSnapshot = null
    }
    reconcilePresentationLifecycle()
  }

  fun updateLockScreenEnabled(enabled: Boolean) {
    lockScreenEnabled = enabled
    if (!enabled) {
      frozenSnapshot = null
    } else if ((!isAppInForeground || !isEditorActive) &&
      ExternalDisplayEngine.isLockScreenEffective(activeMode, enabled) &&
      hasRenderedValidFrame &&
      frozenSnapshot == null
    ) {
      frozenSnapshot = latestSnapshot.toFrozenLockScreenSnapshot()
    }
    reconcilePresentationLifecycle()
  }

  /**
   * Called when the user enters or leaves the Workspace Editor screen without closing Greatnotes.
   */
  fun onEditorVisibilityChanged(isVisible: Boolean) {
    if (isEditorActive == isVisible) return
    if (!isVisible &&
      ExternalDisplayEngine.isLockScreenEffective(activeMode, lockScreenEnabled) &&
      hasRenderedValidFrame &&
      frozenSnapshot == null
    ) {
      frozenSnapshot = latestSnapshot.toFrozenLockScreenSnapshot()
    }
    isEditorActive = isVisible
    if (isVisible && isAppInForeground) {
      frozenSnapshot = null
    }
    reconcilePresentationLifecycle()
  }

  /**
   * Called when the host Activity enters ON_START / ON_RESUME.
   */
  fun onHostActivityForegrounded() {
    isAppInForeground = true
    isChangingConfigurations = false
    isActivityFinishing = false
    if (isEditorActive) {
      frozenSnapshot = null
    }
    reconcilePresentationLifecycle()
  }

  /**
   * Called when the host Activity enters ON_PAUSE.
   * Pre-captures the clean committed frame before any background transition.
   */
  fun onHostActivityPaused(
    changingConfigurations: Boolean,
    finishing: Boolean,
  ) {
    isChangingConfigurations = changingConfigurations
    isActivityFinishing = finishing
    if (finishing) {
      frozenSnapshot = null
      clearAndDismissPresentationWindow()
      reconcilePresentationLifecycle()
      return
    }
    if (!changingConfigurations &&
      ExternalDisplayEngine.isLockScreenEffective(activeMode, lockScreenEnabled) &&
      hasRenderedValidFrame &&
      frozenSnapshot == null
    ) {
      frozenSnapshot = latestSnapshot.toFrozenLockScreenSnapshot()
    }
  }

  /**
   * Called when the host Activity enters ON_STOP (minimized via Home, switched apps, or device screen locked).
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
      isAppInForeground = false
      frozenSnapshot = null
      clearAndDismissPresentationWindow()
      reconcilePresentationLifecycle()
      return
    }
    if (ExternalDisplayEngine.isLockScreenEffective(activeMode, lockScreenEnabled) &&
      hasRenderedValidFrame &&
      frozenSnapshot == null
    ) {
      frozenSnapshot = latestSnapshot.toFrozenLockScreenSnapshot()
    }
    isAppInForeground = false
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
      frozenSnapshot = null
      release()
    }
  }

  fun updateFrame(
    snapshot: ExternalDisplayFrameSnapshot,
    mode: ExternalDisplayMode,
    lockScreen: Boolean = lockScreenEnabled,
  ) {
    activeMode = mode
    lockScreenEnabled = lockScreen

    // Always record the latest notebook snapshot in memory so returning to the foreground
    // immediately synchronizes the shared display with current notebook state.
    val cleanLiveSnapshot = snapshot.copy(isFrozen = false, isSuspendedBlank = false)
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
      isAppInForeground = isAppInForeground,
      isEditorActive = isEditorActive,
      isChangingConfigurations = isChangingConfigurations,
      isActivityFinishing = isActivityFinishing,
      hasRenderedValidFrame = hasRenderedValidFrame,
    )

    if (target == null || decision.outputState == CastLifecycleOutputState.DISCONNECTED) {
      frozenSnapshot = null
      clearAndDismissPresentationWindow()
      _state.update {
        it.copy(
          isCastViewActive = false,
          isLockScreenEnabled = lockScreenEnabled,
          isLockScreenAvailable = decision.isLockScreenAvailable,
          isFrozenOnSharedDisplay = false,
          isSuspendedInBackground = false,
          lifecycleOutputState = CastLifecycleOutputState.DISCONNECTED,
          statusNote = null,
        )
      }
      return
    }

    when (decision.outputState) {
      CastLifecycleOutputState.DUPLICATE_SYSTEM_MIRROR -> {
        frozenSnapshot = null
        clearAndDismissPresentationWindow()
        _state.update {
          it.copy(
            activeDisplayId = target.displayId,
            isCastViewActive = true,
            isLockScreenEnabled = lockScreenEnabled,
            isLockScreenAvailable = false,
            isFrozenOnSharedDisplay = false,
            isSuspendedInBackground = false,
            lifecycleOutputState = CastLifecycleOutputState.DUPLICATE_SYSTEM_MIRROR,
            statusNote = "${target.name} • Duplicate Mode (mirroring entire screen; Lock Screen unavailable)",
          )
        }
      }

      CastLifecycleOutputState.SUSPENDED_CLEARED -> {
        frozenSnapshot = null
        clearAndDismissPresentationWindow()
        _state.update {
          it.copy(
            activeDisplayId = target.displayId,
            isCastViewActive = false,
            isLockScreenEnabled = lockScreenEnabled,
            isLockScreenAvailable = decision.isLockScreenAvailable,
            isFrozenOnSharedDisplay = false,
            isSuspendedInBackground = true,
            lifecycleOutputState = CastLifecycleOutputState.SUSPENDED_CLEARED,
            statusNote = "${target.name} • Suspended while Greatnotes is in the background",
          )
        }
      }

      CastLifecycleOutputState.FROZEN_LOCK_SCREEN -> {
        val frozen = frozenSnapshot ?: latestSnapshot.toFrozenLockScreenSnapshot().also {
          frozenSnapshot = it
        }
        val shown = showOrUpdatePresentationWindow(
          target = target,
          mode = activeMode,
          snapshot = frozen,
        )
        _state.update {
          it.copy(
            activeDisplayId = target.displayId,
            isCastViewActive = shown,
            isLockScreenEnabled = lockScreenEnabled,
            isLockScreenAvailable = decision.isLockScreenAvailable,
            isFrozenOnSharedDisplay = true,
            isSuspendedInBackground = false,
            lifecycleOutputState = CastLifecycleOutputState.FROZEN_LOCK_SCREEN,
            statusNote = "${target.name} • ${activeMode.displayName} Mode • Lock Screen FROZEN",
          )
        }
      }

      CastLifecycleOutputState.LIVE_ACTIVE -> {
        frozenSnapshot = null
        val liveFrame = latestSnapshot.copy(isFrozen = false, isSuspendedBlank = false)
        val shown = showOrUpdatePresentationWindow(
          target = target,
          mode = activeMode,
          snapshot = liveFrame,
        )
        val lockSuffix = if (decision.isLockScreenEffective) " • Lock Screen Ready" else ""
        _state.update {
          it.copy(
            activeDisplayId = target.displayId,
            isCastViewActive = shown,
            isLockScreenEnabled = lockScreenEnabled,
            isLockScreenAvailable = decision.isLockScreenAvailable,
            isFrozenOnSharedDisplay = false,
            isSuspendedInBackground = false,
            lifecycleOutputState = CastLifecycleOutputState.LIVE_ACTIVE,
            statusNote = if (shown) {
              "${target.name} • ${activeMode.displayName} Mode (${target.widthPx}×${target.heightPx})$lockSuffix"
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
      ).also { dialog ->
        dialog.setOnDismissListener {
          if (activePresentation === dialog) {
            activePresentation = null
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
    runCatching {
      existing?.clearSurface()
      existing?.dismiss()
    }
  }

  fun release() {
    frozenSnapshot = null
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
