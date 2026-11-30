package com.example.greatnotes.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Original custom-designed vector iconography for Greatnotes tools.
 * Provides distinct, immediately legible silhouettes for Pencil, Eraser, and Laser Pointer.
 */
object GreatnotesIcons {

  /**
   * Redesigned drafting Pencil icon: sharpened hexagonal wooden body, distinct wood cone,
   * graphite tip, and ferrule band — visually distinct from the Pen icon.
   */
  val Pencil: ImageVector by lazy {
    ImageVector.Builder(
      name = "GreatnotesPencil",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    ).apply {
      // Main slanted hexagonal pencil outline
      path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.9f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      ) {
        moveTo(4.2f, 19.8f)
        lineTo(5.6f, 14.3f)
        lineTo(16.1f, 3.8f)
        curveTo(16.9f, 3.0f, 18.2f, 3.0f, 19.0f, 3.8f)
        lineTo(20.2f, 5.0f)
        curveTo(21.0f, 5.8f, 21.0f, 7.1f, 20.2f, 7.9f)
        lineTo(9.7f, 18.4f)
        close()
      }
      // Ferrule separator near eraser cap
      path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
      ) {
        moveTo(14.3f, 5.6f)
        lineTo(18.4f, 9.7f)
      }
      // Wood cone taper line
      path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.7f,
        strokeLineCap = StrokeCap.Round,
      ) {
        moveTo(5.8f, 14.2f)
        lineTo(9.8f, 18.2f)
      }
      // Center barrel facet ridge
      path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.4f,
        strokeLineCap = StrokeCap.Round,
      ) {
        moveTo(7.8f, 16.2f)
        lineTo(16.3f, 7.7f)
      }
      // Solid graphite tip
      path(
        fill = SolidColor(Color.Black),
        pathFillType = PathFillType.NonZero,
      ) {
        moveTo(4.2f, 19.8f)
        lineTo(5.1f, 16.6f)
        lineTo(7.4f, 18.9f)
        close()
      }
    }.build()
  }

  /**
   * Redesigned block Eraser icon: angled dual-zone studio eraser with protective sleeve
   * and ground erase line — clearly recognizable as an eraser rather than a wand.
   */
  val Eraser: ImageVector by lazy {
    ImageVector.Builder(
      name = "GreatnotesEraser",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    ).apply {
      // Filled upper sleeve portion for crisp dual-tone recognition
      path(
        fill = SolidColor(Color.Black),
        fillAlpha = 0.24f,
      ) {
        moveTo(10.0f, 10.1f)
        lineTo(14.8f, 5.3f)
        curveTo(15.6f, 4.5f, 16.9f, 4.5f, 17.7f, 5.3f)
        lineTo(20.7f, 8.3f)
        curveTo(21.5f, 9.1f, 21.5f, 10.4f, 20.7f, 11.2f)
        lineTo(15.9f, 16.0f)
        close()
      }
      // Outer angled block eraser silhouette
      path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.95f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      ) {
        moveTo(6.9f, 19.2f)
        lineTo(3.6f, 15.9f)
        curveTo(2.8f, 15.1f, 2.8f, 13.8f, 3.6f, 13.0f)
        lineTo(13.3f, 3.3f)
        curveTo(14.1f, 2.5f, 15.4f, 2.5f, 16.2f, 3.3f)
        lineTo(20.7f, 7.8f)
        curveTo(21.5f, 8.6f, 21.5f, 9.9f, 20.7f, 10.7f)
        lineTo(12.2f, 19.2f)
        close()
      }
      // Sleeve divider band across body
      path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.85f,
        strokeLineCap = StrokeCap.Round,
      ) {
        moveTo(9.1f, 7.5f)
        lineTo(16.5f, 14.9f)
      }
      // Surface erase baseline
      path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.95f,
        strokeLineCap = StrokeCap.Round,
      ) {
        moveTo(12.2f, 19.2f)
        lineTo(20.8f, 19.2f)
      }
    }.build()
  }

  /**
   * Laser Pointer icon: precision pointer emitter with glowing target star rays.
   */
  val LaserPointer: ImageVector by lazy {
    ImageVector.Builder(
      name = "GreatnotesLaserPointer",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    ).apply {
      // Emitter wand body
      path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2.1f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      ) {
        moveTo(4.0f, 20.0f)
        lineTo(13.2f, 10.8f)
      }
      // Glowing laser beam dot
      path(
        fill = SolidColor(Color.Black),
      ) {
        moveTo(17.0f, 7.0f)
        moveToRelative(-2.2f, 0f)
        arcToRelative(2.2f, 2.2f, 0f, true, true, 4.4f, 0f)
        arcToRelative(2.2f, 2.2f, 0f, true, true, -4.4f, 0f)
      }
      // Radial flare rays around beam tip
      path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.75f,
        strokeLineCap = StrokeCap.Round,
      ) {
        moveTo(17.0f, 2.5f)
        lineTo(17.0f, 3.8f)
        moveTo(21.5f, 7.0f)
        lineTo(20.2f, 7.0f)
        moveTo(20.3f, 3.7f)
        lineTo(19.3f, 4.7f)
        moveTo(13.7f, 3.7f)
        lineTo(14.7f, 4.7f)
        moveTo(20.3f, 10.3f)
        lineTo(19.3f, 9.3f)
      }
    }.build()
  }
}
