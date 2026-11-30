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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
 * Material 3 Expressive sheet for Greatnotes Cast View.
 *
 * Cast View activates automatically when a supported external display or app screen-sharing
 * destination connects — there is no manual "Start Sharing" button.
 *
 * Supports external displays and screen sharing to another app (`Screen Sharing to other app`)
 * using the same three Cast View modes:
 * - Mode 1: Default (Hide toolbars, synchronized zoom & canvas position, live editing actions)
 * - Mode 2: Locked (Lock shared-screen zoom to 100%, hide toolbars, live editing actions)
 * - Mode 3: Duplicate (Mirror entire device screen including Greatnotes toolbars)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExternalDisplaySheet(
  displayState: ExternalDisplayManagerState,
  selectedMode: ExternalDisplayMode,
  lockScreenEnabled: Boolean,
  horizontalCastingEnabled: Boolean = false,
  onSelectMode: (ExternalDisplayMode) -> Unit,
  onToggleLockScreen: (Boolean) -> Unit,
  onToggleHorizontalCasting: (Boolean) -> Unit = {},
  onSelectDestination: (Int) -> Unit,
  onRefreshDisplays: () -> Unit,
  onOpenSystemCastSettings: () -> Unit,
  onDismiss: () -> Unit,
) {
  val isLockScreenAvailable = ExternalDisplayEngine.isLockScreenAvailable(selectedMode)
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
            imageVector = if (displayState.isCastViewActive) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Column {
            Text(
              text = "Cast View",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "Activates automatically in Portrait or Landscape when a display or app screen share connects",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        IconButton(
          onClick = onRefreshDisplays,
          modifier = Modifier.testTag("external_display_refresh_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Cast View destinations")
        }
      }

      // Automatic Cast View Status Banner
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
                  text = "Waiting for sharing destination",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "Cast View activates automatically as soon as you connect an external display (Miracast, Google Cast, or USB-C HDMI/DisplayPort) or start screen sharing to another app.",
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
              Text("Open Android Cast / Display Settings")
            }
          }
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Active Cast View Destination",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
          )
          displayState.connectedDisplays.forEach { display ->
            val isActive = displayState.activeDisplay?.displayId == display.displayId
            CastDestinationCard(
              display = display,
              isActive = isActive,
              activeMode = selectedMode,
              onSelect = { onSelectDestination(display.displayId) },
            )
          }
        }
      }

      // Cast View 3-Mode Selector (Default, Locked, Duplicate)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Cast View Mode",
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

      // Lock Screen Setting (Available in Default & Locked modes; NOT available in Duplicate mode)
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("cast_view_lock_screen_card"),
        shape = RoundedCornerShape(16.dp),
        color = if (isLockScreenAvailable && lockScreenEnabled) {
          MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        } else {
          MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
          width = 1.dp,
          color = if (isLockScreenAvailable && lockScreenEnabled) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
          } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
          },
        ),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = if (isLockScreenAvailable) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            },
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Lock Screen",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = if (isLockScreenAvailable) {
                MaterialTheme.colorScheme.onSurface
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
            )
            if (isLockScreenAvailable) {
              Text(
                text = "Keep the shared display showing only Greatnotes with a redesigned bottom-right \"Freezing\" badge while Greatnotes is minimized, switched away from, or outside the editor.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              Text(
                text = "Not available in Duplicate mode. Duplicate mode mirrors the entire device screen and follows normal Android screen-sharing behavior.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("cast_view_lock_screen_unavailable_note"),
              )
            }
          }
          Switch(
            checked = isLockScreenAvailable && lockScreenEnabled,
            onCheckedChange = { enabled ->
              if (isLockScreenAvailable) {
                onToggleLockScreen(enabled)
              }
            },
            enabled = isLockScreenAvailable,
            modifier = Modifier.testTag("cast_view_lock_screen_switch"),
          )
        }
      }

      // Horizontal Casting Setting (Optional 4-step horizontal startup for Default & Locked modes)
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("cast_view_horizontal_casting_card"),
        shape = RoundedCornerShape(16.dp),
        color = if (isLockScreenAvailable && horizontalCastingEnabled) {
          MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        } else {
          MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
          width = 1.dp,
          color = if (isLockScreenAvailable && horizontalCastingEnabled) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
          } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
          },
        ),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.ScreenRotation,
            contentDescription = null,
            tint = if (isLockScreenAvailable) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            },
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Horizontal Casting",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = if (isLockScreenAvailable) {
                MaterialTheme.colorScheme.onSurface
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
            )
            Text(
              text = if (isLockScreenAvailable) {
                "Rotate phone horizontally while mirroring, confirm horizontal mode (up to 8 retries), start Screen Sharing with a Document Loading Screen, unlock back to portrait after 1s, then load notes."
              } else {
                "Not available in Duplicate mode."
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = isLockScreenAvailable && horizontalCastingEnabled,
            onCheckedChange = { enabled ->
              if (isLockScreenAvailable) {
                onToggleHorizontalCasting(enabled)
              }
            },
            enabled = isLockScreenAvailable,
            modifier = Modifier.testTag("cast_view_horizontal_casting_switch"),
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

      if (displayState.orientationLimitationNote != null) {
        Surface(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("cast_view_orientation_limitation_note"),
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
        ) {
          Text(
            text = displayState.orientationLimitationNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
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
              text = "Cast View Behavior & Technology Notes",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
          }
          Text(
            text = "• Automatic Activation: Cast View starts automatically when an external display or app screen share is connected, and ends automatically when disconnected.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "• Portrait & Landscape Support: Cast View works in both Portrait and Landscape by default. Enable \"Horizontal Casting\" above to run the 4-step horizontal rotation sequence when opening notes in Default or Locked mode.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "• Screen Sharing to Another App: Uses the same Cast View modes and displays status as \"${ExternalDisplayEngine.APP_SCREEN_SHARING_STATUS_NAME}\".",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "• Lock Screen & Freezing Badge: In Default and Locked modes, enabling Lock Screen freezes the last rendered Greatnotes frame when leaving the editor or backgrounding Greatnotes with a frosted bottom-right \"Freezing\" badge.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "• Hardware & Protocol Differences: Miracast, Google Cast / Chromecast, Android screen sharing, and wired USB-C DisplayPort/HDMI use distinct Android display pipelines; USB-C video output requires hardware DisplayPort Alt Mode support.",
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
          Text("Manage Connection in Android Cast Settings")
        }
      }
    }
  }
}

@Composable
private fun CastDestinationCard(
  display: ConnectedExternalDisplay,
  isActive: Boolean,
  activeMode: ExternalDisplayMode,
  onSelect: () -> Unit,
) {
  Surface(
    onClick = onSelect,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("cast_destination_card_${display.displayId}"),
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
        imageVector = if (display.isAppScreenSharing) Icons.Rounded.ScreenShare else Icons.Rounded.Tv,
        contentDescription = null,
        tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = display.name,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.testTag("cast_destination_name_${display.displayId}"),
        )
        Text(
          text = "${display.widthPx} × ${display.heightPx} @ ${display.refreshRateHz.roundToInt()}Hz • ${
            if (display.isPreferredFullHd) "Full HD 16:9" else "Receiver Adapted"
          }",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = if (isActive) "Active • ${activeMode.displayName} Mode" else display.connectionTypeLabel,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      if (isActive) {
        Icon(
          imageVector = Icons.Rounded.CheckCircle,
          contentDescription = "Cast View active",
          tint = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}
