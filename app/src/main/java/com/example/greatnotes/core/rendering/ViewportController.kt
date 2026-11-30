package com.example.greatnotes.core.rendering

import com.example.greatnotes.core.model.ViewportState

/**
 * Pure-Kotlin viewport transformation math mapping between screen pixel coordinates
 * and page point coordinates (1 pt = 1/72 inch) across arbitrary zoom/pan states.
 */
class ViewportController(
  var minScale: Float = 0.35f,
  var maxScale: Float = 6.0f,
) {
  var state: ViewportState = ViewportState()
    private set

  fun restore(viewportState: ViewportState) {
    state = viewportState.copy(scale = viewportState.scale.coerceIn(minScale, maxScale))
  }

  fun fitToPage(viewWidthPx: Float, viewHeightPx: Float, pageWidthPt: Float, pageHeightPt: Float, marginPx: Float = 48f) {
    if (viewWidthPx <= 0f || viewHeightPx <= 0f || pageWidthPt <= 0f || pageHeightPt <= 0f) return
    val scale = computeFitScale(
      viewWidthPx = viewWidthPx,
      viewHeightPx = viewHeightPx,
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
      marginPx = marginPx,
      minScale = minScale,
      maxScale = maxScale,
    )
    val offsetX = (viewWidthPx - pageWidthPt * scale) / 2f
    val offsetY = (viewHeightPx - pageHeightPt * scale) / 2f
    state = ViewportState(scale = scale, offsetX = offsetX, offsetY = offsetY)
  }

  companion object {
    fun computeFitScale(
      viewWidthPx: Float,
      viewHeightPx: Float,
      pageWidthPt: Float,
      pageHeightPt: Float,
      marginPx: Float = 48f,
      minScale: Float = 0.35f,
      maxScale: Float = 6.0f,
    ): Float {
      if (viewWidthPx <= 0f || viewHeightPx <= 0f || pageWidthPt <= 0f || pageHeightPt <= 0f) {
        return 1.0f
      }
      val availW = (viewWidthPx - marginPx * 2f).coerceAtLeast(64f)
      val availH = (viewHeightPx - marginPx * 2f).coerceAtLeast(64f)
      return minOf(availW / pageWidthPt, availH / pageHeightPt).coerceIn(minScale, maxScale)
    }
  }

  fun fitToRect(
    viewWidthPx: Float,
    viewHeightPx: Float,
    rect: com.example.greatnotes.core.model.CanvasRect,
    marginPx: Float = 64f,
  ) {
    if (viewWidthPx <= 0f || viewHeightPx <= 0f) return
    val rectW = rect.width.coerceAtLeast(120f)
    val rectH = rect.height.coerceAtLeast(120f)
    val availW = (viewWidthPx - marginPx * 2f).coerceAtLeast(64f)
    val availH = (viewHeightPx - marginPx * 2f).coerceAtLeast(64f)
    val scale = minOf(availW / rectW, availH / rectH).coerceIn(minScale, maxScale)
    val offsetX = viewWidthPx * 0.5f - rect.centerX * scale
    val offsetY = viewHeightPx * 0.5f - rect.centerY * scale
    state = ViewportState(scale = scale, offsetX = offsetX, offsetY = offsetY)
  }

  fun centerOnOrigin(viewWidthPx: Float, viewHeightPx: Float, scale: Float = 1f) {
    if (viewWidthPx <= 0f || viewHeightPx <= 0f) return
    val clamped = scale.coerceIn(minScale, maxScale)
    state = ViewportState(
      scale = clamped,
      offsetX = viewWidthPx * 0.5f,
      offsetY = viewHeightPx * 0.5f,
    )
  }

  fun fitToWidth(viewWidthPx: Float, viewHeightPx: Float, pageWidthPt: Float, pageHeightPt: Float, marginPx: Float = 32f) {
    if (viewWidthPx <= 0f || pageWidthPt <= 0f) return
    val availW = (viewWidthPx - marginPx * 2f).coerceAtLeast(64f)
    val scale = (availW / pageWidthPt).coerceIn(minScale, maxScale)
    val offsetX = (viewWidthPx - pageWidthPt * scale) / 2f
    val scaledH = pageHeightPt * scale
    val offsetY = if (scaledH < viewHeightPx) (viewHeightPx - scaledH) / 2f else marginPx
    state = ViewportState(scale = scale, offsetX = offsetX, offsetY = offsetY)
  }

  fun panBy(dxPx: Float, dyPx: Float) {
    state = state.copy(
      offsetX = state.offsetX + dxPx,
      offsetY = state.offsetY + dyPx,
    )
  }

  fun zoomAround(scaleFactor: Float, focusScreenX: Float, focusScreenY: Float) {
    val oldScale = state.scale
    val newScale = (oldScale * scaleFactor).coerceIn(minScale, maxScale)
    val effectiveFactor = newScale / oldScale
    val newOffsetX = focusScreenX - (focusScreenX - state.offsetX) * effectiveFactor
    val newOffsetY = focusScreenY - (focusScreenY - state.offsetY) * effectiveFactor
    state = ViewportState(scale = newScale, offsetX = newOffsetX, offsetY = newOffsetY)
  }

  fun setScaleAround(targetScale: Float, focusScreenX: Float, focusScreenY: Float) {
    val clamped = targetScale.coerceIn(minScale, maxScale)
    if (state.scale <= 0f) {
      state = state.copy(scale = clamped)
      return
    }
    zoomAround(clamped / state.scale, focusScreenX, focusScreenY)
  }

  fun screenToPageX(screenX: Float): Float = (screenX - state.offsetX) / state.scale

  fun screenToPageY(screenY: Float): Float = (screenY - state.offsetY) / state.scale

  fun pageToScreenX(pageX: Float): Float = pageX * state.scale + state.offsetX

  fun pageToScreenY(pageY: Float): Float = pageY * state.scale + state.offsetY
}
