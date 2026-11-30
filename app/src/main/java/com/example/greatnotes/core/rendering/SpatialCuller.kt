package com.example.greatnotes.core.rendering

import com.example.greatnotes.core.handwriting.StrokeGeometry
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.HyperlinkObject
import com.example.greatnotes.core.model.ImageObject
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.TapeStripObject
import com.example.greatnotes.core.model.TextBoxObject

/**
 * Pure-Kotlin spatial frustum culler used by [CanvasObjectRenderer] and [GreatnotesCanvasView]
 * so dense notebooks and Infinite Whiteboards only draw strokes and objects that intersect
 * the visible page-space viewport.
 */
object SpatialCuller {

  fun intersectsViewport(itemBounds: CanvasRect, viewport: CanvasRect?, paddingPt: Float = 8f): Boolean {
    if (viewport == null) return true
    return itemBounds.right + paddingPt >= viewport.left &&
      itemBounds.left - paddingPt <= viewport.right &&
      itemBounds.bottom + paddingPt >= viewport.top &&
      itemBounds.top - paddingPt <= viewport.bottom
  }

  fun strokeVisible(stroke: InkStroke, viewport: CanvasRect?): Boolean {
    if (viewport == null) return true
    val bounds = StrokeGeometry.strokeBounds(stroke) ?: return false
    return intersectsViewport(bounds, viewport, paddingPt = stroke.baseWidthPt * 2f + 8f)
  }

  fun shapeVisible(shape: ShapeObject, viewport: CanvasRect?): Boolean {
    if (viewport == null) return true
    return intersectsViewport(
      StrokeGeometry.shapeBounds(shape),
      viewport,
      paddingPt = shape.strokeWidthPt * 2f + 12f,
    )
  }

  fun imageVisible(image: ImageObject, viewport: CanvasRect?): Boolean {
    if (viewport == null) return true
    val pad = if (image.rotationDeg != 0f) maxOf(image.width, image.height) * 0.5f else 8f
    return intersectsViewport(StrokeGeometry.imageBounds(image), viewport, paddingPt = pad)
  }

  fun textBoxVisible(box: TextBoxObject, viewport: CanvasRect?): Boolean {
    if (viewport == null) return true
    val pad = if (box.rotationDeg != 0f) maxOf(box.width, box.height) * 0.5f else 8f
    return intersectsViewport(StrokeGeometry.textBoxBounds(box), viewport, paddingPt = pad)
  }

  fun hyperlinkVisible(link: HyperlinkObject, viewport: CanvasRect?): Boolean {
    if (viewport == null) return true
    return intersectsViewport(StrokeGeometry.hyperlinkBounds(link), viewport, paddingPt = 8f)
  }

  fun tapeVisible(tape: TapeStripObject, viewport: CanvasRect?): Boolean {
    if (viewport == null) return true
    return intersectsViewport(StrokeGeometry.tapeBounds(tape), viewport, paddingPt = 8f)
  }
}
