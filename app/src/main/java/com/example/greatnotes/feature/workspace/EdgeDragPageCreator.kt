package com.example.greatnotes.feature.workspace

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.model.EdgeDragDirection
import kotlin.math.abs

/**
 * Pure-Kotlin gesture math for Section 4.1 edge-drag page creation:
 * - Drag RIGHT -> create page to the right
 * - Drag DOWN -> create page below
 */
object EdgeDragMath {
  const val DEFAULT_THRESHOLD_DP = 76f

  fun computeProgress(dragPx: Float, thresholdPx: Float): Float {
    if (thresholdPx <= 0f) return 0f
    return (abs(dragPx) / thresholdPx).coerceIn(0f, 1.25f)
  }

  fun shouldCommit(progress: Float): Boolean = progress >= 1.0f
}

/**
 * Subtle Right-edge and Bottom-edge drag handles allowing one-gesture page creation without
 * interfering with canvas writing, lasso, erasing, or zooming.
 * - Dragging on the right edge (drag RIGHT or pull across) previews & creates a page to the right.
 * - Dragging on the bottom edge (drag DOWN or pull across) previews & creates a page below.
 */
@Composable
fun BoxScope.EdgeDragPageHandles(
  enabled: Boolean,
  onProgressChanged: (EdgeDragDirection, Float) -> Unit,
  onCommitCreate: (EdgeDragDirection) -> Unit,
) {
  if (!enabled) return
  val thresholdPx = with(LocalDensity.current) { EdgeDragMath.DEFAULT_THRESHOLD_DP.dp.toPx() }

  // Right-edge drag zone -> Create page to the right
  var rightDragAccum by remember { mutableFloatStateOf(0f) }
  Box(
    contentAlignment = Alignment.CenterEnd,
    modifier = Modifier
      .align(Alignment.CenterEnd)
      .width(28.dp)
      .height(140.dp)
      .semantics { contentDescription = "Drag right edge to create a new page to the right" }
      .testTag("edge_drag_right_zone")
      .pointerInput(enabled) {
        detectHorizontalDragGestures(
          onDragStart = { rightDragAccum = 0f },
          onHorizontalDrag = { change, dragAmount ->
            change.consume()
            rightDragAccum += dragAmount
            val progress = EdgeDragMath.computeProgress(rightDragAccum, thresholdPx)
            onProgressChanged(EdgeDragDirection.RIGHT, progress)
          },
          onDragEnd = {
            val progress = EdgeDragMath.computeProgress(rightDragAccum, thresholdPx)
            rightDragAccum = 0f
            onProgressChanged(EdgeDragDirection.NONE, 0f)
            if (EdgeDragMath.shouldCommit(progress)) {
              onCommitCreate(EdgeDragDirection.RIGHT)
            }
          },
          onDragCancel = {
            rightDragAccum = 0f
            onProgressChanged(EdgeDragDirection.NONE, 0f)
          },
        )
      },
  ) {
    Surface(
      shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp),
      color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
      modifier = Modifier
        .width(20.dp)
        .height(64.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.size(14.dp),
        )
      }
    }
  }

  // Bottom-edge drag zone -> Create page below
  var downDragAccum by remember { mutableFloatStateOf(0f) }
  Box(
    contentAlignment = Alignment.BottomCenter,
    modifier = Modifier
      .align(Alignment.BottomCenter)
      .width(140.dp)
      .height(28.dp)
      .semantics { contentDescription = "Drag bottom edge to create a new page below" }
      .testTag("edge_drag_bottom_zone")
      .pointerInput(enabled) {
        detectVerticalDragGestures(
          onDragStart = { downDragAccum = 0f },
          onVerticalDrag = { change, dragAmount ->
            change.consume()
            downDragAccum += dragAmount
            val progress = EdgeDragMath.computeProgress(downDragAccum, thresholdPx)
            onProgressChanged(EdgeDragDirection.DOWN, progress)
          },
          onDragEnd = {
            val progress = EdgeDragMath.computeProgress(downDragAccum, thresholdPx)
            downDragAccum = 0f
            onProgressChanged(EdgeDragDirection.NONE, 0f)
            if (EdgeDragMath.shouldCommit(progress)) {
              onCommitCreate(EdgeDragDirection.DOWN)
            }
          },
          onDragCancel = {
            downDragAccum = 0f
            onProgressChanged(EdgeDragDirection.NONE, 0f)
          },
        )
      },
  ) {
    Surface(
      shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
      color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
      modifier = Modifier
        .width(64.dp)
        .height(20.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.size(14.dp),
        )
      }
    }
  }
}

