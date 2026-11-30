package com.example.greatnotes.core.display

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import com.example.greatnotes.core.model.ExternalDisplayMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Live observable state of external displays and active presentation output.
 */
data class ExternalDisplayManagerState(
  val connectedDisplays: List<ConnectedExternalDisplay> = emptyList(),
  val activeDisplayId: Int? = null,
  val isPresenting: Boolean = false,
  val externalZoomScale: Float = 1.0f,
  val statusNote: String? = null,
) {
  val activeDisplay: ConnectedExternalDisplay?
    get() = connectedDisplays.firstOrNull { it.displayId == activeDisplayId }
}

/**
 * Monitors Android external presentation displays via [DisplayManager] (Miracast wireless displays,
 * wired USB-C HDMI/DisplayPort displays when hardware supports DP Alt Mode, and Android virtual
 * presentation displays) and drives [GreatnotesPresentationDialog].
 */
class ExternalDisplayManager(
  private val context: Context,
) {
  private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
  private val mainHandler = Handler(Looper.getMainLooper())

  private val _state = MutableStateFlow(ExternalDisplayManagerState())
  val state: StateFlow<ExternalDisplayManagerState> = _state.asStateFlow()

  private var activePresentation: GreatnotesPresentationDialog? = null
  private var activeMode: ExternalDisplayMode = ExternalDisplayMode.PRESENTATION
  private var latestSnapshot: ExternalDisplayFrameSnapshot = ExternalDisplayFrameSnapshot()
  private var isRegistered: Boolean = false

  private val displayListener = object : DisplayManager.DisplayListener {
    override fun onDisplayAdded(displayId: Int) {
      refreshDisplays()
    }

    override fun onDisplayRemoved(displayId: Int) {
      if (_state.value.activeDisplayId == displayId) {
        stopPresenting(reason = "External display disconnected")
      }
      refreshDisplays()
    }

    override fun onDisplayChanged(displayId: Int) {
      refreshDisplays()
    }
  }

  fun startMonitoring() {
    if (!isRegistered) {
      displayManager.registerDisplayListener(displayListener, mainHandler)
      isRegistered = true
    }
    refreshDisplays()
  }

  fun refreshDisplays() {
    val presentationDisplays = runCatching {
      displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
    }.getOrDefault(emptyArray())

    val mapped = presentationDisplays.map { display ->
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
      val isVirtualOrWifi = (display.flags and Display.FLAG_PRESENTATION) != 0 &&
        (display.name.contains("wifi", ignoreCase = true) ||
          display.name.contains("cast", ignoreCase = true) ||
          display.name.contains("virtual", ignoreCase = true))

      ConnectedExternalDisplay(
        displayId = display.displayId,
        name = display.name.ifBlank { "External Display #${display.displayId}" },
        widthPx = widthPx,
        heightPx = heightPx,
        refreshRateHz = refreshHz,
        isPreferredFullHd = ExternalDisplayEngine.isPreferredFullHd(widthPx, heightPx),
        preferredModeId = preferred?.modeId,
        aspectRatio = if (heightPx > 0) widthPx.toFloat() / heightPx.toFloat() else ExternalDisplayEngine.DEFAULT_ASPECT_RATIO,
        connectionTypeLabel = ExternalDisplayEngine.classifyConnectionType(display.name, isVirtualOrWifi),
      )
    }

    _state.update { current ->
      val stillConnected = current.activeDisplayId?.let { id -> mapped.any { it.displayId == id } } ?: false
      current.copy(
        connectedDisplays = mapped,
        activeDisplayId = if (stillConnected) current.activeDisplayId else null,
        isPresenting = if (stillConnected) current.isPresenting else false,
      )
    }
  }

  fun startPresenting(
    displayId: Int,
    mode: ExternalDisplayMode,
    snapshot: ExternalDisplayFrameSnapshot = latestSnapshot,
  ): Boolean {
    activeMode = mode
    latestSnapshot = snapshot

    if (mode == ExternalDisplayMode.ENTIRE_SCREEN) {
      // Entire Screen mode relies on Android's native full-screen mirroring without a clean overlay
      stopPresenting(reason = "Entire Screen mode uses Android system mirroring")
      return false
    }

    val rawDisplay = displayManager.getDisplay(displayId)
    if (rawDisplay == null || !rawDisplay.isValid) {
      refreshDisplays()
      _state.update { it.copy(statusNote = "Selected external display is no longer available") }
      return false
    }

    val displayMeta = _state.value.connectedDisplays.firstOrNull { it.displayId == displayId }
    stopPresenting(reason = null)

    val presentation = runCatching {
      GreatnotesPresentationDialog(
        outerContext = context,
        display = rawDisplay,
        preferredDisplayModeId = displayMeta?.preferredModeId,
      ).also { dialog ->
        dialog.setOnDismissListener {
          if (activePresentation === dialog) {
            activePresentation = null
            _state.update { it.copy(isPresenting = false, activeDisplayId = null) }
          }
        }
        dialog.show()
        dialog.updateContent(snapshot, mode, _state.value.externalZoomScale)
      }
    }.getOrElse { err ->
      _state.update {
        it.copy(
          isPresenting = false,
          activeDisplayId = null,
          statusNote = "Could not open presentation on display: ${err.localizedMessage ?: "Unsupported display"}",
        )
      }
      return false
    }

    activePresentation = presentation
    val resLabel = displayMeta?.let { "${it.widthPx}×${it.heightPx}" } ?: "external display"
    _state.update {
      it.copy(
        activeDisplayId = displayId,
        isPresenting = true,
        statusNote = "Presenting (${mode.displayName}) at $resLabel",
      )
    }
    return true
  }

  fun updateMode(mode: ExternalDisplayMode) {
    activeMode = mode
    val currentDisplayId = _state.value.activeDisplayId
    if (mode == ExternalDisplayMode.ENTIRE_SCREEN) {
      if (_state.value.isPresenting) {
        stopPresenting(reason = "Switched to Entire Screen mirroring")
      }
      return
    }
    if (currentDisplayId != null && activePresentation != null) {
      activePresentation?.updateContent(latestSnapshot, mode, _state.value.externalZoomScale)
      _state.update { it.copy(statusNote = "Switched external output to ${mode.displayName} mode") }
    }
  }

  fun updateFrame(snapshot: ExternalDisplayFrameSnapshot, mode: ExternalDisplayMode) {
    latestSnapshot = snapshot
    activeMode = mode
    if (mode == ExternalDisplayMode.ENTIRE_SCREEN) {
      if (activePresentation != null) {
        stopPresenting(reason = null)
      }
      return
    }
    activePresentation?.updateContent(snapshot, mode, _state.value.externalZoomScale)
  }

  fun setExternalZoomScale(scale: Float) {
    val clamped = scale.coerceIn(
      ExternalDisplayEngine.MIN_EXTERNAL_ZOOM,
      ExternalDisplayEngine.MAX_EXTERNAL_ZOOM,
    )
    _state.update { it.copy(externalZoomScale = clamped) }
    activePresentation?.updateContent(latestSnapshot, activeMode, clamped)
  }

  fun zoomExternalBy(factor: Float) {
    setExternalZoomScale(_state.value.externalZoomScale * factor)
  }

  fun resetExternalZoom() {
    setExternalZoomScale(1.0f)
  }

  fun stopPresenting(reason: String? = "Stopped external display presentation") {
    val existing = activePresentation
    activePresentation = null
    runCatching { existing?.dismiss() }
    _state.update {
      it.copy(
        isPresenting = false,
        activeDisplayId = null,
        statusNote = reason,
      )
    }
  }

  fun release() {
    stopPresenting(reason = null)
    if (isRegistered) {
      runCatching { displayManager.unregisterDisplayListener(displayListener) }
      isRegistered = false
    }
  }

  companion object {
    /**
     * Opens Android's native Cast / Wireless Display settings screen (with safe fallback to Display
     * Settings) so users can connect Miracast, Google Cast screen sharing, or external monitors.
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
