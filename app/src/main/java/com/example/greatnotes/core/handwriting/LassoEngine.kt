package com.example.greatnotes.core.handwriting

import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.ElementSnapshot
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.ShapeType
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs

/**
 * Freeform & rectangular selection + full multi-object transformations (move, resize, rotate,
 * copy, cut, paste, duplicate, delete, recolor, layer order, lock/unlock, and Elements snapshot/stamp)
 * across strokes, shapes, text boxes, images, and hyperlinks.
 */
object LassoEngine {

  fun selectFreeform(
    payload: PageContentPayload,
    lassoPolygon: List<Point2D>,
    filter: SelectionFilter,
  ): SelectionState {
    if (lassoPolygon.size < 3) return SelectionState()

    val selectedStrokes = mutableSetOf<String>()
    val selectedShapes = mutableSetOf<String>()
    val selectedText = mutableSetOf<String>()
    val selectedImages = mutableSetOf<String>()
    val selectedLinks = mutableSetOf<String>()

    if (filter.includeHandwriting) {
      for (stroke in payload.strokes) {
        if (stroke.points.isEmpty()) continue
        val insideCount = stroke.points.count { pt -> StrokeGeometry.pointInPolygon(pt.x, pt.y, lassoPolygon) }
        if (insideCount > 0 && insideCount >= (stroke.points.size * 0.35f).toInt().coerceAtLeast(1)) {
          selectedStrokes.add(stroke.id)
        }
      }
    }

    if (filter.includeShapes) {
      for (shape in payload.shapes) {
        val bounds = StrokeGeometry.shapeBounds(shape)
        if (StrokeGeometry.pointInPolygon(bounds.centerX, bounds.centerY, lassoPolygon)) {
          selectedShapes.add(shape.id)
        }
      }
    }

    if (filter.includeText) {
      for (box in payload.textBoxes) {
        val b = StrokeGeometry.textBoxBounds(box)
        if (StrokeGeometry.pointInPolygon(b.centerX, b.centerY, lassoPolygon)) {
          selectedText.add(box.id)
        }
      }
    }

    if (filter.includeImages) {
      for (img in payload.images) {
        val b = StrokeGeometry.imageBounds(img)
        if (StrokeGeometry.pointInPolygon(b.centerX, b.centerY, lassoPolygon)) {
          selectedImages.add(img.id)
        }
      }
    }

    if (filter.includeLinks) {
      for (link in payload.hyperlinks) {
        val b = StrokeGeometry.hyperlinkBounds(link)
        if (StrokeGeometry.pointInPolygon(b.centerX, b.centerY, lassoPolygon)) {
          selectedLinks.add(link.id)
        }
      }
    }

    return buildSelectionState(payload, selectedStrokes, selectedShapes, selectedText, selectedImages, selectedLinks)
  }

  fun selectRectangle(
    payload: PageContentPayload,
    rect: CanvasRect,
    filter: SelectionFilter,
  ): SelectionState {
    val selectedStrokes = mutableSetOf<String>()
    val selectedShapes = mutableSetOf<String>()
    val selectedText = mutableSetOf<String>()
    val selectedImages = mutableSetOf<String>()
    val selectedLinks = mutableSetOf<String>()

    if (filter.includeHandwriting) {
      for (stroke in payload.strokes) {
        val b = StrokeGeometry.strokeBounds(stroke) ?: continue
        if (StrokeGeometry.rectsIntersect(b, rect)) selectedStrokes.add(stroke.id)
      }
    }
    if (filter.includeShapes) {
      for (shape in payload.shapes) {
        if (StrokeGeometry.rectsIntersect(StrokeGeometry.shapeBounds(shape), rect)) selectedShapes.add(shape.id)
      }
    }
    if (filter.includeText) {
      for (box in payload.textBoxes) {
        if (StrokeGeometry.rectsIntersect(StrokeGeometry.textBoxBounds(box), rect)) selectedText.add(box.id)
      }
    }
    if (filter.includeImages) {
      for (img in payload.images) {
        if (StrokeGeometry.rectsIntersect(StrokeGeometry.imageBounds(img), rect)) selectedImages.add(img.id)
      }
    }
    if (filter.includeLinks) {
      for (link in payload.hyperlinks) {
        if (StrokeGeometry.rectsIntersect(StrokeGeometry.hyperlinkBounds(link), rect)) selectedLinks.add(link.id)
      }
    }

    return buildSelectionState(payload, selectedStrokes, selectedShapes, selectedText, selectedImages, selectedLinks)
  }

