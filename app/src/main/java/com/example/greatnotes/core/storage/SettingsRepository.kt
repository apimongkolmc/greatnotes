package com.example.greatnotes.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.greatnotes.core.handwriting.LaserPointerMode
import com.example.greatnotes.core.handwriting.SharedCustomColorPaletteEngine
import com.example.greatnotes.core.handwriting.ToolColorPresets
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.PageNavigationDirection
import com.example.greatnotes.core.model.PageOrientation
import com.example.greatnotes.core.model.PalmRejectionSensitivity
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.model.PrivacyScreenBackgroundPreset
import com.example.greatnotes.core.model.SortOption
import com.example.greatnotes.core.model.ToolbarDockPosition
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.GreatnotesPaperColors
import com.example.ui.theme.MaterialDesignStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.greatnotesDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "greatnotes_settings",
)

data class GreatnotesSettings(
  val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  val materialDesignStyle: MaterialDesignStyle = MaterialDesignStyle.MATERIAL_3_EXPRESSIVE,
  val dynamicColorEnabled: Boolean = false,
  val isGridView: Boolean = true,
  val sortOption: SortOption = SortOption.LAST_MODIFIED,
  val stylusOnlyDrawing: Boolean = false,
  val palmRejection: PalmRejectionSensitivity = PalmRejectionSensitivity.STANDARD,
  val strokeSmoothing: Float = 0.35f,
  val defaultPenWidthPt: Float = 2.6f,
  val scribbleToEraseEnabled: Boolean = true,
  val circleToSelectEnabled: Boolean = true,
  val holdToShapeEnabled: Boolean = true,
  val shapeRecognitionHoldMs: Long = 500L,
  val straightLineHighlighter: Boolean = false,
  val defaultPaperTemplateId: String = PaperTemplateType.RULED.id,
  val defaultPaperColorArgb: Long = GreatnotesPaperColors.WARM_IVORY,
  val defaultPageSize: PaperSize = PaperSize.A4,
  val defaultOrientation: PageOrientation = PageOrientation.PORTRAIT,
  val autoSaveEnabled: Boolean = true,
  val toolbarDockPosition: ToolbarDockPosition = ToolbarDockPosition.TOP,
  val toolbarCollapsed: Boolean = false,
  val pageNavigationDirection: PageNavigationDirection = PageNavigationDirection.HORIZONTAL,
  val laserFadeDurationMs: Long = 1200L,
  val laserColorArgb: Long = 0xFFEF4444L,
  val writableLaserColorArgb: Long = 0xFFEF4444L,
  val laserPointerMode: LaserPointerMode = LaserPointerMode.POINTER,
  val sharedCustomColors: List<Long> = emptyList(),
  val penColorArgb: Long = ToolColorPresets.penColors[0],
  val pencilColorArgb: Long = 0xFF3A4150L,
  val highlighterColorArgb: Long = ToolColorPresets.highlighterColors[0],
  val shapeColorArgb: Long = ToolColorPresets.penColors[1],
  val tapeColorArgb: Long = ToolColorPresets.tapeColors[0],
  val externalDisplayMode: ExternalDisplayMode = ExternalDisplayMode.DEFAULT,
  val castViewLockScreenEnabled: Boolean = false,
  val horizontalCastingEnabled: Boolean = false,
  val castPrivacyModeEnabled: Boolean = false,
  val castPrivacyBackgroundPreset: PrivacyScreenBackgroundPreset = PrivacyScreenBackgroundPreset.BLACK,
  val castShowWritingTools: Boolean = true,
) {
  /** Active laser color based on whether Classic Pointer or Writable Laser mode is selected. */
  val activeLaserColorArgb: Long
    get() = when (laserPointerMode) {
      LaserPointerMode.POINTER -> laserColorArgb
      LaserPointerMode.WRITABLE -> writableLaserColorArgb
    }
}

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

  constructor(context: Context) : this(context.applicationContext.greatnotesDataStore)

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val MATERIAL_DESIGN_STYLE = stringPreferencesKey("material_design_style")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val IS_GRID_VIEW = booleanPreferencesKey("is_grid_view")
    val SORT_OPTION = stringPreferencesKey("sort_option")
    val STYLUS_ONLY = booleanPreferencesKey("stylus_only_drawing")
    val PALM_REJECTION = stringPreferencesKey("palm_rejection")
    val STROKE_SMOOTHING = floatPreferencesKey("stroke_smoothing")
    val DEFAULT_PEN_WIDTH = floatPreferencesKey("default_pen_width")
    val SCRIBBLE_TO_ERASE = booleanPreferencesKey("scribble_to_erase")
    val CIRCLE_TO_SELECT = booleanPreferencesKey("circle_to_select")
    val HOLD_TO_SHAPE = booleanPreferencesKey("hold_to_shape")
    val SHAPE_RECOGNITION_HOLD_MS = longPreferencesKey("shape_recognition_hold_ms")
    val STRAIGHT_LINE_HIGHLIGHTER = booleanPreferencesKey("straight_line_highlighter")
    val DEFAULT_TEMPLATE = stringPreferencesKey("default_template_id")
    val DEFAULT_PAPER_COLOR = longPreferencesKey("default_paper_color")
    val DEFAULT_PAGE_SIZE = stringPreferencesKey("default_page_size")
    val DEFAULT_ORIENTATION = stringPreferencesKey("default_orientation")
    val AUTO_SAVE = booleanPreferencesKey("auto_save_enabled")
    val TOOLBAR_DOCK_POSITION = stringPreferencesKey("toolbar_dock_position")
    val TOOLBAR_COLLAPSED = booleanPreferencesKey("toolbar_collapsed")
    val PAGE_NAVIGATION_DIRECTION = stringPreferencesKey("page_navigation_direction")
    val LASER_FADE_DURATION_MS = longPreferencesKey("laser_fade_duration_ms")
    val LASER_COLOR_ARGB = longPreferencesKey("laser_color_argb")
    val WRITABLE_LASER_COLOR_ARGB = longPreferencesKey("writable_laser_color_argb")
    val LASER_POINTER_MODE = stringPreferencesKey("laser_pointer_mode")
    val SHARED_CUSTOM_COLORS = stringPreferencesKey("shared_custom_tool_colors")
    val PEN_COLOR_ARGB = longPreferencesKey("pen_color_argb")
    val PENCIL_COLOR_ARGB = longPreferencesKey("pencil_color_argb")
    val HIGHLIGHTER_COLOR_ARGB = longPreferencesKey("highlighter_color_argb")
    val SHAPE_COLOR_ARGB = longPreferencesKey("shape_color_argb")
    val TAPE_COLOR_ARGB = longPreferencesKey("tape_color_argb")
    val EXTERNAL_DISPLAY_MODE = stringPreferencesKey("external_display_mode")
    val CAST_VIEW_LOCK_SCREEN = booleanPreferencesKey("cast_view_lock_screen_enabled")
    val HORIZONTAL_CASTING = booleanPreferencesKey("horizontal_casting_enabled")
    val CAST_PRIVACY_MODE = booleanPreferencesKey("cast_privacy_mode_enabled")
    val CAST_PRIVACY_BACKGROUND_PRESET = stringPreferencesKey("cast_privacy_background_preset")
    val CAST_SHOW_WRITING_TOOLS = booleanPreferencesKey("cast_show_writing_tools")
  }

  val settings: Flow<GreatnotesSettings> = dataStore.data.map { prefs ->
    GreatnotesSettings(
      themeMode = prefs[Keys.THEME_MODE]?.let {
        runCatching { AppThemeMode.valueOf(it) }.getOrNull()
      } ?: AppThemeMode.SYSTEM,
      materialDesignStyle = prefs[Keys.MATERIAL_DESIGN_STYLE]?.let {
        runCatching { MaterialDesignStyle.valueOf(it) }.getOrNull()
      } ?: MaterialDesignStyle.MATERIAL_3_EXPRESSIVE,
      dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR] ?: false,
      isGridView = prefs[Keys.IS_GRID_VIEW] ?: true,
      sortOption = prefs[Keys.SORT_OPTION]?.let {
        runCatching { SortOption.valueOf(it) }.getOrNull()
      } ?: SortOption.LAST_MODIFIED,
      stylusOnlyDrawing = prefs[Keys.STYLUS_ONLY] ?: false,
      palmRejection = prefs[Keys.PALM_REJECTION]?.let {
        runCatching { PalmRejectionSensitivity.valueOf(it) }.getOrNull()
      } ?: PalmRejectionSensitivity.STANDARD,
      strokeSmoothing = prefs[Keys.STROKE_SMOOTHING] ?: 0.35f,
      defaultPenWidthPt = prefs[Keys.DEFAULT_PEN_WIDTH] ?: 2.6f,
      scribbleToEraseEnabled = prefs[Keys.SCRIBBLE_TO_ERASE] ?: true,
      circleToSelectEnabled = prefs[Keys.CIRCLE_TO_SELECT] ?: true,
      holdToShapeEnabled = prefs[Keys.HOLD_TO_SHAPE] ?: true,
      shapeRecognitionHoldMs = (prefs[Keys.SHAPE_RECOGNITION_HOLD_MS] ?: 500L).coerceIn(300L, 1000L),
      straightLineHighlighter = prefs[Keys.STRAIGHT_LINE_HIGHLIGHTER] ?: false,
      defaultPaperTemplateId = prefs[Keys.DEFAULT_TEMPLATE] ?: PaperTemplateType.RULED.id,
      defaultPaperColorArgb = prefs[Keys.DEFAULT_PAPER_COLOR] ?: GreatnotesPaperColors.WARM_IVORY,
      defaultPageSize = prefs[Keys.DEFAULT_PAGE_SIZE]?.let {
        runCatching { PaperSize.valueOf(it) }.getOrNull()
      } ?: PaperSize.A4,
      defaultOrientation = prefs[Keys.DEFAULT_ORIENTATION]?.let {
        runCatching { PageOrientation.valueOf(it) }.getOrNull()
      } ?: PageOrientation.PORTRAIT,
      autoSaveEnabled = prefs[Keys.AUTO_SAVE] ?: true,
      toolbarDockPosition = ToolbarDockPosition.fromStoredName(prefs[Keys.TOOLBAR_DOCK_POSITION]),
      toolbarCollapsed = prefs[Keys.TOOLBAR_COLLAPSED] ?: false,
      pageNavigationDirection = prefs[Keys.PAGE_NAVIGATION_DIRECTION]?.let {
        runCatching { PageNavigationDirection.valueOf(it) }.getOrNull()
      } ?: PageNavigationDirection.HORIZONTAL,
      laserFadeDurationMs = (prefs[Keys.LASER_FADE_DURATION_MS] ?: 1200L).coerceIn(400L, 3500L),
      laserColorArgb = prefs[Keys.LASER_COLOR_ARGB] ?: 0xFFEF4444L,
      writableLaserColorArgb = prefs[Keys.WRITABLE_LASER_COLOR_ARGB]
        ?: (prefs[Keys.LASER_COLOR_ARGB] ?: 0xFFEF4444L),
      laserPointerMode = LaserPointerMode.fromStoredName(prefs[Keys.LASER_POINTER_MODE]),
      sharedCustomColors = SharedCustomColorPaletteEngine.deserializeColors(prefs[Keys.SHARED_CUSTOM_COLORS]),
      penColorArgb = prefs[Keys.PEN_COLOR_ARGB] ?: ToolColorPresets.penColors[0],
      pencilColorArgb = prefs[Keys.PENCIL_COLOR_ARGB] ?: 0xFF3A4150L,
      highlighterColorArgb = prefs[Keys.HIGHLIGHTER_COLOR_ARGB] ?: ToolColorPresets.highlighterColors[0],
      shapeColorArgb = prefs[Keys.SHAPE_COLOR_ARGB] ?: ToolColorPresets.penColors[1],
      tapeColorArgb = prefs[Keys.TAPE_COLOR_ARGB] ?: ToolColorPresets.tapeColors[0],
      externalDisplayMode = ExternalDisplayMode.fromStoredName(prefs[Keys.EXTERNAL_DISPLAY_MODE]),
      castViewLockScreenEnabled = prefs[Keys.CAST_VIEW_LOCK_SCREEN] ?: false,
      horizontalCastingEnabled = prefs[Keys.HORIZONTAL_CASTING] ?: false,
      castPrivacyModeEnabled = prefs[Keys.CAST_PRIVACY_MODE] ?: false,
      castPrivacyBackgroundPreset = PrivacyScreenBackgroundPreset.fromStoredName(
        prefs[Keys.CAST_PRIVACY_BACKGROUND_PRESET],
      ),
      castShowWritingTools = prefs[Keys.CAST_SHOW_WRITING_TOOLS] ?: true,
    )
  }

  suspend fun setThemeMode(mode: AppThemeMode) {
    dataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setMaterialDesignStyle(style: MaterialDesignStyle) {
    dataStore.edit { it[Keys.MATERIAL_DESIGN_STYLE] = style.name }
  }

  suspend fun setDynamicColor(enabled: Boolean) {
    dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
  }

  suspend fun setGridView(isGrid: Boolean) {
    dataStore.edit { it[Keys.IS_GRID_VIEW] = isGrid }
  }

  suspend fun setSortOption(option: SortOption) {
    dataStore.edit { it[Keys.SORT_OPTION] = option.name }
  }

  suspend fun setStylusOnlyDrawing(enabled: Boolean) {
    dataStore.edit { it[Keys.STYLUS_ONLY] = enabled }
  }

  suspend fun setPalmRejection(sensitivity: PalmRejectionSensitivity) {
    dataStore.edit { it[Keys.PALM_REJECTION] = sensitivity.name }
  }

  suspend fun setStrokeSmoothing(value: Float) {
    dataStore.edit { it[Keys.STROKE_SMOOTHING] = value.coerceIn(0f, 1f) }
  }

  suspend fun setScribbleToErase(enabled: Boolean) {
    dataStore.edit { it[Keys.SCRIBBLE_TO_ERASE] = enabled }
  }

  suspend fun setCircleToSelect(enabled: Boolean) {
    dataStore.edit { it[Keys.CIRCLE_TO_SELECT] = enabled }
  }

  suspend fun setHoldToShape(enabled: Boolean) {
    dataStore.edit { it[Keys.HOLD_TO_SHAPE] = enabled }
  }

  suspend fun setShapeRecognitionHoldMs(holdMs: Long) {
    dataStore.edit { it[Keys.SHAPE_RECOGNITION_HOLD_MS] = holdMs.coerceIn(300L, 1000L) }
  }

  suspend fun setStraightLineHighlighter(enabled: Boolean) {
    dataStore.edit { it[Keys.STRAIGHT_LINE_HIGHLIGHTER] = enabled }
  }

  suspend fun setDefaultPaperTemplate(templateId: String) {
    dataStore.edit { it[Keys.DEFAULT_TEMPLATE] = templateId }
  }

  suspend fun setDefaultPaperColor(colorArgb: Long) {
    dataStore.edit { it[Keys.DEFAULT_PAPER_COLOR] = colorArgb }
  }

  suspend fun setDefaultPageSize(size: PaperSize) {
    dataStore.edit { it[Keys.DEFAULT_PAGE_SIZE] = size.name }
  }

  suspend fun setDefaultOrientation(orientation: PageOrientation) {
    dataStore.edit { it[Keys.DEFAULT_ORIENTATION] = orientation.name }
  }

  suspend fun setToolbarDockPosition(position: ToolbarDockPosition) {
    dataStore.edit { it[Keys.TOOLBAR_DOCK_POSITION] = position.name }
  }

  suspend fun setToolbarCollapsed(collapsed: Boolean) {
    dataStore.edit { it[Keys.TOOLBAR_COLLAPSED] = collapsed }
  }

  suspend fun setPageNavigationDirection(direction: PageNavigationDirection) {
    dataStore.edit { it[Keys.PAGE_NAVIGATION_DIRECTION] = direction.name }
  }

  suspend fun setLaserFadeDurationMs(durationMs: Long) {
    dataStore.edit { it[Keys.LASER_FADE_DURATION_MS] = durationMs.coerceIn(400L, 3500L) }
  }

  suspend fun setLaserColorArgb(colorArgb: Long) {
    dataStore.edit { it[Keys.LASER_COLOR_ARGB] = SharedCustomColorPaletteEngine.normalizeOpaqueColor(colorArgb) }
  }

  suspend fun setWritableLaserColorArgb(colorArgb: Long) {
    dataStore.edit { it[Keys.WRITABLE_LASER_COLOR_ARGB] = SharedCustomColorPaletteEngine.normalizeOpaqueColor(colorArgb) }
  }

  suspend fun setLaserPointerMode(mode: LaserPointerMode) {
    dataStore.edit { it[Keys.LASER_POINTER_MODE] = mode.name }
  }

  suspend fun addSharedCustomColor(colorArgb: Long) {
    dataStore.edit { prefs ->
      val current = SharedCustomColorPaletteEngine.deserializeColors(prefs[Keys.SHARED_CUSTOM_COLORS])
      val updated = SharedCustomColorPaletteEngine.addCustomColor(current, colorArgb)
      prefs[Keys.SHARED_CUSTOM_COLORS] = SharedCustomColorPaletteEngine.serializeColors(updated)
    }
  }

  suspend fun removeSharedCustomColor(colorArgb: Long) {
    dataStore.edit { prefs ->
      val current = SharedCustomColorPaletteEngine.deserializeColors(prefs[Keys.SHARED_CUSTOM_COLORS])
      val updated = SharedCustomColorPaletteEngine.removeCustomColor(current, colorArgb)
      prefs[Keys.SHARED_CUSTOM_COLORS] = SharedCustomColorPaletteEngine.serializeColors(updated)
    }
  }

  suspend fun setPenColorArgb(colorArgb: Long) {
    dataStore.edit { it[Keys.PEN_COLOR_ARGB] = SharedCustomColorPaletteEngine.normalizeOpaqueColor(colorArgb) }
  }

  suspend fun setPencilColorArgb(colorArgb: Long) {
    dataStore.edit { it[Keys.PENCIL_COLOR_ARGB] = SharedCustomColorPaletteEngine.normalizeOpaqueColor(colorArgb) }
  }

  suspend fun setHighlighterColorArgb(colorArgb: Long) {
    dataStore.edit { it[Keys.HIGHLIGHTER_COLOR_ARGB] = SharedCustomColorPaletteEngine.normalizeOpaqueColor(colorArgb) }
  }

  suspend fun setShapeColorArgb(colorArgb: Long) {
    dataStore.edit { it[Keys.SHAPE_COLOR_ARGB] = SharedCustomColorPaletteEngine.normalizeOpaqueColor(colorArgb) }
  }

  suspend fun setTapeColorArgb(colorArgb: Long) {
    dataStore.edit { it[Keys.TAPE_COLOR_ARGB] = SharedCustomColorPaletteEngine.normalizeOpaqueColor(colorArgb) }
  }

  suspend fun setExternalDisplayMode(mode: ExternalDisplayMode) {
    dataStore.edit { it[Keys.EXTERNAL_DISPLAY_MODE] = mode.name }
  }

  suspend fun setCastViewLockScreenEnabled(enabled: Boolean) {
    dataStore.edit { it[Keys.CAST_VIEW_LOCK_SCREEN] = enabled }
  }

  suspend fun setHorizontalCastingEnabled(enabled: Boolean) {
    dataStore.edit { it[Keys.HORIZONTAL_CASTING] = enabled }
  }

  suspend fun setCastPrivacyModeEnabled(enabled: Boolean) {
    dataStore.edit { it[Keys.CAST_PRIVACY_MODE] = enabled }
  }

  suspend fun setCastPrivacyBackgroundPreset(preset: PrivacyScreenBackgroundPreset) {
    dataStore.edit { it[Keys.CAST_PRIVACY_BACKGROUND_PRESET] = preset.name }
  }

  suspend fun setCastShowWritingTools(show: Boolean) {
    dataStore.edit { it[Keys.CAST_SHOW_WRITING_TOOLS] = show }
  }
}
