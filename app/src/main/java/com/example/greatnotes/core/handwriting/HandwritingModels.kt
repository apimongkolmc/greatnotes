package com.example.greatnotes.core.handwriting

import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.HyperlinkObject
import com.example.greatnotes.core.model.ImageObject
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.TextBoxObject

enum class EditorTool(val label: String) {
  PEN("Pen"),
  PENCIL("Pencil"),
  HIGHLIGHTER("Highlighter"),
  ERASER("Eraser"),
  SHAPE("Shapes"),
  TEXT("Text"),
  TAPE("Tape"),
  LASSO("Lasso"),
  LASER("Laser Pointer"),
}

/**
 * Laser Pointer interaction mode:
 * - [POINTER]: Classic PowerPoint-style glowing laser dot following real-time movement.
 * - [WRITABLE]: Freehand temporary glowing laser strokes sharing one 5-second auto-clear timer.
 */
enum class LaserPointerMode(val label: String, val shortDescription: String) {
  POINTER(
    label = "Pointer",
    shortDescription = "Classic real-time glowing laser dot",
  ),
  WRITABLE(
    label = "Writable",
    shortDescription = "Temporary laser writing (shared 5s timer)",
  );

  companion object {
    fun fromStoredName(raw: String?): LaserPointerMode = when (raw) {
      "WRITABLE" -> WRITABLE
      else -> POINTER
    }
  }
}

/**
 * Live PowerPoint-style laser dot position in page coordinates.
 * Ephemeral — never saved to permanent notebook content or exports.
 */
data class LaserDotState(
  val pageX: Float,
  val pageY: Float,
  val colorArgb: Long,
)

/**
 * Ephemeral page-space point emitted by the inline Laser Pointer tool.
 * Never persisted into [com.example.greatnotes.core.model.PageContentPayload] or exports.
 */
data class LaserTrailPoint(
  val pageX: Float,
  val pageY: Float,
  val timestampMs: Long,
  val colorArgb: Long,
  val isStrokeBreak: Boolean = false,
)

/**
 * Complete ephemeral Laser Pointer overlay state shared between the editor canvas and Cast View.
 * Strictly isolated from [com.example.greatnotes.core.model.PageContentPayload] and exports.
 */
data class LaserOverlaySnapshot(
  val mode: LaserPointerMode = LaserPointerMode.POINTER,
  val pointerDot: LaserDotState? = null,
  val writablePoints: List<LaserTrailPoint> = emptyList(),
  val sharedTimerResetAtMs: Long = 0L,
  val isActivelyWriting: Boolean = false,
) {
  val isEmpty: Boolean
    get() = pointerDot == null && writablePoints.isEmpty()
}

/**
 * Pure-Kotlin state engine enforcing the Greatnotes 2.0 Laser Pointer rules:
 * - Supports classic PowerPoint-style real-time dot in [LaserPointerMode.POINTER].
 * - Supports temporary freehand laser writing in [LaserPointerMode.WRITABLE].
 * - Enforces ONE shared 5-second timer ([SHARED_TIMER_MS]) across ALL visible writable marks:
 *   1. First stroke starts the 5-second timer.
 *   2. Every new stroke (and active writing) resets the timer to 5 seconds.
 *   3. All previous strokes remain visible when the timer resets.
 *   4. After 5 seconds with no new writing, ALL visible marks disappear together.
 */
object SharedLaserTimerEngine {
  const val SHARED_TIMER_MS: Long = 5_000L
  const val SIMULTANEOUS_FADE_OUT_MS: Long = 260L
  const val MAX_WRITABLE_POINTS: Int = 2_400

  fun isWritableMarksExpired(
    snapshot: LaserOverlaySnapshot,
    nowMs: Long,
  ): Boolean {
    if (snapshot.writablePoints.isEmpty()) return false
    if (snapshot.isActivelyWriting) return false
    return (nowMs - snapshot.sharedTimerResetAtMs) >= SHARED_TIMER_MS
  }

  fun remainingTimerMs(
    snapshot: LaserOverlaySnapshot,
    nowMs: Long,
  ): Long {
    if (snapshot.writablePoints.isEmpty()) return 0L
    if (snapshot.isActivelyWriting) return SHARED_TIMER_MS
    val elapsed = (nowMs - snapshot.sharedTimerResetAtMs).coerceAtLeast(0L)
    return (SHARED_TIMER_MS - elapsed).coerceIn(0L, SHARED_TIMER_MS)
  }

  /**
   * Computes one shared alpha for ALL visible writable laser marks simultaneously.
   * Individual strokes never fade out separately — all marks stay crisp across the 5-second
   * window and clear together when the shared timer expires.
   */
  fun sharedMarksAlpha(
    snapshot: LaserOverlaySnapshot,
    nowMs: Long,
  ): Float {
    if (snapshot.writablePoints.isEmpty()) return 0f
    if (snapshot.isActivelyWriting) return 1f
    val remaining = remainingTimerMs(snapshot, nowMs)
    if (remaining <= 0L) return 0f
    if (remaining >= SIMULTANEOUS_FADE_OUT_MS) return 1f
    return (remaining.toFloat() / SIMULTANEOUS_FADE_OUT_MS.toFloat()).coerceIn(0f, 1f)
  }

