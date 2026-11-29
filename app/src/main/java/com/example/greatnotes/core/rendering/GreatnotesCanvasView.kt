package com.example.greatnotes.core.rendering

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.handwriting.EraserEngine
import com.example.greatnotes.core.handwriting.EraserMode
import com.example.greatnotes.core.handwriting.LassoEngine
import com.example.greatnotes.core.handwriting.LassoMode
import com.example.greatnotes.core.handwriting.SelectionFilter
import com.example.greatnotes.core.handwriting.SelectionState
import com.example.greatnotes.core.handwriting.ShapeCreationMode
import com.example.greatnotes.core.handwriting.ShapeRecognizer
import com.example.greatnotes.core.handwriting.StrokeGeometry
import com.example.greatnotes.core.handwriting.ToolColorPresets
import com.example.greatnotes.core.handwriting.WritingGestureDetector
import com.example.greatnotes.core.handwriting.WritingGestureResult
import com.example.greatnotes.core.handwriting.toExplicitShapeType
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.HyperlinkObject
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PalmRejectionSensitivity
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.StrokePoint
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.model.TapeStripObject
import com.example.greatnotes.core.model.TextBoxObject
import com.example.greatnotes.core.model.ViewportState
import com.example.ui.theme.GreatnotesPaperColors
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * High-responsiveness Native Android Canvas View for Greatnotes Stage 4.
 * Supports unbuffered stylus input, historical MotionEvent samples, 3-tier palm rejection,
 * Pen/Pencil/Highlighter, Stroke/Partial/Object Eraser, Shape recognition + hold-to-snap,
 * Freeform/Rectangular Lasso with Move/Resize/Rotate handles, and Writing Gestures.
 */
class GreatnotesCanvasView(context: Context) : View(context) {

  private enum class LassoDragMode { NONE, SELECTING, MOVING, RESIZING, ROTATING }

  private val viewport = ViewportController()
  private var hasInitializedViewport = false

  private var pageWidthPt: Float = PaperSize.A4.portraitWidthPt
  private var pageHeightPt: Float = PaperSize.A4.portraitHeightPt
  private var templateId: String = PaperTemplateType.RULED.id
  private var paperColorArgb: Long = GreatnotesPaperColors.WARM_IVORY
  private var canvasSurroundColor: Int = Color.parseColor("#E3E1DA")

  private var pagePayload: PageContentPayload = PageContentPayload(pageId = "", documentId = "")
  private var backgroundPageBitmap: Bitmap? = null
  private var mediaBaseDir: File? = null
  private var cachedLayerBitmap: Bitmap? = null
  private val cachedBitmapScale: Float = 1.5f
  private var cacheDirty: Boolean = true

  // Active wet-ink state
  private val activePoints = ArrayList<StrokePoint>(256)
  private var activeStrokeStartMs: Long = 0L
  private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
  private var isDrawingStroke: Boolean = false
  private var snappedPreviewShape: ShapeObject? = null
  private var lastHoldAnchorX: Float = 0f
  private var lastHoldAnchorY: Float = 0f

  // Eraser live state
  private var isErasing: Boolean = false
  private var eraserBeforePayload: PageContentPayload? = null
  private var eraserDidMutate: Boolean = false
  private var eraserCursorX: Float = -1000f
  private var eraserCursorY: Float = -1000f

  // Lasso interactive state
  private var selectionState: SelectionState = SelectionState()
  private var lassoDragMode: LassoDragMode = LassoDragMode.NONE
  private val lassoPoints = ArrayList<Point2D>(128)
  private var lassoBeforePayload: PageContentPayload? = null
  private var lastLassoPageX: Float = 0f
  private var lastLassoPageY: Float = 0f
  private var lastRotateAngleDeg: Float = 0f
  private var transformDidMutate: Boolean = false

  // Pan & tap state
  private var isPanning: Boolean = false
  private var panDownX: Float = 0f
  private var panDownY: Float = 0f
  private var panMovedDistance: Float = 0f
  private var lastPanX: Float = 0f
  private var lastPanY: Float = 0f
  private var lastStylusTimeMs: Long = 0L

  // Study Tape drag state
  private var isDrawingTape: Boolean = false
  private var tapeStartX: Float = 0f
  private var tapeStartY: Float = 0f
  private var tapeCurrX: Float = 0f
  private var tapeCurrY: Float = 0f
  private var tapeMovedDistance: Float = 0f

  // Configurable Tool Properties
  var isInfiniteCanvas: Boolean = false
    set(value) {
      if (field != value) {
        field = value
        viewport.minScale = if (value) 0.15f else 0.35f
        invalidate()
      }
    }
  var isReadOnly: Boolean = false
  var activeTool: EditorTool = EditorTool.PEN
  var activeColorArgb: Long = 0xFF171A21L
  var tapeColorArgb: Long = ToolColorPresets.tapeColors[0]
  var activeStrokeWidthPt: Float = 2.6f
  var activeShapeMode: ShapeCreationMode = ShapeCreationMode.AUTO_RECOGNIZE
  var shapeFillEnabled: Boolean = false
  var straightLineHighlighter: Boolean = false
  var eraserMode: EraserMode = EraserMode.STROKE
  var eraserRadiusPt: Float = 16f
  var lassoMode: LassoMode = LassoMode.FREEFORM
  var selectionFilter: SelectionFilter = SelectionFilter()

  // Input & Gesture Settings
  var stylusOnlyDrawing: Boolean = false
  var palmRejection: PalmRejectionSensitivity = PalmRejectionSensitivity.STANDARD
  var strokeSmoothing: Float = 0.35f
  var scribbleToEraseEnabled: Boolean = true
  var circleToSelectEnabled: Boolean = true
  var holdToShapeEnabled: Boolean = true