  /**
   * Selects the top-most object under a single tap point while respecting [filter].
   */
  fun selectAtPoint(
    payload: PageContentPayload,
    x: Float,
    y: Float,
    filter: SelectionFilter,
    tolerancePt: Float = 10f,
  ): SelectionState {
    if (filter.includeLinks) {
      val hit = payload.hyperlinks.lastOrNull {
        StrokeGeometry.rectHitTest(StrokeGeometry.hyperlinkBounds(it), x, y, tolerancePt)
      }
      if (hit != null) return buildSelectionState(payload, hyperlinkIds = setOf(hit.id))
    }
    if (filter.includeText) {
      val hit = payload.textBoxes.lastOrNull {
        StrokeGeometry.rotatedRectHitTest(StrokeGeometry.textBoxBounds(it), it.rotationDeg, x, y, tolerancePt)
      }
      if (hit != null) return buildSelectionState(payload, textBoxIds = setOf(hit.id))
    }
    if (filter.includeImages) {
      val hit = payload.images.lastOrNull {
        StrokeGeometry.rotatedRectHitTest(StrokeGeometry.imageBounds(it), it.rotationDeg, x, y, tolerancePt)
      }
      if (hit != null) return buildSelectionState(payload, imageIds = setOf(hit.id))
    }
    if (filter.includeShapes) {
      val hit = payload.shapes.lastOrNull { StrokeGeometry.shapeHitTest(it, x, y, tolerancePt) }
      if (hit != null) return buildSelectionState(payload, shapeIds = setOf(hit.id))
    }
    if (filter.includeHandwriting) {
      val hit = payload.strokes.lastOrNull { stroke ->
        EraserEngine.strokeIntersectsCircle(stroke, x, y, tolerancePt + stroke.baseWidthPt * 0.5f)
      }
      if (hit != null) return buildSelectionState(payload, strokeIds = setOf(hit.id))
    }
    return SelectionState()
  }

  fun buildSelectionState(
    payload: PageContentPayload,
    strokeIds: Set<String> = emptySet(),
    shapeIds: Set<String> = emptySet(),
    textBoxIds: Set<String> = emptySet(),
    imageIds: Set<String> = emptySet(),
    hyperlinkIds: Set<String> = emptySet(),
  ): SelectionState {
    val rects = mutableListOf<CanvasRect>()
    payload.strokes.filter { it.id in strokeIds }.forEach { s -> StrokeGeometry.strokeBounds(s)?.let { rects.add(it) } }
    payload.shapes.filter { it.id in shapeIds }.forEach { sh -> rects.add(StrokeGeometry.shapeBounds(sh)) }
    payload.textBoxes.filter { it.id in textBoxIds }.forEach { tb -> rects.add(StrokeGeometry.textBoxBounds(tb)) }
    payload.images.filter { it.id in imageIds }.forEach { im -> rects.add(StrokeGeometry.imageBounds(im)) }
    payload.hyperlinks.filter { it.id in hyperlinkIds }.forEach { lk -> rects.add(StrokeGeometry.hyperlinkBounds(lk)) }
    return SelectionState(
      strokeIds = strokeIds,
      shapeIds = shapeIds,
      textBoxIds = textBoxIds,
      imageIds = imageIds,
      hyperlinkIds = hyperlinkIds,
      bounds = StrokeGeometry.unionBounds(rects),
    )
  }

