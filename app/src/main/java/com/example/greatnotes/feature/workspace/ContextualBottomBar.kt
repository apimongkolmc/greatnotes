package com.example.greatnotes.feature.workspace

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.WidthWide
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.model.ContextualBottomBarMode
import kotlin.math.roundToInt

/**
 * Section 5 Contextual Bottom Bar — hidden by default, auto-hides after inactivity.
 *
 * Mode 1 (Page Navigation Mode):
 *   [←] [Current Page] of [Total Pages] [→]       [Undo] [Redo]
 *
 * Mode 2 (Zoom Mode):
 *   [Zoom Out] [Zoom %] [Zoom In] [Fit] [Fit Width / 100%]       [Undo] [Redo]
 *
 * Rules:
 * - Undo and Redo ALWAYS remain pinned on the RIGHT.
 * - Page controls appear on the LEFT in navigation mode.
 * - Zoom controls appear on the LEFT in zoom mode.
 * - Every button press resets the auto-hide inactivity timer.
 */
@Composable
fun ContextualBottomBar(
  mode: ContextualBottomBarMode,
  isWhiteboard: Boolean,
  currentPageOneBased: Int,
  totalPages: Int,
  zoomScale: Float,
  canUndo: Boolean,
  canRedo: Boolean,
  isReadOnly: Boolean,
  onPrevPage: () -> Unit,
  onNextPage: () -> Unit,
  onZoomOut: () -> Unit,
  onZoomIn: () -> Unit,
  onZoomFit: () -> Unit,
  onZoomFitWidth: () -> Unit,
  onZoomReset100: () -> Unit,
  onUndo: () -> Unit,
  onRedo: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = mode != ContextualBottomBarMode.HIDDEN,
    enter = slideInVertically { it } + fadeIn(),
    exit = slideOutVertically { it } + fadeOut(),
    modifier = modifier
      .navigationBarsPadding()
      .padding(horizontal = 12.dp, vertical = 10.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(26.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
      tonalElevation = 6.dp,
      shadowElevation = 8.dp,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 640.dp)
        .testTag("contextual_bottom_bar"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        // LEFT SECTION: Contextual mode controls (scrollable on compact phones)
        Row(
          modifier = Modifier
            .weight(1f)
            .horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          when (mode) {
            ContextualBottomBarMode.PAGE_NAVIGATION -> {
              IconButton(
                onClick = onPrevPage,
                enabled = !isWhiteboard && currentPageOneBased > 1,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("prev_page_button"),
              ) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous page")
              }

              Text(
                text = if (isWhiteboard) {
                  "Whiteboard"
                } else if (totalPages <= 0) {
                  "0 of 0"
                } else {
                  "$currentPageOneBased of $totalPages"
                },
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                  .padding(horizontal = 6.dp)
                  .testTag("contextual_page_indicator"),
              )

              IconButton(
                onClick = onNextPage,
                enabled = !isWhiteboard && currentPageOneBased < totalPages,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("next_page_button"),
              ) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next page")
              }
            }

            ContextualBottomBarMode.ZOOM -> {
              val zoomPercent = (zoomScale * 100f).roundToInt().coerceIn(15, 600)

              IconButton(
                onClick = onZoomOut,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("zoom_out_button"),
              ) {
                Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out")
              }

              TextButton(
                onClick = onZoomReset100,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("zoom_percent_button"),
              ) {
                Text(
                  text = "$zoomPercent%",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.primary,
                )
              }

              IconButton(
                onClick = onZoomIn,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("zoom_in_button"),
              ) {
                Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in")
              }

              IconButton(
                onClick = onZoomFit,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("zoom_fit_button"),
              ) {
                Icon(Icons.Rounded.FitScreen, contentDescription = "Fit to screen")
              }

              if (!isWhiteboard) {
                IconButton(
                  onClick = onZoomFitWidth,
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("zoom_fit_width_button"),
                ) {
                  Icon(Icons.Rounded.WidthWide, contentDescription = "Fit to width")
                }
              }
            }

            ContextualBottomBarMode.HIDDEN -> Unit
          }
        }

        Spacer(modifier = Modifier.width(4.dp))

        // RIGHT SECTION: Undo & Redo ALWAYS pinned right
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          IconButton(
            onClick = onUndo,
            enabled = canUndo && !isReadOnly,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("workspace_undo_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.Undo,
              contentDescription = "Undo",
              modifier = Modifier.size(22.dp),
            )
          }
          IconButton(
            onClick = onRedo,
            enabled = canRedo && !isReadOnly,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("workspace_redo_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.Redo,
              contentDescription = "Redo",
              modifier = Modifier.size(22.dp),
            )
          }
        }
      }
    }
  }
}
