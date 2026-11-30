package com.example.greatnotes.core.model

/**
 * Preferred floating dock placement for the Tools Toolbar, persisted in DataStore.
 */
enum class ToolbarDockPosition(val displayName: String) {
  TOP("Top"),
  BOTTOM("Bottom"),
  LEFT_CORNER("Left Corner"),
  RIGHT_CORNER("Right Corner"),
}

/**
 * User-configurable page navigation axis (Horizontal Left/Right vs Vertical Top/Bottom).
 */
enum class PageNavigationDirection(val displayName: String) {
  HORIZONTAL("Horizontal (Left / Right)"),
  VERTICAL("Vertical (Top / Bottom)"),
}

/**
 * Center section selector inside the Section Bar:
 * [Lasso] [Pen & Tools] [Utilities] [Record]
 */
enum class ToolbarSection(val displayName: String) {
  PEN_AND_TOOLS("Pen & Tools"),
  UTILITIES("Utilities"),
}

/**
 * Contextual Bottom Bar visibility & mode state.
 * Hidden by default; reveals PAGE_NAVIGATION on page navigation or ZOOM on zooming.
 */
enum class ContextualBottomBarMode {
  HIDDEN,
  PAGE_NAVIGATION,
  ZOOM,
}

/**
 * Supported Cast View output modes for external displays and screen sharing to another app.
 *
 * - Mode 1: [DEFAULT] — Hide Greatnotes toolbars, support synchronized zooming & canvas position
 *   with the host device, and render live in-progress editing actions.
 * - Mode 2: [LOCKED] — Lock shared-screen zoom to 100%, hide Greatnotes toolbars, keep the
 *   Android device as the control device, and continue displaying live editing actions.
 * - Mode 3: [DUPLICATE] — Mirror the entire device screen including Greatnotes toolbars and UI.
 */
enum class ExternalDisplayMode(val displayName: String, val subtitle: String) {
  DEFAULT(
    displayName = "Default",
    subtitle = "Hide toolbars, synchronize zoom & canvas position with this device, and show live editing actions.",
  ),
  LOCKED(
    displayName = "Locked",
    subtitle = "Lock shared-screen zoom to 100%, hide toolbars, and continue displaying live editing actions.",
  ),
  DUPLICATE(
    displayName = "Duplicate",
    subtitle = "Mirror the entire device screen including Greatnotes toolbars and interface.",
  );

  companion object {
    fun fromStoredName(raw: String?): ExternalDisplayMode = when (raw) {
      "DEFAULT", "PRESENTATION" -> DEFAULT
      "LOCKED", "HIDE_TOOLBARS" -> LOCKED
      "DUPLICATE", "ENTIRE_SCREEN" -> DUPLICATE
      else -> DEFAULT
    }
  }
}

/**
 * Active edge-drag gesture direction for creating new pages via drag right / drag down.
 */
enum class EdgeDragDirection {
  NONE,
  RIGHT,
  DOWN,
}

/**
 * Pure-Kotlin state machine governing Contextual Bottom Bar transitions and auto-hide deadlines.
 * Guarantees strict isolation: zooming never activates PAGE_NAVIGATION mode, and every interaction
 * extends the auto-hide deadline.
 */
class ContextualBottomBarStateMachine(
  val autoHideDelayMs: Long = DEFAULT_AUTO_HIDE_MS,
) {
  var mode: ContextualBottomBarMode = ContextualBottomBarMode.HIDDEN
    private set

  var lastInteractionAtMs: Long = 0L
    private set

  fun onPageNavigationInteraction(nowMs: Long): ContextualBottomBarMode {
    mode = ContextualBottomBarMode.PAGE_NAVIGATION
    lastInteractionAtMs = nowMs
    return mode
  }

  fun onZoomInteraction(nowMs: Long): ContextualBottomBarMode {
    mode = ContextualBottomBarMode.ZOOM
    lastInteractionAtMs = nowMs
    return mode
  }

  fun onUndoRedoInteraction(nowMs: Long): ContextualBottomBarMode {
    if (mode != ContextualBottomBarMode.HIDDEN) {
      lastInteractionAtMs = nowMs
    }
    return mode
  }

  fun shouldAutoHide(nowMs: Long): Boolean =
    mode != ContextualBottomBarMode.HIDDEN && (nowMs - lastInteractionAtMs) >= autoHideDelayMs

  fun evaluateTimeout(nowMs: Long): ContextualBottomBarMode {
    if (shouldAutoHide(nowMs)) {
      mode = ContextualBottomBarMode.HIDDEN
    }
    return mode
  }

  fun hide(): ContextualBottomBarMode {
    mode = ContextualBottomBarMode.HIDDEN
    return mode
  }

  companion object {
    const val DEFAULT_AUTO_HIDE_MS = 3200L
  }
}
