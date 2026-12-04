package com.example.greatnotes.feature.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.designsystem.ExpressiveFloatingToolbar
import com.example.greatnotes.core.designsystem.ExpressiveMorphingChip
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.handwriting.EraserMode
import com.example.greatnotes.core.handwriting.LaserPointerMode
import com.example.greatnotes.core.handwriting.LassoMode
import com.example.greatnotes.core.handwriting.LayerAction
import com.example.greatnotes.core.handwriting.SelectionFilter
import com.example.greatnotes.core.handwriting.ShapeCreationMode
import com.example.greatnotes.core.handwriting.SharedCustomColorPaletteEngine
import com.example.greatnotes.core.handwriting.SharedLaserTimerEngine
import com.example.greatnotes.core.handwriting.ToolColorPresets
import com.example.greatnotes.core.storage.GreatnotesSettings

/**
 * Contextual Material 3 Expressive floating property panel for the active handwriting tool
 * (Pen, Pencil, Highlighter, Eraser, Shapes, Lasso, Tape, Laser Pointer).
 */
@Composable
fun ToolPropertiesFloatingPanel(
  uiState: WorkspaceUiState,
  settings: GreatnotesSettings,
  onSelectColor: (Long) -> Unit,
  onAddSharedCustomColor: (Long) -> Unit = {},
  onRemoveSharedCustomColor: (Long) -> Unit = {},
  onChangeStrokeWidth: (Float) -> Unit,
  onSelectEraserMode: (EraserMode) -> Unit,
  onChangeEraserRadius: (Float) -> Unit,
  onSelectShapeMode: (ShapeCreationMode) -> Unit,
  onToggleShapeFill: (Boolean) -> Unit,
  onToggleStraightLineHighlighter: (Boolean) -> Unit,
  onSelectLassoMode: (LassoMode) -> Unit,
  onChangeSelectionFilter: (SelectionFilter) -> Unit,
  onPasteClipboard: () -> Unit,
  onCreateTextBox: () -> Unit = {},
  onHideAllTape: () -> Unit = {},
  onRevealAllTape: () -> Unit = {},
  onClearAllTape: () -> Unit = {},
  onSelectLaserColor: (Long) -> Unit = {},
  onSelectWritableLaserColor: (Long) -> Unit = onSelectLaserColor,
  onSelectLaserPointerMode: (LaserPointerMode) -> Unit = {},
  onChangeLaserFadeMs: (Long) -> Unit = {},
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showCustomColorDialog by remember { mutableStateOf(false) }

  Surface(
    modifier = modifier
      .widthIn(max = 560.dp)
      .padding(horizontal = 12.dp)
      .testTag("tool_properties_panel"),
    shape = RoundedCornerShape(26.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 6.dp,
    shadowElevation = 6.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "${uiState.activeTool.label} Options",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        TextButton(onClick = onDismiss) {
          Text("Done")
        }
      }

      when (uiState.activeTool) {
        EditorTool.PEN, EditorTool.PENCIL, EditorTool.HIGHLIGHTER -> {
          val palette = if (uiState.activeTool == EditorTool.HIGHLIGHTER) {
            ToolColorPresets.highlighterColors
          } else {
            ToolColorPresets.penColors
          }
          val thicknessPresets = when (uiState.activeTool) {
            EditorTool.PENCIL -> ToolColorPresets.pencilThicknessPresets
            EditorTool.HIGHLIGHTER -> ToolColorPresets.highlighterThicknessPresets
            else -> ToolColorPresets.penThicknessPresets
          }
          val range = if (uiState.activeTool == EditorTool.HIGHLIGHTER) 6f..36f else 1f..16f

          ColorSwatchRow(
            palette = palette,
            sharedCustomColors = settings.sharedCustomColors,
            selectedArgb = uiState.activeColorArgb,
            onSelect = onSelectColor,
            onRemoveCustomColor = onRemoveSharedCustomColor,
            onOpenCustomPicker = { showCustomColorDialog = true },
          )

          ThicknessPresetRow(
            label = "Thickness",
            presets = thicknessPresets,
            currentWidth = uiState.activeStrokeWidthPt,
            range = range,
            onChange = onChangeStrokeWidth,
          )

          if (uiState.activeTool == EditorTool.HIGHLIGHTER) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Straight-Line Highlighter", style = MaterialTheme.typography.labelLarge)
              Switch(
                checked = settings.straightLineHighlighter,
                onCheckedChange = onToggleStraightLineHighlighter,
                modifier = Modifier.testTag("straight_line_highlighter_switch"),
              )
            }
          }
        }

        EditorTool.ERASER -> {
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            EraserMode.entries.forEach { mode ->
              ExpressiveMorphingChip(
                label = mode.label,
                selected = uiState.eraserMode == mode,
                onClick = { onSelectEraserMode(mode) },
                modifier = Modifier.testTag("eraser_mode_${mode.name.lowercase()}"),
              )
            }
          }
          ThicknessPresetRow(
            label = "Eraser Size",
            presets = ToolColorPresets.eraserSizePresets,
            currentWidth = uiState.eraserRadiusPt,
            range = 8f..56f,
            onChange = onChangeEraserRadius,
          )
        }

        EditorTool.SHAPE -> {
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            ShapeCreationMode.entries.forEach { mode ->
              ExpressiveMorphingChip(
                label = mode.label,
                selected = uiState.shapeMode == mode,
                onClick = { onSelectShapeMode(mode) },
                modifier = Modifier.testTag("shape_mode_${mode.name.lowercase()}"),
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Translucent Fill", style = MaterialTheme.typography.labelLarge)
            Switch(
              checked = uiState.shapeFillEnabled,
              onCheckedChange = onToggleShapeFill,
              modifier = Modifier.testTag("shape_fill_switch"),
            )
          }

          ColorSwatchRow(
            palette = ToolColorPresets.penColors,
            sharedCustomColors = settings.sharedCustomColors,
            selectedArgb = uiState.activeColorArgb,
            onSelect = onSelectColor,
            onRemoveCustomColor = onRemoveSharedCustomColor,
            onOpenCustomPicker = { showCustomColorDialog = true },
          )

          ThicknessPresetRow(
            label = "Stroke Width",
            presets = ToolColorPresets.penThicknessPresets,
            currentWidth = uiState.activeStrokeWidthPt,
            range = 1f..16f,
            onChange = onChangeStrokeWidth,
          )
        }

        EditorTool.TEXT -> {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Tap anywhere on the page to place or edit a rich text box.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            ExpressiveMorphingChip(
              label = "New Box",
              selected = true,
              icon = Icons.Rounded.TextFields,
              onClick = {
                onCreateTextBox()
                onDismiss()
              },
              modifier = Modifier.testTag("tool_panel_new_textbox_btn"),
            )
          }
        }

        EditorTool.LASSO -> {
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            LassoMode.entries.forEach { mode ->
              ExpressiveMorphingChip(
                label = mode.label,
                selected = uiState.lassoMode == mode,
                onClick = { onSelectLassoMode(mode) },
                modifier = Modifier.testTag("lasso_mode_${mode.name.lowercase()}"),
              )
            }
            if (!uiState.clipboard.isEmpty) {
              ExpressiveMorphingChip(
                label = "Paste",
                selected = false,
                onClick = onPasteClipboard,
                icon = Icons.Rounded.ContentPaste,
                modifier = Modifier.testTag("lasso_paste_chip"),
              )
            }
          }

          Text("Selection Filter", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ExpressiveMorphingChip(
              label = "Handwriting",
              selected = uiState.selectionFilter.includeHandwriting,
              onClick = {
                onChangeSelectionFilter(
                  uiState.selectionFilter.copy(includeHandwriting = !uiState.selectionFilter.includeHandwriting),
                )
              },
              modifier = Modifier.testTag("filter_handwriting_chip"),
            )
            ExpressiveMorphingChip(
              label = "Shapes",
              selected = uiState.selectionFilter.includeShapes,
              onClick = {
                onChangeSelectionFilter(
                  uiState.selectionFilter.copy(includeShapes = !uiState.selectionFilter.includeShapes),
                )
              },
              modifier = Modifier.testTag("filter_shapes_chip"),
            )
            ExpressiveMorphingChip(
              label = "Text",
              selected = uiState.selectionFilter.includeText,
              onClick = {
                onChangeSelectionFilter(
                  uiState.selectionFilter.copy(includeText = !uiState.selectionFilter.includeText),
                )
              },
              modifier = Modifier.testTag("filter_text_chip"),
            )
            ExpressiveMorphingChip(
              label = "Images",
              selected = uiState.selectionFilter.includeImages,
              onClick = {
                onChangeSelectionFilter(
                  uiState.selectionFilter.copy(includeImages = !uiState.selectionFilter.includeImages),
                )
              },
              modifier = Modifier.testTag("filter_images_chip"),
            )
            ExpressiveMorphingChip(
              label = "Links",
              selected = uiState.selectionFilter.includeLinks,
              onClick = {
                onChangeSelectionFilter(
                  uiState.selectionFilter.copy(includeLinks = !uiState.selectionFilter.includeLinks),
                )
              },
              modifier = Modifier.testTag("filter_links_chip"),
            )
          }
        }

        EditorTool.TAPE -> {
          Text(
            text = "Drag across answers to cover them. Tap any tape strip to peel/reveal or cover it again.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          ColorSwatchRow(
            palette = ToolColorPresets.tapeColors,
            sharedCustomColors = settings.sharedCustomColors,
            selectedArgb = uiState.tapeColorArgb,
            onSelect = onSelectColor,
            onRemoveCustomColor = onRemoveSharedCustomColor,
            onOpenCustomPicker = { showCustomColorDialog = true },
          )
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ExpressiveMorphingChip(
              label = "Hide All",
              selected = false,
              onClick = onHideAllTape,
              modifier = Modifier.testTag("tape_hide_all_chip"),
            )
            ExpressiveMorphingChip(
              label = "Reveal All",
              selected = false,
              onClick = onRevealAllTape,
              modifier = Modifier.testTag("tape_reveal_all_chip"),
            )
            ExpressiveMorphingChip(
              label = "Clear Page Tape",
              selected = false,
              onClick = onClearAllTape,
              modifier = Modifier.testTag("tape_clear_all_chip"),
            )
          }
        }

        EditorTool.LASER -> {
          Text("Laser Mode", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            LaserPointerMode.entries.forEach { mode ->
              ExpressiveMorphingChip(
                label = mode.label,
                selected = settings.laserPointerMode == mode,
                onClick = { onSelectLaserPointerMode(mode) },
                modifier = Modifier.testTag("laser_mode_${mode.name.lowercase()}_chip"),
              )
            }
          }
          Text(
            text = when (settings.laserPointerMode) {
              LaserPointerMode.POINTER ->
                "PowerPoint-style glowing laser dot that moves in real time without modifying notebook pages."
              LaserPointerMode.WRITABLE ->
                "Write temporary laser strokes over pages. All visible marks share one ${SharedLaserTimerEngine.SHARED_TIMER_MS / 1000L}-second timer — every new stroke resets it, and all marks disappear together after ${SharedLaserTimerEngine.SHARED_TIMER_MS / 1000L}s."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val activeLaserColor = settings.activeLaserColorArgb
          val laserLabel = if (settings.laserPointerMode == LaserPointerMode.WRITABLE) {
            "Writable Laser Colour"
          } else {
            "Laser Pointer Colour"
          }
          Text(laserLabel, style = MaterialTheme.typography.labelLarge)
          ColorSwatchRow(
            palette = ToolColorPresets.laserColors,
            sharedCustomColors = settings.sharedCustomColors,
            selectedArgb = activeLaserColor,
            onSelect = { argb ->
              if (settings.laserPointerMode == LaserPointerMode.WRITABLE) {
                onSelectWritableLaserColor(argb)
              } else {
                onSelectLaserColor(argb)
              }
            },
            onRemoveCustomColor = onRemoveSharedCustomColor,
            onOpenCustomPicker = { showCustomColorDialog = true },
          )
        }
      }
    }
  }

  if (showCustomColorDialog) {
    val initialColor = if (uiState.activeTool == EditorTool.LASER) {
      settings.activeLaserColorArgb
    } else {
      uiState.activeColorArgb
    }
    CustomColorPickerDialog(
      initialColorArgb = initialColor,
      onDismiss = { showCustomColorDialog = false },
      onConfirm = { argb ->
        val normalized = SharedCustomColorPaletteEngine.normalizeOpaqueColor(argb)
        onAddSharedCustomColor(normalized)
        if (uiState.activeTool == EditorTool.LASER) {
          if (settings.laserPointerMode == LaserPointerMode.WRITABLE) {
            onSelectWritableLaserColor(normalized)
          } else {
            onSelectLaserColor(normalized)
          }
        } else {
          onSelectColor(normalized)
        }
        showCustomColorDialog = false
      },
    )
  }
}

