package com.example.greatnotes.core.display

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.view.Display
import android.view.View
import android.view.ViewGroup
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R
import com.example.greatnotes.core.handwriting.LaserDotState
import com.example.greatnotes.core.handwriting.LaserOverlaySnapshot
import com.example.greatnotes.core.handwriting.LaserTrailPoint
import com.example.greatnotes.core.handwriting.LaserTrailPruner
import com.example.greatnotes.core.handwriting.SharedLaserTimerEngine
import com.example.greatnotes.core.handwriting.LassoMode
import com.example.greatnotes.core.handwriting.MathInstrumentOverlayState
import com.example.greatnotes.core.handwriting.SelectionState
import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.PrivacyScreenBackgroundPreset
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.TapeStripObject
import com.example.greatnotes.core.model.ViewportState
import com.example.greatnotes.core.rendering.AdjacentPageSnapshot
import com.example.greatnotes.core.rendering.CanvasObjectRenderer
import com.example.greatnotes.core.rendering.MathInstrumentRenderer
import com.example.greatnotes.core.rendering.PageLayoutMode
import com.example.greatnotes.core.rendering.PageNavigationEngine
import com.example.greatnotes.core.rendering.PaperTemplateRenderer
import com.example.ui.theme.GreatnotesPaperColors
import java.io.File
import kotlin.math.floor

/**
 * Real-time transient editing state captured directly from [com.example.greatnotes.core.rendering.GreatnotesCanvasView]
 * while the user is actively writing, drawing shapes, dragging study tape, erasing, or manipulating Lasso selections.
 */
data class LiveCanvasEditingOverlay(
  val inProgressPayload: PageContentPayload? = null,
  val wetInkStroke: InkStroke? = null,
  val snappedShapePreview: ShapeObject? = null,
  val previewTapeStrip: TapeStripObject? = null,
  val isErasing: Boolean = false,
  val eraserX: Float = -1000f,
  val eraserY: Float = -1000f,
  val eraserRadiusPt: Float = 16f,
  val lassoMarqueePoints: List<Point2D> = emptyList(),
  val lassoMode: LassoMode = LassoMode.FREEFORM,
  val activeSelection: SelectionState = SelectionState(),
)

/**
 * Snapshot of the active document page pushed to Cast View.
 * Contains document content, live in-progress editing actions (wet ink, live erasing, lasso
 * selection/marquee, object transforms), and ephemeral laser marks — never Greatnotes toolbars.
 */
data class ExternalDisplayFrameSnapshot(
  val pageWidthPt: Float = PaperSize.A4.portraitWidthPt,
  val pageHeightPt: Float = PaperSize.A4.portraitHeightPt,
  val templateId: String = PaperTemplateType.RULED.id,
  val paperColorArgb: Long = GreatnotesPaperColors.WARM_IVORY,
  val isWhiteboard: Boolean = false,
  val payload: PageContentPayload = PageContentPayload(pageId = "", documentId = ""),
  val liveEditingOverlay: LiveCanvasEditingOverlay = LiveCanvasEditingOverlay(),
  val backgroundBitmap: Bitmap? = null,
  val mediaBaseDir: File? = null,
  val hostViewport: ViewportState = ViewportState(),
  val hostCanvasWidthPx: Float = 0f,
  val hostCanvasHeightPx: Float = 0f,
  val laserTrail: List<LaserTrailPoint> = emptyList(),
  val laserFadeDurationMs: Long = 1400L,
  val laserOverlay: LaserOverlaySnapshot = LaserOverlaySnapshot(),
  val mathInstrumentOverlay: MathInstrumentOverlayState = MathInstrumentOverlayState(),
  val showWritingToolsOnCast: Boolean = true,
  val isFrozen: Boolean = false,
  val freezingPhase: CastFreezingPhase = CastFreezingPhase.NONE,
  val isSuspendedBlank: Boolean = false,
  val presentationStage: CastPresentationContentStage = CastPresentationContentStage.LIVE_DOCUMENT,
  val frozenBitmap: Bitmap? = null,
  val activePageIndex: Int = 0,
  val totalPageCount: Int = 1,
  val prevPageSnapshot: AdjacentPageSnapshot? = null,
  val nextPageSnapshot: AdjacentPageSnapshot? = null,
  val singlePageTransitionProgress: Float = 0f,
  val horizontalCastingEnabled: Boolean = false,
  val isPrivacyModeActive: Boolean = false,
  val privacyBackgroundPreset: PrivacyScreenBackgroundPreset = PrivacyScreenBackgroundPreset.BLACK,
) {
  /**
   * True only when the Settings-only `"Show/Hide Writing Tools"` toggle is ON, an instrument is
   * active, and Cast View is rendering live (neither frozen nor covered by Privacy Mode).
   */
  val shouldRenderWritingToolsOnCast: Boolean
    get() = showWritingToolsOnCast &&
      mathInstrumentOverlay.isActive &&
      !isFrozen &&
      !isPrivacyModeActive &&
      !isSuspendedBlank

  /**
   * Produces a snapshot in the [CastFreezingPhase.FREEZING_IN_PROGRESS] phase so the bottom-right
   * `"Freezing"` indicator is displayed while the freezing process is underway.
   */
  fun toFreezingInProgressSnapshot(
    capturedFrozenBitmap: Bitmap? = frozenBitmap,
  ): ExternalDisplayFrameSnapshot = copy(
    payload = liveEditingOverlay.inProgressPayload ?: payload,
    liveEditingOverlay = LiveCanvasEditingOverlay(),
    laserTrail = emptyList(),
    laserOverlay = LaserOverlaySnapshot(),
    mathInstrumentOverlay = MathInstrumentOverlayState(),
    isFrozen = true,
    freezingPhase = CastFreezingPhase.FREEZING_IN_PROGRESS,
    isSuspendedBlank = false,
    frozenBitmap = capturedFrozenBitmap,
  )

  /**
   * Produces an immutable frozen snapshot of the last successfully rendered Greatnotes frame
   * once freezing has completed ([CastFreezingPhase.FROZEN_COMPLETED]), removing the `"Freezing"`
   * indicator while holding the frozen notebook frame static in the background.
   */
  fun toFrozenLockScreenSnapshot(
    phase: CastFreezingPhase = CastFreezingPhase.FROZEN_COMPLETED,
    capturedFrozenBitmap: Bitmap? = frozenBitmap,
  ): ExternalDisplayFrameSnapshot = copy(
    payload = liveEditingOverlay.inProgressPayload ?: payload,
    liveEditingOverlay = LiveCanvasEditingOverlay(),
    laserTrail = emptyList(),
    laserOverlay = LaserOverlaySnapshot(),
    mathInstrumentOverlay = MathInstrumentOverlayState(),
    isFrozen = true,
    freezingPhase = phase,
    isSuspendedBlank = false,
    frozenBitmap = capturedFrozenBitmap,
  )
}

