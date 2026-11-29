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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PresentToAll
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WidthWide
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import com.example.greatnotes.core.designsystem.ExpressiveFloatingToolbar
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.HyperlinkObject
import com.example.greatnotes.core.model.ImageObject
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.SaveStatus
import com.example.greatnotes.core.model.TextBoxObject
import com.example.greatnotes.core.rendering.GreatnotesCanvasView
import com.example.greatnotes.core.storage.GreatnotesSettings
import com.example.greatnotes.core.storage.SettingsRepository
import com.example.greatnotes.feature.study.StudyModeSheet
import com.example.greatnotes.feature.typedoc.TypedDocumentEditor
import com.example.ui.theme.ExpressiveMotion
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
) {
  val context = LocalContext.current
  var canvasViewRef by remember { mutableStateOf<GreatnotesCanvasView?>(null) }
  var lastBoundPageId by remember { mutableStateOf<String?>(null) }
  var showToolProperties by remember { mutableStateOf(false) }
  var showPageSidebar by remember { mutableStateOf(false) }

  // Stage 5 Dialog & Sheet State
  var editingTextBox by remember { mutableStateOf<Pair<TextBoxObject, Boolean>?>(null) }
  var editingImage by remember { mutableStateOf<ImageObject?>(null) }
  var editingHyperlink by remember { mutableStateOf<Pair<HyperlinkObject, Boolean>?>(null) }
  var showElementsSheet by remember { mutableStateOf(false) }
  var showSaveElementDialog by remember { mutableStateOf(false) }
  var showExportDialog by remember { mutableStateOf(false) }
  var exportCurrentPageOnly by remember { mutableStateOf(false) }

  // Stage 6 Sheet, Presentation & Permission State
  var showAudioSheet by remember { mutableStateOf(false) }
  var showStudySheet by remember { mutableStateOf(false) }
  var isPresenting by remember { mutableStateOf(false) }
  var micPermissionDenied by remember { mutableStateOf(false) }

  val scope = rememberCoroutineScope()

  // Runtime RECORD_AUDIO permission request for Audio Notes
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

  BackHandler {
    when {
      isPresenting -> isPresenting = false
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

  DisposableEffect(Unit) {
    onDispose {
      viewModel.flushPendingSaves()
    }
  }

  LaunchedEffect(uiState.statusMessage) {
    if (uiState.statusMessage != null) {
      delay(2200L)
      viewModel.consumeStatusMessage()
    }
  }

  val surroundColor = MaterialTheme.colorScheme.surfaceContainerHigh.toArgb()

  val topBarInsets = WindowInsets.statusBars
    .union(WindowInsets.displayCutout)
    .union(WindowInsets.captionBar)

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.surface,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      if (!isPresenting) {
      // Top Navigation, Multi-Tab Strip, Undo/Redo, Export, Sidebar Toggle & Autosave Status
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 3.dp,
        shadowElevation = 2.dp,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("workspace_top_bar"),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(topBarInsets),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            IconButton(
              onClick = {
                viewModel.flushPendingSaves()
                onNavigateBackToLibrary()
              },
              modifier = Modifier.testTag("workspace_back_button"),
            ) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Library")
            }

            IconButton(
              onClick = { showPageSidebar = !showPageSidebar },
              modifier = Modifier.testTag("toggle_page_sidebar_button"),
            ) {
              Icon(
                Icons.Rounded.ViewSidebar,
                contentDescription = "Toggle page and outline sidebar",
                tint = if (showPageSidebar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            if (isExpandedWidth) {
              // Expanded tablet layout: inline multi-document tab strip
              OpenDocumentTabsStrip(
                uiState = uiState,
                viewModel = viewModel,
                onNavigateBackToLibrary = onNavigateBackToLibrary,
                modifier = Modifier
                  .weight(1f)
                  .padding(horizontal = 4.dp),
              )
            } else {
              // Compact phone layout: show active document title clearly in the top bar
              Text(
                text = uiState.activeDocument?.title
                  ?: uiState.openTabs.firstOrNull { it.documentId == uiState.activeDocumentId }?.title
                  ?: "Document",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                  .weight(1f)
                  .padding(horizontal = 4.dp)
                  .testTag("workspace_document_title"),
              )
            }

            // Document-Scoped Undo / Redo
            IconButton(
              onClick = { viewModel.undo() },
              enabled = uiState.canUndo && !uiState.isReadOnly,
              modifier = Modifier.testTag("workspace_undo_button"),
            ) {
              Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
            }
            IconButton(
              onClick = { viewModel.redo() },
              enabled = uiState.canRedo && !uiState.isReadOnly,
              modifier = Modifier.testTag("workspace_redo_button"),
            ) {
              Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
            }

            // Audio Notes Button
            IconButton(
              onClick = { showAudioSheet = true },
              enabled = uiState.activeDocument != null,
              modifier = Modifier.testTag("workspace_audio_button"),
            ) {
              Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = "Audio notes",
                tint = if (uiState.audioRecorderState.isRecording) {
                  MaterialTheme.colorScheme.error
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
              )
            }

            // Study Mode (SM-2 Flashcards) Button
            IconButton(
              onClick = { showStudySheet = true },
              enabled = uiState.activeDocument != null,
              modifier = Modifier.testTag("workspace_study_button"),
            ) {
              Icon(
                Icons.Rounded.School,
                contentDescription = "Study flashcards",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            // Presentation Mode (Laser Pointer) Button
            if (!isTextDoc) {
              IconButton(
                onClick = {
                  showToolProperties = false
                  showPageSidebar = false
                  viewModel.clearSelection()
                  isPresenting = true
                },
                enabled = uiState.activeDocument != null,
                modifier = Modifier.testTag("workspace_present_button"),
              ) {
                Icon(
                  Icons.Rounded.PresentToAll,
                  contentDescription = "Presentation mode",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            // Share & Export PDF / PNG Button
            IconButton(
              onClick = { showExportDialog = true },
              enabled = uiState.activeDocument != null && !uiState.isExporting,
              modifier = Modifier.testTag("workspace_export_button"),
            ) {
              Icon(Icons.Rounded.FileUpload, contentDescription = "Share or export document")
            }

            SaveStatusBadge(
              status = uiState.saveStatus,
              compact = !isExpandedWidth,
            )
          }

          // Compact multi-tab strip directly underneath primary row when 2+ documents are open
          if (!isExpandedWidth && uiState.openTabs.size > 1) {
            OpenDocumentTabsStrip(
              uiState = uiState,
              viewModel = viewModel,
              onNavigateBackToLibrary = onNavigateBackToLibrary,
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, bottom = 6.dp),
            )
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        }
      }
      } // end if (!isPresenting)
    },
  ) { innerPadding ->
    // Main Split Area: Optional Docked Sidebar (tablet) + Native Canvas & Expressive Overlays
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      if (isExpandedWidth) {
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
            documentTitle = uiState.activeDocument?.title ?: "Document",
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
              canvasView.isReadOnly = uiState.isReadOnly || isPresenting
              canvasView.activeTool = uiState.activeTool
              canvasView.activeColorArgb = uiState.activeColorArgb
              canvasView.tapeColorArgb = uiState.tapeColorArgb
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
              canvasView.onTapeToggled = { tapeId -> viewModel.toggleTapeReveal(tapeId) }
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

        // Top Floating Material 3 Expressive Handwriting & Document Tool Dock (Canvas documents only)
        if (!isTextDoc && !isPresenting) {
        Column(
          modifier = Modifier
            .align(Alignment.TopCenter)
            .zIndex(2f)
            .padding(top = 10.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          ExpressiveFloatingToolbar(
            scrollable = true,
            modifier = Modifier
              .padding(horizontal = 10.dp)
              .testTag("workspace_tool_dock"),
          ) {
            ToolDockItem(
              icon = Icons.Rounded.Create,
              label = "Pen",
              selected = !uiState.isReadOnly && uiState.activeTool == EditorTool.PEN,
              accentDotColor = Color(uiState.penColorArgb),
              tag = "tool_pen_button",
              onClick = {
                if (uiState.activeTool == EditorTool.PEN) {
                  showToolProperties = !showToolProperties
                } else {
                  viewModel.selectTool(EditorTool.PEN)
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.BorderColor,
              label = "Pencil",
              selected = !uiState.isReadOnly && uiState.activeTool == EditorTool.PENCIL,
              accentDotColor = Color(uiState.pencilColorArgb),
              tag = "tool_pencil_button",
              onClick = {
                if (uiState.activeTool == EditorTool.PENCIL) {
                  showToolProperties = !showToolProperties
                } else {
                  viewModel.selectTool(EditorTool.PENCIL)
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.Brush,
              label = "Highlighter",
              selected = !uiState.isReadOnly && uiState.activeTool == EditorTool.HIGHLIGHTER,
              accentDotColor = Color(uiState.highlighterColorArgb),
              tag = "tool_highlighter_button",
              onClick = {
                if (uiState.activeTool == EditorTool.HIGHLIGHTER) {
                  showToolProperties = !showToolProperties
                } else {
                  viewModel.selectTool(EditorTool.HIGHLIGHTER)
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.AutoFixHigh,
              label = "Eraser",
              selected = !uiState.isReadOnly && uiState.activeTool == EditorTool.ERASER,
              tag = "tool_eraser_button",
              onClick = {
                if (uiState.activeTool == EditorTool.ERASER) {
                  showToolProperties = !showToolProperties
                } else {
                  viewModel.selectTool(EditorTool.ERASER)
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.VisibilityOff,
              label = "Study Tape",
              selected = !uiState.isReadOnly && uiState.activeTool == EditorTool.TAPE,
              accentDotColor = Color(uiState.tapeColorArgb),
              tag = "tool_tape_button",
              onClick = {
                if (uiState.activeTool == EditorTool.TAPE) {
                  showToolProperties = !showToolProperties
                } else {
                  viewModel.selectTool(EditorTool.TAPE)
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.Category,
              label = "Shapes",
              selected = !uiState.isReadOnly && uiState.activeTool == EditorTool.SHAPE,
              accentDotColor = Color(uiState.shapeColorArgb),
              tag = "tool_shape_button",
              onClick = {
                if (uiState.activeTool == EditorTool.SHAPE) {
                  showToolProperties = !showToolProperties
                } else {
                  viewModel.selectTool(EditorTool.SHAPE)
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.TextFields,
              label = "Text Box",
              selected = !uiState.isReadOnly && uiState.activeTool == EditorTool.TEXT,
              tag = "tool_text_button",
              onClick = {
                if (uiState.activeTool == EditorTool.TEXT) {
                  showToolProperties = !showToolProperties
                } else {
                  viewModel.selectTool(EditorTool.TEXT)
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.Image,
              label = "Insert Image",
              selected = false,
              tag = "tool_insert_image_button",
              onClick = {
                if (!uiState.isReadOnly) {
                  imagePickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                  )
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.AutoAwesomeMosaic,
              label = "Elements & Stickers",
              selected = showElementsSheet,
              tag = "tool_elements_button",
              onClick = {
                if (!uiState.isReadOnly) {
                  showElementsSheet = true
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.AddLink,
              label = "Insert Link",
              selected = false,
              tag = "tool_insert_link_button",
              onClick = {
                if (!uiState.isReadOnly) {
                  openNewHyperlink()
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.Gesture,
              label = "Lasso",
              selected = !uiState.isReadOnly && uiState.activeTool == EditorTool.LASSO,
              tag = "tool_lasso_button",
              onClick = {
                if (uiState.activeTool == EditorTool.LASSO) {
                  showToolProperties = !showToolProperties
                } else {
                  viewModel.selectTool(EditorTool.LASSO)
                }
              },
            )
            ToolDockItem(
              icon = Icons.Rounded.PanTool,
              label = "Pan",
              selected = !uiState.isReadOnly && uiState.activeTool == EditorTool.PAN,
              tag = "tool_pan_button",
              onClick = {
                showToolProperties = false
                viewModel.selectTool(EditorTool.PAN)
              },
            )

            Spacer(modifier = Modifier.width(2.dp))

            // Quick Tool Properties Toggle
            ToolDockItem(
              icon = Icons.Rounded.Tune,
              label = "Tool options",
              selected = showToolProperties,
              tag = "tool_options_button",
              onClick = { showToolProperties = !showToolProperties },
            )

            // Read-Only Mode Lock
            ToolDockItem(
              icon = if (uiState.isReadOnly) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
              label = if (uiState.isReadOnly) "Disable Read-Only Mode" else "Enable Read-Only Mode",
              selected = uiState.isReadOnly,
              tag = "tool_readonly_button",
              onClick = {
                showToolProperties = false
                viewModel.toggleReadOnly()
              },
            )

            // Bookmark Current Page
            IconButton(
              onClick = { viewModel.toggleCurrentPageBookmark() },
              modifier = Modifier
                .size(40.dp)
                .testTag("bookmark_page_button"),
            ) {
              Icon(
                imageVector = if (uiState.activePage?.isBookmarked == true) {
                  Icons.Rounded.Bookmark
                } else {
                  Icons.Rounded.BookmarkBorder
                },
                contentDescription = "Bookmark page",
                tint = if (uiState.activePage?.isBookmarked == true) {
                  MaterialTheme.colorScheme.secondary
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
              )
            }
          }

          AnimatedVisibility(
            visible = showToolProperties && !uiState.isReadOnly,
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
              onEditText = {
                uiState.selectedSingleTextBox?.let { editingTextBox = it to true }
              },
              onEditImage = {
                uiState.selectedSingleImage?.let { editingImage = it }
              },
              onEditLink = {
                uiState.selectedSingleHyperlink?.let { editingHyperlink = it to true }
              },
              onSaveAsElement = {
                if (uiState.elementCollections.isNotEmpty()) {
                  showSaveElementDialog = true
                }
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
        } // end if (!isTextDoc)

        // Infinite Canvas Whiteboard Mini-Map HUD
        if (isWhiteboard && !isPresenting && activePayload != null) {
          WhiteboardMiniMapHud(
            payload = activePayload,
            viewport = uiState.viewport,
            onFitContent = { canvasViewRef?.fitToContent() },
            onCenterOrigin = { canvasViewRef?.centerOnOrigin() },
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .zIndex(2f)
              .navigationBarsPadding()
              .padding(end = 12.dp, bottom = 76.dp),
          )
        }

        // Transient Action Feedback Pill
        androidx.compose.animation.AnimatedVisibility(
          visible = uiState.statusMessage != null || uiState.isExporting,
          enter = fadeIn(),
          exit = fadeOut(),
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .zIndex(3f)
            .navigationBarsPadding()
            .padding(bottom = 76.dp),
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

        // Bottom Floating Page Navigation & Zoom Pill (Canvas documents only)
        if (!isTextDoc && !isPresenting) {
          ExpressiveFloatingToolbar(
            scrollable = true,
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .zIndex(2f)
              .navigationBarsPadding()
              .padding(bottom = 12.dp, start = 10.dp, end = 10.dp),
          ) {
            if (!isWhiteboard) {
              IconButton(
                onClick = { viewModel.selectPage(uiState.activePageIndex - 1) },
                enabled = uiState.activePageIndex > 0,
                modifier = Modifier.testTag("prev_page_button"),
              ) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous page")
              }

              Text(
                text = if (uiState.pages.isEmpty()) "0 / 0" else "${uiState.activePageIndex + 1} / ${uiState.pages.size}",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                  .clip(RoundedCornerShape(10.dp))
                  .clickable { showPageSidebar = true }
                  .padding(horizontal = 8.dp, vertical = 6.dp)
                  .testTag("page_counter_button"),
              )

              IconButton(
                onClick = { viewModel.selectPage(uiState.activePageIndex + 1) },
                enabled = uiState.activePageIndex < uiState.pages.lastIndex,
                modifier = Modifier.testTag("next_page_button"),
              ) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next page")
              }

              IconButton(
                onClick = { viewModel.addPage(insertAfterCurrent = true) },
                modifier = Modifier.testTag("add_page_button"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add new page")
              }

              Spacer(modifier = Modifier.width(4.dp))
            } else {
              IconButton(
                onClick = {
                  if (!uiState.isReadOnly) {
                    val sticky = viewModel.createQuickStickyNote(x = -105f, y = -70f)
                    editingTextBox = sticky to false
                  }
                },
                modifier = Modifier.testTag("whiteboard_sticky_note_button"),
              ) {
                Icon(Icons.Rounded.StickyNote2, contentDescription = "Add sticky note")
              }
              IconButton(onClick = { canvasViewRef?.fitToContent() }) {
                Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Fit whiteboard content")
              }
              IconButton(onClick = { canvasViewRef?.centerOnOrigin() }) {
                Icon(Icons.Rounded.MyLocation, contentDescription = "Center on origin")
              }
              Spacer(modifier = Modifier.width(4.dp))
            }

            IconButton(onClick = { canvasViewRef?.zoomBy(0.85f) }) {
              Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out")
            }
            if (!isWhiteboard) {
              IconButton(onClick = { canvasViewRef?.fitToPage() }) {
                Icon(Icons.Rounded.FitScreen, contentDescription = "Fit to page")
              }
              IconButton(onClick = { canvasViewRef?.fitToWidth() }) {
                Icon(Icons.Rounded.WidthWide, contentDescription = "Fit to width")
              }
            }
            IconButton(onClick = { canvasViewRef?.zoomBy(1.2f) }) {
              Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in")
            }
          }
        }

        // Distraction-Free Presentation Mode Overlay with Fading Laser Pointer
        if (isPresenting && !isTextDoc) {
          PresentationModeOverlay(
            pageNumberOneBased = uiState.activePageIndex + 1,
            totalPages = uiState.pages.size.coerceAtLeast(1),
            isWhiteboard = isWhiteboard,
            onPreviousPage = { viewModel.selectPage(uiState.activePageIndex - 1) },
            onNextPage = { viewModel.selectPage(uiState.activePageIndex + 1) },
            onExitPresentation = { isPresenting = false },
            modifier = Modifier
              .fillMaxSize()
              .zIndex(5f),
          )
        }

        // Compact-screen Slide-Over Page & Outline Sidebar Drawer
        if (!isExpandedWidth) {
          androidx.compose.animation.AnimatedVisibility(
            visible = showPageSidebar,
            enter = slideInHorizontally { -it } + fadeIn(),
            exit = slideOutHorizontally { -it } + fadeOut(),
            modifier = Modifier
              .align(Alignment.CenterStart)
              .zIndex(3f),
          ) {
            PageSidebarPanel(
              uiState = uiState,
              viewModel = viewModel,
              onClose = { showPageSidebar = false },
            )
          }
        }
        } // end canvas Box
      } // end workspace Column
    }
  }

  // Stage 5 Dialogs & Sheets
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

  if (showExportDialog) {
    val docTitle = uiState.activeDocument?.title ?: "Greatnotes Document"
    val safeFileName = docTitle.replace(Regex("[^a-zA-Z0-9._ -]"), "_").ifBlank { "Greatnotes_Document" }
    ExportDocumentDialog(
      documentTitle = docTitle,
      pageNumberOneBased = uiState.activePageIndex + 1,
      totalPages = uiState.pages.size,
      isExporting = uiState.isExporting,
      onDismiss = { showExportDialog = false },
      onSharePdf = {
        showExportDialog = false
        viewModel.shareDocumentAsPdf(context)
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

  // Stage 6 Audio Notes Sheet
  if (showAudioSheet) {
    AudioNotesSheet(
      recordings = uiState.audioRecordings,
      recorderState = uiState.audioRecorderState,
      playbackState = uiState.audioPlaybackState,
      micPermissionDenied = micPermissionDenied,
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

  // Stage 6 Study Mode (SM-2 Flashcards) Sheet
  if (showStudySheet) {
    StudyModeSheet(
      documentId = uiState.activeDocumentId,
      documentTitle = uiState.activeDocument?.title ?: "Greatnotes",
      decks = uiState.studyDecks,
      allCards = uiState.studyCards,
      onCreateDeck = { title, linkToDoc -> viewModel.createStudyDeck(title, linkToDoc) },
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
}

@Composable
private fun ToolDockItem(
  icon: ImageVector,
  label: String,
  selected: Boolean,
  tag: String,
  accentDotColor: Color? = null,
  onClick: () -> Unit,
) {
  val bg by animateColorAsState(
    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "toolDockBg",
  )
  val fg by animateColorAsState(
    targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "toolDockFg",
  )

  Surface(
    shape = CircleShape,
    color = bg,
    contentColor = fg,
    modifier = Modifier
      .size(44.dp)
      .clip(CircleShape)
      .clickable(onClick = onClick)
      .testTag(tag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        modifier = Modifier.size(20.dp),
      )
      if (accentDotColor != null) {
        Box(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 5.dp)
            .size(width = 14.dp, height = 3.5.dp)
            .clip(CircleShape)
            .background(accentDotColor)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
      }
    }
  }
}

@Composable
private fun OpenDocumentTabsStrip(
  uiState: WorkspaceUiState,
  viewModel: WorkspaceViewModel,
  onNavigateBackToLibrary: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    uiState.openTabs.forEach { tab ->
      val selected = tab.documentId == uiState.activeDocumentId
      val tabBg by animateColorAsState(
        targetValue = if (selected) {
          MaterialTheme.colorScheme.primaryContainer
        } else {
          MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = ExpressiveMotion.effectsSpring(),
        label = "tabBg",
      )
      Surface(
        shape = CircleShape,
        color = tabBg,
        border = if (selected) {
          BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        } else {
          null
        },
        modifier = Modifier
          .clip(CircleShape)
          .clickable { viewModel.switchToTab(tab.documentId) }
          .testTag("workspace_tab_${tab.documentId}"),
      ) {
        Row(
          modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = tab.title,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) {
              MaterialTheme.colorScheme.onPrimaryContainer
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          IconButton(
            onClick = {
              val closingLast = uiState.openTabs.size <= 1
              viewModel.closeTab(tab.documentId)
              if (closingLast) onNavigateBackToLibrary()
            },
            modifier = Modifier.size(24.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Close tab ${tab.title}",
              modifier = Modifier.size(14.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SaveStatusBadge(
  status: SaveStatus,
  compact: Boolean = false,
) {
  val (icon, text, color) = when (status) {
    SaveStatus.Saving -> Triple(Icons.Rounded.Sync, "Saving…", MaterialTheme.colorScheme.secondary)
    is SaveStatus.Saved -> Triple(Icons.Rounded.CheckCircle, "Saved", MaterialTheme.colorScheme.tertiary)
    is SaveStatus.Error -> Triple(Icons.Rounded.Close, "Save err", MaterialTheme.colorScheme.error)
    SaveStatus.Idle -> Triple(Icons.Rounded.CheckCircle, "Local", MaterialTheme.colorScheme.onSurfaceVariant)
  }
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.padding(end = 4.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = if (compact) 8.dp else 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(icon, contentDescription = text, tint = color, modifier = Modifier.size(14.dp))
      if (!compact) {
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = color)
      }
    }
  }
}
