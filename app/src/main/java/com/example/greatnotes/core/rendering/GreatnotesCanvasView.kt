package com.example.greatnotes.core.rendering

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import com.example.greatnotes.core.adaptive.WorkspaceKeyShortcutResolver
import com.example.greatnotes.core.adaptive.WorkspaceShortcutAction
import com.example.greatnotes.core.display.LiveCanvasEditingOverlay
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.handwriting.EraserEngine
import com.example.greatnotes.core.handwriting.EraserMode
import com.example.greatnotes.core.handwriting.LaserDotState
import com.example.greatnotes.core.handwriting.LaserOverlaySnapshot
import com.example.greatnotes.core.handwriting.LaserPointerMode
import com.example.greatnotes.core.handwriting.LaserTrailPoint
import com.example.greatnotes.core.handwriting.SharedLaserTimerEngine
import com.example.greatnotes.core.handwriting.LassoEngine
import com.example.greatnotes.core.handwriting.LassoMode
import com.example.greatnotes.core.handwriting.MathHitZone
import com.example.greatnotes.core.handwriting.MathInstrumentEngine
import com.example.greatnotes.core.handwriting.MathInstrumentOverlayState
import com.example.greatnotes.core.handwriting.MathInstrumentType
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
import com.example.greatnotes.core.model.EdgeDragDirection
import com.example.greatnotes.core.model.HyperlinkObject
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PageNavigationDirection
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
import kotlin.math.roundToInt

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

  private var currentPageId: String = ""
  private var activePageIndex: Int = 0
  private var totalPageCount: Int = 1
  private var prevPageSnapshot: AdjacentPageSnapshot? = null
  private var nextPageSnapshot: AdjacentPageSnapshot? = null

  private var pageWidthPt: Float = PaperSize.A4.portraitWidthPt
  private var pageHeightPt: Float = PaperSize.A4.portraitHeightPt
  private var templateId: String = PaperTemplateType.RULED.id
  private var paperColorArgb: Long = GreatnotesPaperColors.WARM_IVORY
  private var canvasSurroundColor: Int = Color.parseColor("#E3E1DA")

  private var pagePayload: PageContentPayload = PageContentPayload(pageId = "", documentId = "")
  private var backgroundPageBitmap: Bitmap? = null
  private var mediaBaseDir: File? = null
  private var cachedLayerBitmap: Bitmap? = null
  private var cachedBitmapScale: Float = 1.5f
  private var cacheDirty: Boolean = true

  // Bounded 2-slot pre-rendered bitmap cache for adjacent pages (low memory, 60fps swipes on low-end devices)
  private var prevNeighborCacheKey: String? = null
  private var prevNeighborCacheBitmap: Bitmap? = null
  private var nextNeighborCacheKey: String? = null
  private var nextNeighborCacheBitmap: Bitmap? = null

  // Smooth Single Page Mode swipe animation & velocity tracking state
  private var velocityTracker: VelocityTracker? = null
  private var singlePageTransitionAnimator: ValueAnimator? = null
  private var continuousSettleAnimator: ValueAnimator? = null
  private var animatingTargetDelta: Int = 0
  private var animatingTargetOffsetPx: Float = 0f
  private var lastEmittedTransitionProgress: Float = 0f
  private var multiPanVelocityX: Float = 0f
  private var lastMultiPanEventTimeMs: Long = 0L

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

  // Pan, continuous multi-page scroll, directional swipe & edge-drag state
  private var isPanning: Boolean = false
  private var isMultiTouchPanning: Boolean = false
  private var didScaleDuringMultiTouch: Boolean = false
  private var didNavigatePageDuringGesture: Boolean = false
  private var hasFinishedCurrentPanGesture: Boolean = false
  private var hasCommittedEdgeDragInGesture: Boolean = false
  private var gestureStartBoundaryState: GestureStartBoundaryState? = null
  private var panDownX: Float = 0f
  private var panDownY: Float = 0f
  private var panMovedDistance: Float = 0f
  private var lastPanX: Float = 0f
  private var lastPanY: Float = 0f
  private var multiPanStartX: Float = 0f
  private var multiPanStartY: Float = 0f
  private var activeEdgeDragDirection: EdgeDragDirection = EdgeDragDirection.NONE
  private var activeEdgeDragProgress: Float = 0f
  private var lastStylusTimeMs: Long = 0L
  private var lastPageNavigationAtMs: Long = 0L
  private var lastWheelPageNavAtMs: Long = 0L

  // Inline Laser Pointer ephemeral state (page-space coordinates, never saved)
  private var isLaserActive: Boolean = false
  private var laserOverlay: LaserOverlaySnapshot = LaserOverlaySnapshot()
  private var lastEmittedLaserEmpty: Boolean = true
  private val laserExpiryRunnable = Runnable {
    val now = System.currentTimeMillis()
    val pruned = SharedLaserTimerEngine.pruneIfExpired(laserOverlay, now)
    if (pruned != laserOverlay) {
      laserOverlay = pruned
      notifyLaserOverlayChanged()
    }
    invalidate()
  }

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
  var laserColorArgb: Long = ToolColorPresets.laserColors[0]
  var laserPointerMode: LaserPointerMode = LaserPointerMode.POINTER
  var laserFadeDurationMs: Long = 1400L
  var pageNavigationDirection: PageNavigationDirection = PageNavigationDirection.HORIZONTAL
  var canCreatePageByEdgeDrag: Boolean = false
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
  var shapeRecognitionHoldMs: Long = ShapeRecognizer.DEFAULT_HOLD_THRESHOLD_MS

  // Callbacks to ViewModel
  var onPayloadMutated: ((before: PageContentPayload, after: PageContentPayload, label: String) -> Unit)? = null
  var onSelectionChanged: ((SelectionState) -> Unit)? = null
  var onViewportChanged: ((ViewportState) -> Unit)? = null
  var onZoomInteraction: ((ViewportState) -> Unit)? = null
  var onPageNavigationGesture: ((Int) -> Unit)? = null
  var onContinuousPageChanged: ((newPageIndex: Int, syncedViewport: ViewportState) -> Unit)? = null
  var onSinglePageTransitionProgressChanged: ((progress: Float, committedTargetPageIndex: Int?) -> Unit)? = null
  var onPagePanInteraction: (() -> Unit)? = null
  var onEdgeDragProgress: ((EdgeDragDirection, Float) -> Unit)? = null
  var onEdgeDragCommit: ((EdgeDragDirection) -> Unit)? = null
  var onLaserTrailUpdated: ((List<LaserTrailPoint>) -> Unit)? = null
  var onLaserOverlayChanged: ((LaserOverlaySnapshot) -> Unit)? = null
  var onLiveEditingOverlayChanged: ((LiveCanvasEditingOverlay) -> Unit)? = null
  var onMathInstrumentChanged: ((MathInstrumentOverlayState) -> Unit)? = null
  var onTextBoxTapped: ((TextBoxObject) -> Unit)? = null
  var onCreateTextBoxAt: ((Float, Float) -> Unit)? = null
  var onHyperlinkActivated: ((HyperlinkObject) -> Unit)? = null
  var onTapeToggled: ((String) -> Unit)? = null
  var onShortcutAction: ((WorkspaceShortcutAction) -> Unit)? = null
  var onCanvasSizeChanged: ((Int, Int) -> Unit)? = null

  // Native Greatnotes 2.0 Mathematical Instrument state (always visible on host when active)
  var mathInstrumentOverlay: MathInstrumentOverlayState = MathInstrumentOverlayState()
    set(value) {
      if (field != value) {
        field = value
        invalidate()
      }
    }

  private var activeMathHitZone: MathHitZone = MathHitZone.NONE
  private var mathDragStartPageX: Float = 0f
  private var mathDragStartPageY: Float = 0f
  private var mathOriginStartX: Float = 0f
  private var mathOriginStartY: Float = 0f
  private var mathInitialPointerAngleDeg: Float = 0f
  private var mathInitialRotationDeg: Float = 0f
  private var compassLastSweepAngleDeg: Float = 0f
  private var lockedMathSnapEdgeId: Int? = null
  private var lockedMathSnapInstrumentType: MathInstrumentType? = null
  private var mathSnapStartX: Float = 0f
  private var mathSnapStartY: Float = 0f
  private var mathSnapStartAngleDeg: Float = 0f
  private var mathSnapCumulativeAngleDeg: Float = 0f
  private var mathSnapLastAngleDeg: Float = 0f

  private val holdToShapeRunnable = Runnable {
    if (isDrawingStroke && snappedPreviewShape == null && activePoints.size >= 6) {
      val toolType = activeEditorToolAsStrokeTool()
      val isDrawingToolEligible = toolType == StrokeToolType.PEN ||
        toolType == StrokeToolType.PENCIL ||
        toolType == StrokeToolType.HIGHLIGHTER
      if (activeTool == EditorTool.SHAPE || (holdToShapeEnabled && isDrawingToolEligible)) {
        val effectiveTool = if (activeTool == EditorTool.SHAPE) StrokeToolType.PEN else toolType
        val effectiveAlpha = ShapeRecognizer.defaultAlphaForTool(effectiveTool)
        val effectiveFill = if (activeTool == EditorTool.SHAPE && shapeFillEnabled) activeColorArgb else null
        val recognized = ShapeRecognizer.recognize(
          points = activePoints,
          strokeColorArgb = activeColorArgb,
          fillColorArgb = effectiveFill,
          strokeWidthPt = activeStrokeWidthPt,
          zIndex = LassoEngine.maxZIndex(pagePayload) + 1,
          tool = effectiveTool,
          alpha = effectiveAlpha,
        )
        if (recognized != null) {
          snappedPreviewShape = recognized
          emitLiveEditingOverlay()
          invalidate()
        }
      }
    }
  }

  private fun emitLiveEditingOverlay() {
    val listener = onLiveEditingOverlayChanged ?: return
    val wetStroke = if (isDrawingStroke && snappedPreviewShape == null && activePoints.isNotEmpty()) {
      val toolType = activeEditorToolAsStrokeTool()
      val pts = if (toolType == StrokeToolType.HIGHLIGHTER && straightLineHighlighter && activePoints.size >= 2) {
        listOf(activePoints.first(), activePoints.last())
      } else {
        activePoints.toList()
      }
      InkStroke(
        id = "wet",
        tool = toolType,
        colorArgb = activeColorArgb,
        baseWidthPt = activeStrokeWidthPt,
        alpha = if (toolType == StrokeToolType.HIGHLIGHTER) 0.34f else 1f,
        points = pts,
      )
    } else null

    val previewTape = if (isDrawingTape && tapeMovedDistance >= 10f) buildPreviewTapeStrip() else null
    val inProgressMutated = if (isErasing || lassoDragMode == LassoDragMode.MOVING ||
      lassoDragMode == LassoDragMode.RESIZING || lassoDragMode == LassoDragMode.ROTATING
    ) {
      pagePayload
    } else null

    val marquee = if (lassoDragMode == LassoDragMode.SELECTING && lassoPoints.size >= 2) {
      lassoPoints.toList()
    } else emptyList()

    listener(
      LiveCanvasEditingOverlay(
        inProgressPayload = inProgressMutated,
        wetInkStroke = wetStroke,
        snappedShapePreview = snappedPreviewShape,
        previewTapeStrip = previewTape,
        isErasing = isErasing,
        eraserX = eraserCursorX,
        eraserY = eraserCursorY,
        eraserRadiusPt = eraserRadiusPt,
        lassoMarqueePoints = marquee,
        lassoMode = lassoMode,
        activeSelection = selectionState,
      ),
    )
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

  private val laserGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }

  private val laserCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }

  private val laserDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
  }

  private val whiteboardGridPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val whiteboardOriginPaint = Paint(Paint.ANTI_ALIAS_FLAG)

  private val scaleDetector = ScaleGestureDetector(
    context,
    object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
      override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
        didScaleDuringMultiTouch = true
        interruptActivePageTransition(preserveCarryoverForDrag = false)
        resetEdgeDragPreview()
        return true
      }

      override fun onScale(detector: ScaleGestureDetector): Boolean {
        didScaleDuringMultiTouch = true
        if (isDrawingStroke || isLaserActive) cancelActiveGesture()
        viewport.zoomAround(detector.scaleFactor, detector.focusX, detector.focusY)
        applyZoomAdjustment()
        onViewportChanged?.invoke(viewport.state)
        onZoomInteraction?.invoke(viewport.state)
        invalidate()
        return true
      }
    },
  )

  private fun currentPageLayoutMode(): PageLayoutMode {
    if (isInfiniteCanvas) return PageLayoutMode.CONTINUOUS_HORIZONTAL
    return PageNavigationEngine.resolvePageLayoutMode(
      scale = viewport.state.scale,
      viewWidthPx = width.toFloat(),
      viewHeightPx = height.toFloat(),
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
    )
  }

  private fun applyZoomAdjustment() {
    if (isInfiniteCanvas || width <= 0 || height <= 0) return
    val adjusted = PageNavigationEngine.adjustViewportAfterZoom(
      newViewport = viewport.state,
      viewWidthPx = width.toFloat(),
      viewHeightPx = height.toFloat(),
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
      isInfiniteCanvas = false,
    )
    if (adjusted != viewport.state) {
      viewport.restore(adjusted)
    }
  }

  init {
    isFocusable = true
    isFocusableInTouchMode = true
  }

  fun configurePage(
    pageId: String = "",
    activePageIndex: Int = 0,
    totalPageCount: Int = 1,
    widthPt: Float,
    heightPt: Float,
    templateId: String,
    paperColorArgb: Long,
    surroundColor: Int,
    payload: PageContentPayload,
    selection: SelectionState,
    backgroundBitmap: Bitmap? = null,
    mediaBaseDir: File? = null,
    prevPageSnapshot: AdjacentPageSnapshot? = null,
    nextPageSnapshot: AdjacentPageSnapshot? = null,
    savedViewport: ViewportState? = null,
    resetViewport: Boolean = false,
  ) {
    val resolvedPageId = pageId.ifBlank { payload.pageId }
    val pageIdChangedFromExternal = resolvedPageId.isNotEmpty() && this.currentPageId != resolvedPageId
    val dimensionsChanged = this.pageWidthPt != widthPt || this.pageHeightPt != heightPt
    val payloadChanged = this.pagePayload !== payload && this.pagePayload != payload
    val templateChanged = this.templateId != templateId || this.paperColorArgb != paperColorArgb
    val selectionChanged = this.selectionState != selection
    val bgChanged = this.backgroundPageBitmap !== backgroundBitmap
    val mediaChanged = this.mediaBaseDir != mediaBaseDir
    val neighborsChanged = this.prevPageSnapshot != prevPageSnapshot || this.nextPageSnapshot != nextPageSnapshot ||
      this.activePageIndex != activePageIndex || this.totalPageCount != totalPageCount

    this.currentPageId = resolvedPageId
    this.activePageIndex = activePageIndex
    this.totalPageCount = totalPageCount.coerceAtLeast(1)
    this.prevPageSnapshot = prevPageSnapshot
    this.nextPageSnapshot = nextPageSnapshot
    this.pageWidthPt = widthPt
    this.pageHeightPt = heightPt
    this.templateId = templateId
    this.paperColorArgb = paperColorArgb
    this.canvasSurroundColor = surroundColor
    this.pagePayload = payload
    this.selectionState = selection
    this.backgroundPageBitmap = backgroundBitmap
    this.mediaBaseDir = mediaBaseDir

    if (dimensionsChanged || payloadChanged || mediaChanged || pageIdChangedFromExternal) {
      cacheDirty = true
    }
    if (pageIdChangedFromExternal && !laserOverlay.isEmpty) {
      removeCallbacks(laserExpiryRunnable)
      isLaserActive = false
      laserOverlay = LaserOverlaySnapshot(mode = laserPointerMode)
      notifyLaserOverlayChanged()
    }

    // Do not overwrite live viewport if the page change was initiated by continuous scroll or swipe animation inside this View
    val isTransitionOrPanActive = isPanning || singlePageTransitionAnimator != null
    val shouldApplySavedViewport = (resetViewport && pageIdChangedFromExternal && !isTransitionOrPanActive) || dimensionsChanged
    if (shouldApplySavedViewport) {
      if (singlePageTransitionAnimator != null && pageIdChangedFromExternal) {
        cancelAnimatorsOnly()
        emitSinglePageTransitionProgress(0f, force = true)
      }
      hasInitializedViewport = false
      if (savedViewport != null && savedViewport.scale > 0f && (savedViewport.offsetX != 0f || savedViewport.offsetY != 0f)) {
        if (width > 0 && height > 0 && !isInfiniteCanvas) {
          val settled = PageNavigationEngine.settleViewportToPageBounds(
            currentViewport = savedViewport,
            viewWidthPx = width.toFloat(),
            viewHeightPx = height.toFloat(),
            pageWidthPt = widthPt,
            pageHeightPt = heightPt,
            isInfiniteCanvas = false,
          )
          viewport.restore(settled)
        } else {
          viewport.restore(savedViewport)
        }
        hasInitializedViewport = true
      } else if (width > 0 && height > 0) {
        initializeDefaultViewport(width.toFloat(), height.toFloat())
      }
    }

    if (dimensionsChanged || payloadChanged || templateChanged || selectionChanged ||
      bgChanged || mediaChanged || neighborsChanged || shouldApplySavedViewport
    ) {
      invalidate()
    }
  }

  /**
   * Smoothly animates to an adjacent page (`delta = +1` or `-1`) in Single Page Mode (`<= 100%` zoom)
   * for header arrows, contextual bar buttons, keyboard shortcuts, and mouse wheel navigation.
   *
   * Returns `true` when handled with a smooth horizontal slide animation; returns `false` when
   * immediate ViewModel navigation should be used instead (Continuous Mode, Whiteboard, or out-of-range).
   */
  fun animateNavigateToAdjacentPage(delta: Int): Boolean {
    if (isInfiniteCanvas || width <= 0 || height <= 0 || (delta != 1 && delta != -1)) return false
    if (currentPageLayoutMode() != PageLayoutMode.SINGLE_PAGE) return false

    // Finalize any in-flight transition cleanly so rapid repeated taps step smoothly page-by-page
    if (singlePageTransitionAnimator != null) {
      interruptActivePageTransition(preserveCarryoverForDrag = false)
    }

    val targetIndex = activePageIndex + delta
    if (targetIndex !in 0 until totalPageCount) return false

    val metrics = currentSinglePageMetrics()
    val targetOffsetPx = if (delta > 0) -metrics.forwardStridePx else metrics.backwardStridePx
    lastPageNavigationAtMs = System.currentTimeMillis()
    animateSinglePageToOffset(
      targetOffsetPx = targetOffsetPx,
      targetDelta = delta,
      durationMs = SinglePageSwipeTransitionEngine.PROGRAMMATIC_TURN_DURATION_MS,
    )
    return true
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
        onZoomInteraction?.invoke(viewport.state)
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
      onZoomInteraction?.invoke(viewport.state)
      invalidate()
    }
  }

  fun centerOnOrigin() {
    if (width > 0 && height > 0) {
      viewport.centerOnOrigin(width.toFloat(), height.toFloat(), scale = 1f)
      hasInitializedViewport = true
      onViewportChanged?.invoke(viewport.state)
      onZoomInteraction?.invoke(viewport.state)
      invalidate()
    }
  }

  fun fitToWidth() {
    if (width > 0 && height > 0) {
      if (isInfiniteCanvas) {
        fitToContent()
      } else {
        viewport.fitToWidth(width.toFloat(), height.toFloat(), pageWidthPt, pageHeightPt)
        applyZoomAdjustment()
        hasInitializedViewport = true
        onViewportChanged?.invoke(viewport.state)
        onZoomInteraction?.invoke(viewport.state)
        invalidate()
      }
    }
  }

  fun zoomBy(factor: Float) {
    if (width > 0 && height > 0) {
      viewport.zoomAround(factor, width / 2f, height / 2f)
      applyZoomAdjustment()
      onViewportChanged?.invoke(viewport.state)
      onZoomInteraction?.invoke(viewport.state)
      invalidate()
    }
  }

  fun setZoomScale(targetScale: Float) {
    if (width > 0 && height > 0) {
      viewport.setScaleAround(targetScale, width / 2f, height / 2f)
      applyZoomAdjustment()
      onViewportChanged?.invoke(viewport.state)
      onZoomInteraction?.invoke(viewport.state)
      invalidate()
    }
  }

  /**
   * Resets zoom to exactly 100%:
   * - Paged documents: full-page fit centered in Single Page Mode (`<= 100%`).
   * - Infinite whiteboards: 1.0x world scale.
   */
  fun resetTo100Percent() {
    if (width <= 0 || height <= 0) return
    if (isInfiniteCanvas) {
      setZoomScale(1.0f)
    } else {
      fitToPage()
    }
  }

  /**
   * Pans the canvas or scrolls pages by a device-independent dp delta (used by keyboard arrow keys
   * and Android TV D-Pad navigation).
   */
  fun panByDp(dxDp: Float, dyDp: Float) {
    if (width <= 0 || height <= 0) return
    val density = resources.displayMetrics.density.coerceIn(0.75f, 4.0f)
    val dxPx = dxDp * density
    val dyPx = dyDp * density
    applyPanStep(
      dx = dxPx,
      dy = dyPx,
      totalDx = dxPx,
      totalDy = dyPx,
      evaluateEdgeOverscroll = false,
    )
    settleViewportWithinActivePageBounds()
    onPagePanInteraction?.invoke()
    invalidate()
  }

  override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
    val action = WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(
      keyCode = keyCode,
      isCtrlOrMetaPressed = event.isCtrlPressed || event.isMetaPressed,
      isShiftPressed = event.isShiftPressed,
      isAltPressed = event.isAltPressed,
    )
    if (action != null) {
      val handler = onShortcutAction
      if (handler != null) {
        handler(action)
        return true
      }
    }
    return super.onKeyDown(keyCode, event)
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    if (w > 0 && h > 0) {
      onCanvasSizeChanged?.invoke(w, h)
      if (!hasInitializedViewport) {
        initializeDefaultViewport(w.toFloat(), h.toFloat())
        onViewportChanged?.invoke(viewport.state)
      } else if (isInfiniteCanvas) {
        if (oldw > 0 && oldh > 0 && (oldw != w || oldh != h)) {
          val cur = viewport.state
          val safeScale = cur.scale.coerceAtLeast(0.15f)
          val focalWorldX = ((oldw * 0.5f) - cur.offsetX) / safeScale
          val focalWorldY = ((oldh * 0.5f) - cur.offsetY) / safeScale
          viewport.restore(
            ViewportState(
              scale = cur.scale,
              offsetX = (w * 0.5f) - (focalWorldX * safeScale),
              offsetY = (h * 0.5f) - (focalWorldY * safeScale),
            ),
          )
          onViewportChanged?.invoke(viewport.state)
        }
      } else {
        // Preserve relative zoom percentage (e.g., 100% stays 100%, 150% stays 150%) and focal reading
        // center across portrait-to-landscape orientation transitions and window resizes.
        val candidateViewport = if (oldw > 0 && oldh > 0 && (oldw != w || oldh != h)) {
          val cur = viewport.state
          val oldFit = PageNavigationEngine.computeFitToPageScale(
            viewWidthPx = oldw.toFloat(),
            viewHeightPx = oldh.toFloat(),
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
          )
          val newFit = PageNavigationEngine.computeFitToPageScale(
            viewWidthPx = w.toFloat(),
            viewHeightPx = h.toFloat(),
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
          )
          val relativeZoom = (cur.scale / oldFit.coerceAtLeast(0.01f)).coerceIn(0.35f, 6.0f)
          val newScale = (newFit * relativeZoom).coerceIn(viewport.minScale, viewport.maxScale)
          val safeOldScale = cur.scale.coerceAtLeast(0.01f)
          val focalPageX = ((oldw * 0.5f) - cur.offsetX) / safeOldScale
          val focalPageY = ((oldh * 0.5f) - cur.offsetY) / safeOldScale
          ViewportState(
            scale = newScale,
            offsetX = (w * 0.5f) - (focalPageX * newScale),
            offsetY = (h * 0.5f) - (focalPageY * newScale),
          )
        } else {
          viewport.state
        }
        val settled = PageNavigationEngine.settleViewportToPageBounds(
          currentViewport = candidateViewport,
          viewWidthPx = w.toFloat(),
          viewHeightPx = h.toFloat(),
          pageWidthPt = pageWidthPt,
          pageHeightPt = pageHeightPt,
          isInfiniteCanvas = false,
        )
        viewport.restore(settled)
        onViewportChanged?.invoke(viewport.state)
      }
    }
  }

  override fun onHoverEvent(event: MotionEvent): Boolean {
    if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
      lastStylusTimeMs = System.currentTimeMillis()
    }
    if (activeTool == EditorTool.LASER && laserPointerMode == LaserPointerMode.POINTER && width > 0 && height > 0) {
      val now = System.currentTimeMillis()
      when (event.actionMasked) {
        MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
          val px = viewport.screenToPageX(event.x)
          val py = viewport.screenToPageY(event.y)
          laserOverlay = SharedLaserTimerEngine.updatePointerDot(
            current = laserOverlay,
            pageX = px,
            pageY = py,
            colorArgb = laserColorArgb,
            nowMs = now,
          )
          notifyLaserOverlayChanged()
          postInvalidateOnAnimation()
          return true
        }
        MotionEvent.ACTION_HOVER_EXIT -> {
          if (laserOverlay.pointerDot != null && !isLaserActive) {
            laserOverlay = SharedLaserTimerEngine.clearPointerDot(laserOverlay, now)
            notifyLaserOverlayChanged()
            postInvalidateOnAnimation()
          }
          return true
        }
      }
    }
    return super.onHoverEvent(event)
  }

  override fun onGenericMotionEvent(event: MotionEvent): Boolean {
    if (event.actionMasked == MotionEvent.ACTION_SCROLL && width > 0 && height > 0) {
      val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
      val hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
      if (vScroll != 0f || hScroll != 0f) {
        // Ctrl + Mouse Wheel or Cmd + Trackpad scroll zooms smoothly around cursor position on Chromebooks/Desktops
        val isCtrlOrMetaHeld = (event.metaState and (KeyEvent.META_CTRL_ON or KeyEvent.META_META_ON)) != 0
        if (isCtrlOrMetaHeld && abs(vScroll) > 0.01f) {
          val zoomFactor = if (vScroll > 0f) 1.12f else 0.89f
          val focusX = event.x.coerceIn(0f, width.toFloat())
          val focusY = event.y.coerceIn(0f, height.toFloat())
          viewport.zoomAround(zoomFactor, focusX, focusY)
          applyZoomAdjustment()
          onViewportChanged?.invoke(viewport.state)
          onZoomInteraction?.invoke(viewport.state)
          invalidate()
          return true
        }

        val layoutMode = currentPageLayoutMode()
        if (!isInfiniteCanvas && layoutMode == PageLayoutMode.SINGLE_PAGE) {
          // Single Page Mode (<= 100%): smoothly animate horizontal page turns on scroll wheel / trackpad
          val horizontalAxis = if (abs(hScroll) > 0.01f) -hScroll else vScroll
          val nowMs = System.currentTimeMillis()
          if (abs(horizontalAxis) > 0.25f && (nowMs - lastWheelPageNavAtMs) >= 220L) {
            val delta = if (horizontalAxis < 0f) 1 else -1
            if (animateNavigateToAdjacentPage(delta)) {
              lastWheelPageNavAtMs = nowMs
            } else {
              onPagePanInteraction?.invoke()
            }
          }
          return true
        }

        val scrollStepPx = 68f * resources.displayMetrics.density.coerceIn(0.75f, 4.0f)
        val (dx, dy) = if (!isInfiniteCanvas && abs(hScroll) < 0.01f) {
          // Continuous Horizontal Pages Mode (>= 101%): map mouse wheel cleanly to horizontal scrolling (no vertical page scrolling)
          (vScroll * scrollStepPx) to 0f
        } else {
          (-hScroll * scrollStepPx) to (vScroll * scrollStepPx)
        }
        applyPanStep(
          dx = dx,
          dy = dy,
          totalDx = dx,
          totalDy = dy,
          evaluateEdgeOverscroll = false,
        )
        val settled = PageNavigationEngine.settleViewportToPageBounds(
          currentViewport = viewport.state,
          viewWidthPx = width.toFloat(),
          viewHeightPx = height.toFloat(),
          pageWidthPt = pageWidthPt,
          pageHeightPt = pageHeightPt,
          isInfiniteCanvas = isInfiniteCanvas,
        )
        if (settled != viewport.state) {
          viewport.restore(settled)
          onViewportChanged?.invoke(viewport.state)
        }
        onPagePanInteraction?.invoke()
        invalidate()
        return true
      }
    }
    return super.onGenericMotionEvent(event)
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

    // Two-finger gesture always pans/zooms or performs continuous page scrolling
    if (event.pointerCount > 1) {
      if (isDrawingStroke || isDrawingTape || isErasing || isLaserActive ||
        lassoDragMode != LassoDragMode.NONE || activeMathHitZone != MathHitZone.NONE
      ) {
        cancelActiveGesture()
      }
      handleMultiTouchPan(event)
      return true
    }

    val isMouseSecondaryOrMiddleButton = toolType == MotionEvent.TOOL_TYPE_MOUSE &&
      ((event.buttonState and MotionEvent.BUTTON_SECONDARY) != 0 ||
        (event.buttonState and MotionEvent.BUTTON_TERTIARY) != 0)
    val effectiveTool = if (isStylusEraserEnd) EditorTool.ERASER else activeTool
    // Laser Pointer never mutates permanent content, so allow it even during Read-Only viewing.
    val allowToolInReadOnly = effectiveTool == EditorTool.LASER
    val isPalmRejected = shouldRejectAsPalm(event, isStylus || isStylusEraserEnd)
    val touchOutsidePaperForPan = actionMasked == MotionEvent.ACTION_DOWN &&
      shouldPanFromMarginOrBezel(event, effectiveTool, isStylus || isStylusEraserEnd)
    val shouldPanInstead = (isReadOnly && !allowToolInReadOnly) ||
      isMouseSecondaryOrMiddleButton ||
      isPalmRejected ||
      touchOutsidePaperForPan

    when (actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        parent?.requestDisallowInterceptTouchEvent(true)
        didScaleDuringMultiTouch = false
        isMultiTouchPanning = false
        didNavigatePageDuringGesture = false
        hasFinishedCurrentPanGesture = false
        hasCommittedEdgeDragInGesture = false
        resetEdgeDragPreview()

        // Priority interception for active Mathematical Instruments: touching instrument body or
        // handles moves/rotates/adjusts/sweeps the instrument WITHOUT triggering accidental ink.
        val activeMath = mathInstrumentOverlay.activeInstrument
        if (!isReadOnly && !isMouseSecondaryOrMiddleButton && !isPalmRejected && activeMath != null) {
          val downPx = viewport.screenToPageX(event.x)
          val downPy = viewport.screenToPageY(event.y)
          val hitZone = MathInstrumentEngine.hitTest(activeMath, downPx, downPy, viewport.state.scale)
          if (hitZone != MathHitZone.NONE) {
            cancelAnimatorsOnly()
            startMathInstrumentInteraction(hitZone, downPx, downPy)
            return true
          }
        }

        val wasAnimatingTransition = singlePageTransitionAnimator != null
        if (shouldPanInstead || wasAnimatingTransition) {
          // Interrupt any in-flight swipe animation seamlessly (carrying over exact pixel offset!)
          interruptActivePageTransition(preserveCarryoverForDrag = true)
          if (shouldPanInstead || wasAnimatingTransition) {
            beginSingleTouchPan(event.x, event.y)
            obtainAndResetVelocityTracker(event)
          }
        } else {
          cancelAnimatorsOnly()
          requestUnbufferedDispatch(event)
          when (effectiveTool) {
            EditorTool.ERASER -> startErasing(event)
            EditorTool.LASSO -> startLassoInteraction(event)
            EditorTool.TEXT -> handleTextToolTap(event)
            EditorTool.TAPE -> startTapeInteraction(event)
            EditorTool.LASER -> startLaserPointer(event)
            EditorTool.PEN, EditorTool.PENCIL, EditorTool.HIGHLIGHTER, EditorTool.SHAPE -> startDrawing(event)
          }
        }
      }

      MotionEvent.ACTION_MOVE -> {
        if (scaleDetector.isInProgress) return true
        when {
          activeMathHitZone != MathHitZone.NONE -> continueMathInstrumentInteraction(event)
          isDrawingStroke -> continueDrawing(event)
          isDrawingTape -> continueTapeInteraction(event)
          isErasing -> continueErasing(event)
          isLaserActive -> continueLaserPointer(event)
          lassoDragMode != LassoDragMode.NONE -> continueLassoInteraction(event)
          isPanning -> {
            velocityTracker?.addMovement(event)
            val dx = event.x - lastPanX
            val dy = event.y - lastPanY
            panMovedDistance += hypot(dx, dy)
            lastPanX = event.x
            lastPanY = event.y
            applyPanStep(
              dx = dx,
              dy = dy,
              totalDx = event.x - panDownX,
              totalDy = event.y - panDownY,
              evaluateEdgeOverscroll = !didScaleDuringMultiTouch,
            )
            invalidate()
          }
        }
      }

      MotionEvent.ACTION_UP -> {
        when {
          activeMathHitZone != MathHitZone.NONE -> finishMathInstrumentInteraction()
          isDrawingStroke -> finishDrawing(event)
          isDrawingTape -> finishTapeInteraction(event)
          isErasing -> finishErasing()
          isLaserActive -> finishLaserPointer()
          lassoDragMode != LassoDragMode.NONE -> finishLassoInteraction()
          isMultiTouchPanning -> {
            if (!hasFinishedCurrentPanGesture) {
              hasFinishedCurrentPanGesture = true
              finishPanNavigationOrEdgeDrag(
                totalDx = lastPanX - multiPanStartX,
                totalDy = lastPanY - multiPanStartY,
                velocityXPxPerSec = multiPanVelocityX,
                allowSwipe = !didScaleDuringMultiTouch,
              )
            }
          }
          isPanning && panMovedDistance < 14f -> {
            resetEdgeDragPreview()
            if (!isInfiniteCanvas && currentPageLayoutMode() == PageLayoutMode.SINGLE_PAGE &&
              abs(currentSinglePageSwipeOffsetPx()) > 0.5f
            ) {
              // User tapped to catch a page mid-animation without dragging further -> settle cleanly!
              val metrics = currentSinglePageMetrics()
              val decision = SinglePageSwipeTransitionEngine.decideSwipeReleaseOutcome(
                swipeOffsetPx = currentSinglePageSwipeOffsetPx(),
                velocityXPxPerSec = 0f,
                totalDyPx = 0f,
                activePageIndex = activePageIndex,
                totalPageCount = totalPageCount,
                metrics = metrics,
                density = resources.displayMetrics.density,
              )
              animateSinglePageToOffset(
                targetOffsetPx = decision.targetOffsetPx,
                targetDelta = decision.targetDelta,
                durationMs = decision.durationMs,
              )
            } else {
              val px = viewport.screenToPageX(event.x)
              val py = viewport.screenToPageY(event.y)
              // First check Study Tape tap so users can peel/hide answers in Read-Only / palm-pan mode
              val hitTape = pagePayload.tapes.lastOrNull {
                StrokeGeometry.rectHitTest(StrokeGeometry.tapeBounds(it), px, py, tolerancePt = 6f)
              }
              if (hitTape != null) {
                onTapeToggled?.invoke(hitTape.id)
              } else {
                val hitLink = pagePayload.hyperlinks.lastOrNull {
                  StrokeGeometry.rectHitTest(StrokeGeometry.hyperlinkBounds(it), px, py, tolerancePt = 6f)
                }
                if (hitLink != null) {
                  onHyperlinkActivated?.invoke(hitLink)
                }
              }
            }
          }
          isPanning -> {
            if (!hasFinishedCurrentPanGesture) {
              hasFinishedCurrentPanGesture = true
              val releaseVelocityX = computeAndRecycleVelocityTrackerX(event)
              finishPanNavigationOrEdgeDrag(
                totalDx = event.x - panDownX,
                totalDy = event.y - panDownY,
                velocityXPxPerSec = releaseVelocityX,
                allowSwipe = !didScaleDuringMultiTouch,
              )
            }
          }
        }
        recycleVelocityTracker()
        isPanning = false
        isMultiTouchPanning = false
        didScaleDuringMultiTouch = false
        didNavigatePageDuringGesture = false
        gestureStartBoundaryState = null
      }
    }
    return true
  }

  /**
   * Allows smooth touch/stylus scrolling when starting a drag in the surround margin outside the
   * active page paper (where ink would be clipped anyway) without interfering with in-page writing
   * or Lasso handles.
   */
  private fun shouldPanFromMarginOrBezel(
    event: MotionEvent,
    effectiveTool: EditorTool,
    isStylus: Boolean,
  ): Boolean {
    if (isInfiniteCanvas || width <= 0 || height <= 0) return false
    val px = viewport.screenToPageX(event.x)
    val py = viewport.screenToPageY(event.y)

    mathInstrumentOverlay.activeInstrument?.let { instrument ->
      if (MathInstrumentEngine.hitTest(instrument, px, py, viewport.state.scale) != MathHitZone.NONE) {
        return false
      }
    }

    if (effectiveTool == EditorTool.LASSO) {
      if (isPointOnLassoSelectionOrHandle(px, py)) return false
      // Allow a 24pt halo around the paper for starting rectangular/freeform lasso marquees
      return px < -24f || px > pageWidthPt + 24f || py < -24f || py > pageHeightPt + 24f
    }

    // Any touch or stylus down in the gray surround outside the paper scrolls the page strip
    val isOutsidePaper = px < 0f || px > pageWidthPt || py < 0f || py > pageHeightPt
    if (isOutsidePaper) return true

    // For non-stylus finger/mouse touch, starting right on the outer 16dp horizontal viewport bezel
    // (or bottom bezel on the final page) allows swipe navigation / edge-drag creation without interfering with ink
    if (!isStylus) {
      val bezelPx = 16f * resources.displayMetrics.density.coerceIn(1f, 3.5f)
      val atHorizontalBezel = event.x <= bezelPx || event.x >= width - bezelPx
      val atBottomCreationBezel = canCreatePageByEdgeDrag &&
        pageNavigationDirection == PageNavigationDirection.VERTICAL &&
        event.y >= height - bezelPx
      if (atHorizontalBezel || atBottomCreationBezel) return true
    }

    return false
  }

  private fun isPointOnLassoSelectionOrHandle(px: Float, py: Float): Boolean {
    val bounds = selectionState.bounds ?: return false
    if (selectionState.isEmpty) return false
    val invScale = 1f / viewport.state.scale.coerceAtLeast(0.25f)
    val pad = 8f * invScale
    val handleHit = 20f * invScale
    val rotX = bounds.centerX
    val rotY = bounds.top - pad - 22f * invScale
    if (hypot(px - rotX, py - rotY) <= handleHit) return true
    val resX = bounds.right + pad
    val resY = bounds.bottom + pad
    if (hypot(px - resX, py - resY) <= handleHit) return true
    return px in (bounds.left - pad)..(bounds.right + pad) && py in (bounds.top - pad)..(bounds.bottom + pad)
  }

  private fun beginSingleTouchPan(downX: Float, downY: Float) {
    isPanning = true
    panDownX = downX
    panDownY = downY
    panMovedDistance = 0f
    lastPanX = downX
    lastPanY = downY
    gestureStartBoundaryState = PageNavigationEngine.captureGestureStartBoundaryState(
      activePageIndex = activePageIndex,
      totalPageCount = totalPageCount,
      viewport = viewport.state,
      viewWidthPx = width.toFloat(),
      viewHeightPx = height.toFloat(),
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
    )
  }

  private fun shouldRejectAsPalm(event: MotionEvent, isStylus: Boolean): Boolean {
    if (isStylus) return false
    if (stylusOnlyDrawing || palmRejection == PalmRejectionSensitivity.HIGH) return true
    if (palmRejection == PalmRejectionSensitivity.OFF) return false

    val sinceStylusMs = System.currentTimeMillis() - lastStylusTimeMs
    if (lastStylusTimeMs > 0L && sinceStylusMs < 750L) return true
    val palmTouchMajorThresholdPx = 38f * resources.displayMetrics.density.coerceIn(0.75f, 4.0f)
    if (event.touchMajor > palmTouchMajorThresholdPx) return true
    return false
  }

  private fun handleMultiTouchPan(event: MotionEvent) {
    when (event.actionMasked) {
      MotionEvent.ACTION_POINTER_DOWN -> {
        interruptActivePageTransition(preserveCarryoverForDrag = true)
        isPanning = true
        isMultiTouchPanning = true
        hasFinishedCurrentPanGesture = false
        val cx = centroidX(event)
        val cy = centroidY(event)
        lastPanX = cx
        lastPanY = cy
        multiPanStartX = cx
        multiPanStartY = cy
        multiPanVelocityX = 0f
        lastMultiPanEventTimeMs = event.eventTime
        if (gestureStartBoundaryState == null) {
          gestureStartBoundaryState = PageNavigationEngine.captureGestureStartBoundaryState(
            activePageIndex = activePageIndex,
            totalPageCount = totalPageCount,
            viewport = viewport.state,
            viewWidthPx = width.toFloat(),
            viewHeightPx = height.toFloat(),
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
          )
        }
        resetEdgeDragPreview()
      }
      MotionEvent.ACTION_MOVE -> {
        val cx = centroidX(event)
        val cy = centroidY(event)
        val dtMs = (event.eventTime - lastMultiPanEventTimeMs).coerceAtLeast(1L)
        if (dtMs in 1L..250L) {
          val instantVx = ((cx - lastPanX) / dtMs.toFloat()) * 1000f
          multiPanVelocityX = multiPanVelocityX * 0.4f + instantVx * 0.6f
        }
        lastMultiPanEventTimeMs = event.eventTime

        if (isPanning && !scaleDetector.isInProgress) {
          // If this multi-touch gesture already performed pinch-zooming and we are in Single Page Mode,
          // keep the single page cleanly centered without pan jitter or triggering page navigation mode.
          if (!(didScaleDuringMultiTouch && currentPageLayoutMode() == PageLayoutMode.SINGLE_PAGE)) {
            applyPanStep(
              dx = cx - lastPanX,
              dy = cy - lastPanY,
              totalDx = cx - multiPanStartX,
              totalDy = cy - multiPanStartY,
              evaluateEdgeOverscroll = !didScaleDuringMultiTouch,
            )
            invalidate()
          }
        }
        lastPanX = cx
        lastPanY = cy
      }
      MotionEvent.ACTION_POINTER_UP -> {
        if (event.pointerCount <= 2) {
          if (!hasFinishedCurrentPanGesture) {
            hasFinishedCurrentPanGesture = true
            finishPanNavigationOrEdgeDrag(
              totalDx = lastPanX - multiPanStartX,
              totalDy = lastPanY - multiPanStartY,
              velocityXPxPerSec = multiPanVelocityX,
              allowSwipe = !didScaleDuringMultiTouch,
            )
          }
          isPanning = false
          isMultiTouchPanning = false
        }
      }
    }
  }

  private fun applyPanStep(
    dx: Float,
    dy: Float,
    totalDx: Float,
    totalDy: Float,
    evaluateEdgeOverscroll: Boolean,
  ) {
    val step = PageNavigationEngine.applyScrollDelta(
      currentViewport = viewport.state,
      dxPx = dx,
      dyPx = dy,
      viewWidthPx = width.toFloat(),
      viewHeightPx = height.toFloat(),
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
      activePageIndex = activePageIndex,
      totalPageCount = totalPageCount,
      direction = pageNavigationDirection,
      isInfiniteCanvas = isInfiniteCanvas,
      prevPageWidthPt = prevPageSnapshot?.widthPt ?: pageWidthPt,
      prevPageHeightPt = prevPageSnapshot?.heightPt ?: pageHeightPt,
      nextPageWidthPt = nextPageSnapshot?.widthPt ?: pageWidthPt,
      nextPageHeightPt = nextPageSnapshot?.heightPt ?: pageHeightPt,
    )

    viewport.restore(step.viewport)

    if (step.pageChanged && step.activePageIndex != activePageIndex) {
      val goingForward = step.activePageIndex > activePageIndex
      val targetSnap = if (goingForward) nextPageSnapshot else prevPageSnapshot
      didNavigatePageDuringGesture = true
      resetEdgeDragPreview()

      if (targetSnap != null) {
        // Optimistically swap in the neighbor page snapshot so the current frame has zero flicker
        val oldActiveSnap = AdjacentPageSnapshot(
          pageId = currentPageId,
          pageIndex = activePageIndex,
          widthPt = pageWidthPt,
          heightPt = pageHeightPt,
          templateId = templateId,
          paperColorArgb = paperColorArgb,
          payload = pagePayload,
          backgroundBitmap = backgroundPageBitmap,
        )
        currentPageId = targetSnap.pageId
        activePageIndex = step.activePageIndex
        pageWidthPt = targetSnap.widthPt
        pageHeightPt = targetSnap.heightPt
        templateId = targetSnap.templateId
        paperColorArgb = targetSnap.paperColorArgb
        pagePayload = targetSnap.payload ?: PageContentPayload(pageId = targetSnap.pageId, documentId = pagePayload.documentId)
        backgroundPageBitmap = targetSnap.backgroundBitmap
        selectionState = SelectionState()
        cacheDirty = true
        if (goingForward) {
          prevPageSnapshot = oldActiveSnap
          nextPageSnapshot = null
        } else {
          nextPageSnapshot = oldActiveSnap
          prevPageSnapshot = null
        }
      } else {
        activePageIndex = step.activePageIndex
      }

      lastPageNavigationAtMs = System.currentTimeMillis()
      onContinuousPageChanged?.invoke(step.activePageIndex, viewport.state)
      if (!didScaleDuringMultiTouch) {
        onPagePanInteraction?.invoke()
      }
      return
    }

    onViewportChanged?.invoke(viewport.state)

    if (!isInfiniteCanvas && step.layoutMode == PageLayoutMode.SINGLE_PAGE) {
      val metrics = currentSinglePageMetrics()
      val swipeOffsetPx = viewport.state.offsetX - metrics.activeCenteredX
      emitSinglePageTransitionProgress(
        progress = SinglePageSwipeTransitionEngine.normalizeProgress(swipeOffsetPx, metrics),
      )
    }

    if (evaluateEdgeOverscroll) {
      evaluateEdgeDragOverscroll(totalDx, totalDy)
    }
  }

  private fun evaluateEdgeDragOverscroll(totalDx: Float, totalDy: Float) {
    if (!canCreatePageByEdgeDrag || (System.currentTimeMillis() - lastPageNavigationAtMs) < 450L) {
      resetEdgeDragPreview()
      return
    }
    val evaluation = PageNavigationEngine.evaluateEdgeDragOverscroll(
      activePageIndex = activePageIndex,
      totalPageCount = totalPageCount,
      isReadOnly = isReadOnly,
      isInfiniteCanvas = isInfiniteCanvas,
      didNavigateDuringGesture = didNavigatePageDuringGesture,
      didScaleDuringGesture = didScaleDuringMultiTouch,
      startState = gestureStartBoundaryState,
      totalDxPx = totalDx,
      totalDyPx = totalDy,
      density = resources.displayMetrics.density,
      direction = pageNavigationDirection,
    )

    if (evaluation.direction != activeEdgeDragDirection || abs(evaluation.progress - activeEdgeDragProgress) > 0.02f) {
      activeEdgeDragDirection = evaluation.direction
      activeEdgeDragProgress = evaluation.progress
      onEdgeDragProgress?.invoke(evaluation.direction, evaluation.progress)
    }
  }

  private fun resetEdgeDragPreview() {
    if (activeEdgeDragDirection != EdgeDragDirection.NONE || activeEdgeDragProgress != 0f) {
      activeEdgeDragDirection = EdgeDragDirection.NONE
      activeEdgeDragProgress = 0f
      onEdgeDragProgress?.invoke(EdgeDragDirection.NONE, 0f)
    }
  }

  private fun finishPanNavigationOrEdgeDrag(
    totalDx: Float,
    totalDy: Float,
    velocityXPxPerSec: Float = 0f,
    allowSwipe: Boolean,
  ) {
    val commitDir = activeEdgeDragDirection
    val commitProgress = activeEdgeDragProgress
    resetEdgeDragPreview()

    if (isInfiniteCanvas) {
      if (hypot(totalDx, totalDy) > 36f) {
        onPagePanInteraction?.invoke()
      }
      return
    }

    // 1. Intentional page creation at the final page boundary (never if we navigated during this gesture)
    if (allowSwipe &&
      canCreatePageByEdgeDrag &&
      !didNavigatePageDuringGesture &&
      !hasCommittedEdgeDragInGesture &&
      PageNavigationEngine.canCreatePageByEdgeDrag(activePageIndex, totalPageCount, isReadOnly, isInfiniteCanvas) &&
      commitDir != EdgeDragDirection.NONE &&
      commitProgress >= 1.0f
    ) {
      hasCommittedEdgeDragInGesture = true
      if (currentPageLayoutMode() == PageLayoutMode.SINGLE_PAGE) {
        animateSinglePageToOffset(
          targetOffsetPx = 0f,
          targetDelta = 0,
          durationMs = SinglePageSwipeTransitionEngine.MIN_CANCEL_DURATION_MS,
        )
      } else {
        settleViewportWithinActivePageBounds(animated = true)
      }
      onEdgeDragCommit?.invoke(commitDir)
      return
    }

    // 2. Single Page Mode (<= 100% zoom): smooth velocity + distance driven slide to destination or back to center
    if (currentPageLayoutMode() == PageLayoutMode.SINGLE_PAGE) {
      val metrics = currentSinglePageMetrics()
      val currentOffsetPx = viewport.state.offsetX - metrics.activeCenteredX
      val decision = if (allowSwipe && !didNavigatePageDuringGesture) {
        SinglePageSwipeTransitionEngine.decideSwipeReleaseOutcome(
          swipeOffsetPx = currentOffsetPx,
          velocityXPxPerSec = velocityXPxPerSec,
          totalDyPx = totalDy,
          activePageIndex = activePageIndex,
          totalPageCount = totalPageCount,
          metrics = metrics,
          density = resources.displayMetrics.density,
        )
      } else {
        SinglePageSwipeDecision(
          targetDelta = 0,
          targetOffsetPx = 0f,
          durationMs = SinglePageSwipeTransitionEngine.computeCancelDurationMs(
            currentDisplacementPx = currentOffsetPx,
            stridePx = max(metrics.forwardStridePx, metrics.backwardStridePx),
          ),
        )
      }

      if (decision.isCommitNavigation) {
        lastPageNavigationAtMs = System.currentTimeMillis()
      }
      animateSinglePageToOffset(
        targetOffsetPx = decision.targetOffsetPx,
        targetDelta = decision.targetDelta,
        durationMs = decision.durationMs,
      )
      if (!didScaleDuringMultiTouch && (hypot(totalDx, totalDy) > 36f || decision.isCommitNavigation)) {
        onPagePanInteraction?.invoke()
      }
      return
    }

    // 3. Continuous Horizontal Pages Mode (>= 101% zoom): smooth settle without abrupt snapping
    settleViewportWithinActivePageBounds(animated = true)

    // Strictly isolate Zoom mode from Page Navigation mode: zooming must NEVER activate Page Navigation bar!
    if (!didScaleDuringMultiTouch && (hypot(totalDx, totalDy) > 36f || didNavigatePageDuringGesture)) {
      onPagePanInteraction?.invoke()
    }
  }

  private fun settleViewportWithinActivePageBounds(animated: Boolean = false) {
    if (isInfiniteCanvas || width <= 0 || height <= 0) return
    val settled = PageNavigationEngine.settleViewportToPageBounds(
      currentViewport = viewport.state,
      viewWidthPx = width.toFloat(),
      viewHeightPx = height.toFloat(),
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
      isInfiniteCanvas = false,
    )
    if (settled == viewport.state) return

    if (!animated) {
      viewport.restore(settled)
      onViewportChanged?.invoke(viewport.state)
      invalidate()
      return
    }

    continuousSettleAnimator?.cancel()
    val startVp = viewport.state
    val dist = hypot(settled.offsetX - startVp.offsetX, settled.offsetY - startVp.offsetY)
    val durationMs = SinglePageSwipeTransitionEngine.computeCancelDurationMs(dist, width.toFloat().coerceAtLeast(1f))
    continuousSettleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = durationMs
      interpolator = null
      addUpdateListener { anim ->
        val eased = SinglePageSwipeTransitionEngine.evaluateCubicOut(anim.animatedFraction)
        val vp = ViewportState(
          scale = startVp.scale,
          offsetX = startVp.offsetX + (settled.offsetX - startVp.offsetX) * eased,
          offsetY = startVp.offsetY + (settled.offsetY - startVp.offsetY) * eased,
        )
        viewport.restore(vp)
        onViewportChanged?.invoke(vp)
        invalidate()
      }
      addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
          if (continuousSettleAnimator === animation) {
            continuousSettleAnimator = null
          }
        }
      })
      start()
    }
  }

  private fun currentSinglePageMetrics(): SinglePageHorizontalMetrics =
    SinglePageSwipeTransitionEngine.computeMetrics(
      viewWidthPx = width.toFloat(),
      viewHeightPx = height.toFloat(),
      scale = viewport.state.scale,
      activeWidthPt = pageWidthPt,
      activeHeightPt = pageHeightPt,
      prevWidthPt = prevPageSnapshot?.widthPt ?: pageWidthPt,
      prevHeightPt = prevPageSnapshot?.heightPt ?: pageHeightPt,
      nextWidthPt = nextPageSnapshot?.widthPt ?: pageWidthPt,
      nextHeightPt = nextPageSnapshot?.heightPt ?: pageHeightPt,
    )

  private fun currentSinglePageSwipeOffsetPx(): Float {
    if (isInfiniteCanvas || width <= 0 || height <= 0) return 0f
    if (currentPageLayoutMode() != PageLayoutMode.SINGLE_PAGE) return 0f
    return viewport.state.offsetX - currentSinglePageMetrics().activeCenteredX
  }

  private fun emitSinglePageTransitionProgress(
    progress: Float,
    committedTargetPageIndex: Int? = null,
    force: Boolean = false,
  ) {
    val clamped = progress.coerceIn(-1f, 1f)
    if (force || committedTargetPageIndex != null ||
      abs(clamped - lastEmittedTransitionProgress) > 0.0008f ||
      (clamped == 0f && lastEmittedTransitionProgress != 0f)
    ) {
      lastEmittedTransitionProgress = clamped
      onSinglePageTransitionProgressChanged?.invoke(clamped, committedTargetPageIndex)
    }
  }

  private fun cancelAnimatorsOnly() {
    singlePageTransitionAnimator?.cancel()
    singlePageTransitionAnimator = null
    animatingTargetDelta = 0
    animatingTargetOffsetPx = 0f
    continuousSettleAnimator?.cancel()
    continuousSettleAnimator = null
  }

  /**
   * Gracefully interrupts an in-flight horizontal page transition when the user starts another
   * gesture (rapid repeated swipe or pinch zoom) with `0.0px` visual jump.
   */
  private fun interruptActivePageTransition(preserveCarryoverForDrag: Boolean) {
    continuousSettleAnimator?.cancel()
    continuousSettleAnimator = null

    val activeAnim = singlePageTransitionAnimator ?: return
    val wasCommittingDelta = animatingTargetDelta
    val committedTargetOffset = animatingTargetOffsetPx
    val liveOffset = currentSinglePageSwipeOffsetPx()

    animatingTargetDelta = 0
    animatingTargetOffsetPx = 0f
    singlePageTransitionAnimator = null
    activeAnim.cancel()

    if (wasCommittingDelta != 0) {
      val carryover = if (preserveCarryoverForDrag) {
        SinglePageSwipeTransitionEngine.computeInterruptedSwipeCarryoverOffset(
          currentSwipeOffsetPx = liveOffset,
          committedTargetOffsetPx = committedTargetOffset,
        )
      } else {
        0f
      }
      commitSinglePageTransitionToAdjacentPage(
        delta = wasCommittingDelta,
        carryoverOffsetPx = carryover,
      )
    } else if (!preserveCarryoverForDrag && !isInfiniteCanvas && width > 0 && height > 0 &&
      currentPageLayoutMode() == PageLayoutMode.SINGLE_PAGE
    ) {
      val centered = PageNavigationEngine.computeCenteredSinglePageViewport(
        scale = viewport.state.scale,
        viewWidthPx = width.toFloat(),
        viewHeightPx = height.toFloat(),
        pageWidthPt = pageWidthPt,
        pageHeightPt = pageHeightPt,
      )
      viewport.restore(centered)
      emitSinglePageTransitionProgress(0f, force = true)
    }
  }

  private fun animateSinglePageToOffset(
    targetOffsetPx: Float,
    targetDelta: Int,
    durationMs: Long,
  ) {
    cancelAnimatorsOnly()
    if (isInfiniteCanvas || width <= 0 || height <= 0) return

    val metrics = currentSinglePageMetrics()
    val startOffsetPx = viewport.state.offsetX - metrics.activeCenteredX
    val startOffsetY = viewport.state.offsetY

    if (abs(targetOffsetPx - startOffsetPx) < 0.75f && abs(metrics.activeCenteredY - startOffsetY) < 0.75f) {
      if (targetDelta != 0) {
        commitSinglePageTransitionToAdjacentPage(delta = targetDelta, carryoverOffsetPx = 0f)
      } else {
        val centered = SinglePageSwipeTransitionEngine.buildSinglePageViewport(
          scale = viewport.state.scale,
          metrics = metrics,
          swipeOffsetPx = 0f,
        )
        viewport.restore(centered)
        onViewportChanged?.invoke(centered)
        emitSinglePageTransitionProgress(0f, force = true)
        invalidate()
      }
      return
    }

    animatingTargetDelta = targetDelta
    animatingTargetOffsetPx = targetOffsetPx
    var wasCancelled = false

    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = durationMs.coerceIn(110L, 320L)
      interpolator = null
      addUpdateListener { anim ->
        val eased = SinglePageSwipeTransitionEngine.evaluateCubicOut(anim.animatedFraction)
        val curOffsetX = startOffsetPx + (targetOffsetPx - startOffsetPx) * eased
        val curOffsetY = startOffsetY + (metrics.activeCenteredY - startOffsetY) * eased
        val frameVp = SinglePageSwipeTransitionEngine.buildSinglePageViewport(
          scale = viewport.state.scale,
          metrics = metrics,
          swipeOffsetPx = curOffsetX,
          verticalOffsetPx = curOffsetY,
        )
        viewport.restore(frameVp)
        emitSinglePageTransitionProgress(
          progress = SinglePageSwipeTransitionEngine.normalizeProgress(curOffsetX, metrics),
        )
        invalidate()
      }
      addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationCancel(animation: Animator) {
          wasCancelled = true
        }

        override fun onAnimationEnd(animation: Animator) {
          if (singlePageTransitionAnimator === animation) {
            singlePageTransitionAnimator = null
            animatingTargetDelta = 0
            animatingTargetOffsetPx = 0f
          }
          if (wasCancelled) return

          if (targetDelta != 0) {
            commitSinglePageTransitionToAdjacentPage(delta = targetDelta, carryoverOffsetPx = 0f)
          } else {
            val centered = SinglePageSwipeTransitionEngine.buildSinglePageViewport(
              scale = viewport.state.scale,
              metrics = metrics,
              swipeOffsetPx = 0f,
            )
            viewport.restore(centered)
            onViewportChanged?.invoke(centered)
            emitSinglePageTransitionProgress(0f, force = true)
            invalidate()
          }
        }
      })
    }
    singlePageTransitionAnimator = animator
    animator.start()
  }

  /**
   * Optimistically commits a completed (or rapid-swipe interrupted) Single Page Mode transition
   * with zero blank frames, zero flash, and exact `0.0px` screen coordinate continuity.
   */
  private fun commitSinglePageTransitionToAdjacentPage(
    delta: Int,
    carryoverOffsetPx: Float = 0f,
  ) {
    val targetIndex = activePageIndex + delta
    if (targetIndex !in 0 until totalPageCount) {
      val centered = PageNavigationEngine.computeCenteredSinglePageViewport(
        scale = viewport.state.scale,
        viewWidthPx = width.toFloat(),
        viewHeightPx = height.toFloat(),
        pageWidthPt = pageWidthPt,
        pageHeightPt = pageHeightPt,
      )
      viewport.restore(centered)
      emitSinglePageTransitionProgress(0f, force = true)
      invalidate()
      return
    }

    val goingForward = delta > 0
    val targetSnap = if (goingForward) nextPageSnapshot else prevPageSnapshot
    val oldActiveSnap = AdjacentPageSnapshot(
      pageId = currentPageId,
      pageIndex = activePageIndex,
      widthPt = pageWidthPt,
      heightPt = pageHeightPt,
      templateId = templateId,
      paperColorArgb = paperColorArgb,
      payload = pagePayload,
      backgroundBitmap = backgroundPageBitmap,
    )

    if (targetSnap != null) {
      currentPageId = targetSnap.pageId
      activePageIndex = targetIndex
      pageWidthPt = targetSnap.widthPt
      pageHeightPt = targetSnap.heightPt
      templateId = targetSnap.templateId
      paperColorArgb = targetSnap.paperColorArgb
      pagePayload = targetSnap.payload ?: PageContentPayload(
        pageId = targetSnap.pageId,
        documentId = pagePayload.documentId,
      )
      backgroundPageBitmap = targetSnap.backgroundBitmap
      selectionState = SelectionState()
      cacheDirty = true

      // Swap neighbor slots & recycle obsolete far-side cache bitmap cleanly
      if (goingForward) {
        prevPageSnapshot = oldActiveSnap
        nextPageSnapshot = null
        recyclePrevNeighborCache()
        // Move old active bitmap? Keep fresh neighbor cache rebuild deterministic & safe
        recycleNextNeighborCache()
      } else {
        nextPageSnapshot = oldActiveSnap
        prevPageSnapshot = null
        recycleNextNeighborCache()
        recyclePrevNeighborCache()
      }
    } else {
      activePageIndex = targetIndex
      cacheDirty = true
    }

    val aligned = PageNavigationEngine.computeAlignedViewportForPageChange(
      currentViewport = viewport.state,
      viewWidthPx = width.toFloat(),
      viewHeightPx = height.toFloat(),
      targetPageWidthPt = pageWidthPt,
      targetPageHeightPt = pageHeightPt,
      goingForward = goingForward,
    )
    val finalVp = if (abs(carryoverOffsetPx) > 0.5f) {
      aligned.copy(offsetX = aligned.offsetX + carryoverOffsetPx)
    } else {
      aligned
    }
    viewport.restore(finalVp)

    // Hold Cast View at the exact completed endpoint (-1f or +1f) until ViewModel delivers
    // the new activePageIndex snapshot so there is ZERO 1-frame page mismatch on the shared display!
    val endpointProgress = if (goingForward) -1f else 1f
    emitSinglePageTransitionProgress(
      progress = endpointProgress,
      committedTargetPageIndex = targetIndex,
      force = true,
    )

    lastPageNavigationAtMs = System.currentTimeMillis()
    val continuousCallback = onContinuousPageChanged
    if (continuousCallback != null) {
      continuousCallback(targetIndex, aligned)
    } else {
      onViewportChanged?.invoke(aligned)
      onPageNavigationGesture?.invoke(delta)
    }
    invalidate()
  }

  private fun obtainAndResetVelocityTracker(event: MotionEvent) {
    val tracker = velocityTracker ?: VelocityTracker.obtain().also { velocityTracker = it }
    tracker.clear()
    tracker.addMovement(event)
  }

  private fun computeAndRecycleVelocityTrackerX(event: MotionEvent): Float {
    val tracker = velocityTracker ?: return 0f
    tracker.addMovement(event)
    tracker.computeCurrentVelocity(1000, 12000f)
    val vx = tracker.xVelocity
    recycleVelocityTracker()
    return vx
  }

  private fun recycleVelocityTracker() {
    velocityTracker?.recycle()
    velocityTracker = null
  }

  // region Inline Laser Pointer (PowerPoint Dot + Writable Mode with Shared 5s Timer — Never Saved)
  private fun startLaserPointer(event: MotionEvent) {
    isLaserActive = true
    removeCallbacks(laserExpiryRunnable)
    val now = System.currentTimeMillis()
    val px = viewport.screenToPageX(event.x)
    val py = viewport.screenToPageY(event.y)
    laserOverlay = when (laserPointerMode) {
      LaserPointerMode.POINTER -> SharedLaserTimerEngine.updatePointerDot(
        current = laserOverlay,
        pageX = px,
        pageY = py,
        colorArgb = laserColorArgb,
        nowMs = now,
      )
      LaserPointerMode.WRITABLE -> SharedLaserTimerEngine.startWritableStroke(
        current = laserOverlay,
        pageX = px,
        pageY = py,
        colorArgb = laserColorArgb,
        nowMs = now,
      )
    }
    notifyLaserOverlayChanged()
    postInvalidateOnAnimation()
  }

  private fun continueLaserPointer(event: MotionEvent) {
    val now = System.currentTimeMillis()
    when (laserPointerMode) {
      LaserPointerMode.POINTER -> {
        val px = viewport.screenToPageX(event.x)
        val py = viewport.screenToPageY(event.y)
        laserOverlay = SharedLaserTimerEngine.updatePointerDot(
          current = laserOverlay,
          pageX = px,
          pageY = py,
          colorArgb = laserColorArgb,
          nowMs = now,
        )
      }
      LaserPointerMode.WRITABLE -> {
        var updated = laserOverlay
        for (h in 0 until event.historySize) {
          val hx = viewport.screenToPageX(event.getHistoricalX(h))
          val hy = viewport.screenToPageY(event.getHistoricalY(h))
          updated = SharedLaserTimerEngine.continueWritableStroke(
            current = updated,
            pageX = hx,
            pageY = hy,
            colorArgb = laserColorArgb,
            nowMs = now,
          )
        }
        val px = viewport.screenToPageX(event.x)
        val py = viewport.screenToPageY(event.y)
        laserOverlay = SharedLaserTimerEngine.continueWritableStroke(
          current = updated,
          pageX = px,
          pageY = py,
          colorArgb = laserColorArgb,
          nowMs = now,
        )
      }
    }
    notifyLaserOverlayChanged()
    postInvalidateOnAnimation()
  }

  private fun finishLaserPointer() {
    isLaserActive = false
    val now = System.currentTimeMillis()
    laserOverlay = when (laserPointerMode) {
      LaserPointerMode.POINTER -> SharedLaserTimerEngine.clearPointerDot(laserOverlay, now)
      LaserPointerMode.WRITABLE -> SharedLaserTimerEngine.finishWritableStroke(laserOverlay, now)
    }
    scheduleSharedLaserExpiryIfNeeded(now)
    notifyLaserOverlayChanged()
    postInvalidateOnAnimation()
  }

  private fun scheduleSharedLaserExpiryIfNeeded(nowMs: Long) {
    removeCallbacks(laserExpiryRunnable)
    if (laserOverlay.writablePoints.isEmpty() || laserOverlay.isActivelyWriting) return
    val remainingMs = SharedLaserTimerEngine.remainingTimerMs(laserOverlay, nowMs)
    if (remainingMs <= 0L) {
      post(laserExpiryRunnable)
      return
    }
    val wakeDelayMs = if (remainingMs > SharedLaserTimerEngine.SIMULTANEOUS_FADE_OUT_MS) {
      (remainingMs - SharedLaserTimerEngine.SIMULTANEOUS_FADE_OUT_MS).coerceAtLeast(16L)
    } else {
      16L
    }
    postDelayed(laserExpiryRunnable, wakeDelayMs)
  }

  private fun notifyLaserOverlayChanged() {
    val empty = laserOverlay.isEmpty
    if (!empty || !lastEmittedLaserEmpty) {
      lastEmittedLaserEmpty = empty
      onLaserOverlayChanged?.invoke(laserOverlay)
      onLaserTrailUpdated?.invoke(laserOverlay.writablePoints)
    }
  }

  private fun drawLaserOverlay(canvas: Canvas, vpScale: Float) {
    if (laserOverlay.isEmpty) return
    val now = System.currentTimeMillis()
    val pruned = SharedLaserTimerEngine.pruneIfExpired(laserOverlay, now)
    if (pruned != laserOverlay) {
      laserOverlay = pruned
      notifyLaserOverlayChanged()
    }
    if (laserOverlay.isEmpty) return

    val baseScale = vpScale.coerceAtLeast(0.35f)
    val marksAlpha = SharedLaserTimerEngine.sharedMarksAlpha(laserOverlay, now)
    val writablePoints = laserOverlay.writablePoints

    if (writablePoints.isNotEmpty() && marksAlpha > 0.01f) {
      val glowWidth = (14.5f / baseScale).coerceIn(5.2f, 24f)
      val coreWidth = (4.6f / baseScale).coerceIn(2.1f, 9.0f)
      val innerHighlightWidth = (coreWidth * 0.42f).coerceAtLeast(1.1f)

      var idx = 0
      while (idx < writablePoints.size) {
        val curr = writablePoints[idx]
        val prev = if (idx > 0) writablePoints[idx - 1] else null
        val baseColor = curr.colorArgb.toInt()
        val r = Color.red(baseColor)
        val g = Color.green(baseColor)
        val b = Color.blue(baseColor)

        if (prev != null && !curr.isStrokeBreak) {
          laserGlowPaint.color = Color.argb((marksAlpha * 100f).toInt().coerceIn(0, 255), r, g, b)
          laserGlowPaint.strokeWidth = glowWidth
          canvas.drawLine(prev.pageX, prev.pageY, curr.pageX, curr.pageY, laserGlowPaint)

          laserCorePaint.color = Color.argb((marksAlpha * 246f).toInt().coerceIn(0, 255), r, g, b)
          laserCorePaint.strokeWidth = coreWidth
          canvas.drawLine(prev.pageX, prev.pageY, curr.pageX, curr.pageY, laserCorePaint)

          laserCorePaint.color = Color.argb((marksAlpha * 208f).toInt().coerceIn(0, 255), 255, 255, 255)
          laserCorePaint.strokeWidth = innerHighlightWidth
          canvas.drawLine(prev.pageX, prev.pageY, curr.pageX, curr.pageY, laserCorePaint)
        } else {
          val isIsolatedPoint = (idx + 1 >= writablePoints.size) || writablePoints[idx + 1].isStrokeBreak
          if (isIsolatedPoint) {
            laserDotPaint.color = Color.argb((marksAlpha * 100f).toInt().coerceIn(0, 255), r, g, b)
            canvas.drawCircle(curr.pageX, curr.pageY, glowWidth * 0.5f, laserDotPaint)

            laserDotPaint.color = Color.argb((marksAlpha * 246f).toInt().coerceIn(0, 255), r, g, b)
            canvas.drawCircle(curr.pageX, curr.pageY, coreWidth * 0.55f, laserDotPaint)
          }
        }
        idx++
      }

      if (!laserOverlay.isActivelyWriting) {
        val remainingMs = SharedLaserTimerEngine.remainingTimerMs(laserOverlay, now)
        if (remainingMs <= SharedLaserTimerEngine.SIMULTANEOUS_FADE_OUT_MS) {
          postInvalidateOnAnimation()
        } else {
          scheduleSharedLaserExpiryIfNeeded(now)
        }
      }
    }

    laserOverlay.pointerDot?.let { dot ->
      drawPowerPointLaserDot(canvas, dot, baseScale)
    }
  }

  private fun drawPowerPointLaserDot(
    canvas: Canvas,
    dot: LaserDotState,
    baseScale: Float,
  ) {
    val baseColor = dot.colorArgb.toInt()
    val r = Color.red(baseColor)
    val g = Color.green(baseColor)
    val b = Color.blue(baseColor)

    val outerHaloRadius = (15.5f / baseScale).coerceIn(6.2f, 25f)
    val midGlowRadius = (9.2f / baseScale).coerceIn(4.0f, 15f)
    val coreRadius = (5.2f / baseScale).coerceIn(2.5f, 9.2f)
    val specularRadius = (coreRadius * 0.48f).coerceAtLeast(1.3f)

    laserDotPaint.color = Color.argb(56, r, g, b)
    canvas.drawCircle(dot.pageX, dot.pageY, outerHaloRadius, laserDotPaint)

    laserDotPaint.color = Color.argb(134, r, g, b)
    canvas.drawCircle(dot.pageX, dot.pageY, midGlowRadius, laserDotPaint)

    laserDotPaint.color = Color.argb(255, r, g, b)
    canvas.drawCircle(dot.pageX, dot.pageY, coreRadius, laserDotPaint)

    laserDotPaint.color = Color.argb(245, 255, 255, 255)
    canvas.drawCircle(dot.pageX, dot.pageY, specularRadius, laserDotPaint)
  }
  // endregion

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
    emitLiveEditingOverlay()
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
        emitLiveEditingOverlay()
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

  // region Mathematical Instruments Interaction
  private fun startMathInstrumentInteraction(hitZone: MathHitZone, pageX: Float, pageY: Float) {
    val instrument = mathInstrumentOverlay.activeInstrument ?: return
    activeMathHitZone = hitZone
    mathDragStartPageX = pageX
    mathDragStartPageY = pageY
    mathOriginStartX = instrument.centerXPt
    mathOriginStartY = instrument.centerYPt
    mathInitialRotationDeg = instrument.rotationDeg
    mathInitialPointerAngleDeg = Math.toDegrees(
      atan2((pageY - instrument.centerYPt).toDouble(), (pageX - instrument.centerXPt).toDouble()),
    ).toFloat()

    if (hitZone == MathHitZone.COMPASS_SWEEP_HANDLE && instrument.type == MathInstrumentType.COMPASS) {
      val startDeg = MathInstrumentEngine.normalizeAngle(mathInitialPointerAngleDeg)
      compassLastSweepAngleDeg = startDeg
      val updated = instrument.copy(
        armAngleDeg = startDeg,
        activeCompassArcStartDeg = startDeg,
        activeCompassArcSweepDeg = 0f,
      )
      val label = "r ${String.format("%.1f", updated.radiusCm)} cm • 0°"
      updateLocalMathOverlay(
        mathInstrumentOverlay.copy(
          activeInstrument = updated,
          activeEdgeHighlightId = 0,
          liveMeasurementLabel = label,
        ),
      )
    } else if (hitZone == MathHitZone.PROTRACTOR_ARM_HANDLE && instrument.type == MathInstrumentType.PROTRACTOR) {
      updateLocalMathOverlay(
        mathInstrumentOverlay.copy(
          liveMeasurementLabel = "${instrument.armAngleDeg.roundToInt()}°",
        ),
      )
    } else {
      invalidate()
    }
  }

  private fun continueMathInstrumentInteraction(event: MotionEvent) {
    val instrument = mathInstrumentOverlay.activeInstrument ?: return
    val px = viewport.screenToPageX(event.x)
    val py = viewport.screenToPageY(event.y)

    when (activeMathHitZone) {
      MathHitZone.MOVE_BODY, MathHitZone.COMPASS_CENTER_HANDLE -> {
        val dx = px - mathDragStartPageX
        val dy = py - mathDragStartPageY
        val updated = instrument.copy(
          centerXPt = mathOriginStartX + dx,
          centerYPt = mathOriginStartY + dy,
        )
        val label = if (instrument.type == MathInstrumentType.COMPASS) {
          "r ${String.format("%.1f", updated.radiusCm)} cm"
        } else {
          null
        }
        updateLocalMathOverlay(
          mathInstrumentOverlay.copy(activeInstrument = updated, liveMeasurementLabel = label),
        )
      }

      MathHitZone.ROTATE_HANDLE -> {
        val currentAngle = Math.toDegrees(
          atan2((py - instrument.centerYPt).toDouble(), (px - instrument.centerXPt).toDouble()),
        ).toFloat()
        val delta = currentAngle - mathInitialPointerAngleDeg
        val rawRotation = MathInstrumentEngine.normalizeAngle(mathInitialRotationDeg + delta)
        val snappedRotation = MathInstrumentEngine.snapAngleDegrees(
          rawDeg = rawRotation,
          snappingEnabled = instrument.angleSnappingEnabled,
        )
        val updated = instrument.copy(rotationDeg = snappedRotation)
        val displayAngle = snappedRotation.roundToInt() % 360
        updateLocalMathOverlay(
          mathInstrumentOverlay.copy(
            activeInstrument = updated,
            liveMeasurementLabel = "$displayAngle°",
          ),
        )
      }

      MathHitZone.COMPASS_RADIUS_HANDLE -> {
        val dist = hypot(px - instrument.centerXPt, py - instrument.centerYPt)
        // Radius handle sits at ~62% of radius, or user can pull outward directly
        val desiredRadius = (dist / 0.62f).coerceIn(
          MathInstrumentEngine.MIN_RADIUS_PT,
          MathInstrumentEngine.MAX_RADIUS_PT,
        )
        val updated = instrument.copy(radiusPt = desiredRadius)
        updateLocalMathOverlay(
          mathInstrumentOverlay.copy(
            activeInstrument = updated,
            liveMeasurementLabel = "r ${String.format("%.1f", updated.radiusCm)} cm",
          ),
        )
      }

      MathHitZone.COMPASS_SWEEP_HANDLE -> {
        val pointerDeg = MathInstrumentEngine.normalizeAngle(
          Math.toDegrees(
            atan2((py - instrument.centerYPt).toDouble(), (px - instrument.centerXPt).toDouble()),
          ).toFloat(),
        )
        val stepDelta = MathInstrumentEngine.shortestSignedDeltaDeg(compassLastSweepAngleDeg, pointerDeg)
        compassLastSweepAngleDeg = pointerDeg
        val newSweep = (instrument.activeCompassArcSweepDeg + stepDelta).coerceIn(-360f, 360f)
        val updated = instrument.copy(
          armAngleDeg = pointerDeg,
          activeCompassArcSweepDeg = newSweep,
        )
        val sweptAbs = abs(newSweep).roundToInt().coerceAtMost(360)
        val label = if (sweptAbs >= MathInstrumentEngine.FULL_CIRCLE_SWEEP_THRESHOLD_DEG.roundToInt()) {
          "360° Circle • r ${String.format("%.1f", updated.radiusCm)} cm"
        } else {
          "$sweptAbs° Arc • r ${String.format("%.1f", updated.radiusCm)} cm"
        }
        updateLocalMathOverlay(
          mathInstrumentOverlay.copy(
            activeInstrument = updated,
            activeEdgeHighlightId = 0,
            liveMeasurementLabel = label,
          ),
        )
      }

      MathHitZone.PROTRACTOR_ARM_HANDLE -> {
        val local = MathInstrumentEngine.pageToLocal(instrument, px, py)
        val rawDeg = Math.toDegrees(atan2((-local.y).toDouble(), local.x.toDouble())).toFloat()
        val clampedDeg = rawDeg.coerceIn(0f, 180f)
        val snappedDeg = if (instrument.angleSnappingEnabled) {
          MathInstrumentEngine.snapAngleDegrees(
            rawDeg = clampedDeg,
            snappingEnabled = true,
            snapStepDeg = 5f,
            snapToleranceDeg = 2.2f,
          ).coerceIn(0f, 180f)
        } else {
          clampedDeg
        }
        val updated = instrument.copy(armAngleDeg = snappedDeg)
        updateLocalMathOverlay(
          mathInstrumentOverlay.copy(
            activeInstrument = updated,
            activeEdgeHighlightId = 2,
            liveMeasurementLabel = "${snappedDeg.roundToInt()}°",
          ),
        )
      }

      MathHitZone.NONE -> Unit
    }
  }

  private fun finishMathInstrumentInteraction() {
    val zone = activeMathHitZone
    activeMathHitZone = MathHitZone.NONE
    val instrument = mathInstrumentOverlay.activeInstrument ?: return

    if (zone == MathHitZone.COMPASS_SWEEP_HANDLE && instrument.type == MathInstrumentType.COMPASS) {
      val startDeg = instrument.activeCompassArcStartDeg
      val sweepDeg = instrument.activeCompassArcSweepDeg
      val clearedInstrument = instrument.copy(
        activeCompassArcStartDeg = null,
        activeCompassArcSweepDeg = 0f,
      )
      updateLocalMathOverlay(
        mathInstrumentOverlay.copy(
          activeInstrument = clearedInstrument,
          activeEdgeHighlightId = null,
          liveMeasurementLabel = null,
        ),
      )

      if (startDeg != null && abs(sweepDeg) >= 4f) {
        val before = pagePayload
        val strokeTool = activeEditorToolAsStrokeTool()
        val committed = MathInstrumentEngine.buildCompassCommittedGeometry(
          centerXPt = instrument.centerXPt,
          centerYPt = instrument.centerYPt,
          radiusPt = instrument.radiusPt,
          startAngleDeg = startDeg,
          sweepAngleDeg = sweepDeg,
          tool = strokeTool,
          colorArgb = activeColorArgb,
          strokeWidthPt = activeStrokeWidthPt,
          zIndex = LassoEngine.maxZIndex(before) + 1,
        )
        val circle = committed.fullCircleShape
        val arc = committed.arcStroke
        if (circle != null) {
          val after = before.copy(
            shapes = before.shapes + circle,
            updatedAtMs = System.currentTimeMillis(),
          )
          commitLocalMutation(before, after, "Compass circle")
        } else if (arc != null) {
          val after = before.copy(
            strokes = before.strokes + arc,
            updatedAtMs = System.currentTimeMillis(),
          )
          commitLocalMutation(before, after, "Compass arc")
        }
      }
    } else {
      updateLocalMathOverlay(
        mathInstrumentOverlay.copy(
          activeEdgeHighlightId = null,
          liveMeasurementLabel = null,
        ),
      )
    }
  }

  private fun updateLocalMathOverlay(updated: MathInstrumentOverlayState) {
    mathInstrumentOverlay = updated
    onMathInstrumentChanged?.invoke(updated)
  }

  private fun isMathEdgeSnapEligibleTool(): Boolean =
    activeTool == EditorTool.PEN ||
      activeTool == EditorTool.PENCIL ||
      activeTool == EditorTool.HIGHLIGHTER

  private fun isLockedMathEdgeStraight(): Boolean = when (lockedMathSnapInstrumentType) {
    MathInstrumentType.RULER,
    MathInstrumentType.TRIANGLE_45,
    MathInstrumentType.TRIANGLE_30_60,
    -> lockedMathSnapEdgeId != null
    MathInstrumentType.PROTRACTOR -> lockedMathSnapEdgeId == 1 || lockedMathSnapEdgeId == 2
    else -> false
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
    lockedMathSnapEdgeId = null
    lockedMathSnapInstrumentType = null
    mathSnapCumulativeAngleDeg = 0f
    activeStrokeStartMs = event.eventTime
    activePointerId = event.getPointerId(0)
    isDrawingStroke = true

    var px = viewport.screenToPageX(event.x)
    var py = viewport.screenToPageY(event.y)

    // Snap drawing start to active Mathematical Instrument edge/arc when stylus touches along an edge
    val instrument = mathInstrumentOverlay.activeInstrument
    if (instrument != null && isMathEdgeSnapEligibleTool()) {
      val tolerancePt = (18f / viewport.state.scale.coerceAtLeast(0.4f)).coerceIn(12f, 24f)
      val snap = MathInstrumentEngine.snapDrawingPoint(
        instrument = instrument,
        pageX = px,
        pageY = py,
        lockedEdgeId = null,
        snapTolerancePt = tolerancePt,
      )
      if (snap != null) {
        px = snap.snappedX
        py = snap.snappedY
        lockedMathSnapEdgeId = snap.edgeId
        lockedMathSnapInstrumentType = instrument.type
        mathSnapStartX = px
        mathSnapStartY = py
        mathSnapStartAngleDeg = snap.angleDeg
        mathSnapLastAngleDeg = snap.angleDeg
        updateLocalMathOverlay(
          mathInstrumentOverlay.copy(
            activeEdgeHighlightId = snap.edgeId,
            liveMeasurementLabel = if (isLockedMathEdgeStraight()) "0.0 cm" else "0°",
          ),
        )
      }
    }

    lastHoldAnchorX = px
    lastHoldAnchorY = py
    val tilt = event.getAxisValue(MotionEvent.AXIS_TILT, 0)
    activePoints.add(StrokePoint(px, py, event.pressure.coerceIn(0.08f, 1f), tilt, 0L))
    invalidate()
  }

  private fun continueDrawing(event: MotionEvent) {
    val idx = event.findPointerIndex(activePointerId)
    if (idx < 0) return

    val instrument = mathInstrumentOverlay.activeInstrument
    val lockedEdge = lockedMathSnapEdgeId

    fun mapDrawPoint(rawX: Float, rawY: Float): Pair<Float, Float> {
      if (instrument != null && lockedEdge != null) {
        val snap = MathInstrumentEngine.snapDrawingPoint(
          instrument = instrument,
          pageX = rawX,
          pageY = rawY,
          lockedEdgeId = lockedEdge,
          snapTolerancePt = 1000f,
        )
        if (snap != null) {
          if (!isLockedMathEdgeStraight()) {
            val step = MathInstrumentEngine.shortestSignedDeltaDeg(mathSnapLastAngleDeg, snap.angleDeg)
            mathSnapCumulativeAngleDeg += step
            mathSnapLastAngleDeg = snap.angleDeg
          }
          return snap.snappedX to snap.snappedY
        }
      }
      return rawX to rawY
    }

    // Preserve every high-frequency historical sample
    for (h in 0 until event.historySize) {
      val (hx, hy) = mapDrawPoint(
        viewport.screenToPageX(event.getHistoricalX(idx, h)),
        viewport.screenToPageY(event.getHistoricalY(idx, h)),
      )
      val hp = event.getHistoricalPressure(idx, h).coerceIn(0.08f, 1f)
      val ht = event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, idx, h)
      val dt = (event.getHistoricalEventTime(h) - activeStrokeStartMs).coerceAtLeast(0L)
      appendRawSample(StrokePoint(hx, hy, hp, ht, dt))
    }

    val (px, py) = mapDrawPoint(
      viewport.screenToPageX(event.getX(idx)),
      viewport.screenToPageY(event.getY(idx)),
    )
    val p = event.getPressure(idx).coerceIn(0.08f, 1f)
    val tilt = event.getAxisValue(MotionEvent.AXIS_TILT, idx)
    val dt = (event.eventTime - activeStrokeStartMs).coerceAtLeast(0L)
    appendRawSample(StrokePoint(px, py, p, tilt, dt))

    // Update live mathematical measurement badge while drawing along an instrument edge/arc
    if (instrument != null && lockedEdge != null) {
      val label = if (isLockedMathEdgeStraight()) {
        val distCm = MathInstrumentEngine.measureDistanceCm(mathSnapStartX, mathSnapStartY, px, py)
        "${String.format("%.1f", distCm)} cm"
      } else {
        "${abs(mathSnapCumulativeAngleDeg).roundToInt().coerceAtMost(360)}°"
      }
      if (mathInstrumentOverlay.liveMeasurementLabel != label) {
        updateLocalMathOverlay(
          mathInstrumentOverlay.copy(
            activeEdgeHighlightId = lockedEdge,
            liveMeasurementLabel = label,
          ),
        )
      }
    }

    // Explicit shape drag preview (skip hold-to-shape when snapped to a math instrument edge!)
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
    } else if (snappedPreviewShape == null && lockedEdge == null) {
      // Hold-to-snap timer reset if pointer moved significantly (prevents false triggers during handwriting)
      if (hypot(px - lastHoldAnchorX, py - lastHoldAnchorY) > 6f) {
        lastHoldAnchorX = px
        lastHoldAnchorY = py
        removeCallbacks(holdToShapeRunnable)
        if (holdToShapeEnabled || activeTool == EditorTool.SHAPE) {
          val delayMs = shapeRecognitionHoldMs.coerceIn(
            ShapeRecognizer.MIN_HOLD_THRESHOLD_MS,
            ShapeRecognizer.MAX_HOLD_THRESHOLD_MS,
          )
          postDelayed(holdToShapeRunnable, delayMs)
        }
      }
    }
    emitLiveEditingOverlay()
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

    val wasMathSnapped = lockedMathSnapEdgeId != null
    val wasStraightMathEdge = isLockedMathEdgeStraight()
    lockedMathSnapEdgeId = null
    lockedMathSnapInstrumentType = null
    if (wasMathSnapped && (mathInstrumentOverlay.activeEdgeHighlightId != null || mathInstrumentOverlay.liveMeasurementLabel != null)) {
      updateLocalMathOverlay(
        mathInstrumentOverlay.copy(
          activeEdgeHighlightId = null,
          liveMeasurementLabel = null,
        ),
      )
    }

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

    // 2. Check optional Writing Gestures when writing freely with Pen (never on math-snapped strokes)
    if (activeTool == EditorTool.PEN && !wasMathSnapped) {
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
          emitLiveEditingOverlay()
          invalidate()
          return
        }
        WritingGestureResult.None -> Unit
      }
    }

    // 3. Finalize InkStroke (Pen / Pencil / Highlighter)
    val strokeTool = activeEditorToolAsStrokeTool()
    val processedPoints = when {
      wasStraightMathEdge && activePoints.size >= 2 -> {
        // Produce an exact crisp straight line segment densely enough for partial erasing
        val start = activePoints.first()
        val end = activePoints.last()
        val segLen = hypot(end.x - start.x, end.y - start.y)
        val steps = max(4, (segLen / 5f).roundToInt().coerceAtMost(120))
        (0..steps).map { i ->
          val t = i.toFloat() / steps.toFloat()
          StrokePoint(
            x = start.x + (end.x - start.x) * t,
            y = start.y + (end.y - start.y) * t,
            pressure = ((start.pressure + end.pressure) * 0.5f).coerceIn(0.45f, 0.9f),
            dtMs = (end.dtMs * t).toLong(),
          )
        }
      }
      strokeTool == StrokeToolType.HIGHLIGHTER && straightLineHighlighter && activePoints.size >= 2 -> {
        listOf(activePoints.first(), activePoints.last())
      }
      else -> {
        val smoothed = StrokeGeometry.smoothPoints(activePoints, strokeSmoothing)
        StrokeGeometry.compressStrokePoints(smoothed, tolerancePt = 0.18f)
      }
    }

    val stroke = InkStroke(
      id = UUID.randomUUID().toString(),
      tool = strokeTool,
      colorArgb = activeColorArgb,
      baseWidthPt = activeStrokeWidthPt,
      alpha = if (strokeTool == StrokeToolType.HIGHLIGHTER) 0.34f else 1f,
      zIndex = LassoEngine.maxZIndex(before) + 1,
      points = processedPoints,
      isShapeSegment = wasMathSnapped,
    )
    activePoints.clear()
    snappedPreviewShape = null

    val after = before.copy(
      strokes = before.strokes + stroke,
      updatedAtMs = System.currentTimeMillis(),
    )
    commitLocalMutation(
      before,
      after,
      if (wasMathSnapped) "Draw guided geometry" else "Add ${strokeTool.name.lowercase()} stroke",
    )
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
    emitLiveEditingOverlay()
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
    emitLiveEditingOverlay()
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
    emitLiveEditingOverlay()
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
    emitLiveEditingOverlay()
    invalidate()
  }
  // endregion

  private fun commitLocalMutation(before: PageContentPayload, after: PageContentPayload, label: String) {
    pagePayload = after
    cacheDirty = true
    onPayloadMutated?.invoke(before, after, label)
    emitLiveEditingOverlay()
    invalidate()
  }

  private fun cancelActiveGesture() {
    removeCallbacks(holdToShapeRunnable)
    isDrawingStroke = false
    isDrawingTape = false
    if (activeMathHitZone != MathHitZone.NONE || lockedMathSnapEdgeId != null) {
      activeMathHitZone = MathHitZone.NONE
      lockedMathSnapEdgeId = null
      lockedMathSnapInstrumentType = null
      mathInstrumentOverlay.activeInstrument?.let { active ->
        val cleaned = active.copy(activeCompassArcStartDeg = null, activeCompassArcSweepDeg = 0f)
        updateLocalMathOverlay(
          mathInstrumentOverlay.copy(
            activeInstrument = cleaned,
            activeEdgeHighlightId = null,
            liveMeasurementLabel = null,
          ),
        )
      }
    }
    if (isLaserActive || laserOverlay.isActivelyWriting || laserOverlay.pointerDot != null) {
      val now = System.currentTimeMillis()
      isLaserActive = false
      laserOverlay = if (laserOverlay.writablePoints.isNotEmpty()) {
        SharedLaserTimerEngine.finishWritableStroke(laserOverlay, now)
      } else {
        SharedLaserTimerEngine.clearPointerDot(laserOverlay, now)
      }
      scheduleSharedLaserExpiryIfNeeded(now)
      notifyLaserOverlayChanged()
    }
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
    isMultiTouchPanning = false
    didNavigatePageDuringGesture = false
    gestureStartBoundaryState = null
    recycleVelocityTracker()
    if (!isInfiniteCanvas && width > 0 && height > 0 && currentPageLayoutMode() == PageLayoutMode.SINGLE_PAGE &&
      abs(currentSinglePageSwipeOffsetPx()) > 0.5f
    ) {
      animateSinglePageToOffset(
        targetOffsetPx = 0f,
        targetDelta = 0,
        durationMs = SinglePageSwipeTransitionEngine.MIN_CANCEL_DURATION_MS,
      )
    }
    resetEdgeDragPreview()
    emitLiveEditingOverlay()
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
    val desiredScale = when {
      viewport.state.scale >= 2.2f -> 2.0f
      else -> 1.5f
    }
    if (abs(cachedBitmapScale - desiredScale) > 0.1f && !isDrawingStroke && !isErasing && lassoDragMode == LassoDragMode.NONE) {
      cachedBitmapScale = desiredScale
    }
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
      CanvasObjectRenderer.drawPageObjects(
        canvas = offCanvas,
        payload = pagePayload,
        mediaBaseDir = mediaBaseDir,
        pageWidthPt = pageWidthPt,
        pageHeightPt = pageHeightPt,
      )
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
    whiteboardGridPaint.reset()
    whiteboardGridPaint.isAntiAlias = true
    whiteboardGridPaint.color = lineColor
    whiteboardGridPaint.strokeWidth = (1f / vpScale).coerceIn(0.6f, 3.2f)

    when (templateId) {
      PaperTemplateType.GRID.id, PaperTemplateType.SMALL_GRID.id, PaperTemplateType.GRAPH_ENGINEERING.id -> {
        var x = startX
        while (x <= rightPt) {
          canvas.drawLine(x, topPt, x, bottomPt, whiteboardGridPaint)
          x += step
        }
        var y = startY
        while (y <= bottomPt) {
          canvas.drawLine(leftPt, y, rightPt, y, whiteboardGridPaint)
          y += step
        }
      }
      PaperTemplateType.BLANK.id -> Unit
      else -> {
        // Default crisp dot grid across infinite world space
        whiteboardGridPaint.style = Paint.Style.FILL
        val dotRadius = (1.6f / vpScale).coerceIn(1.0f, 4.0f)
        var y = startY
        while (y <= bottomPt) {
          var x = startX
          while (x <= rightPt) {
            canvas.drawCircle(x, y, dotRadius, whiteboardGridPaint)
            x += step
          }
          y += step
        }
      }
    }

    // Subtle origin crosshair at (0, 0) for spatial orientation
    whiteboardOriginPaint.reset()
    whiteboardOriginPaint.isAntiAlias = true
    whiteboardOriginPaint.color = if (isDarkPaper) Color.argb(95, 148, 163, 184) else Color.argb(82, 31, 77, 216)
    whiteboardOriginPaint.strokeWidth = (1.4f / vpScale).coerceIn(0.9f, 3.5f)
    val arm = 18f / vpScale.coerceAtLeast(0.25f)
    canvas.drawLine(-arm, 0f, arm, 0f, whiteboardOriginPaint)
    canvas.drawLine(0f, -arm, 0f, arm, whiteboardOriginPaint)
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

  private fun neighborSnapshotCacheKey(snapshot: AdjacentPageSnapshot): String {
    val payloadHash = snapshot.payload?.hashCode() ?: 0
    return "${snapshot.pageId}:${snapshot.widthPt.toInt()}x${snapshot.heightPt.toInt()}:$payloadHash"
  }

  private fun ensureNeighborLayerBitmap(
    snapshot: AdjacentPageSnapshot,
    isPreviousSlot: Boolean,
  ): Bitmap? {
    val payload = snapshot.payload ?: return null
    if (payload.strokes.isEmpty() && payload.shapes.isEmpty() && payload.textBoxes.isEmpty() &&
      payload.images.isEmpty() && payload.tapes.isEmpty() && payload.hyperlinks.isEmpty()
    ) {
      return null
    }
    val key = neighborSnapshotCacheKey(snapshot)
    val existingKey = if (isPreviousSlot) prevNeighborCacheKey else nextNeighborCacheKey
    val existingBmp = if (isPreviousSlot) prevNeighborCacheBitmap else nextNeighborCacheBitmap
    if (existingKey == key && existingBmp != null && !existingBmp.isRecycled) {
      return existingBmp
    }

    val maxDim = 1024f
    val rawScale = min(1.25f, min(maxDim / snapshot.widthPt.coerceAtLeast(1f), maxDim / snapshot.heightPt.coerceAtLeast(1f)))
    val targetW = (snapshot.widthPt * rawScale).toInt().coerceIn(64, 1024)
    val targetH = (snapshot.heightPt * rawScale).toInt().coerceIn(64, 1024)

    val bmp = if (existingBmp != null && !existingBmp.isRecycled && existingBmp.width == targetW && existingBmp.height == targetH) {
      existingBmp.eraseColor(Color.TRANSPARENT)
      existingBmp
    } else {
      existingBmp?.recycle()
      Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    }

    val offCanvas = Canvas(bmp)
    offCanvas.save()
    offCanvas.scale(targetW / snapshot.widthPt.coerceAtLeast(1f), targetH / snapshot.heightPt.coerceAtLeast(1f))
    CanvasObjectRenderer.drawPageObjects(
      canvas = offCanvas,
      payload = payload,
      mediaBaseDir = mediaBaseDir,
      pageWidthPt = snapshot.widthPt,
      pageHeightPt = snapshot.heightPt,
    )
    offCanvas.restore()

    if (isPreviousSlot) {
      prevNeighborCacheKey = key
      prevNeighborCacheBitmap = bmp
    } else {
      nextNeighborCacheKey = key
      nextNeighborCacheBitmap = bmp
    }
    return bmp
  }

  private fun recyclePrevNeighborCache() {
    prevNeighborCacheBitmap?.recycle()
    prevNeighborCacheBitmap = null
    prevNeighborCacheKey = null
  }

  private fun recycleNextNeighborCache() {
    nextNeighborCacheBitmap?.recycle()
    nextNeighborCacheBitmap = null
    nextNeighborCacheKey = null
  }

  private fun drawAdjacentPageInStrip(
    canvas: Canvas,
    snapshot: AdjacentPageSnapshot,
    offsetXPt: Float,
    offsetYPt: Float,
    visibleWorldBounds: CanvasRect,
    isPreviousSlot: Boolean,
  ) {
    val pad = 12f
    val intersects = (offsetXPt + snapshot.widthPt + pad >= visibleWorldBounds.left) &&
      (offsetXPt - pad <= visibleWorldBounds.right) &&
      (offsetYPt + snapshot.heightPt + pad >= visibleWorldBounds.top) &&
      (offsetYPt - pad <= visibleWorldBounds.bottom)
    if (!intersects) return

    canvas.save()
    canvas.translate(offsetXPt, offsetYPt)

    // Page elevation shadow
    canvas.drawRoundRect(4f, 6f, snapshot.widthPt + 4f, snapshot.heightPt + 6f, 6f, 6f, shadowPaint)

    canvas.save()
    canvas.clipRect(0f, 0f, snapshot.widthPt, snapshot.heightPt)

    val bgBmp = snapshot.backgroundBitmap
    if (bgBmp != null && !bgBmp.isRecycled) {
      canvas.drawColor(Color.WHITE)
      canvas.drawBitmap(
        bgBmp,
        Rect(0, 0, bgBmp.width, bgBmp.height),
        RectF(0f, 0f, snapshot.widthPt, snapshot.heightPt),
        bitmapPaint,
      )
    } else {
      PaperTemplateRenderer.drawPaper(
        canvas = canvas,
        widthPt = snapshot.widthPt,
        heightPt = snapshot.heightPt,
        templateId = snapshot.templateId,
        paperColorArgb = snapshot.paperColorArgb,
      )
    }

    // Use bounded 2-slot cached bitmap for fast 60fps swipes & low-end device responsiveness
    val cachedNeighborBmp = ensureNeighborLayerBitmap(snapshot, isPreviousSlot = isPreviousSlot)
    if (cachedNeighborBmp != null && !cachedNeighborBmp.isRecycled) {
      canvas.save()
      canvas.scale(snapshot.widthPt / cachedNeighborBmp.width, snapshot.heightPt / cachedNeighborBmp.height)
      canvas.drawBitmap(cachedNeighborBmp, 0f, 0f, bitmapPaint)
      canvas.restore()
    }

    canvas.restore()
    canvas.restore()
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
      val visibleBounds = CanvasRect(
        left = viewport.screenToPageX(0f),
        top = viewport.screenToPageY(0f),
        right = viewport.screenToPageX(width.toFloat()),
        bottom = viewport.screenToPageY(height.toFloat()),
      )
      CanvasObjectRenderer.drawPageObjects(
        canvas = canvas,
        payload = pagePayload,
        mediaBaseDir = mediaBaseDir,
        visibleWorldBounds = visibleBounds,
      )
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
      if (mathInstrumentOverlay.isActive) {
        MathInstrumentRenderer.drawOverlay(
          canvas = canvas,
          overlay = mathInstrumentOverlay,
          viewportScale = vp.scale,
          showInteractiveHandles = true,
        )
      }
      drawLaserOverlay(canvas, vp.scale)

      canvas.restore()
      return
    }

    canvas.drawColor(canvasSurroundColor)

    canvas.save()
    canvas.translate(vp.offsetX, vp.offsetY)
    canvas.scale(vp.scale, vp.scale)

    val visibleWorldBounds = CanvasRect(
      left = viewport.screenToPageX(0f),
      top = viewport.screenToPageY(0f),
      right = viewport.screenToPageX(width.toFloat()),
      bottom = viewport.screenToPageY(height.toFloat()),
    )

    // Zoom-dependent page layout:
    // - At <= 100% zoom (SINGLE_PAGE): at rest display ONLY the single centered active page;
    //   during an active horizontal swipe or transition animation, slide the incoming neighbor
    //   smoothly into view with exact 0.0px landing alignment.
    // - At >= 101% zoom (CONTINUOUS_HORIZONTAL): display adjacent pages horizontally with consistent PAGE_GAP_PT.
    val layoutMode = currentPageLayoutMode()
    if (layoutMode == PageLayoutMode.CONTINUOUS_HORIZONTAL) {
      prevPageSnapshot?.takeIf { activePageIndex > 0 }?.let { prev ->
        val prevOffsetX = -(prev.widthPt + PageNavigationEngine.PAGE_GAP_PT)
        val prevOffsetY = (pageHeightPt - prev.heightPt) * 0.5f
        drawAdjacentPageInStrip(canvas, prev, prevOffsetX, prevOffsetY, visibleWorldBounds, isPreviousSlot = true)
      }

      nextPageSnapshot?.takeIf { activePageIndex < totalPageCount - 1 }?.let { next ->
        val nextOffsetX = pageWidthPt + PageNavigationEngine.PAGE_GAP_PT
        val nextOffsetY = (pageHeightPt - next.heightPt) * 0.5f
        drawAdjacentPageInStrip(canvas, next, nextOffsetX, nextOffsetY, visibleWorldBounds, isPreviousSlot = false)
      }
    } else {
      val metrics = currentSinglePageMetrics()
      val swipeOffsetPx = vp.offsetX - metrics.activeCenteredX
      val invScale = 1f / vp.scale.coerceAtLeast(0.15f)
      if (swipeOffsetPx > 0.5f) {
        prevPageSnapshot?.takeIf { activePageIndex > 0 }?.let { prev ->
          val prevOffsetXPt = (metrics.prevBaseLeftX - metrics.activeCenteredX) * invScale
          val prevOffsetYPt = (metrics.prevCenteredY - vp.offsetY) * invScale
          drawAdjacentPageInStrip(canvas, prev, prevOffsetXPt, prevOffsetYPt, visibleWorldBounds, isPreviousSlot = true)
        }
      } else if (swipeOffsetPx < -0.5f) {
        nextPageSnapshot?.takeIf { activePageIndex < totalPageCount - 1 }?.let { next ->
          val nextOffsetXPt = (metrics.nextBaseLeftX - metrics.activeCenteredX) * invScale
          val nextOffsetYPt = (metrics.nextCenteredY - vp.offsetY) * invScale
          drawAdjacentPageInStrip(canvas, next, nextOffsetXPt, nextOffsetYPt, visibleWorldBounds, isPreviousSlot = false)
        }
      }
    }

    // Active Page elevation shadow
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
    if (mathInstrumentOverlay.isActive) {
      MathInstrumentRenderer.drawOverlay(
        canvas = canvas,
        overlay = mathInstrumentOverlay,
        viewportScale = vp.scale,
        showInteractiveHandles = true,
      )
    }
    drawLaserOverlay(canvas, vp.scale)

    canvas.restore()
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    removeCallbacks(holdToShapeRunnable)
    cancelAnimatorsOnly()
    recycleVelocityTracker()
    cachedLayerBitmap?.recycle()
    cachedLayerBitmap = null
    cacheDirty = true
    recyclePrevNeighborCache()
    recycleNextNeighborCache()
  }
}
