package com.example.greatnotes.feature.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.designsystem.ExpressiveMorphingChip
import com.example.greatnotes.core.model.PageOrientation
import com.example.greatnotes.core.model.PalmRejectionSensitivity
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.storage.GreatnotesSettings
import com.example.greatnotes.core.storage.SettingsRepository
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
  settings: GreatnotesSettings,
  storageUsageBytes: Long,
  settingsRepository: SettingsRepository,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()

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
        Text("Settings", style = MaterialTheme.typography.headlineLarge)
        Text(
          text = "All preferences persist locally via Jetpack DataStore.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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
          title = "Hold-to-Correct Shapes",
          subtitle = "Pause briefly at the end of a pen stroke to snap it into a clean geometric shape.",
          checked = settings.holdToShapeEnabled,
          onCheckedChange = { scope.launch { settingsRepository.setHoldToShape(it) } },
          testTag = "hold_to_shape_switch",
        )

        SettingsSwitchRow(
          title = "Straight-Line Highlighter",
          subtitle = "Snap highlighter strokes into crisp horizontal or diagonal lines.",
          checked = settings.straightLineHighlighter,
          onCheckedChange = { scope.launch { settingsRepository.setStraightLineHighlighter(it) } },
          testTag = "settings_straight_highlighter_switch",
        )
      }
    }

    // 3. Default Documents
    item {
      SettingsSectionCard(title = "Default New Notebook Settings") {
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

    // 4. Local Storage, Sync & Privacy
    item {
      SettingsSectionCard(title = "Local Storage & Privacy") {
        val formattedSize = formatBytes(storageUsageBytes)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Local Document Storage", style = MaterialTheme.typography.titleSmall)
            Text(
              text = "Atomic crash-safe storage on device (offline-first, no account required).",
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

        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = "Cloud Sync & Greatnotes AI are modular opt-in capabilities scheduled for Stage 6. Your documents currently stay 100% on-device.",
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