  fun translateSelection(
    payload: PageContentPayload,
    selection: SelectionState,
    dx: Float,
    dy: Float,
  ): PageContentPayload {
    if (selection.isEmpty) return payload
    return payload.copy(
      strokes = payload.strokes.map { s ->
        if (s.id in selection.strokeIds && !s.isLocked) {
          s.copy(points = s.points.map { p -> p.copy(x = p.x + dx, y = p.y + dy) })
        } else s
      },
      shapes = payload.shapes.map { sh ->
        if (sh.id in selection.shapeIds && !sh.isLocked) {
          sh.copy(
            startX = sh.startX + dx,
            startY = sh.startY + dy,
            endX = sh.endX + dx,
            endY = sh.endY + dy,
            vertices = sh.vertices.map { v -> Point2D(v.x + dx, v.y + dy) },
          )
        } else sh
      },
      textBoxes = payload.textBoxes.map { tb ->
        if (tb.id in selection.textBoxIds && !tb.isLocked) tb.copy(x = tb.x + dx, y = tb.y + dy) else tb
      },
      images = payload.images.map { im ->
        if (im.id in selection.imageIds && !im.isLocked) im.copy(x = im.x + dx, y = im.y + dy) else im
      },
      hyperlinks = payload.hyperlinks.map { lk ->
        if (lk.id in selection.hyperlinkIds && !lk.isLocked) lk.copy(x = lk.x + dx, y = lk.y + dy) else lk
      },
      updatedAtMs = System.currentTimeMillis(),
    )
  }

  fun scaleSelection(
    payload: PageContentPayload,
    selection: SelectionState,
    scaleX: Float,
    scaleY: Float,
    pivotX: Float,
    pivotY: Float,
  ): PageContentPayload {
    if (selection.isEmpty) return payload
    val sx = scaleX.coerceIn(0.2f, 5f)
    val sy = scaleY.coerceIn(0.2f, 5f)
    val avgScale = (sx + sy) * 0.5f

    return payload.copy(
      strokes = payload.strokes.map { s ->
        if (s.id in selection.strokeIds && !s.isLocked) {
          s.copy(
            baseWidthPt = (s.baseWidthPt * avgScale).coerceIn(0.8f, 48f),
            points = s.points.map { p ->
              p.copy(x = pivotX + (p.x - pivotX) * sx, y = pivotY + (p.y - pivotY) * sy)
            },
          )
        } else s
      },
      shapes = payload.shapes.map { sh ->
        if (sh.id in selection.shapeIds && !sh.isLocked) {
          sh.copy(
            startX = pivotX + (sh.startX - pivotX) * sx,
            startY = pivotY + (sh.startY - pivotY) * sy,
            endX = pivotX + (sh.endX - pivotX) * sx,
            endY = pivotY + (sh.endY - pivotY) * sy,
            vertices = sh.vertices.map { v -> Point2D(pivotX + (v.x - pivotX) * sx, pivotY + (v.y - pivotY) * sy) },
          )
        } else sh
      },
      textBoxes = payload.textBoxes.map { tb ->
        if (tb.id in selection.textBoxIds && !tb.isLocked) {
          tb.copy(
            x = pivotX + (tb.x - pivotX) * sx,
            y = pivotY + (tb.y - pivotY) * sy,
            width = (tb.width * sx).coerceAtLeast(48f),
            height = (tb.height * sy).coerceAtLeast(28f),
          )
        } else tb
      },
      images = payload.images.map { im ->
        if (im.id in selection.imageIds && !im.isLocked) {
          im.copy(
            x = pivotX + (im.x - pivotX) * sx,
            y = pivotY + (im.y - pivotY) * sy,
            width = (im.width * sx).coerceAtLeast(36f),
            height = (im.height * sy).coerceAtLeast(36f),
          )
        } else im
      },
      hyperlinks = payload.hyperlinks.map { lk ->
        if (lk.id in selection.hyperlinkIds && !lk.isLocked) {
          lk.copy(
            x = pivotX + (lk.x - pivotX) * sx,
            y = pivotY + (lk.y - pivotY) * sy,
            width = (lk.width * sx).coerceAtLeast(64f),
            height = (lk.height * sy).coerceAtLeast(24f),
          )
        } else lk
      },
      updatedAtMs = System.currentTimeMillis(),
    )
  }

