package com.example.greatnotes.feature.workspace

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.greatnotes.core.audio.AudioBookmark
import com.example.greatnotes.core.audio.AudioNoteManager
import com.example.greatnotes.core.audio.AudioNotesRepository
import com.example.greatnotes.core.audio.AudioPlaybackState
import com.example.greatnotes.core.audio.AudioRecorderState
import com.example.greatnotes.core.handwriting.ClipboardPayload
import com.example.greatnotes.core.handwriting.DocumentHistoryManager
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.handwriting.EraserMode
import com.example.greatnotes.core.handwriting.HandwritingRecognitionResult
import com.example.greatnotes.core.handwriting.HandwritingRecognizer
import com.example.greatnotes.core.handwriting.LaserOverlaySnapshot
import com.example.greatnotes.core.handwriting.LaserTrailPoint
import com.example.greatnotes.core.handwriting.LassoEngine
import com.example.greatnotes.core.handwriting.LassoMode
import com.example.greatnotes.core.handwriting.LayerAction
import com.example.greatnotes.core.handwriting.MathInstrumentEngine
import com.example.greatnotes.core.handwriting.MathInstrumentOverlayState
import com.example.greatnotes.core.handwriting.MathInstrumentType
import com.example.greatnotes.core.handwriting.PageMutationCommand
import com.example.greatnotes.core.handwriting.SelectionFilter
import com.example.greatnotes.core.handwriting.SelectionState
import com.example.greatnotes.core.handwriting.ShapeCreationMode
import com.example.greatnotes.core.handwriting.ToolColorPresets
import com.example.greatnotes.core.model.ContextualBottomBarMode
import com.example.greatnotes.core.model.ContextualBottomBarStateMachine
import com.example.greatnotes.core.model.EdgeDragDirection
import com.example.greatnotes.core.model.HyperlinkObject
import com.example.greatnotes.core.model.ImageObject
import com.example.greatnotes.core.model.OpenTabSession
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.SaveStatus
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.model.TextBoxObject
import com.example.greatnotes.core.model.ToolbarSection
import com.example.greatnotes.core.model.TypedBlock
import com.example.greatnotes.core.model.ViewportState
import com.example.greatnotes.core.pdf.PdfEngine
import com.example.greatnotes.core.storage.AudioRecordingEntity
import com.example.greatnotes.core.storage.AutoSaveCoordinator
import com.example.greatnotes.core.storage.DocumentEntity
import com.example.greatnotes.core.storage.DocumentFeatureRepository
import com.example.greatnotes.core.storage.ElementCollectionEntity
import com.example.greatnotes.core.storage.ElementItemEntity
import com.example.greatnotes.core.storage.FlashcardEntity
import com.example.greatnotes.core.storage.LibraryRepository
import com.example.greatnotes.core.storage.OutlineItemEntity
import com.example.greatnotes.core.storage.PageEntity
import com.example.greatnotes.core.storage.StudyDeckEntity
import com.example.greatnotes.core.storage.TemplateEntity
import com.example.greatnotes.core.study.StudyRating
import com.example.greatnotes.core.study.StudyRepository
import com.example.greatnotes.core.typedoc.TypedDocumentHelper
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WorkspaceUiState(
  val openTabs: List<OpenTabSession> = emptyList(),
  val activeDocumentId: String? = null,
  val activeDocument: DocumentEntity? = null,
  val pages: List<PageEntity> = emptyList(),
  val activePageIndex: Int = 0,
  val activePageContent: PageContentPayload? = null,
  val activePageBackgroundBitmap: Bitmap? = null,
  val pageThumbnailPayloads: Map<String, PageContentPayload> = emptyMap(),
  val pageThumbnailBackgrounds: Map<String, Bitmap> = emptyMap(),
  val outlineItems: List<OutlineItemEntity> = emptyList(),
  val templates: List<TemplateEntity> = emptyList(),
  val elementCollections: List<ElementCollectionEntity> = emptyList(),
  val elementItems: List<ElementItemEntity> = emptyList(),
  val isLoadingPage: Boolean = false,
  val isExporting: Boolean = false,
  val loadError: String? = null,
  val isReadOnly: Boolean = false,
  val activeTool: EditorTool = EditorTool.PEN,
  val lastNonLassoTool: EditorTool = EditorTool.PEN,
  val activeToolbarSection: ToolbarSection = ToolbarSection.PEN_AND_TOOLS,
  val contextualBarMode: ContextualBottomBarMode = ContextualBottomBarMode.HIDDEN,
  val liveLaserTrail: List<LaserTrailPoint> = emptyList(),
  val liveLaserOverlay: LaserOverlaySnapshot = LaserOverlaySnapshot(),
  val mathInstrumentOverlay: MathInstrumentOverlayState = MathInstrumentOverlayState(),
  val penColorArgb: Long = ToolColorPresets.penColors[0],
  val pencilColorArgb: Long = 0xFF3A4150L,
  val highlighterColorArgb: Long = ToolColorPresets.highlighterColors[0],
  val shapeColorArgb: Long = ToolColorPresets.penColors[1],
  val tapeColorArgb: Long = ToolColorPresets.tapeColors[0],
  val recentColors: List<Long> = emptyList(),
  val penWidthPt: Float = ToolColorPresets.penThicknessPresets[1],
  val pencilWidthPt: Float = ToolColorPresets.pencilThicknessPresets[1],
  val highlighterWidthPt: Float = ToolColorPresets.highlighterThicknessPresets[1],
  val shapeWidthPt: Float = ToolColorPresets.penThicknessPresets[1],
  val eraserMode: EraserMode = EraserMode.STROKE,
  val eraserRadiusPt: Float = ToolColorPresets.eraserSizePresets[1],
  val shapeMode: ShapeCreationMode = ShapeCreationMode.AUTO_RECOGNIZE,
  val shapeFillEnabled: Boolean = false,
  val lassoMode: LassoMode = LassoMode.FREEFORM,
  val selectionFilter: SelectionFilter = SelectionFilter(),
  val selection: SelectionState = SelectionState(),
  val clipboard: ClipboardPayload = ClipboardPayload(),
  val copiedPage: PageEntity? = null,
  val canUndo: Boolean = false,
  val canRedo: Boolean = false,
  val viewport: ViewportState = ViewportState(),
  val audioRecordings: List<AudioRecordingEntity> = emptyList(),
  val audioRecorderState: AudioRecorderState = AudioRecorderState(),
  val audioPlaybackState: AudioPlaybackState = AudioPlaybackState(),
  val studyDecks: List<StudyDeckEntity> = emptyList(),
  val studyCards: List<FlashcardEntity> = emptyList(),
  val saveStatus: SaveStatus = SaveStatus.Idle,
  val statusMessage: String? = null,
) {
  val activePage: PageEntity?
    get() = pages.getOrNull(activePageIndex)

  val activeColorArgb: Long
    get() = when (activeTool) {
      EditorTool.PENCIL -> pencilColorArgb
      EditorTool.HIGHLIGHTER -> highlighterColorArgb
      EditorTool.SHAPE -> shapeColorArgb
      EditorTool.TAPE -> tapeColorArgb
      else -> penColorArgb
    }

  val activeStrokeWidthPt: Float
    get() = when (activeTool) {
      EditorTool.PENCIL -> pencilWidthPt
      EditorTool.HIGHLIGHTER -> highlighterWidthPt
      EditorTool.SHAPE -> shapeWidthPt
      else -> penWidthPt
    }

  val selectedSingleImage: ImageObject?
    get() = if (selection.count == 1 && selection.imageIds.size == 1) {
      val id = selection.imageIds.first()
      activePageContent?.images?.firstOrNull { it.id == id }
    } else null

  val selectedSingleTextBox: TextBoxObject?
    get() = if (selection.count == 1 && selection.textBoxIds.size == 1) {
      val id = selection.textBoxIds.first()
      activePageContent?.textBoxes?.firstOrNull { it.id == id }
    } else null

  val selectedSingleHyperlink: HyperlinkObject?
    get() = if (selection.count == 1 && selection.hyperlinkIds.size == 1) {
      val id = selection.hyperlinkIds.first()
      activePageContent?.hyperlinks?.firstOrNull { it.id == id }
    } else null

  val isSelectionLocked: Boolean
    get() {
      val payload = activePageContent ?: return false
      if (selection.isEmpty) return false
      val lockedCount = payload.strokes.count { it.id in selection.strokeIds && it.isLocked } +
        payload.shapes.count { it.id in selection.shapeIds && it.isLocked } +
        payload.textBoxes.count { it.id in selection.textBoxIds && it.isLocked } +
        payload.images.count { it.id in selection.imageIds && it.isLocked } +
        payload.hyperlinks.count { it.id in selection.hyperlinkIds && it.isLocked }
      return lockedCount > 0 && lockedCount == selection.count
    }
}

/**
 * Multi-tab document session manager, Stage 4 handwriting & Lasso coordinator,
 * and Stage 5 Document Features controller (PDF rendering/export, Images, Text Boxes,
 * Reusable Elements, Outlines, Hyperlinks, Custom Templates).
 */