/**
 * Native Android secondary-display Presentation window (android.app.Presentation) for Cast View.
 *
 * Activates automatically when a supported destination is connected in Default or Locked mode.
 * Renders clean page content + live in-progress editing actions (wet pen/pencil/highlighter strokes,
 * live erasing, lasso marquee & selection transforms) + temporary Laser Pointer marks.
 * Always renders casted output in an independent **Landscape** stage whether the Greatnotes editor
 * is in Portrait or Landscape, without rotating the host phone/tablet.
 */
class GreatnotesPresentationDialog(
  outerContext: Context,
  display: Display,
  private val preferredDisplayModeId: Int?,
  private val onActualSurfaceDimensionsChanged: ((rawWidthPx: Int, rawHeightPx: Int) -> Unit)? = null,
) : Presentation(outerContext, display) {

  private val pageCanvasView = ExternalPageCanvasView(
    context = context,
    onActualSurfaceDimensionsChanged = onActualSurfaceDimensionsChanged,
  )

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    window?.let { win ->
      if (preferredDisplayModeId != null) {
        val attrs = win.attributes
        attrs.preferredDisplayModeId = preferredDisplayModeId
        win.attributes = attrs
      }
      WindowCompat.setDecorFitsSystemWindows(win, false)
      val insetsController = WindowInsetsControllerCompat(win, win.decorView)
      insetsController.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      insetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    setContentView(
      pageCanvasView,
      ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      ),
    )
  }

  fun updateContent(
    snapshot: ExternalDisplayFrameSnapshot,
    mode: ExternalDisplayMode,
  ) {
    pageCanvasView.updateFrame(snapshot, mode)
  }

  /**
   * Returns the live **actual** raw surface pixel dimensions `(widthPx, heightPx)` currently
   * measured on the external Presentation window (0, 0 if not yet laid out).
   */
  fun getActualSurfaceDimensions(): Pair<Int, Int> =
    pageCanvasView.width to pageCanvasView.height

  /**
   * Captures an immutable offscreen landscape bitmap of the last clean rendered Greatnotes frame
   * (without toolbars, transient overlays, or the `"Freezing"` pill) so Lock Screen remains static
   * and immune to background mutations or bitmap recycling.
   */
  fun captureCleanLandscapeBitmap(
    snapshot: ExternalDisplayFrameSnapshot,
    mode: ExternalDisplayMode,
  ): Bitmap? = pageCanvasView.captureCleanLandscapeBitmap(snapshot, mode)

  /**
   * Clears the presentation surface buffer immediately before hiding/dismissing when Lock Screen
   * is disabled so a stale notebook frame is never left visible.
   */
  fun clearSurface() {
    pageCanvasView.clearSurface()
  }
}

/**
 * Clean, toolbar-free Canvas View rendered on the Cast View destination in Default & Locked modes.
 */
