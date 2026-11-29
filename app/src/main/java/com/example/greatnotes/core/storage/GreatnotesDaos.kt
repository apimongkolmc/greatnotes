package com.example.greatnotes.core.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
  @Query(
    """
    SELECT * FROM folders
    WHERE deletedAt IS NULL AND ((:parentId IS NULL AND parentId IS NULL) OR parentId = :parentId)
    ORDER BY sortOrder ASC, name COLLATE NOCASE ASC
    """,
  )
  fun observeFoldersInParent(parentId: String?): Flow<List<FolderEntity>>

  @Query("SELECT * FROM folders WHERE deletedAt IS NULL ORDER BY name COLLATE NOCASE ASC")
  fun observeAllActiveFolders(): Flow<List<FolderEntity>>

  @Query("SELECT * FROM folders WHERE deletedAt IS NULL AND isFavorite = 1 ORDER BY updatedAt DESC")
  fun observeFavoriteFolders(): Flow<List<FolderEntity>>

  @Query("SELECT * FROM folders WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
  fun observeTrashedFolders(): Flow<List<FolderEntity>>

  @Query("SELECT * FROM folders WHERE id = :folderId LIMIT 1")
  suspend fun getById(folderId: String): FolderEntity?

  @Query("SELECT * FROM folders")
  suspend fun getAllFolders(): List<FolderEntity>

  @Query("SELECT * FROM folders WHERE deletedAt IS NULL AND name LIKE '%' || :query || '%' ORDER BY name COLLATE NOCASE ASC")
  fun searchFolders(query: String): Flow<List<FolderEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(folder: FolderEntity)

  @Update
  suspend fun update(folder: FolderEntity)

  @Query("UPDATE folders SET parentId = :newParentId, updatedAt = :now WHERE parentId = :oldParentId AND deletedAt IS NULL")
  suspend fun reparentFolders(oldParentId: String, newParentId: String?, now: Long)

  @Query("UPDATE folders SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :folderId")
  suspend fun moveToTrash(folderId: String, deletedAt: Long)

  @Query("UPDATE folders SET deletedAt = NULL, updatedAt = :now WHERE id = :folderId")
  suspend fun restoreFromTrash(folderId: String, now: Long)

  @Query("DELETE FROM folders WHERE id = :folderId")
  suspend fun deletePermanently(folderId: String)

  @Query("DELETE FROM folders WHERE deletedAt IS NOT NULL")
  suspend fun emptyTrashedFolders()
}

@Dao
interface DocumentDao {
  @Query(
    """
    SELECT * FROM documents
    WHERE deletedAt IS NULL AND ((:folderId IS NULL AND folderId IS NULL) OR folderId = :folderId)
    ORDER BY updatedAt DESC
    """,
  )
  fun observeDocumentsInFolder(folderId: String?): Flow<List<DocumentEntity>>

  @Query("SELECT * FROM documents WHERE deletedAt IS NULL ORDER BY updatedAt DESC")
  fun observeAllActiveDocuments(): Flow<List<DocumentEntity>>

  @Query("SELECT * FROM documents WHERE deletedAt IS NULL AND isFavorite = 1 ORDER BY updatedAt DESC")
  fun observeFavoriteDocuments(): Flow<List<DocumentEntity>>

  @Query("SELECT * FROM documents WHERE deletedAt IS NULL ORDER BY lastOpenedAt DESC LIMIT 30")
  fun observeRecentDocuments(): Flow<List<DocumentEntity>>

  @Query("SELECT * FROM documents WHERE deletedAt IS NULL AND isShared = 1 ORDER BY updatedAt DESC")
  fun observeSharedDocuments(): Flow<List<DocumentEntity>>