  fun rotateSelection(
    payload: PageContentPayload,
    selection: SelectionState,
    deltaDegrees: Float,
    pivotX: Float,
    pivotY: Float,
  ): PageContentPayload {
    if (selection.isEmpty) return payload
    val rad = deltaDegrees * PI / 180.0
    return payload.copy(
      strokes = payload.strokes.map { s ->
        if (s.id in selection.strokeIds && !s.isLocked) {
          s.copy(
            points = s.points.map { p ->
              val rot = StrokeGeometry.rotatePoint(p.x, p.y, pivotX, pivotY, rad)
              p.copy(x = rot.x, y = rot.y)
            },
          )
        } else s
      },
      shapes = payload.shapes.map { sh ->
        if (sh.id in selection.shapeIds && !sh.isLocked) {
          if (sh.vertices.isNotEmpty()) {
            val rotatedVerts = sh.vertices.map { v -> StrokeGeometry.rotatePoint(v.x, v.y, pivotX, pivotY, rad) }
            sh.copy(
              vertices = rotatedVerts,
              startX = rotatedVerts.minOf { it.x },
              startY = rotatedVerts.minOf { it.y },
              endX = rotatedVerts.maxOf { it.x },
              endY = rotatedVerts.maxOf { it.y },
            )
          } else if (sh.type == ShapeType.LINE || sh.type == ShapeType.ARROW) {
            val p1 = StrokeGeometry.rotatePoint(sh.startX, sh.startY, pivotX, pivotY, rad)
            val p2 = StrokeGeometry.rotatePoint(sh.endX, sh.endY, pivotX, pivotY, rad)
            sh.copy(
              startX = p1.x,
              startY = p1.y,
              endX = p2.x,
              endY = p2.y,
            )
          } else {
            val halfW = abs(sh.endX - sh.startX) * 0.5f
            val halfH = abs(sh.endY - sh.startY) * 0.5f
            val oldCx = (sh.startX + sh.endX) * 0.5f
            val oldCy = (sh.startY + sh.endY) * 0.5f
            val newCenter = StrokeGeometry.rotatePoint(oldCx, oldCy, pivotX, pivotY, rad)
            sh.copy(
              startX = newCenter.x - halfW,
              startY = newCenter.y - halfH,
              endX = newCenter.x + halfW,
              endY = newCenter.y + halfH,
              rotationDeg = (sh.rotationDeg + deltaDegrees) % 360f,
            )
          }
        } else sh
      },
      textBoxes = payload.textBoxes.map { tb ->
        if (tb.id in selection.textBoxIds && !tb.isLocked) {
          val c = StrokeGeometry.rotatePoint(tb.x + tb.width * 0.5f, tb.y + tb.height * 0.5f, pivotX, pivotY, rad)
          tb.copy(
            x = c.x - tb.width * 0.5f,
            y = c.y - tb.height * 0.5f,
            rotationDeg = (tb.rotationDeg + deltaDegrees) % 360f,
          )
        } else tb
      },
      images = payload.images.map { im ->
        if (im.id in selection.imageIds && !im.isLocked) {
          val c = StrokeGeometry.rotatePoint(im.x + im.width * 0.5f, im.y + im.height * 0.5f, pivotX, pivotY, rad)
          im.copy(
            x = c.x - im.width * 0.5f,
            y = c.y - im.height * 0.5f,
            rotationDeg = (im.rotationDeg + deltaDegrees) % 360f,
          )
        } else im
      },
      updatedAtMs = System.currentTimeMillis(),
    )
  }