  // Callbacks to ViewModel
  var onPayloadMutated: ((before: PageContentPayload, after: PageContentPayload, label: String) -> Unit)? = null
  var onSelectionChanged: ((SelectionState) -> Unit)? = null
  var onViewportChanged: ((ViewportState) -> Unit)? = null
  var onTextBoxTapped: ((TextBoxObject) -> Unit)? = null
  var onCreateTextBoxAt: ((Float, Float) -> Unit)? = null
  var onHyperlinkActivated: ((HyperlinkObject) -> Unit)? = null
  var onTapeToggled: ((String) -> Unit)? = null

  private val holdToShapeRunnable = Runnable {
    if (isDrawingStroke && snappedPreviewShape == null && activePoints.size >= 6) {
      val toolType = activeEditorToolAsStrokeTool()
      if (activeTool == EditorTool.SHAPE || (holdToShapeEnabled && toolType == StrokeToolType.PEN)) {
        val recognized = ShapeRecognizer.recognize(
          points = activePoints,
          strokeColorArgb = activeColorArgb,
          fillColorArgb = if (shapeFillEnabled) activeColorArgb else null,
          strokeWidthPt = activeStrokeWidthPt,
          zIndex = LassoEngine.maxZIndex(pagePayload) + 1,
        )
        if (recognized != null) {
          snappedPreviewShape = recognized
          invalidate()
        }
      }
    }
  }