  fun updatePointerDot(
    current: LaserOverlaySnapshot,
    pageX: Float,
    pageY: Float,
    colorArgb: Long,
    nowMs: Long,
  ): LaserOverlaySnapshot {
    val pruned = pruneIfExpired(current, nowMs)
    return pruned.copy(
      mode = LaserPointerMode.POINTER,
      pointerDot = LaserDotState(pageX = pageX, pageY = pageY, colorArgb = colorArgb),
      isActivelyWriting = false,
    )
  }

  fun clearPointerDot(
    current: LaserOverlaySnapshot,
    nowMs: Long,
  ): LaserOverlaySnapshot {
    val pruned = pruneIfExpired(current, nowMs)
    return pruned.copy(pointerDot = null)
  }

  fun startWritableStroke(
    current: LaserOverlaySnapshot,
    pageX: Float,
    pageY: Float,
    colorArgb: Long,
    nowMs: Long,
  ): LaserOverlaySnapshot {
    val base = pruneIfExpired(current, nowMs)
    val nextPoints = appendBounded(
      existing = base.writablePoints,
      point = LaserTrailPoint(
        pageX = pageX,
        pageY = pageY,
        timestampMs = nowMs,
        colorArgb = colorArgb,
        isStrokeBreak = true,
      ),
    )
    return base.copy(
      mode = LaserPointerMode.WRITABLE,
      pointerDot = LaserDotState(pageX = pageX, pageY = pageY, colorArgb = colorArgb),
      writablePoints = nextPoints,
      sharedTimerResetAtMs = nowMs,
      isActivelyWriting = true,
    )
  }

  fun continueWritableStroke(
    current: LaserOverlaySnapshot,
    pageX: Float,
    pageY: Float,
    colorArgb: Long,
    nowMs: Long,
  ): LaserOverlaySnapshot {
    val nextPoints = appendBounded(
      existing = current.writablePoints,
      point = LaserTrailPoint(
        pageX = pageX,
        pageY = pageY,
        timestampMs = nowMs,
        colorArgb = colorArgb,
        isStrokeBreak = current.writablePoints.isEmpty(),
      ),
    )
    return current.copy(
      mode = LaserPointerMode.WRITABLE,
      pointerDot = LaserDotState(pageX = pageX, pageY = pageY, colorArgb = colorArgb),
      writablePoints = nextPoints,
      sharedTimerResetAtMs = nowMs,
      isActivelyWriting = true,
    )
  }

  fun finishWritableStroke(
    current: LaserOverlaySnapshot,
    nowMs: Long,
  ): LaserOverlaySnapshot {
    val hasMarks = current.writablePoints.isNotEmpty()
    return current.copy(
      mode = LaserPointerMode.WRITABLE,
      pointerDot = null,
      sharedTimerResetAtMs = if (hasMarks) nowMs else 0L,
      isActivelyWriting = false,
    )
  }

  fun pruneIfExpired(
    current: LaserOverlaySnapshot,
    nowMs: Long,
  ): LaserOverlaySnapshot {
    if (!isWritableMarksExpired(current, nowMs)) return current
    return current.copy(
      writablePoints = emptyList(),
      sharedTimerResetAtMs = 0L,
      isActivelyWriting = false,
    )
  }

  private fun appendBounded(
    existing: List<LaserTrailPoint>,
    point: LaserTrailPoint,
  ): List<LaserTrailPoint> {
    if (existing.size < MAX_WRITABLE_POINTS) {
      return existing + point
    }
    val dropCount = existing.size - MAX_WRITABLE_POINTS + 1
    return existing.drop(dropCount) + point
  }
}

/**
 * Pure-Kotlin helper preserved for backward compatibility with legacy laser trail callers.
 */
object LaserTrailPruner {
  const val MIN_FADE_MS = 500L
  const val MAX_FADE_MS = 3000L

  fun pruneExpired(
    points: List<LaserTrailPoint>,
    nowMs: Long,
    fadeDurationMs: Long,
  ): List<LaserTrailPoint> {
    val safeFade = fadeDurationMs.coerceIn(MIN_FADE_MS, MAX_FADE_MS)
    return points.filter { nowMs - it.timestampMs <= safeFade }
  }

  fun alphaForPoint(point: LaserTrailPoint, nowMs: Long, fadeDurationMs: Long): Float {
    val safeFade = fadeDurationMs.coerceIn(MIN_FADE_MS, MAX_FADE_MS)
    val age = (nowMs - point.timestampMs).coerceAtLeast(0L)
    return (1f - age.toFloat() / safeFade.toFloat()).coerceIn(0f, 1f)
  }
}

enum class EraserMode(val label: String) {
  STROKE("Stroke"),
  PARTIAL("Partial"),
  OBJECT("Object"),
}

