package com.example.greatnotes.feature.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class LaserTrailPoint(
  val position: Offset,
  val timestampMs: Long,
  val isStrokeBreak: Boolean = false,
)

private val laserColors = listOf(
  Color(0xFFEF4444), // Crimson Red
  Color(0xFF06B6D4), // Electric Cyan
  Color(0xFFF59E0B), // Warm Amber
)

/**
 * Full-screen distraction-free Presentation Mode overlay with a non-destructive fading laser
 * pointer and minimal floating page navigation pill.
 */
@Composable
fun PresentationModeOverlay(
  pageNumberOneBased: Int,
  totalPages: Int,
  isWhiteboard: Boolean,
  onPreviousPage: () -> Unit,
  onNextPage: () -> Unit,
  onExitPresentation: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val trail = remember { mutableStateListOf<LaserTrailPoint>() }
  var frameClockMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
  var laserColorIndex by remember { mutableStateOf(0) }
  var laserActive by remember { mutableStateOf(true) }

  val activeLaserColor = laserColors[laserColorIndex]
  val fadeDurationMs = 520L

  LaunchedEffect(laserActive) {
    while (true) {
      withFrameMillis {
        val now = System.currentTimeMillis()
        frameClockMs = now
        if (trail.isNotEmpty()) {
          trail.removeAll { now - it.timestampMs > fadeDurationMs }
        }
      }
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    // Non-destructive fading laser pointer layer
    if (laserActive) {
      Canvas(
        modifier = Modifier
          .fillMaxSize()
          .testTag("presentation_laser_layer")
          .pointerInput(Unit) {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              trail.add(LaserTrailPoint(down.position, System.currentTimeMillis(), isStrokeBreak = true))
              down.consume()
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: break
                if (!change.pressed) break
                trail.add(LaserTrailPoint(change.position, System.currentTimeMillis(), isStrokeBreak = false))
                change.consume()
              }
            }
          },
      ) {
        val now = frameClockMs
        for (i in 1 until trail.size) {
          val prev = trail[i - 1]
          val curr = trail[i]
          if (curr.isStrokeBreak) continue
          val age = (now - curr.timestampMs).coerceIn(0L, fadeDurationMs)
          val life = 1f - (age.toFloat() / fadeDurationMs.toFloat())
          if (life <= 0f) continue

          // Outer glow halo
          drawLine(
            color = activeLaserColor.copy(alpha = life * 0.32f),
            start = prev.position,
            end = curr.position,
            strokeWidth = 18f * life + 4f,
            cap = StrokeCap.Round,
          )
          // Bright core
          drawLine(
            color = Color.White.copy(alpha = life * 0.88f),
            start = prev.position,
            end = curr.position,
            strokeWidth = 6f * life + 1.5f,
            cap = StrokeCap.Round,
          )
        }

        val tip = trail.lastOrNull()
        if (tip != null) {
          val tipLife = 1f - ((now - tip.timestampMs).coerceIn(0L, fadeDurationMs).toFloat() / fadeDurationMs)
          if (tipLife > 0.05f) {
            drawCircle(
              color = activeLaserColor.copy(alpha = tipLife * 0.55f),
              radius = 16f * tipLife + 4f,
              center = tip.position,
            )
            drawCircle(
              color = Color.White.copy(alpha = tipLife),
              radius = 6f * tipLife + 2f,
              center = tip.position,
            )
          }
        }
      }
    }

    // Minimalist Floating Presentation Control Pill
    Surface(
      shape = RoundedCornerShape(999.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
      tonalElevation = 6.dp,
      shadowElevation = 6.dp,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(bottom = 18.dp)
        .testTag("presentation_controls_pill"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (!isWhiteboard) {
          IconButton(
            onClick = onPreviousPage,
            enabled = pageNumberOneBased > 1,
            modifier = Modifier.size(48.dp),
          ) {
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous slide")
          }
          Text(
            text = "$pageNumberOneBased / $totalPages",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
          )
          IconButton(
            onClick = onNextPage,
            enabled = pageNumberOneBased < totalPages,
            modifier = Modifier.size(48.dp),
          ) {
            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next slide")
          }
        }

        // Toggle Laser Pointer on/off (allows panning when off)
        IconButton(
          onClick = { laserActive = !laserActive },
          modifier = Modifier
            .size(48.dp)
            .testTag("presentation_toggle_laser"),
        ) {
          Icon(
            Icons.Rounded.Flare,
            contentDescription = if (laserActive) "Disable laser pointer" else "Enable laser pointer",
            tint = if (laserActive) activeLaserColor else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        // Cycle laser color swatch
        Box(
          modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(activeLaserColor)
            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            .clickable { laserColorIndex = (laserColorIndex + 1) % laserColors.size }
            .testTag("presentation_cycle_laser_color"),
        )

        // Exit presentation button
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onExitPresentation)
            .testTag("exit_presentation_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              Icons.Rounded.Close,
              contentDescription = "Exit presentation",
              tint = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = "Exit",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onErrorContainer,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }
    }
  }
}
