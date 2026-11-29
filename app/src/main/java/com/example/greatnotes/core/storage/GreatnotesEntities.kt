package com.example.greatnotes.core.storage

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.PageOrientation
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.model.SyncState
import com.example.ui.theme.GreatnotesPaperColors

@Entity(
  tableName = "folders",
  indices = [Index("parentId"), Index("deletedAt")],
)
data class FolderEntity(
  @PrimaryKey val id: String,
  val parentId: String? = null,
  val name: String,
  val colorArgb: Long = 0xFF2563EBL,
  val iconName: String = "folder",
  val isFavorite: Boolean = false,
  val sortOrder: Int = 0,
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
  val deletedAt: Long? = null,
)

@Entity(
  tableName = "documents",
  indices = [Index("folderId"), Index("deletedAt"), Index("lastOpenedAt")],
)
data class DocumentEntity(
  @PrimaryKey val id: String,
  val folderId: String? = null,
  val title: String,
  val type: String = DocumentType.NOTEBOOK.name,
  val coverId: String = "cobalt",
  val defaultTemplateId: String = PaperTemplateType.RULED.id,
  val defaultPaperColorArgb: Long = GreatnotesPaperColors.WARM_IVORY,
  val defaultPageSize: String = PaperSize.A4.name,
  val defaultOrientation: String = PageOrientation.PORTRAIT.name,
  val customWidthPt: Float? = null,
  val customHeightPt: Float? = null,
  val sourcePdfRelativePath: String? = null,
  val isFavorite: Boolean = false,
  val isReadOnly: Boolean = false,
  val isShared: Boolean = false,
  val sortOrder: Int = 0,
  val revision: Long = 1L,
  val syncState: String = SyncState.LOCAL_ONLY.name,
  val pageCount: Int = 1,
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
  val lastOpenedAt: Long = System.currentTimeMillis(),
  val deletedAt: Long? = null,
) {
  val documentType: DocumentType
    get() = runCatching { DocumentType.valueOf(type) }.getOrDefault(DocumentType.NOTEBOOK)

  val paperSizeEnum: PaperSize
    get() = runCatching { PaperSize.valueOf(defaultPageSize) }.getOrDefault(PaperSize.A4)

  val orientationEnum: PageOrientation
    get() = runCatching { PageOrientation.valueOf(defaultOrientation) }.getOrDefault(PageOrientation.PORTRAIT)
}

@Entity(
  tableName = "pages",
  foreignKeys = [
    ForeignKey(
      entity = DocumentEntity::class,
      parentColumns = ["id"],
      childColumns = ["documentId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index("documentId"), Index(value = ["documentId", "pageIndex"])],
)
data class PageEntity(
  @PrimaryKey val id: String,
  val documentId: String,
  val pageIndex: Int,
  val widthPt: Float,
  val heightPt: Float,
  val rotationDeg: Int = 0,
  val templateId: String = PaperTemplateType.RULED.id,
  val paperColorArgb: Long = GreatnotesPaperColors.WARM_IVORY,
  val pdfSourcePageIndex: Int? = null,
  val isBookmarked: Boolean = false,
  val contentFilePath: String,
  val thumbnailPath: String? = null,
  val contentVersion: Long = 1L,
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "outline_items",
  foreignKeys = [
    ForeignKey(
      entity = DocumentEntity::class,
      parentColumns = ["id"],
      childColumns = ["documentId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index("documentId"), Index("pageId")],
)
data class OutlineItemEntity(
  @PrimaryKey val id: String,
  val documentId: String,
  val parentOutlineId: String? = null,
  val pageId: String? = null,
  val title: String,
  val sortOrder: Int = 0,
)

@Entity(tableName = "templates")
data class TemplateEntity(
  @PrimaryKey val id: String,
  val name: String,
  val category: String,
  val isBuiltIn: Boolean = true,
  val filePath: String? = null,
  val mimeType: String? = null,
  val widthPt: Float = PaperSize.A4.portraitWidthPt,
  val heightPt: Float = PaperSize.A4.portraitHeightPt,
  val createdAt: Long = System.currentTimeMillis(),
)

@Fts4
@Entity(tableName = "document_search_fts")
data class DocumentSearchFts(
  val documentId: String,
  val pageId: String,
  val sourceType: String,
  val content: String,
)

@Entity(tableName = "element_collections")
data class ElementCollectionEntity(
  @PrimaryKey val id: String,
  val name: String,
  val isBuiltIn: Boolean = false,
  val sortOrder: Int = 0,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "element_items",
  foreignKeys = [
    ForeignKey(
      entity = ElementCollectionEntity::class,
      parentColumns = ["id"],
      childColumns = ["collectionId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index("collectionId")],
)
data class ElementItemEntity(
  @PrimaryKey val id: String,
  val collectionId: String,
  val name: String,
  val payloadFilePath: String,
  val isBuiltIn: Boolean = false,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "audio_recordings",
  foreignKeys = [
    ForeignKey(
      entity = DocumentEntity::class,
      parentColumns = ["id"],
      childColumns = ["documentId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index("documentId"), Index("createdAt")],
)
data class AudioRecordingEntity(
  @PrimaryKey val id: String,
  val documentId: String,
  val pageId: String? = null,
  val title: String,
  val relativeFilePath: String,
  val durationMs: Long = 0L,
  val bookmarksJson: String = "[]",
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "study_decks",
  foreignKeys = [
    ForeignKey(
      entity = DocumentEntity::class,
      parentColumns = ["id"],
      childColumns = ["documentId"],
      onDelete = ForeignKey.SET_NULL,
    ),
  ],
  indices = [Index("documentId"), Index("updatedAt")],
)
data class StudyDeckEntity(
  @PrimaryKey val id: String,
  val documentId: String? = null,
  val title: String,
  val description: String = "",
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "flashcards",
  foreignKeys = [
    ForeignKey(
      entity = StudyDeckEntity::class,
      parentColumns = ["id"],
      childColumns = ["deckId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index("deckId"), Index("nextReviewAtMs")],
)
data class FlashcardEntity(
  @PrimaryKey val id: String,
  val deckId: String,
  val pageId: String? = null,
  val front: String,
  val back: String,
  val hint: String = "",
  val repetition: Int = 0,
  val intervalDays: Int = 0,
  val easeFactor: Float = 2.5f,
  val nextReviewAtMs: Long = 0L,
  val lastReviewedAtMs: Long? = null,
  val createdAt: Long = System.currentTimeMillis(),
)