  private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(38, 15, 23, 42)
  }

  private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

  private val eraserCursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    color = Color.parseColor("#1F4DD8")
    strokeWidth = 1.6f
  }

  private val eraserCursorFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(34, 31, 77, 216)
  }

  private val scaleDetector = ScaleGestureDetector(
    context,
    object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
      override fun onScale(detector: ScaleGestureDetector): Boolean {
        if (isDrawingStroke) cancelActiveGesture()
        viewport.zoomAround(detector.scaleFactor, detector.focusX, detector.focusY)
        onViewportChanged?.invoke(viewport.state)
        invalidate()
        return true
      }
    },
  )

  init {
    isFocusable = true
    isFocusableInTouchMode = true
  }

  fun configurePage(
    widthPt: Float,
    heightPt: Float,
    templateId: String,
    paperColorArgb: Long,
    surroundColor: Int,
    payload: PageContentPayload,
    selection: SelectionState,
    backgroundBitmap: Bitmap? = null,
    mediaBaseDir: File? = null,
    savedViewport: ViewportState? = null,
    resetViewport: Boolean = false,
  ) {
    val dimensionsChanged = this.pageWidthPt != widthPt || this.pageHeightPt != heightPt
    val payloadChanged = this.pagePayload !== payload && this.pagePayload != payload
    val templateChanged = this.templateId != templateId || this.paperColorArgb != paperColorArgb
    val selectionChanged = this.selectionState != selection
    val bgChanged = this.backgroundPageBitmap !== backgroundBitmap
    val mediaChanged = this.mediaBaseDir != mediaBaseDir

    this.pageWidthPt = widthPt
    this.pageHeightPt = heightPt
    this.templateId = templateId
    this.paperColorArgb = paperColorArgb
    this.canvasSurroundColor = surroundColor
    this.pagePayload = payload
    this.selectionState = selection
    this.backgroundPageBitmap = backgroundBitmap
    this.mediaBaseDir = mediaBaseDir

    if (dimensionsChanged || payloadChanged || mediaChanged) {
      cacheDirty = true
    }

    if (resetViewport || dimensionsChanged) {
      hasInitializedViewport = false
      if (savedViewport != null && savedViewport.scale > 0f && (savedViewport.offsetX != 0f || savedViewport.offsetY != 0f)) {
        viewport.restore(savedViewport)
        hasInitializedViewport = true
      } else if (width > 0 && height > 0) {
        initializeDefaultViewport(width.toFloat(), height.toFloat())
      }
    }

    if (dimensionsChanged || payloadChanged || templateChanged || selectionChanged || bgChanged || mediaChanged || resetViewport) {
      invalidate()
    }
  }

  private fun initializeDefaultViewport(w: Float, h: Float) {
    if (isInfiniteCanvas) {
      val contentBounds = StrokeGeometry.computeContentBounds(pagePayload)
      if (contentBounds != null) {
        viewport.fitToRect(w, h, contentBounds, marginPx = 72f)
      } else {
        viewport.centerOnOrigin(w, h, scale = 1f)
      }
    } else {
      viewport.fitToPage(w, h, pageWidthPt, pageHeightPt)
    }
    hasInitializedViewport = true
  }

  fun fitToPage() {
    if (width > 0 && height > 0) {
      if (isInfiniteCanvas) {
        fitToContent()
      } else {
        viewport.fitToPage(width.toFloat(), height.toFloat(), pageWidthPt, pageHeightPt)
        hasInitializedViewport = true
        onViewportChanged?.invoke(viewport.state)
        invalidate()
      }
    }
  }

  fun fitToContent() {
    if (width > 0 && height > 0) {
      val contentBounds = StrokeGeometry.computeContentBounds(pagePayload)
      if (contentBounds != null) {
        viewport.fitToRect(width.toFloat(), height.toFloat(), contentBounds, marginPx = 72f)
      } else {
        viewport.centerOnOrigin(width.toFloat(), height.toFloat(), scale = 1f)
      }
      hasInitializedViewport = true
      onViewportChanged?.invoke(viewport.state)
      invalidate()
    }
  }

  fun centerOnOrigin() {
    if (width > 0 && height > 0) {
      viewport.centerOnOrigin(width.toFloat(), height.toFloat(), scale = 1f)
      hasInitializedViewport = true
      onViewportChanged?.invoke(viewport.state)
      invalidate()
    }
  }

  fun fitToWidth() {
    if (width > 0 && height > 0) {
      if (isInfiniteCanvas) {
        fitToContent()
      } else {
        viewport.fitToWidth(width.toFloat(), height.toFloat(), pageWidthPt, pageHeightPt)
        hasInitializedViewport = true
        onViewportChanged?.invoke(viewport.state)
        invalidate()
      }
    }
  }

  fun zoomBy(factor: Float) {
    if (width > 0 && height > 0) {
      viewport.zoomAround(factor, width / 2f, height / 2f)
      onViewportChanged?.invoke(viewport.state)
      invalidate()
    }
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    if (w > 0 && h > 0 && !hasInitializedViewport) {
      initializeDefaultViewport(w.toFloat(), h.toFloat())
      onViewportChanged?.invoke(viewport.state)
    }
  }

  override fun onHoverEvent(event: MotionEvent): Boolean {
    if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
      lastStylusTimeMs = System.currentTimeMillis()
    }
    return super.onHoverEvent(event)
  }

  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean {
    scaleDetector.onTouchEvent(event)

    val actionMasked = event.actionMasked
    val pointerIndex = event.actionIndex
    val toolType = event.getToolType(pointerIndex)
    val isStylus = toolType == MotionEvent.TOOL_TYPE_STYLUS
    val isStylusEraserEnd = toolType == MotionEvent.TOOL_TYPE_ERASER

    if (isStylus || isStylusEraserEnd) {
      lastStylusTimeMs = System.currentTimeMillis()
    }

    val osCanceled = actionMasked == MotionEvent.ACTION_CANCEL ||
      (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        (event.flags and MotionEvent.FLAG_CANCELED) != 0)
    if (osCanceled) {
      cancelActiveGesture()
      invalidate()
      return true
    }

    // Two-finger gesture always pans/zooms
    if (event.pointerCount > 1) {
      if (isDrawingStroke || isDrawingTape || isErasing || lassoDragMode != LassoDragMode.NONE) {
        cancelActiveGesture()
      }
      handleMultiTouchPan(event)
      return true
    }

    val effectiveTool = if (isStylusEraserEnd) EditorTool.ERASER else activeTool
    val shouldPanInstead = isReadOnly ||
      effectiveTool == EditorTool.PAN ||
      shouldRejectAsPalm(event, isStylus || isStylusEraserEnd)

    when (actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        parent?.requestDisallowInterceptTouchEvent(true)
        if (shouldPanInstead) {
          isPanning = true
          panDownX = event.x
          panDownY = event.y
          panMovedDistance = 0f
          lastPanX = event.x
          lastPanY = event.y
        } else {
          requestUnbufferedDispatch(event)
          when (effectiveTool) {
            EditorTool.ERASER -> startErasing(event)
            EditorTool.LASSO -> startLassoInteraction(event)
            EditorTool.TEXT -> handleTextToolTap(event)
            EditorTool.TAPE -> startTapeInteraction(event)
            EditorTool.PEN, EditorTool.PENCIL, EditorTool.HIGHLIGHTER, EditorTool.SHAPE -> startDrawing(event)
            EditorTool.PAN -> {
              isPanning = true
              panDownX = event.x
              panDownY = event.y
              panMovedDistance = 0f
              lastPanX = event.x
              lastPanY = event.y
            }
          }
        }
      }

      MotionEvent.ACTION_MOVE -> {
        if (scaleDetector.isInProgress) return true
        when {
          isDrawingStroke -> continueDrawing(event)
          isDrawingTape -> continueTapeInteraction(event)
          isErasing -> continueErasing(event)
          lassoDragMode != LassoDragMode.NONE -> continueLassoInteraction(event)
          isPanning -> {
            val dx = event.x - lastPanX
            val dy = event.y - lastPanY
            panMovedDistance += hypot(dx, dy)
            lastPanX = event.x
            lastPanY = event.y
            viewport.panBy(dx, dy)
            onViewportChanged?.invoke(viewport.state)
            invalidate()
          }
        }
      }

      MotionEvent.ACTION_UP -> {
        when {
          isDrawingStroke -> finishDrawing(event)
          isDrawingTape -> finishTapeInteraction(event)
          isErasing -> finishErasing()
          lassoDragMode != LassoDragMode.NONE -> finishLassoInteraction()
          isPanning && panMovedDistance < 14f -> {
            val px = viewport.screenToPageX(event.x)
            val py = viewport.screenToPageY(event.y)
            // First check Study Tape tap so users can peel/hide answers in Pan or Read-Only mode
            val hitTape = pagePayload.tapes.lastOrNull {
              StrokeGeometry.rectHitTest(StrokeGeometry.tapeBounds(it), px, py, tolerancePt = 6f)
            }
            if (hitTape != null) {
              onTapeToggled?.invoke(hitTape.id)
            } else {
              // Check hyperlink activation on clean tap while panning or in Read-Only mode
              val hitLink = pagePayload.hyperlinks.lastOrNull {
                StrokeGeometry.rectHitTest(StrokeGeometry.hyperlinkBounds(it), px, py, tolerancePt = 6f)
              }
              if (hitLink != null) {
                onHyperlinkActivated?.invoke(hitLink)
              }
            }
          }
        }
        isPanning = false
      }
    }
    return true
  }

  private fun shouldRejectAsPalm(event: MotionEvent, isStylus: Boolean): Boolean {
    if (isStylus) return false
    if (stylusOnlyDrawing || palmRejection == PalmRejectionSensitivity.HIGH) return true
    if (palmRejection == PalmRejectionSensitivity.OFF) return false

    val sinceStylusMs = System.currentTimeMillis() - lastStylusTimeMs
    if (lastStylusTimeMs > 0L && sinceStylusMs < 750L) return true
    if (event.touchMajor > 95f) return true
    return false
  }

  private fun handleMultiTouchPan(event: MotionEvent) {
    when (event.actionMasked) {
      MotionEvent.ACTION_POINTER_DOWN -> {
        isPanning = true
        lastPanX = centroidX(event)
        lastPanY = centroidY(event)
      }
      MotionEvent.ACTION_MOVE -> {
        val cx = centroidX(event)
        val cy = centroidY(event)
        if (isPanning) {
          viewport.panBy(cx - lastPanX, cy - lastPanY)
          onViewportChanged?.invoke(viewport.state)
          invalidate()
        }
        lastPanX = cx
        lastPanY = cy
      }
      MotionEvent.ACTION_POINTER_UP -> isPanning = false
    }
  }

  private fun centroidX(event: MotionEvent): Float {
    var sum = 0f
    for (i in 0 until event.pointerCount) sum += event.getX(i)
    return sum / event.pointerCount.coerceAtLeast(1)
  }

  private fun centroidY(event: MotionEvent): Float {
    var sum = 0f
    for (i in 0 until event.pointerCount) sum += event.getY(i)
    return sum / event.pointerCount.coerceAtLeast(1)
  }

  private fun handleTextToolTap(event: MotionEvent) {
    val px = viewport.screenToPageX(event.x)
    val py = viewport.screenToPageY(event.y)
    val hitBox = pagePayload.textBoxes.lastOrNull {
      StrokeGeometry.rotatedRectHitTest(StrokeGeometry.textBoxBounds(it), it.rotationDeg, px, py, tolerancePt = 8f)
    }
    if (hitBox != null) {
      onTextBoxTapped?.invoke(hitBox)
    } else if (isInfiniteCanvas || (px in 0f..pageWidthPt && py in 0f..pageHeightPt)) {
      onCreateTextBoxAt?.invoke(px, py)
    }
  }

  // region Study Tape Interaction
  private fun startTapeInteraction(event: MotionEvent) {
    val px = viewport.screenToPageX(event.x)
    val py = viewport.screenToPageY(event.y)
    isDrawingTape = true
    tapeStartX = px
    tapeStartY = py
    tapeCurrX = px
    tapeCurrY = py
    tapeMovedDistance = 0f
    invalidate()
  }

  private fun continueTapeInteraction(event: MotionEvent) {
    val px = viewport.screenToPageX(event.x)
    val py = viewport.screenToPageY(event.y)
    tapeMovedDistance += hypot(px - tapeCurrX, py - tapeCurrY)
    tapeCurrX = px
    tapeCurrY = py
    invalidate()
  }

  private fun buildPreviewTapeStrip(): TapeStripObject {
    val dx = abs(tapeCurrX - tapeStartX)
    val dy = abs(tapeCurrY - tapeStartY)
    val widthPt = dx.coerceAtLeast(36f)
    val heightPt = if (dy < 22f) 28f else dy.coerceAtLeast(24f)
    val left = min(tapeStartX, tapeCurrX)
    val top = if (dy < 22f) {
      (tapeStartY + tapeCurrY) * 0.5f - heightPt * 0.5f
    } else {
      min(tapeStartY, tapeCurrY)
    }
    return TapeStripObject(
      id = "preview_tape",
      x = left,
      y = top,
      width = widthPt,
      height = heightPt,
      colorArgb = tapeColorArgb,
      isRevealed = false,
      zIndex = LassoEngine.maxZIndex(pagePayload) + 1,
    )
  }

  private fun finishTapeInteraction(event: MotionEvent) {
    continueTapeInteraction(event)
    isDrawingTape = false
    val px = viewport.screenToPageX(event.x)
    val py = viewport.screenToPageY(event.y)

    if (tapeMovedDistance < 14f) {
      // Tap on existing tape toggles peel/reveal
      val hitTape = pagePayload.tapes.lastOrNull {
        StrokeGeometry.rectHitTest(StrokeGeometry.tapeBounds(it), px, py, tolerancePt = 8f)
      }
      if (hitTape != null) {
        onTapeToggled?.invoke(hitTape.id)
        invalidate()
        return
      }
      // Tap on empty area drops a standard masking tape strip
      val before = pagePayload
      val quickTape = TapeStripObject(
        id = UUID.randomUUID().toString(),
        x = px - 68f,
        y = py - 14f,
        width = 136f,
        height = 28f,
        colorArgb = tapeColorArgb,
        isRevealed = false,
        zIndex = LassoEngine.maxZIndex(before) + 1,
      )
      val after = before.copy(tapes = before.tapes + quickTape, updatedAtMs = System.currentTimeMillis())
      commitLocalMutation(before, after, "Add Study Tape")
      return
    }

    val before = pagePayload
    val committed = buildPreviewTapeStrip().copy(id = UUID.randomUUID().toString())
    val after = before.copy(tapes = before.tapes + committed, updatedAtMs = System.currentTimeMillis())
    commitLocalMutation(before, after, "Add Study Tape")
  }
  // endregion

  // region Drawing & Shape Recognition
  private fun startDrawing(event: MotionEvent) {
    if (!selectionState.isEmpty) {
      selectionState = SelectionState()
      onSelectionChanged?.invoke(selectionState)
    }
    removeCallbacks(holdToShapeRunnable)
    activePoints.clear()
    snappedPreviewShape = null
    activeStrokeStartMs = event.eventTime
    activePointerId = event.getPointerId(0)
    isDrawingStroke = true

    val px = viewport.screenToPageX(event.x)
    val py = viewport.screenToPageY(event.y)
    lastHoldAnchorX = px
    lastHoldAnchorY = py
    val tilt = event.getAxisValue(MotionEvent.AXIS_TILT, 0)
    activePoints.add(StrokePoint(px, py, event.pressure.coerceIn(0.08f, 1f), tilt, 0L))
    invalidate()
  }

  private fun continueDrawing(event: MotionEvent) {
    val idx = event.findPointerIndex(activePointerId)
    if (idx < 0) return

    // Preserve every high-frequency historical sample
    for (h in 0 until event.historySize) {
      val hx = viewport.screenToPageX(event.getHistoricalX(idx, h))
      val hy = viewport.screenToPageY(event.getHistoricalY(idx, h))
      val hp = event.getHistoricalPressure(idx, h).coerceIn(0.08f, 1f)
      val ht = event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, idx, h)
      val dt = (event.getHistoricalEventTime(h) - activeStrokeStartMs).coerceAtLeast(0L)
      appendRawSample(StrokePoint(hx, hy, hp, ht, dt))
    }

    val px = viewport.screenToPageX(event.getX(idx))
    val py = viewport.screenToPageY(event.getY(idx))
    val p = event.getPressure(idx).coerceIn(0.08f, 1f)
    val tilt = event.getAxisValue(MotionEvent.AXIS_TILT, idx)
    val dt = (event.eventTime - activeStrokeStartMs).coerceAtLeast(0L)
    appendRawSample(StrokePoint(px, py, p, tilt, dt))

    // Explicit shape drag preview
    val explicitType = if (activeTool == EditorTool.SHAPE) activeShapeMode.toExplicitShapeType() else null
    if (explicitType != null && activePoints.size >= 2) {
      val first = activePoints.first()
      snappedPreviewShape = ShapeRecognizer.createExplicitShape(
        type = explicitType,
        startX = first.x,
        startY = first.y,
        endX = px,
        endY = py,
        strokeColorArgb = activeColorArgb,
        fillColorArgb = if (shapeFillEnabled) activeColorArgb else null,
        strokeWidthPt = activeStrokeWidthPt,
        zIndex = LassoEngine.maxZIndex(pagePayload) + 1,
      )
    } else if (snappedPreviewShape == null) {
      // Hold-to-snap timer reset if pointer moved significantly
      if (hypot(px - lastHoldAnchorX, py - lastHoldAnchorY) > 6f) {
        lastHoldAnchorX = px
        lastHoldAnchorY = py
        removeCallbacks(holdToShapeRunnable)
        if (holdToShapeEnabled || activeTool == EditorTool.SHAPE) {
          postDelayed(holdToShapeRunnable, 450L)
        }
      }
    }
    invalidate()
  }

  private fun appendRawSample(point: StrokePoint) {
    val prev = activePoints.lastOrNull()
    if (prev == null || hypot(point.x - prev.x, point.y - prev.y) >= 0.4f) {
      activePoints.add(point)
    }
  }

  private fun finishDrawing(event: MotionEvent) {
    continueDrawing(event)
    removeCallbacks(holdToShapeRunnable)
    isDrawingStroke = false
    activePointerId = MotionEvent.INVALID_POINTER_ID

    if (activePoints.isEmpty()) {
      snappedPreviewShape = null
      invalidate()
      return
    }

    val before = pagePayload

    // 1. If a shape was snapped or explicitly drawn via Shape Tool, commit ShapeObject
    val finalShape = snappedPreviewShape ?: if (activeTool == EditorTool.SHAPE) {
      ShapeRecognizer.recognize(
        points = activePoints,
        strokeColorArgb = activeColorArgb,
        fillColorArgb = if (shapeFillEnabled) activeColorArgb else null,
        strokeWidthPt = activeStrokeWidthPt,
        zIndex = LassoEngine.maxZIndex(before) + 1,
      )
    } else {
      null
    }

    if (finalShape != null) {
      activePoints.clear()
      snappedPreviewShape = null
      val after = before.copy(
        shapes = before.shapes + finalShape,
        updatedAtMs = System.currentTimeMillis(),
      )
      commitLocalMutation(before, after, "Draw ${finalShape.type.displayName}")
      return
    }

    // 2. Check optional Writing Gestures when writing with Pen
    if (activeTool == EditorTool.PEN) {
      when (
        val gesture = WritingGestureDetector.detect(
          candidatePoints = activePoints,
          existingPayload = before,
          scribbleToEraseEnabled = scribbleToEraseEnabled,
          circleToSelectEnabled = circleToSelectEnabled,
        )
      ) {
        is WritingGestureResult.ScribbleErase -> {
          activePoints.clear()
          val after = before.copy(
            strokes = before.strokes.filterNot { it.id in gesture.strokeIdsToErase },
            updatedAtMs = System.currentTimeMillis(),
          )
          commitLocalMutation(before, after, "Scribble erase")
          return
        }
        is WritingGestureResult.CircleSelect -> {
          activePoints.clear()
          selectionState = gesture.selection
          onSelectionChanged?.invoke(selectionState)
          invalidate()
          return
        }
        WritingGestureResult.None -> Unit
      }
    }

    // 3. Finalize InkStroke (Pen / Pencil / Highlighter)
    val strokeTool = activeEditorToolAsStrokeTool()
    val processedPoints = if (strokeTool == StrokeToolType.HIGHLIGHTER && straightLineHighlighter && activePoints.size >= 2) {
      listOf(activePoints.first(), activePoints.last())
    } else {
      StrokeGeometry.smoothPoints(activePoints, strokeSmoothing)
    }

    val stroke = InkStroke(
      id = UUID.randomUUID().toString(),
      tool = strokeTool,
      colorArgb = activeColorArgb,
      baseWidthPt = activeStrokeWidthPt,
      alpha = if (strokeTool == StrokeToolType.HIGHLIGHTER) 0.34f else 1f,
      zIndex = LassoEngine.maxZIndex(before) + 1,
      points = processedPoints,
    )
    activePoints.clear()
    snappedPreviewShape = null

    val after = before.copy(
      strokes = before.strokes + stroke,
      updatedAtMs = System.currentTimeMillis(),
    )
    commitLocalMutation(before, after, "Add ${strokeTool.name.lowercase()} stroke")
  }
  // endregion

  // region Eraser
  private fun startErasing(event: MotionEvent) {
    isErasing = true
    eraserBeforePayload = pagePayload
    eraserDidMutate = false
    applyEraserAtScreen(event.x, event.y)
  }

  private fun continueErasing(event: MotionEvent) {
    for (h in 0 until event.historySize) {
      applyEraserAtScreen(event.getHistoricalX(0, h), event.getHistoricalY(0, h))
    }
    applyEraserAtScreen(event.x, event.y)
  }

  private fun applyEraserAtScreen(screenX: Float, screenY: Float) {
    val px = viewport.screenToPageX(screenX)
    val py = viewport.screenToPageY(screenY)
    eraserCursorX = px
    eraserCursorY = py

    val res = EraserEngine.applyEraser(
      payload = pagePayload,
      eraserX = px,
      eraserY = py,
      eraserRadiusPt = eraserRadiusPt,
      mode = eraserMode,
    )
    if (res.changed) {
      pagePayload = res.payload
      eraserDidMutate = true
      cacheDirty = true
    }
    invalidate()
  }

  private fun finishErasing() {
    isErasing = false
    val before = eraserBeforePayload
    eraserBeforePayload = null
    if (eraserDidMutate && before != null) {
      onPayloadMutated?.invoke(before, pagePayload, "Erase (${eraserMode.label})")
    }
    eraserDidMutate = false
    invalidate()
  }
  // endregion

  // region Lasso Selection & Handles
  private fun startLassoInteraction(event: MotionEvent) {
    val px = viewport.screenToPageX(event.x)
    val py = viewport.screenToPageY(event.y)
    lastLassoPageX = px
    lastLassoPageY = py
    transformDidMutate = false

    val bounds = selectionState.bounds
    if (!selectionState.isEmpty && bounds != null) {
      val invScale = 1f / viewport.state.scale.coerceAtLeast(0.25f)
      val pad = 8f * invScale
      val handleHit = 18f * invScale

      // Check Rotate handle (top-center)
      val rotX = bounds.centerX
      val rotY = bounds.top - pad - 22f * invScale
      if (hypot(px - rotX, py - rotY) <= handleHit) {
        lassoDragMode = LassoDragMode.ROTATING
        lassoBeforePayload = pagePayload
        lastRotateAngleDeg = Math.toDegrees(atan2((py - bounds.centerY).toDouble(), (px - bounds.centerX).toDouble())).toFloat()
        return
      }

      // Check Resize handle (bottom-right)
      val resX = bounds.right + pad
      val resY = bounds.bottom + pad
      if (hypot(px - resX, py - resY) <= handleHit) {
        lassoDragMode = LassoDragMode.RESIZING
        lassoBeforePayload = pagePayload
        return
      }

      // Check drag inside selection bounds -> Move
      if (px in (bounds.left - pad)..(bounds.right + pad) && py in (bounds.top - pad)..(bounds.bottom + pad)) {
        lassoDragMode = LassoDragMode.MOVING
        lassoBeforePayload = pagePayload
        return
      }
    }

    // Start fresh lasso marquee
    selectionState = SelectionState()
    onSelectionChanged?.invoke(selectionState)
    lassoPoints.clear()
    lassoPoints.add(Point2D(px, py))
    lassoDragMode = LassoDragMode.SELECTING
    invalidate()
  }

  private fun continueLassoInteraction(event: MotionEvent) {
    val px = viewport.screenToPageX(event.x)
    val py = viewport.screenToPageY(event.y)

    when (lassoDragMode) {
      LassoDragMode.SELECTING -> {
        val last = lassoPoints.lastOrNull()
        if (last == null || hypot(px - last.x, py - last.y) >= 2f) {
          lassoPoints.add(Point2D(px, py))
          invalidate()
        }
      }

      LassoDragMode.MOVING -> {
        val dx = px - lastLassoPageX
        val dy = py - lastLassoPageY
        if (hypot(dx, dy) > 0.2f) {
          pagePayload = LassoEngine.translateSelection(pagePayload, selectionState, dx, dy)
          selectionState = rebuildSelection(selectionState)
          cacheDirty = true
          transformDidMutate = true
          lastLassoPageX = px
          lastLassoPageY = py
          invalidate()
        }
      }

      LassoDragMode.RESIZING -> {
        val bounds = selectionState.bounds ?: return
        val pivotX = bounds.centerX
        val pivotY = bounds.centerY
        val oldDist = hypot(lastLassoPageX - pivotX, lastLassoPageY - pivotY).coerceAtLeast(8f)
        val newDist = hypot(px - pivotX, py - pivotY).coerceAtLeast(8f)
        val factor = (newDist / oldDist).coerceIn(0.65f, 1.5f)
        pagePayload = LassoEngine.scaleSelection(pagePayload, selectionState, factor, factor, pivotX, pivotY)
        selectionState = rebuildSelection(selectionState)
        cacheDirty = true
        transformDidMutate = true
        lastLassoPageX = px
        lastLassoPageY = py
        invalidate()
      }

      LassoDragMode.ROTATING -> {
        val bounds = selectionState.bounds ?: return
        val angleDeg = Math.toDegrees(atan2((py - bounds.centerY).toDouble(), (px - bounds.centerX).toDouble())).toFloat()
        var delta = angleDeg - lastRotateAngleDeg
        while (delta > 180f) delta -= 360f
        while (delta < -180f) delta += 360f
        if (kotlin.math.abs(delta) > 0.4f) {
          pagePayload = LassoEngine.rotateSelection(pagePayload, selectionState, delta, bounds.centerX, bounds.centerY)
          selectionState = rebuildSelection(selectionState)
          cacheDirty = true
          transformDidMutate = true
          lastRotateAngleDeg = angleDeg
          invalidate()
        }
      }

      LassoDragMode.NONE -> Unit
    }
  }

  private fun finishLassoInteraction() {
    when (lassoDragMode) {
      LassoDragMode.SELECTING -> {
        val isTap = lassoPoints.size == 1 ||
          (lassoPoints.size >= 2 && hypot(lassoPoints.last().x - lassoPoints.first().x, lassoPoints.last().y - lassoPoints.first().y) < 6f && lassoPoints.size <= 4)
        val sel = if (isTap && lassoPoints.isNotEmpty()) {
          val p = lassoPoints.first()
          LassoEngine.selectAtPoint(pagePayload, p.x, p.y, selectionFilter)
        } else if (lassoPoints.size >= 2) {
          if (lassoMode == LassoMode.RECTANGLE) {
            val a = lassoPoints.first()
            val b = lassoPoints.last()
            LassoEngine.selectRectangle(
              payload = pagePayload,
              rect = CanvasRect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y)),
              filter = selectionFilter,
            )
          } else {
            LassoEngine.selectFreeform(pagePayload, lassoPoints, selectionFilter)
          }
        } else {
          SelectionState()
        }
        lassoPoints.clear()
        selectionState = sel
        onSelectionChanged?.invoke(sel)
      }

      LassoDragMode.MOVING, LassoDragMode.RESIZING, LassoDragMode.ROTATING -> {
        val before = lassoBeforePayload
        if (transformDidMutate && before != null) {
          val opName = when (lassoDragMode) {
            LassoDragMode.MOVING -> "Move selection"
            LassoDragMode.RESIZING -> "Resize selection"
            LassoDragMode.ROTATING -> "Rotate selection"
            else -> "Transform selection"
          }
          onPayloadMutated?.invoke(before, pagePayload, opName)
          onSelectionChanged?.invoke(selectionState)
        }
        lassoBeforePayload = null
        transformDidMutate = false
      }

      LassoDragMode.NONE -> Unit
    }
    lassoDragMode = LassoDragMode.NONE
    invalidate()
  }
  // endregion

  private fun commitLocalMutation(before: PageContentPayload, after: PageContentPayload, label: String) {
    pagePayload = after
    cacheDirty = true
    onPayloadMutated?.invoke(before, after, label)
    invalidate()
  }

  private fun cancelActiveGesture() {
    removeCallbacks(holdToShapeRunnable)
    isDrawingStroke = false
    isDrawingTape = false
    activePointerId = MotionEvent.INVALID_POINTER_ID
    activePoints.clear()
    snappedPreviewShape = null
    if (isErasing && eraserBeforePayload != null) {
      pagePayload = eraserBeforePayload!!
      cacheDirty = true
    }
    isErasing = false
    eraserBeforePayload = null
    if (lassoDragMode != LassoDragMode.NONE && lassoBeforePayload != null) {
      pagePayload = lassoBeforePayload!!
      cacheDirty = true
    }
    lassoDragMode = LassoDragMode.NONE
    lassoBeforePayload = null
    lassoPoints.clear()
    isPanning = false
  }

  private fun activeEditorToolAsStrokeTool(): StrokeToolType = when (activeTool) {
    EditorTool.PENCIL -> StrokeToolType.PENCIL
    EditorTool.HIGHLIGHTER -> StrokeToolType.HIGHLIGHTER
    else -> StrokeToolType.PEN
  }

  private fun rebuildSelection(current: SelectionState): SelectionState =
    LassoEngine.buildSelectionState(
      payload = pagePayload,
      strokeIds = current.strokeIds,
      shapeIds = current.shapeIds,
      textBoxIds = current.textBoxIds,
      imageIds = current.imageIds,
      hyperlinkIds = current.hyperlinkIds,
    )

  private fun ensureCommittedBitmapCache() {
    val targetW = (pageWidthPt * cachedBitmapScale).toInt().coerceIn(64, 2048)
    val targetH = (pageHeightPt * cachedBitmapScale).toInt().coerceIn(64, 2048)
    val current = cachedLayerBitmap
    if (current == null || current.width != targetW || current.height != targetH) {
      current?.recycle()
      cachedLayerBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
      cacheDirty = true
    }

    if (cacheDirty) {
      val bmp = cachedLayerBitmap ?: return
      bmp.eraseColor(Color.TRANSPARENT)
      val offCanvas = Canvas(bmp)
      offCanvas.save()
      offCanvas.scale(targetW / pageWidthPt, targetH / pageHeightPt)
      CanvasObjectRenderer.drawPageObjects(offCanvas, pagePayload, mediaBaseDir)
      offCanvas.restore()
      cacheDirty = false
    }
  }

  private fun drawInfiniteWhiteboardBackground(canvas: Canvas, vpScale: Float) {
    val leftPt = viewport.screenToPageX(0f)
    val topPt = viewport.screenToPageY(0f)
    val rightPt = viewport.screenToPageX(width.toFloat())
    val bottomPt = viewport.screenToPageY(height.toFloat())

    val step = when {
      vpScale < 0.30f -> 96f
      vpScale < 0.60f -> 48f
      else -> 28f
    }

    val startX = floor(leftPt / step) * step
    val startY = floor(topPt / step) * step
    val isDarkPaper = Color.red(paperColorArgb.toInt()) < 90
    val lineColor = if (isDarkPaper) Color.argb(46, 226, 232, 240) else Color.argb(44, 72, 85, 112)
    val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = lineColor
      strokeWidth = (1f / vpScale).coerceIn(0.6f, 3.2f)
    }

    when (templateId) {
      PaperTemplateType.GRID.id, PaperTemplateType.SMALL_GRID.id, PaperTemplateType.GRAPH_ENGINEERING.id -> {
        var x = startX
        while (x <= rightPt) {
          canvas.drawLine(x, topPt, x, bottomPt, gridPaint)
          x += step
        }
        var y = startY
        while (y <= bottomPt) {
          canvas.drawLine(leftPt, y, rightPt, y, gridPaint)
          y += step
        }
      }
      PaperTemplateType.BLANK.id -> Unit
      else -> {
        // Default crisp dot grid across infinite world space
        gridPaint.style = Paint.Style.FILL
        val dotRadius = (1.6f / vpScale).coerceIn(1.0f, 4.0f)
        var y = startY
        while (y <= bottomPt) {
          var x = startX
          while (x <= rightPt) {
            canvas.drawCircle(x, y, dotRadius, gridPaint)
            x += step
          }
          y += step
        }
      }
    }

    // Subtle origin crosshair at (0, 0) for spatial orientation
    val originPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = if (isDarkPaper) Color.argb(95, 148, 163, 184) else Color.argb(82, 31, 77, 216)
      strokeWidth = (1.4f / vpScale).coerceIn(0.9f, 3.5f)
    }
    val arm = 18f / vpScale.coerceAtLeast(0.25f)
    canvas.drawLine(-arm, 0f, arm, 0f, originPaint)
    canvas.drawLine(0f, -arm, 0f, arm, originPaint)
  }

  private fun drawActiveWetInk(canvas: Canvas) {
    val previewShape = snappedPreviewShape
    if (previewShape != null) {
      CanvasObjectRenderer.drawShape(canvas, previewShape)
    } else if (isDrawingTape && tapeMovedDistance >= 10f) {
      CanvasObjectRenderer.drawTapeStrip(canvas, buildPreviewTapeStrip())
    } else if (isDrawingStroke && activePoints.isNotEmpty()) {
      val toolType = activeEditorToolAsStrokeTool()
      val pts = if (toolType == StrokeToolType.HIGHLIGHTER && straightLineHighlighter && activePoints.size >= 2) {
        listOf(activePoints.first(), activePoints.last())
      } else {
        activePoints
      }
      val wetStroke = InkStroke(
        id = "wet",
        tool = toolType,
        colorArgb = activeColorArgb,
        baseWidthPt = activeStrokeWidthPt,
        alpha = if (toolType == StrokeToolType.HIGHLIGHTER) 0.34f else 1f,
        points = pts,
      )
      CanvasObjectRenderer.drawInkStroke(canvas, wetStroke)
    }
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val vp = viewport.state

    if (isInfiniteCanvas) {
      canvas.drawColor(paperColorArgb.toInt())
      canvas.save()
      canvas.translate(vp.offsetX, vp.offsetY)
      canvas.scale(vp.scale, vp.scale)

      drawInfiniteWhiteboardBackground(canvas, vp.scale)
      CanvasObjectRenderer.drawPageObjects(canvas, pagePayload, mediaBaseDir)
      drawActiveWetInk(canvas)

      if (lassoDragMode == LassoDragMode.SELECTING && lassoPoints.size >= 2) {
        CanvasObjectRenderer.drawLassoMarquee(
          canvas = canvas,
          points = lassoPoints,
          isRectangle = lassoMode == LassoMode.RECTANGLE,
          viewportScale = vp.scale,
        )
      }
      if (!selectionState.isEmpty) {
        CanvasObjectRenderer.drawSelectionOverlay(canvas, selectionState, vp.scale)
      }
      if (isErasing) {
        canvas.drawCircle(eraserCursorX, eraserCursorY, eraserRadiusPt, eraserCursorFillPaint)
        canvas.drawCircle(eraserCursorX, eraserCursorY, eraserRadiusPt, eraserCursorPaint)
      }

      canvas.restore()
      return
    }

    canvas.drawColor(canvasSurroundColor)

    canvas.save()
    canvas.translate(vp.offsetX, vp.offsetY)
    canvas.scale(vp.scale, vp.scale)

    // Page elevation shadow
    canvas.drawRoundRect(4f, 6f, pageWidthPt + 4f, pageHeightPt + 6f, 6f, 6f, shadowPaint)

    canvas.save()
    canvas.clipRect(0f, 0f, pageWidthPt, pageHeightPt)

    // Layer 0: Underlying PDF / Custom Template Bitmap OR Procedural Vector Paper
    val bgBmp = backgroundPageBitmap
    if (bgBmp != null && !bgBmp.isRecycled) {
      canvas.drawColor(Color.WHITE)
      canvas.drawBitmap(
        bgBmp,
        Rect(0, 0, bgBmp.width, bgBmp.height),
        RectF(0f, 0f, pageWidthPt, pageHeightPt),
        bitmapPaint,
      )
    } else {
      PaperTemplateRenderer.drawPaper(
        canvas = canvas,
        widthPt = pageWidthPt,
        heightPt = pageHeightPt,
        templateId = templateId,
        paperColorArgb = paperColorArgb,
      )
    }

    // Layer 1: Cached committed ink, shapes, images, text boxes, hyperlinks, study tape
    ensureCommittedBitmapCache()
    cachedLayerBitmap?.let { bmp ->
      canvas.save()
      canvas.scale(pageWidthPt / bmp.width, pageHeightPt / bmp.height)
      canvas.drawBitmap(bmp, 0f, 0f, bitmapPaint)
      canvas.restore()
    }

    // Layer 2: Active wet-ink stroke, snapped shape preview, or live tape drag
    drawActiveWetInk(canvas)

    // Restore page clip BEFORE drawing interactive handles/marquee/cursor so edge handles are never clipped off
    canvas.restore()

    // Layer 3: Lasso marquee, selection handles, and live eraser ring
    if (lassoDragMode == LassoDragMode.SELECTING && lassoPoints.size >= 2) {
      CanvasObjectRenderer.drawLassoMarquee(
        canvas = canvas,
        points = lassoPoints,
        isRectangle = lassoMode == LassoMode.RECTANGLE,
        viewportScale = vp.scale,
      )
    }
    if (!selectionState.isEmpty) {
      CanvasObjectRenderer.drawSelectionOverlay(canvas, selectionState, vp.scale)
    }
    if (isErasing) {
      canvas.drawCircle(eraserCursorX, eraserCursorY, eraserRadiusPt, eraserCursorFillPaint)
      canvas.drawCircle(eraserCursorX, eraserCursorY, eraserRadiusPt, eraserCursorPaint)
    }

    canvas.restore()
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    removeCallbacks(holdToShapeRunnable)
    cachedLayerBitmap?.recycle()
    cachedLayerBitmap = null
    cacheDirty = true
  }
}