  @Query("SELECT * FROM documents WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
  fun observeTrashedDocuments(): Flow<List<DocumentEntity>>

  @Query("SELECT * FROM documents WHERE id = :documentId LIMIT 1")
  fun observeById(documentId: String): Flow<DocumentEntity?>

  @Query("SELECT * FROM documents WHERE id = :documentId LIMIT 1")
  suspend fun getById(documentId: String): DocumentEntity?

  @Query("SELECT * FROM documents WHERE deletedAt IS NOT NULL")
  suspend fun getAllTrashed(): List<DocumentEntity>

  @Query("SELECT * FROM documents")
  suspend fun getAllDocuments(): List<DocumentEntity>

  @Query("UPDATE documents SET isShared = :shared, updatedAt = :now WHERE id = :documentId")
  suspend fun setShared(documentId: String, shared: Boolean, now: Long)

  @Query("SELECT * FROM documents WHERE folderId = :folderId AND deletedAt IS NULL")
  suspend fun getActiveInFolder(folderId: String): List<DocumentEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(document: DocumentEntity)

  @Update
  suspend fun update(document: DocumentEntity)

  @Query("UPDATE documents SET folderId = :newFolderId, updatedAt = :now WHERE folderId = :oldFolderId AND deletedAt IS NULL")
  suspend fun reparentDocuments(oldFolderId: String, newFolderId: String?, now: Long)

  @Query("UPDATE documents SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE folderId = :folderId AND deletedAt IS NULL")
  suspend fun trashDocumentsInFolder(folderId: String, deletedAt: Long)

  @Query("UPDATE documents SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :documentId")
  suspend fun moveToTrash(documentId: String, deletedAt: Long)

  @Query("UPDATE documents SET deletedAt = NULL, updatedAt = :now WHERE id = :documentId")
  suspend fun restoreFromTrash(documentId: String, now: Long)

  @Query("UPDATE documents SET lastOpenedAt = :now WHERE id = :documentId")
  suspend fun markOpened(documentId: String, now: Long)

  @Query("UPDATE documents SET updatedAt = :now, revision = revision + 1, pageCount = :pageCount WHERE id = :documentId")
  suspend fun touchDocument(documentId: String, pageCount: Int, now: Long)

  @Query("DELETE FROM documents WHERE id = :documentId")
  suspend fun deletePermanently(documentId: String)

  @Query("DELETE FROM documents WHERE deletedAt IS NOT NULL")
  suspend fun emptyTrashedDocuments()
}

@Dao
interface PageDao {
  @Query("SELECT * FROM pages WHERE documentId = :documentId ORDER BY pageIndex ASC")
  fun observePagesForDocument(documentId: String): Flow<List<PageEntity>>

  @Query("SELECT * FROM pages WHERE documentId = :documentId ORDER BY pageIndex ASC")
  suspend fun getPagesForDocument(documentId: String): List<PageEntity>

  @Query("SELECT * FROM pages WHERE id = :pageId LIMIT 1")
  suspend fun getById(pageId: String): PageEntity?

  @Query("SELECT * FROM pages ORDER BY documentId ASC, pageIndex ASC")
  suspend fun getAllPages(): List<PageEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(page: PageEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(pages: List<PageEntity>)

  @Query("UPDATE pages SET updatedAt = :now, contentVersion = contentVersion + 1 WHERE id = :pageId")
  suspend fun markSaved(pageId: String, now: Long)

  @Query("UPDATE pages SET isBookmarked = :bookmarked WHERE id = :pageId")
  suspend fun setBookmarked(pageId: String, bookmarked: Boolean)

  @Query("DELETE FROM pages WHERE id = :pageId")
  suspend fun deletePage(pageId: String)
}

@Dao
interface OutlineDao {
  @Query("SELECT * FROM outline_items WHERE documentId = :documentId ORDER BY sortOrder ASC")
  fun observeOutline(documentId: String): Flow<List<OutlineItemEntity>>

  @Query("SELECT * FROM outline_items WHERE documentId = :documentId ORDER BY sortOrder ASC")
  suspend fun getOutline(documentId: String): List<OutlineItemEntity>

  @Query("SELECT * FROM outline_items ORDER BY sortOrder ASC")
  suspend fun getAllOutlines(): List<OutlineItemEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(item: OutlineItemEntity)

  @Query("UPDATE outline_items SET title = :title WHERE id = :itemId")
  suspend fun rename(itemId: String, title: String)

  @Query("DELETE FROM outline_items WHERE id = :itemId")
  suspend fun deleteById(itemId: String)

  @Query("DELETE FROM outline_items WHERE pageId = :pageId")
  suspend fun deleteForPage(pageId: String)
}

@Dao
interface TemplateDao {
  @Query("SELECT * FROM templates ORDER BY isBuiltIn DESC, name COLLATE NOCASE ASC")
  fun observeAllTemplates(): Flow<List<TemplateEntity>>

  @Query("SELECT * FROM templates WHERE id = :templateId LIMIT 1")
  suspend fun getById(templateId: String): TemplateEntity?

  @Query("SELECT * FROM templates WHERE isBuiltIn = 0")
  suspend fun getAllCustomTemplates(): List<TemplateEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(templates: List<TemplateEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(template: TemplateEntity)

  @Query("DELETE FROM templates WHERE id = :templateId AND isBuiltIn = 0")
  suspend fun deleteCustomTemplate(templateId: String)
}

@Dao
interface ElementDao {
  @Query("SELECT * FROM element_collections ORDER BY isBuiltIn DESC, sortOrder ASC, name COLLATE NOCASE ASC")
  fun observeCollections(): Flow<List<ElementCollectionEntity>>