  fun extractClipboard(payload: PageContentPayload, selection: SelectionState): ClipboardPayload {
    return ClipboardPayload(
      strokes = payload.strokes.filter { it.id in selection.strokeIds },
      shapes = payload.shapes.filter { it.id in selection.shapeIds },
      textBoxes = payload.textBoxes.filter { it.id in selection.textBoxIds },
      images = payload.images.filter { it.id in selection.imageIds },
      hyperlinks = payload.hyperlinks.filter { it.id in selection.hyperlinkIds },
    )
  }

  fun pasteClipboard(
    payload: PageContentPayload,
    clipboard: ClipboardPayload,
    offsetPt: Float = 24f,
  ): Pair<PageContentPayload, SelectionState> {
    if (clipboard.isEmpty) return payload to SelectionState()
    var nextZ = maxZIndex(payload) + 1

    val newStrokes = clipboard.strokes.map { s ->
      s.copy(
        id = UUID.randomUUID().toString(),
        isLocked = false,
        zIndex = nextZ++,
        points = s.points.map { p -> p.copy(x = p.x + offsetPt, y = p.y + offsetPt) },
      )
    }
    val newShapes = clipboard.shapes.map { sh ->
      sh.copy(
        id = UUID.randomUUID().toString(),
        isLocked = false,
        zIndex = nextZ++,
        startX = sh.startX + offsetPt,
        startY = sh.startY + offsetPt,
        endX = sh.endX + offsetPt,
        endY = sh.endY + offsetPt,
        vertices = sh.vertices.map { v -> Point2D(v.x + offsetPt, v.y + offsetPt) },
      )
    }
    val newText = clipboard.textBoxes.map { tb ->
      tb.copy(id = UUID.randomUUID().toString(), isLocked = false, zIndex = nextZ++, x = tb.x + offsetPt, y = tb.y + offsetPt)
    }
    val newImages = clipboard.images.map { im ->
      im.copy(id = UUID.randomUUID().toString(), isLocked = false, zIndex = nextZ++, x = im.x + offsetPt, y = im.y + offsetPt)
    }
    val newLinks = clipboard.hyperlinks.map { lk ->
      lk.copy(id = UUID.randomUUID().toString(), isLocked = false, zIndex = nextZ++, x = lk.x + offsetPt, y = lk.y + offsetPt)
    }

    val updated = payload.copy(
      strokes = payload.strokes + newStrokes,
      shapes = payload.shapes + newShapes,
      textBoxes = payload.textBoxes + newText,
      images = payload.images + newImages,
      hyperlinks = payload.hyperlinks + newLinks,
      updatedAtMs = System.currentTimeMillis(),
    )
    val sel = buildSelectionState(
      payload = updated,
      strokeIds = newStrokes.map { it.id }.toSet(),
      shapeIds = newShapes.map { it.id }.toSet(),
      textBoxIds = newText.map { it.id }.toSet(),
      imageIds = newImages.map { it.id }.toSet(),
      hyperlinkIds = newLinks.map { it.id }.toSet(),
    )
    return updated to sel
  }

  /**
   * Normalizes the selected items around (0, 0) for saving as a reusable Element / Sticker.
   */
  fun toElementSnapshot(payload: PageContentPayload, selection: SelectionState): ElementSnapshot? {
    val bounds = selection.bounds ?: return null
    val cx = bounds.centerX
    val cy = bounds.centerY
    val clip = extractClipboard(payload, selection)
    return ElementSnapshot(
      strokes = clip.strokes.map { s -> s.copy(points = s.points.map { p -> p.copy(x = p.x - cx, y = p.y - cy) }) },
      shapes = clip.shapes.map { sh ->
        sh.copy(
          startX = sh.startX - cx,
          startY = sh.startY - cy,
          endX = sh.endX - cx,
          endY = sh.endY - cy,
          vertices = sh.vertices.map { v -> Point2D(v.x - cx, v.y - cy) },
        )
      },
      textBoxes = clip.textBoxes.map { tb -> tb.copy(x = tb.x - cx, y = tb.y - cy) },
      images = clip.images.map { im -> im.copy(x = im.x - cx, y = im.y - cy) },
    )
  }

