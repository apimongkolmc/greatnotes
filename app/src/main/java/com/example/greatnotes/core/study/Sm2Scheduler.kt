package com.example.greatnotes.core.study

import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.storage.FlashcardEntity
import kotlin.math.max
import kotlin.math.roundToInt

enum class StudyRating(val label: String, val quality: Int) {
  AGAIN("Again", 1),
  HARD("Hard", 3),
  GOOD("Good", 4),
  EASY("Easy", 5),
}

data class Sm2ScheduleResult(
  val repetition: Int,
  val intervalDays: Int,
  val easeFactor: Float,
  val nextReviewAtMs: Long,
)

data class DeckProgressStats(
  val totalCards: Int,
  val dueCards: Int,
  val masteredCards: Int,
  val newCards: Int,
)

data class ExtractedFlashcardDraft(
  val front: String,
  val back: String,
)

/**
 * Pure-Kotlin SM-2 spaced repetition scheduler for Greatnotes Study Mode.
 */
object Sm2Scheduler {
  private const val MIN_EASE_FACTOR = 1.3f
  private const val MILLIS_PER_DAY = 86_400_000L

  fun scheduleReview(
    repetition: Int,
    intervalDays: Int,
    easeFactor: Float,
    rating: StudyRating,
    nowMs: Long = System.currentTimeMillis(),
  ): Sm2ScheduleResult {
    val q = rating.quality
    val clampedEase = easeFactor.coerceAtLeast(MIN_EASE_FACTOR)

    // Standard SM-2 ease factor update
    val efDelta = 0.1f - (5 - q) * (0.08f + (5 - q) * 0.02f)
    val nextEase = max(MIN_EASE_FACTOR, clampedEase + efDelta)

    if (rating == StudyRating.AGAIN) {
      // Lapse: reset repetitions, schedule for immediate/next-session review (10 minutes)
      return Sm2ScheduleResult(
        repetition = 0,
        intervalDays = 0,
        easeFactor = nextEase,
        nextReviewAtMs = nowMs + 10 * 60_000L,
      )
    }

    val nextRep = repetition + 1
    val baseInterval = when {
      nextRep == 1 -> if (rating == StudyRating.EASY) 4 else 1
      nextRep == 2 -> when (rating) {
        StudyRating.HARD -> 4
        StudyRating.GOOD -> 6
        StudyRating.EASY -> 8
        StudyRating.AGAIN -> 0
      }
      else -> {
        val prev = intervalDays.coerceAtLeast(1)
        val raw = (prev * nextEase).roundToInt().coerceAtLeast(prev + 1)
        when (rating) {
          StudyRating.HARD -> max(prev + 1, (raw * 0.8f).roundToInt())
          StudyRating.GOOD -> raw
          StudyRating.EASY -> max(raw + 1, (raw * 1.3f).roundToInt())
          StudyRating.AGAIN -> 0
        }
      }
    }

    return Sm2ScheduleResult(
      repetition = nextRep,
      intervalDays = baseInterval,
      easeFactor = nextEase,
      nextReviewAtMs = nowMs + baseInterval * MILLIS_PER_DAY,
    )
  }

  fun formatIntervalHint(
    card: FlashcardEntity,
    rating: StudyRating,
    nowMs: Long = System.currentTimeMillis(),
  ): String {
    val preview = scheduleReview(card.repetition, card.intervalDays, card.easeFactor, rating, nowMs)
    return when {
      preview.intervalDays <= 0 -> "10m"
      preview.intervalDays == 1 -> "1d"
      preview.intervalDays < 30 -> "${preview.intervalDays}d"
      else -> "${(preview.intervalDays / 30f).roundToInt().coerceAtLeast(1)}mo"
    }
  }

  fun computeDeckStats(
    cards: List<FlashcardEntity>,
    nowMs: Long = System.currentTimeMillis(),
  ): DeckProgressStats {
    val due = cards.count { it.nextReviewAtMs <= nowMs }
    val mastered = cards.count { it.repetition >= 3 && it.intervalDays >= 7 }
    val fresh = cards.count { it.lastReviewedAtMs == null }
    return DeckProgressStats(
      totalCards = cards.size,
      dueCards = due,
      masteredCards = mastered,
      newCards = fresh,
    )
  }

  /**
   * Extracts flashcard front/back pairs from page text boxes and typed blocks using common note patterns:
   * - "Q: ... / A: ..." pairs
   * - "Term: Definition" or "Term - Definition" or "Term => Definition" lines
   */
  fun extractFromPageContent(payload: PageContentPayload): List<ExtractedFlashcardDraft> {
    val lines = mutableListOf<String>()
    payload.textBoxes.forEach { box ->
      box.text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { lines.add(it) }
    }
    payload.typedBlocks.forEach { block ->
      block.text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { lines.add(it) }
    }
    if (lines.isEmpty() && payload.plainTextBody.isNotBlank()) {
      payload.plainTextBody.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { lines.add(it) }
    }

    val results = mutableListOf<ExtractedFlashcardDraft>()
    var i = 0
    while (i < lines.size) {
      val line = lines[i]
      // Pattern 1: "Q: ..." followed by "A: ..."
      if (line.startsWith("Q:", ignoreCase = true) && i + 1 < lines.size && lines[i + 1].startsWith("A:", ignoreCase = true)) {
        val front = line.substring(2).trim()
        val back = lines[i + 1].substring(2).trim()
        if (front.isNotEmpty() && back.isNotEmpty()) {
          results.add(ExtractedFlashcardDraft(front, back))
        }
        i += 2
        continue
      }
      // Pattern 2: "Term => Definition", "Term : Definition", or "Term - Definition"
      val separator = listOf("=>", " -> ", " — ", " - ", ": ").firstOrNull { line.contains(it) }
      if (separator != null) {
        val idx = line.indexOf(separator)
        val front = line.substring(0, idx).trim().trimStart('-', '*', '•', ' ')
        val back = line.substring(idx + separator.length).trim()
        if (front.length >= 2 && back.length >= 2) {
          results.add(ExtractedFlashcardDraft(front, back))
        }
      }
      i++
    }
    return results.distinctBy { it.front.lowercase() }
  }
}
