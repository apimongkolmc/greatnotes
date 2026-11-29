package com.example.greatnotes.feature.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.handwriting.StrokeGeometry
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.ViewportState
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Compact Material 3 Expressive Whiteboard Mini-Map HUD showing a scaled overview of
 * infinite-canvas content bounds, current viewport window, zoom percentage, and quick Fit / Origin controls.
 */
@Composable
fun WhiteboardMiniMapHud(
  payload: PageContentPayload,
  viewport: ViewportState,
  onFitContent: () -> Unit,
  onCenterOrigin: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val contentBounds = remember(payload) { StrokeGeometry.computeContentBounds(payload) }
  val objectRects = remember(payload) {
    buildList {
      payload.strokes.forEach { StrokeGeometry.strokeBounds(it)?.let(::add) }
      payload.shapes.forEach { add(StrokeGeometry.shapeBounds(it)) }
      payload.textBoxes.forEach { add(StrokeGeometry.textBoxBounds(it)) }
      payload.images.forEach { add(StrokeGeometry.imageBounds(it)) }
      payload.tapes.forEach { add(StrokeGeometry.tapeBounds(it)) }
    }
  }
  val primaryColor = MaterialTheme.colorScheme.primary
  val secondaryColor = MaterialTheme.colorScheme.secondary
  val outlineColor = MaterialTheme.colorScheme.outlineVariant

  Surface(
    modifier = modifier
      .width(176.dp)
      .testTag("whiteboard_minimap_hud"),
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
    border = BorderStroke(1.dp, outlineColor.copy(alpha = 0.65f)),
    tonalElevation = 3.dp,
    shadowElevation = 4.dp,
  ) {
    Column(
      modifier = Modifier.padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(74.dp),
      ) {
        val worldBounds = contentBounds?.let { b ->
          val pad = max(b.width, b.height).coerceAtLeast(360f) * 0.25f
          CanvasRect(
            left = min(b.left - pad, -240f),
            top = min(b.top - pad, -180f),
            right = max(b.right + pad, 240f),
            bottom = max(b.bottom + pad, 180f),
          )
        } ?: CanvasRect(-400f, -260f, 400f, 260f)

        val worldW = worldBounds.width.coerceAtLeast(100f)
        val worldH = worldBounds.height.coerceAtLeast(100f)
        val scale = min(size.width / worldW, size.height / worldH)
        val offsetX = (size.width - worldW * scale) * 0.5f - worldBounds.left * scale
        val offsetY = (size.height - worldH * scale) * 0.5f - worldBounds.top * scale

        fun mapX(wx: Float): Float = wx * scale + offsetX
        fun mapY(wy: Float): Float = wy * scale + offsetY

        // Origin crosshair on mini-map
        val ox = mapX(0f)
        val oy = mapY(0f)
        drawLine(outlineColor, Offset(ox - 5f, oy), Offset(ox + 5f, oy), strokeWidth = 1.2f)
        drawLine(outlineColor, Offset(ox, oy - 5f), Offset(ox, oy + 5f), strokeWidth = 1.2f)

        // Draw scaled object thumbnails
        objectRects.forEach { r ->
          val rx = mapX(r.left)
          val ry = mapY(r.top)
          val rw = (r.width * scale).coerceAtLeast(3f)
          val rh = (r.height * scale).coerceAtLeast(2.5f)
          drawRect(
            color = secondaryColor.copy(alpha = 0.72f),
            topLeft = Offset(rx, ry),
            size = Size(rw, rh),
          )
        }

        // Approximate viewport center indicator
        val approxVpW = 600f / viewport.scale.coerceAtLeast(0.15f)
        val approxVpH = 420f / viewport.scale.coerceAtLeast(0.15f)
        val vpLeft = (-viewport.offsetX / viewport.scale.coerceAtLeast(0.15f))
        val vpTop = (-viewport.offsetY / viewport.scale.coerceAtLeast(0.15f))
        val vx = mapX(vpLeft).coerceIn(1f, size.width - 10f)
        val vy = mapY(vpTop).coerceIn(1f, size.height - 10f)
        val vw = (approxVpW * scale).coerceIn(10f, size.width - vx)
        val vh = (approxVpH * scale).coerceIn(8f, size.height - vy)
        drawRect(
          color = primaryColor.copy(alpha = 0.16f),
          topLeft = Offset(vx, vy),
          size = Size(vw, vh),
        )
        drawRect(
          color = primaryColor,
          topLeft = Offset(vx, vy),
          size = Size(vw, vh),
          style = Stroke(width = 1.6f),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "${(viewport.scale * 100f).roundToInt()}%",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(start = 4.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
          IconButton(
            onClick = onFitContent,
            modifier = Modifier.size(40.dp).testTag("whiteboard_fit_content_button"),
          ) {
            Icon(
              Icons.Rounded.CenterFocusStrong,
              contentDescription = "Fit whiteboard content",
              modifier = Modifier.size(18.dp),
            )
          }
          IconButton(
            onClick = onCenterOrigin,
            modifier = Modifier.size(40.dp).testTag("whiteboard_center_origin_button"),
          ) {
            Icon(
              Icons.Rounded.MyLocation,
              contentDescription = "Center on origin",
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }
  }
}