/**
 * Live visual New Page Preview displayed while dragging RIGHT or DOWN to create a page.
 */
@Composable
fun BoxScope.EdgeDragNewPagePreview(
  direction: EdgeDragDirection,
  progress: Float,
  nextPageNumber: Int,
  modifier: Modifier = Modifier,
) {
  val visible = direction != EdgeDragDirection.NONE && progress > 0.05f
  val readyToCommit = EdgeDragMath.shouldCommit(progress)
  val alignment = when (direction) {
    EdgeDragDirection.RIGHT -> Alignment.CenterEnd
    EdgeDragDirection.DOWN -> Alignment.BottomCenter
    EdgeDragDirection.NONE -> Alignment.Center
  }

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn() + scaleIn(initialScale = 0.88f),
    exit = fadeOut() + scaleOut(targetScale = 0.88f),
    modifier = modifier
      .align(alignment)
      .padding(20.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = if (readyToCommit) {
        MaterialTheme.colorScheme.primaryContainer
      } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
      },
      tonalElevation = 8.dp,
      shadowElevation = 10.dp,
      border = BorderStroke(
        width = if (readyToCommit) 2.dp else 1.dp,
        color = if (readyToCommit) {
          MaterialTheme.colorScheme.primary
        } else {
          MaterialTheme.colorScheme.outlineVariant
        },
      ),
      modifier = Modifier.testTag("edge_drag_page_preview"),
    ) {
      val contentPadding = if (direction == EdgeDragDirection.RIGHT) {
        Modifier
          .width(148.dp)
          .padding(horizontal = 16.dp, vertical = 22.dp)
      } else {
        Modifier
          .width(236.dp)
          .padding(horizontal = 18.dp, vertical = 14.dp)
      }

      if (direction == EdgeDragDirection.RIGHT) {
        Column(
          modifier = contentPadding,
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Miniature paper preview sheet
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
              .width(62.dp)
              .height(82.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              if (readyToCommit) {
                Icon(
                  imageVector = Icons.Rounded.CheckCircle,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(28.dp),
                )
              } else {
                CircularProgressIndicator(
                  progress = { progress.coerceIn(0f, 1f) },
                  strokeWidth = 3.dp,
                  modifier = Modifier.size(28.dp),
                )
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(14.dp),
                )
              }
            }
          }

          Text(
            text = if (readyToCommit) "Release to add\nPage $nextPageNumber" else "Drag right for\nPage $nextPageNumber",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = if (readyToCommit) {
              MaterialTheme.colorScheme.onPrimaryContainer
            } else {
              MaterialTheme.colorScheme.onSurface
            },
          )
        }
      } else {
        Row(
          modifier = contentPadding,
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(42.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.surface),
          ) {
            if (readyToCommit) {
              Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
              )
            } else {
              CircularProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                strokeWidth = 3.dp,
                modifier = Modifier.size(34.dp),
              )
              Icon(
                imageVector = Icons.Rounded.ArrowDownward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
            }
          }

          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = if (readyToCommit) "Release to create Page $nextPageNumber" else "Drag down for Page $nextPageNumber",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = if (readyToCommit) {
                MaterialTheme.colorScheme.onPrimaryContainer
              } else {
                MaterialTheme.colorScheme.onSurface
              },
            )
            Text(
              text = "Inserts a new page below",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