/**
 * Floating pill displayed whenever one or more canvas objects are selected by Lasso or Circle-to-Select.
 */
@Composable
fun SelectionActionFloatingBar(
  selectionCount: Int,
  isLocked: Boolean,
  sharedCustomColors: List<Long> = emptyList(),
  canEditText: Boolean = false,
  canEditImage: Boolean = false,
  canEditLink: Boolean = false,
  canConvertHandwriting: Boolean = false,
  onEditText: () -> Unit = {},
  onEditImage: () -> Unit = {},
  onEditLink: () -> Unit = {},
  onConvertHandwriting: () -> Unit = {},
  onSaveAsElement: () -> Unit = {},
  onCopy: () -> Unit,
  onCut: () -> Unit,
  onDuplicate: () -> Unit,
  onRecolor: (Long) -> Unit,
  onLayerAction: (LayerAction) -> Unit,
  onToggleLock: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showColorMenu by remember { mutableStateOf(false) }
  var showLayerMenu by remember { mutableStateOf(false) }

  ExpressiveFloatingToolbar(
    scrollable = true,
    modifier = modifier
      .padding(horizontal = 10.dp)
      .testTag("selection_action_bar"),
  ) {
    Text(
      text = "$selectionCount sel",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(horizontal = 8.dp),
    )

    if (canConvertHandwriting) {
      IconButton(onClick = onConvertHandwriting, modifier = Modifier.testTag("sel_convert_handwriting_btn")) {
        Icon(
          Icons.Rounded.TextFields,
          contentDescription = "Convert handwriting to text",
          tint = MaterialTheme.colorScheme.primary,
        )
      }
    }

    if (canEditText) {
      IconButton(onClick = onEditText, modifier = Modifier.testTag("sel_edit_text_btn")) {
        Icon(Icons.Rounded.Edit, contentDescription = "Edit text box", tint = MaterialTheme.colorScheme.primary)
      }
    }
    if (canEditImage) {
      IconButton(onClick = onEditImage, modifier = Modifier.testTag("sel_edit_image_btn")) {
        Icon(Icons.Rounded.Crop, contentDescription = "Crop and adjust image opacity", tint = MaterialTheme.colorScheme.primary)
      }
    }
    if (canEditLink) {
      IconButton(onClick = onEditLink, modifier = Modifier.testTag("sel_edit_link_btn")) {
        Icon(Icons.Rounded.Link, contentDescription = "Edit hyperlink", tint = MaterialTheme.colorScheme.primary)
      }
    }

    IconButton(onClick = onSaveAsElement, modifier = Modifier.testTag("sel_save_element_btn")) {
      Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save selection as reusable element")
    }

    IconButton(onClick = onCopy, modifier = Modifier.testTag("sel_copy_btn")) {
      Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy selection")
    }
    IconButton(onClick = onCut, modifier = Modifier.testTag("sel_cut_btn")) {
      Icon(Icons.Rounded.ContentCut, contentDescription = "Cut selection")
    }
    IconButton(onClick = onDuplicate, modifier = Modifier.testTag("sel_duplicate_btn")) {
      Icon(Icons.Rounded.FileCopy, contentDescription = "Duplicate selection")
    }

    Box {
      IconButton(onClick = { showColorMenu = true }, modifier = Modifier.testTag("sel_recolor_btn")) {
        Icon(Icons.Rounded.Palette, contentDescription = "Recolor selection")
      }
      DropdownMenu(expanded = showColorMenu, onDismissRequest = { showColorMenu = false }) {
        Column(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ToolColorPresets.penColors.forEach { argb ->
              Box(
                modifier = Modifier
                  .size(28.dp)
                  .clip(CircleShape)
                  .background(Color(argb))
                  .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                  .clickable {
                    onRecolor(argb)
                    showColorMenu = false
                  },
              )
            }
          }
          if (sharedCustomColors.isNotEmpty()) {
            Text(
              text = "Shared Custom Colors",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              sharedCustomColors.forEach { argb ->
                Box(
                  modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable {
                      onRecolor(argb)
                      showColorMenu = false
                    },
                )
              }
            }
          }
        }
      }
    }

    Box {
      IconButton(onClick = { showLayerMenu = true }, modifier = Modifier.testTag("sel_layer_btn")) {
        Icon(Icons.Rounded.Layers, contentDescription = "Layer ordering")
      }
      DropdownMenu(expanded = showLayerMenu, onDismissRequest = { showLayerMenu = false }) {
        DropdownMenuItem(
          text = { Text("Bring to Front") },
          onClick = {
            onLayerAction(LayerAction.BRING_TO_FRONT)
            showLayerMenu = false
          },
        )
        DropdownMenuItem(
          text = { Text("Bring Forward") },
          onClick = {
            onLayerAction(LayerAction.BRING_FORWARD)
            showLayerMenu = false
          },
        )
        DropdownMenuItem(
          text = { Text("Send Backward") },
          onClick = {
            onLayerAction(LayerAction.SEND_BACKWARD)
            showLayerMenu = false
          },
        )
        DropdownMenuItem(
          text = { Text("Send to Back") },
          onClick = {
            onLayerAction(LayerAction.SEND_TO_BACK)
            showLayerMenu = false
          },
        )
      }
    }

    IconButton(onClick = onToggleLock, modifier = Modifier.testTag("sel_lock_btn")) {
      Icon(
        imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
        contentDescription = if (isLocked) "Unlock selection" else "Lock selection",
        tint = if (isLocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    IconButton(onClick = onDelete, modifier = Modifier.testTag("sel_delete_btn")) {
      Icon(
        Icons.Rounded.Delete,
        contentDescription = "Delete selection",
        tint = MaterialTheme.colorScheme.error,
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColorSwatchRow(
  palette: List<Long>,
  sharedCustomColors: List<Long>,
  selectedArgb: Long,
  onSelect: (Long) -> Unit,
  onRemoveCustomColor: (Long) -> Unit,
  onOpenCustomPicker: () -> Unit,
) {
  var editingCustomPalette by remember { mutableStateOf(false) }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      palette.forEach { argb ->
        ColorSwatchDot(
          argb = argb,
          selected = SharedCustomColorPaletteEngine.normalizeOpaqueColor(selectedArgb) ==
            SharedCustomColorPaletteEngine.normalizeOpaqueColor(argb),
          onClick = { onSelect(argb) },
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = "Shared Custom Palette",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (sharedCustomColors.isNotEmpty()) {
        Text(
          text = if (editingCustomPalette) "Done" else "Manage",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { editingCustomPalette = !editingCustomPalette }
            .padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .testTag("shared_custom_palette_row"),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
          .size(32.dp)
          .clip(CircleShape)
          .clickable(onClick = onOpenCustomPicker)
          .testTag("custom_color_button"),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            Icons.Rounded.Add,
            contentDescription = "Add shared custom color",
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      if (sharedCustomColors.isEmpty()) {
        Text(
          text = "Tap + to add custom colors shared across all tools",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        sharedCustomColors.forEachIndexed { idx, argb ->
          Box(contentAlignment = Alignment.TopEnd) {
            Box(
              modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                  width = if (SharedCustomColorPaletteEngine.normalizeOpaqueColor(selectedArgb) == argb) 2.8.dp else 1.dp,
                  color = if (SharedCustomColorPaletteEngine.normalizeOpaqueColor(selectedArgb) == argb) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.outlineVariant
                  },
                  shape = CircleShape,
                )
                .combinedClickable(
                  onClick = {
                    if (editingCustomPalette) {
                      onRemoveCustomColor(argb)
                    } else {
                      onSelect(argb)
                    }
                  },
                  onLongClick = { editingCustomPalette = true },
                )
                .testTag("shared_custom_color_$idx"),
            )
            if (editingCustomPalette) {
              Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(14.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Remove custom color",
                    tint = MaterialTheme.colorScheme.onError,
                    modifier = Modifier.size(10.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ColorSwatchDot(
  argb: Long,
  selected: Boolean,
  onClick: () -> Unit,
  sizeDp: Int = 30,
) {
  Box(
    modifier = Modifier
      .size(sizeDp.dp)
      .clip(CircleShape)
      .background(Color(argb))
      .border(
        width = if (selected) 2.8.dp else 1.dp,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        shape = CircleShape,
      )
      .clickable(onClick = onClick),
  )
}

@Composable
private fun ThicknessPresetRow(
  label: String,
  presets: List<Float>,
  currentWidth: Float,
  range: ClosedFloatingPointRange<Float>,
  onChange: (Float) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = "$label: ${String.format("%.1f", currentWidth)} pt",
        style = MaterialTheme.typography.labelLarge,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        presets.forEachIndexed { idx, preset ->
          val presetLabel = when (idx) {
            0 -> "Fine"
            1 -> "Med"
            else -> "Bold"
          }
          ExpressiveMorphingChip(
            label = presetLabel,
            selected = kotlin.math.abs(currentWidth - preset) < 0.4f,
            onClick = { onChange(preset) },
          )
        }
      }
    }
    Slider(
      value = currentWidth.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
    )
  }
}

@Composable
fun CustomColorPickerDialog(
  initialColorArgb: Long,
  onDismiss: () -> Unit,
  onConfirm: (Long) -> Unit,
) {
  val normalizedInitial = SharedCustomColorPaletteEngine.normalizeOpaqueColor(initialColorArgb)
  val initial = Color(normalizedInitial)
  var r by remember { mutableFloatStateOf(initial.red) }
  var g by remember { mutableFloatStateOf(initial.green) }
  var b by remember { mutableFloatStateOf(initial.blue) }
  var hexText by remember { mutableStateOf(SharedCustomColorPaletteEngine.formatHexRgb(normalizedInitial)) }
  val previewColor = Color(red = r, green = g, blue = b, alpha = 1f)
  val previewArgb = SharedCustomColorPaletteEngine.normalizeOpaqueColor(previewColor.toArgb().toLong() and 0xFFFFFFFFL)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Add Shared Custom Color") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Saved to your shared custom palette for Pen, Pencil, Highlighter, Shapes, Tape, and Laser Pointer. Each tool keeps its own independent selection and opacity.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(previewColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
        )
        OutlinedTextField(
          value = hexText,
          onValueChange = { next ->
            hexText = next.uppercase().take(7)
            SharedCustomColorPaletteEngine.parseHexRgb(next)?.let { parsed ->
              val c = Color(parsed)
              r = c.red
              g = c.green
              b = c.blue
            }
          },
          label = { Text("Hex (#RRGGBB)") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("custom_color_hex_input"),
        )
        Text("Red (${(r * 255).toInt()})", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = r,
          onValueChange = {
            r = it
            val argb = Color(r, g, b, 1f).toArgb().toLong() and 0xFFFFFFFFL
            hexText = SharedCustomColorPaletteEngine.formatHexRgb(argb)
          },
        )
        Text("Green (${(g * 255).toInt()})", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = g,
          onValueChange = {
            g = it
            val argb = Color(r, g, b, 1f).toArgb().toLong() and 0xFFFFFFFFL
            hexText = SharedCustomColorPaletteEngine.formatHexRgb(argb)
          },
        )
        Text("Blue (${(b * 255).toInt()})", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = b,
          onValueChange = {
            b = it
            val argb = Color(r, g, b, 1f).toArgb().toLong() and 0xFFFFFFFFL
            hexText = SharedCustomColorPaletteEngine.formatHexRgb(argb)
          },
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onConfirm(previewArgb) },
        modifier = Modifier.testTag("custom_color_confirm_button"),
      ) {
        Text("Add & Apply")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
