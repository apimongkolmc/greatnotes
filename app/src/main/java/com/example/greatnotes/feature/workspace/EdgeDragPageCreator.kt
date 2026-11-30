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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.zIndex
import com.example.greatnotes.core.model.EdgeDragDirection
import com.example.greatnotes.core.model.PageNavigationDirection
import kotlin.math.abs

/**
 * Pure-Kotlin gesture math for Section 4.1 edge-drag page creation:
 * - Drag RIGHT -> create page to the right
 * - Drag DOWN -> create page below
 */
object EdgeDragMath {
  const val DEFAULT_THRESHOLD_DP = 88f

  fun computeProgress(dragPx: Float, thresholdPx: Float): Float {
    if (thresholdPx <= 0f) return 0f
    return (abs(dragPx) / thresholdPx).coerceIn(0f, 1.25f)
  }

  fun shouldCommit(progress: Float): Boolean = progress >= 1.0f

  fun canCreatePageAtBoundary(
    activePageIndex: Int,
    totalPageCount: Int,
    isReadOnly: Boolean = false,
    isInfiniteCanvas: Boolean = false,
  ): Boolean {
    if (isReadOnly || isInfiniteCanvas || totalPageCount <= 0) return false
    return activePageIndex == totalPageCount - 1
  }
}

/**
 * Subtle Right-edge and Bottom-edge drag handles allowing one-gesture page creation at the
 * document's final boundary without interfering with canvas writing, scrolling between existing
 * pages, lasso, erasing, or zooming.
 * - Only active when on the final page of the document (`isAtDocumentEndBoundary == true`).
 * - Dragging on the right edge previews & creates a page to the right.
 * - Dragging on the bottom edge previews & creates a page below.
 */
@Composable
fun BoxScope.EdgeDragPageHandles(
  enabled: Boolean,
  onProgressChanged: (EdgeDragDirection, Float) -> Unit,
  onCommitCreate: (EdgeDragDirection) -> Unit,
  activePageIndex: Int = 0,
  totalPageCount: Int = 1,
  pageNavigationDirection: PageNavigationDirection = PageNavigationDirection.HORIZONTAL,
) {
  if (!enabled) return
  val density = LocalDensity.current
  val thresholdPx = with(density) { EdgeDragMath.DEFAULT_THRESHOLD_DP.dp.toPx() }
  val deadZonePx = with(density) { 14.dp.toPx() }

  if (pageNavigationDirection == PageNavigationDirection.HORIZONTAL) {
    // Right-edge drag zone -> Create page to the right (only on final page when configured HORIZONTAL)
    var rightDragAccum by remember(activePageIndex, totalPageCount) { mutableFloatStateOf(0f) }
    var rightCommittedInGesture by remember(activePageIndex, totalPageCount) { androidx.compose.runtime.mutableStateOf(false) }
    Box(
      contentAlignment = Alignment.CenterEnd,
      modifier = Modifier
        .align(Alignment.CenterEnd)
        .zIndex(2f)
        .width(24.dp)
        .height(124.dp)
        .semantics { contentDescription = "Swipe right edge to create a new page" }
        .testTag("edge_drag_right_zone")
        .pointerInput(enabled, activePageIndex, totalPageCount, pageNavigationDirection) {
          detectHorizontalDragGestures(
            onDragStart = {
              rightDragAccum = 0f
              rightCommittedInGesture = false
            },
            onHorizontalDrag = { change, dragAmount ->
              change.consume()
              rightDragAccum += dragAmount
              val effectiveDrag = (abs(rightDragAccum) - deadZonePx).coerceAtLeast(0f)
              val progress = EdgeDragMath.computeProgress(effectiveDrag, thresholdPx)
              onProgressChanged(EdgeDragDirection.RIGHT, progress)
            },
            onDragEnd = {
              val effectiveDrag = (abs(rightDragAccum) - deadZonePx).coerceAtLeast(0f)
              val progress = EdgeDragMath.computeProgress(effectiveDrag, thresholdPx)
              rightDragAccum = 0f
              onProgressChanged(EdgeDragDirection.NONE, 0f)
              if (!rightCommittedInGesture && EdgeDragMath.shouldCommit(progress)) {
                rightCommittedInGesture = true
                onCommitCreate(EdgeDragDirection.RIGHT)
              }
            },
            onDragCancel = {
              rightDragAccum = 0f
              rightCommittedInGesture = false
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
          .width(18.dp)
          .height(58.dp),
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
  } else {
    // Bottom-edge drag zone -> Create page below (only on final page when configured VERTICAL)
    var downDragAccum by remember(activePageIndex, totalPageCount) { mutableFloatStateOf(0f) }
    var downCommittedInGesture by remember(activePageIndex, totalPageCount) { androidx.compose.runtime.mutableStateOf(false) }
    Box(
      contentAlignment = Alignment.BottomCenter,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .zIndex(2f)
        .navigationBarsPadding()
        .width(124.dp)
        .height(24.dp)
        .semantics { contentDescription = "Swipe bottom edge to create a new page below" }
        .testTag("edge_drag_bottom_zone")
        .pointerInput(enabled, activePageIndex, totalPageCount, pageNavigationDirection) {
          detectVerticalDragGestures(
            onDragStart = {
              downDragAccum = 0f
              downCommittedInGesture = false
            },
            onVerticalDrag = { change, dragAmount ->
              change.consume()
              downDragAccum += dragAmount
              val effectiveDrag = (abs(downDragAccum) - deadZonePx).coerceAtLeast(0f)
              val progress = EdgeDragMath.computeProgress(effectiveDrag, thresholdPx)
              onProgressChanged(EdgeDragDirection.DOWN, progress)
            },
            onDragEnd = {
              val effectiveDrag = (abs(downDragAccum) - deadZonePx).coerceAtLeast(0f)
              val progress = EdgeDragMath.computeProgress(effectiveDrag, thresholdPx)
              downDragAccum = 0f
              onProgressChanged(EdgeDragDirection.NONE, 0f)
              if (!downCommittedInGesture && EdgeDragMath.shouldCommit(progress)) {
                downCommittedInGesture = true
                onCommitCreate(EdgeDragDirection.DOWN)
              }
            },
            onDragCancel = {
              downDragAccum = 0f
              downCommittedInGesture = false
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
          .width(58.dp)
          .height(18.dp),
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
            text = if (readyToCommit) "Release your fingers\nto add Page $nextPageNumber" else "Swipe right for\nPage $nextPageNumber",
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
              text = if (readyToCommit) "Release your fingers to add Page $nextPageNumber" else "Swipe down for Page $nextPageNumber",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = if (readyToCommit) {
                MaterialTheme.colorScheme.onPrimaryContainer
              } else {
                MaterialTheme.colorScheme.onSurface
              },
            )
            Text(
              text = if (readyToCommit) "New page ready below" else "Keep swiping to add page below",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
