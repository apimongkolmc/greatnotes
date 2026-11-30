package com.example.greatnotes.feature.library

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.SortOption
import com.example.greatnotes.core.storage.CreateNotebookRequest
import com.example.greatnotes.core.storage.DocumentEntity
import com.example.greatnotes.core.storage.DocumentFeatureRepository
import com.example.greatnotes.core.storage.FolderEntity
import com.example.greatnotes.core.storage.GreatnotesSettings
import com.example.greatnotes.core.storage.LibraryRepository
import com.example.greatnotes.core.storage.SearchHitRow
import com.example.greatnotes.core.storage.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibrarySection(val label: String) {
  DOCUMENTS("Notes"),
  FAVORITES("Favorites"),
  RECENT("Recent"),
  SHARED("Shared"),
  TRASH("Trash"),
  ;

  companion object {
    val NOTES: LibrarySection get() = DOCUMENTS
  }
}

data class LibraryUiState(
  val section: LibrarySection = LibrarySection.DOCUMENTS,
  val currentFolderId: String? = null,
  val breadcrumb: List<FolderEntity> = emptyList(),
  val folders: List<FolderEntity> = emptyList(),
  val allFolders: List<FolderEntity> = emptyList(),
  val documents: List<DocumentEntity> = emptyList(),
  val typeFilter: DocumentType? = null,
  val isGridView: Boolean = true,
  val sortOption: SortOption = SortOption.LAST_MODIFIED,
  val searchQuery: String = "",
  val searchHits: List<SearchHitRow> = emptyList(),
  val searchMatchingFolders: List<FolderEntity> = emptyList(),
  val searchMatchingDocs: List<DocumentEntity> = emptyList(),
  val storageUsageBytes: Long = 0L,
  val settings: GreatnotesSettings = GreatnotesSettings(),
  val importStatusMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
  private val repository: LibraryRepository,
  private val featureRepository: DocumentFeatureRepository,
  private val settingsRepository: SettingsRepository,
) : ViewModel() {

  private val _section = MutableStateFlow(LibrarySection.DOCUMENTS)
  private val _currentFolderId = MutableStateFlow<String?>(null)
  private val _breadcrumb = MutableStateFlow<List<FolderEntity>>(emptyList())
  private val _typeFilter = MutableStateFlow<DocumentType?>(null)
  private val _searchQuery = MutableStateFlow("")
  private val _searchHits = MutableStateFlow<List<SearchHitRow>>(emptyList())
  private val _storageBytes = MutableStateFlow(0L)
  private val _importStatus = MutableStateFlow<String?>(null)

  private val currentFoldersFlow = combine(_section, _currentFolderId) { section, folderId ->
    section to folderId
  }.flatMapLatest { (section, folderId) ->
    when (section) {
      LibrarySection.DOCUMENTS -> repository.observeFoldersIn(folderId)
      LibrarySection.FAVORITES -> repository.observeFavoriteFolders()
      LibrarySection.TRASH -> repository.observeTrashedFolders()
      LibrarySection.RECENT, LibrarySection.SHARED -> MutableStateFlow(emptyList())
    }
  }

  private val currentDocumentsFlow = combine(_section, _currentFolderId) { section, folderId ->
    section to folderId
  }.flatMapLatest { (section, folderId) ->
    when (section) {
      LibrarySection.DOCUMENTS -> repository.observeDocumentsIn(folderId)
      LibrarySection.FAVORITES -> repository.observeFavoriteDocuments()
      LibrarySection.RECENT -> repository.observeRecentDocuments()
      LibrarySection.SHARED -> repository.observeSharedDocuments()
      LibrarySection.TRASH -> repository.observeTrashedDocuments()
    }
  }

  private val allFoldersFlow = repository.observeAllFolders()
  private val allDocsFlow = repository.observeAllDocuments()

  val uiState: StateFlow<LibraryUiState> = combine(
    combine(_section, _currentFolderId, _breadcrumb, _typeFilter) { sec, folderId, crumbs, filter ->
      Quad(sec, folderId, crumbs, filter)
    },
    combine(currentFoldersFlow, currentDocumentsFlow, allFoldersFlow, allDocsFlow) { folders, docs, allF, allD ->
      Quad(folders, docs, allF, allD)
    },
    combine(_searchQuery, _searchHits, _storageBytes, settingsRepository.settings) { q, hits, bytes, prefs ->
      Quad(q, hits, bytes, prefs)
    },
    _importStatus,
  ) { navState, dataState, auxState, importMsg ->
    val (section, folderId, crumbs, filter) = navState
    val (folders, docs, allFolders, allDocs) = dataState
    val (query, hits, storageBytes, settings) = auxState

    val filteredDocs = docs
      .filter { filter == null || it.documentType == filter }
      .sortedWith(docComparator(settings.sortOption))

    val sortedFolders = folders.sortedWith(
      when (settings.sortOption) {
        SortOption.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        SortOption.DATE_CREATED -> compareByDescending<FolderEntity> { it.createdAt }
        SortOption.CUSTOM -> compareBy<FolderEntity> { it.sortOrder }.thenBy { it.name.lowercase() }
        else -> compareByDescending<FolderEntity> { it.updatedAt }
      },
    )

    val trimmedQ = query.trim()
    val matchingFolders = if (trimmedQ.isEmpty()) emptyList() else {
      allFolders.filter { it.name.contains(trimmedQ, ignoreCase = true) }
    }
    val hitDocIds = hits.map { it.documentId }.toSet()
    val matchingDocs = if (trimmedQ.isEmpty()) emptyList() else {
      allDocs.filter {
        it.title.contains(trimmedQ, ignoreCase = true) || it.id in hitDocIds
      }
    }

    LibraryUiState(
      section = section,
      currentFolderId = folderId,
      breadcrumb = crumbs,
      folders = sortedFolders,
      allFolders = allFolders,
      documents = filteredDocs,
      typeFilter = filter,
      isGridView = settings.isGridView,
      sortOption = settings.sortOption,
      searchQuery = query,
      searchHits = hits,
      searchMatchingFolders = matchingFolders,
      searchMatchingDocs = matchingDocs,
      storageUsageBytes = storageBytes,
      settings = settings,
      importStatusMessage = importMsg,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = LibraryUiState(),
  )

  init {
    refreshStorageUsage()
  }

  fun selectSection(section: LibrarySection) {
    _section.value = section
    if (section != LibrarySection.DOCUMENTS) {
      _currentFolderId.value = null
      _breadcrumb.value = emptyList()
    }
  }

  fun openFolder(folderId: String?) {
    _section.value = LibrarySection.DOCUMENTS
    _currentFolderId.value = folderId
    viewModelScope.launch {
      _breadcrumb.value = repository.getFolderBreadcrumb(folderId)
    }
  }

  fun navigateUpFolder(): Boolean {
    val crumbs = _breadcrumb.value
    if (crumbs.isEmpty()) return false
    val parentId = crumbs.dropLast(1).lastOrNull()?.id
    openFolder(parentId)
    return true
  }

  fun setTypeFilter(type: DocumentType?) {
    _typeFilter.value = if (_typeFilter.value == type) null else type
  }

  fun setGridView(isGrid: Boolean) {
    viewModelScope.launch { settingsRepository.setGridView(isGrid) }
  }

  fun setSortOption(option: SortOption) {
    viewModelScope.launch { settingsRepository.setSortOption(option) }
  }

  fun updateSearchQuery(query: String) {
    _searchQuery.value = query
    viewModelScope.launch {
      _searchHits.value = repository.searchLocal(query)
    }
  }

  fun createFolder(name: String, colorArgb: Long, iconName: String) {
    viewModelScope.launch {
      repository.createFolder(
        name = name,
        parentId = if (_section.value == LibrarySection.DOCUMENTS) _currentFolderId.value else null,
        colorArgb = colorArgb,
        iconName = iconName,
      )
    }
  }

  fun renameFolder(folderId: String, newName: String) {
    viewModelScope.launch {
      repository.renameFolder(folderId, newName)
      _breadcrumb.value = repository.getFolderBreadcrumb(_currentFolderId.value)
    }
  }

  fun toggleFolderFavorite(folderId: String) {
    viewModelScope.launch { repository.toggleFolderFavorite(folderId) }
  }

  fun trashFolder(folderId: String, trashContainedDocs: Boolean) {
    viewModelScope.launch {
      repository.moveFolderToTrash(folderId, trashContainedDocs)
      if (_currentFolderId.value == folderId) {
        openFolder(null)
      }
    }
  }

  fun restoreFolder(folderId: String) {
    viewModelScope.launch { repository.restoreFolder(folderId) }
  }

  fun deleteFolderPermanently(folderId: String) {
    viewModelScope.launch { repository.deleteFolderPermanently(folderId) }
  }

  fun createDocument(request: CreateNotebookRequest, onCreated: (DocumentEntity) -> Unit) {
    viewModelScope.launch {
      val targetFolderId = request.folderId ?: if (_section.value == LibrarySection.DOCUMENTS) {
        _currentFolderId.value
      } else {
        null
      }
      val created = repository.createDocument(request.copy(folderId = targetFolderId))
      refreshStorageUsage()
      onCreated(created)
    }
  }

  fun importPdf(context: Context, uri: Uri, onImported: (DocumentEntity) -> Unit) {
    viewModelScope.launch {
      _importStatus.value = "Importing PDF…"
      val folderId = if (_section.value == LibrarySection.DOCUMENTS) _currentFolderId.value else null
      featureRepository.importPdfDocument(context, uri, folderId).fold(
        onSuccess = { doc ->
          _importStatus.value = "Imported \"${doc.title}\" (${doc.pageCount} pages)"
          refreshStorageUsage()
          onImported(doc)
        },
        onFailure = { err ->
          _importStatus.value = err.localizedMessage ?: "Failed to import PDF"
        },
      )
    }
  }

  fun consumeImportStatus() {
    _importStatus.value = null
  }

  fun renameDocument(documentId: String, newTitle: String) {
    viewModelScope.launch { repository.renameDocument(documentId, newTitle) }
  }

  fun updateDocumentCover(documentId: String, coverId: String) {
    viewModelScope.launch { repository.updateDocumentCover(documentId, coverId) }
  }

  fun duplicateDocument(documentId: String) {
    viewModelScope.launch {
      repository.duplicateDocument(documentId)
      refreshStorageUsage()
    }
  }

  fun moveDocument(documentId: String, targetFolderId: String?) {
    viewModelScope.launch { repository.moveDocumentToFolder(documentId, targetFolderId) }
  }

  fun toggleDocumentFavorite(documentId: String) {
    viewModelScope.launch { repository.toggleDocumentFavorite(documentId) }
  }

  fun trashDocument(documentId: String) {
    viewModelScope.launch { repository.moveDocumentToTrash(documentId) }
  }

  fun restoreDocument(documentId: String) {
    viewModelScope.launch { repository.restoreDocument(documentId) }
  }

  fun deleteDocumentPermanently(documentId: String) {
    viewModelScope.launch {
      repository.deleteDocumentPermanently(documentId)
      refreshStorageUsage()
    }
  }

  fun emptyTrash() {
    viewModelScope.launch {
      repository.emptyTrash()
      refreshStorageUsage()
    }
  }

  fun refreshStorageUsage() {
    viewModelScope.launch {
      _storageBytes.value = repository.computeStorageUsageBytes()
    }
  }

  private fun docComparator(option: SortOption): Comparator<DocumentEntity> = when (option) {
    SortOption.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
    SortOption.DATE_CREATED -> compareByDescending { it.createdAt }
    SortOption.LAST_MODIFIED -> compareByDescending { it.updatedAt }
    SortOption.DOCUMENT_TYPE -> compareBy<DocumentEntity> { it.type }.thenByDescending { it.updatedAt }
    SortOption.CUSTOM -> compareBy<DocumentEntity> { it.sortOrder }.thenByDescending { it.updatedAt }
  }

  private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

  companion object {
    fun factory(
      repository: LibraryRepository,
      featureRepository: DocumentFeatureRepository,
      settingsRepository: SettingsRepository,
    ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return LibraryViewModel(repository, featureRepository, settingsRepository) as T
      }
    }
  }
}