private class ExternalPageCanvasView(
  context: Context,
  private val onActualSurfaceDimensionsChanged: ((rawWidthPx: Int, rawHeightPx: Int) -> Unit)? = null,
) : View(context) {

  private var frame: ExternalDisplayFrameSnapshot = ExternalDisplayFrameSnapshot()
  private var displayMode: ExternalDisplayMode = ExternalDisplayMode.DEFAULT
  private var lastReportedRawWidthPx: Int = -1
  private var lastReportedRawHeightPx: Int = -1

  private val matteSurroundColor = Color.parseColor("#111318")
  private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(95, 0, 0, 0)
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
  private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val displayTypeface: Typeface = runCatching {
    ResourcesCompat.getFont(context, R.font.plus_jakarta_sans)
  }.getOrNull() ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

  private val displayBoldTypeface: Typeface = Typeface.create(displayTypeface, Typeface.BOLD)

  private val freezingShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(105, 2, 6, 23)
  }
  private val freezingPillFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(236, 11, 18, 32)
  }
  private val freezingPillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 1.5f
    color = Color.argb(195, 125, 211, 252)
  }
  private val freezingInnerHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 1f
    color = Color.argb(64, 255, 255, 255)
  }
  private val freezingIconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    color = Color.parseColor("#7DD3FC")
  }
  private val freezingIconCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.parseColor("#E0F2FE")
  }
  private val freezingTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#F8FAFC")
    typeface = displayBoldTypeface
    letterSpacing = 0.04f
  }

  private val sharedLoadingTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#F8FAFC")
    typeface = displayBoldTypeface
    textAlign = Paint.Align.CENTER
  }
  private val sharedLoadingSubtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#CBD5E1")
    typeface = displayTypeface
    textAlign = Paint.Align.CENTER
  }
  private val sharedLoadingTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    color = Color.argb(60, 226, 232, 240)
  }
  private val sharedLoadingArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    color = Color.parseColor("#60A5FA")
  }
  private val privacyBadgeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
  }
  private val privacyBadgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
  }
  private val privacyIconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }
  private val privacyTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    typeface = displayBoldTypeface
    textAlign = Paint.Align.CENTER
  }
  private val privacySubtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    typeface = displayTypeface
    textAlign = Paint.Align.CENTER
  }

  fun updateFrame(
    snapshot: ExternalDisplayFrameSnapshot,
    mode: ExternalDisplayMode,
  ) {
    frame = snapshot
    displayMode = mode
    invalidate()
  }

  fun clearSurface() {
    frame = ExternalDisplayFrameSnapshot(isSuspendedBlank = true)
    lastReportedRawWidthPx = -1
    lastReportedRawHeightPx = -1
    invalidate()
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    if (w > 0 && h > 0) {
      notifyActualSurfaceDimensionsIfChanged(w, h)
    }
  }

  private fun notifyActualSurfaceDimensionsIfChanged(rawW: Int, rawH: Int) {
    if (rawW != lastReportedRawWidthPx || rawH != lastReportedRawHeightPx) {
      lastReportedRawWidthPx = rawW
      lastReportedRawHeightPx = rawH
      onActualSurfaceDimensionsChanged?.invoke(rawW, rawH)
    }
  }

  /**
   * Renders a clean, toolbar-free landscape snapshot of the current document page into an
   * immutable offscreen bitmap (capped to Full HD 1920x1080 max) for Lock Screen freezing.
   */
  fun captureCleanLandscapeBitmap(
    snapshot: ExternalDisplayFrameSnapshot,
    mode: ExternalDisplayMode,
  ): Bitmap? {
    val rawW = if (width > 0) width else ExternalDisplayEngine.DEFAULT_PREFERRED_WIDTH
    val rawH = if (height > 0) height else ExternalDisplayEngine.DEFAULT_PREFERRED_HEIGHT
    val castStage = ExternalDisplayEngine.resolveCastOutputViewport(
      rawSurfaceWidthPx = rawW.toFloat(),
      rawSurfaceHeightPx = rawH.toFloat(),
      hostCanvasWidthPx = snapshot.hostCanvasWidthPx,
      hostCanvasHeightPx = snapshot.hostCanvasHeightPx,
      horizontalCastingEnabled = snapshot.horizontalCastingEnabled,
    )
    val maxLongEdge = ExternalDisplayEngine.DEFAULT_PREFERRED_WIDTH.toFloat()
    val maxShortEdge = ExternalDisplayEngine.DEFAULT_PREFERRED_HEIGHT.toFloat()
    val maxW = if (castStage.outputWidthPx >= castStage.outputHeightPx) maxLongEdge else maxShortEdge
    val maxH = if (castStage.outputWidthPx >= castStage.outputHeightPx) maxShortEdge else maxLongEdge
    val downScale = minOf(
      1f,
      maxW / castStage.outputWidthPx.coerceAtLeast(1f),
      maxH / castStage.outputHeightPx.coerceAtLeast(1f),
    )
    val bmpW = (castStage.outputWidthPx * downScale).toInt().coerceAtLeast(1)
    val bmpH = (castStage.outputHeightPx * downScale).toInt().coerceAtLeast(1)
    val cleanSnapshot = snapshot.toFrozenLockScreenSnapshot(
      phase = CastFreezingPhase.FROZEN_COMPLETED,
      capturedFrozenBitmap = null,
    )
    val bitmapStage = CastLandscapeViewport(
      rawSurfaceWidthPx = bmpW.toFloat(),
      rawSurfaceHeightPx = bmpH.toFloat(),
      stageLeftPx = 0f,
      stageTopPx = 0f,
      outputWidthPx = bmpW.toFloat(),
      outputHeightPx = bmpH.toFloat(),
      isHostEditorPortrait = castStage.isHostEditorPortrait,
      isOutputLandscape = bmpW >= bmpH,
    )
    return runCatching {
      val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
      val offscreenCanvas = Canvas(bmp)
      drawLandscapeStageContent(
        canvas = offscreenCanvas,
        snapshot = cleanSnapshot,
        mode = mode,
        landscapeStage = bitmapStage,
        includeLiveOverlays = false,
      )
      bmp
    }.getOrNull()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    if (width <= 0 || height <= 0) return

    // Always report the actual raw rendered surface dimensions (NEVER virtual aspect projection!)
    notifyActualSurfaceDimensionsIfChanged(width, height)

    // Privacy Mode takes absolute priority over everything (live notes, frozen Lock Screen, loading)
    if (frame.isPrivacyModeActive) {
      drawPrivacyScreen(canvas, frame.privacyBackgroundPreset)
      return
    }

    if (frame.isSuspendedBlank) {
      canvas.drawColor(matteSurroundColor)
      return
    }

    // Step 1–2 Mirror fallback guard: if somehow drawn while mirroring phone, keep matte clear
    if (frame.presentationStage == CastPresentationContentStage.MIRROR_PHONE_DURING_ROTATION) {
      canvas.drawColor(matteSurroundColor)
      return
    }

    // Cast Output Stage: supports BOTH portrait and landscape naturally unless Horizontal Casting is ON
    val landscapeStage = ExternalDisplayEngine.resolveCastOutputViewport(
      rawSurfaceWidthPx = width.toFloat(),
      rawSurfaceHeightPx = height.toFloat(),
      hostCanvasWidthPx = frame.hostCanvasWidthPx,
      hostCanvasHeightPx = frame.hostCanvasHeightPx,
      horizontalCastingEnabled = frame.horizontalCastingEnabled,
    )

    // Step 3 — Shared Display Document Loading Screen (shown in Default/Locked mode while notes load)
    if (frame.presentationStage == CastPresentationContentStage.SHARED_LOADING_SCREEN) {
      drawSharedDisplayLoadingScreen(canvas, landscapeStage)
      return
    }

    val frozenBmp = frame.frozenBitmap
    if (frame.isFrozen && frozenBmp != null && !frozenBmp.isRecycled) {
      canvas.drawColor(matteSurroundColor)
      val stageRect = RectF(
        landscapeStage.stageLeftPx,
        landscapeStage.stageTopPx,
        landscapeStage.stageLeftPx + landscapeStage.outputWidthPx,
        landscapeStage.stageTopPx + landscapeStage.outputHeightPx,
      )
      canvas.drawBitmap(
        frozenBmp,
        Rect(0, 0, frozenBmp.width, frozenBmp.height),
        stageRect,
        bitmapPaint,
      )
      if (ExternalDisplayEngine.shouldShowFreezingIndicator(frame.freezingPhase)) {
        drawBottomRightFreezingIndicator(canvas, landscapeStage)
      }
      return
    }

    drawLandscapeStageContent(
      canvas = canvas,
      snapshot = frame,
      mode = displayMode,
      landscapeStage = landscapeStage,
      includeLiveOverlays = !frame.isFrozen,
    )

    if (ExternalDisplayEngine.shouldShowFreezingIndicator(frame.freezingPhase)) {
      drawBottomRightFreezingIndicator(canvas, landscapeStage)
    }
  }

  private fun drawLandscapeStageContent(
    canvas: Canvas,
    snapshot: ExternalDisplayFrameSnapshot,
    mode: ExternalDisplayMode,
    landscapeStage: CastLandscapeViewport,
    includeLiveOverlays: Boolean,
  ) {
    val transform = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = landscapeStage.outputWidthPx,
      displayHeightPx = landscapeStage.outputHeightPx,
      pageWidthPt = snapshot.pageWidthPt,
      pageHeightPt = snapshot.pageHeightPt,
      mode = mode,
      hostViewport = snapshot.hostViewport,
      hostCanvasWidthPx = snapshot.hostCanvasWidthPx,
      hostCanvasHeightPx = snapshot.hostCanvasHeightPx,
      isWhiteboard = snapshot.isWhiteboard,
      singlePageTransitionProgress = snapshot.singlePageTransitionProgress,
      prevPageWidthPt = snapshot.prevPageSnapshot?.widthPt ?: snapshot.pageWidthPt,
      prevPageHeightPt = snapshot.prevPageSnapshot?.heightPt ?: snapshot.pageHeightPt,
      nextPageWidthPt = snapshot.nextPageSnapshot?.widthPt ?: snapshot.pageWidthPt,
      nextPageHeightPt = snapshot.nextPageSnapshot?.heightPt ?: snapshot.pageHeightPt,
    )

    val effectivePayload = snapshot.liveEditingOverlay.inProgressPayload ?: snapshot.payload
    val stageOffsetX = landscapeStage.stageLeftPx + transform.offsetX
    val stageOffsetY = landscapeStage.stageTopPx + transform.offsetY

    if (snapshot.isWhiteboard) {
      canvas.drawColor(matteSurroundColor)
      canvas.save()
      canvas.clipRect(
        landscapeStage.stageLeftPx,
        landscapeStage.stageTopPx,
        landscapeStage.stageLeftPx + landscapeStage.outputWidthPx,
        landscapeStage.stageTopPx + landscapeStage.outputHeightPx,
      )
      canvas.drawColor(snapshot.paperColorArgb.toInt())
      canvas.translate(stageOffsetX, stageOffsetY)
      canvas.scale(transform.scale, transform.scale)

      val visibleBounds = CanvasRect(
        left = -transform.offsetX / transform.scale,
        top = -transform.offsetY / transform.scale,
        right = (landscapeStage.outputWidthPx - transform.offsetX) / transform.scale,
        bottom = (landscapeStage.outputHeightPx - transform.offsetY) / transform.scale,
      )
      drawInfiniteBackground(canvas, visibleBounds, transform.scale, snapshot)
      CanvasObjectRenderer.drawPageObjects(
        canvas = canvas,
        payload = effectivePayload,
        mediaBaseDir = snapshot.mediaBaseDir,
        visibleWorldBounds = visibleBounds,
      )
      if (includeLiveOverlays) {
        drawLiveEditingOverlay(canvas, transform.scale)
        if (snapshot.shouldRenderWritingToolsOnCast) {
          MathInstrumentRenderer.drawOverlay(
            canvas = canvas,
            overlay = snapshot.mathInstrumentOverlay,
            viewportScale = transform.scale,
            showInteractiveHandles = false,
          )
        }
        drawLaserOverlay(canvas, transform.scale)
      }
      canvas.restore()
      return
    }

    canvas.drawColor(matteSurroundColor)

    canvas.save()
    canvas.clipRect(
      landscapeStage.stageLeftPx,
      landscapeStage.stageTopPx,
      landscapeStage.stageLeftPx + landscapeStage.outputWidthPx,
      landscapeStage.stageTopPx + landscapeStage.outputHeightPx,
    )
    canvas.translate(stageOffsetX, stageOffsetY)
    canvas.scale(transform.scale, transform.scale)

    // Zoom-dependent Cast View layout:
    // - Default mode at >= 101% zoom -> Continuous Horizontal Pages Mode (draws adjacent pages horizontally)
    // - Default mode at <= 100% zoom OR Locked mode (fixed 100%) -> Single Page Mode (active page only at rest;
    //   smoothly slides the incoming adjacent page in lockstep with host horizontal swipe progress)
    val visibleWorldBounds = CanvasRect(
      left = -transform.offsetX / transform.scale,
      top = -transform.offsetY / transform.scale,
      right = (landscapeStage.outputWidthPx - transform.offsetX) / transform.scale,
      bottom = (landscapeStage.outputHeightPx - transform.offsetY) / transform.scale,
    )
    if (transform.pageLayoutMode == PageLayoutMode.CONTINUOUS_HORIZONTAL) {
      snapshot.prevPageSnapshot?.takeIf { snapshot.activePageIndex > 0 }?.let { prev ->
        drawAdjacentPageInCastStrip(
          canvas = canvas,
          neighbor = prev,
          offsetXPt = -(prev.widthPt + PageNavigationEngine.PAGE_GAP_PT),
          offsetYPt = (snapshot.pageHeightPt - prev.heightPt) * 0.5f,
          visibleWorldBounds = visibleWorldBounds,
          mediaBaseDir = snapshot.mediaBaseDir,
        )
      }
      snapshot.nextPageSnapshot?.takeIf { snapshot.activePageIndex < snapshot.totalPageCount - 1 }?.let { next ->
        drawAdjacentPageInCastStrip(
          canvas = canvas,
          neighbor = next,
          offsetXPt = snapshot.pageWidthPt + PageNavigationEngine.PAGE_GAP_PT,
          offsetYPt = (snapshot.pageHeightPt - next.heightPt) * 0.5f,
          visibleWorldBounds = visibleWorldBounds,
          mediaBaseDir = snapshot.mediaBaseDir,
        )
      }
    } else {
      val singleMetrics = transform.singlePageMetrics
      val progress = snapshot.singlePageTransitionProgress
      if (singleMetrics != null && kotlin.math.abs(progress) > 0.0008f) {
        val invScale = 1f / transform.scale.coerceAtLeast(0.15f)
        if (progress > 0f) {
          snapshot.prevPageSnapshot?.takeIf { snapshot.activePageIndex > 0 }?.let { prev ->
            drawAdjacentPageInCastStrip(
              canvas = canvas,
              neighbor = prev,
              offsetXPt = (singleMetrics.prevBaseLeftX - singleMetrics.activeCenteredX) * invScale,
              offsetYPt = (singleMetrics.prevCenteredY - singleMetrics.activeCenteredY) * invScale,
              visibleWorldBounds = visibleWorldBounds,
              mediaBaseDir = snapshot.mediaBaseDir,
            )
          }
        } else {
          snapshot.nextPageSnapshot?.takeIf { snapshot.activePageIndex < snapshot.totalPageCount - 1 }?.let { next ->
            drawAdjacentPageInCastStrip(
              canvas = canvas,
              neighbor = next,
              offsetXPt = (singleMetrics.nextBaseLeftX - singleMetrics.activeCenteredX) * invScale,
              offsetYPt = (singleMetrics.nextCenteredY - singleMetrics.activeCenteredY) * invScale,
              visibleWorldBounds = visibleWorldBounds,
              mediaBaseDir = snapshot.mediaBaseDir,
            )
          }
        }
      }
    }

    canvas.drawRoundRect(
      4f,
      6f,
      snapshot.pageWidthPt + 4f,
      snapshot.pageHeightPt + 6f,
      4f,
      4f,
      shadowPaint,
    )

    canvas.save()
    canvas.clipRect(0f, 0f, snapshot.pageWidthPt, snapshot.pageHeightPt)

    val bgBmp = snapshot.backgroundBitmap
    if (bgBmp != null && !bgBmp.isRecycled) {
      canvas.drawColor(Color.WHITE)
      canvas.drawBitmap(
        bgBmp,
        Rect(0, 0, bgBmp.width, bgBmp.height),
        RectF(0f, 0f, snapshot.pageWidthPt, snapshot.pageHeightPt),
        bitmapPaint,
      )
    } else {
      PaperTemplateRenderer.drawPaper(
        canvas = canvas,
        widthPt = snapshot.pageWidthPt,
        heightPt = snapshot.pageHeightPt,
        templateId = snapshot.templateId,
        paperColorArgb = snapshot.paperColorArgb,
      )
    }

    CanvasObjectRenderer.drawPageObjects(
      canvas = canvas,
      payload = effectivePayload,
      mediaBaseDir = snapshot.mediaBaseDir,
      pageWidthPt = snapshot.pageWidthPt,
      pageHeightPt = snapshot.pageHeightPt,
    )

    // Active wet-ink stroke, snapped shape preview, or live study tape drag inside page bounds
    if (includeLiveOverlays) {
      val overlay = snapshot.liveEditingOverlay
      when {
        overlay.snappedShapePreview != null -> CanvasObjectRenderer.drawShape(canvas, overlay.snappedShapePreview)
        overlay.previewTapeStrip != null -> CanvasObjectRenderer.drawTapeStrip(canvas, overlay.previewTapeStrip)
        overlay.wetInkStroke != null -> CanvasObjectRenderer.drawInkStroke(canvas, overlay.wetInkStroke)
      }
    }

    canvas.restore()

    if (includeLiveOverlays) {
      // Live Lasso marquee, selection bounding box & handles, and live eraser cursor
      drawLiveInteractiveOverlays(canvas, transform.scale)

      // Native Mathematical Instruments rendered on Cast View ONLY when "Show/Hide Writing Tools" is ON
      if (snapshot.shouldRenderWritingToolsOnCast) {
        MathInstrumentRenderer.drawOverlay(
          canvas = canvas,
          overlay = snapshot.mathInstrumentOverlay,
          viewportScale = transform.scale,
          showInteractiveHandles = false,
        )
      }

      // Ephemeral Laser Pointer trail visible in Cast View
      drawLaserOverlay(canvas, transform.scale)
    }

    canvas.restore()
  }

  private fun drawAdjacentPageInCastStrip(
    canvas: Canvas,
    neighbor: AdjacentPageSnapshot,
    offsetXPt: Float,
    offsetYPt: Float,
    visibleWorldBounds: CanvasRect,
    mediaBaseDir: File?,
  ) {
    val pad = 12f
    val intersects = (offsetXPt + neighbor.widthPt + pad >= visibleWorldBounds.left) &&
      (offsetXPt - pad <= visibleWorldBounds.right) &&
      (offsetYPt + neighbor.heightPt + pad >= visibleWorldBounds.top) &&
      (offsetYPt - pad <= visibleWorldBounds.bottom)
    if (!intersects) return

    canvas.save()
    canvas.translate(offsetXPt, offsetYPt)

    canvas.drawRoundRect(4f, 6f, neighbor.widthPt + 4f, neighbor.heightPt + 6f, 4f, 4f, shadowPaint)

    canvas.save()
    canvas.clipRect(0f, 0f, neighbor.widthPt, neighbor.heightPt)

    val bgBmp = neighbor.backgroundBitmap
    if (bgBmp != null && !bgBmp.isRecycled) {
      canvas.drawColor(Color.WHITE)
      canvas.drawBitmap(
        bgBmp,
        Rect(0, 0, bgBmp.width, bgBmp.height),
        RectF(0f, 0f, neighbor.widthPt, neighbor.heightPt),
        bitmapPaint,
      )
    } else {
      PaperTemplateRenderer.drawPaper(
        canvas = canvas,
        widthPt = neighbor.widthPt,
        heightPt = neighbor.heightPt,
        templateId = neighbor.templateId,
        paperColorArgb = neighbor.paperColorArgb,
      )
    }

    neighbor.payload?.let { neighborPayload ->
      val localVisibleBounds = CanvasRect(
        left = visibleWorldBounds.left - offsetXPt,
        top = visibleWorldBounds.top - offsetYPt,
        right = visibleWorldBounds.right - offsetXPt,
        bottom = visibleWorldBounds.bottom - offsetYPt,
      )
      CanvasObjectRenderer.drawPageObjects(
        canvas = canvas,
        payload = neighborPayload,
        mediaBaseDir = mediaBaseDir,
        pageWidthPt = neighbor.widthPt,
        pageHeightPt = neighbor.heightPt,
        visibleWorldBounds = localVisibleBounds,
      )
    }

    canvas.restore()
    canvas.restore()
  }

  /**
   * Renders Stage B — Shared Display Loading Screen on the confirmed landscape external display
   * while Step 5 loads and initializes the selected notebook.
   */
  private fun drawSharedDisplayLoadingScreen(
    canvas: Canvas,
    landscapeStage: CastLandscapeViewport,
  ) {
    canvas.drawColor(matteSurroundColor)
    val shortEdge = minOf(landscapeStage.outputWidthPx, landscapeStage.outputHeightPx).coerceAtLeast(320f)
    val scale = (shortEdge / 720f).coerceIn(0.65f, 2.0f)

    val centerX = landscapeStage.stageLeftPx + landscapeStage.outputWidthPx * 0.5f
    val centerY = landscapeStage.stageTopPx + landscapeStage.outputHeightPx * 0.5f

    val spinnerRadius = 28f * scale
    val spinnerCenterY = centerY - 38f * scale
    val strokeW = (5f * scale).coerceAtLeast(3f)
    sharedLoadingTrackPaint.strokeWidth = strokeW
    sharedLoadingArcPaint.strokeWidth = strokeW

    val arcRect = RectF(
      centerX - spinnerRadius,
      spinnerCenterY - spinnerRadius,
      centerX + spinnerRadius,
      spinnerCenterY + spinnerRadius,
    )
    canvas.drawOval(arcRect, sharedLoadingTrackPaint)
    val sweepStart = ((System.currentTimeMillis() % 1100L) / 1100f) * 360f
    canvas.drawArc(arcRect, sweepStart, 105f, false, sharedLoadingArcPaint)

    sharedLoadingTitlePaint.textSize = (34f * scale).coerceAtLeast(22f)
    sharedLoadingSubtitlePaint.textSize = (20f * scale).coerceAtLeast(14f)

    canvas.drawText("Greatnotes", centerX, centerY + 34f * scale, sharedLoadingTitlePaint)
    canvas.drawText(
      CastOrientationTransitionEngine.STEP_3_LOADING_DOCUMENT_SUBTITLE,
      centerX,
      centerY + 70f * scale,
      sharedLoadingSubtitlePaint,
    )

    postInvalidateOnAnimation()
  }

  /**
   * Renders the dedicated full-surface Privacy Screen on the casted display.
   * Uses ONLY the selected predefined [PrivacyScreenBackgroundPreset] and contrast-safe
   * foreground indicators — hiding all notebook pages, ink, images, controls, and previews.
   */
  private fun drawPrivacyScreen(
    canvas: Canvas,
    preset: PrivacyScreenBackgroundPreset,
  ) {
    val w = width.toFloat().coerceAtLeast(1f)
    val h = height.toFloat().coerceAtLeast(1f)
    canvas.drawColor(preset.backgroundColorArgb.toInt())

    val shortEdge = minOf(w, h).coerceAtLeast(320f)
    val scale = (shortEdge / 720f).coerceIn(0.65f, 2.2f)
    val cx = w * 0.5f
    val cy = h * 0.5f

    // Translucent circular badge behind the privacy lock emblem
    val badgeRadius = 46f * scale
    val badgeCy = cy - 48f * scale
    privacyBadgeFillPaint.color = preset.badgeSurfaceColorArgb.toInt()
    canvas.drawCircle(cx, badgeCy, badgeRadius, privacyBadgeFillPaint)

    privacyBadgeStrokePaint.color = preset.badgeBorderColorArgb.toInt()
    privacyBadgeStrokePaint.strokeWidth = (2f * scale).coerceAtLeast(1.4f)
    canvas.drawCircle(cx, badgeCy, badgeRadius, privacyBadgeStrokePaint)

    // Minimalist vector padlock emblem
    privacyIconPaint.color = preset.foregroundColorArgb.toInt()
    privacyIconPaint.strokeWidth = (3.4f * scale).coerceAtLeast(2.2f)
    val bodyW = 28f * scale
    val bodyH = 21f * scale
    val bodyLeft = cx - bodyW * 0.5f
    val bodyTop = badgeCy - 2f * scale
    val bodyRect = RectF(bodyLeft, bodyTop, bodyLeft + bodyW, bodyTop + bodyH)
    canvas.drawRoundRect(bodyRect, 5f * scale, 5f * scale, privacyIconPaint)

    val shackleR = 9.5f * scale
    val shackleRect = RectF(
      cx - shackleR,
      bodyTop - shackleR * 1.45f,
      cx + shackleR,
      bodyTop + shackleR * 0.55f,
    )
    canvas.drawArc(shackleRect, 180f, 180f, false, privacyIconPaint)

    // Contrast-safe title & status caption
    privacyTitlePaint.color = preset.foregroundColorArgb.toInt()
    privacyTitlePaint.textSize = (32f * scale).coerceAtLeast(20f)
    canvas.drawText("Privacy Mode", cx, cy + 36f * scale, privacyTitlePaint)

    privacySubtitlePaint.color = preset.secondaryForegroundColorArgb.toInt()
    privacySubtitlePaint.textSize = (18f * scale).coerceAtLeast(13f)
    canvas.drawText(
      "Notebook hidden from shared display",
      cx,
      cy + 70f * scale,
      privacySubtitlePaint,
    )
  }

  /**
   * Draws a redesigned, polished frosted-glass `"Freezing"` badge in the **bottom-right corner**
   * of the casted display using Plus Jakarta Sans typography, a crisp geometric frost-crystal
   * emblem, layered ambient shadow, and subtle ice-cyan border sheen.
   */
  private fun drawBottomRightFreezingIndicator(
    canvas: Canvas,
    landscapeStage: CastLandscapeViewport,
  ) {
    val prelim = ExternalDisplayEngine.computeFreezingIndicatorBounds(
      displayWidthPx = landscapeStage.outputWidthPx,
      displayHeightPx = landscapeStage.outputHeightPx,
    )
    freezingTextPaint.textSize = prelim.fontSizePx
    val label = ExternalDisplayEngine.FREEZING_INDICATOR_LABEL
    val measuredWidth = freezingTextPaint.measureText(label)
    val fm = freezingTextPaint.fontMetrics
    val measuredHeight = (fm.descent - fm.ascent).coerceAtLeast(prelim.fontSizePx)

    val placement = ExternalDisplayEngine.computeFreezingIndicatorBounds(
      displayWidthPx = landscapeStage.outputWidthPx,
      displayHeightPx = landscapeStage.outputHeightPx,
      measuredLabelWidthPx = measuredWidth,
      measuredTextHeightPx = measuredHeight,
    )

    val left = landscapeStage.stageLeftPx + placement.leftPx
    val top = landscapeStage.stageTopPx + placement.topPx
    val right = landscapeStage.stageLeftPx + placement.rightPx
    val bottom = landscapeStage.stageTopPx + placement.bottomPx

    val cornerRadius = (placement.heightPx * 0.5f).coerceAtLeast(10f)
    val shadowOffsetY = (placement.heightPx * 0.08f).coerceIn(1.5f, 4f)
    val shadowSpread = (placement.heightPx * 0.05f).coerceIn(1f, 3f)
    val shadowRect = RectF(
      left - shadowSpread,
      top + shadowOffsetY,
      right + shadowSpread,
      bottom + shadowOffsetY + shadowSpread,
    )
    canvas.drawRoundRect(shadowRect, cornerRadius, cornerRadius, freezingShadowPaint)

    val rect = RectF(left, top, right, bottom)
    freezingPillFillPaint.shader = LinearGradient(
      left,
      top,
      left,
      bottom,
      intArrayOf(
        Color.argb(242, 23, 37, 64),
        Color.argb(244, 11, 18, 32),
      ),
      floatArrayOf(0f, 1f),
      Shader.TileMode.CLAMP,
    )
    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, freezingPillFillPaint)
    freezingPillFillPaint.shader = null

    val innerInset = (placement.heightPx * 0.06f).coerceIn(1f, 2.5f)
    val innerRect = RectF(
      left + innerInset,
      top + innerInset,
      right - innerInset,
      bottom - innerInset,
    )
    canvas.drawRoundRect(innerRect, (cornerRadius - innerInset).coerceAtLeast(6f), (cornerRadius - innerInset).coerceAtLeast(6f), freezingInnerHighlightPaint)

    freezingPillStrokePaint.strokeWidth = (placement.heightPx * 0.045f).coerceIn(1.2f, 2.2f)
    canvas.drawRoundRect(rect, cornerRadius, cornerRadius, freezingPillStrokePaint)

    // Geometric 6-spoke frost crystal emblem on the left of the label
    val iconRadius = (prelim.fontSizePx * 0.44f).coerceIn(4.5f, 11f)
    val iconGap = (prelim.fontSizePx * 0.48f).coerceIn(5f, 12f)
    val contentWidth = (iconRadius * 2f) + iconGap + measuredWidth
    val contentStartX = left + (placement.widthPx - contentWidth) * 0.5f
    val centerY = top + placement.heightPx * 0.5f
    val iconCx = contentStartX + iconRadius

    freezingIconPaint.strokeWidth = (iconRadius * 0.24f).coerceIn(1.2f, 2.4f)
    for (spoke in 0 until 3) {
      val angleRad = Math.toRadians(spoke * 60.0)
      val dx = (kotlin.math.cos(angleRad) * iconRadius).toFloat()
      val dy = (kotlin.math.sin(angleRad) * iconRadius).toFloat()
      canvas.drawLine(iconCx - dx, centerY - dy, iconCx + dx, centerY + dy, freezingIconPaint)
    }
    canvas.drawCircle(iconCx, centerY, (iconRadius * 0.28f).coerceAtLeast(1.4f), freezingIconCenterPaint)

    val textX = contentStartX + (iconRadius * 2f) + iconGap
    val textBaselineY = centerY - (fm.ascent + fm.descent) * 0.5f
    canvas.drawText(label, textX, textBaselineY, freezingTextPaint)
  }

  private fun drawLiveEditingOverlay(canvas: Canvas, vpScale: Float) {
    val overlay = frame.liveEditingOverlay
    when {
      overlay.snappedShapePreview != null -> CanvasObjectRenderer.drawShape(canvas, overlay.snappedShapePreview)
      overlay.previewTapeStrip != null -> CanvasObjectRenderer.drawTapeStrip(canvas, overlay.previewTapeStrip)
      overlay.wetInkStroke != null -> CanvasObjectRenderer.drawInkStroke(canvas, overlay.wetInkStroke)
    }
    drawLiveInteractiveOverlays(canvas, vpScale)
  }

  private fun drawLiveInteractiveOverlays(canvas: Canvas, vpScale: Float) {
    val overlay = frame.liveEditingOverlay
    if (overlay.lassoMarqueePoints.size >= 2) {
      CanvasObjectRenderer.drawLassoMarquee(
        canvas = canvas,
        points = overlay.lassoMarqueePoints,
        isRectangle = overlay.lassoMode == LassoMode.RECTANGLE,
        viewportScale = vpScale,
      )
    }
    if (!overlay.activeSelection.isEmpty) {
      CanvasObjectRenderer.drawSelectionOverlay(canvas, overlay.activeSelection, vpScale)
    }
    if (overlay.isErasing) {
      canvas.drawCircle(overlay.eraserX, overlay.eraserY, overlay.eraserRadiusPt, eraserCursorFillPaint)
      canvas.drawCircle(overlay.eraserX, overlay.eraserY, overlay.eraserRadiusPt, eraserCursorPaint)
    }
  }

  private fun drawInfiniteBackground(
    canvas: Canvas,
    bounds: CanvasRect,
    scale: Float,
    snapshot: ExternalDisplayFrameSnapshot = frame,
  ) {
    val step = when {
      scale < 0.30f -> 96f
      scale < 0.60f -> 48f
      else -> 28f
    }
    val startX = floor(bounds.left / step) * step
    val startY = floor(bounds.top / step) * step
    val isDarkPaper = Color.red(snapshot.paperColorArgb.toInt()) < 90
    val lineColor = if (isDarkPaper) Color.argb(42, 226, 232, 240) else Color.argb(40, 72, 85, 112)
    gridPaint.reset()
    gridPaint.isAntiAlias = true
    gridPaint.color = lineColor
    gridPaint.strokeWidth = (1f / scale).coerceIn(0.6f, 3.2f)

    when (snapshot.templateId) {
      PaperTemplateType.GRID.id, PaperTemplateType.SMALL_GRID.id, PaperTemplateType.GRAPH_ENGINEERING.id -> {
        var x = startX
        while (x <= bounds.right) {
          canvas.drawLine(x, bounds.top, x, bounds.bottom, gridPaint)
          x += step
        }
        var y = startY
        while (y <= bounds.bottom) {
          canvas.drawLine(bounds.left, y, bounds.right, y, gridPaint)
          y += step
        }
      }
      PaperTemplateType.BLANK.id -> Unit
      else -> {
        gridPaint.style = Paint.Style.FILL
        val dotRadius = (1.6f / scale).coerceIn(1.0f, 3.8f)
        var y = startY
        while (y <= bounds.bottom) {
          var x = startX
          while (x <= bounds.right) {
            canvas.drawCircle(x, y, dotRadius, gridPaint)
            x += step
          }
          y += step
        }
      }
    }
  }

  private fun drawLaserOverlay(canvas: Canvas, vpScale: Float) {
    val overlay = frame.laserOverlay
    val now = System.currentTimeMillis()
    val baseScale = vpScale.coerceAtLeast(0.35f)

    if (!overlay.isEmpty) {
      val pruned = SharedLaserTimerEngine.pruneIfExpired(overlay, now)
      val marksAlpha = SharedLaserTimerEngine.sharedMarksAlpha(pruned, now)
      val writablePoints = pruned.writablePoints

      if (writablePoints.isNotEmpty() && marksAlpha > 0.01f) {
        val glowWidth = (15f / baseScale).coerceIn(5.5f, 26f)
        val coreWidth = (4.8f / baseScale).coerceIn(2.2f, 9.5f)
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
            laserGlowPaint.color = Color.argb((marksAlpha * 104f).toInt().coerceIn(0, 255), r, g, b)
            laserGlowPaint.strokeWidth = glowWidth
            canvas.drawLine(prev.pageX, prev.pageY, curr.pageX, curr.pageY, laserGlowPaint)

            laserCorePaint.color = Color.argb((marksAlpha * 248f).toInt().coerceIn(0, 255), r, g, b)
            laserCorePaint.strokeWidth = coreWidth
            canvas.drawLine(prev.pageX, prev.pageY, curr.pageX, curr.pageY, laserCorePaint)

            laserCorePaint.color = Color.argb((marksAlpha * 210f).toInt().coerceIn(0, 255), 255, 255, 255)
            laserCorePaint.strokeWidth = innerHighlightWidth
            canvas.drawLine(prev.pageX, prev.pageY, curr.pageX, curr.pageY, laserCorePaint)
          } else {
            val isIsolatedPoint = (idx + 1 >= writablePoints.size) || writablePoints[idx + 1].isStrokeBreak
            if (isIsolatedPoint) {
              laserDotPaint.color = Color.argb((marksAlpha * 104f).toInt().coerceIn(0, 255), r, g, b)
              canvas.drawCircle(curr.pageX, curr.pageY, glowWidth * 0.5f, laserDotPaint)

              laserDotPaint.color = Color.argb((marksAlpha * 248f).toInt().coerceIn(0, 255), r, g, b)
              canvas.drawCircle(curr.pageX, curr.pageY, coreWidth * 0.55f, laserDotPaint)
            }
          }
          idx++
        }

        if (!pruned.isActivelyWriting) {
          val remainingMs = SharedLaserTimerEngine.remainingTimerMs(pruned, now)
          if (remainingMs > SharedLaserTimerEngine.SIMULTANEOUS_FADE_OUT_MS) {
            postInvalidateDelayed((remainingMs - SharedLaserTimerEngine.SIMULTANEOUS_FADE_OUT_MS).coerceAtLeast(16L))
          } else {
            postInvalidateOnAnimation()
          }
        }
      }

      pruned.pointerDot?.let { dot ->
        drawPowerPointLaserDot(canvas, dot, baseScale)
      }
      return
    }

    // Backward-compatible fallback for legacy trail-only snapshots
    val trail = frame.laserTrail
    if (trail.isEmpty()) return
    val activeTrail = LaserTrailPruner.pruneExpired(trail, now, frame.laserFadeDurationMs)
    if (activeTrail.isEmpty()) return

    val glowWidth = (15f / baseScale).coerceIn(5f, 26f)
    val coreWidth = (4.8f / baseScale).coerceIn(2f, 9.5f)
    for (i in 1 until activeTrail.size) {
      val prev = activeTrail[i - 1]
      val curr = activeTrail[i]
      if (curr.isStrokeBreak) continue
      val alphaNorm = LaserTrailPruner.alphaForPoint(curr, now, frame.laserFadeDurationMs)
      if (alphaNorm <= 0.01f) continue

      val baseColor = curr.colorArgb.toInt()
      val r = Color.red(baseColor)
      val g = Color.green(baseColor)
      val b = Color.blue(baseColor)

      laserGlowPaint.color = Color.argb((alphaNorm * 98f).toInt().coerceIn(0, 255), r, g, b)
      laserGlowPaint.strokeWidth = glowWidth * (0.45f + 0.55f * alphaNorm)
      canvas.drawLine(prev.pageX, prev.pageY, curr.pageX, curr.pageY, laserGlowPaint)

      laserCorePaint.color = Color.argb((alphaNorm * 248f).toInt().coerceIn(0, 255), r, g, b)
      laserCorePaint.strokeWidth = coreWidth * (0.5f + 0.5f * alphaNorm)
      canvas.drawLine(prev.pageX, prev.pageY, curr.pageX, curr.pageY, laserCorePaint)
    }

    val head = activeTrail.last()
    val headAlpha = LaserTrailPruner.alphaForPoint(head, now, frame.laserFadeDurationMs)
    if (headAlpha > 0.02f) {
      drawPowerPointLaserDot(
        canvas = canvas,
        dot = LaserDotState(head.pageX, head.pageY, head.colorArgb),
        baseScale = baseScale,
        alphaScale = headAlpha,
      )
    }

    postInvalidateOnAnimation()
  }

  private fun drawPowerPointLaserDot(
    canvas: Canvas,
    dot: LaserDotState,
    baseScale: Float,
    alphaScale: Float = 1f,
  ) {
    val baseColor = dot.colorArgb.toInt()
    val r = Color.red(baseColor)
    val g = Color.green(baseColor)
    val b = Color.blue(baseColor)

    val outerHaloRadius = (16f / baseScale).coerceIn(6.5f, 26f)
    val midGlowRadius = (9.5f / baseScale).coerceIn(4.2f, 15.5f)
    val coreRadius = (5.4f / baseScale).coerceIn(2.6f, 9.5f)
    val specularRadius = (coreRadius * 0.48f).coerceAtLeast(1.3f)

    laserDotPaint.color = Color.argb((alphaScale * 58f).toInt().coerceIn(0, 255), r, g, b)
    canvas.drawCircle(dot.pageX, dot.pageY, outerHaloRadius, laserDotPaint)

    laserDotPaint.color = Color.argb((alphaScale * 135f).toInt().coerceIn(0, 255), r, g, b)
    canvas.drawCircle(dot.pageX, dot.pageY, midGlowRadius, laserDotPaint)

    laserDotPaint.color = Color.argb((alphaScale * 255f).toInt().coerceIn(0, 255), r, g, b)
    canvas.drawCircle(dot.pageX, dot.pageY, coreRadius, laserDotPaint)

    laserDotPaint.color = Color.argb((alphaScale * 245f).toInt().coerceIn(0, 255), 255, 255, 255)
    canvas.drawCircle(dot.pageX, dot.pageY, specularRadius, laserDotPaint)
  }
}