  @Query("SELECT * FROM element_items WHERE collectionId = :collectionId ORDER BY createdAt DESC")
  fun observeItemsInCollection(collectionId: String): Flow<List<ElementItemEntity>>

  @Query("SELECT * FROM element_items ORDER BY createdAt DESC")
  fun observeAllItems(): Flow<List<ElementItemEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCollection(collection: ElementCollectionEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertItem(item: ElementItemEntity)

  @Query("DELETE FROM element_collections WHERE id = :collectionId AND isBuiltIn = 0")
  suspend fun deleteCollection(collectionId: String)

  @Query("DELETE FROM element_items WHERE id = :itemId AND isBuiltIn = 0")
  suspend fun deleteItem(itemId: String)
}

data class SearchHitRow(
  val documentId: String,
  val pageId: String,
  val sourceType: String,
  val content: String,
)

@Dao
interface SearchDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertEntry(entry: DocumentSearchFts)

  @Query("DELETE FROM document_search_fts WHERE documentId = :documentId AND sourceType = :sourceType")
  suspend fun deleteForDocumentAndType(documentId: String, sourceType: String)

  @Query("DELETE FROM document_search_fts WHERE documentId = :documentId")
  suspend fun deleteAllForDocument(documentId: String)

  @Query(
    """
    SELECT documentId, pageId, sourceType, content
    FROM document_search_fts
    WHERE document_search_fts MATCH :ftsQuery
    LIMIT 100
    """,
  )
  suspend fun searchFts(ftsQuery: String): List<SearchHitRow>

  @Query(
    """
    SELECT documentId, pageId, sourceType, content
    FROM document_search_fts
    WHERE content LIKE '%' || :plainQuery || '%'
    LIMIT 100
    """,
  )
  suspend fun searchLike(plainQuery: String): List<SearchHitRow>
}

@Dao
interface AudioDao {
  @Query("SELECT * FROM audio_recordings WHERE documentId = :documentId ORDER BY createdAt DESC")
  fun observeForDocument(documentId: String): Flow<List<AudioRecordingEntity>>

  @Query("SELECT * FROM audio_recordings WHERE id = :recordingId LIMIT 1")
  suspend fun getById(recordingId: String): AudioRecordingEntity?

  @Query("SELECT * FROM audio_recordings")
  suspend fun getAllRecordings(): List<AudioRecordingEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(recording: AudioRecordingEntity)

  @Query("UPDATE audio_recordings SET title = :title WHERE id = :recordingId")
  suspend fun rename(recordingId: String, title: String)

  @Query("UPDATE audio_recordings SET bookmarksJson = :bookmarksJson WHERE id = :recordingId")
  suspend fun updateBookmarks(recordingId: String, bookmarksJson: String)

  @Query("DELETE FROM audio_recordings WHERE id = :recordingId")
  suspend fun deleteById(recordingId: String)
}

@Dao
interface StudyDao {
  @Query("SELECT * FROM study_decks ORDER BY updatedAt DESC")
  fun observeAllDecks(): Flow<List<StudyDeckEntity>>

  @Query("SELECT * FROM study_decks WHERE documentId = :documentId ORDER BY updatedAt DESC")
  fun observeDecksForDocument(documentId: String): Flow<List<StudyDeckEntity>>

  @Query("SELECT * FROM flashcards WHERE deckId = :deckId ORDER BY createdAt ASC")
  fun observeCardsInDeck(deckId: String): Flow<List<FlashcardEntity>>

  @Query("SELECT * FROM flashcards ORDER BY nextReviewAtMs ASC, createdAt ASC")
  fun observeAllCards(): Flow<List<FlashcardEntity>>

  @Query("SELECT * FROM flashcards WHERE deckId = :deckId ORDER BY nextReviewAtMs ASC, createdAt ASC")
  suspend fun getCardsInDeck(deckId: String): List<FlashcardEntity>

  @Query("SELECT * FROM study_decks")
  suspend fun getAllDecks(): List<StudyDeckEntity>

  @Query("SELECT * FROM flashcards")
  suspend fun getAllCards(): List<FlashcardEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDeck(deck: StudyDeckEntity)

  @Query("UPDATE study_decks SET title = :title, updatedAt = :now WHERE id = :deckId")
  suspend fun renameDeck(deckId: String, title: String, now: Long)

  @Query("UPDATE study_decks SET updatedAt = :now WHERE id = :deckId")
  suspend fun touchDeck(deckId: String, now: Long)

  @Query("DELETE FROM study_decks WHERE id = :deckId")
  suspend fun deleteDeck(deckId: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCard(card: FlashcardEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCards(cards: List<FlashcardEntity>)

  @Query("DELETE FROM flashcards WHERE id = :cardId")
  suspend fun deleteCard(cardId: String)
}
