package com.example.greatnotes.feature.workspace

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import com.example.greatnotes.core.adaptive.LocalAdaptiveWindowProfile
import com.example.greatnotes.core.adaptive.WorkspaceKeyShortcutResolver
import com.example.greatnotes.core.adaptive.WorkspaceShortcutAction
import com.example.greatnotes.core.display.CastOrientationPhase
import com.example.greatnotes.core.display.CastOrientationReadinessSnapshot
import com.example.greatnotes.core.display.CastOrientationState
import com.example.greatnotes.core.display.CastOrientationStepResult
import com.example.greatnotes.core.display.CastOrientationTransitionEngine
import com.example.greatnotes.core.display.CastPresentationContentStage
import com.example.greatnotes.core.display.ExternalDisplayFrameSnapshot
import com.example.greatnotes.core.display.ExternalDisplayManager
import com.example.greatnotes.core.display.LiveCanvasEditingOverlay
import com.example.greatnotes.core.display.PendingDocumentOpen
import com.example.greatnotes.core.display.findActivity
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.handwriting.HandwritingRecognitionResult
import com.example.greatnotes.core.model.ContextualBottomBarMode
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.EdgeDragDirection
import com.example.greatnotes.core.model.FloatingToolbarRepositionSession
import com.example.greatnotes.core.model.FloatingToolbarSnapBounds
import com.example.greatnotes.core.model.FloatingToolbarSnapEngine
import com.example.greatnotes.core.model.HyperlinkObject
import com.example.greatnotes.core.model.ImageObject
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.model.TextBoxObject
import com.example.greatnotes.core.model.ToolbarDockPosition
import com.example.greatnotes.core.model.ToolbarSection
import com.example.greatnotes.core.rendering.AdjacentPageSnapshot
import com.example.greatnotes.core.rendering.GreatnotesCanvasView
import com.example.greatnotes.core.rendering.PageNavigationEngine
import com.example.greatnotes.core.storage.GreatnotesSettings
import com.example.greatnotes.core.storage.SettingsRepository
import com.example.greatnotes.feature.study.StudyModeSheet
import com.example.greatnotes.feature.typedoc.TypedDocumentEditor
import com.example.ui.theme.GreatnotesPaperColors
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun WorkspaceEditorScreen(
  uiState: WorkspaceUiState,
  settings: GreatnotesSettings,
  settingsRepository: SettingsRepository,
  isExpandedWidth: Boolean,
  viewModel: WorkspaceViewModel,
  onNavigateBackToLibrary: () -> Unit,
  modifier: Modifier = Modifier,
  externalDisplayManager: ExternalDisplayManager = run {
    val ctx = LocalContext.current
    remember(ctx) { ExternalDisplayManager(ctx) }
  },
  pendingDocumentOpen: PendingDocumentOpen? = null,
  onBeginConfirmedDocumentLoad: (PendingDocumentOpen) -> Unit = {},
  onConsumePendingDocumentOpen: (Long) -> Unit = {},
) {
  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }
  val configuration = LocalConfiguration.current
  val windowProfile = LocalAdaptiveWindowProfile.current
  val useInlineSidebar = isExpandedWidth || windowProfile.inlinePersistentSidebar
  var canvasViewRef by remember { mutableStateOf<GreatnotesCanvasView?>(null) }
  var canvasWidthPx by remember { mutableIntStateOf(0) }
  var canvasHeightPx by remember { mutableIntStateOf(0) }
  var editorRootWidthPx by remember { mutableIntStateOf(0) }
  var editorRootHeightPx by remember { mutableIntStateOf(0) }
  var hasRenderedLandscapeEditorFrame by remember { mutableStateOf(false) }
  var castOrientationState by remember { mutableStateOf(CastOrientationState()) }
  var lastBoundPageId by remember { mutableStateOf<String?>(null) }
  var showToolProperties by remember { mutableStateOf(false) }
  var showMathToolsMenu by remember { mutableStateOf(false) }
  var showPageSidebar by remember { mutableStateOf(false) }

  // Sync persisted independent per-tool colors from DataStore into WorkspaceViewModel
  LaunchedEffect(
    settings.penColorArgb,
    settings.pencilColorArgb,
    settings.highlighterColorArgb,
    settings.shapeColorArgb,
    settings.tapeColorArgb,
  ) {
    viewModel.syncPersistedToolColors(
      penColorArgb = settings.penColorArgb,
      pencilColorArgb = settings.pencilColorArgb,
      highlighterColorArgb = settings.highlighterColorArgb,
      shapeColorArgb = settings.shapeColorArgb,
      tapeColorArgb = settings.tapeColorArgb,
    )
  }

  // Stage 4 Edge-Drag Page Creation live preview state
  var edgeDragDirection by remember { mutableStateOf(EdgeDragDirection.NONE) }
  var edgeDragProgress by remember { mutableFloatStateOf(0f) }

  // Document Object Dialog & Sheet State
  var editingTextBox by remember { mutableStateOf<Pair<TextBoxObject, Boolean>?>(null) }
  var editingImage by remember { mutableStateOf<ImageObject?>(null) }
  var editingHyperlink by remember { mutableStateOf<Pair<HyperlinkObject, Boolean>?>(null) }
  var showElementsSheet by remember { mutableStateOf(false) }
  var showSaveElementDialog by remember { mutableStateOf(false) }
  var showExportDialog by remember { mutableStateOf(false) }
  var exportCurrentPageOnly by remember { mutableStateOf(false) }
  var pendingHandwritingConversion by remember { mutableStateOf<HandwritingRecognitionResult?>(null) }

  // Audio Notes, Flashcards & Wireless Display Sheet State
  var showAudioSheet by remember { mutableStateOf(false) }
  var showStudySheet by remember { mutableStateOf(false) }
  var showExternalDisplaySheet by remember { mutableStateOf(false) }
  var micPermissionDenied by remember { mutableStateOf(false) }

  val externalDisplayState by externalDisplayManager.state.collectAsState()
  var liveEditingOverlay by remember { mutableStateOf(LiveCanvasEditingOverlay()) }

  val scope = rememberCoroutineScope()

  // Runtime RECORD_AUDIO permission request for Audio Recording
  val audioPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      micPermissionDenied = false
      viewModel.startAudioRecording()
    } else {
      micPermissionDenied = true
    }
  }

  val requestStartAudioRecording: () -> Unit = {
    val hasPermission = ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED
    if (hasPermission) {
      micPermissionDenied = false
      viewModel.startAudioRecording()
    } else {
      audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  // Zero-permission Android Photo Picker for image insertion (Google Play compliant)
  val imagePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      viewModel.insertImageFromUri(context, uri)
    }
  }

  // SAF CreateDocument launchers for PDF & PNG export
  val exportPdfLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/pdf"),
  ) { uri ->
    if (uri != null) {
      viewModel.exportDocumentToPdf(context, uri, currentPageOnly = exportCurrentPageOnly)
    }
  }

  val exportPngLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("image/png"),
  ) { uri ->
    if (uri != null) {
      viewModel.exportCurrentPageToPng(context, uri)
    }
  }

  val isTextDoc = uiState.activeDocument?.documentType == DocumentType.TEXT_DOC
  val isWhiteboard = uiState.activeDocument?.documentType == DocumentType.WHITEBOARD
  val canCreatePageAtEndBoundary = EdgeDragMath.canCreatePageAtBoundary(
    activePageIndex = uiState.activePageIndex,
    totalPageCount = uiState.pages.size,
    isReadOnly = uiState.isReadOnly,
    isInfiniteCanvas = isWhiteboard || isTextDoc,
  )
  val activeDocTitle = uiState.activeDocument?.title
    ?: uiState.openTabs.firstOrNull { it.documentId == uiState.activeDocumentId }?.title
    ?: "Document"

  val navigateToPagePreservingZoomAndPosition: (Int) -> Unit = { targetIndex ->
    val delta = targetIndex - uiState.activePageIndex
    val canvas = canvasViewRef
    val handledSmoothly = !isWhiteboard && !isTextDoc &&
      (delta == 1 || delta == -1) &&
      canvas != null &&
      canvas.animateNavigateToAdjacentPage(delta)
    if (!handledSmoothly) {
      val targetPage = uiState.pages.getOrNull(targetIndex)
      val alignedViewport = if (targetPage != null && !isWhiteboard && canvas != null && canvas.width > 0 && canvas.height > 0) {
        PageNavigationEngine.computeAlignedViewportForPageChange(
          currentViewport = uiState.viewport,
          viewWidthPx = canvas.width.toFloat(),
          viewHeightPx = canvas.height.toFloat(),
          targetPageWidthPt = targetPage.widthPt,
          targetPageHeightPt = targetPage.heightPt,
          direction = settings.pageNavigationDirection,
          goingForward = targetIndex >= uiState.activePageIndex,
        )
      } else null
      viewModel.selectPage(
        index = targetIndex,
        revealContextualBar = true,
        viewportOverride = alignedViewport,
      )
    }
  }

  val openNewTextBoxAt: (Float, Float) -> Unit = { x, y ->
    val page = uiState.activePage
    val clampedX = if (page != null && !isWhiteboard) x.coerceIn(24f, (page.widthPt - 240f).coerceAtLeast(24f)) else x
    val clampedY = if (page != null && !isWhiteboard) y.coerceIn(24f, (page.heightPt - 80f).coerceAtLeast(24f)) else y
    editingTextBox = TextBoxObject(
      id = UUID.randomUUID().toString(),
      x = clampedX,
      y = clampedY,
      width = 240f,
      height = 68f,
      textColorArgb = uiState.penColorArgb,
    ) to false
  }

  val openNewHyperlink: () -> Unit = {
    val page = uiState.activePage
    val cx = if (isWhiteboard) -80f else ((page?.widthPt ?: 595f) * 0.5f - 90f).coerceAtLeast(24f)
    val cy = if (isWhiteboard) -20f else ((page?.heightPt ?: 842f) * 0.35f).coerceAtLeast(24f)
    editingHyperlink = HyperlinkObject(
      id = UUID.randomUUID().toString(),
      x = cx,
      y = cy,
      label = "Go to Page 1",
      targetPageId = uiState.pages.firstOrNull()?.id,
    ) to false
  }

  val executeShortcutAction: (WorkspaceShortcutAction) -> Boolean = { action ->
    val isEditingModalOpen = editingTextBox != null ||
      editingImage != null ||
      editingHyperlink != null ||
      pendingHandwritingConversion != null ||
      showSaveElementDialog
    if (isEditingModalOpen) {
      false
    } else {
      when (action) {
        WorkspaceShortcutAction.Undo -> {
          if (!uiState.isReadOnly && uiState.canUndo) {
            viewModel.undo()
            true
          } else false
        }
        WorkspaceShortcutAction.Redo -> {
          if (!uiState.isReadOnly && uiState.canRedo) {
            viewModel.redo()
            true
          } else false
        }
        WorkspaceShortcutAction.NextPage -> {
          if (!isWhiteboard && uiState.activePageIndex < uiState.pages.lastIndex) {
            navigateToPagePreservingZoomAndPosition(uiState.activePageIndex + 1)
            true
          } else false
        }
        WorkspaceShortcutAction.PreviousPage -> {
          if (!isWhiteboard && uiState.activePageIndex > 0) {
            navigateToPagePreservingZoomAndPosition(uiState.activePageIndex - 1)
            true
          } else false
        }
        is WorkspaceShortcutAction.PanCanvas -> {
          val canvas = canvasViewRef
          if (canvas != null && !isTextDoc) {
            canvas.panByDp(action.dxDp, action.dyDp)
            true
          } else false
        }
        WorkspaceShortcutAction.ZoomIn -> {
          val canvas = canvasViewRef
          if (canvas != null && !isTextDoc) {
            canvas.zoomBy(1.18f)
            true
          } else false
        }
        WorkspaceShortcutAction.ZoomOut -> {
          val canvas = canvasViewRef
          if (canvas != null && !isTextDoc) {
            canvas.zoomBy(0.85f)
            true
          } else false
        }
        WorkspaceShortcutAction.ZoomReset100 -> {
          val canvas = canvasViewRef
          if (canvas != null && !isTextDoc) {
            canvas.resetTo100Percent()
            true
          } else false
        }
        WorkspaceShortcutAction.ZoomFitPage -> {
          val canvas = canvasViewRef
          if (canvas != null && !isTextDoc) {
            canvas.fitToPage()
            true
          } else false
        }
        is WorkspaceShortcutAction.SelectTool -> {
          if (!isTextDoc && (!uiState.isReadOnly || action.tool == EditorTool.LASER)) {
            if (action.tool == EditorTool.TEXT) {
              viewModel.selectToolbarSection(ToolbarSection.UTILITIES)
            } else if (action.tool != EditorTool.LASSO) {
              viewModel.selectToolbarSection(ToolbarSection.PEN_AND_TOOLS)
            }
            viewModel.selectTool(action.tool)
            showToolProperties = false
            true
          } else false
        }
        WorkspaceShortcutAction.TogglePageSidebar -> {
          showPageSidebar = !showPageSidebar
          true
        }
        WorkspaceShortcutAction.ToggleReadOnly -> {
          showToolProperties = false
          viewModel.toggleReadOnly()
          true
        }
        WorkspaceShortcutAction.OpenExportShare -> {
          if (uiState.activeDocument != null && !uiState.isExporting) {
            showExportDialog = true
            true
          } else false
        }
        WorkspaceShortcutAction.OpenAudioRecording -> {
          showAudioSheet = true
          true
        }
        WorkspaceShortcutAction.OpenFlashcards -> {
          showStudySheet = true
          true
        }
        WorkspaceShortcutAction.ClearSelectionOrDismiss -> {
          when {
            showMathToolsMenu -> {
              showMathToolsMenu = false
              true
            }
            showToolProperties -> {
              showToolProperties = false
              true
            }
            showPageSidebar -> {
              showPageSidebar = false
              true
            }
            !uiState.selection.isEmpty -> {
              viewModel.clearSelection()
              true
            }
            else -> false
          }
        }
      }
    }
  }

  BackHandler {
    when {
      showExternalDisplaySheet -> showExternalDisplaySheet = false
      showAudioSheet -> showAudioSheet = false
      showStudySheet -> showStudySheet = false
      showElementsSheet -> showElementsSheet = false
      showExportDialog -> showExportDialog = false
      showMathToolsMenu -> showMathToolsMenu = false
      showToolProperties -> showToolProperties = false
      showPageSidebar -> showPageSidebar = false
      !uiState.selection.isEmpty -> viewModel.clearSelection()
      else -> {
        viewModel.flushPendingSaves()
        onNavigateBackToLibrary()
      }
    }
  }

  DisposableEffect(externalDisplayManager) {
    externalDisplayManager.onEditorVisibilityChanged(true)
    onDispose {
      externalDisplayManager.onEditorVisibilityChanged(false)
      viewModel.flushPendingSaves()
    }
  }

  val prevPageEntity = uiState.pages.getOrNull(uiState.activePageIndex - 1)
  val nextPageEntity = uiState.pages.getOrNull(uiState.activePageIndex + 1)
  val prevSnapshot = remember(
    prevPageEntity,
    uiState.pageThumbnailPayloads,
    uiState.pageThumbnailBackgrounds,
  ) {
    prevPageEntity?.let { prev ->
      AdjacentPageSnapshot(
        pageId = prev.id,
        pageIndex = prev.pageIndex,
        widthPt = prev.widthPt,
        heightPt = prev.heightPt,
        templateId = prev.templateId,
        paperColorArgb = prev.paperColorArgb,
        payload = uiState.pageThumbnailPayloads[prev.id],
        backgroundBitmap = uiState.pageThumbnailBackgrounds[prev.id],
      )
    }
  }
  val nextSnapshot = remember(
    nextPageEntity,
    uiState.pageThumbnailPayloads,
    uiState.pageThumbnailBackgrounds,
  ) {
    nextPageEntity?.let { next ->
      AdjacentPageSnapshot(
        pageId = next.id,
        pageIndex = next.pageIndex,
        widthPt = next.widthPt,
        heightPt = next.heightPt,
        templateId = next.templateId,
        paperColorArgb = next.paperColorArgb,
        payload = uiState.pageThumbnailPayloads[next.id],
        backgroundBitmap = uiState.pageThumbnailBackgrounds[next.id],
      )
    }
  }

  val currentZoomPercent = remember(
    uiState.viewport.scale,
    uiState.activePage,
    canvasWidthPx,
    canvasHeightPx,
    isWhiteboard,
  ) {
    if (isWhiteboard) {
      (uiState.viewport.scale * 100f).toInt().coerceIn(15, 600)
    } else {
      val page = uiState.activePage
      val fitScale = if (page != null && canvasWidthPx > 0 && canvasHeightPx > 0) {
        PageNavigationEngine.computeFitToPageScale(
          viewWidthPx = canvasWidthPx.toFloat(),
          viewHeightPx = canvasHeightPx.toFloat(),
          pageWidthPt = page.widthPt,
          pageHeightPt = page.heightPt,
        )
      } else {
        1f
      }
      PageNavigationEngine.computeZoomPercent(uiState.viewport.scale, fitScale)
    }
  }

  // Push live page content, live in-progress editing actions, viewport zoom/pan, adjacent pages, and Laser Pointer marks to Cast View
  val externalFrameSnapshot = remember(
    uiState.activePage,
    uiState.activePageIndex,
    uiState.pages.size,
    uiState.activePageContent,
    uiState.activePageBackgroundBitmap,
    prevSnapshot,
    nextSnapshot,
    uiState.viewport,
    uiState.liveLaserTrail,
    uiState.liveLaserOverlay,
    uiState.mathInstrumentOverlay,
    uiState.selection,
    liveEditingOverlay,
    isWhiteboard,
    settings.laserFadeDurationMs,
    settings.horizontalCastingEnabled,
    settings.castShowWritingTools,
    canvasWidthPx,
    canvasHeightPx,
  ) {
    val page = uiState.activePage
    val syncedOverlay = if (liveEditingOverlay.activeSelection != uiState.selection &&
      liveEditingOverlay.inProgressPayload == null &&
      liveEditingOverlay.lassoMarqueePoints.isEmpty()
    ) {
      liveEditingOverlay.copy(activeSelection = uiState.selection)
    } else {
      liveEditingOverlay
    }
    ExternalDisplayFrameSnapshot(
      pageWidthPt = page?.widthPt ?: PaperSize.A4.portraitWidthPt,
      pageHeightPt = page?.heightPt ?: PaperSize.A4.portraitHeightPt,
      templateId = page?.templateId ?: PaperTemplateType.RULED.id,
      paperColorArgb = page?.paperColorArgb ?: GreatnotesPaperColors.WARM_IVORY,
      isWhiteboard = isWhiteboard,
      activePageIndex = uiState.activePageIndex,
      totalPageCount = uiState.pages.size,
      payload = uiState.activePageContent ?: PageContentPayload(
        pageId = page?.id.orEmpty(),
        documentId = page?.documentId.orEmpty(),
      ),
      liveEditingOverlay = syncedOverlay,
      backgroundBitmap = uiState.activePageBackgroundBitmap,
      prevPageSnapshot = prevSnapshot,
      nextPageSnapshot = nextSnapshot,
      mediaBaseDir = viewModel.mediaBaseDir,
      hostViewport = uiState.viewport,
      hostCanvasWidthPx = canvasWidthPx.toFloat(),
      hostCanvasHeightPx = canvasHeightPx.toFloat(),
      laserTrail = uiState.liveLaserTrail,
      laserFadeDurationMs = settings.laserFadeDurationMs,
      laserOverlay = uiState.liveLaserOverlay,
      mathInstrumentOverlay = uiState.mathInstrumentOverlay,
      showWritingToolsOnCast = settings.castShowWritingTools,
      horizontalCastingEnabled = settings.horizontalCastingEnabled,
    )
  }

  LaunchedEffect(
    externalFrameSnapshot,
    settings.externalDisplayMode,
    settings.castViewLockScreenEnabled,
    settings.horizontalCastingEnabled,
  ) {
    externalDisplayManager.updateFrame(
      snapshot = externalFrameSnapshot,
      mode = settings.externalDisplayMode,
      lockScreen = settings.castViewLockScreenEnabled,
      horizontalCasting = settings.horizontalCastingEnabled,
    )
  }

  LaunchedEffect(uiState.statusMessage) {
    if (uiState.statusMessage != null) {
      delay(2200L)
      viewModel.consumeStatusMessage()
    }
  }

  // 4-Step Horizontal Casting Flow (ONLY when "Horizontal Casting" is toggled ON and casting in Default or Locked mode)
  val isInMultiWindowOrFloating = remember(activity, configuration, windowProfile.isSplitScreenOrMultiWindow) {
    val apiMultiWindow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      activity?.isInMultiWindowMode == true
    } else {
      false
    }
    apiMultiWindow || windowProfile.isSplitScreenOrMultiWindow
  }
  val isConfigLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
  val isNotebookLoaded = uiState.activeDocument != null && !uiState.isLoadingPage
  val isCurrentPageReady = uiState.activePage != null && (uiState.activePageContent != null || isTextDoc)
  val isEditorLayoutLandscapeNow = isConfigLandscape &&
    editorRootWidthPx > editorRootHeightPx &&
    editorRootWidthPx > 0 &&
    (isTextDoc || (canvasWidthPx > canvasHeightPx && canvasWidthPx > 0))
  val targetDocMatches = castOrientationState.targetDocumentId == null ||
    uiState.activeDocumentId == castOrientationState.targetDocumentId

  LaunchedEffect(
    isEditorLayoutLandscapeNow,
    isNotebookLoaded,
    isCurrentPageReady,
    targetDocMatches,
    uiState.activeDocumentId,
    uiState.activePage?.id,
  ) {
    if (isEditorLayoutLandscapeNow && isNotebookLoaded && isCurrentPageReady && targetDocMatches) {
      withFrameNanos {}
      hasRenderedLandscapeEditorFrame = true
    } else {
      hasRenderedLandscapeEditorFrame = false
    }
  }

  val castOrientationSessionKey = remember(
    externalDisplayState.activeDisplayId,
    settings.externalDisplayMode,
    settings.horizontalCastingEnabled,
  ) {
    val modeGroup = if (CastOrientationTransitionEngine.requiresHorizontalCastingFlow(
        mode = settings.externalDisplayMode,
        horizontalCastingEnabled = settings.horizontalCastingEnabled,
      )
    ) {
      "horizontal_casting"
    } else {
      "natural_casting"
    }
    "display:${externalDisplayState.activeDisplayId ?: -1}:$modeGroup"
  }

  val orientationReadinessSnapshot = remember(
    externalDisplayState.connectedDisplays.isNotEmpty(),
    castOrientationSessionKey,
    settings.externalDisplayMode,
    settings.horizontalCastingEnabled,
    isTextDoc,
    uiState.activeDocumentId,
    isNotebookLoaded,
    isCurrentPageReady,
    isConfigLandscape,
    editorRootWidthPx,
    editorRootHeightPx,
    canvasWidthPx,
    canvasHeightPx,
    hasRenderedLandscapeEditorFrame,
    externalDisplayState.actualSharedWidthPx,
    externalDisplayState.actualSharedHeightPx,
    isInMultiWindowOrFloating,
    activity,
  ) {
    CastOrientationReadinessSnapshot(
      hasConnectedDestination = externalDisplayState.connectedDisplays.isNotEmpty(),
      sessionKey = castOrientationSessionKey,
      mode = settings.externalDisplayMode,
      horizontalCastingEnabled = settings.horizontalCastingEnabled,
      isEditorActive = true,
      isTextDocument = isTextDoc,
      activeDocumentId = uiState.activeDocumentId,
      isNotebookLoaded = isNotebookLoaded,
      isCurrentPageReady = isCurrentPageReady,
      isConfigLandscape = isConfigLandscape,
      editorWidthPx = editorRootWidthPx,
      editorHeightPx = editorRootHeightPx,
      canvasWidthPx = canvasWidthPx,
      canvasHeightPx = canvasHeightPx,
      hasRenderedLandscapeEditorFrame = hasRenderedLandscapeEditorFrame,
      isSharedDisplayAvailable = externalDisplayState.connectedDisplays.isNotEmpty() &&
        externalDisplayState.actualSharedWidthPx > 0 &&
        externalDisplayState.actualSharedHeightPx > 0,
      actualSharedWidthPx = externalDisplayState.actualSharedWidthPx,
      actualSharedHeightPx = externalDisplayState.actualSharedHeightPx,
      isInMultiWindowOrFloatingMode = isInMultiWindowOrFloating,
      isActivityOrientationControlSupported = activity != null,
    )
  }

  val applyOrientationStep: (CastOrientationStepResult) -> Unit = { step ->
    castOrientationState = step.state
    externalDisplayManager.setOrientationLimitationNote(step.state.limitationMessage)
    externalDisplayManager.setPresentationContentStage(step.state.presentationContentStage)
    if (step.requestLandscapeRotationLock) {
      runCatching {
        activity?.requestedOrientation = CastOrientationTransitionEngine.TARGET_LANDSCAPE_ORIENTATION
      }
    } else if (step.restoreRequestedOrientation != null) {
      runCatching {
        activity?.requestedOrientation = step.restoreRequestedOrientation
      }
    }
    step.triggerDocumentLoad?.let { docReq ->
      onBeginConfirmedDocumentLoad(docReq)
    }
    step.consumePendingRequestId?.let { reqId ->
      onConsumePendingDocumentOpen(reqId)
    }
  }

  // Step 1: User opens a note -> if Horizontal Casting is ON (Default/Locked), phone rotates horizontal,
  // casted screen mirrors phone screen, and loading text rotates -90° if previously vertical.
  LaunchedEffect(pendingDocumentOpen?.requestId, editorRootWidthPx > 0 && editorRootHeightPx > 0) {
    val pending = pendingDocumentOpen ?: return@LaunchedEffect
    if (editorRootWidthPx <= 0 || editorRootHeightPx <= 0) return@LaunchedEffect
    if (castOrientationState.targetRequestId == pending.requestId) return@LaunchedEffect

    val currentRequested = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    val step = CastOrientationTransitionEngine.beginManualNoteOpen(
      currentState = castOrientationState,
      pendingOpen = pending,
      snapshot = orientationReadinessSnapshot,
      currentActivityRequestedOrientation = currentRequested,
    )
    applyOrientationStep(step)
    step.state.limitationMessage?.let { msg -> viewModel.showMessage(msg) }
  }

  // Reconcile Step 3 -> Step 4 completion, disconnects, mode switches, or Horizontal Casting toggles
  LaunchedEffect(orientationReadinessSnapshot, pendingDocumentOpen?.requestId) {
    if (editorRootWidthPx <= 0 || editorRootHeightPx <= 0) return@LaunchedEffect
    if (pendingDocumentOpen != null && castOrientationState.targetRequestId != pendingDocumentOpen.requestId) {
      return@LaunchedEffect
    }
    val currentRequested = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    val step = CastOrientationTransitionEngine.reconcile(
      currentState = castOrientationState,
      snapshot = orientationReadinessSnapshot,
      currentActivityRequestedOrientation = currentRequested,
    )
    applyOrientationStep(step)
  }

  val latestOrientationSnapshot by rememberUpdatedState(orientationReadinessSnapshot)

  // Step 2: Confirm screen is in horizontal mode — if not, wait 0.25s and retry up to 8 times!
  LaunchedEffect(castOrientationState.phase, castOrientationState.initializationId) {
    if (castOrientationState.phase == CastOrientationPhase.STEP_1_ROTATING_PHONE_HORIZONTAL ||
      castOrientationState.phase == CastOrientationPhase.STEP_2_CONFIRMING_HORIZONTAL
    ) {
      while (castOrientationState.phase == CastOrientationPhase.STEP_1_ROTATING_PHONE_HORIZONTAL ||
        castOrientationState.phase == CastOrientationPhase.STEP_2_CONFIRMING_HORIZONTAL
      ) {
        val step = CastOrientationTransitionEngine.evaluateHorizontalConfirmationCheck(
          currentState = castOrientationState,
          snapshot = latestOrientationSnapshot,
        )
        applyOrientationStep(step)
        step.state.limitationMessage?.let { msg -> viewModel.showMessage(msg) }
        val retryDelay = step.scheduleHorizontalRetryDelayMs
        if (retryDelay != null && step.state.phase == CastOrientationPhase.STEP_2_CONFIRMING_HORIZONTAL) {
          delay(retryDelay)
        } else {
          break
        }
      }
    }
  }

  // Step 3: Screen Sharing starts showing Default/Locked Document Loading Screen on both screens;
  // unlock device orientation after 1 second so the phone returns to portrait while notes finish loading!
  LaunchedEffect(
    castOrientationState.phase,
    castOrientationState.initializationId,
    castOrientationState.hasUnlockedDeviceOrientationInStep3,
  ) {
    if (castOrientationState.phase == CastOrientationPhase.STEP_3_SCREEN_SHARING_LOADING &&
      !castOrientationState.hasUnlockedDeviceOrientationInStep3
    ) {
      delay(CastOrientationTransitionEngine.STEP_3_DEVICE_UNLOCK_DELAY_MS)
      val step = CastOrientationTransitionEngine.onStep3DeviceUnlockTimerElapsed(
        currentState = castOrientationState,
        snapshot = latestOrientationSnapshot,
      )
      applyOrientationStep(step)
    }
  }

  // Always restore Rotation Lock & reset presentation stage cleanly when leaving the workspace editor
  DisposableEffect(activity) {
    onDispose {
      if (activity?.isChangingConfigurations != true && castOrientationState.isRotationLockActive) {
        val restore = castOrientationState.savedOriginalRequestedOrientation
          ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        runCatching {
          activity?.requestedOrientation = restore
        }
      }
      externalDisplayManager.setPresentationContentStage(CastPresentationContentStage.LIVE_DOCUMENT)
      externalDisplayManager.setOrientationLimitationNote(null)
      castOrientationState.targetRequestId?.let { onConsumePendingDocumentOpen(it) }
    }
  }

  val surroundColor = MaterialTheme.colorScheme.surfaceContainerHigh.toArgb()
  val horizontalSafeInsets = WindowInsets.displayCutout
    .union(WindowInsets.navigationBars)
    .only(WindowInsetsSides.Horizontal)

  Box(
    modifier = modifier
      .fillMaxSize()
      .onGloballyPositioned { coords ->
        if (editorRootWidthPx != coords.size.width) editorRootWidthPx = coords.size.width
        if (editorRootHeightPx != coords.size.height) editorRootHeightPx = coords.size.height
      },
  ) {
    Scaffold(
      modifier = Modifier
        .fillMaxSize()
        .onPreviewKeyEvent { keyEvent ->
          val action = WorkspaceKeyShortcutResolver.resolveComposeKeyEvent(keyEvent)
          if (action != null) executeShortcutAction(action) else false
        },
    containerColor = MaterialTheme.colorScheme.surface,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      Column {
        val handleLassoToggle: () -> Unit = {
          if (!isTextDoc) {
            if (uiState.activeTool == EditorTool.LASSO) {
              showToolProperties = !showToolProperties
            } else {
              viewModel.selectTool(EditorTool.LASSO)
              showToolProperties = false
            }
          }
        }
        val handleSelectSection: (ToolbarSection) -> Unit = { section ->
          viewModel.selectToolbarSection(section)
          if (settings.toolbarCollapsed) {
            scope.launch { settingsRepository.setToolbarCollapsed(false) }
          }
        }

        // Row 1: Responsive Top Bar
        // - Phone: [Back] [Document Title] [Share] [Hamburger ☰]
        // - Tablet / High-DPI / Chromebook: [Back] [Document Title] [Lasso] [Tools|Utilities] [Record] [Hamburger ☰] [Share]
        WorkspaceTopBar(
          documentTitle = activeDocTitle,
          isShareEnabled = uiState.activeDocument != null && !uiState.isExporting,
          onBackToHome = {
            viewModel.flushPendingSaves()
            onNavigateBackToLibrary()
          },
          onShareClick = { showExportDialog = true },
          useTabletTopBarAndTabs = windowProfile.useTabletTopBarAndTabs,
          activeSection = uiState.activeToolbarSection,
          isLassoSelected = uiState.activeTool == EditorTool.LASSO,
          isReadOnly = uiState.isReadOnly,
          recorderState = uiState.audioRecorderState,
          showSectionSelectors = !isTextDoc,
          onLassoClick = handleLassoToggle,
          onSelectSection = handleSelectSection,
          onRecordClick = { showAudioSheet = true },
          showPageSidebar = showPageSidebar,
          isWhiteboard = isWhiteboard,
          isTextDoc = isTextDoc,
          currentPageOneBased = if (uiState.pages.isEmpty()) 0 else uiState.activePageIndex + 1,
          totalPages = uiState.pages.size,
          isBookmarked = uiState.activePage?.isBookmarked == true,
          isExternalDisplayPresenting = externalDisplayState.isCastViewActive,
          hasExternalDisplayConnected = externalDisplayState.connectedDisplays.isNotEmpty(),
          onToggleSidebar = { showPageSidebar = !showPageSidebar },
          onPrevPage = { navigateToPagePreservingZoomAndPosition(uiState.activePageIndex - 1) },
          onNextPage = { navigateToPagePreservingZoomAndPosition(uiState.activePageIndex + 1) },
          onAddPageAfterCurrent = { viewModel.addPage(insertAfterCurrent = true) },
          onOpenExternalDisplay = {
            externalDisplayManager.refreshDisplays()
            showExternalDisplaySheet = true
          },
          onToggleReadOnly = {
            showToolProperties = false
            viewModel.toggleReadOnly()
          },
          onToggleBookmark = { viewModel.toggleCurrentPageBookmark() },
          onAddWhiteboardSticky = {
            if (!uiState.isReadOnly) {
              val sticky = viewModel.createQuickStickyNote(x = -105f, y = -70f)
              editingTextBox = sticky to false
            }
          },
          onFitWhiteboardContent = { canvasViewRef?.fitToContent() },
          onCenterWhiteboardOrigin = { canvasViewRef?.centerOnOrigin() },
        )

        // Row 2:
        // - Tablet / High-DPI / Chromebook ("Googlebooks"): Open Document Tabs Bar
        // - Phone: Icon-only [Lasso (left)] [Tools | Utilities (middle)] [Record (right)]
        if (windowProfile.useTabletTopBarAndTabs) {
          WorkspaceTabletTabsBar(
            openTabs = uiState.openTabs,
            activeDocumentId = uiState.activeDocumentId,
            onSelectTab = { docId -> viewModel.switchToTab(docId) },
            onCloseTab = { docId -> viewModel.closeTab(docId) },
            onOpenNewTabFromLibrary = {
              viewModel.flushPendingSaves()
              onNavigateBackToLibrary()
            },
          )
        } else {
          WorkspaceSectionBar(
            activeSection = uiState.activeToolbarSection,
            isLassoSelected = uiState.activeTool == EditorTool.LASSO,
            isReadOnly = uiState.isReadOnly,
            recorderState = uiState.audioRecorderState,
            showSectionSelectors = !isTextDoc,
            onLassoClick = handleLassoToggle,
            onSelectSection = handleSelectSection,
            onRecordClick = { showAudioSheet = true },
            isTextDoc = isTextDoc,
          )
        }
      }
    },
  ) { innerPadding ->
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .windowInsetsPadding(horizontalSafeInsets),
    ) {
      if (useInlineSidebar) {
        AnimatedVisibility(
          visible = showPageSidebar,
          enter = slideInHorizontally { -it } + fadeIn(),
          exit = slideOutHorizontally { -it } + fadeOut(),
        ) {
          PageSidebarPanel(
            uiState = uiState,
            viewModel = viewModel,
            onClose = { showPageSidebar = false },
            onSelectPage = navigateToPagePreservingZoomAndPosition,
          )
        }
      }

      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxSize(),
      ) {
        AnimatedVisibility(visible = uiState.audioRecorderState.isRecording) {
          LiveAudioRecordingBanner(
            recorderState = uiState.audioRecorderState,
            onAddBookmark = { viewModel.addLiveAudioBookmark() },
            onTogglePause = { viewModel.togglePauseAudioRecording() },
            onStopAndSave = { viewModel.stopAndSaveAudioRecording() },
          )
        }

        var overlayContainerSize by remember { mutableStateOf(IntSize.Zero) }
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { overlayContainerSize = it },
        ) {
          val activePage = uiState.activePage
          val activePayload = uiState.activePageContent

          if (activePage != null && isTextDoc) {
            TypedDocumentEditor(
              documentTitle = activeDocTitle,
              payload = activePayload ?: PageContentPayload(
                pageId = activePage.id,
                documentId = activePage.documentId,
              ),
              paperColorArgb = activePage.paperColorArgb,
              isReadOnly = uiState.isReadOnly,
              onBlocksChanged = { newBlocks, desc ->
                viewModel.updateTypedBlocks(newBlocks, desc)
              },
              modifier = Modifier.fillMaxSize(),
            )
          } else if (activePage != null) {
            AndroidView(
              factory = { ctx ->
                GreatnotesCanvasView(ctx).apply {
                  canvasViewRef = this
                }
              },
              update = { canvasView ->
                canvasViewRef = canvasView
                canvasView.isInfiniteCanvas = isWhiteboard
                canvasView.isReadOnly = uiState.isReadOnly
                canvasView.activeTool = uiState.activeTool
                canvasView.activeColorArgb = uiState.activeColorArgb
                canvasView.tapeColorArgb = uiState.tapeColorArgb
                canvasView.laserColorArgb = settings.activeLaserColorArgb
                canvasView.laserPointerMode = settings.laserPointerMode
                canvasView.laserFadeDurationMs = settings.laserFadeDurationMs
                canvasView.mathInstrumentOverlay = uiState.mathInstrumentOverlay
                canvasView.pageNavigationDirection = settings.pageNavigationDirection
                canvasView.canCreatePageByEdgeDrag = canCreatePageAtEndBoundary
                canvasView.activeStrokeWidthPt = uiState.activeStrokeWidthPt
                canvasView.activeShapeMode = uiState.shapeMode
                canvasView.shapeFillEnabled = uiState.shapeFillEnabled
                canvasView.straightLineHighlighter = settings.straightLineHighlighter
                canvasView.eraserMode = uiState.eraserMode
                canvasView.eraserRadiusPt = uiState.eraserRadiusPt
                canvasView.lassoMode = uiState.lassoMode
                canvasView.selectionFilter = uiState.selectionFilter

                canvasView.stylusOnlyDrawing = settings.stylusOnlyDrawing
                canvasView.palmRejection = settings.palmRejection
                canvasView.strokeSmoothing = settings.strokeSmoothing
                canvasView.scribbleToEraseEnabled = settings.scribbleToEraseEnabled
                canvasView.circleToSelectEnabled = settings.circleToSelectEnabled
                canvasView.holdToShapeEnabled = settings.holdToShapeEnabled
                canvasView.shapeRecognitionHoldMs = settings.shapeRecognitionHoldMs

                canvasView.onPayloadMutated = { before, after, label ->
                  viewModel.onPayloadMutated(before, after, label)
                }
                canvasView.onSelectionChanged = { sel -> viewModel.onSelectionChanged(sel) }
                canvasView.onViewportChanged = { vp -> viewModel.onViewportChanged(vp) }
                canvasView.onZoomInteraction = { viewModel.triggerZoomBar() }
                canvasView.onPageNavigationGesture = { delta ->
                  navigateToPagePreservingZoomAndPosition(uiState.activePageIndex + delta)
                }
                canvasView.onContinuousPageChanged = { newIndex, syncedViewport ->
                  viewModel.onContinuousPageChanged(newIndex, syncedViewport)
                }
                canvasView.onSinglePageTransitionProgressChanged = { progress, committedTargetPageIndex ->
                  externalDisplayManager.updateSinglePageTransitionProgress(
                    progress = progress,
                    committedTargetPageIndex = committedTargetPageIndex,
                  )
                }
                canvasView.onPagePanInteraction = { viewModel.triggerPageNavBar() }
                canvasView.onEdgeDragProgress = { dir, prog ->
                  edgeDragDirection = dir
                  edgeDragProgress = prog
                }
                canvasView.onEdgeDragCommit = { dir ->
                  edgeDragDirection = EdgeDragDirection.NONE
                  edgeDragProgress = 0f
                  viewModel.createPageFromEdgeDrag(dir)
                }
                canvasView.onLaserTrailUpdated = { trail ->
                  viewModel.updateLiveLaserTrail(trail)
                }
                canvasView.onLaserOverlayChanged = { overlay ->
                  viewModel.updateLiveLaserOverlay(overlay)
                }
                canvasView.onMathInstrumentChanged = { overlay ->
                  viewModel.updateMathInstrumentOverlay(overlay)
                }
                canvasView.onLiveEditingOverlayChanged = { overlay ->
                  liveEditingOverlay = overlay
                }
                canvasView.onTapeToggled = { tapeId -> viewModel.toggleTapeReveal(tapeId) }
                canvasView.onShortcutAction = { action -> executeShortcutAction(action) }
                canvasView.onCanvasSizeChanged = { w, h ->
                  if (canvasWidthPx != w) canvasWidthPx = w
                  if (canvasHeightPx != h) canvasHeightPx = h
                }
                canvasView.onTextBoxTapped = { box ->
                  if (!uiState.isReadOnly) {
                    editingTextBox = box to true
                  }
                }
                canvasView.onCreateTextBoxAt = { px, py ->
                  if (!uiState.isReadOnly) {
                    openNewTextBoxAt(px, py)
                  }
                }
                canvasView.onHyperlinkActivated = { link ->
                  if (!link.targetPageId.isNullOrBlank()) {
                    viewModel.jumpToPageById(link.targetPageId)
                    viewModel.showMessage("Jumped to ${link.label}")
                  } else if (!link.targetUrl.isNullOrBlank()) {
                    val url = link.targetUrl
                    if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
                      val launched = runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                      }.isSuccess
                      if (!launched) {
                        viewModel.showMessage("No browser available to open link")
                      }
                    } else {
                      viewModel.showMessage("Unsupported link scheme")
                    }
                  }
                }

                val pageChanged = lastBoundPageId != activePage.id
                if (pageChanged) {
                  lastBoundPageId = activePage.id
                }

                canvasView.configurePage(
                  pageId = activePage.id,
                  activePageIndex = uiState.activePageIndex,
                  totalPageCount = uiState.pages.size,
                  widthPt = activePage.widthPt,
                  heightPt = activePage.heightPt,
                  templateId = activePage.templateId,
                  paperColorArgb = activePage.paperColorArgb,
                  surroundColor = surroundColor,
                  payload = activePayload ?: PageContentPayload(
                    pageId = activePage.id,
                    documentId = activePage.documentId,
                  ),
                  selection = uiState.selection,
                  backgroundBitmap = uiState.activePageBackgroundBitmap,
                  mediaBaseDir = viewModel.mediaBaseDir,
                  prevPageSnapshot = prevSnapshot,
                  nextPageSnapshot = nextSnapshot,
                  savedViewport = uiState.viewport,
                  resetViewport = pageChanged,
                )
              },
              modifier = Modifier
                .fillMaxSize()
                .testTag("greatnotes_native_canvas"),
            )
          } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              Text("No document open", style = MaterialTheme.typography.bodyLarge)
            }
          }

          // Section 4.1 Edge-Drag Page Creation Handles & Live Preview (ONLY on final page boundary!)
          if (!isTextDoc && !isWhiteboard && activePage != null && !uiState.isReadOnly) {
            EdgeDragPageHandles(
              enabled = canCreatePageAtEndBoundary,
              activePageIndex = uiState.activePageIndex,
              totalPageCount = uiState.pages.size,
              pageNavigationDirection = settings.pageNavigationDirection,
              onProgressChanged = { dir, prog ->
                edgeDragDirection = dir
                edgeDragProgress = prog
              },
              onCommitCreate = { dir ->
                viewModel.createPageFromEdgeDrag(dir)
              },
            )
            EdgeDragNewPagePreview(
              direction = if (canCreatePageAtEndBoundary) edgeDragDirection else EdgeDragDirection.NONE,
              progress = if (canCreatePageAtEndBoundary) edgeDragProgress else 0f,
              nextPageNumber = uiState.pages.size + 1,
              modifier = Modifier.zIndex(4f),
            )
          }

          // Greatnotes 2.0 Hold & Drop Floating Tools Toolbar (8 Predefined Snap Positions)
          if (!isTextDoc) {
            val density = LocalDensity.current
            val haptics = LocalHapticFeedback.current
            val contextualVisible = uiState.contextualBarMode != ContextualBottomBarMode.HIDDEN

            var repositionSession by remember { mutableStateOf(FloatingToolbarRepositionSession()) }
            val isDraggingToolbar = repositionSession.isDragging
            val effectiveToolbarCollapsed = repositionSession.effectiveCollapsed(settings.toolbarCollapsed)
            var dragOffsetX by remember { mutableFloatStateOf(0f) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }
            var restingToolbarLeftPx by remember { mutableFloatStateOf(0f) }
            var restingToolbarTopPx by remember { mutableFloatStateOf(0f) }
            var restingToolbarSize by remember { mutableStateOf(IntSize.Zero) }
            var activeDragToolbarSize by remember { mutableStateOf(IntSize.Zero) }
            var dragStartLeftPx by remember { mutableFloatStateOf(0f) }
            var dragStartTopPx by remember { mutableFloatStateOf(0f) }
            var candidateSnapPosition by remember { mutableStateOf<ToolbarDockPosition?>(null) }

            val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
            val snapBounds = remember(overlayContainerSize, navBarBottomPx, contextualVisible, density) {
              with(density) {
                FloatingToolbarSnapBounds(
                  containerWidthPx = overlayContainerSize.width.toFloat().coerceAtLeast(1f),
                  containerHeightPx = overlayContainerSize.height.toFloat().coerceAtLeast(1f),
                  insetLeftPx = 10.dp.toPx(),
                  insetTopPx = 10.dp.toPx(),
                  insetRightPx = 10.dp.toPx(),
                  insetBottomPx = navBarBottomPx + (if (contextualVisible) 76.dp.toPx() else 12.dp.toPx()),
                )
              }
            }

            // Show translucent snap-zone targets across the canvas while dragging (all 8 valid positions)
            FloatingToolbarSnapZonesOverlay(
              visible = isDraggingToolbar,
              highlightedTarget = candidateSnapPosition ?: settings.toolbarDockPosition,
              contextualBottomBarVisible = contextualVisible,
              modifier = Modifier.zIndex(2.5f),
            )

            val dockAlignment = when (settings.toolbarDockPosition) {
              ToolbarDockPosition.TOP -> Alignment.TopCenter
              ToolbarDockPosition.BOTTOM -> Alignment.BottomCenter
              ToolbarDockPosition.TOP_LEFT -> Alignment.TopStart
              ToolbarDockPosition.TOP_RIGHT -> Alignment.TopEnd
              ToolbarDockPosition.CENTER_LEFT -> Alignment.CenterStart
              ToolbarDockPosition.CENTER_RIGHT -> Alignment.CenterEnd
              ToolbarDockPosition.BOTTOM_LEFT -> Alignment.BottomStart
              ToolbarDockPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
            }
            val bottomDockSpacing = if (contextualVisible) 76.dp else 12.dp
            val dockPaddingModifier = when (settings.toolbarDockPosition) {
              ToolbarDockPosition.TOP -> Modifier.padding(top = 10.dp, start = 10.dp, end = 10.dp)
              ToolbarDockPosition.BOTTOM -> Modifier
                .navigationBarsPadding()
                .padding(bottom = bottomDockSpacing, start = 10.dp, end = 10.dp)
              ToolbarDockPosition.TOP_LEFT -> Modifier.padding(top = 10.dp, start = 10.dp, end = 10.dp, bottom = 76.dp)
              ToolbarDockPosition.TOP_RIGHT -> Modifier.padding(top = 10.dp, start = 10.dp, end = 10.dp, bottom = 76.dp)
              ToolbarDockPosition.CENTER_LEFT -> Modifier
                .navigationBarsPadding()
                .padding(start = 10.dp, top = 16.dp, bottom = bottomDockSpacing, end = 10.dp)
              ToolbarDockPosition.CENTER_RIGHT -> Modifier
                .navigationBarsPadding()
                .padding(end = 10.dp, top = 16.dp, bottom = bottomDockSpacing, start = 10.dp)
              ToolbarDockPosition.BOTTOM_LEFT -> Modifier
                .navigationBarsPadding()
                .padding(bottom = bottomDockSpacing, start = 10.dp, end = 10.dp, top = 12.dp)
              ToolbarDockPosition.BOTTOM_RIGHT -> Modifier
                .navigationBarsPadding()
                .padding(bottom = bottomDockSpacing, start = 10.dp, end = 10.dp, top = 12.dp)
            }

            RepositionableToolsToolbar(
              activeSection = uiState.activeToolbarSection,
              activeTool = uiState.activeTool,
              dockPosition = settings.toolbarDockPosition,
              isCollapsed = effectiveToolbarCollapsed,
              isReadOnly = uiState.isReadOnly,
              penColorArgb = uiState.penColorArgb,
              pencilColorArgb = uiState.pencilColorArgb,
              highlighterColorArgb = uiState.highlighterColorArgb,
              shapeColorArgb = uiState.shapeColorArgb,
              tapeColorArgb = uiState.tapeColorArgb,
              laserColorArgb = settings.activeLaserColorArgb,
              showElementsSheet = showElementsSheet,
              showStudySheet = showStudySheet,
              showMathToolsMenu = showMathToolsMenu,
              hasActiveMathInstrument = uiState.mathInstrumentOverlay.isActive,
              onToggleMathTools = {
                if (uiState.isReadOnly) {
                  viewModel.showMessage("Read-only mode is active — open menu to unlock mathematics tools")
                } else {
                  showToolProperties = false
                  showMathToolsMenu = !showMathToolsMenu
                }
              },
              isDragging = isDraggingToolbar,
              onDragStarted = {
                showToolProperties = false
                showMathToolsMenu = false
                dragStartLeftPx = restingToolbarLeftPx
                dragStartTopPx = restingToolbarTopPx
                dragOffsetX = 0f
                dragOffsetY = 0f
                candidateSnapPosition = settings.toolbarDockPosition
                // Automatically collapse toolbar during repositioning; previous state restores on drop/cancel
                repositionSession = repositionSession.beginDrag(settings.toolbarCollapsed)
              },
              onDragDelta = { dx, dy ->
                val measuredSize = if (activeDragToolbarSize.width > 0) activeDragToolbarSize else restingToolbarSize
                val toolbarW = measuredSize.width.toFloat().coerceAtLeast(48f)
                val toolbarH = measuredSize.height.toFloat().coerceAtLeast(48f)
                val (clampedX, clampedY) = FloatingToolbarSnapEngine.clampDragOffset(
                  baseLeftPx = dragStartLeftPx,
                  baseTopPx = dragStartTopPx,
                  toolbarWidthPx = toolbarW,
                  toolbarHeightPx = toolbarH,
                  rawDeltaXPx = dragOffsetX + dx,
                  rawDeltaYPx = dragOffsetY + dy,
                  bounds = snapBounds,
                )
                dragOffsetX = clampedX
                dragOffsetY = clampedY
                val liveCenterX = dragStartLeftPx + clampedX + toolbarW * 0.5f
                val liveCenterY = dragStartTopPx + clampedY + toolbarH * 0.5f
                val resolved = FloatingToolbarSnapEngine.resolveNearestSnapPosition(
                  dragCenterXPx = liveCenterX,
                  dragCenterYPx = liveCenterY,
                  bounds = snapBounds,
                )
                if (resolved != candidateSnapPosition) {
                  candidateSnapPosition = resolved
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
              },
              onDragEnded = {
                val targetPosition = candidateSnapPosition ?: settings.toolbarDockPosition
                repositionSession = repositionSession.finishDrag().first
                dragOffsetX = 0f
                dragOffsetY = 0f
                candidateSnapPosition = null
                if (targetPosition != settings.toolbarDockPosition) {
                  scope.launch { settingsRepository.setToolbarDockPosition(targetPosition) }
                }
              },
              onDragCancelled = {
                repositionSession = repositionSession.finishDrag().first
                dragOffsetX = 0f
                dragOffsetY = 0f
                candidateSnapPosition = null
              },
              onSelectTool = { tool ->
                if (uiState.isReadOnly && tool != EditorTool.LASER) {
                  viewModel.showMessage("Read-only mode is active — open menu to unlock editing")
                } else if (uiState.activeTool == tool) {
                  showMathToolsMenu = false
                  showToolProperties = !showToolProperties
                } else {
                  viewModel.selectTool(tool)
                  showToolProperties = false
                  showMathToolsMenu = false
                }
              },
              onImportPhoto = {
                if (uiState.isReadOnly) {
                  viewModel.showMessage("Read-only mode is active — tap the lock icon to insert photos")
                } else {
                  imagePickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                  )
                }
              },
              onSelectTextTool = {
                if (uiState.isReadOnly) {
                  viewModel.showMessage("Read-only mode is active — tap the lock icon to edit text")
                } else {
                  if (uiState.activeTool == EditorTool.TEXT) {
                    showToolProperties = !showToolProperties
                  } else {
                    viewModel.selectTool(EditorTool.TEXT)
                  }
                }
              },
              onInsertHyperlink = {
                if (uiState.isReadOnly) {
                  viewModel.showMessage("Read-only mode is active — tap the lock icon to insert hyperlinks")
                } else {
                  openNewHyperlink()
                }
              },
              onOpenStickers = {
                if (uiState.isReadOnly) {
                  viewModel.showMessage("Read-only mode is active — tap the lock icon to insert stickers")
                } else {
                  showElementsSheet = true
                }
              },
              onOpenFlashcards = {
                showStudySheet = true
              },
              onToggleCollapsed = {
                val nextCollapsed = !settings.toolbarCollapsed
                if (nextCollapsed) {
                  showToolProperties = false
                  showMathToolsMenu = false
                }
                scope.launch { settingsRepository.setToolbarCollapsed(nextCollapsed) }
              },
              modifier = Modifier
                .align(dockAlignment)
                .zIndex(if (isDraggingToolbar) 5f else 3f)
                .then(dockPaddingModifier)
                .onGloballyPositioned { coords ->
                  if (!isDraggingToolbar) {
                    val pos = coords.positionInParent()
                    restingToolbarLeftPx = pos.x
                    restingToolbarTopPx = pos.y
                    restingToolbarSize = coords.size
                  } else {
                    activeDragToolbarSize = coords.size
                  }
                }
                .graphicsLayer {
                  translationX = dragOffsetX
                  translationY = dragOffsetY
                },
            )

            // Tool Properties Panel, Mathematics Tools Picker & Active HUD, and Lasso Selection Action Bar
            val isToolbarHorizontalTop = settings.toolbarDockPosition.isTopRow &&
              !FloatingToolbarSnapEngine.shouldUseVerticalLayout(settings.toolbarDockPosition, windowProfile.widthDp)
            val panelTopOffset = if (isToolbarHorizontalTop && !settings.toolbarCollapsed) {
              72.dp
            } else {
              12.dp
            }

            Column(
              modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(3f)
                .padding(top = panelTopOffset),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              AnimatedVisibility(
                visible = showMathToolsMenu && !isDraggingToolbar && !uiState.isReadOnly,
                enter = slideInVertically { -it / 2 } + fadeIn(),
                exit = slideOutVertically { -it / 2 } + fadeOut(),
              ) {
                MathInstrumentsPickerPanel(
                  activeInstrument = uiState.mathInstrumentOverlay.activeInstrument,
                  onSelectInstrument = { type ->
                    viewModel.toggleMathInstrument(type)
                    showMathToolsMenu = false
                  },
                  onClearInstrument = {
                    viewModel.dismissMathInstrument()
                    showMathToolsMenu = false
                  },
                  onDismiss = { showMathToolsMenu = false },
                )
              }

              AnimatedVisibility(
                visible = uiState.mathInstrumentOverlay.activeInstrument != null &&
                  !showMathToolsMenu &&
                  !showToolProperties &&
                  !isDraggingToolbar,
                enter = fadeIn(),
                exit = fadeOut(),
              ) {
                uiState.mathInstrumentOverlay.activeInstrument?.let { activeMath ->
                  ActiveMathInstrumentHudBar(
                    instrument = activeMath,
                    liveMeasurementLabel = uiState.mathInstrumentOverlay.liveMeasurementLabel,
                    isReadOnly = uiState.isReadOnly,
                    onToggleSnapping = { viewModel.toggleMathInstrumentSnapping() },
                    onFlipTriangle = { viewModel.flipMathInstrument() },
                    onResetAngle = { viewModel.resetMathInstrumentAngle() },
                    onStampCompassCircle = { viewModel.stampCompassCircle() },
                    onStampProtractorAngle = { viewModel.stampProtractorAngle() },
                    onSwitchInstrument = { showMathToolsMenu = true },
                    onDismiss = { viewModel.dismissMathInstrument() },
                  )
                }
              }

              AnimatedVisibility(
                visible = showToolProperties && !isDraggingToolbar && (!uiState.isReadOnly || uiState.activeTool == EditorTool.LASER),
                enter = slideInVertically { -it / 2 } + fadeIn(),
                exit = slideOutVertically { -it / 2 } + fadeOut(),
              ) {
                ToolPropertiesFloatingPanel(
                  uiState = uiState,
                  settings = settings,
                  onSelectColor = { argb ->
                    val activeTool = uiState.activeTool
                    viewModel.setActiveColor(argb)
                    scope.launch {
                      when (activeTool) {
                        EditorTool.PENCIL -> settingsRepository.setPencilColorArgb(argb)
                        EditorTool.HIGHLIGHTER -> settingsRepository.setHighlighterColorArgb(argb)
                        EditorTool.SHAPE -> settingsRepository.setShapeColorArgb(argb)
                        EditorTool.TAPE -> settingsRepository.setTapeColorArgb(argb)
                        else -> settingsRepository.setPenColorArgb(argb)
                      }
                    }
                  },
                  onAddSharedCustomColor = { argb ->
                    scope.launch { settingsRepository.addSharedCustomColor(argb) }
                  },
                  onRemoveSharedCustomColor = { argb ->
                    scope.launch { settingsRepository.removeSharedCustomColor(argb) }
                  },
                  onChangeStrokeWidth = { viewModel.setActiveStrokeWidth(it) },
                  onSelectEraserMode = { viewModel.setEraserMode(it) },
                  onChangeEraserRadius = { viewModel.setEraserRadius(it) },
                  onSelectShapeMode = { viewModel.setShapeMode(it) },
                  onToggleShapeFill = { viewModel.setShapeFillEnabled(it) },
                  onToggleStraightLineHighlighter = { enabled ->
                    scope.launch { settingsRepository.setStraightLineHighlighter(enabled) }
                  },
                  onSelectLassoMode = { viewModel.setLassoMode(it) },
                  onChangeSelectionFilter = { viewModel.setSelectionFilter(it) },
                  onPasteClipboard = { viewModel.pasteClipboard() },
                  onCreateTextBox = {
                    val page = uiState.activePage
                    openNewTextBoxAt(
                      if (isWhiteboard) -120f else ((page?.widthPt ?: 595f) * 0.5f - 120f).coerceAtLeast(24f),
                      if (isWhiteboard) -34f else ((page?.heightPt ?: 842f) * 0.3f).coerceAtLeast(24f),
                    )
                  },
                  onHideAllTape = { viewModel.setAllTapesRevealed(false) },
                  onRevealAllTape = { viewModel.setAllTapesRevealed(true) },
                  onClearAllTape = { viewModel.clearAllTapes() },
                  onSelectLaserColor = { argb ->
                    scope.launch { settingsRepository.setLaserColorArgb(argb) }
                  },
                  onSelectWritableLaserColor = { argb ->
                    scope.launch { settingsRepository.setWritableLaserColorArgb(argb) }
                  },
                  onSelectLaserPointerMode = { mode ->
                    scope.launch { settingsRepository.setLaserPointerMode(mode) }
                  },
                  onChangeLaserFadeMs = { ms ->
                    scope.launch { settingsRepository.setLaserFadeDurationMs(ms) }
                  },
                  onDismiss = { showToolProperties = false },
                )
              }

              AnimatedVisibility(
                visible = !uiState.selection.isEmpty && !uiState.isReadOnly,
                enter = fadeIn(),
                exit = fadeOut(),
              ) {
                SelectionActionFloatingBar(
                  selectionCount = uiState.selection.count,
                  isLocked = uiState.isSelectionLocked,
                  canEditText = uiState.selectedSingleTextBox != null,
                  canEditImage = uiState.selectedSingleImage != null,
                  canEditLink = uiState.selectedSingleHyperlink != null,
                  canConvertHandwriting = uiState.selection.strokeIds.isNotEmpty(),
                  sharedCustomColors = settings.sharedCustomColors,
                  onEditText = { uiState.selectedSingleTextBox?.let { editingTextBox = it to true } },
                  onEditImage = { uiState.selectedSingleImage?.let { editingImage = it } },
                  onEditLink = { uiState.selectedSingleHyperlink?.let { editingHyperlink = it to true } },
                  onConvertHandwriting = {
                    val result = viewModel.recognizeSelectedHandwriting()
                    if (result != null) {
                      pendingHandwritingConversion = result
                    } else {
                      viewModel.showMessage("Select pen or pencil strokes to convert")
                    }
                  },
                  onSaveAsElement = {
                    if (uiState.elementCollections.isNotEmpty()) showSaveElementDialog = true
                  },
                  onCopy = { viewModel.copySelection() },
                  onCut = { viewModel.cutSelection() },
                  onDuplicate = { viewModel.duplicateSelection() },
                  onRecolor = { viewModel.recolorSelection(it) },
                  onLayerAction = { viewModel.applyLayerAction(it) },
                  onToggleLock = { viewModel.toggleLockSelection() },
                  onDelete = { viewModel.deleteSelection() },
                )
              }
            }
          }

          // Infinite Whiteboard Mini-Map HUD
          if (isWhiteboard && activePayload != null) {
            WhiteboardMiniMapHud(
              payload = activePayload,
              viewport = uiState.viewport,
              onFitContent = { canvasViewRef?.fitToContent() },
              onCenterOrigin = { canvasViewRef?.centerOnOrigin() },
              modifier = Modifier
                .align(Alignment.BottomEnd)
                .zIndex(2f)
                .navigationBarsPadding()
                .padding(end = 12.dp, bottom = 84.dp),
            )
          }

          // Transient Action Feedback Pill
          androidx.compose.animation.AnimatedVisibility(
            visible = uiState.statusMessage != null || uiState.isExporting,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .zIndex(5f)
              .navigationBarsPadding()
              .padding(bottom = 84.dp),
          ) {
            val msg = if (uiState.isExporting) "Exporting document…" else uiState.statusMessage
            if (msg != null) {
              Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.inverseSurface,
                shadowElevation = 4.dp,
              ) {
                Text(
                  text = msg,
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.inverseOnSurface,
                  modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
              }
            }
          }

          // Section 5 Contextual Bottom Bar (Hidden by default; Page Navigation Mode or Zoom Mode)
          if (!isTextDoc) {
            ContextualBottomBar(
              mode = uiState.contextualBarMode,
              isWhiteboard = isWhiteboard,
              currentPageOneBased = if (uiState.pages.isEmpty()) 0 else uiState.activePageIndex + 1,
              totalPages = uiState.pages.size,
              zoomScale = uiState.viewport.scale,
              zoomPercent = currentZoomPercent,
              canUndo = uiState.canUndo,
              canRedo = uiState.canRedo,
              isReadOnly = uiState.isReadOnly,
              onPrevPage = { navigateToPagePreservingZoomAndPosition(uiState.activePageIndex - 1) },
              onNextPage = { navigateToPagePreservingZoomAndPosition(uiState.activePageIndex + 1) },
              onZoomOut = { canvasViewRef?.zoomBy(0.85f) },
              onZoomIn = { canvasViewRef?.zoomBy(1.2f) },
              onZoomFit = { canvasViewRef?.fitToPage() },
              onZoomFitWidth = { canvasViewRef?.fitToWidth() },
              onZoomReset100 = { canvasViewRef?.resetTo100Percent() },
              onUndo = { viewModel.undo() },
              onRedo = { viewModel.redo() },
              modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(4f),
            )
          }

          // Compact-screen Slide-Over Page & Outline Sidebar Drawer with click-to-dismiss scrim
          if (!useInlineSidebar) {
            androidx.compose.animation.AnimatedVisibility(
              visible = showPageSidebar,
              enter = fadeIn(),
              exit = fadeOut(),
              modifier = Modifier
                .fillMaxSize()
                .zIndex(5.5f),
            ) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.36f))
                  .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                  ) { showPageSidebar = false },
              )
            }
            androidx.compose.animation.AnimatedVisibility(
              visible = showPageSidebar,
              enter = slideInHorizontally { -it } + fadeIn(),
              exit = slideOutHorizontally { -it } + fadeOut(),
              modifier = Modifier
                .align(Alignment.CenterStart)
                .zIndex(6f),
            ) {
              PageSidebarPanel(
                uiState = uiState,
                viewModel = viewModel,
                onClose = { showPageSidebar = false },
                onSelectPage = navigateToPagePreservingZoomAndPosition,
              )
            }
          }
        }
      }
    }
    }

    val showInitialPendingStageA = pendingDocumentOpen != null &&
      castOrientationState.targetRequestId != pendingDocumentOpen.requestId
    if (castOrientationState.showDeviceLoadingScreen || showInitialPendingStageA) {
      CastLandscapeTransitionLoadingOverlay(
        rotationDegrees = if (showInitialPendingStageA && !isConfigLandscape) {
          CastOrientationTransitionEngine.LOADING_TEXT_ROTATION_DEGREES
        } else {
          castOrientationState.loadingTextRotationDegrees
        },
        isDocumentLoadingStage = castOrientationState.phase == CastOrientationPhase.STEP_3_SCREEN_SHARING_LOADING,
        modifier = Modifier.zIndex(10f),
      )
    }
  }

  // Document Object Dialogs & Sheets
  editingTextBox?.let { (box, isExisting) ->
    TextBoxEditorDialog(
      initialBox = box,
      isExisting = isExisting,
      onDismiss = { editingTextBox = null },
      onSave = { saved ->
        viewModel.upsertTextBox(saved)
        editingTextBox = null
      },
      onDelete = if (isExisting) {
        {
          viewModel.deleteTextBox(box.id)
          editingTextBox = null
        }
      } else null,
    )
  }

  editingImage?.let { image ->
    ImageInspectorDialog(
      image = image,
      onDismiss = { editingImage = null },
      onApply = { updated ->
        viewModel.updateImageObject(updated)
        editingImage = null
      },
      onDelete = {
        viewModel.deleteSelection()
        editingImage = null
      },
    )
  }

  editingHyperlink?.let { (link, isExisting) ->
    HyperlinkEditorDialog(
      initialLink = link,
      isExisting = isExisting,
      pages = uiState.pages,
      onDismiss = { editingHyperlink = null },
      onSave = { saved ->
        viewModel.upsertHyperlink(saved)
        editingHyperlink = null
      },
      onDelete = if (isExisting) {
        {
          viewModel.deleteHyperlink(link.id)
          editingHyperlink = null
        }
      } else null,
    )
  }

  if (showElementsSheet) {
    ElementsSheet(
      collections = uiState.elementCollections,
      items = uiState.elementItems,
      hasActiveSelection = !uiState.selection.isEmpty,
      onDismiss = { showElementsSheet = false },
      onStampElement = { item -> viewModel.stampElement(item) },
      onDeleteElement = { item -> viewModel.deleteElement(item) },
      onCreateCollection = { name -> viewModel.createElementCollection(name) },
      onSaveSelectionAsElement = { colId, name -> viewModel.saveSelectionAsElement(colId, name) },
    )
  }

  if (showSaveElementDialog && uiState.elementCollections.isNotEmpty()) {
    SaveSelectionAsElementDialog(
      collections = uiState.elementCollections,
      onDismiss = { showSaveElementDialog = false },
      onSave = { colId, name ->
        viewModel.saveSelectionAsElement(colId, name)
        showSaveElementDialog = false
      },
    )
  }

  pendingHandwritingConversion?.let { recognition ->
    HandwritingConversionDialog(
      recognition = recognition,
      onDismiss = { pendingHandwritingConversion = null },
      onInsertKeepInk = { text ->
        viewModel.convertSelectedHandwritingToText(text, replaceOriginalStrokes = false)
        pendingHandwritingConversion = null
      },
      onReplaceInk = { text ->
        viewModel.convertSelectedHandwritingToText(text, replaceOriginalStrokes = true)
        pendingHandwritingConversion = null
      },
    )
  }

  if (showExportDialog) {
    val safeFileName = activeDocTitle.replace(Regex("[^a-zA-Z0-9._ -]"), "_").ifBlank { "Greatnotes_Document" }
    ExportDocumentDialog(
      documentTitle = activeDocTitle,
      pageNumberOneBased = uiState.activePageIndex + 1,
      totalPages = uiState.pages.size,
      isExporting = uiState.isExporting,
      onDismiss = { showExportDialog = false },
      onSharePdf = {
        showExportDialog = false
        viewModel.shareDocumentAsPdf(context)
      },
      onShareCurrentPagePng = {
        showExportDialog = false
        viewModel.shareCurrentPageAsPng(context)
      },
      onExportFullPdf = {
        exportCurrentPageOnly = false
        showExportDialog = false
        exportPdfLauncher.launch("$safeFileName.pdf")
      },
      onExportCurrentPagePdf = {
        exportCurrentPageOnly = true
        showExportDialog = false
        exportPdfLauncher.launch("${safeFileName}_page_${uiState.activePageIndex + 1}.pdf")
      },
      onExportCurrentPagePng = {
        showExportDialog = false
        exportPngLauncher.launch("${safeFileName}_page_${uiState.activePageIndex + 1}.png")
      },
    )
  }

  if (showAudioSheet) {
    val pageNumberById = remember(uiState.pages) {
      uiState.pages.mapIndexed { idx, page -> page.id to (idx + 1) }.toMap()
    }
    AudioNotesSheet(
      recordings = uiState.audioRecordings,
      recorderState = uiState.audioRecorderState,
      playbackState = uiState.audioPlaybackState,
      micPermissionDenied = micPermissionDenied,
      activePageId = uiState.activePage?.id,
      pageNumberById = pageNumberById,
      onRequestStartRecording = requestStartAudioRecording,
      onAddLiveBookmark = { viewModel.addLiveAudioBookmark() },
      onTogglePauseRecording = { viewModel.togglePauseAudioRecording() },
      onStopAndSaveRecording = { viewModel.stopAndSaveAudioRecording() },
      onPlayOrToggle = { rec, startAt -> viewModel.playOrToggleAudio(rec, startAt) },
      onSeek = { pos -> viewModel.seekAudio(pos) },
      onCycleSpeed = { viewModel.cycleAudioSpeed() },
      onJumpToBookmark = { rec, bookmark ->
        bookmark.pageId?.let { viewModel.jumpToPageById(it) }
        viewModel.playOrToggleAudio(rec, startAtMs = bookmark.timestampMs)
      },
      onRenameRecording = { id, title -> viewModel.renameAudioRecording(id, title) },
      onDeleteRecording = { rec -> viewModel.deleteAudioRecording(rec) },
      onDismiss = { showAudioSheet = false },
    )
  }

  if (showStudySheet) {
    StudyModeSheet(
      documentId = uiState.activeDocumentId,
      documentTitle = activeDocTitle,
      decks = uiState.studyDecks,
      allCards = uiState.studyCards,
      onCreateDeck = { title, linkToDoc -> viewModel.createStudyDeck(title, linkToDoc) },
      onRenameDeck = { deckId, newTitle -> viewModel.renameStudyDeck(deckId, newTitle) },
      onDeleteDeck = { deckId -> viewModel.deleteStudyDeck(deckId) },
      onUpsertCard = { deckId, front, back, hint, existingId ->
        viewModel.upsertFlashcard(deckId, front, back, hint, existingId)
      },
      onDeleteCard = { cardId -> viewModel.deleteFlashcard(cardId) },
      onReviewCard = { card, rating -> viewModel.reviewFlashcard(card, rating) },
      onImportFromCurrentPage = { deckId -> viewModel.importFlashcardsFromCurrentPage(deckId) },
      onJumpToPage = { pageId ->
        viewModel.jumpToPageById(pageId)
        showStudySheet = false
      },
      onDismiss = { showStudySheet = false },
    )
  }

  if (showExternalDisplaySheet) {
    ExternalDisplaySheet(
      displayState = externalDisplayState,
      selectedMode = settings.externalDisplayMode,
      lockScreenEnabled = settings.castViewLockScreenEnabled,
      horizontalCastingEnabled = settings.horizontalCastingEnabled,
      privacyModeEnabled = settings.castPrivacyModeEnabled,
      privacyBackgroundPreset = settings.castPrivacyBackgroundPreset,
      onSelectMode = { mode ->
        scope.launch { settingsRepository.setExternalDisplayMode(mode) }
        externalDisplayManager.updateMode(mode)
      },
      onToggleLockScreen = { enabled ->
        scope.launch { settingsRepository.setCastViewLockScreenEnabled(enabled) }
        externalDisplayManager.updateLockScreenEnabled(enabled)
      },
      onToggleHorizontalCasting = { enabled ->
        scope.launch { settingsRepository.setHorizontalCastingEnabled(enabled) }
        externalDisplayManager.updateHorizontalCastingEnabled(enabled)
      },
      onTogglePrivacyMode = { enabled ->
        scope.launch { settingsRepository.setCastPrivacyModeEnabled(enabled) }
        externalDisplayManager.updatePrivacyModeEnabled(enabled)
      },
      onApplyPrivacyBackgroundPreset = { preset ->
        scope.launch { settingsRepository.setCastPrivacyBackgroundPreset(preset) }
        externalDisplayManager.updatePrivacyBackgroundPreset(preset)
      },
      onSelectDestination = { displayId ->
        externalDisplayManager.selectDestination(displayId)
      },
      onRefreshDisplays = { externalDisplayManager.refreshDisplays() },
      onOpenSystemCastSettings = { ExternalDisplayManager.openSystemWirelessDisplaySettings(context) },
      onDismiss = { showExternalDisplaySheet = false },
    )
  }
}
