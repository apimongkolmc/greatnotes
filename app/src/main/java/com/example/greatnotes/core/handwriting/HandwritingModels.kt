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
 * Pure-Kotlin helper that prunes expired laser trail samples and computes normalized fade alpha.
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
    0xFFEF4444L, // Crimson Laser
    0xFFF97316L, // Solar Amber
    0xFF22C55EL, // Emerald Beam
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
