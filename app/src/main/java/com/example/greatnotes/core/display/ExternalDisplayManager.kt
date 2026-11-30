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
 * Live observable state of Greatnotes Cast View.
 *
 * Cast View activates automatically whenever a supported external display or app screen-sharing
 * destination is connected — there is no manual "Start Sharing" button.
 */
data class ExternalDisplayManagerState(
  val connectedDisplays: List<ConnectedExternalDisplay> = emptyList(),
  val activeDisplayId: Int? = null,
  val isCastViewActive: Boolean = false,
  val statusNote: String? = null,
) {
  val activeDisplay: ConnectedExternalDisplay?
    get() = connectedDisplays.firstOrNull { it.displayId == activeDisplayId }
      ?: connectedDisplays.firstOrNull()

  val activeDestinationTitle: String
    get() = activeDisplay?.name ?: "No sharing destination connected"
}

/**
 * Built-in Cast View controller backed by Android [DisplayManager].
 *
 * - Automatically activates Cast View as soon as an external display (Miracast, wired USB-C
 *   DisplayPort/HDMI where hardware supports it, or Google Cast presentation display) or an
 *   app screen-sharing virtual display connects.
 * - No manual "Start Sharing" button is required.
 * - Disconnecting an external display or ending screen sharing to another app automatically
 *   ends that Cast View session.
 * - Supports all three Cast View modes across external displays and app screen sharing:
 *   1. [ExternalDisplayMode.DEFAULT] (Toolbar-free, synchronized zoom & canvas position, live editing)
 *   2. [ExternalDisplayMode.LOCKED] (Toolbar-free, locked 100% zoom, live editing)
 *   3. [ExternalDisplayMode.DUPLICATE] (Full device screen mirroring including Greatnotes toolbars)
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
  private var latestSnapshot: ExternalDisplayFrameSnapshot = ExternalDisplayFrameSnapshot()
  private var isRegistered: Boolean = false

  private val displayListener = object : DisplayManager.DisplayListener {
    override fun onDisplayAdded(displayId: Int) {
      refreshDisplaysAndAutoActivate()
    }

    override fun onDisplayRemoved(displayId: Int) {
      if (_state.value.activeDisplayId == displayId) {
        dismissPresentationWindow()
      }
      refreshDisplaysAndAutoActivate()
    }

    override fun onDisplayChanged(displayId: Int) {
      refreshDisplaysAndAutoActivate()
    }
  }

  fun startMonitoring(initialMode: ExternalDisplayMode = activeMode) {
    activeMode = initialMode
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
      dismissPresentationWindow()
      _state.update {
        it.copy(
          connectedDisplays = emptyList(),
          activeDisplayId = null,
          isCastViewActive = false,
          statusNote = null,
        )
      }
      return
    }

    _state.update {
      it.copy(
        connectedDisplays = mapped,
        activeDisplayId = currentTarget.displayId,
        isCastViewActive = true,
      )
    }

    // Automatically activate or update the Cast View presentation window for the connected destination
    syncPresentationForDestination(currentTarget, activeMode, latestSnapshot)
  }

  /**
   * Selects a specific connected destination when multiple displays are attached.
   * Cast View transitions automatically to the selected destination without a manual Start button.
   */
  fun selectDestination(displayId: Int) {
    val target = _state.value.connectedDisplays.firstOrNull { it.displayId == displayId } ?: return
    _state.update { it.copy(activeDisplayId = target.displayId, isCastViewActive = true) }
    syncPresentationForDestination(target, activeMode, latestSnapshot)
  }

  fun updateMode(mode: ExternalDisplayMode) {
    activeMode = mode
    val target = _state.value.activeDisplay
    if (target != null) {
      syncPresentationForDestination(target, mode, latestSnapshot)
    }
  }

  fun updateFrame(snapshot: ExternalDisplayFrameSnapshot, mode: ExternalDisplayMode) {
    latestSnapshot = snapshot
    val modeChanged = activeMode != mode
    activeMode = mode
    val target = _state.value.activeDisplay
    if (target == null) {
      if (activePresentation != null) dismissPresentationWindow()
      return
    }
    if (mode == ExternalDisplayMode.DUPLICATE) {
      if (activePresentation != null) {
        dismissPresentationWindow()
        _state.update {
          it.copy(
            isCastViewActive = true,
            statusNote = "${target.name} • Duplicate Mode (mirroring full screen)",
          )
        }
      }
      return
    }
    if (activePresentation == null || modeChanged) {
      syncPresentationForDestination(target, mode, snapshot)
    } else {
      activePresentation?.updateContent(snapshot, mode)
    }
  }

  private fun syncPresentationForDestination(
    target: ConnectedExternalDisplay,
    mode: ExternalDisplayMode,
    snapshot: ExternalDisplayFrameSnapshot,
  ) {
    if (mode == ExternalDisplayMode.DUPLICATE) {
      // Mode 3 (Duplicate): Dismiss secondary clean-page overlay so Android mirrors the complete device screen & toolbars
      dismissPresentationWindow()
      _state.update {
        it.copy(
          activeDisplayId = target.displayId,
          isCastViewActive = true,
          statusNote = "${target.name} • Duplicate Mode (mirroring entire screen with toolbars)",
        )
      }
      return
    }

    val rawDisplay = displayManager.getDisplay(target.displayId)
    if (rawDisplay == null || !rawDisplay.isValid) {
      dismissPresentationWindow()
      return
    }

    val existing = activePresentation
    if (existing != null && existing.display.displayId == target.displayId && existing.isShowing) {
      existing.updateContent(snapshot, mode)
      _state.update {
        it.copy(
          activeDisplayId = target.displayId,
          isCastViewActive = true,
          statusNote = "${target.name} • ${mode.displayName} Mode (${target.widthPx}×${target.heightPx})",
        )
      }
      return
    }

    dismissPresentationWindow()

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
    _state.update {
      it.copy(
        activeDisplayId = target.displayId,
        isCastViewActive = true,
        statusNote = if (created != null) {
          "${target.name} • ${mode.displayName} Mode (${target.widthPx}×${target.heightPx})"
        } else {
          "${target.name} connected (using system screen mirroring)"
        },
      )
    }
  }

  private fun dismissPresentationWindow() {
    val existing = activePresentation
    activePresentation = null
    runCatching { existing?.dismiss() }
  }

  fun release() {
    dismissPresentationWindow()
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
