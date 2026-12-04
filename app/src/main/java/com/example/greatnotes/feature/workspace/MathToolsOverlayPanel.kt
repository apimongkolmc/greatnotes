package com.example.greatnotes.feature.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.ChangeHistory
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SquareFoot
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.handwriting.MathInstrumentState
import com.example.greatnotes.core.handwriting.MathInstrumentType
import kotlin.math.roundToInt

/**
 * Native Greatnotes 2.0 Mathematical Instruments Picker Panel.
 * Opens from the Utilities section of the floating toolbar to summon or switch between:
 * Ruler, Semi-Circle / Protractor, Compass (วงเวียนใหญ่), 45° Triangle Ruler, and 30°/60° Set Square.
 */
@Composable
fun MathInstrumentsPickerPanel(
  activeInstrument: MathInstrumentState?,
  onSelectInstrument: (MathInstrumentType) -> Unit,
  onClearInstrument: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(22.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation = 8.dp,
    shadowElevation = 6.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    modifier = modifier
      .widthIn(min = 280.dp, max = 440.dp)
      .padding(horizontal = 12.dp)
      .testTag("math_instruments_picker_panel"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.widthIn(min = 252.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.Straighten,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
          Column {
            Text(
              text = "Mathematics Tools",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
              text = "Drag instrument body to move • Draw along edges",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("math_picker_close_button"),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = "Close mathematics tools picker")
        }
      }

      Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MathInstrumentType.entries.forEach { type ->
          val selected = activeInstrument?.type == type
          FilterChip(
            selected = selected,
            onClick = { onSelectInstrument(type) },
            leadingIcon = {
              Icon(
                imageVector = mathInstrumentIcon(type),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            },
            label = { Text(type.shortLabel) },
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("math_instrument_chip_${type.name.lowercase()}"),
          )
        }
      }

      if (activeInstrument != null) {
        Row(
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.widthIn(min = 252.dp),
        ) {
          Text(
            text = "Active: ${activeInstrument.type.displayName}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
          )
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier
              .clip(CircleShape)
              .clickable(onClick = onClearInstrument)
              .testTag("math_instrument_hide_button"),
          ) {
            Text(
              text = "Hide Tool",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
          }
        }
      }
    }
  }
}

/**
 * Compact floating control pill shown while a native mathematical instrument is active on the page.
 * Provides live angle/radius telemetry, angle snapping toggle, triangle flip, one-tap geometric
 * stamp actions (Compass Circle / Protractor Angle), angle reset, and dismiss.
 */
@Composable
fun ActiveMathInstrumentHudBar(
  instrument: MathInstrumentState,
  liveMeasurementLabel: String?,
  isReadOnly: Boolean,
  onToggleSnapping: () -> Unit,
  onFlipTriangle: () -> Unit,
  onResetAngle: () -> Unit,
  onStampCompassCircle: () -> Unit,
  onStampProtractorAngle: () -> Unit,
  onSwitchInstrument: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val statusReadout = liveMeasurementLabel ?: when (instrument.type) {
    MathInstrumentType.COMPASS -> "r ${String.format("%.1f", instrument.radiusCm)} cm"
    MathInstrumentType.PROTRACTOR -> "${instrument.armAngleDeg.roundToInt()}°"
    MathInstrumentType.RULER,
    MathInstrumentType.TRIANGLE_45,
    MathInstrumentType.TRIANGLE_30_60,
    -> "${instrument.rotationDeg.roundToInt() % 360}°"
  }

  Surface(
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
    tonalElevation = 6.dp,
    shadowElevation = 4.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    modifier = modifier
      .padding(horizontal = 10.dp)
      .testTag("active_math_instrument_hud"),
  ) {
    Row(
      modifier = Modifier
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 10.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
          .clip(CircleShape)
          .clickable(onClick = onSwitchInstrument)
          .testTag("math_hud_switch_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = mathInstrumentIcon(instrument.type),
            contentDescription = "Switch mathematics tool",
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "${instrument.type.shortLabel} • $statusReadout",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
        }
      }

      if (instrument.type != MathInstrumentType.COMPASS) {
        MathHudActionChip(
          icon = Icons.Rounded.GridOn,
          label = if (instrument.angleSnappingEnabled) "Snap On" else "Free",
          highlighted = instrument.angleSnappingEnabled,
          tag = "math_hud_snap_button",
          onClick = onToggleSnapping,
        )
        MathHudActionChip(
          icon = Icons.Rounded.RestartAlt,
          label = "0°",
          highlighted = false,
          tag = "math_hud_reset_angle_button",
          onClick = onResetAngle,
        )
      }

      if (instrument.type == MathInstrumentType.TRIANGLE_45 || instrument.type == MathInstrumentType.TRIANGLE_30_60) {
        MathHudActionChip(
          icon = Icons.Rounded.Flip,
          label = "Flip",
          highlighted = instrument.isFlipped,
          tag = "math_hud_flip_button",
          onClick = onFlipTriangle,
        )
      }

      if (instrument.type == MathInstrumentType.COMPASS && !isReadOnly) {
        MathHudActionChip(
          icon = Icons.Rounded.RadioButtonUnchecked,
          label = "Draw Circle",
          highlighted = true,
          tag = "math_hud_stamp_circle_button",
          onClick = onStampCompassCircle,
        )
      }

      if (instrument.type == MathInstrumentType.PROTRACTOR && !isReadOnly) {
        MathHudActionChip(
          icon = Icons.Rounded.Architecture,
          label = "Draw ${instrument.armAngleDeg.roundToInt()}°",
          highlighted = true,
          tag = "math_hud_stamp_angle_button",
          onClick = onStampProtractorAngle,
        )
      }

      IconButton(
        onClick = onDismiss,
        modifier = Modifier
          .size(34.dp)
          .testTag("math_hud_close_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = "Hide active mathematical instrument",
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@Composable
private fun MathHudActionChip(
  icon: ImageVector,
  label: String,
  highlighted: Boolean,
  tag: String,
  onClick: () -> Unit,
) {
  Surface(
    shape = CircleShape,
    color = if (highlighted) {
      MaterialTheme.colorScheme.secondaryContainer
    } else {
      MaterialTheme.colorScheme.surfaceContainerHighest
    },
    contentColor = if (highlighted) {
      MaterialTheme.colorScheme.onSecondaryContainer
    } else {
      MaterialTheme.colorScheme.onSurface
    },
    modifier = Modifier
      .clip(CircleShape)
      .clickable(onClick = onClick)
      .testTag(tag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        modifier = Modifier.size(15.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
      )
    }
  }
}

private fun mathInstrumentIcon(type: MathInstrumentType): ImageVector = when (type) {
  MathInstrumentType.RULER -> Icons.Rounded.Straighten
  MathInstrumentType.PROTRACTOR -> Icons.Rounded.Architecture
  MathInstrumentType.COMPASS -> Icons.Rounded.RadioButtonUnchecked
  MathInstrumentType.TRIANGLE_45 -> Icons.Rounded.ChangeHistory
  MathInstrumentType.TRIANGLE_30_60 -> Icons.Rounded.SquareFoot
}