class WorkspaceViewModel(
  private val repository: LibraryRepository,
  private val featureRepository: DocumentFeatureRepository,
  private val autoSaveCoordinator: AutoSaveCoordinator,
  private val audioNotesRepository: AudioNotesRepository,
  private val audioNoteManager: AudioNoteManager,
  private val studyRepository: StudyRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(WorkspaceUiState())
  val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

  val mediaBaseDir: File
    get() = featureRepository.fileStore.baseDir

  private val historyManager = DocumentHistoryManager(maxDepthPerDocument = 100)
  private val contextualBarMachine = ContextualBottomBarStateMachine()
  private val loadedPagePayloads = LinkedHashMap<String, PageContentPayload>(24, 0.75f, true)
  private var pagesObserverJob: Job? = null
  private var outlineObserverJob: Job? = null
  private var audioObserverJob: Job? = null
  private var contextualBarHideJob: Job? = null
  private var pendingJumpPageId: String? = null
  private var isCreatingPageFromEdgeDrag: Boolean = false
  private var lastEdgeDragCreateAtMs: Long = 0L
  private val inFlightThumbnailLoads = mutableSetOf<String>()

  init {
    viewModelScope.launch {
      autoSaveCoordinator.saveStatus.collect { status ->
        _uiState.update { it.copy(saveStatus = status) }
      }
    }
    viewModelScope.launch {
      audioNoteManager.recorderState.collect { recState ->
        _uiState.update { it.copy(audioRecorderState = recState) }
      }
    }
    viewModelScope.launch {
      audioNoteManager.playbackState.collect { playState ->
        _uiState.update { it.copy(audioPlaybackState = playState) }
      }
    }
    viewModelScope.launch {
      studyRepository.observeAllDecks().collect { decks ->
        _uiState.update { it.copy(studyDecks = decks) }
      }
    }
    viewModelScope.launch {
      studyRepository.observeAllCards().collect { cards ->
        _uiState.update { it.copy(studyCards = cards) }
      }
    }
    viewModelScope.launch {
      repository.observeAllDocuments().collect { activeDocs ->
        val state = _uiState.value
        if (state.openTabs.isEmpty() && state.activeDocumentId == null) return@collect
        val docsById = activeDocs.associateBy { it.id }

        val removedIds = state.openTabs.map { it.documentId }.filterNot { it in docsById }
        removedIds.forEach { historyManager.clearDocument(it) }

        val remainingTabs = state.openTabs.mapNotNull { tab ->
          val doc = docsById[tab.documentId] ?: return@mapNotNull null
          tab.copy(title = doc.title, coverId = doc.coverId)
        }

        val activeId = state.activeDocumentId
        if (activeId != null && activeId !in docsById) {
          historyManager.clearDocument(activeId)
          if (remainingTabs.isEmpty()) {
            pagesObserverJob?.cancel()
            outlineObserverJob?.cancel()
            audioObserverJob?.cancel()
            _uiState.update {
              it.copy(
                openTabs = emptyList(),
                activeDocumentId = null,
                activeDocument = null,
                pages = emptyList(),
                outlineItems = emptyList(),
                audioRecordings = emptyList(),
                activePageContent = null,
                activePageBackgroundBitmap = null,
                selection = SelectionState(),
                canUndo = false,
                canRedo = false,
              )
            }
          } else {
            _uiState.update { it.copy(openTabs = remainingTabs) }
            openDocument(remainingTabs.last().documentId)
          }
        } else {
          val syncedActiveDoc = activeId?.let { docsById[it] } ?: state.activeDocument
          if (remainingTabs != state.openTabs || syncedActiveDoc != state.activeDocument) {
            _uiState.update {
              it.copy(
                openTabs = remainingTabs,
                activeDocument = syncedActiveDoc,
              )
            }
          }
        }
      }
    }
    viewModelScope.launch {
      featureRepository.observeTemplates().collect { list ->
        _uiState.update { it.copy(templates = list) }
      }
    }
    viewModelScope.launch {
      featureRepository.observeElementCollections().collect { cols ->
        _uiState.update { it.copy(elementCollections = cols) }
      }
    }
    viewModelScope.launch {
      featureRepository.observeAllElements().collect { items ->
        _uiState.update { it.copy(elementItems = items) }
      }
    }
  }

  // region Document Tabs & Navigation
  fun openDocument(documentId: String, initialPageId: String? = null) {
    pendingJumpPageId = initialPageId
    viewModelScope.launch {
      autoSaveCoordinator.flushAll()

      val doc = repository.getDocumentById(documentId) ?: return@launch
      repository.markDocumentOpened(documentId)

      val existingTab = _uiState.value.openTabs.firstOrNull { it.documentId == documentId }
      val updatedTabs = if (existingTab != null) {
        _uiState.value.openTabs.map { tab ->
          if (tab.documentId == documentId) tab.copy(title = doc.title) else tab
        }
      } else {
        _uiState.value.openTabs + OpenTabSession(
          documentId = doc.id,
          title = doc.title,
          documentType = doc.documentType,
          coverId = doc.coverId,
          activePageIndex = 0,
          isReadOnly = doc.isReadOnly,
        )
      }

      val restoredTab = existingTab ?: updatedTabs.last()
      _uiState.update {
        it.copy(
          openTabs = updatedTabs,
          activeDocumentId = doc.id,
          activeDocument = doc,
          activePageIndex = restoredTab.activePageIndex,
          activePageBackgroundBitmap = null,
          viewport = restoredTab.viewport,
          isReadOnly = restoredTab.isReadOnly,
          selection = SelectionState(),
          canUndo = historyManager.canUndo(doc.id),
          canRedo = historyManager.canRedo(doc.id),
          loadError = null,
        )
      }

      observeDocumentPages(doc.id, restoredTab.activePageIndex)
      observeDocumentOutline(doc.id)
      observeDocumentAudio(doc.id)
    }
  }

  fun switchToTab(documentId: String) {
    if (_uiState.value.activeDocumentId == documentId) return
    persistActiveTabViewport()
    openDocument(documentId)
  }

  fun closeTab(documentId: String) {
    viewModelScope.launch {
      autoSaveCoordinator.flushAll()
      historyManager.clearDocument(documentId)
      val remaining = _uiState.value.openTabs.filterNot { it.documentId == documentId }
      if (remaining.isEmpty()) {
        pagesObserverJob?.cancel()
        outlineObserverJob?.cancel()
        audioObserverJob?.cancel()
        _uiState.update {
          it.copy(
            openTabs = emptyList(),
            activeDocumentId = null,
            activeDocument = null,
            pages = emptyList(),
            outlineItems = emptyList(),
            audioRecordings = emptyList(),
            activePageContent = null,
            activePageBackgroundBitmap = null,
            selection = SelectionState(),
            canUndo = false,
            canRedo = false,
          )
        }
      } else if (_uiState.value.activeDocumentId == documentId) {
        _uiState.update { it.copy(openTabs = remaining) }
        openDocument(remaining.last().documentId)
      } else {
        _uiState.update { it.copy(openTabs = remaining) }
      }
    }
  }

  fun selectPage(
    index: Int,
    revealContextualBar: Boolean = true,
    viewportOverride: ViewportState? = null,
  ) {
    val pages = _uiState.value.pages
    if (index !in pages.indices) return
    val targetPage = pages[index]
    val prevPage = _uiState.value.activePage
    if (revealContextualBar) {
      triggerPageNavBar()
    }
    val cachedTargetPayload = loadedPagePayloads[targetPage.id]
      ?: _uiState.value.pageThumbnailPayloads[targetPage.id]
    val cachedTargetBg = _uiState.value.pageThumbnailBackgrounds[targetPage.id]

    _uiState.update { state ->
      val nextViewport = viewportOverride ?: state.viewport
      state.copy(
        activePageIndex = index,
        activePageContent = cachedTargetPayload ?: PageContentPayload(
          pageId = targetPage.id,
          documentId = targetPage.documentId,
        ),
        activePageBackgroundBitmap = cachedTargetBg,
        viewport = nextViewport,
        selection = SelectionState(),
        liveLaserTrail = emptyList(),
        liveLaserOverlay = LaserOverlaySnapshot(),
        openTabs = state.openTabs.map { tab ->
          if (tab.documentId == state.activeDocumentId) {
            tab.copy(activePageIndex = index, viewport = nextViewport)
          } else tab
        },
      )
    }

    viewModelScope.launch {
      if (prevPage != null && prevPage.id != targetPage.id) {
        autoSaveCoordinator.flushPage(prevPage.id)
      }
      loadPagePayloadAndBackground(targetPage)
      preloadAdjacentPages(index)
    }
  }

  fun onContinuousPageChanged(targetIndex: Int, syncedViewport: ViewportState) {
    selectPage(
      index = targetIndex,
      revealContextualBar = true,
      viewportOverride = syncedViewport,
    )
  }

  fun navigatePageByDelta(delta: Int) {
    val target = _uiState.value.activePageIndex + delta
    if (target in _uiState.value.pages.indices) {
      selectPage(target, revealContextualBar = true)
    } else {
      triggerPageNavBar()
    }
  }

  fun jumpToPageNumber(pageNumberOneBased: Int) {
    val pages = _uiState.value.pages
    if (pages.isEmpty()) return
    selectPage((pageNumberOneBased - 1).coerceIn(0, pages.lastIndex), revealContextualBar = true)
  }

  fun jumpToPageById(pageId: String) {
    val idx = _uiState.value.pages.indexOfFirst { it.id == pageId }
    if (idx >= 0) selectPage(idx, revealContextualBar = true)
  }
  // endregion

  // region Stage 4 Chrome: Section Bar, Contextual Bottom Bar, Laser Trail & Edge-Drag Creation
  fun selectToolbarSection(section: ToolbarSection) {
    // Switching section preserves the currently selected tool!
    _uiState.update { it.copy(activeToolbarSection = section) }
  }

  fun toggleLassoTool() {
    _uiState.update { state ->
      if (state.activeTool == EditorTool.LASSO) {
        val restore = state.lastNonLassoTool.takeIf { it != EditorTool.LASSO } ?: EditorTool.PEN
        state.copy(activeTool = restore, selection = SelectionState())
      } else {
        state.copy(
          activeTool = EditorTool.LASSO,
          lastNonLassoTool = state.activeTool,
        )
      }
    }
  }

  fun triggerPageNavBar() {
    val mode = contextualBarMachine.onPageNavigationInteraction(System.currentTimeMillis())
    _uiState.update { it.copy(contextualBarMode = mode) }
    scheduleContextualBarAutoHide()
  }

  fun triggerZoomBar() {
    val mode = contextualBarMachine.onZoomInteraction(System.currentTimeMillis())
    _uiState.update { it.copy(contextualBarMode = mode) }
    scheduleContextualBarAutoHide()
  }

  fun notifyContextualBarInteraction() {
    val mode = contextualBarMachine.onUndoRedoInteraction(System.currentTimeMillis())
    if (mode != ContextualBottomBarMode.HIDDEN) {
      _uiState.update { it.copy(contextualBarMode = mode) }
      scheduleContextualBarAutoHide()
    }
  }

  fun hideContextualBar() {
    contextualBarHideJob?.cancel()
    contextualBarMachine.hide()
    _uiState.update { it.copy(contextualBarMode = ContextualBottomBarMode.HIDDEN) }
  }

  private fun scheduleContextualBarAutoHide() {
    contextualBarHideJob?.cancel()
    contextualBarHideJob = viewModelScope.launch {
      delay(contextualBarMachine.autoHideDelayMs)
      val next = contextualBarMachine.evaluateTimeout(System.currentTimeMillis())
      _uiState.update { it.copy(contextualBarMode = next) }
    }
  }

  fun updateLiveLaserTrail(points: List<LaserTrailPoint>) {
    if (_uiState.value.liveLaserTrail != points) {
      _uiState.update { it.copy(liveLaserTrail = points) }
    }
  }

  fun updateLiveLaserOverlay(snapshot: LaserOverlaySnapshot) {
    if (_uiState.value.liveLaserOverlay != snapshot) {
      _uiState.update {
        it.copy(
          liveLaserOverlay = snapshot,
          liveLaserTrail = snapshot.writablePoints,
        )
      }
    }
  }

  fun createPageFromEdgeDrag(direction: EdgeDragDirection) {
    if (direction == EdgeDragDirection.NONE) return
    val nowMs = System.currentTimeMillis()
    if (isCreatingPageFromEdgeDrag || (nowMs - lastEdgeDragCreateAtMs) < 350L) return
    val state = _uiState.value
    val docId = state.activeDocumentId ?: return
    // Strictly only allow edge-drag page creation when on the document's final page boundary
    if (state.isReadOnly || state.pages.isEmpty() || state.activePageIndex != state.pages.lastIndex) {
      return
    }
    val insertIdx = state.pages.size
    isCreatingPageFromEdgeDrag = true
    lastEdgeDragCreateAtMs = nowMs
    viewModelScope.launch {
      try {
        autoSaveCoordinator.flushAll()
        val newPage = repository.addPageToDocument(docId, insertIdx, null, null) ?: return@launch
        pendingJumpPageId = newPage.id
        triggerPageNavBar()
        val currentPages = _uiState.value.pages
        if (newPage.pageIndex in currentPages.indices && currentPages[newPage.pageIndex].id == newPage.id) {
          pendingJumpPageId = null
          selectPage(newPage.pageIndex, revealContextualBar = true)
        }
        val directionLabel = if (direction == EdgeDragDirection.RIGHT) "to the right" else "below"
        showMessage("Created page ${newPage.pageIndex + 1} $directionLabel")
      } finally {
        isCreatingPageFromEdgeDrag = false
      }
    }
  }
  // endregion

  // region Tool Selection & Properties
  fun selectTool(tool: EditorTool) {
    _uiState.update { state ->
      state.copy(
        activeTool = tool,
        lastNonLassoTool = if (tool != EditorTool.LASSO) tool else state.lastNonLassoTool,
        selection = if (tool == EditorTool.LASSO) state.selection else SelectionState(),
      )
    }
  }

  fun syncPersistedToolColors(
    penColorArgb: Long,
    pencilColorArgb: Long,
    highlighterColorArgb: Long,
    shapeColorArgb: Long,
    tapeColorArgb: Long,
  ) {
    _uiState.update { state ->
      state.copy(
        penColorArgb = penColorArgb,
        pencilColorArgb = pencilColorArgb,
        highlighterColorArgb = highlighterColorArgb,
        shapeColorArgb = shapeColorArgb,
        tapeColorArgb = tapeColorArgb,
      )
    }
  }

  fun setActiveColor(colorArgb: Long) {
    _uiState.update { state ->
      val updatedRecent = (listOf(colorArgb) + state.recentColors.filterNot { it == colorArgb }).take(6)
      when (state.activeTool) {
        EditorTool.PENCIL -> state.copy(pencilColorArgb = colorArgb, recentColors = updatedRecent)
        EditorTool.HIGHLIGHTER -> state.copy(highlighterColorArgb = colorArgb, recentColors = updatedRecent)
        EditorTool.SHAPE -> state.copy(shapeColorArgb = colorArgb, recentColors = updatedRecent)
        EditorTool.TAPE -> state.copy(tapeColorArgb = colorArgb)
        else -> state.copy(penColorArgb = colorArgb, recentColors = updatedRecent)
      }
    }
  }

  fun setActiveStrokeWidth(widthPt: Float) {
    _uiState.update { state ->
      when (state.activeTool) {
        EditorTool.PENCIL -> state.copy(pencilWidthPt = widthPt.coerceIn(0.8f, 16f))
        EditorTool.HIGHLIGHTER -> state.copy(highlighterWidthPt = widthPt.coerceIn(6f, 40f))
        EditorTool.SHAPE -> state.copy(shapeWidthPt = widthPt.coerceIn(0.8f, 20f))
        else -> state.copy(penWidthPt = widthPt.coerceIn(0.8f, 20f))
      }
    }
  }

  fun setEraserMode(mode: EraserMode) { _uiState.update { it.copy(eraserMode = mode) } }
  fun setEraserRadius(radiusPt: Float) { _uiState.update { it.copy(eraserRadiusPt = radiusPt.coerceIn(6f, 64f)) } }
  fun setShapeMode(mode: ShapeCreationMode) { _uiState.update { it.copy(shapeMode = mode) } }
  fun setShapeFillEnabled(enabled: Boolean) { _uiState.update { it.copy(shapeFillEnabled = enabled) } }
  fun setLassoMode(mode: LassoMode) { _uiState.update { it.copy(lassoMode = mode) } }
  fun setSelectionFilter(filter: SelectionFilter) { _uiState.update { it.copy(selectionFilter = filter) } }

  fun toggleReadOnly() {
    _uiState.update { state ->
      val next = !state.isReadOnly
      state.copy(
        isReadOnly = next,
        selection = if (next) SelectionState() else state.selection,
        openTabs = state.openTabs.map { tab ->
          if (tab.documentId == state.activeDocumentId) tab.copy(isReadOnly = next) else tab
        },
      )
    }
  }

  fun onViewportChanged(viewport: ViewportState) {
    _uiState.update { state ->
      state.copy(
        viewport = viewport,
        openTabs = state.openTabs.map { tab ->
          if (tab.documentId == state.activeDocumentId) tab.copy(viewport = viewport) else tab
        },
      )
    }
  }

  fun showMessage(message: String) {
    _uiState.update { it.copy(statusMessage = message) }
  }

  fun consumeStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  // region Native Mathematical Instruments
  fun toggleMathInstrument(type: MathInstrumentType) {
    val state = _uiState.value
    if (state.mathInstrumentOverlay.activeInstrument?.type == type) {
      dismissMathInstrument()
      return
    }
    val page = state.activePage
    val pageW = page?.widthPt ?: 595f
    val pageH = page?.heightPt ?: 842f
    val created = MathInstrumentEngine.createDefault(
      type = type,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
    )
    _uiState.update { current ->
      val switchToPen = current.activeTool == EditorTool.ERASER ||
        current.activeTool == EditorTool.LASSO ||
        current.activeTool == EditorTool.LASER ||
        current.activeTool == EditorTool.TEXT ||
        current.activeTool == EditorTool.TAPE
      current.copy(
        activeTool = if (switchToPen) EditorTool.PEN else current.activeTool,
        mathInstrumentOverlay = MathInstrumentOverlayState(activeInstrument = created),
      )
    }
  }

  fun updateMathInstrumentOverlay(overlay: MathInstrumentOverlayState) {
    _uiState.update { it.copy(mathInstrumentOverlay = overlay) }
  }

  fun dismissMathInstrument() {
    _uiState.update { it.copy(mathInstrumentOverlay = MathInstrumentOverlayState()) }
  }

  fun toggleMathInstrumentSnapping() {
    _uiState.update { state ->
      val active = state.mathInstrumentOverlay.activeInstrument ?: return@update state
      state.copy(
        mathInstrumentOverlay = state.mathInstrumentOverlay.copy(
          activeInstrument = active.copy(angleSnappingEnabled = !active.angleSnappingEnabled),
        ),
      )
    }
  }

  fun flipMathInstrument() {
    _uiState.update { state ->
      val active = state.mathInstrumentOverlay.activeInstrument ?: return@update state
      if (active.type != MathInstrumentType.TRIANGLE_45 && active.type != MathInstrumentType.TRIANGLE_30_60) {
        return@update state
      }
      state.copy(
        mathInstrumentOverlay = state.mathInstrumentOverlay.copy(
          activeInstrument = active.copy(isFlipped = !active.isFlipped),
        ),
      )
    }
  }

  fun resetMathInstrumentAngle() {
    _uiState.update { state ->
      val active = state.mathInstrumentOverlay.activeInstrument ?: return@update state
      state.copy(
        mathInstrumentOverlay = state.mathInstrumentOverlay.copy(
          activeInstrument = active.copy(rotationDeg = 0f),
        ),
      )
    }
  }

  fun stampCompassCircle() {
    val state = _uiState.value
    val active = state.mathInstrumentOverlay.activeInstrument ?: return
    if (active.type != MathInstrumentType.COMPASS || state.isReadOnly) return
    val before = state.activePageContent ?: return
    val strokeTool = when (state.activeTool) {
      EditorTool.PENCIL -> StrokeToolType.PENCIL
      EditorTool.HIGHLIGHTER -> StrokeToolType.HIGHLIGHTER
      else -> StrokeToolType.PEN
    }
    val committed = MathInstrumentEngine.buildCompassCommittedGeometry(
      centerXPt = active.centerXPt,
      centerYPt = active.centerYPt,
      radiusPt = active.radiusPt,
      startAngleDeg = 0f,
      sweepAngleDeg = 360f,
      tool = strokeTool,
      colorArgb = state.activeColorArgb,
      strokeWidthPt = state.activeStrokeWidthPt,
      zIndex = LassoEngine.maxZIndex(before) + 1,
    )
    val circle = committed.fullCircleShape ?: return
    val after = before.copy(
      shapes = before.shapes + circle,
      updatedAtMs = System.currentTimeMillis(),
    )
    onPayloadMutated(before, after, "Compass circle")
  }

  fun stampProtractorAngle() {
    val state = _uiState.value
    val active = state.mathInstrumentOverlay.activeInstrument ?: return
    if (active.type != MathInstrumentType.PROTRACTOR || state.isReadOnly) return
    val before = state.activePageContent ?: return
    val strokeTool = when (state.activeTool) {
      EditorTool.PENCIL -> StrokeToolType.PENCIL
      EditorTool.HIGHLIGHTER -> StrokeToolType.HIGHLIGHTER
      else -> StrokeToolType.PEN
    }
    val constructed = MathInstrumentEngine.buildProtractorAngleConstruction(
      instrument = active,
      tool = strokeTool,
      colorArgb = state.activeColorArgb,
      strokeWidthPt = state.activeStrokeWidthPt,
      baseZIndex = LassoEngine.maxZIndex(before) + 1,
    )
    if (constructed.isEmpty()) return
    val after = before.copy(
      strokes = before.strokes + constructed,
      updatedAtMs = System.currentTimeMillis(),
    )
    onPayloadMutated(before, after, "Construct ${active.armAngleDeg.toInt()}° angle")
  }
  // endregion
  // endregion

  // region Mutations, Undo & Redo
  fun onPayloadMutated(before: PageContentPayload, after: PageContentPayload, description: String) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    if (before == after) return

    historyManager.record(docId, PageMutationCommand(page.id, description, before, after))
    applyPayloadLocally(page, after, docId)
  }

  fun undo() {
    notifyContextualBarInteraction()
    val docId = _uiState.value.activeDocumentId ?: return
    val cmd = historyManager.undo(docId) ?: return
    applyHistoryPayload(docId, cmd.pageId, cmd.before, "Undid: ${cmd.description}")
  }

  fun redo() {
    notifyContextualBarInteraction()
    val docId = _uiState.value.activeDocumentId ?: return
    val cmd = historyManager.redo(docId) ?: return
    applyHistoryPayload(docId, cmd.pageId, cmd.after, "Redid: ${cmd.description}")
  }

  private fun applyHistoryPayload(docId: String, pageId: String, targetPayload: PageContentPayload, message: String) {
    val pages = _uiState.value.pages
    val targetIndex = pages.indexOfFirst { it.id == pageId }
    val targetPage = pages.getOrNull(targetIndex) ?: return

    putCachedPayload(targetPayload)
    autoSaveCoordinator.schedulePageSave(targetPage.contentFilePath, targetPayload)
    viewModelScope.launch { featureRepository.indexPageTextBoxes(docId, pageId, targetPayload) }

    _uiState.update { state ->
      state.copy(
        activePageIndex = targetIndex,
        activePageContent = targetPayload,
        pageThumbnailPayloads = state.pageThumbnailPayloads + (pageId to targetPayload),
        selection = SelectionState(),
        canUndo = historyManager.canUndo(docId),
        canRedo = historyManager.canRedo(docId),
        statusMessage = message,
        openTabs = state.openTabs.map { tab ->
          if (tab.documentId == docId) tab.copy(activePageIndex = targetIndex) else tab
        },
      )
    }
    viewModelScope.launch { loadBackgroundBitmapForPage(targetPage) }
  }

  private fun applyPayloadLocally(
    page: PageEntity,
    payload: PageContentPayload,
    docId: String,
    nextSelection: SelectionState? = null,
    message: String? = null,
  ) {
    putCachedPayload(payload)
    autoSaveCoordinator.schedulePageSave(page.contentFilePath, payload)
    viewModelScope.launch { featureRepository.indexPageTextBoxes(docId, page.id, payload) }
    _uiState.update { state ->
      state.copy(
        activePageContent = payload,
        pageThumbnailPayloads = state.pageThumbnailPayloads + (page.id to payload),
        selection = nextSelection ?: state.selection,
        canUndo = historyManager.canUndo(docId),
        canRedo = historyManager.canRedo(docId),
        statusMessage = message ?: state.statusMessage,
      )
    }
  }
  // endregion

  // region Stage 5: Text Boxes, Images, Hyperlinks & Elements
  fun upsertTextBox(box: TextBoxObject) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: PageContentPayload(pageId = page.id, documentId = docId)
    val exists = before.textBoxes.any { it.id == box.id }
    val updatedBoxes = if (exists) {
      before.textBoxes.map { if (it.id == box.id) box else it }
    } else {
      before.textBoxes + box.copy(zIndex = LassoEngine.maxZIndex(before) + 1)
    }
    val after = before.copy(textBoxes = updatedBoxes, updatedAtMs = System.currentTimeMillis())
    historyManager.record(docId, PageMutationCommand(page.id, if (exists) "Edit text box" else "Add text box", before, after))
    val sel = LassoEngine.buildSelectionState(after, textBoxIds = setOf(box.id))
    applyPayloadLocally(page, after, docId, nextSelection = sel, message = if (exists) "Updated text box" else "Added text box")
  }

  fun deleteTextBox(boxId: String) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val after = before.copy(
      textBoxes = before.textBoxes.filterNot { it.id == boxId },
      updatedAtMs = System.currentTimeMillis(),
    )
    if (after == before) return
    historyManager.record(docId, PageMutationCommand(page.id, "Delete text box", before, after))
    applyPayloadLocally(page, after, docId, nextSelection = SelectionState(), message = "Deleted text box")
  }

  fun insertImageFromUri(context: Context, uri: Uri) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    viewModelScope.launch {
      featureRepository.importImageForDocument(context, docId, uri).fold(
        onSuccess = { asset ->
          val before = _uiState.value.activePageContent ?: PageContentPayload(pageId = page.id, documentId = docId)
          val maxW = (page.widthPt * 0.52f).coerceIn(140f, 340f)
          val aspect = (asset.widthPx.toFloat() / asset.heightPx.coerceAtLeast(1).toFloat()).coerceIn(0.35f, 3.0f)
          val w = maxW
          val h = (w / aspect).coerceIn(72f, page.heightPt * 0.55f)
          val img = ImageObject(
            id = UUID.randomUUID().toString(),
            relativePath = asset.relativePath,
            x = (page.widthPt - w) * 0.5f,
            y = (page.heightPt - h) * 0.45f,
            width = w,
            height = h,
            zIndex = LassoEngine.maxZIndex(before) + 1,
          )
          val after = before.copy(images = before.images + img, updatedAtMs = System.currentTimeMillis())
          historyManager.record(docId, PageMutationCommand(page.id, "Insert image", before, after))
          val sel = LassoEngine.buildSelectionState(after, imageIds = setOf(img.id))
          _uiState.update { it.copy(activeTool = EditorTool.LASSO) }
          applyPayloadLocally(page, after, docId, nextSelection = sel, message = "Inserted image (drag to move/resize)")
        },
        onFailure = { err ->
          showMessage(err.localizedMessage ?: "Failed to import image")
        },
      )
    }
  }

  fun updateImageObject(updatedImage: ImageObject) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val after = before.copy(
      images = before.images.map { if (it.id == updatedImage.id) updatedImage else it },
      updatedAtMs = System.currentTimeMillis(),
    )
    if (after == before) return
    historyManager.record(docId, PageMutationCommand(page.id, "Edit image", before, after))
    val sel = LassoEngine.buildSelectionState(after, imageIds = setOf(updatedImage.id))
    applyPayloadLocally(page, after, docId, nextSelection = sel, message = "Updated image")
  }

  fun upsertHyperlink(link: HyperlinkObject) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: PageContentPayload(pageId = page.id, documentId = docId)
    val exists = before.hyperlinks.any { it.id == link.id }
    val updatedLinks = if (exists) {
      before.hyperlinks.map { if (it.id == link.id) link else it }
    } else {
      before.hyperlinks + link.copy(zIndex = LassoEngine.maxZIndex(before) + 1)
    }
    val after = before.copy(hyperlinks = updatedLinks, updatedAtMs = System.currentTimeMillis())
    historyManager.record(docId, PageMutationCommand(page.id, if (exists) "Edit link" else "Add link", before, after))
    val sel = LassoEngine.buildSelectionState(after, hyperlinkIds = setOf(link.id))
    _uiState.update { it.copy(activeTool = EditorTool.LASSO) }
    applyPayloadLocally(page, after, docId, nextSelection = sel, message = if (exists) "Updated link" else "Added link")
  }

  fun deleteHyperlink(linkId: String) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val after = before.copy(
      hyperlinks = before.hyperlinks.filterNot { it.id == linkId },
      updatedAtMs = System.currentTimeMillis(),
    )
    if (after == before) return
    historyManager.record(docId, PageMutationCommand(page.id, "Delete link", before, after))
    applyPayloadLocally(page, after, docId, nextSelection = SelectionState(), message = "Deleted link")
  }

  fun stampElement(item: ElementItemEntity) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    viewModelScope.launch {
      featureRepository.readElementSnapshot(item).fold(
        onSuccess = { snapshot ->
          val before = _uiState.value.activePageContent ?: PageContentPayload(pageId = page.id, documentId = docId)
          val (after, sel) = LassoEngine.stampElementSnapshot(
            payload = before,
            snapshot = snapshot,
            targetCenterX = page.widthPt * 0.5f,
            targetCenterY = page.heightPt * 0.45f,
          )
          historyManager.record(docId, PageMutationCommand(page.id, "Insert element ${item.name}", before, after))
          _uiState.update { it.copy(activeTool = EditorTool.LASSO) }
          applyPayloadLocally(page, after, docId, nextSelection = sel, message = "Inserted \"${item.name}\"")
        },
        onFailure = { showMessage("Unable to load element") },
      )
    }
  }

  fun saveSelectionAsElement(collectionId: String, name: String) {
    val payload = _uiState.value.activePageContent ?: return
    val sel = _uiState.value.selection
    val snap = LassoEngine.toElementSnapshot(payload, sel) ?: return
    viewModelScope.launch {
      featureRepository.saveElement(collectionId, name, snap).fold(
        onSuccess = { showMessage("Saved \"$name\" to Elements") },
        onFailure = { showMessage("Failed to save element") },
      )
    }
  }

  fun createElementCollection(name: String) {
    viewModelScope.launch {
      featureRepository.createElementCollection(name)
      showMessage("Created collection \"$name\"")
    }
  }

  fun deleteElement(item: ElementItemEntity) {
    viewModelScope.launch {
      featureRepository.deleteElement(item)
      showMessage("Removed element")
    }
  }
  // endregion

  // region Outlines, Custom Templates & PDF/PNG Export
  fun addOutlineForCurrentPage(title: String) {
    val docId = _uiState.value.activeDocumentId ?: return
    val page = _uiState.value.activePage ?: return
    viewModelScope.launch {
      featureRepository.addOutlineItem(docId, page.id, title)
      showMessage("Added to Document Outline")
    }
  }

  fun renameOutlineItem(itemId: String, newTitle: String) {
    val docId = _uiState.value.activeDocumentId
    viewModelScope.launch { featureRepository.renameOutlineItem(itemId, newTitle, docId) }
  }

  fun deleteOutlineItem(itemId: String) {
    val docId = _uiState.value.activeDocumentId
    viewModelScope.launch { featureRepository.deleteOutlineItem(itemId, docId) }
  }

  fun importCustomTemplate(context: Context, uri: Uri, name: String, applyToPageId: String? = null) {
    viewModelScope.launch {
      featureRepository.importCustomTemplate(context, uri, name).fold(
        onSuccess = { tpl ->
          if (applyToPageId != null) {
            changePageTemplate(applyToPageId, tpl.id, _uiState.value.activePage?.paperColorArgb ?: 0xFFFFFFFFL)
          }
          showMessage("Imported template \"${tpl.name}\"")
        },
        onFailure = { err ->
          showMessage(err.localizedMessage ?: "Failed to import template")
        },
      )
    }
  }

  fun deleteCustomTemplate(template: TemplateEntity) {
    viewModelScope.launch { featureRepository.deleteCustomTemplate(template) }
  }

  fun exportDocumentToPdf(context: Context, targetUri: Uri, currentPageOnly: Boolean = false) {
    val doc = _uiState.value.activeDocument ?: return
    val allPages = _uiState.value.pages
    val targetPages = if (currentPageOnly) listOfNotNull(_uiState.value.activePage) else allPages
    if (targetPages.isEmpty()) return

    viewModelScope.launch {
      _uiState.update { it.copy(isExporting = true) }
      autoSaveCoordinator.flushAll()

      val payloads = mutableMapOf<String, PageContentPayload>()
      for (page in targetPages) {
        val cached = loadedPagePayloads[page.id]
        if (cached != null) {
          payloads[page.id] = cached
        } else {
          repository.readPageContent(page).onSuccess { payloads[page.id] = it }
        }
      }

      val customTemplates = _uiState.value.templates
        .filter { !it.isBuiltIn && it.filePath != null }
        .mapNotNull { tpl -> featureRepository.resolveTemplateFile(tpl)?.let { tpl.id to it } }
        .toMap()

      val sourcePdf = featureRepository.resolveSourcePdfFile(doc)
      val result = runCatching {
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
          PdfEngine.exportDocumentToPdf(
            outputStream = out,
            pages = targetPages,
            payloadsByPageId = payloads,
            sourcePdfFile = sourcePdf,
            customTemplateFilesById = customTemplates,
            mediaBaseDir = mediaBaseDir,
          ).getOrThrow()
        } ?: error("Cannot write to selected file.")
      }

      _uiState.update {
        it.copy(
          isExporting = false,
          statusMessage = result.fold(
            onSuccess = { count -> "Exported $count page(s) as PDF" },
            onFailure = { err -> err.localizedMessage ?: "PDF export failed" },
          ),
        )
      }
    }
  }

  fun exportCurrentPageToPng(context: Context, targetUri: Uri) {
    val doc = _uiState.value.activeDocument ?: return
    val page = _uiState.value.activePage ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isExporting = true) }
      autoSaveCoordinator.flushPage(page.id)
      val payload = _uiState.value.activePageContent ?: repository.readPageContent(page).getOrNull()
      val sourcePdf = featureRepository.resolveSourcePdfFile(doc)
      val customTpl = _uiState.value.templates.firstOrNull { it.id == page.templateId && !it.isBuiltIn }
        ?.let { featureRepository.resolveTemplateFile(it) }

      val result = runCatching {
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
          PdfEngine.exportPageToPng(
            outputStream = out,
            page = page,
            payload = payload,
            sourcePdfFile = sourcePdf,
            customTemplateFile = customTpl,
            mediaBaseDir = mediaBaseDir,
          ).getOrThrow()
        } ?: error("Cannot write to selected PNG file.")
      }

      _uiState.update {
        it.copy(
          isExporting = false,
          statusMessage = result.fold(
            onSuccess = { "Exported page ${page.pageIndex + 1} as PNG" },
            onFailure = { err -> err.localizedMessage ?: "PNG export failed" },
          ),
        )
      }
    }
  }

  fun shareDocumentAsPdf(context: Context) {
    val doc = _uiState.value.activeDocument ?: return
    val allPages = _uiState.value.pages
    if (allPages.isEmpty()) return

    viewModelScope.launch {
      _uiState.update { it.copy(isExporting = true) }
      autoSaveCoordinator.flushAll()

      val payloads = mutableMapOf<String, PageContentPayload>()
      for (page in allPages) {
        val cached = loadedPagePayloads[page.id]
        if (cached != null) {
          payloads[page.id] = cached
        } else {
          repository.readPageContent(page).onSuccess { payloads[page.id] = it }
        }
      }

      val customTemplates = _uiState.value.templates
        .filter { !it.isBuiltIn && it.filePath != null }
        .mapNotNull { tpl -> featureRepository.resolveTemplateFile(tpl)?.let { tpl.id to it } }
        .toMap()
      val sourcePdf = featureRepository.resolveSourcePdfFile(doc)

      val result = runCatching {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = doc.title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").ifBlank { "Greatnotes_Document" }
        val outFile = File(exportsDir, "$safeName.pdf")
        outFile.outputStream().use { out ->
          PdfEngine.exportDocumentToPdf(
            outputStream = out,
            pages = allPages,
            payloadsByPageId = payloads,
            sourcePdfFile = sourcePdf,
            customTemplateFilesById = customTemplates,
            mediaBaseDir = mediaBaseDir,
          ).getOrThrow()
        }

        repository.markDocumentShared(doc.id)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
          type = "application/pdf"
          putExtra(Intent.EXTRA_STREAM, uri)
          putExtra(Intent.EXTRA_SUBJECT, doc.title)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share \"${doc.title}\"").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
      }

      _uiState.update {
        it.copy(
          isExporting = false,
          statusMessage = result.fold(
            onSuccess = { "Opened Android Share Sheet" },
            onFailure = { err -> err.localizedMessage ?: "Unable to share document" },
          ),
        )
      }
    }
  }

  fun shareCurrentPageAsPng(context: Context) {
    val doc = _uiState.value.activeDocument ?: return
    val page = _uiState.value.activePage ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isExporting = true) }
      autoSaveCoordinator.flushPage(page.id)
      val payload = _uiState.value.activePageContent ?: repository.readPageContent(page).getOrNull()
      val sourcePdf = featureRepository.resolveSourcePdfFile(doc)
      val customTpl = _uiState.value.templates.firstOrNull { it.id == page.templateId && !it.isBuiltIn }
        ?.let { featureRepository.resolveTemplateFile(it) }

      val result = runCatching {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = doc.title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").ifBlank { "Greatnotes_Document" }
        val outFile = File(exportsDir, "${safeName}_page_${page.pageIndex + 1}.png")
        outFile.outputStream().use { out ->
          PdfEngine.exportPageToPng(
            outputStream = out,
            page = page,
            payload = payload,
            sourcePdfFile = sourcePdf,
            customTemplateFile = customTpl,
            mediaBaseDir = mediaBaseDir,
          ).getOrThrow()
        }

        repository.markDocumentShared(doc.id)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
          type = "image/png"
          putExtra(Intent.EXTRA_STREAM, uri)
          putExtra(Intent.EXTRA_SUBJECT, "${doc.title} — Page ${page.pageIndex + 1}")
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Page ${page.pageIndex + 1}").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
      }

      _uiState.update {
        it.copy(
          isExporting = false,
          statusMessage = result.fold(
            onSuccess = { "Opened Share Sheet for Page ${page.pageIndex + 1}" },
            onFailure = { err -> err.localizedMessage ?: "Unable to share page image" },
          ),
        )
      }
    }
  }

  fun createQuickStickyNote(x: Float, y: Float, colorArgb: Long = 0xFFFEF08AL): TextBoxObject {
    val existing = _uiState.value.activePageContent
    val nextZ = (existing?.let { LassoEngine.maxZIndex(it) } ?: 0) + 1
    return TextBoxObject(
      id = UUID.randomUUID().toString(),
      x = x,
      y = y,
      width = 210f,
      height = 140f,
      text = "Sticky note…",
      fontSizePt = 16f,
      textColorArgb = 0xFF1E293BL,
      backgroundColorArgb = colorArgb,
      zIndex = nextZ,
    )
  }
  // endregion

  // region Lasso Selection & Clipboard Actions
  fun onSelectionChanged(selection: SelectionState) { _uiState.update { it.copy(selection = selection) } }
  fun clearSelection() { _uiState.update { it.copy(selection = SelectionState()) } }

  fun copySelection() {
    val payload = _uiState.value.activePageContent ?: return
    val sel = _uiState.value.selection
    if (sel.isEmpty) return
    val clip = LassoEngine.extractClipboard(payload, sel)
    _uiState.update { it.copy(clipboard = clip, statusMessage = "Copied ${sel.count} item(s)") }
  }

  fun cutSelection() {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val sel = _uiState.value.selection
    if (sel.isEmpty) return
    val clip = LassoEngine.extractClipboard(before, sel)
    val after = LassoEngine.deleteSelection(before, sel)
    _uiState.update { it.copy(clipboard = clip) }
    if (after != before) {
      historyManager.record(docId, PageMutationCommand(page.id, "Cut selection", before, after))
      applyPayloadLocally(page, after, docId, nextSelection = SelectionState(), message = "Cut ${sel.count} item(s)")
    }
  }

  fun pasteClipboard() {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val clip = _uiState.value.clipboard
    if (clip.isEmpty) return
    val (after, newSelection) = LassoEngine.pasteClipboard(before, clip, offsetPt = 24f)
    historyManager.record(docId, PageMutationCommand(page.id, "Paste objects", before, after))
    applyPayloadLocally(page, after, docId, nextSelection = newSelection, message = "Pasted ${newSelection.count} item(s)")
  }

  fun duplicateSelection() {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val sel = _uiState.value.selection
    if (sel.isEmpty) return
    val clip = LassoEngine.extractClipboard(before, sel)
    val (after, newSelection) = LassoEngine.pasteClipboard(before, clip, offsetPt = 20f)
    historyManager.record(docId, PageMutationCommand(page.id, "Duplicate selection", before, after))
    applyPayloadLocally(page, after, docId, nextSelection = newSelection, message = "Duplicated ${newSelection.count} item(s)")
  }

  fun deleteSelection() {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val sel = _uiState.value.selection
    if (sel.isEmpty) return
    val after = LassoEngine.deleteSelection(before, sel)
    if (after == before) {
      showMessage("Selected objects are locked")
      return
    }
    historyManager.record(docId, PageMutationCommand(page.id, "Delete selection", before, after))
    applyPayloadLocally(page, after, docId, nextSelection = SelectionState(), message = "Deleted selection")
  }

  fun recolorSelection(newColorArgb: Long) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val sel = _uiState.value.selection
    if (sel.isEmpty) return
    val after = LassoEngine.recolorSelection(before, sel, newColorArgb)
    if (after == before) return
    historyManager.record(docId, PageMutationCommand(page.id, "Recolor selection", before, after))
    applyPayloadLocally(page, after, docId, nextSelection = sel, message = "Updated color")
  }

  fun toggleLockSelection() {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val sel = _uiState.value.selection
    if (sel.isEmpty) return
    val nextLocked = !_uiState.value.isSelectionLocked
    val after = LassoEngine.setSelectionLocked(before, sel, nextLocked)
    historyManager.record(docId, PageMutationCommand(page.id, if (nextLocked) "Lock selection" else "Unlock selection", before, after))
    applyPayloadLocally(page, after, docId, nextSelection = sel, message = if (nextLocked) "Locked ${sel.count} item(s)" else "Unlocked ${sel.count} item(s)")
  }

  fun applyLayerAction(action: LayerAction) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val sel = _uiState.value.selection
    if (sel.isEmpty) return
    val after = LassoEngine.applyLayerAction(before, sel, action)
    historyManager.record(docId, PageMutationCommand(page.id, "Change layer order", before, after))
    applyPayloadLocally(page, after, docId, nextSelection = sel, message = "Updated layer order")
  }

  fun recognizeSelectedHandwriting(): HandwritingRecognitionResult? {
    val payload = _uiState.value.activePageContent ?: return null
    val selectedStrokeIds = _uiState.value.selection.strokeIds
    if (selectedStrokeIds.isEmpty()) return null
    val strokes = payload.strokes.filter { it.id in selectedStrokeIds }
    if (strokes.isEmpty()) return null
    return HandwritingRecognizer.recognizeStrokes(strokes)
  }

  fun convertSelectedHandwritingToText(convertedText: String, replaceOriginalStrokes: Boolean) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val selectedStrokeIds = _uiState.value.selection.strokeIds
    if (selectedStrokeIds.isEmpty()) return

    val (after, createdBox) = HandwritingRecognizer.applyHandwritingConversion(
      payload = before,
      selectedStrokeIds = selectedStrokeIds,
      convertedText = convertedText,
      replaceOriginalStrokes = replaceOriginalStrokes,
      nextZIndex = LassoEngine.maxZIndex(before) + 1,
      textColorArgb = _uiState.value.penColorArgb,
    )
    if (createdBox == null || after == before) return
    val actionLabel = if (replaceOriginalStrokes) "Convert & replace handwriting" else "Convert handwriting to text"
    historyManager.record(docId, PageMutationCommand(page.id, actionLabel, before, after))
    val nextSel = LassoEngine.buildSelectionState(after, textBoxIds = setOf(createdBox.id))
    applyPayloadLocally(
      page = page,
      payload = after,
      docId = docId,
      nextSelection = nextSel,
      message = if (replaceOriginalStrokes) "Replaced handwriting with text box" else "Inserted text box (kept handwriting)",
    )
  }
  // endregion

  // region Page Management
  fun addPage(insertAfterCurrent: Boolean = false, templateIdOverride: String? = null, paperColorOverride: Long? = null) {
    val docId = _uiState.value.activeDocumentId ?: return
    val insertIdx = if (insertAfterCurrent) (_uiState.value.activePageIndex + 1).coerceAtMost(_uiState.value.pages.size) else null
    viewModelScope.launch {
      autoSaveCoordinator.flushAll()
      val newPage = repository.addPageToDocument(docId, insertIdx, templateIdOverride, paperColorOverride) ?: return@launch
      pendingJumpPageId = newPage.id
      triggerPageNavBar()
      val currentPages = _uiState.value.pages
      if (newPage.pageIndex in currentPages.indices && currentPages[newPage.pageIndex].id == newPage.id) {
        pendingJumpPageId = null
        selectPage(newPage.pageIndex)
      }
    }
  }

  fun addPageBeforeCurrent() {
    val docId = _uiState.value.activeDocumentId ?: return
    val insertIdx = _uiState.value.activePageIndex.coerceAtLeast(0)
    viewModelScope.launch {
      autoSaveCoordinator.flushAll()
      val newPage = repository.addPageToDocument(docId, insertIdx, null, null) ?: return@launch
      pendingJumpPageId = newPage.id
      triggerPageNavBar()
      val currentPages = _uiState.value.pages
      if (newPage.pageIndex in currentPages.indices && currentPages[newPage.pageIndex].id == newPage.id) {
        pendingJumpPageId = null
        selectPage(newPage.pageIndex)
      }
      showMessage("Inserted page before #${insertIdx + 1}")
    }
  }

  fun duplicatePage(pageId: String) {
    val docId = _uiState.value.activeDocumentId ?: return
    viewModelScope.launch {
      autoSaveCoordinator.flushAll()
      val duplicated = repository.duplicatePage(docId, pageId) ?: return@launch
      pendingJumpPageId = duplicated.id
      triggerPageNavBar()
      val currentPages = _uiState.value.pages
      if (duplicated.pageIndex in currentPages.indices && currentPages[duplicated.pageIndex].id == duplicated.id) {
        pendingJumpPageId = null
        selectPage(duplicated.pageIndex)
      }
      showMessage("Duplicated page")
    }
  }

  fun deletePages(pageIds: Set<String>) {
    val docId = _uiState.value.activeDocumentId ?: return
    viewModelScope.launch {
      autoSaveCoordinator.flushAll()
      val deleted = repository.deletePages(docId, pageIds)
      if (!deleted) {
        showMessage("Notebook must keep at least 1 page")
      } else {
        pageIds.forEach { loadedPagePayloads.remove(it) }
        _uiState.update { state ->
          state.copy(
            pageThumbnailPayloads = state.pageThumbnailPayloads - pageIds,
            pageThumbnailBackgrounds = state.pageThumbnailBackgrounds - pageIds,
            selection = SelectionState(),
            statusMessage = "Deleted ${pageIds.size} page(s)",
          )
        }
      }
    }
  }

  fun movePage(fromIndex: Int, toIndex: Int) {
    val docId = _uiState.value.activeDocumentId ?: return
    val pages = _uiState.value.pages
    if (fromIndex !in pages.indices || toIndex !in pages.indices || fromIndex == toIndex) return
    val activePageId = _uiState.value.activePage?.id
    viewModelScope.launch {
      autoSaveCoordinator.flushAll()
      // Always track the currently active page across reordering, even when another page moves past it.
      pendingJumpPageId = activePageId
      repository.reorderPage(docId, fromIndex, toIndex)
    }
  }

  fun rotatePage(pageId: String) {
    val docId = _uiState.value.activeDocumentId ?: return
    viewModelScope.launch {
      autoSaveCoordinator.flushAll()
      repository.rotatePage(docId, pageId)
      showMessage("Rotated page 90°")
    }
  }

  fun changePageTemplate(pageId: String, templateId: String, paperColorArgb: Long) {
    val docId = _uiState.value.activeDocumentId ?: return
    viewModelScope.launch {
      repository.updatePageTemplate(docId, pageId, templateId, paperColorArgb)
      val updatedPage = _uiState.value.pages.firstOrNull { it.id == pageId }
        ?.copy(templateId = templateId, paperColorArgb = paperColorArgb, pdfSourcePageIndex = null)
      if (updatedPage != null) {
        if (updatedPage.id == _uiState.value.activePage?.id) {
          loadBackgroundBitmapForPage(updatedPage)
        } else {
          val sourcePdf = featureRepository.resolveSourcePdfFile(_uiState.value.activeDocument)
          val bg = resolvePageBackground(updatedPage, sourcePdf, scale = 0.6f)
          _uiState.update { state ->
            state.copy(
              pageThumbnailBackgrounds = if (bg != null) {
                state.pageThumbnailBackgrounds + (pageId to bg)
              } else {
                state.pageThumbnailBackgrounds - pageId
              },
            )
          }
        }
      }
      showMessage("Updated page template")
    }
  }

  fun copyPage(page: PageEntity) {
    viewModelScope.launch {
      autoSaveCoordinator.flushPage(page.id)
      _uiState.update { it.copy(copiedPage = page, statusMessage = "Copied page ${page.pageIndex + 1}") }
    }
  }

  fun pasteCopiedPage() {
    val docId = _uiState.value.activeDocumentId ?: return
    val source = _uiState.value.copiedPage ?: return
    val afterIndex = _uiState.value.activePageIndex
    viewModelScope.launch {
      autoSaveCoordinator.flushAll()
      val pasted = repository.pasteCopiedPageIntoDocument(docId, source, afterIndex) ?: return@launch
      pendingJumpPageId = pasted.id
      triggerPageNavBar()
      val currentPages = _uiState.value.pages
      if (pasted.pageIndex in currentPages.indices && currentPages[pasted.pageIndex].id == pasted.id) {
        pendingJumpPageId = null
        selectPage(pasted.pageIndex)
      }
      showMessage("Pasted page at #${pasted.pageIndex + 1}")
    }
  }

  fun toggleCurrentPageBookmark() {
    val page = _uiState.value.activePage ?: return
    togglePageBookmark(page.id, !page.isBookmarked)
  }

  fun togglePageBookmark(pageId: String, bookmarked: Boolean) {
    viewModelScope.launch { repository.togglePageBookmark(pageId, bookmarked) }
  }

  /**
   * Lazily loads payload and background bitmap for a single visible sidebar thumbnail card,
   * while bounding in-memory thumbnail maps so large notebooks stay fast and memory-safe.
   */
  fun ensureThumbnailDataLoaded(page: PageEntity) {
    val state = _uiState.value
    val needsPayload = !state.pageThumbnailPayloads.containsKey(page.id)
    val needsBg = !state.pageThumbnailBackgrounds.containsKey(page.id) &&
      (page.pdfSourcePageIndex != null || state.templates.any { it.id == page.templateId && !it.isBuiltIn })
    if (!needsPayload && !needsBg) return
    if (!inFlightThumbnailLoads.add(page.id)) return

    val doc = state.activeDocument
    viewModelScope.launch {
      try {
        var loadedPayload: PageContentPayload? = null
        if (needsPayload) {
          loadedPayload = loadedPagePayloads[page.id]
            ?: repository.readPageContent(page).getOrNull()?.also { putCachedPayload(it) }
        }
        var loadedBg: Bitmap? = null
        if (needsBg) {
          val sourcePdf = featureRepository.resolveSourcePdfFile(doc)
          loadedBg = resolvePageBackground(page, sourcePdf, scale = 0.6f)
        }
        if (loadedPayload != null || loadedBg != null) {
          _uiState.update { current ->
            val protectedIds = buildSet {
              current.pages.getOrNull(current.activePageIndex)?.id?.let { add(it) }
              current.pages.getOrNull(current.activePageIndex - 1)?.id?.let { add(it) }
              current.pages.getOrNull(current.activePageIndex + 1)?.id?.let { add(it) }
              add(page.id)
            }
            val nextPayloads = if (loadedPayload != null) {
              pruneThumbnailMap(current.pageThumbnailPayloads + (page.id to loadedPayload), protectedIds, maxEntries = 24)
            } else {
              current.pageThumbnailPayloads
            }
            val nextBgs = if (loadedBg != null) {
              pruneThumbnailMap(current.pageThumbnailBackgrounds + (page.id to loadedBg), protectedIds, maxEntries = 16)
            } else {
              current.pageThumbnailBackgrounds
            }
            current.copy(
              pageThumbnailPayloads = nextPayloads,
              pageThumbnailBackgrounds = nextBgs,
            )
          }
        }
      } finally {
        inFlightThumbnailLoads.remove(page.id)
      }
    }
  }

  fun loadAllPagePayloadsForThumbnails() {
    val pages = _uiState.value.pages
    val activeIdx = _uiState.value.activePageIndex
    val start = (activeIdx - 4).coerceAtLeast(0)
    val end = (activeIdx + 7).coerceAtMost(pages.lastIndex)
    for (i in start..end) {
      pages.getOrNull(i)?.let { ensureThumbnailDataLoaded(it) }
    }
  }

  private fun <T> pruneThumbnailMap(
    source: Map<String, T>,
    protectedIds: Set<String>,
    maxEntries: Int,
  ): Map<String, T> {
    if (source.size <= maxEntries) return source
    val result = LinkedHashMap<String, T>(maxEntries)
    val entries = source.entries.toList()
    // Keep protected IDs first, then the most recently inserted entries up to maxEntries.
    for (entry in entries) {
      if (entry.key in protectedIds) {
        result[entry.key] = entry.value
      }
    }
    for (i in entries.lastIndex downTo 0) {
      if (result.size >= maxEntries) break
      val entry = entries[i]
      if (!result.containsKey(entry.key)) {
        result[entry.key] = entry.value
      }
    }
    return result
  }
  // endregion

  fun flushPendingSaves() {
    persistActiveTabViewport()
    autoSaveCoordinator.flushAllAsync()
  }

  private fun persistActiveTabViewport() {
    val state = _uiState.value
    val activeId = state.activeDocumentId ?: return
    _uiState.update { current ->
      current.copy(
        openTabs = current.openTabs.map { tab ->
          if (tab.documentId == activeId) {
            tab.copy(activePageIndex = current.activePageIndex, viewport = current.viewport, isReadOnly = current.isReadOnly)
          } else tab
        },
      )
    }
  }

  private fun observeDocumentPages(documentId: String, initialIndex: Int) {
    pagesObserverJob?.cancel()
    pagesObserverJob = viewModelScope.launch {
      repository.observePages(documentId).collect { pages ->
        val requestedPageId = pendingJumpPageId
        val jumpIndex = if (requestedPageId != null) {
          pages.indexOfFirst { it.id == requestedPageId }.takeIf { it >= 0 }
        } else null
        if (jumpIndex != null) {
          pendingJumpPageId = null
        }

        val safeIndex = jumpIndex
          ?: _uiState.value.activePageIndex.takeIf { it in pages.indices }
          ?: initialIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))

        _uiState.update { state ->
          val indexChanged = jumpIndex != null || state.activePageIndex != safeIndex
          state.copy(
            pages = pages,
            activePageIndex = safeIndex,
            selection = if (jumpIndex != null) SelectionState() else state.selection,
            openTabs = if (indexChanged) {
              state.openTabs.map { tab ->
                if (tab.documentId == documentId) tab.copy(activePageIndex = safeIndex) else tab
              }
            } else {
              state.openTabs
            },
          )
        }
        pages.getOrNull(safeIndex)?.let { page ->
          if (_uiState.value.activePageContent?.pageId != page.id) {
            loadPagePayloadAndBackground(page)
          }
          preloadAdjacentPages(safeIndex)
        }
      }
    }
  }

  // region Stage 6: Typed Documents, Study Tape, Audio Notes & SM-2 Flashcards
  fun updateTypedBlocks(newBlocks: List<TypedBlock>, description: String) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: PageContentPayload(pageId = page.id, documentId = docId)
    val after = TypedDocumentHelper.applyBlocksToPayload(before, newBlocks)
    if (after.typedBlocks == before.typedBlocks && after.plainTextBody == before.plainTextBody) return
    historyManager.record(docId, PageMutationCommand(page.id, description, before, after))
    applyPayloadLocally(page, after, docId)
  }

  fun toggleTapeReveal(tapeId: String) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    val updatedTapes = before.tapes.map { if (it.id == tapeId) it.copy(isRevealed = !it.isRevealed) else it }
    if (updatedTapes == before.tapes) return
    val after = before.copy(tapes = updatedTapes, updatedAtMs = System.currentTimeMillis())
    applyPayloadLocally(page, after, docId)
  }

  fun setAllTapesRevealed(revealed: Boolean) {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    if (before.tapes.isEmpty()) return
    val after = before.copy(
      tapes = before.tapes.map { it.copy(isRevealed = revealed) },
      updatedAtMs = System.currentTimeMillis(),
    )
    applyPayloadLocally(
      page,
      after,
      docId,
      message = if (revealed) "Revealed all Study Tape" else "Covered all Study Tape",
    )
  }

  fun clearAllTapes() {
    val page = _uiState.value.activePage ?: return
    val docId = _uiState.value.activeDocumentId ?: return
    val before = _uiState.value.activePageContent ?: return
    if (before.tapes.isEmpty()) return
    val after = before.copy(tapes = emptyList(), updatedAtMs = System.currentTimeMillis())
    historyManager.record(docId, PageMutationCommand(page.id, "Clear Study Tape", before, after))
    applyPayloadLocally(page, after, docId, message = "Cleared page Study Tape")
  }

  fun startAudioRecording() {
    val docId = _uiState.value.activeDocumentId ?: return
    val pageId = _uiState.value.activePage?.id
    val recId = UUID.randomUUID().toString()
    val (relPath, outFile) = audioNotesRepository.prepareOutputFile(docId, recId)
    audioNoteManager.startRecording(docId, pageId, recId, relPath, outFile).fold(
      onSuccess = { showMessage("Recording audio note…") },
      onFailure = { err -> showMessage(err.localizedMessage ?: "Unable to start recording") },
    )
  }

  fun togglePauseAudioRecording() {
    audioNoteManager.togglePauseRecording()
  }

  fun addLiveAudioBookmark() {
    val page = _uiState.value.activePage
    val pageNumber = _uiState.value.activePageIndex + 1
    audioNoteManager.addLiveBookmark(pageId = page?.id, pageNumber = pageNumber)
    showMessage("Bookmarked Page $pageNumber")
  }

  fun stopAndSaveAudioRecording() {
    val finished = audioNoteManager.stopRecording() ?: return
    viewModelScope.launch {
      audioNotesRepository.saveFinishedRecording(finished)
      showMessage("Saved Audio Note")
    }
  }

  fun playOrToggleAudio(recording: AudioRecordingEntity, startAtMs: Long? = null) {
    val file = audioNotesRepository.resolveAudioFile(recording)
    audioNoteManager.playOrToggle(recording.id, file, startAtMs).onFailure { err ->
      showMessage(err.localizedMessage ?: "Unable to play recording")
    }
  }

  fun seekAudio(positionMs: Long) {
    audioNoteManager.seekTo(positionMs)
  }

  fun cycleAudioSpeed() {
    audioNoteManager.cyclePlaybackSpeed()
  }

  fun renameAudioRecording(recordingId: String, newTitle: String) {
    viewModelScope.launch {
      audioNotesRepository.renameRecording(recordingId, newTitle)
      showMessage("Renamed audio note")
    }
  }

  fun deleteAudioRecording(recording: AudioRecordingEntity) {
    if (_uiState.value.audioPlaybackState.playingRecordingId == recording.id) {
      audioNoteManager.stopPlayback()
    }
    viewModelScope.launch {
      audioNotesRepository.deleteRecording(recording)
      showMessage("Deleted audio note")
    }
  }

  fun createStudyDeck(title: String, linkToCurrentDoc: Boolean) {
    val docId = if (linkToCurrentDoc) _uiState.value.activeDocumentId else null
    viewModelScope.launch {
      studyRepository.createDeck(title = title, documentId = docId)
      showMessage("Created deck \"$title\"")
    }
  }

  fun renameStudyDeck(deckId: String, newTitle: String) {
    val trimmed = newTitle.trim()
    if (trimmed.isEmpty()) return
    viewModelScope.launch {
      studyRepository.renameDeck(deckId, trimmed)
      showMessage("Renamed deck to \"$trimmed\"")
    }
  }

  fun deleteStudyDeck(deckId: String) {
    viewModelScope.launch {
      studyRepository.deleteDeck(deckId)
      showMessage("Deleted study deck")
    }
  }

  fun upsertFlashcard(deckId: String, front: String, back: String, hint: String, existingId: String?) {
    val pageId = _uiState.value.activePage?.id
    viewModelScope.launch {
      studyRepository.upsertCard(
        deckId = deckId,
        front = front,
        back = back,
        hint = hint,
        pageId = pageId,
        existingId = existingId,
      )
      showMessage(if (existingId == null) "Added flashcard" else "Updated flashcard")
    }
  }

  fun deleteFlashcard(cardId: String) {
    viewModelScope.launch {
      studyRepository.deleteCard(cardId)
      showMessage("Deleted flashcard")
    }
  }

  fun reviewFlashcard(card: FlashcardEntity, rating: StudyRating) {
    viewModelScope.launch {
      studyRepository.recordReview(card, rating)
    }
  }

  fun importFlashcardsFromCurrentPage(deckId: String) {
    val page = _uiState.value.activePage ?: return
    val payload = _uiState.value.activePageContent ?: return
    viewModelScope.launch {
      val count = studyRepository.importCardsFromPage(deckId, page.id, payload)
      if (count > 0) {
        showMessage("Extracted $count flashcard(s) from page")
      } else {
        showMessage("No new Q:/A: or Term: Definition pairs found on page")
      }
    }
  }
  // endregion

  private fun observeDocumentOutline(documentId: String) {
    outlineObserverJob?.cancel()
    outlineObserverJob = viewModelScope.launch {
      featureRepository.observeOutline(documentId).collect { items ->
        _uiState.update { it.copy(outlineItems = items) }
      }
    }
  }

  private fun observeDocumentAudio(documentId: String) {
    audioObserverJob?.cancel()
    audioObserverJob = viewModelScope.launch {
      audioNotesRepository.observeForDocument(documentId).collect { list ->
        _uiState.update { it.copy(audioRecordings = list) }
      }
    }
  }

  private suspend fun loadPagePayloadAndBackground(page: PageEntity) {
    val cached = loadedPagePayloads[page.id]
    if (cached != null) {
      _uiState.update {
        it.copy(
          activePageContent = cached,
          pageThumbnailPayloads = it.pageThumbnailPayloads + (page.id to cached),
          isLoadingPage = false,
          loadError = null,
        )
      }
    } else {
      _uiState.update { it.copy(isLoadingPage = true, loadError = null) }
      repository.readPageContent(page).fold(
        onSuccess = { payload ->
          putCachedPayload(payload)
          _uiState.update {
            it.copy(
              activePageContent = payload,
              pageThumbnailPayloads = it.pageThumbnailPayloads + (page.id to payload),
              isLoadingPage = false,
              loadError = null,
            )
          }
        },
        onFailure = { err ->
          _uiState.update {
            it.copy(isLoadingPage = false, loadError = err.localizedMessage ?: "Failed to load page content")
          }
        },
      )
    }
    loadBackgroundBitmapForPage(page)
  }

  private suspend fun preloadAdjacentPages(centerIndex: Int) {
    val pages = _uiState.value.pages
    if (pages.size <= 1) return
    val immediateNeighbors = listOf(centerIndex - 1, centerIndex + 1).filter { it in pages.indices }
    val lookaheadPayloadIndices = listOf(centerIndex - 2, centerIndex + 2).filter { it in pages.indices }
    val allPayloadIndices = immediateNeighbors + lookaheadPayloadIndices
    if (allPayloadIndices.isEmpty()) return

    val sourcePdf = featureRepository.resolveSourcePdfFile(_uiState.value.activeDocument)
    val updatedPayloads = _uiState.value.pageThumbnailPayloads.toMutableMap()
    val updatedBgs = _uiState.value.pageThumbnailBackgrounds.toMutableMap()
    var changed = false

    for (idx in allPayloadIndices) {
      val neighborPage = pages.getOrNull(idx) ?: continue
      if (!updatedPayloads.containsKey(neighborPage.id)) {
        val cached = loadedPagePayloads[neighborPage.id]
        if (cached != null) {
          updatedPayloads[neighborPage.id] = cached
          changed = true
        } else {
          repository.readPageContent(neighborPage).onSuccess { payload ->
            putCachedPayload(payload)
            updatedPayloads[neighborPage.id] = payload
            changed = true
          }
        }
      }
      // Only decode background bitmaps for immediate ±1 neighbors to keep memory bounded in large notebooks
      if (idx in immediateNeighbors && !updatedBgs.containsKey(neighborPage.id)) {
        val bg = resolvePageBackground(neighborPage, sourcePdf, scale = 1.25f)
        if (bg != null) {
          updatedBgs[neighborPage.id] = bg
          changed = true
        }
      }
    }

    if (changed) {
      _uiState.update { state ->
        state.copy(
          pageThumbnailPayloads = updatedPayloads,
          pageThumbnailBackgrounds = updatedBgs,
        )
      }
    }
  }

  private suspend fun loadBackgroundBitmapForPage(page: PageEntity) {
    val sourcePdf = featureRepository.resolveSourcePdfFile(_uiState.value.activeDocument)
    val bg = resolvePageBackground(page, sourcePdf, scale = 1.75f)
    if (_uiState.value.activePage?.id == page.id) {
      _uiState.update { state ->
        state.copy(
          activePageBackgroundBitmap = bg,
          pageThumbnailBackgrounds = if (bg != null) {
            state.pageThumbnailBackgrounds + (page.id to bg)
          } else {
            state.pageThumbnailBackgrounds - page.id
          },
        )
      }
    }
  }

  private suspend fun resolvePageBackground(page: PageEntity, sourcePdf: File?, scale: Float): Bitmap? {
    if (page.pdfSourcePageIndex != null && sourcePdf != null) {
      return PdfEngine.renderPdfPageBitmap(sourcePdf, page.pdfSourcePageIndex, scale = scale)
    }
    val customTpl = featureRepository.getTemplateById(page.templateId)
    if (customTpl != null && !customTpl.isBuiltIn) {
      val fileAndMime = featureRepository.resolveTemplateFile(customTpl) ?: return null
      return PdfEngine.loadTemplateBackgroundBitmap(fileAndMime.first, fileAndMime.second)
    }
    return null
  }

  private fun putCachedPayload(payload: PageContentPayload) {
    loadedPagePayloads[payload.pageId] = payload
    if (loadedPagePayloads.size > 20) {
      val eldestKey = loadedPagePayloads.keys.firstOrNull()
      if (eldestKey != null && eldestKey != payload.pageId) loadedPagePayloads.remove(eldestKey)
    }
  }

  override fun onCleared() {
    audioNoteManager.release()
    autoSaveCoordinator.flushAllAsync()
    super.onCleared()
  }

  companion object {
    fun factory(
      repository: LibraryRepository,
      featureRepository: DocumentFeatureRepository,
      autoSaveCoordinator: AutoSaveCoordinator,
      audioNotesRepository: AudioNotesRepository,
      audioNoteManager: AudioNoteManager,
      studyRepository: StudyRepository,
    ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return WorkspaceViewModel(
          repository = repository,
          featureRepository = featureRepository,
          autoSaveCoordinator = autoSaveCoordinator,
          audioNotesRepository = audioNotesRepository,
          audioNoteManager = audioNoteManager,
          studyRepository = studyRepository,
        ) as T
      }
    }
  }
}