  /**
   * Stamps a saved [ElementSnapshot] centered at ([targetCenterX], [targetCenterY]) on the page.
   */
  fun stampElementSnapshot(
    payload: PageContentPayload,
    snapshot: ElementSnapshot,
    targetCenterX: Float,
    targetCenterY: Float,
  ): Pair<PageContentPayload, SelectionState> {
    var nextZ = maxZIndex(payload) + 1
    val newStrokes = snapshot.strokes.map { s ->
      s.copy(
        id = UUID.randomUUID().toString(),
        isLocked = false,
        zIndex = nextZ++,
        points = s.points.map { p -> p.copy(x = p.x + targetCenterX, y = p.y + targetCenterY) },
      )
    }
    val newShapes = snapshot.shapes.map { sh ->
      sh.copy(
        id = UUID.randomUUID().toString(),
        isLocked = false,
        zIndex = nextZ++,
        startX = sh.startX + targetCenterX,
        startY = sh.startY + targetCenterY,
        endX = sh.endX + targetCenterX,
        endY = sh.endY + targetCenterY,
        vertices = sh.vertices.map { v -> Point2D(v.x + targetCenterX, v.y + targetCenterY) },
      )
    }
    val newText = snapshot.textBoxes.map { tb ->
      tb.copy(
        id = UUID.randomUUID().toString(),
        isLocked = false,
        zIndex = nextZ++,
        x = tb.x + targetCenterX,
        y = tb.y + targetCenterY,
      )
    }
    val newImages = snapshot.images.map { im ->
      im.copy(
        id = UUID.randomUUID().toString(),
        isLocked = false,
        zIndex = nextZ++,
        x = im.x + targetCenterX,
        y = im.y + targetCenterY,
      )
    }
    val updated = payload.copy(
      strokes = payload.strokes + newStrokes,
      shapes = payload.shapes + newShapes,
      textBoxes = payload.textBoxes + newText,
      images = payload.images + newImages,
      updatedAtMs = System.currentTimeMillis(),
    )
    val sel = buildSelectionState(
      payload = updated,
      strokeIds = newStrokes.map { it.id }.toSet(),
      shapeIds = newShapes.map { it.id }.toSet(),
      textBoxIds = newText.map { it.id }.toSet(),
      imageIds = newImages.map { it.id }.toSet(),
    )
    return updated to sel
  }

  fun deleteSelection(payload: PageContentPayload, selection: SelectionState): PageContentPayload {
    if (selection.isEmpty) return payload
    return payload.copy(
      strokes = payload.strokes.filterNot { it.id in selection.strokeIds && !it.isLocked },
      shapes = payload.shapes.filterNot { it.id in selection.shapeIds && !it.isLocked },
      textBoxes = payload.textBoxes.filterNot { it.id in selection.textBoxIds && !it.isLocked },
      images = payload.images.filterNot { it.id in selection.imageIds && !it.isLocked },
      hyperlinks = payload.hyperlinks.filterNot { it.id in selection.hyperlinkIds && !it.isLocked },
      updatedAtMs = System.currentTimeMillis(),
    )
  }

  fun recolorSelection(
    payload: PageContentPayload,
    selection: SelectionState,
    newColorArgb: Long,
  ): PageContentPayload {
    if (selection.isEmpty) return payload
    return payload.copy(
      strokes = payload.strokes.map { s ->
        if (s.id in selection.strokeIds && !s.isLocked) s.copy(colorArgb = newColorArgb) else s
      },
      shapes = payload.shapes.map { sh ->
        if (sh.id in selection.shapeIds && !sh.isLocked) sh.copy(strokeColorArgb = newColorArgb) else sh
      },
      textBoxes = payload.textBoxes.map { tb ->
        if (tb.id in selection.textBoxIds && !tb.isLocked) tb.copy(textColorArgb = newColorArgb) else tb
      },
      hyperlinks = payload.hyperlinks.map { lk ->
        if (lk.id in selection.hyperlinkIds && !lk.isLocked) lk.copy(accentColorArgb = newColorArgb) else lk
      },
      updatedAtMs = System.currentTimeMillis(),
    )
  }

