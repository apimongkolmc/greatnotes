package com.example.greatnotes.core.handwriting

/**
 * Pure-Kotlin manager for Greatnotes 2.0's Shared Custom Tool Color Palette.
 *
 * - Provides ONE shared custom-color collection accessible across all applicable tools
 *   (Pen, Pencil, Highlighter, Shapes, Study Tape, Classic Laser Pointer, Writable Laser Pointer).
 * - Stores normalized opaque RGB (`0xFFRRGGBB`) swatches so each tool applies its own independent
 *   rendering opacity (e.g., Pen solid 1.0f, Pencil textured graphite, Highlighter translucent 0.34f,
 *   Laser glowing halo + core).
 * - Guarantees independent per-tool selected colors — adding or selecting a color for one tool
 *   never mutates another tool's active color.
 */
object SharedCustomColorPaletteEngine {

  const val MAX_CUSTOM_COLORS: Int = 24

  /**
   * Normalizes any ARGB color to opaque `0xFFRRGGBB` for consistent palette storage and matching.
   */
  fun normalizeOpaqueColor(colorArgb: Long): Long =
    (colorArgb and 0x00FFFFFFL) or 0xFF000000L

  /**
   * Adds [colorArgb] to the shared custom palette (deduplicated, newest first, bounded to [MAX_CUSTOM_COLORS]).
   */
  fun addCustomColor(
    existing: List<Long>,
    colorArgb: Long,
  ): List<Long> {
    val normalized = normalizeOpaqueColor(colorArgb)
    val deduplicated = existing
      .map { normalizeOpaqueColor(it) }
      .filterNot { it == normalized }
    return (listOf(normalized) + deduplicated).take(MAX_CUSTOM_COLORS)
  }

  /**
   * Removes [colorArgb] from the shared custom palette without disturbing any tool's active color.
   */
  fun removeCustomColor(
    existing: List<Long>,
    colorArgb: Long,
  ): List<Long> {
    val normalized = normalizeOpaqueColor(colorArgb)
    return existing
      .map { normalizeOpaqueColor(it) }
      .filterNot { it == normalized }
  }

  /**
   * Serializes the shared custom palette into a compact comma-separated hex string for DataStore persistence.
   */
  fun serializeColors(colors: List<Long>): String =
    colors
      .map { normalizeOpaqueColor(it) }
      .distinct()
      .take(MAX_CUSTOM_COLORS)
      .joinToString(",") { argb ->
        String.format("%08X", argb and 0xFFFFFFFFL)
      }

  /**
   * Deserializes a persisted palette string safely, ignoring malformed tokens.
   */
  fun deserializeColors(raw: String?): List<Long> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.split(',')
      .mapNotNull { token ->
        val cleaned = token.trim().removePrefix("#")
        if (cleaned.length == 6 || cleaned.length == 8) {
          cleaned.toLongOrNull(16)?.let { normalizeOpaqueColor(it) }
        } else {
          null
        }
      }
      .distinct()
      .take(MAX_CUSTOM_COLORS)
  }

  /**
   * Formats an ARGB color as a user-readable `#RRGGBB` string.
   */
  fun formatHexRgb(colorArgb: Long): String =
    String.format("#%06X", colorArgb and 0x00FFFFFFL)

  /**
   * Parses a user-entered `#RRGGBB` or `RRGGBB` string into an opaque `0xFFRRGGBB` Long,
   * or returns `null` if invalid.
   */
  fun parseHexRgb(raw: String): Long? {
    val cleaned = raw.trim().removePrefix("#")
    if (cleaned.length != 6) return null
    val rgb = cleaned.toLongOrNull(16) ?: return null
    return normalizeOpaqueColor(rgb)
  }

  /**
   * Returns the independent rendering alpha for each drawing/annotation tool when using any palette color.
   */
  fun defaultOpacityForTool(tool: EditorTool): Float = when (tool) {
    EditorTool.HIGHLIGHTER -> 0.34f
    else -> 1.0f
  }
}
