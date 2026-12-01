package com.example.greatnotes.core.model

import kotlin.math.hypot

/**
 * Preferred floating dock placement for the Tools Toolbar, persisted in DataStore.
 * Greatnotes 2.0 Hold & Drop supports 8 predefined snap positions:
 * - [TOP], [BOTTOM], [TOP_LEFT], [TOP_RIGHT], [CENTER_LEFT], [CENTER_RIGHT],
 *   [BOTTOM_LEFT], [BOTTOM_RIGHT]
 */
enum class ToolbarDockPosition(val displayName: String) {
  TOP("Top"),
  BOTTOM("Bottom"),
  TOP_LEFT("Top Left"),
  TOP_RIGHT("Top Right"),
  CENTER_LEFT("Center Left"),
  CENTER_RIGHT("Center Right"),
  BOTTOM_LEFT("Bottom Left"),
  BOTTOM_RIGHT("Bottom Right");

  val isCorner: Boolean
    get() = this == TOP_LEFT || this == TOP_RIGHT || this == BOTTOM_LEFT || this == BOTTOM_RIGHT

  val isCenterEdge: Boolean
    get() = this == CENTER_LEFT || this == CENTER_RIGHT

  val isTopRow: Boolean
    get() = this == TOP || this == TOP_LEFT || this == TOP_RIGHT

  val isBottomRow: Boolean
    get() = this == BOTTOM || this == BOTTOM_LEFT || this == BOTTOM_RIGHT

  val isLeftColumn: Boolean
    get() = this == TOP_LEFT || this == CENTER_LEFT || this == BOTTOM_LEFT

  val isRightColumn: Boolean
    get() = this == TOP_RIGHT || this == CENTER_RIGHT || this == BOTTOM_RIGHT

  companion object {
    /**
     * Parses persisted preference values including safe migration from pre-2.0 corner names.
     */
    fun fromStoredName(raw: String?): ToolbarDockPosition = when (raw) {
      "TOP" -> TOP
      "BOTTOM" -> BOTTOM
      "TOP_LEFT", "LEFT_CORNER" -> TOP_LEFT
      "TOP_RIGHT", "RIGHT_CORNER" -> TOP_RIGHT
      "CENTER_LEFT" -> CENTER_LEFT
      "CENTER_RIGHT" -> CENTER_RIGHT
      "BOTTOM_LEFT" -> BOTTOM_LEFT
      "BOTTOM_RIGHT" -> BOTTOM_RIGHT
      else -> TOP
    }
  }
}

/**
 * Tracks auto-collapse during Hold & Drop repositioning so the toolbar automatically collapses
 * when dragging starts and restores the exact prior expanded/collapsed state once dragging ends.
 */
data class FloatingToolbarRepositionSession(
  val isDragging: Boolean = false,
  val collapsedBeforeDrag: Boolean = false,
) {
  fun effectiveCollapsed(persistedCollapsed: Boolean): Boolean =
    if (isDragging) true else persistedCollapsed

  fun beginDrag(currentPersistedCollapsed: Boolean): FloatingToolbarRepositionSession =
    FloatingToolbarRepositionSession(
      isDragging = true,
      collapsedBeforeDrag = currentPersistedCollapsed,
    )

  fun finishDrag(): Pair<FloatingToolbarRepositionSession, Boolean> =
    FloatingToolbarRepositionSession(
      isDragging = false,
      collapsedBeforeDrag = collapsedBeforeDrag,
    ) to collapsedBeforeDrag
}

/**
 * Safe container bounds (in pixels) used by [FloatingToolbarSnapEngine] to place and snap
 * the floating toolbar cleanly across portrait, landscape, multi-window, and different DPIs.
 */
data class FloatingToolbarSnapBounds(
  val containerWidthPx: Float,
  val containerHeightPx: Float,
  val insetLeftPx: Float = 0f,
  val insetTopPx: Float = 0f,
  val insetRightPx: Float = 0f,
  val insetBottomPx: Float = 0f,
) {
  val safeLeftPx: Float
    get() = insetLeftPx.coerceIn(0f, containerWidthPx * 0.4f)

  val safeRightPx: Float
    get() = (containerWidthPx - insetRightPx).coerceIn(safeLeftPx + 1f, containerWidthPx.coerceAtLeast(1f))

  val safeTopPx: Float
    get() = insetTopPx.coerceIn(0f, containerHeightPx * 0.4f)

  val safeBottomPx: Float
    get() = (containerHeightPx - insetBottomPx).coerceIn(safeTopPx + 1f, containerHeightPx.coerceAtLeast(1f))

  val safeWidthPx: Float
    get() = (safeRightPx - safeLeftPx).coerceAtLeast(1f)

  val safeHeightPx: Float
    get() = (safeBottomPx - safeTopPx).coerceAtLeast(1f)
}

/**
 * Resolved anchor center for one of the 8 predefined floating toolbar snap positions.
 */
data class FloatingToolbarSnapPoint(
  val position: ToolbarDockPosition,
  val anchorXPx: Float,
  val anchorYPx: Float,
)

/**
 * Pure-Kotlin Hold & Drop snap resolver for the floating toolbar.
 * Guarantees deterministic nearest-position snapping across all 8 valid positions and
 * adapts automatically to screen size, orientation, multi-window bounds, and safe insets.
 */