enum class LassoMode(val label: String) {
  FREEFORM("Freeform"),
  RECTANGLE("Rectangle"),
}

enum class ShapeCreationMode(val label: String) {
  AUTO_RECOGNIZE("Auto"),
  LINE("Line"),
  ARROW("Arrow"),
  RECTANGLE("Rect"),
  ROUNDED_RECT("Rounded"),
  CIRCLE("Circle"),
  ELLIPSE("Ellipse"),
  TRIANGLE("Triangle"),
}

enum class LayerAction {
  BRING_FORWARD,
  SEND_BACKWARD,
  BRING_TO_FRONT,
  SEND_TO_BACK,
}

data class SelectionFilter(
  val includeHandwriting: Boolean = true,
  val includeShapes: Boolean = true,
  val includeText: Boolean = true,
  val includeImages: Boolean = true,
  val includeLinks: Boolean = true,
)

data class SelectionState(
  val strokeIds: Set<String> = emptySet(),
  val shapeIds: Set<String> = emptySet(),
  val textBoxIds: Set<String> = emptySet(),
  val imageIds: Set<String> = emptySet(),
  val hyperlinkIds: Set<String> = emptySet(),
  val bounds: CanvasRect? = null,
) {
  val isEmpty: Boolean
    get() = strokeIds.isEmpty() &&
      shapeIds.isEmpty() &&
      textBoxIds.isEmpty() &&
      imageIds.isEmpty() &&
      hyperlinkIds.isEmpty()

  val count: Int
    get() = strokeIds.size + shapeIds.size + textBoxIds.size + imageIds.size + hyperlinkIds.size
}

data class ClipboardPayload(
  val strokes: List<InkStroke> = emptyList(),
  val shapes: List<ShapeObject> = emptyList(),
  val textBoxes: List<TextBoxObject> = emptyList(),
  val images: List<ImageObject> = emptyList(),
  val hyperlinks: List<HyperlinkObject> = emptyList(),
) {
  val isEmpty: Boolean
    get() = strokes.isEmpty() &&
      shapes.isEmpty() &&
      textBoxes.isEmpty() &&
      images.isEmpty() &&
      hyperlinks.isEmpty()
}

object ToolColorPresets {
  val penColors: List<Long> = listOf(
    0xFF171A21L, // Ink Black
    0xFF1F4DD8L, // Studio Cobalt
    0xFFC62828L, // Crimson
    0xFF1B7A4BL, // Forest
    0xFF6D28D9L, // Royal Violet
    0xFF9E5A14L, // Warm Ochre
    0xFF0E7490L, // Deep Teal
    0xFFFFFFFFL, // Chalk White (for dark paper)
  )

  val highlighterColors: List<Long> = listOf(
    0xFFFFEB3BL, // Sun Yellow
    0xFF76FF03L, // Lime Mint
    0xFF40C4FFL, // Sky Cyan
    0xFFFF80ABL, // Soft Rose
    0xFFFFAB40L, // Warm Apricot
    0xFFCE93D8L, // Soft Lavender
  )

  val tapeColors: List<Long> = listOf(
    0xFF6D28D9L, // Violet Tape
    0xFF1F4DD8L, // Cobalt Tape
    0xFF0E7490L, // Teal Tape
    0xFFD97706L, // Amber Tape
    0xFFBE123CL, // Berry Tape
    0xFF15803DL, // Sage Tape
  )

  val laserColors: List<Long> = listOf(
    0xFFEF4444L, // Classic Crimson Laser
    0xFFF97316L, // Solar Orange
    0xFFEAB308L, // Sunburst Gold
    0xFF22C55EL, // Emerald Laser
    0xFF06B6D4L, // Cyan Beam
    0xFF3B82F6L, // Cobalt Beam
    0xFFA855F7L, // Ultraviolet Beam
    0xFFEC4899L, // Magenta Beam
  )

  val penThicknessPresets: List<Float> = listOf(1.6f, 2.8f, 5.2f)
  val pencilThicknessPresets: List<Float> = listOf(1.4f, 2.4f, 4.2f)
  val highlighterThicknessPresets: List<Float> = listOf(10f, 16f, 24f)
  val eraserSizePresets: List<Float> = listOf(10f, 20f, 36f)
}

fun ShapeCreationMode.toExplicitShapeType(): ShapeType? = when (this) {
  ShapeCreationMode.AUTO_RECOGNIZE -> null
  ShapeCreationMode.LINE -> ShapeType.LINE
  ShapeCreationMode.ARROW -> ShapeType.ARROW
  ShapeCreationMode.RECTANGLE -> ShapeType.RECTANGLE
  ShapeCreationMode.ROUNDED_RECT -> ShapeType.ROUNDED_RECTANGLE
  ShapeCreationMode.CIRCLE -> ShapeType.CIRCLE
  ShapeCreationMode.ELLIPSE -> ShapeType.ELLIPSE
  ShapeCreationMode.TRIANGLE -> ShapeType.TRIANGLE
}
