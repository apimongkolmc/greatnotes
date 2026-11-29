package com.example.greatnotes.core.model

enum class DocumentType(val displayName: String) {
  NOTEBOOK("Notebook"),
  PDF("PDF Document"),
  TEXT_DOC("Text Document"),
  WHITEBOARD("Whiteboard"),
}

enum class PageOrientation(val displayName: String) {
  PORTRAIT("Portrait"),
  LANDSCAPE("Landscape"),
}

/**
 * Standard print/digital paper dimensions expressed in PDF points (1 pt = 1/72 inch).
 */
enum class PaperSize(
  val displayName: String,
  val portraitWidthPt: Float,
  val portraitHeightPt: Float,
) {
  A3("A3", 841.89f, 1190.55f),
  A4("A4", 595.28f, 841.89f),
  A5("A5", 419.53f, 595.28f),
  LETTER("US Letter", 612f, 792f),
  LEGAL("US Legal", 612f, 1008f),
  CUSTOM("Custom", 640f, 880f);

  fun dimensions(
    orientation: PageOrientation,
    customWidthPt: Float? = null,
    customHeightPt: Float? = null,
  ): Pair<Float, Float> {
    val w = if (this == CUSTOM && customWidthPt != null) customWidthPt else portraitWidthPt
    val h = if (this == CUSTOM && customHeightPt != null) customHeightPt else portraitHeightPt
    return when (orientation) {
      PageOrientation.PORTRAIT -> w to h
      PageOrientation.LANDSCAPE -> h to w
    }
  }
}

enum class PaperTemplateType(
  val id: String,
  val displayName: String,
  val category: String,
) {
  BLANK("blank", "Blank", "Basic"),
  RULED("ruled", "Ruled", "Writing"),
  WIDE_RULED("wide_ruled", "Wide Ruled", "Writing"),
  COLLEGE_RULED("college_ruled", "College Ruled", "Writing"),
  NARROW_RULED("narrow_ruled", "Narrow Ruled", "Writing"),
  GRID("grid", "Grid (5mm)", "Grid"),
  SMALL_GRID("small_grid", "Small Grid", "Grid"),
  DOT_GRID("dot_grid", "Dot Grid", "Grid"),
  CORNELL("cornell", "Cornell Notes", "Study"),
  MUSIC("music", "Music Staff", "Creative"),
  PLANNER_WEEKLY("planner_weekly", "Weekly Planner", "Planner"),
  CALENDAR_MONTHLY("calendar_monthly", "Monthly Calendar", "Planner"),
  GRAPH_ENGINEERING("graph_engineering", "Graph Paper", "Technical");

  companion object {
    fun fromId(id: String): PaperTemplateType =
      entries.firstOrNull { it.id == id } ?: RULED
  }
}

enum class SortOption(val displayName: String) {
  LAST_MODIFIED("Last Modified"),
  NAME("Name"),
  DATE_CREATED("Date Created"),
  DOCUMENT_TYPE("Type"),
  CUSTOM("Custom Order"),
}

enum class SyncState {
  LOCAL_ONLY,
  SYNCED,
  PENDING_UPLOAD,
  CONFLICT,
}

sealed interface SaveStatus {
  data object Idle : SaveStatus
  data object Saving : SaveStatus
  data class Saved(val timestampMs: Long) : SaveStatus
  data class Error(val message: String) : SaveStatus
}

data class ViewportState(
  val scale: Float = 1f,
  val offsetX: Float = 0f,
  val offsetY: Float = 0f,
)

data class OpenTabSession(
  val documentId: String,
  val title: String,
  val documentType: DocumentType,
  val coverId: String,
  val activePageIndex: Int = 0,
  val viewport: ViewportState = ViewportState(),
  val isReadOnly: Boolean = false,
)

enum class PalmRejectionSensitivity(val displayName: String) {
  OFF("Off (All Touch Draws)"),
  STANDARD("Standard (Stylus Priority)"),
  HIGH("Strict (Stylus Only)"),
}
