package com.example.greatnotes.core.study

import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.storage.FlashcardEntity
import com.example.greatnotes.core.storage.GreatnotesDatabase
import com.example.greatnotes.core.storage.StudyDeckEntity
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Local-first Room repository for Study Mode decks and SM-2 spaced repetition flashcards.
 */
class StudyRepository(
  database: GreatnotesDatabase,
) {
  private val studyDao = database.studyDao()

  fun observeAllDecks(): Flow<List<StudyDeckEntity>> = studyDao.observeAllDecks()

  fun observeDecksForDocument(documentId: String): Flow<List<StudyDeckEntity>> =
    studyDao.observeDecksForDocument(documentId)

  fun observeAllCards(): Flow<List<FlashcardEntity>> = studyDao.observeAllCards()

  fun observeCardsInDeck(deckId: String): Flow<List<FlashcardEntity>> =
    studyDao.observeCardsInDeck(deckId)

  suspend fun createDeck(
    title: String,
    documentId: String? = null,
    description: String = "",
  ): StudyDeckEntity = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    val deck = StudyDeckEntity(
      id = UUID.randomUUID().toString(),
      documentId = documentId,
      title = title.trim().ifEmpty { "Study Deck" },
      description = description.trim(),
      createdAt = now,
      updatedAt = now,
    )
    studyDao.upsertDeck(deck)
    deck
  }

  suspend fun renameDeck(deckId: String, newTitle: String) = withContext(Dispatchers.IO) {
    val clean = newTitle.trim()
    if (clean.isNotEmpty()) {
      studyDao.renameDeck(deckId, clean, System.currentTimeMillis())
    }
  }

  suspend fun deleteDeck(deckId: String) = withContext(Dispatchers.IO) {
    studyDao.deleteDeck(deckId)
  }

  suspend fun upsertCard(
    deckId: String,
    front: String,
    back: String,
    hint: String = "",
    pageId: String? = null,
    existingId: String? = null,
  ): FlashcardEntity = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    val existing = existingId?.let { id ->
      studyDao.getCardsInDeck(deckId).firstOrNull { it.id == id }
    }
    val card = if (existing != null) {
      existing.copy(
        front = front.trim(),
        back = back.trim(),
        hint = hint.trim(),
        pageId = pageId ?: existing.pageId,
      )
    } else {
      FlashcardEntity(
        id = UUID.randomUUID().toString(),
        deckId = deckId,
        pageId = pageId,
        front = front.trim(),
        back = back.trim(),
        hint = hint.trim(),
        nextReviewAtMs = now,
        createdAt = now,
      )
    }
    studyDao.upsertCard(card)
    studyDao.touchDeck(deckId, now)
    card
  }

  suspend fun deleteCard(cardId: String) = withContext(Dispatchers.IO) {
    studyDao.deleteCard(cardId)
  }

  suspend fun recordReview(
    card: FlashcardEntity,
    rating: StudyRating,
    nowMs: Long = System.currentTimeMillis(),
  ): FlashcardEntity = withContext(Dispatchers.IO) {
    val scheduled = Sm2Scheduler.scheduleReview(
      repetition = card.repetition,
      intervalDays = card.intervalDays,
      easeFactor = card.easeFactor,
      rating = rating,
      nowMs = nowMs,
    )
    val updated = card.copy(
      repetition = scheduled.repetition,
      intervalDays = scheduled.intervalDays,
      easeFactor = scheduled.easeFactor,
      nextReviewAtMs = scheduled.nextReviewAtMs,
      lastReviewedAtMs = nowMs,
    )
    studyDao.upsertCard(updated)
    studyDao.touchDeck(card.deckId, nowMs)
    updated
  }

  suspend fun importCardsFromPage(
    deckId: String,
    pageId: String,
    payload: PageContentPayload,
  ): Int = withContext(Dispatchers.IO) {
    val drafts = Sm2Scheduler.extractFromPageContent(payload)
    if (drafts.isEmpty()) return@withContext 0
    val existingFronts = studyDao.getCardsInDeck(deckId).map { it.front.trim().lowercase() }.toSet()
    val now = System.currentTimeMillis()
    val newCards = drafts
      .filter { it.front.trim().lowercase() !in existingFronts }
      .map { draft ->
        FlashcardEntity(
          id = UUID.randomUUID().toString(),
          deckId = deckId,
          pageId = pageId,
          front = draft.front,
          back = draft.back,
          nextReviewAtMs = now,
          createdAt = now,
        )
      }
    if (newCards.isNotEmpty()) {
      studyDao.upsertCards(newCards)
      studyDao.touchDeck(deckId, now)
    }
    newCards.size
  }
}