  fun setSelectionLocked(
    payload: PageContentPayload,
    selection: SelectionState,
    locked: Boolean,
  ): PageContentPayload {
    if (selection.isEmpty) return payload
    return payload.copy(
      strokes = payload.strokes.map { s -> if (s.id in selection.strokeIds) s.copy(isLocked = locked) else s },
      shapes = payload.shapes.map { sh -> if (sh.id in selection.shapeIds) sh.copy(isLocked = locked) else sh },
      textBoxes = payload.textBoxes.map { tb -> if (tb.id in selection.textBoxIds) tb.copy(isLocked = locked) else tb },
      images = payload.images.map { im -> if (im.id in selection.imageIds) im.copy(isLocked = locked) else im },
      hyperlinks = payload.hyperlinks.map { lk -> if (lk.id in selection.hyperlinkIds) lk.copy(isLocked = locked) else lk },
      updatedAtMs = System.currentTimeMillis(),
    )
  }

  fun applyLayerAction(
    payload: PageContentPayload,
    selection: SelectionState,
    action: LayerAction,
  ): PageContentPayload {
    if (selection.isEmpty) return payload
    val maxZ = maxZIndex(payload)
    val minZ = minZIndex(payload)

    fun nextZ(current: Int): Int = when (action) {
      LayerAction.BRING_FORWARD -> current + 1
      LayerAction.SEND_BACKWARD -> current - 1
      LayerAction.BRING_TO_FRONT -> maxZ + 1
      LayerAction.SEND_TO_BACK -> minZ - 1
    }

    return payload.copy(
      strokes = payload.strokes.map { s -> if (s.id in selection.strokeIds) s.copy(zIndex = nextZ(s.zIndex)) else s },
      shapes = payload.shapes.map { sh -> if (sh.id in selection.shapeIds) sh.copy(zIndex = nextZ(sh.zIndex)) else sh },
      textBoxes = payload.textBoxes.map { tb -> if (tb.id in selection.textBoxIds) tb.copy(zIndex = nextZ(tb.zIndex)) else tb },
      images = payload.images.map { im -> if (im.id in selection.imageIds) im.copy(zIndex = nextZ(im.zIndex)) else im },
      hyperlinks = payload.hyperlinks.map { lk -> if (lk.id in selection.hyperlinkIds) lk.copy(zIndex = nextZ(lk.zIndex)) else lk },
      updatedAtMs = System.currentTimeMillis(),
    )
  }

  fun maxZIndex(payload: PageContentPayload): Int = maxOf(
    payload.strokes.maxOfOrNull { it.zIndex } ?: 0,
    payload.shapes.maxOfOrNull { it.zIndex } ?: 0,
    payload.textBoxes.maxOfOrNull { it.zIndex } ?: 0,
    payload.images.maxOfOrNull { it.zIndex } ?: 0,
    payload.hyperlinks.maxOfOrNull { it.zIndex } ?: 0,
    payload.tapes.maxOfOrNull { it.zIndex } ?: 0,
  )

  private fun minZIndex(payload: PageContentPayload): Int = minOf(
    payload.strokes.minOfOrNull { it.zIndex } ?: 0,
    payload.shapes.minOfOrNull { it.zIndex } ?: 0,
    payload.textBoxes.minOfOrNull { it.zIndex } ?: 0,
    payload.images.minOfOrNull { it.zIndex } ?: 0,
    payload.hyperlinks.minOfOrNull { it.zIndex } ?: 0,
    payload.tapes.minOfOrNull { it.zIndex } ?: 0,
  )
}
