package com.example.greatnotes.core.storage

import com.example.greatnotes.core.handwriting.HandwritingRecognizer
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PageOrientation
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.ui.theme.GreatnotesPaperColors
import java.util.UUID
import kotlinx.coroutines.flow.Flow

data class CreateNotebookRequest(
  val title: String,
  val folderId: String? = null,
  val type: DocumentType = DocumentType.NOTEBOOK,
  val coverId: String = "cobalt",
  val templateId: String = PaperTemplateType.RULED.id,
  val paperColorArgb: Long = GreatnotesPaperColors.WARM_IVORY,
  val pageSize: PaperSize = PaperSize.A4,
  val orientation: PageOrientation = PageOrientation.PORTRAIT,
  val customWidthPt: Float? = null,
  val customHeightPt: Float? = null,
)

class LibraryRepository(
  private val database: GreatnotesDatabase,
  private val fileStore: AtomicFileStore,
) {
  private val folderDao = database.folderDao()
  private val documentDao = database.documentDao()
  private val pageDao = database.pageDao()
  private val outlineDao = database.outlineDao()
  private val templateDao = database.templateDao()
  private val searchDao = database.searchDao()

  fun observeFoldersIn(parentId: String?): Flow<List<FolderEntity>> =
    folderDao.observeFoldersInParent(parentId)

  fun observeAllFolders(): Flow<List<FolderEntity>> =
    folderDao.observeAllActiveFolders()

  fun observeFavoriteFolders(): Flow<List<FolderEntity>> =
    folderDao.observeFavoriteFolders()

  fun observeTrashedFolders(): Flow<List<FolderEntity>> =
    folderDao.observeTrashedFolders()

  fun observeDocumentsIn(folderId: String?): Flow<List<DocumentEntity>> =
    documentDao.observeDocumentsInFolder(folderId)

  fun observeAllDocuments(): Flow<List<DocumentEntity>> =
    documentDao.observeAllActiveDocuments()

  fun observeFavoriteDocuments(): Flow<List<DocumentEntity>> =
    documentDao.observeFavoriteDocuments()

  fun observeRecentDocuments(): Flow<List<DocumentEntity>> =
    documentDao.observeRecentDocuments()

  fun observeSharedDocuments(): Flow<List<DocumentEntity>> =
    documentDao.observeSharedDocuments()

  fun observeTrashedDocuments(): Flow<List<DocumentEntity>> =
    documentDao.observeTrashedDocuments()

  fun observeDocument(documentId: String): Flow<DocumentEntity?> =
    documentDao.observeById(documentId)

  fun observePages(documentId: String): Flow<List<PageEntity>> =
    pageDao.observePagesForDocument(documentId)

  fun observeTemplates(): Flow<List<TemplateEntity>> =
    templateDao.observeAllTemplates()

  suspend fun seedBuiltInTemplatesIfNeeded() {
    val builtIns = PaperTemplateType.entries.map { t ->
      TemplateEntity(
        id = t.id,
        name = t.displayName,
        category = t.category,
        isBuiltIn = true,
      )
    }
    templateDao.upsertAll(builtIns)
  }

  suspend fun createFolder(
    name: String,
    parentId: String?,
    colorArgb: Long,
    iconName: String = "folder",
  ): FolderEntity {
    val now = System.currentTimeMillis()
    val folder = FolderEntity(
      id = UUID.randomUUID().toString(),
      parentId = parentId,
      name = name.trim().ifEmpty { "Untitled Folder" },
      colorArgb = colorArgb,
      iconName = iconName,
      createdAt = now,
      updatedAt = now,
    )
    folderDao.upsert(folder)
    return folder
  }

  suspend fun renameFolder(folderId: String, newName: String) {
    val existing = folderDao.getById(folderId) ?: return
    folderDao.update(
      existing.copy(
        name = newName.trim().ifEmpty { existing.name },
        updatedAt = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun toggleFolderFavorite(folderId: String) {
    val existing = folderDao.getById(folderId) ?: return
    folderDao.update(
      existing.copy(
        isFavorite = !existing.isFavorite,
        updatedAt = System.currentTimeMillis(),
      ),
    )
  }

  /**
   * Moves a folder to Trash. Contained documents are safely moved to the folder's parent
   * (or also moved to Trash if [trashContainedDocuments] is true) so nothing is silently destroyed.
   */
  suspend fun moveFolderToTrash(folderId: String, trashContainedDocuments: Boolean = false) {
    val folder = folderDao.getById(folderId) ?: return
    val now = System.currentTimeMillis()
    if (trashContainedDocuments) {
      documentDao.trashDocumentsInFolder(folderId, now)
    } else {
      documentDao.reparentDocuments(folderId, folder.parentId, now)
    }
    // Always preserve nested child folders by promoting them to the parent level
    folderDao.reparentFolders(folderId, folder.parentId, now)
    folderDao.moveToTrash(folderId, now)
  }

  suspend fun restoreFolder(folderId: String) {
    folderDao.restoreFromTrash(folderId, System.currentTimeMillis())
  }

  suspend fun deleteFolderPermanently(folderId: String) {
    val folder = folderDao.getById(folderId)
    val now = System.currentTimeMillis()
    if (folder != null) {
      documentDao.reparentDocuments(folderId, folder.parentId, now)
      folderDao.reparentFolders(folderId, folder.parentId, now)
    }
    folderDao.deletePermanently(folderId)
  }

  suspend fun getFolderBreadcrumb(folderId: String?): List<FolderEntity> {
    if (folderId == null) return emptyList()
    val chain = mutableListOf<FolderEntity>()
    var cursor: String? = folderId
    var guard = 0
    while (cursor != null && guard < 16) {
      val folder = folderDao.getById(cursor) ?: break
      chain.add(folder)
      cursor = folder.parentId
      guard++
    }
    return chain.reversed()
  }

  suspend fun createDocument(request: CreateNotebookRequest): DocumentEntity {
    val now = System.currentTimeMillis()
    val docId = UUID.randomUUID().toString()
    val pageId = UUID.randomUUID().toString()
    val (w, h) = if (request.type == DocumentType.WHITEBOARD) {
      2400f to 1800f
    } else {
      request.pageSize.dimensions(
        orientation = request.orientation,
        customWidthPt = request.customWidthPt,
        customHeightPt = request.customHeightPt,
      )
    }

    val cleanTitle = request.title.trim().ifEmpty {
      when (request.type) {
        DocumentType.NOTEBOOK -> "Untitled Notebook"
        DocumentType.PDF -> "Imported PDF"
        DocumentType.TEXT_DOC -> "Untitled Document"
        DocumentType.WHITEBOARD -> "Untitled Whiteboard"
      }
    }

    val document = DocumentEntity(
      id = docId,
      folderId = request.folderId,
      title = cleanTitle,
      type = request.type.name,
      coverId = request.coverId,
      defaultTemplateId = request.templateId,
      defaultPaperColorArgb = request.paperColorArgb,
      defaultPageSize = request.pageSize.name,
      defaultOrientation = request.orientation.name,
      customWidthPt = request.customWidthPt,
      customHeightPt = request.customHeightPt,
      pageCount = 1,
      createdAt = now,
      updatedAt = now,
      lastOpenedAt = now,
    )

    val relativePath = fileStore.relativePagePath(docId, pageId)
    val initialPayload = PageContentPayload(
      pageId = pageId,
      documentId = docId,
      updatedAtMs = now,
    )
    fileStore.writePageContent(relativePath, initialPayload).getOrThrow()

    val page = PageEntity(
      id = pageId,
      documentId = docId,
      pageIndex = 0,
      widthPt = w,
      heightPt = h,
      templateId = request.templateId,
      paperColorArgb = request.paperColorArgb,
      contentFilePath = relativePath,
      updatedAt = now,
    )

    documentDao.upsert(document)
    pageDao.upsert(page)
    indexDocumentTitle(docId, pageId, cleanTitle)
    return document
  }

  suspend fun addPageToDocument(
    documentId: String,
    insertAtIndex: Int? = null,
    templateIdOverride: String? = null,
    paperColorOverride: Long? = null,
  ): PageEntity? {
    val doc = documentDao.getById(documentId) ?: return null
    val existingPages = pageDao.getPagesForDocument(documentId).toMutableList()
    val refPage = existingPages.lastOrNull()
    val now = System.currentTimeMillis()
    val newPageId = UUID.randomUUID().toString()
    val (defaultW, defaultH) = doc.paperSizeEnum.dimensions(
      orientation = doc.orientationEnum,
      customWidthPt = doc.customWidthPt,
      customHeightPt = doc.customHeightPt,
    )
    val relativePath = fileStore.relativePagePath(documentId, newPageId)
    fileStore.writePageContent(
      relativePath,
      PageContentPayload(pageId = newPageId, documentId = documentId, updatedAtMs = now),
    ).getOrThrow()

    val targetIndex = (insertAtIndex ?: existingPages.size).coerceIn(0, existingPages.size)
    val page = PageEntity(
      id = newPageId,
      documentId = documentId,
      pageIndex = targetIndex,
      widthPt = refPage?.widthPt ?: defaultW,
      heightPt = refPage?.heightPt ?: defaultH,
      templateId = templateIdOverride ?: refPage?.templateId ?: doc.defaultTemplateId,
      paperColorArgb = paperColorOverride ?: refPage?.paperColorArgb ?: doc.defaultPaperColorArgb,
      contentFilePath = relativePath,
      updatedAt = now,
    )
    existingPages.add(targetIndex, page)
    val reindexed = existingPages.mapIndexed { idx, p -> p.copy(pageIndex = idx) }
    pageDao.upsertAll(reindexed)
    documentDao.touchDocument(documentId, reindexed.size, now)
    return reindexed[targetIndex]
  }

  suspend fun duplicatePage(documentId: String, pageId: String): PageEntity? {
    val pages = pageDao.getPagesForDocument(documentId).toMutableList()
    val srcIdx = pages.indexOfFirst { it.id == pageId }
    if (srcIdx < 0) return null
    val src = pages[srcIdx]
    val now = System.currentTimeMillis()
    val newPageId = UUID.randomUUID().toString()
    val destRel = fileStore.relativePagePath(documentId, newPageId)
    fileStore.copyPageFile(src.contentFilePath, destRel, documentId, newPageId).getOrThrow()

    val duplicated = src.copy(
      id = newPageId,
      pageIndex = srcIdx + 1,
      contentFilePath = destRel,
      isBookmarked = false,
      updatedAt = now,
    )
    pages.add(srcIdx + 1, duplicated)
    val reindexed = pages.mapIndexed { idx, p -> p.copy(pageIndex = idx) }
    pageDao.upsertAll(reindexed)
    documentDao.touchDocument(documentId, reindexed.size, now)
    return reindexed[srcIdx + 1]
  }

  suspend fun deletePages(documentId: String, pageIds: Set<String>): Boolean {
    val pages = pageDao.getPagesForDocument(documentId)
    if (pages.size <= 1) return false
    val remaining = pages.filterNot { it.id in pageIds }
    if (remaining.isEmpty()) return false

    val toDelete = pages.filter { it.id in pageIds }
    toDelete.forEach { p ->
      pageDao.deletePage(p.id)
      outlineDao.deleteForPage(p.id)
      searchDao.deleteForDocumentAndType(documentId, "TEXTBOX_${p.id}")
      searchDao.deleteForDocumentAndType(documentId, "HANDWRITING_${p.id}")
      fileStore.deletePageFile(p.contentFilePath)
    }
    val now = System.currentTimeMillis()
    val reindexed = remaining.mapIndexed { idx, p -> p.copy(pageIndex = idx) }
    pageDao.upsertAll(reindexed)
    documentDao.touchDocument(documentId, reindexed.size, now)
    return true
  }

  suspend fun reorderPage(documentId: String, fromIndex: Int, toIndex: Int) {
    val pages = pageDao.getPagesForDocument(documentId).toMutableList()
    if (fromIndex !in pages.indices || toIndex !in pages.indices || fromIndex == toIndex) return
    val moved = pages.removeAt(fromIndex)
    pages.add(toIndex, moved)
    val now = System.currentTimeMillis()
    val reindexed = pages.mapIndexed { idx, p -> p.copy(pageIndex = idx, updatedAt = now) }
    pageDao.upsertAll(reindexed)
    documentDao.touchDocument(documentId, reindexed.size, now)
  }

  suspend fun rotatePage(documentId: String, pageId: String) {
    val page = pageDao.getById(pageId) ?: return
    val now = System.currentTimeMillis()
    val updated = page.copy(
      widthPt = page.heightPt,
      heightPt = page.widthPt,
      rotationDeg = (page.rotationDeg + 90) % 360,
      updatedAt = now,
    )
    pageDao.upsert(updated)
    documentDao.touchDocument(documentId, pageDao.getPagesForDocument(documentId).size, now)
  }

  suspend fun updatePageTemplate(
    documentId: String,
    pageId: String,
    templateId: String,
    paperColorArgb: Long,
  ) {
    val page = pageDao.getById(pageId) ?: return
    val now = System.currentTimeMillis()
    pageDao.upsert(
      page.copy(
        templateId = templateId,
        paperColorArgb = paperColorArgb,
        // Applying a template explicitly overrides any underlying PDF page background
        pdfSourcePageIndex = null,
        updatedAt = now,
      ),
    )
    documentDao.touchDocument(documentId, pageDao.getPagesForDocument(documentId).size, now)
  }

  suspend fun pasteCopiedPageIntoDocument(
    targetDocumentId: String,
    sourcePage: PageEntity,
    insertAfterIndex: Int,
  ): PageEntity? {
    val pages = pageDao.getPagesForDocument(targetDocumentId).toMutableList()
    val now = System.currentTimeMillis()
    val newPageId = UUID.randomUUID().toString()
    val destRel = fileStore.relativePagePath(targetDocumentId, newPageId)
    val crossDocument = sourcePage.documentId != targetDocumentId
    clonePagePayloadWithIsolatedMedia(
      sourceRelPath = sourcePage.contentFilePath,
      destRelPath = destRel,
      targetDocumentId = targetDocumentId,
      targetPageId = newPageId,
      isolateMedia = crossDocument,
      now = now,
    )

    val insertIdx = (insertAfterIndex + 1).coerceIn(0, pages.size)
    val copied = sourcePage.copy(
      id = newPageId,
      documentId = targetDocumentId,
      pageIndex = insertIdx,
      pdfSourcePageIndex = if (crossDocument) null else sourcePage.pdfSourcePageIndex,
      contentFilePath = destRel,
      isBookmarked = false,
      updatedAt = now,
    )
    pages.add(insertIdx, copied)
    val reindexed = pages.mapIndexed { idx, p -> p.copy(pageIndex = idx) }
    pageDao.upsertAll(reindexed)
    documentDao.touchDocument(targetDocumentId, reindexed.size, now)
    return reindexed[insertIdx]
  }

  suspend fun renameDocument(documentId: String, newTitle: String) {
    val existing = documentDao.getById(documentId) ?: return
    val clean = newTitle.trim().ifEmpty { existing.title }
    documentDao.update(
      existing.copy(
        title = clean,
        updatedAt = System.currentTimeMillis(),
      ),
    )
    val firstPageId = pageDao.getPagesForDocument(documentId).firstOrNull()?.id ?: ""
    indexDocumentTitle(documentId, firstPageId, clean)
  }

  suspend fun toggleDocumentFavorite(documentId: String) {
    val existing = documentDao.getById(documentId) ?: return
    documentDao.update(
      existing.copy(
        isFavorite = !existing.isFavorite,
        updatedAt = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun updateDocumentCover(documentId: String, coverId: String) {
    val existing = documentDao.getById(documentId) ?: return
    documentDao.update(
      existing.copy(
        coverId = coverId,
        updatedAt = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun markDocumentShared(documentId: String) {
    documentDao.setShared(documentId, true, System.currentTimeMillis())
  }

  suspend fun moveDocumentToFolder(documentId: String, targetFolderId: String?) {
    val existing = documentDao.getById(documentId) ?: return
    documentDao.update(
      existing.copy(
        folderId = targetFolderId,
        updatedAt = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun duplicateDocument(documentId: String): DocumentEntity? {
    val source = documentDao.getById(documentId) ?: return null
    val sourcePages = pageDao.getPagesForDocument(documentId)
    val now = System.currentTimeMillis()
    val newDocId = UUID.randomUUID().toString()
    val copyTitle = "${source.title} (Copy)"

    // Isolate source PDF copy so deleting the original never breaks the duplicate
    val newPdfRelPath = source.sourcePdfRelativePath?.let { oldPdf ->
      val targetPdf = fileStore.relativePdfPath(newDocId)
      fileStore.copyFileRelative(oldPdf, targetPdf).getOrThrow()
      targetPdf
    }

    val newDoc = source.copy(
      id = newDocId,
      title = copyTitle,
      sourcePdfRelativePath = newPdfRelPath,
      isFavorite = false,
      revision = 1L,
      createdAt = now,
      updatedAt = now,
      lastOpenedAt = now,
      deletedAt = null,
    )
    documentDao.upsert(newDoc)

    val clonedPayloads = mutableListOf<Pair<String, PageContentPayload>>()
    val newPages = sourcePages.mapIndexed { idx, srcPage ->
      val newPageId = UUID.randomUUID().toString()
      val destRel = fileStore.relativePagePath(newDocId, newPageId)
      val cloned = clonePagePayloadWithIsolatedMedia(
        sourceRelPath = srcPage.contentFilePath,
        destRelPath = destRel,
        targetDocumentId = newDocId,
        targetPageId = newPageId,
        isolateMedia = true,
        now = now,
      )
      clonedPayloads.add(newPageId to cloned)
      srcPage.copy(
        id = newPageId,
        documentId = newDocId,
        pageIndex = idx,
        contentFilePath = destRel,
        updatedAt = now,
      )
    }
    pageDao.upsertAll(newPages)
    indexDocumentTitle(newDocId, newPages.firstOrNull()?.id ?: "", copyTitle)
    clonedPayloads.forEach { (newPageId, payload) ->
      indexClonedPageContent(newDocId, newPageId, payload)
    }
    return newDoc
  }

  private suspend fun indexClonedPageContent(
    documentId: String,
    pageId: String,
    payload: PageContentPayload,
  ) {
    val textParts = buildList {
      payload.textBoxes.forEach { box -> box.text.trim().takeIf { it.isNotEmpty() }?.let(::add) }
      if (payload.typedBlocks.isNotEmpty()) {
        payload.typedBlocks.forEach { block -> block.text.trim().takeIf { it.isNotEmpty() }?.let(::add) }
      } else if (payload.plainTextBody.isNotBlank()) {
        add(payload.plainTextBody.trim())
      }
    }
    val combinedText = textParts.joinToString("\n").trim()
    if (combinedText.isNotEmpty()) {
      searchDao.insertEntry(
        DocumentSearchFts(
          documentId = documentId,
          pageId = pageId,
          sourceType = "TEXTBOX_$pageId",
          content = combinedText,
        ),
      )
    }
    val recognized = HandwritingRecognizer.recognizePage(payload)
    if (!recognized.isEmpty) {
      searchDao.insertEntry(
        DocumentSearchFts(
          documentId = documentId,
          pageId = pageId,
          sourceType = "HANDWRITING_$pageId",
          content = recognized.text,
        ),
      )
    }
  }

  private suspend fun clonePagePayloadWithIsolatedMedia(
    sourceRelPath: String,
    destRelPath: String,
    targetDocumentId: String,
    targetPageId: String,
    isolateMedia: Boolean,
    now: Long,
  ): PageContentPayload {
    val existing = fileStore.readPageContent(sourceRelPath, targetDocumentId, targetPageId).getOrThrow()
    val remappedImages = if (!isolateMedia || existing.images.isEmpty()) {
      existing.images
    } else {
      existing.images.map { img ->
        if (img.relativePath.startsWith("docs/")) {
          val ext = img.relativePath.substringAfterLast('.', "png")
          val destMedia = fileStore.relativeMediaPath(targetDocumentId, "${UUID.randomUUID()}.$ext")
          fileStore.copyFileRelative(img.relativePath, destMedia)
          img.copy(relativePath = destMedia)
        } else {
          img
        }
      }
    }
    val cloned = existing.copy(
      pageId = targetPageId,
      documentId = targetDocumentId,
      images = remappedImages,
      updatedAtMs = now,
    )
    fileStore.writePageContent(destRelPath, cloned).getOrThrow()
    return cloned
  }

  suspend fun moveDocumentToTrash(documentId: String) {
    documentDao.moveToTrash(documentId, System.currentTimeMillis())
  }

  suspend fun restoreDocument(documentId: String) {
    documentDao.restoreFromTrash(documentId, System.currentTimeMillis())
  }

  suspend fun deleteDocumentPermanently(documentId: String) {
    searchDao.deleteAllForDocument(documentId)
    documentDao.deletePermanently(documentId)
    fileStore.deleteDocumentDirectory(documentId)
  }

  suspend fun emptyTrash() {
    val trashedDocs = documentDao.getAllTrashed()
    trashedDocs.forEach { doc ->
      searchDao.deleteAllForDocument(doc.id)
      fileStore.deleteDocumentDirectory(doc.id)
    }
    documentDao.emptyTrashedDocuments()
    folderDao.emptyTrashedFolders()
  }

  suspend fun markDocumentOpened(documentId: String) {
    documentDao.markOpened(documentId, System.currentTimeMillis())
  }

  suspend fun getDocumentById(documentId: String): DocumentEntity? =
    documentDao.getById(documentId)

  suspend fun getPagesForDocument(documentId: String): List<PageEntity> =
    pageDao.getPagesForDocument(documentId)

  suspend fun togglePageBookmark(pageId: String, bookmarked: Boolean) {
    pageDao.setBookmarked(pageId, bookmarked)
  }

  suspend fun readPageContent(page: PageEntity): Result<PageContentPayload> =
    fileStore.readPageContent(page.contentFilePath, page.documentId, page.id)

  suspend fun searchLocal(query: String): List<SearchHitRow> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return emptyList()
    return runCatching {
      val sanitized = trimmed.replace("\"", "").replace("*", "")
      if (sanitized.isBlank()) emptyList()
      else searchDao.searchFts("$sanitized*")
    }.getOrElse {
      searchDao.searchLike(trimmed)
    }
  }

  suspend fun computeStorageUsageBytes(): Long = fileStore.computeStorageUsageBytes()

  suspend fun runStartupRecovery(): RecoveryReport = fileStore.runStartupRecovery()

  private suspend fun indexDocumentTitle(documentId: String, pageId: String, title: String) {
    searchDao.deleteForDocumentAndType(documentId, "TITLE")
    searchDao.insertEntry(
      DocumentSearchFts(
        documentId = documentId,
        pageId = pageId,
        sourceType = "TITLE",
        content = title,
      ),
    )
  }
}
