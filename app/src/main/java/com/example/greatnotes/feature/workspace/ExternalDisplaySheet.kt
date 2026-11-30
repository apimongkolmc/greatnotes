package com.example.greatnotes.feature.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PresentToAll
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.display.ConnectedExternalDisplay
import com.example.greatnotes.core.display.ExternalDisplayEngine
import com.example.greatnotes.core.display.ExternalDisplayManagerState
import com.example.greatnotes.core.model.ExternalDisplayMode
import kotlin.math.roundToInt

/**
 * Material 3 Expressive sheet for Wireless Display & Presentation (Section 15).
 *
 * Allows switching between Presentation Mode (host device controls zoom/navigation/laser; external
 * display cannot independently zoom), Hide Toolbars Mode (clean page-only display with external
 * zoom controls), and Entire Screen Mirroring, while targeting 1920x1080 (Full HD, 16:9) whenever
 * supported by the connected receiver.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExternalDisplaySheet(
  displayState: ExternalDisplayManagerState,
  selectedMode: ExternalDisplayMode,
  onSelectMode: (ExternalDisplayMode) -> Unit,
  onStartPresenting: (Int) -> Unit,
  onStopPresenting: () -> Unit,
  onRefreshDisplays: () -> Unit,
  onZoomExternalOut: () -> Unit,
  onZoomExternalIn: () -> Unit,
  onResetExternalZoom: () -> Unit,
  onOpenSystemCastSettings: () -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .padding(horizontal = 20.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = if (displayState.isPresenting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Column {
            Text(
              text = "Wireless Display & Presentation",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "Preferred output: ${ExternalDisplayEngine.DEFAULT_PREFERRED_WIDTH} × ${ExternalDisplayEngine.DEFAULT_PREFERRED_HEIGHT} (16:9 Full HD)",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        IconButton(
          onClick = onRefreshDisplays,
          modifier = Modifier.testTag("external_display_refresh_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Refresh external displays")
        }
      }

      // Live Connected External Displays
      if (displayState.connectedDisplays.isEmpty()) {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                Icons.Rounded.Tv,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "No external presentation display detected",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "Connect via Android Cast / Miracast Wireless Display, or plug in a USB-C HDMI/DisplayPort adapter if your device hardware supports video output.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            FilledTonalButton(
              onClick = onOpenSystemCastSettings,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("external_display_open_cast_settings"),
            ) {
              Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.size(8.dp))
              Text("Open Android Cast / Wireless Display Settings")
            }
          }
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Connected External Displays",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
          )
          displayState.connectedDisplays.forEach { display ->
            val isActive = displayState.isPresenting && displayState.activeDisplayId == display.displayId
            ConnectedDisplayCard(
              display = display,
              isActive = isActive,
              isEntireScreenMode = selectedMode == ExternalDisplayMode.ENTIRE_SCREEN,
              onStart = { onStartPresenting(display.displayId) },
              onStop = onStopPresenting,
            )
          }
        }
      }

      // Output Mode Selection
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "External Display Mode",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )
        ExternalDisplayMode.entries.forEach { mode ->
          val isSelected = selectedMode == mode
          Surface(
            onClick = { onSelectMode(mode) },
            shape = RoundedCornerShape(16.dp),
            color = if (isSelected) {
              MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
              MaterialTheme.colorScheme.surfaceContainerLow
            },
            border = BorderStroke(
              width = if (isSelected) 1.5.dp else 1.dp,
              color = if (isSelected) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
              },
            ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("external_display_mode_${mode.name.lowercase()}"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              RadioButton(
                selected = isSelected,
                onClick = { onSelectMode(mode) },
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = mode.displayName,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = mode.subtitle,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }

      // Independent External Zoom Controls (Available exclusively in Hide Toolbars Mode)
      if (selectedMode == ExternalDisplayMode.HIDE_TOOLBARS) {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "External Display Zoom",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "Independent zoom while toolbars stay hidden",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              FilledTonalIconButton(
                onClick = onZoomExternalOut,
                modifier = Modifier.testTag("external_zoom_out_button"),
              ) {
                Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out external display")
              }
              Text(
                text = "${(displayState.externalZoomScale * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp),
              )
              FilledTonalIconButton(
                onClick = onZoomExternalIn,
                modifier = Modifier.testTag("external_zoom_in_button"),
              ) {
                Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in external display")
              }
              FilledTonalIconButton(
                onClick = onResetExternalZoom,
                modifier = Modifier.testTag("external_zoom_fit_button"),
              ) {
                Icon(Icons.Rounded.FitScreen, contentDescription = "Fit page on external display")
              }
            }
          }
        }
      } else if (selectedMode == ExternalDisplayMode.PRESENTATION) {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
          Text(
            text = "Presentation Mode locks external zoom to your Android device. Pinch-zoom, page turns, and temporary Laser Pointer marks on this screen mirror cleanly onto the external display.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      if (displayState.statusNote != null) {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.tertiaryContainer,
        ) {
          Text(
            text = displayState.statusNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

      // Honest Technology & Compatibility Summary
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              Icons.Rounded.Info,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = "Display Compatibility & Resolution Notes",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
          }
          Text(
            text = "• Preferred default is 1920 × 1080 (16:9 Full HD). When a receiver does not support Full HD, Greatnotes adapts to the receiver's supported resolution while preserving document aspect ratio with zero stretching.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "• Miracast, Android Wireless Display & Wired USB-C (HDMI / DisplayPort Alt Mode where hardware supports it): Use Android's native secondary Presentation display for clean page-only output.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "• Google Cast / Chromecast & Android System Screen Sharing: Connect via Android System Cast Settings. Dedicated Chromecast receiver apps use the separate Cast SDK and are not identical to Miracast.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (displayState.connectedDisplays.isNotEmpty()) {
        OutlinedButton(
          onClick = onOpenSystemCastSettings,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.size(8.dp))
          Text("Android Cast / Display Settings")
        }
      }
    }
  }
}

@Composable
private fun ConnectedDisplayCard(
  display: ConnectedExternalDisplay,
  isActive: Boolean,
  isEntireScreenMode: Boolean,
  onStart: () -> Unit,
  onStop: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    color = if (isActive) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
    } else {
      MaterialTheme.colorScheme.surfaceContainerLow
    },
    border = BorderStroke(
      width = if (isActive) 1.5.dp else 1.dp,
      color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.Tv,
        contentDescription = null,
        tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = display.name,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "${display.widthPx} × ${display.heightPx} @ ${display.refreshRateHz.roundToInt()}Hz • ${
            if (display.isPreferredFullHd) "Full HD 16:9" else "Receiver Adapted"
          }",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = display.connectionTypeLabel,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      if (isActive) {
        Button(
          onClick = onStop,
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
          modifier = Modifier.testTag("external_display_stop_button"),
        ) {
          Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text("Stop")
        }
      } else {
        Button(
          onClick = onStart,
          enabled = !isEntireScreenMode,
          modifier = Modifier.testTag("external_display_start_button_${display.displayId}"),
        ) {
          Icon(Icons.Rounded.PresentToAll, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text(if (isEntireScreenMode) "Mirrored" else "Present")
        }
      }
    }
  }
}