object FloatingToolbarSnapEngine {
  /**
   * Computes target anchor centers for all 8 valid snap positions inside [bounds].
   */
  fun computeSnapPoints(bounds: FloatingToolbarSnapBounds): List<FloatingToolbarSnapPoint> {
    val leftX = bounds.safeLeftPx + bounds.safeWidthPx * 0.14f
    val centerX = bounds.safeLeftPx + bounds.safeWidthPx * 0.50f
    val rightX = bounds.safeLeftPx + bounds.safeWidthPx * 0.86f
    val topY = bounds.safeTopPx + bounds.safeHeightPx * 0.14f
    val centerY = bounds.safeTopPx + bounds.safeHeightPx * 0.50f
    val bottomY = bounds.safeTopPx + bounds.safeHeightPx * 0.86f

    return listOf(
      FloatingToolbarSnapPoint(ToolbarDockPosition.TOP, centerX, topY),
      FloatingToolbarSnapPoint(ToolbarDockPosition.BOTTOM, centerX, bottomY),
      FloatingToolbarSnapPoint(ToolbarDockPosition.TOP_LEFT, leftX, topY),
      FloatingToolbarSnapPoint(ToolbarDockPosition.TOP_RIGHT, rightX, topY),
      FloatingToolbarSnapPoint(ToolbarDockPosition.CENTER_LEFT, leftX, centerY),
      FloatingToolbarSnapPoint(ToolbarDockPosition.CENTER_RIGHT, rightX, centerY),
      FloatingToolbarSnapPoint(ToolbarDockPosition.BOTTOM_LEFT, leftX, bottomY),
      FloatingToolbarSnapPoint(ToolbarDockPosition.BOTTOM_RIGHT, rightX, bottomY),
    )
  }

  /**
   * Resolves the single nearest valid [ToolbarDockPosition] to the dragged toolbar center
   * ([dragCenterXPx], [dragCenterYPx]).
   */
  fun resolveNearestSnapPosition(
    dragCenterXPx: Float,
    dragCenterYPx: Float,
    bounds: FloatingToolbarSnapBounds,
  ): ToolbarDockPosition {
    val points = computeSnapPoints(bounds)
    val clampedX = dragCenterXPx.coerceIn(bounds.safeLeftPx, bounds.safeRightPx)
    val clampedY = dragCenterYPx.coerceIn(bounds.safeTopPx, bounds.safeBottomPx)
    return points.minBy { snap ->
      hypot(clampedX - snap.anchorXPx, clampedY - snap.anchorYPx)
    }.position
  }

  /**
   * Determines whether the toolbar should lay out vertically:
   * - Center-left and Center-right edges ALWAYS lay out vertically to hug the screen edge without
   *   obstructing the center of the notebook canvas.
   * - Corner positions lay out vertically on narrow screens (phones/split-screen) and horizontally
   *   on wide tablets/desktops.
   */
  fun shouldUseVerticalLayout(
    position: ToolbarDockPosition,
    availableWidthDp: Float,
  ): Boolean = position.isCenterEdge || (position.isCorner && availableWidthDp < 640f)

  /**
   * Clamps a live drag translation offset so the toolbar remains visible within safe container bounds.
   */
  fun clampDragOffset(
    baseLeftPx: Float,
    baseTopPx: Float,
    toolbarWidthPx: Float,
    toolbarHeightPx: Float,
    rawDeltaXPx: Float,
    rawDeltaYPx: Float,
    bounds: FloatingToolbarSnapBounds,
  ): Pair<Float, Float> {
    val minLeft = bounds.safeLeftPx
    val maxLeft = (bounds.safeRightPx - toolbarWidthPx).coerceAtLeast(minLeft)
    val minTop = bounds.safeTopPx
    val maxTop = (bounds.safeBottomPx - toolbarHeightPx).coerceAtLeast(minTop)

    val clampedLeft = (baseLeftPx + rawDeltaXPx).coerceIn(minLeft, maxLeft)
    val clampedTop = (baseTopPx + rawDeltaYPx).coerceIn(minTop, maxTop)
    return (clampedLeft - baseLeftPx) to (clampedTop - baseTopPx)
  }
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
 * Predefined background color presets for the Cast View Privacy Screen.
 * Strictly limited to curated high-contrast presets (no custom HEX/RGB color picker).
 */
enum class PrivacyScreenBackgroundPreset(
  val displayName: String,
  val backgroundColorArgb: Long,
  val isLightBackground: Boolean,
) {
  WHITE("White", 0xFFFFFFFFL, isLightBackground = true),
  BLACK("Black", 0xFF0E1117L, isLightBackground = false),
  BLUE("Blue", 0xFF1D4ED8L, isLightBackground = false),
  LIGHT_BLUE("Light Blue", 0xFFBAE6FDL, isLightBackground = true),
  GRAY("Gray", 0xFF4B5563L, isLightBackground = false),
  PURPLE("Purple", 0xFF6D28D9L, isLightBackground = false);

  /** High-contrast primary foreground color for Privacy Screen title & shield icon. */
  val foregroundColorArgb: Long
    get() = if (isLightBackground) 0xFF0F172AL else 0xFFF8FAFCL

  /** High-contrast secondary foreground color for Privacy Screen subtitle & status caption. */
  val secondaryForegroundColorArgb: Long
    get() = if (isLightBackground) 0xFF334155L else 0xFFE2E8F0L

  /** Subtle translucent emblem container fill adapted for light vs dark background. */
  val badgeSurfaceColorArgb: Long
    get() = if (isLightBackground) 0x140F172AL else 0x24FFFFFFL

  /** Crisp emblem container stroke adapted for light vs dark background. */
  val badgeBorderColorArgb: Long
    get() = if (isLightBackground) 0x330F172AL else 0x45FFFFFFL

  companion object {
    fun fromStoredName(raw: String?): PrivacyScreenBackgroundPreset =
      entries.firstOrNull { it.name == raw } ?: BLACK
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
