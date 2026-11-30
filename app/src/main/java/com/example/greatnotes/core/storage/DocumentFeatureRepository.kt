package com.example.greatnotes.core.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.example.greatnotes.core.handwriting.HandwritingRecognizer
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.ElementSnapshot
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.ShapeObject
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.TextAlignMode
import com.example.greatnotes.core.model.TextBoxObject
import com.example.greatnotes.core.pdf.PdfEngine
import com.example.ui.theme.GreatnotesPaperColors
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class ImportedImageAsset(
  val relativePath: String,
  val widthPx: Int,
  val heightPx: Int,
)

/**
 * Modular repository for Stage 5 Document Features:
 * PDF import, Image import (via zero-permission Photo Picker URIs),
 * Document Outlines (TOC), Custom Templates (PDF/Image),
 * Reusable Elements & Stickers collections, and Text Box search indexing.
 */
class DocumentFeatureRepository(
  private val database: GreatnotesDatabase,
  val fileStore: AtomicFileStore,
) {
  private val documentDao = database.documentDao()
  private val pageDao = database.pageDao()
  private val outlineDao = database.outlineDao()
  private val templateDao = database.templateDao()
  private val elementDao = database.elementDao()
  private val searchDao = database.searchDao()

  // region PDF Import & Page Resolution
  suspend fun importPdfDocument(
    context: Context,
    uri: Uri,
    folderId: String? = null,
    customTitle: String? = null,
  ): Result<DocumentEntity> = withContext(Dispatchers.IO) {
    runCatching {
      val docId = UUID.randomUUID().toString()
      val now = System.currentTimeMillis()
      val pdfRelPath = fileStore.relativePdfPath(docId)
      val input = context.contentResolver.openInputStream(uri)
        ?: throw IOException("Unable to open selected PDF file.")

      val savedPdf = input.use { stream ->
        fileStore.writeStreamAtomically(pdfRelPath, stream).getOrThrow()
      }

      val pageDims = PdfEngine.inspectPdf(savedPdf).getOrElse { err ->
        fileStore.deleteDocumentDirectory(docId)
        throw err
      }

      val displayTitle = (customTitle?.trim()?.takeIf { it.isNotEmpty() }
        ?: queryDisplayName(context, uri)?.substringBeforeLast('.')
        ?: "Imported PDF").take(64)

      val doc = DocumentEntity(
        id = docId,
        folderId = folderId,
        title = displayTitle,
        type = DocumentType.PDF.name,
        coverId = "crimson",
        defaultTemplateId = PaperTemplateType.BLANK.id,
        defaultPaperColorArgb = GreatnotesPaperColors.CRISP_WHITE,
        sourcePdfRelativePath = pdfRelPath,
        pageCount = pageDims.size,
        createdAt = now,
        updatedAt = now,
        lastOpenedAt = now,
      )
      documentDao.upsert(doc)

      val pages = pageDims.mapIndexed { idx, dim ->
        val pageId = UUID.randomUUID().toString()
        val pageRelPath = fileStore.relativePagePath(docId, pageId)
        fileStore.writePageContent(
          pageRelPath,
          PageContentPayload(pageId = pageId, documentId = docId, updatedAtMs = now),
        ).getOrThrow()

        PageEntity(
          id = pageId,
          documentId = docId,
          pageIndex = idx,
          widthPt = dim.widthPt,
          heightPt = dim.heightPt,
          templateId = PaperTemplateType.BLANK.id,
          paperColorArgb = GreatnotesPaperColors.CRISP_WHITE,
          pdfSourcePageIndex = dim.pageIndex,
          contentFilePath = pageRelPath,
          updatedAt = now,
        )
      }
      pageDao.upsertAll(pages)

      // Seed title in search FTS
      searchDao.deleteForDocumentAndType(docId, "TITLE")
      searchDao.insertEntry(
        DocumentSearchFts(
          documentId = docId,
          pageId = pages.firstOrNull()?.id ?: "",
          sourceType = "TITLE",
          content = displayTitle,
        ),
      )

      doc
    }
  }

  fun resolveSourcePdfFile(document: DocumentEntity?): File? {
    val rel = document?.sourcePdfRelativePath ?: return null
    val f = fileStore.resolveRelative(rel)
    return if (f.exists()) f else null
  }
  // endregion

  // region Image Import (Photo Picker)
  suspend fun importImageForDocument(
    context: Context,
    documentId: String,
    uri: Uri,
  ): Result<ImportedImageAsset> = withContext(Dispatchers.IO) {
    runCatching {
      val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IOException("Could not read selected image.")

      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw IOException("Selected file is not a valid image.")
      }

      var sample = 1
      while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) {
        sample *= 2
      }
      val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
      val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
        ?: throw IOException("Unable to decode image.")

      val outBytes = ByteArrayOutputStream().use { baos ->
        bmp.compress(Bitmap.CompressFormat.PNG, 95, baos)
        baos.toByteArray()
      }
      val w = bmp.width
      val h = bmp.height
      bmp.recycle()

      val fileName = "${UUID.randomUUID()}.png"
      val relPath = fileStore.relativeMediaPath(documentId, fileName)
      fileStore.writeBytesAtomically(relPath, outBytes).getOrThrow()
      ImportedImageAsset(relativePath = relPath, widthPx = w, heightPx = h)
    }
  }
  // endregion

  // region Outlines / Table of Contents
  fun observeOutline(documentId: String): Flow<List<OutlineItemEntity>> =
    outlineDao.observeOutline(documentId)

  suspend fun addOutlineItem(documentId: String, pageId: String, title: String): OutlineItemEntity {
    val existing = outlineDao.getOutline(documentId)
    val item = OutlineItemEntity(
      id = UUID.randomUUID().toString(),
      documentId = documentId,
      pageId = pageId,
      title = title.trim().ifEmpty { "Section ${existing.size + 1}" },
      sortOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1,
    )
    outlineDao.upsert(item)
    reindexOutlineForDocument(documentId)
    return item
  }

  suspend fun renameOutlineItem(itemId: String, newTitle: String, documentId: String? = null) {
    val clean = newTitle.trim()
    if (clean.isNotEmpty()) {
      outlineDao.rename(itemId, clean)
      if (documentId != null) reindexOutlineForDocument(documentId)
    }
  }

  suspend fun deleteOutlineItem(itemId: String, documentId: String? = null) {
    outlineDao.deleteById(itemId)
    if (documentId != null) reindexOutlineForDocument(documentId)
  }

  private suspend fun reindexOutlineForDocument(documentId: String) {
    val items = outlineDao.getOutline(documentId)
    searchDao.deleteForDocumentAndType(documentId, "OUTLINE")
    items.forEach { item ->
      val text = item.title.trim()
      if (text.isNotEmpty()) {
        searchDao.insertEntry(
          DocumentSearchFts(
            documentId = documentId,
            pageId = item.pageId ?: "",
            sourceType = "OUTLINE",
            content = text,
          ),
        )
      }
    }
  }
  // endregion

  // region Custom Templates
  fun observeTemplates(): Flow<List<TemplateEntity>> = templateDao.observeAllTemplates()

  suspend fun getTemplateById(templateId: String): TemplateEntity? = templateDao.getById(templateId)

  fun resolveTemplateFile(template: TemplateEntity?): Pair<File, String?>? {
    val rel = template?.filePath ?: return null
    val f = fileStore.resolveRelative(rel)
    return if (f.exists()) f to template.mimeType else null
  }

  suspend fun importCustomTemplate(
    context: Context,
    uri: Uri,
    name: String,
    category: String = "Custom",
  ): Result<TemplateEntity> = withContext(Dispatchers.IO) {
    runCatching {
      val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
      val isPdf = mime.contains("pdf", ignoreCase = true)
      val ext = if (isPdf) "pdf" else "png"
      val templateId = "custom_${UUID.randomUUID()}"
      val relPath = fileStore.relativeTemplatePath(templateId, ext)

      val input = context.contentResolver.openInputStream(uri)
        ?: throw IOException("Unable to open template file.")
      val savedFile = input.use { stream ->
        fileStore.writeStreamAtomically(relPath, stream).getOrThrow()
      }

      var wPt = 595f
      var hPt = 842f
      if (isPdf) {
        val dims = PdfEngine.inspectPdf(savedFile).getOrThrow()
        wPt = dims.first().widthPt
        hPt = dims.first().heightPt
      } else {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(savedFile.absolutePath, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) {
          val aspect = opts.outWidth.toFloat() / opts.outHeight.toFloat()
          if (aspect >= 1f) {
            wPt = 842f
            hPt = (842f / aspect).coerceIn(240f, 842f)
          } else {
            hPt = 842f
            wPt = (842f * aspect).coerceIn(240f, 842f)
          }
        }
      }

      val cleanName = name.trim().ifEmpty {
        queryDisplayName(context, uri)?.substringBeforeLast('.') ?: "Custom Template"
      }
      val entity = TemplateEntity(
        id = templateId,
        name = cleanName,
        category = category,
        isBuiltIn = false,
        filePath = relPath,
        mimeType = mime,
        widthPt = wPt,
        heightPt = hPt,
      )
      templateDao.upsert(entity)
      entity
    }
  }

  suspend fun deleteCustomTemplate(template: TemplateEntity) {
    if (template.isBuiltIn) return
    template.filePath?.let { fileStore.deleteRelativeFile(it) }
    templateDao.deleteCustomTemplate(template.id)
  }
  // endregion

  // region Elements & Stickers Collections
  fun observeElementCollections(): Flow<List<ElementCollectionEntity>> =
    elementDao.observeCollections()

  fun observeAllElements(): Flow<List<ElementItemEntity>> =
    elementDao.observeAllItems()

  suspend fun createElementCollection(name: String): ElementCollectionEntity {
    val entity = ElementCollectionEntity(
      id = UUID.randomUUID().toString(),
      name = name.trim().ifEmpty { "My Collection" },
      isBuiltIn = false,
      sortOrder = 50,
    )
    elementDao.upsertCollection(entity)
    return entity
  }

  suspend fun saveElement(
    collectionId: String,
    name: String,
    snapshot: ElementSnapshot,
  ): Result<ElementItemEntity> = runCatching {
    val id = UUID.randomUUID().toString()
    val relPath = fileStore.relativeElementPath(id)
    val isolatedImages = snapshot.images.map { img ->
      if (img.relativePath.isNotBlank() && !img.relativePath.startsWith("elements/media/")) {
        val ext = img.relativePath.substringAfterLast('.', "png")
        val destRel = "elements/media/${UUID.randomUUID()}.$ext"
        fileStore.copyFileRelative(img.relativePath, destRel)
        img.copy(relativePath = destRel)
      } else {
        img
      }
    }
    fileStore.writeElementSnapshot(relPath, snapshot.copy(images = isolatedImages)).getOrThrow()
    val entity = ElementItemEntity(
      id = id,
      collectionId = collectionId,
      name = name.trim().ifEmpty { "Saved Element" },
      payloadFilePath = relPath,
      isBuiltIn = false,
    )
    elementDao.upsertItem(entity)
    entity
  }

  suspend fun readElementSnapshot(item: ElementItemEntity): Result<ElementSnapshot> =
    fileStore.readElementSnapshot(item.payloadFilePath)

  suspend fun deleteElement(item: ElementItemEntity) {
    if (item.isBuiltIn) return
    fileStore.deleteRelativeFile(item.payloadFilePath)
    elementDao.deleteItem(item.id)
  }

  suspend fun seedBuiltInElementsIfNeeded() {
    val stickyCol = ElementCollectionEntity("builtin_sticky", "Sticky Notes", isBuiltIn = true, sortOrder = 0)
    val studyCol = ElementCollectionEntity("builtin_study", "Study & Callouts", isBuiltIn = true, sortOrder = 1)
    val diagramCol = ElementCollectionEntity("builtin_diagrams", "Diagram Blocks", isBuiltIn = true, sortOrder = 2)
    elementDao.upsertCollection(stickyCol)
    elementDao.upsertCollection(studyCol)
    elementDao.upsertCollection(diagramCol)

    val builtIns = listOf(
      Triple(
        "el_sticky_yellow",
        stickyCol.id to "Butter Note",
        ElementSnapshot(
          textBoxes = listOf(
            TextBoxObject(
              id = "tb",
              x = -75f,
              y = -60f,
              width = 150f,
              height = 120f,
              text = "Quick note…",
              fontSizePt = 14f,
              textColorArgb = 0xFF3E2E00L,
              backgroundColorArgb = 0xFFFFF3B0L,
              borderColorArgb = 0xFFE6C229L,
            ),
          ),
        ),
      ),
      Triple(
        "el_sticky_sage",
        stickyCol.id to "Sage Memo",
        ElementSnapshot(
          textBoxes = listOf(
            TextBoxObject(
              id = "tb",
              x = -75f,
              y = -60f,
              width = 150f,
              height = 120f,
              text = "Key takeaway",
              fontSizePt = 14f,
              textColorArgb = 0xFF0A332BL,
              backgroundColorArgb = 0xFFD2F4EAL,
              borderColorArgb = 0xFF1F6B5CL,
            ),
          ),
        ),
      ),
      Triple(
        "el_sticky_cobalt",
        stickyCol.id to "Cobalt Pin",
        ElementSnapshot(
          textBoxes = listOf(
            TextBoxObject(
              id = "tb",
              x = -80f,
              y = -48f,
              width = 160f,
              height = 96f,
              text = "Remember!",
              fontSizePt = 15f,
              isBold = true,
              textAlign = TextAlignMode.CENTER,
              textColorArgb = 0xFF001849L,
              backgroundColorArgb = 0xFFDCE4FFL,
              borderColorArgb = 0xFF1F4DD8L,
            ),
          ),
        ),
      ),
      Triple(
        "el_study_important",
        studyCol.id to "Important Badge",
        ElementSnapshot(
          textBoxes = listOf(
            TextBoxObject(
              id = "tb",
              x = -66f,
              y = -20f,
              width = 132f,
              height = 40f,
              text = "★ IMPORTANT",
              fontSizePt = 13f,
              isBold = true,
              textAlign = TextAlignMode.CENTER,
              textColorArgb = 0xFF8C1D18L,
              backgroundColorArgb = 0xFFFFDAD6L,
              borderColorArgb = 0xFFBA1A1AL,
            ),
          ),
        ),
      ),
      Triple(
        "el_study_checklist",
        studyCol.id to "Todo Checklist",
        ElementSnapshot(
          textBoxes = listOf(
            TextBoxObject(
              id = "tb",
              x = -85f,
              y = -55f,
              width = 170f,
              height = 110f,
              text = "☐ Task 1\n☐ Task 2\n☐ Task 3",
              fontSizePt = 14f,
              textColorArgb = 0xFF171A21L,
              backgroundColorArgb = 0xFFF7F5EEL,
              borderColorArgb = 0xFF767D8EL,
            ),
          ),
        ),
      ),
      Triple(
        "el_diagram_process",
        diagramCol.id to "Process Box",
        ElementSnapshot(
          shapes = listOf(
            ShapeObject(
              id = "sh",
              type = ShapeType.ROUNDED_RECTANGLE,
              startX = -75f,
              startY = -36f,
              endX = 75f,
              endY = 36f,
              strokeColorArgb = 0xFF1F4DD8L,
              fillColorArgb = 0xFF1F4DD8L,
              strokeWidthPt = 2.4f,
            ),
          ),
          textBoxes = listOf(
            TextBoxObject(
              id = "tb",
              x = -65f,
              y = -18f,
              width = 130f,
              height = 36f,
              text = "Step",
              fontSizePt = 14f,
              isBold = true,
              textAlign = TextAlignMode.CENTER,
              textColorArgb = 0xFF171A21L,
            ),
          ),
        ),
      ),
      Triple(
        "el_diagram_decision",
        diagramCol.id to "Decision Diamond",
        ElementSnapshot(
          shapes = listOf(
            ShapeObject(
              id = "sh",
              type = ShapeType.POLYGON,
              startX = -65f,
              startY = -45f,
              endX = 65f,
              endY = 45f,
              vertices = listOf(
                Point2D(0f, -45f),
                Point2D(65f, 0f),
                Point2D(0f, 45f),
                Point2D(-65f, 0f),
              ),
              strokeColorArgb = 0xFF9E5A14L,
              fillColorArgb = 0xFF9E5A14L,
              strokeWidthPt = 2.4f,
            ),
          ),
        ),
      ),
      Triple(
        "el_diagram_arrow",
        diagramCol.id to "Callout Arrow",
        ElementSnapshot(
          shapes = listOf(
            ShapeObject(
              id = "sh",
              type = ShapeType.ARROW,
              startX = -60f,
              startY = 0f,
              endX = 60f,
              endY = 0f,
              strokeColorArgb = 0xFF1F6B5CL,
              strokeWidthPt = 3.2f,
            ),
          ),
        ),
      ),
    )

    for ((id, meta, snap) in builtIns) {
      val (colId, label) = meta
      val relPath = fileStore.relativeElementPath(id)
      if (!fileStore.resolveRelative(relPath).exists()) {
        fileStore.writeElementSnapshot(relPath, snap)
      }
      elementDao.upsertItem(
        ElementItemEntity(
          id = id,
          collectionId = colId,
          name = label,
          payloadFilePath = relPath,
          isBuiltIn = true,
        ),
      )
    }
  }
  // endregion

  // region Text & Handwriting Search Indexing
  suspend fun indexPageTextBoxes(documentId: String, pageId: String, payload: PageContentPayload) {
    val parts = buildList {
      payload.textBoxes.forEach { box ->
        val t = box.text.trim()
        if (t.isNotEmpty()) add(t)
      }
      if (payload.typedBlocks.isNotEmpty()) {
        payload.typedBlocks.forEach { block ->
          val t = block.text.trim()
          if (t.isNotEmpty()) add(t)
        }
      } else if (payload.plainTextBody.isNotBlank()) {
        add(payload.plainTextBody.trim())
      }
    }
    val combined = parts.joinToString("\n").trim()
    searchDao.deleteForDocumentAndType(documentId, "TEXTBOX_$pageId")
    if (combined.isNotEmpty()) {
      searchDao.insertEntry(
        DocumentSearchFts(
          documentId = documentId,
          pageId = pageId,
          sourceType = "TEXTBOX_$pageId",
          content = combined,
        ),
      )
    }

    // Offline on-device handwriting recognition indexing (non-destructive; never alters strokes)
    searchDao.deleteForDocumentAndType(documentId, "HANDWRITING_$pageId")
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
  // endregion

  private fun queryDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
      }
    }.getOrNull()
  }
}
