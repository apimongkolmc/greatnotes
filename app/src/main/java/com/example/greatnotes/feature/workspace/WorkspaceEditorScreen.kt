package com.example.greatnotes.feature.workspace

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import com.example.greatnotes.core.adaptive.LocalAdaptiveWindowProfile
import com.example.greatnotes.core.adaptive.WorkspaceKeyShortcutResolver
import com.example.greatnotes.core.adaptive.WorkspaceShortcutAction
import com.example.greatnotes.core.display.ExternalDisplayFrameSnapshot
import com.example.greatnotes.core.display.ExternalDisplayManager
import com.example.greatnotes.core.display.LiveCanvasEditingOverlay
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.handwriting.HandwritingRecognitionResult
import com.example.greatnotes.core.model.ContextualBottomBarMode
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.EdgeDragDirection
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
) {
  val context = LocalContext.current
  val windowProfile = LocalAdaptiveWindowProfile.current
  val useInlineSidebar = isExpandedWidth || windowProfile.inlinePersistentSidebar
  var canvasViewRef by remember { mutableStateOf<GreatnotesCanvasView?>(null) }
  var lastBoundPageId by remember { mutableStateOf<String?>(null) }
  var showToolProperties by remember { mutableStateOf(false) }
  var showPageSidebar by remember { mutableStateOf(false) }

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
    val targetPage = uiState.pages.getOrNull(targetIndex)
    val canvas = canvasViewRef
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
            canvas.setZoomScale(1.0f)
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
    externalDisplayManager.startMonitoring(
      initialMode = settings.externalDisplayMode,
      initialLockScreenEnabled = settings.castViewLockScreenEnabled,
    )
    externalDisplayManager.onEditorVisibilityChanged(true)
    onDispose {
      externalDisplayManager.onEditorVisibilityChanged(false)
      viewModel.flushPendingSaves()
    }
  }

  // Push live page content, live in-progress editing actions, viewport zoom/pan, and Laser Pointer marks to Cast View
  val externalFrameSnapshot = remember(
    uiState.activePage,
    uiState.activePageContent,
    uiState.activePageBackgroundBitmap,
    uiState.viewport,
    uiState.liveLaserTrail,
    uiState.selection,
    liveEditingOverlay,
    isWhiteboard,
    settings.laserFadeDurationMs,
    canvasViewRef?.width,
    canvasViewRef?.height,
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
      payload = uiState.activePageContent ?: PageContentPayload(
        pageId = page?.id.orEmpty(),
        documentId = page?.documentId.orEmpty(),
      ),
      liveEditingOverlay = syncedOverlay,
      backgroundBitmap = uiState.activePageBackgroundBitmap,
      mediaBaseDir = viewModel.mediaBaseDir,
      hostViewport = uiState.viewport,
      hostCanvasWidthPx = (canvasViewRef?.width ?: 0).toFloat(),
      hostCanvasHeightPx = (canvasViewRef?.height ?: 0).toFloat(),
      laserTrail = uiState.liveLaserTrail,
      laserFadeDurationMs = settings.laserFadeDurationMs,
    )
  }

  LaunchedEffect(
    externalFrameSnapshot,
    settings.externalDisplayMode,
    settings.castViewLockScreenEnabled,
  ) {
    externalDisplayManager.updateFrame(
      snapshot = externalFrameSnapshot,
      mode = settings.externalDisplayMode,
      lockScreen = settings.castViewLockScreenEnabled,
    )
  }

  LaunchedEffect(uiState.statusMessage) {
    if (uiState.statusMessage != null) {
      delay(2200L)
      viewModel.consumeStatusMessage()
    }
  }

  val surroundColor = MaterialTheme.colorScheme.surfaceContainerHigh.toArgb()
  val horizontalSafeInsets = WindowInsets.displayCutout
    .union(WindowInsets.navigationBars)
    .only(WindowInsetsSides.Horizontal)

  Scaffold(
    modifier = modifier
      .fillMaxSize()
      .onPreviewKeyEvent { keyEvent ->
        val action = WorkspaceKeyShortcutResolver.resolveComposeKeyEvent(keyEvent)
        if (action != null) executeShortcutAction(action) else false
      },
    containerColor = MaterialTheme.colorScheme.surface,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      Column {
        // Section 3.1 Top Bar: Strictly [Back to Home] [Document Name] [Share]
        WorkspaceTopBar(
          documentTitle = activeDocTitle,
          isShareEnabled = uiState.activeDocument != null && !uiState.isExporting,
          onBackToHome = {
            viewModel.flushPendingSaves()
            onNavigateBackToLibrary()
          },
          onShareClick = { showExportDialog = true },
        )

        // Section 3.2 Section Bar: [Lasso] [Pen & Tools] [Utilities] [Record]
        WorkspaceSectionBar(
          activeSection = uiState.activeToolbarSection,
          isLassoSelected = uiState.activeTool == EditorTool.LASSO,
          isReadOnly = uiState.isReadOnly,
          recorderState = uiState.audioRecorderState,
          showSectionSelectors = !isTextDoc,
          onLassoClick = {
            if (!isTextDoc) {
              if (uiState.activeTool == EditorTool.LASSO) {
                showToolProperties = !showToolProperties
              } else {
                viewModel.selectTool(EditorTool.LASSO)
                showToolProperties = false
              }
            }
          },
          onSelectSection = { section -> viewModel.selectToolbarSection(section) },
          onRecordClick = { showAudioSheet = true },
        )

        // Section 4.3 Sidebar & Page Navigation: [SidebarButton] [←] [PG] of [TPG] [→]
        SidebarAndPageNavStrip(
          showPageSidebar = showPageSidebar,
          isWhiteboard = isWhiteboard,
          isTextDoc = isTextDoc,
          currentPageOneBased = if (uiState.pages.isEmpty()) 0 else uiState.activePageIndex + 1,
          totalPages = uiState.pages.size,
          isReadOnly = uiState.isReadOnly,
          isBookmarked = uiState.activePage?.isBookmarked == true,
          isExternalDisplayPresenting = externalDisplayState.isCastViewActive,
          hasExternalDisplayConnected = externalDisplayState.connectedDisplays.isNotEmpty(),
          onToggleSidebar = { showPageSidebar = !showPageSidebar },
          onPrevPage = { navigateToPagePreservingZoomAndPosition(uiState.activePageIndex - 1) },
          onNextPage = { navigateToPagePreservingZoomAndPosition(uiState.activePageIndex + 1) },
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

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxSize()
            .clipToBounds(),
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
                canvasView.laserColorArgb = settings.laserColorArgb
                canvasView.laserFadeDurationMs = settings.laserFadeDurationMs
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
                canvasView.onLiveEditingOverlayChanged = { overlay ->
                  liveEditingOverlay = overlay
                }
                canvasView.onTapeToggled = { tapeId -> viewModel.toggleTapeReveal(tapeId) }
                canvasView.onShortcutAction = { action -> executeShortcutAction(action) }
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

          // Section 3.3 Repositionable & Collapsible Tools Toolbar (Top, Bottom, Left Corner, Right Corner)
          if (!isTextDoc) {
            val dockAlignment = when (settings.toolbarDockPosition) {
              ToolbarDockPosition.TOP -> Alignment.TopCenter
              ToolbarDockPosition.BOTTOM -> Alignment.BottomCenter
              ToolbarDockPosition.LEFT_CORNER -> Alignment.CenterStart
              ToolbarDockPosition.RIGHT_CORNER -> Alignment.CenterEnd
            }
            val contextualVisible = uiState.contextualBarMode != ContextualBottomBarMode.HIDDEN
            val dockPaddingModifier = when (settings.toolbarDockPosition) {
              ToolbarDockPosition.TOP -> Modifier.padding(top = 10.dp, start = 10.dp, end = 10.dp)
              ToolbarDockPosition.BOTTOM -> Modifier
                .navigationBarsPadding()
                .padding(
                  bottom = if (contextualVisible) 76.dp else 12.dp,
                  start = 10.dp,
                  end = 10.dp,
                )
              ToolbarDockPosition.LEFT_CORNER -> Modifier.padding(start = 10.dp, top = 12.dp, bottom = 76.dp)
              ToolbarDockPosition.RIGHT_CORNER -> Modifier.padding(end = 34.dp, top = 12.dp, bottom = 76.dp)
            }

            RepositionableToolsToolbar(
              activeSection = uiState.activeToolbarSection,
              activeTool = uiState.activeTool,
              dockPosition = settings.toolbarDockPosition,
              isCollapsed = settings.toolbarCollapsed,
              isReadOnly = uiState.isReadOnly,
              penColorArgb = uiState.penColorArgb,
              pencilColorArgb = uiState.pencilColorArgb,
              highlighterColorArgb = uiState.highlighterColorArgb,
              shapeColorArgb = uiState.shapeColorArgb,
              tapeColorArgb = uiState.tapeColorArgb,
              laserColorArgb = settings.laserColorArgb,
              showToolProperties = showToolProperties,
              showElementsSheet = showElementsSheet,
              showStudySheet = showStudySheet,
              onSelectTool = { tool ->
                if (uiState.activeTool == tool) {
                  showToolProperties = !showToolProperties
                } else {
                  viewModel.selectTool(tool)
                  showToolProperties = false
                }
              },
              onToggleToolProperties = { showToolProperties = !showToolProperties },
              onImportPhoto = {
                if (!uiState.isReadOnly) {
                  imagePickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                  )
                }
              },
              onSelectTextTool = {
                if (!uiState.isReadOnly) {
                  if (uiState.activeTool == EditorTool.TEXT) {
                    showToolProperties = !showToolProperties
                  } else {
                    viewModel.selectTool(EditorTool.TEXT)
                  }
                }
              },
              onInsertHyperlink = {
                if (!uiState.isReadOnly) openNewHyperlink()
              },
              onOpenStickers = {
                if (!uiState.isReadOnly) showElementsSheet = true
              },
              onOpenFlashcards = {
                showStudySheet = true
              },
              onChangeDockPosition = { pos ->
                scope.launch { settingsRepository.setToolbarDockPosition(pos) }
              },
              onToggleCollapsed = {
                val nextCollapsed = !settings.toolbarCollapsed
                if (nextCollapsed) showToolProperties = false
                scope.launch { settingsRepository.setToolbarCollapsed(nextCollapsed) }
              },
              modifier = Modifier
                .align(dockAlignment)
                .zIndex(3f)
                .then(dockPaddingModifier),
            )

            // Tool Properties Panel & Lasso Selection Action Bar
            val panelAlignment = if (settings.toolbarDockPosition == ToolbarDockPosition.TOP) {
              Alignment.TopCenter
            } else {
              Alignment.TopCenter
            }
            val panelTopOffset = if (settings.toolbarDockPosition == ToolbarDockPosition.TOP && !settings.toolbarCollapsed) {
              72.dp
            } else {
              12.dp
            }

            Column(
              modifier = Modifier
                .align(panelAlignment)
                .zIndex(3f)
                .padding(top = panelTopOffset),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              AnimatedVisibility(
                visible = showToolProperties && (!uiState.isReadOnly || uiState.activeTool == EditorTool.LASER),
                enter = slideInVertically { -it / 2 } + fadeIn(),
                exit = slideOutVertically { -it / 2 } + fadeOut(),
              ) {
                ToolPropertiesFloatingPanel(
                  uiState = uiState,
                  settings = settings,
                  onSelectColor = { viewModel.setActiveColor(it) },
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
              canUndo = uiState.canUndo,
              canRedo = uiState.canRedo,
              isReadOnly = uiState.isReadOnly,
              onPrevPage = { navigateToPagePreservingZoomAndPosition(uiState.activePageIndex - 1) },
              onNextPage = { navigateToPagePreservingZoomAndPosition(uiState.activePageIndex + 1) },
              onZoomOut = { canvasViewRef?.zoomBy(0.85f) },
              onZoomIn = { canvasViewRef?.zoomBy(1.2f) },
              onZoomFit = { canvasViewRef?.fitToPage() },
              onZoomFitWidth = { canvasViewRef?.fitToWidth() },
              onZoomReset100 = { canvasViewRef?.setZoomScale(1.0f) },
              onUndo = { viewModel.undo() },
              onRedo = { viewModel.redo() },
              modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(4f),
            )
          }

          // Compact-screen Slide-Over Page & Outline Sidebar Drawer
          if (!useInlineSidebar) {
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
              )
            }
          }
        }
      }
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
      onSelectMode = { mode ->
        scope.launch { settingsRepository.setExternalDisplayMode(mode) }
        externalDisplayManager.updateMode(mode)
      },
      onToggleLockScreen = { enabled ->
        scope.launch { settingsRepository.setCastViewLockScreenEnabled(enabled) }
        externalDisplayManager.updateLockScreenEnabled(enabled)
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
