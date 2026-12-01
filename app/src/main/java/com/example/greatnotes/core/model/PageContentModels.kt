package com.example.greatnotes.core.model

import com.squareup.moshi.JsonClass

enum class StrokeToolType {
  PEN,
  PENCIL,
  HIGHLIGHTER,
}

enum class ShapeType(val displayName: String) {
  LINE("Line"),
  ARROW("Arrow"),
  RECTANGLE("Rectangle"),
  ROUNDED_RECTANGLE("Rounded Rect"),
  SQUARE("Square"),
  CIRCLE("Circle"),
  ELLIPSE("Ellipse"),
  TRIANGLE("Triangle"),
  POLYGON("Polygon"),
  CURVE("Curve"),
}

enum class TextAlignMode(val label: String) {
  LEFT("Left"),
  CENTER("Center"),
  RIGHT("Right"),
}

@JsonClass(generateAdapter = true)
data class Point2D(
  val x: Float,
  val y: Float,
)

@JsonClass(generateAdapter = true)
data class StrokePoint(
  val x: Float,
  val y: Float,
  val pressure: Float = 0.5f,
  val tilt: Float = 0f,
  val dtMs: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class CanvasRect(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
) {
  val width: Float get() = (right - left).coerceAtLeast(0f)
  val height: Float get() = (bottom - top).coerceAtLeast(0f)
  val centerX: Float get() = (left + right) * 0.5f
  val centerY: Float get() = (top + bottom) * 0.5f
}

@JsonClass(generateAdapter = true)
data class InkStroke(
  val id: String,
  val tool: StrokeToolType = StrokeToolType.PEN,
  val colorArgb: Long = 0xFF171A21L,
  val baseWidthPt: Float = 2.6f,
  val alpha: Float = 1f,
  val zIndex: Int = 0,
  val isLocked: Boolean = false,
  val points: List<StrokePoint> = emptyList(),
  val recognizedText: String? = null,
  val isShapeSegment: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class ShapeObject(
  val id: String,
  val type: ShapeType = ShapeType.RECTANGLE,
  val startX: Float = 0f,
  val startY: Float = 0f,
  val endX: Float = 100f,
  val endY: Float = 100f,
  val vertices: List<Point2D> = emptyList(),
  val strokeColorArgb: Long = 0xFF1F4DD8L,
  val fillColorArgb: Long? = null,
  val strokeWidthPt: Float = 2.6f,
  val alpha: Float = 1f,
  val rotationDeg: Float = 0f,
  val zIndex: Int = 0,
  val isLocked: Boolean = false,
  val tool: StrokeToolType = StrokeToolType.PEN,
)

@JsonClass(generateAdapter = true)
data class TextBoxObject(
  val id: String,
  val x: Float = 60f,
  val y: Float = 80f,
  val width: Float = 240f,
  val height: Float = 72f,
  val text: String = "",
  val fontFamily: String = "sans",
  val fontSizePt: Float = 16f,
  val isBold: Boolean = false,
  val isItalic: Boolean = false,
  val isUnderline: Boolean = false,
  val textAlign: TextAlignMode = TextAlignMode.LEFT,
  val textColorArgb: Long = 0xFF171A21L,
  val backgroundColorArgb: Long? = null,
  val borderColorArgb: Long? = null,
  val rotationDeg: Float = 0f,
  val zIndex: Int = 0,
  val isLocked: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class ImageObject(
  val id: String,
  val relativePath: String,
  val x: Float = 80f,
  val y: Float = 100f,
  val width: Float = 220f,
  val height: Float = 165f,
  val cropLeft: Float = 0f,
  val cropTop: Float = 0f,
  val cropRight: Float = 1f,
  val cropBottom: Float = 1f,
  val opacity: Float = 1f,
  val rotationDeg: Float = 0f,
  val zIndex: Int = 0,
  val isLocked: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class HyperlinkObject(
  val id: String,
  val x: Float = 60f,
  val y: Float = 80f,
  val width: Float = 170f,
  val height: Float = 34f,
  val label: String = "Link",
  val targetPageId: String? = null,
  val targetUrl: String? = null,
  val accentColorArgb: Long = 0xFF1F4DD8L,
  val zIndex: Int = 0,
  val isLocked: Boolean = false,
)

/**
 * Interactive Study Tape strip placed over notes to hide/reveal answers during active recall.
 */
@JsonClass(generateAdapter = true)
data class TapeStripObject(
  val id: String,
  val x: Float,
  val y: Float,
  val width: Float = 140f,
  val height: Float = 26f,
  val colorArgb: Long = 0xFF7C3AEDL,
  val isRevealed: Boolean = false,
  val zIndex: Int = 0,
  val isLocked: Boolean = false,
)

enum class TypedBlockType(val label: String) {
  HEADING_1("H1"),
  HEADING_2("H2"),
  PARAGRAPH("Body"),
  BULLET("Bullet"),
  NUMBERED("Numbered"),
  CHECKLIST("Checklist"),
  QUOTE("Callout"),
  CODE("Code"),
  DIVIDER("Divider"),
}

/**
 * Structured rich-text block for Typed Documents ([DocumentType.TEXT_DOC]).
 */
@JsonClass(generateAdapter = true)
data class TypedBlock(
  val id: String,
  val type: TypedBlockType = TypedBlockType.PARAGRAPH,
  val text: String = "",
  val isChecked: Boolean = false,
  val isBold: Boolean = false,
  val isItalic: Boolean = false,
  val highlightColorArgb: Long? = null,
)

/**
 * Reusable Elements / Stickers snapshot payload normalized around (0, 0).
 */
@JsonClass(generateAdapter = true)
data class ElementSnapshot(
  val strokes: List<InkStroke> = emptyList(),
  val shapes: List<ShapeObject> = emptyList(),
  val textBoxes: List<TextBoxObject> = emptyList(),
  val images: List<ImageObject> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class PageContentPayload(
  val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
  val pageId: String,
  val documentId: String,
  val strokes: List<InkStroke> = emptyList(),
  val shapes: List<ShapeObject> = emptyList(),
  val textBoxes: List<TextBoxObject> = emptyList(),
  val images: List<ImageObject> = emptyList(),
  val hyperlinks: List<HyperlinkObject> = emptyList(),
  val tapes: List<TapeStripObject> = emptyList(),
  val typedBlocks: List<TypedBlock> = emptyList(),
  val plainTextBody: String = "",
  val updatedAtMs: Long = System.currentTimeMillis(),
) {
  companion object {
    const val CURRENT_SCHEMA_VERSION = 3
  }
}
