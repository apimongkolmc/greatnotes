package com.example.greatnotes.feature.settings

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.adaptive.LocalAdaptiveWindowProfile
import com.example.greatnotes.core.backup.BackupManager
import com.example.greatnotes.core.designsystem.ExpressiveMorphingChip
import com.example.greatnotes.core.display.ExternalDisplayEngine
import com.example.greatnotes.core.display.ExternalDisplayManager
import com.example.greatnotes.core.handwriting.LaserPointerMode
import com.example.greatnotes.core.handwriting.SharedLaserTimerEngine
import com.example.greatnotes.core.handwriting.ToolColorPresets
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.PageNavigationDirection
import com.example.greatnotes.core.model.PageOrientation
import com.example.greatnotes.core.model.PalmRejectionSensitivity
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.model.ToolbarDockPosition
import com.example.greatnotes.core.storage.GreatnotesSettings
import com.example.greatnotes.core.storage.SettingsRepository
import com.example.greatnotes.feature.workspace.CustomColorPickerDialog
import com.example.greatnotes.feature.workspace.PrivacyScreenBackgroundPresetSelector
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MaterialDesignStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
  settings: GreatnotesSettings,
  storageUsageBytes: Long,
  settingsRepository: SettingsRepository,
  backupManager: BackupManager,
  onStorageChanged: () -> Unit = {},
  onNavigateBack: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val windowProfile = LocalAdaptiveWindowProfile.current
  val scope = rememberCoroutineScope()
  var backupBusy by remember { mutableStateOf(false) }
  var backupStatusMessage by remember { mutableStateOf<String?>(null) }

  val createBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/zip"),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        backupBusy = true
        backupStatusMessage = "Creating full editable backup…"
        val result = runCatching {
          context.contentResolver.openOutputStream(uri)?.use { os ->
            backupManager.exportFullBackup(os).getOrThrow()
          } ?: error("Unable to open backup destination.")
        }
        backupBusy = false
        backupStatusMessage = result.fold(
          onSuccess = { s ->
            "Backup saved: ${s.documentCount} doc(s), ${s.pageCount} page(s), ${s.flashcardCount} flashcard(s), ${s.audioCount} audio note(s)."
          },
          onFailure = { err -> "Backup failed: ${err.localizedMessage ?: "Unknown error"}" },
        )
      }
    }
  }

  val restoreBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        backupBusy = true
        backupStatusMessage = "Restoring library from backup…"
        val result = runCatching {
          context.contentResolver.openInputStream(uri)?.use { input ->
            backupManager.restoreBackup(input).getOrThrow()
          } ?: error("Unable to open selected backup archive.")
        }
        backupBusy = false
        onStorageChanged()
        backupStatusMessage = result.fold(
          onSuccess = { s ->
            "Restored ${s.documentCount} doc(s), ${s.pageCount} page(s), ${s.flashcardCount} card(s), and ${s.filesBundled} file(s)."
          },
          onFailure = { err -> "Restore failed: ${err.localizedMessage ?: "Invalid backup archive"}" },
        )
      }
    }
  }

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 20.dp),
    contentPadding = PaddingValues(top = 14.dp, bottom = 104.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    item {
      Column(modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("settings_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Back to Home",
            )
          }
          Text("Settings", style = MaterialTheme.typography.headlineMedium)
        }
        Text(
          text = "All preferences persist locally via Jetpack DataStore.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(start = 12.dp),
        )
      }
    }

    // 1. General & Appearance
    item {
      SettingsSectionCard(title = "General & Appearance") {
        Text("App Theme (Paper color remains independent)", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AppThemeMode.entries.forEach { mode ->
            ExpressiveMorphingChip(
              label = mode.name.lowercase().replaceFirstChar { it.uppercase() },
              selected = settings.themeMode == mode,
              onClick = { scope.launch { settingsRepository.setThemeMode(mode) } },
              modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}"),
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text("UI Design System (Android 7.0+ Supported)", style = MaterialTheme.typography.labelLarge)
        Text(
          text = settings.materialDesignStyle.subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          MaterialDesignStyle.entries.forEach { style ->
            ExpressiveMorphingChip(
              label = style.displayName,
              selected = settings.materialDesignStyle == style,
              onClick = { scope.launch { settingsRepository.setMaterialDesignStyle(style) } },
              modifier = Modifier.testTag("design_style_chip_${style.name.lowercase()}"),
            )
          }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
          settings.materialDesignStyle == MaterialDesignStyle.MATERIAL_3_EXPRESSIVE
        ) {
          SettingsSwitchRow(
            title = "Material You Dynamic Color",
            subtitle = "Adapt Greatnotes chrome accent colors to your system wallpaper.",
            checked = settings.dynamicColorEnabled,
            onCheckedChange = { scope.launch { settingsRepository.setDynamicColor(it) } },
          )
        }
      }
    }

    // 2. Handwriting & Stylus
    item {
      SettingsSectionCard(title = "Handwriting & Stylus") {
        SettingsSwitchRow(
          title = "Stylus-Only Drawing",
          subtitle = "When enabled, finger touches pan and scroll while stylus input writes ink.",
          checked = settings.stylusOnlyDrawing,
          onCheckedChange = { scope.launch { settingsRepository.setStylusOnlyDrawing(it) } },
          testTag = "stylus_only_switch",
        )

        Text("Palm Rejection Sensitivity", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          PalmRejectionSensitivity.entries.forEach { level ->
            ExpressiveMorphingChip(
              label = level.displayName,
              selected = settings.palmRejection == level,
              onClick = { scope.launch { settingsRepository.setPalmRejection(level) } },
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "Stroke Smoothing: ${(settings.strokeSmoothing * 100).toInt()}%",
          style = MaterialTheme.typography.labelLarge,
        )
        Slider(
          value = settings.strokeSmoothing,
          onValueChange = { scope.launch { settingsRepository.setStrokeSmoothing(it) } },
          valueRange = 0f..1f,
        )

        SettingsSwitchRow(
          title = "Scribble-to-Erase",
          subtitle = "Scribble back and forth over ink with the pen to erase intersecting strokes.",
          checked = settings.scribbleToEraseEnabled,
          onCheckedChange = { scope.launch { settingsRepository.setScribbleToErase(it) } },
          testTag = "scribble_to_erase_switch",
        )

        SettingsSwitchRow(
          title = "Circle-to-Select",
          subtitle = "Draw a closed loop around existing ink or shapes with the pen to select them.",
          checked = settings.circleToSelectEnabled,
          onCheckedChange = { scope.launch { settingsRepository.setCircleToSelect(it) } },
          testTag = "circle_to_select_switch",
        )

        SettingsSwitchRow(
          title = "Hold-to-Correct Shapes (Pen, Pencil & Highlighter)",
          subtitle = "Draw a shape with Pen, Pencil, or Highlighter and hold at the end to snap it into a clean geometric shape while keeping each tool's appearance.",
          checked = settings.holdToShapeEnabled,
          onCheckedChange = { scope.launch { settingsRepository.setHoldToShape(it) } },
          testTag = "hold_to_shape_switch",
        )

        if (settings.holdToShapeEnabled) {
          Text(
            text = "Shape Recognition Hold Delay: ${settings.shapeRecognitionHoldMs} ms",
            style = MaterialTheme.typography.labelLarge,
          )
          Slider(
            value = settings.shapeRecognitionHoldMs.toFloat(),
            onValueChange = { ms ->
              scope.launch { settingsRepository.setShapeRecognitionHoldMs(ms.toLong()) }
            },
            valueRange = 300f..1000f,
            steps = 13,
            modifier = Modifier.testTag("settings_shape_hold_delay_slider"),
          )
        }

        SettingsSwitchRow(
          title = "Straight-Line Highlighter",
          subtitle = "Snap highlighter strokes into crisp horizontal or diagonal lines.",
          checked = settings.straightLineHighlighter,
          onCheckedChange = { scope.launch { settingsRepository.setStraightLineHighlighter(it) } },
          testTag = "settings_straight_highlighter_switch",
        )
      }
    }

    // 2.5 Workspace Navigation, Toolbar & Laser
    item {
      SettingsSectionCard(title = "Navigation, Toolbar & Laser") {
        Text("Page Navigation Direction", style = MaterialTheme.typography.labelLarge)
        Text(
          text = "Choose how swipes and edge-drag page transitions move between pages.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          PageNavigationDirection.entries.forEach { dir ->
            ExpressiveMorphingChip(
              label = dir.displayName,
              selected = settings.pageNavigationDirection == dir,
              onClick = { scope.launch { settingsRepository.setPageNavigationDirection(dir) } },
              modifier = Modifier.testTag("nav_direction_${dir.name.lowercase()}"),
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text("Floating Toolbar Snap Position", style = MaterialTheme.typography.labelLarge)
        Text(
          text = "Press and hold the floating toolbar in the editor to drag and drop it onto any of these 8 snap positions. The toolbar auto-collapses during dragging and restores its state afterward.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          ToolbarDockPosition.entries.forEach { pos ->
            ExpressiveMorphingChip(
              label = pos.displayName,
              selected = settings.toolbarDockPosition == pos,
              onClick = { scope.launch { settingsRepository.setToolbarDockPosition(pos) } },
              modifier = Modifier.testTag("toolbar_pos_${pos.name.lowercase()}"),
            )
          }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text("Laser Pointer Mode", style = MaterialTheme.typography.labelLarge)
        Text(
          text = "Pointer displays a classic PowerPoint-style laser dot. Writable lets you draw temporary laser marks sharing one ${SharedLaserTimerEngine.SHARED_TIMER_MS / 1000L}-second timer.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          LaserPointerMode.entries.forEach { mode ->
            ExpressiveMorphingChip(
              label = mode.label,
              selected = settings.laserPointerMode == mode,
              onClick = { scope.launch { settingsRepository.setLaserPointerMode(mode) } },
              modifier = Modifier.testTag("settings_laser_mode_${mode.name.lowercase()}"),
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))
        val activeLaserColor = settings.activeLaserColorArgb
        var showSettingsCustomColorDialog by remember { mutableStateOf(false) }
        val laserColorLabel = if (settings.laserPointerMode == LaserPointerMode.WRITABLE) {
          "Writable Laser Colour (Shared Custom Palette)"
        } else {
          "Classic Laser Pointer Colour (Shared Custom Palette)"
        }
        Text(laserColorLabel, style = MaterialTheme.typography.labelLarge)
        val combinedLaserPalette = (ToolColorPresets.laserColors + settings.sharedCustomColors).distinct()
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          combinedLaserPalette.forEachIndexed { idx, argb ->
            val selected = activeLaserColor == argb
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable {
                  scope.launch {
                    if (settings.laserPointerMode == LaserPointerMode.WRITABLE) {
                      settingsRepository.setWritableLaserColorArgb(argb)
                    } else {
                      settingsRepository.setLaserColorArgb(argb)
                    }
                  }
                }
                .testTag("settings_laser_color_$idx"),
            ) {
              Box(
                modifier = Modifier
                  .size(if (selected) 34.dp else 28.dp)
                  .clip(CircleShape)
                  .background(Color(argb))
                  .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                  ),
              )
            }
          }
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier
              .size(48.dp)
              .clip(CircleShape)
              .clickable { showSettingsCustomColorDialog = true }
              .testTag("settings_add_shared_custom_color_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Add color to Shared Custom Palette",
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
        if (showSettingsCustomColorDialog) {
          CustomColorPickerDialog(
            initialColorArgb = activeLaserColor,
            onDismiss = { showSettingsCustomColorDialog = false },
            onConfirm = { picked ->
              scope.launch {
                settingsRepository.addSharedCustomColor(picked)
                if (settings.laserPointerMode == LaserPointerMode.WRITABLE) {
                  settingsRepository.setWritableLaserColorArgb(picked)
                } else {
                  settingsRepository.setLaserColorArgb(picked)
                }
              }
              showSettingsCustomColorDialog = false
            },
          )
        }
      }
    }

    // 2.75 Cast View & External Display
    item {
      SettingsSectionCard(title = "Cast View & External Display") {
        Text("Cast View Mode", style = MaterialTheme.typography.labelLarge)
        Text(
          text = settings.externalDisplayMode.subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          ExternalDisplayMode.entries.forEach { mode ->
            ExpressiveMorphingChip(
              label = mode.displayName,
              selected = settings.externalDisplayMode == mode,
              onClick = { scope.launch { settingsRepository.setExternalDisplayMode(mode) } },
              modifier = Modifier.testTag("settings_display_mode_${mode.name.lowercase()}"),
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))
        SettingsSwitchRow(
          title = "Privacy Mode",
          subtitle = "Show a dedicated Privacy Screen on the shared display across Default, Locked, and Duplicate modes while keeping Greatnotes usable locally. Takes priority over Lock Screen.",
          checked = settings.castPrivacyModeEnabled,
          onCheckedChange = { scope.launch { settingsRepository.setCastPrivacyModeEnabled(it) } },
          testTag = "settings_cast_privacy_mode_switch",
        )

        PrivacyScreenBackgroundPresetSelector(
          appliedPreset = settings.castPrivacyBackgroundPreset,
          onApplyPreset = { preset ->
            scope.launch { settingsRepository.setCastPrivacyBackgroundPreset(preset) }
          },
        )

        val lockScreenAvailable = ExternalDisplayEngine.isLockScreenAvailable(settings.externalDisplayMode)
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
              text = "Lock Screen",
              style = MaterialTheme.typography.titleSmall,
              color = if (lockScreenAvailable) {
                MaterialTheme.colorScheme.onSurface
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
            )
            Text(
              text = if (lockScreenAvailable) {
                "Keep the shared display frozen on the last rendered Greatnotes frame (showing a redesigned bottom-right \"Freezing\" badge) when Greatnotes enters the background or you leave the editor."
              } else {
                "Not available in Duplicate mode (Duplicate mode mirrors the entire device screen)."
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = lockScreenAvailable && settings.castViewLockScreenEnabled,
            onCheckedChange = { enabled ->
              if (lockScreenAvailable) {
                scope.launch { settingsRepository.setCastViewLockScreenEnabled(enabled) }
              }
            },
            enabled = lockScreenAvailable,
            modifier = Modifier.testTag("settings_cast_lock_screen_switch"),
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
              text = "Horizontal Casting",
              style = MaterialTheme.typography.titleSmall,
              color = if (lockScreenAvailable) {
                MaterialTheme.colorScheme.onSurface
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
            )
            Text(
              text = if (lockScreenAvailable) {
                "When casting in Default or Locked mode, rotate your phone horizontally (mirroring your screen with a -90° loading indicator while confirming horizontal mode up to 8 times), start Screen Sharing with a Document Loading Screen, unlock back to portrait after 1s, and load your notes."
              } else {
                "Not available in Duplicate mode. Turn off to cast naturally in portrait or landscape."
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = lockScreenAvailable && settings.horizontalCastingEnabled,
            onCheckedChange = { enabled ->
              if (lockScreenAvailable) {
                scope.launch { settingsRepository.setHorizontalCastingEnabled(enabled) }
              }
            },
            enabled = lockScreenAvailable,
            modifier = Modifier.testTag("settings_horizontal_casting_switch"),
          )
        }

        SettingsSwitchRow(
          title = "Show/Hide Writing Tools",
          subtitle = "Show or hide mathematical instruments (Ruler, Protractor, Compass, Triangle Rulers) on the casted display only. Instruments always remain active and visible on your tablet or phone.",
          checked = settings.castShowWritingTools,
          onCheckedChange = { scope.launch { settingsRepository.setCastShowWritingTools(it) } },
          testTag = "settings_cast_show_writing_tools_switch",
        )

        Text(
          text = "Cast View supports both Portrait and Landscape displays automatically when an external display or app screen share (\"${ExternalDisplayEngine.APP_SCREEN_SHARING_STATUS_NAME}\") connects, adapting to receiver dimensions without stretching.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedButton(
          onClick = { ExternalDisplayManager.openSystemWirelessDisplaySettings(context) },
          modifier = Modifier.testTag("settings_open_cast_button"),
        ) {
          Icon(Icons.Rounded.Cast, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text("Open Android Cast / Wireless Display Settings")
        }
      }
    }

    // 2.9 Device, Display & Input Profile (Phones, Tablets, Foldables, Chromebooks, Android TVs)
    item {
      SettingsSectionCard(title = "Device, Display & Input Profile") {
        Text(
          text = "Detected Profile: ${windowProfile.formFactor.displayName} • Navigation: ${windowProfile.navigationLayout.name.replace('_', ' ')}",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.testTag("settings_detected_form_factor"),
        )
        Text(
          text = "Window Size Class: ${windowProfile.widthSizeClass.name} × ${windowProfile.heightSizeClass.name} (${windowProfile.widthDp.toInt()} × ${windowProfile.heightDp.toInt()} dp) • Aspect ${String.format(Locale.US, "%.2f", windowProfile.aspectRatio)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "Display Density: ${windowProfile.densityBucket.label.uppercase(Locale.US)} (${windowProfile.densityDpi} dpi, ${String.format(Locale.US, "%.2fx", windowProfile.densityScale)}) • Accessibility Font Scale: ${String.format(Locale.US, "%.2fx", windowProfile.fontScale)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag("settings_detected_dpi_profile"),
        )
        Text(
          text = "Keyboard, Trackpad & TV Remote Shortcuts: Ctrl+Z / Ctrl+Shift+Z (Undo/Redo), Ctrl++ / Ctrl+- / Ctrl+0 (Zoom), Ctrl+Scroll (Cursor Zoom), PageUp / PageDown or Ch+/Ch- (Page Nav), 1–7 (Pen & Tools), L (Lasso), F (Fit Page), D-Pad (Pan Canvas), Shift+D-Pad (Turn Page), Esc (Clear Selection).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    // 3. Default Notes
    item {
      SettingsSectionCard(title = "Default New Note Settings") {
        Text("Default Paper Template", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          PaperTemplateType.entries.forEach { tpl ->
            ExpressiveMorphingChip(
              label = tpl.displayName,
              selected = settings.defaultPaperTemplateId == tpl.id,
              onClick = { scope.launch { settingsRepository.setDefaultPaperTemplate(tpl.id) } },
            )
          }
        }

        Text("Default Page Size", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          PaperSize.entries.forEach { size ->
            ExpressiveMorphingChip(
              label = size.displayName,
              selected = settings.defaultPageSize == size,
              onClick = { scope.launch { settingsRepository.setDefaultPageSize(size) } },
            )
          }
        }

        Text("Default Orientation", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          PageOrientation.entries.forEach { ori ->
            ExpressiveMorphingChip(
              label = ori.displayName,
              selected = settings.defaultOrientation == ori,
              onClick = { scope.launch { settingsRepository.setDefaultOrientation(ori) } },
            )
          }
        }
      }
    }

    // 4. Local Storage, Backup & Restore
    item {
      SettingsSectionCard(title = "Backup, Restore & Storage") {
        val formattedSize = formatBytes(storageUsageBytes)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Local Notes Storage", style = MaterialTheme.typography.titleSmall)
            Text(
              text = "Atomic crash-safe on-device storage (100% offline-first, no account required).",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = formattedSize,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
        }

        Text(
          text = "Create a full editable .gnbackup archive containing all notebooks, folders, handwriting ink, imported PDFs, audio notes, and SM-2 flashcards.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
            onClick = {
              val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
              createBackupLauncher.launch("greatnotes_backup_$stamp.gnbackup.zip")
            },
            enabled = !backupBusy,
            modifier = Modifier
              .weight(1f)
              .testTag("settings_create_backup_btn"),
          ) {
            Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text("Create Backup")
          }

          FilledTonalButton(
            onClick = {
              restoreBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            },
            enabled = !backupBusy,
            modifier = Modifier
              .weight(1f)
              .testTag("settings_restore_backup_btn"),
          ) {
            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text("Restore")
          }
        }

        OutlinedButton(
          onClick = {
            scope.launch {
              val freed = backupManager.clearExportCache(context.cacheDir)
              onStorageChanged()
              backupStatusMessage = if (freed > 0L) {
                "Cleared ${formatBytes(freed)} of temporary export cache."
              } else {
                "Export cache is already clean."
              }
            }
          },
          enabled = !backupBusy,
          modifier = Modifier.testTag("settings_clear_cache_btn"),
        ) {
          Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text("Clear Export Cache")
        }

        if (backupStatusMessage != null) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = backupStatusMessage ?: "",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "Greatnotes v${com.example.BuildConfig.VERSION_NAME} • Offline-first local mode active (all notebooks, audio, and study data remain privately on your device).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun SettingsSectionCard(
  title: String,
  content: @Composable () -> Unit,
) {
  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .widthIn(max = 760.dp),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      content()
    }
  }
}

@Composable
private fun SettingsSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String? = null,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier,
    )
  }
}

private fun formatBytes(bytes: Long): String {
  if (bytes < 1024L) return "$bytes B"
  val kb = bytes / 1024.0
  if (kb < 1024.0) return String.format("%.1f KB", kb)
  val mb = kb / 1024.0
  return String.format("%.2f MB", mb)
}
