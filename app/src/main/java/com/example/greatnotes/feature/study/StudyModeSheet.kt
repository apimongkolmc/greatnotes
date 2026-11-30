package com.example.greatnotes.feature.study

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.adaptive.LocalAdaptiveWindowProfile
import com.example.greatnotes.core.adaptive.adaptiveFocusableHighlight
import com.example.greatnotes.core.storage.FlashcardEntity
import com.example.greatnotes.core.storage.StudyDeckEntity
import com.example.greatnotes.core.study.Sm2Scheduler
import com.example.greatnotes.core.study.StudyRating

/**
 * Native Material 3 Expressive Study Mode modal sheet with SM-2 Spaced Repetition decks,
 * one-tap flashcard extraction from page notes, card authoring, and interactive flip review.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyModeSheet(
  documentId: String?,
  documentTitle: String,
  decks: List<StudyDeckEntity>,
  allCards: List<FlashcardEntity>,
  onCreateDeck: (title: String, linkToDoc: Boolean) -> Unit,
  onRenameDeck: (deckId: String, newTitle: String) -> Unit = { _, _ -> },
  onDeleteDeck: (String) -> Unit,
  onUpsertCard: (deckId: String, front: String, back: String, hint: String, existingId: String?) -> Unit,
  onDeleteCard: (String) -> Unit,
  onReviewCard: (FlashcardEntity, StudyRating) -> Unit,
  onImportFromCurrentPage: (deckId: String) -> Unit,
  onJumpToPage: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedDeckId by remember {
    mutableStateOf(
      decks.firstOrNull { it.documentId == documentId }?.id ?: decks.firstOrNull()?.id,
    )
  }
  LaunchedEffect(decks, documentId) {
    if (selectedDeckId == null || decks.none { it.id == selectedDeckId }) {
      selectedDeckId = decks.firstOrNull { it.documentId == documentId }?.id ?: decks.firstOrNull()?.id
    }
  }

  val activeDeck = decks.firstOrNull { it.id == selectedDeckId }
  val deckCards = remember(allCards, selectedDeckId) {
    allCards.filter { it.deckId == selectedDeckId }
  }
  val stats = remember(deckCards) { Sm2Scheduler.computeDeckStats(deckCards) }

  var inStudySession by remember { mutableStateOf(false) }
  var sessionQueue by remember { mutableStateOf<List<FlashcardEntity>>(emptyList()) }
  var sessionIndex by remember { mutableIntStateOf(0) }
  var isCardFlipped by remember { mutableStateOf(false) }
  var showHint by remember { mutableStateOf(false) }

  var showCreateDeckDialog by remember { mutableStateOf(false) }
  var newDeckTitle by remember { mutableStateOf("$documentTitle Study Deck") }
  var renamingDeck by remember { mutableStateOf<StudyDeckEntity?>(null) }
  var renameDeckTitle by remember { mutableStateOf("") }
  var showCardDialog by remember { mutableStateOf(false) }
  var editingCard by remember { mutableStateOf<FlashcardEntity?>(null) }
  var cardFront by remember { mutableStateOf("") }
  var cardBack by remember { mutableStateOf("") }
  var cardHint by remember { mutableStateOf("") }

  fun startSession(cardsToStudy: List<FlashcardEntity>) {
    if (cardsToStudy.isEmpty()) return
    sessionQueue = cardsToStudy
    sessionIndex = 0
    isCardFlipped = false
    showHint = false
    inStudySession = true
  }

  val windowProfile = LocalAdaptiveWindowProfile.current
  val maxCardListHeight = (windowProfile.heightDp * 0.36f).coerceIn(120f, 260f).dp

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .then(if (windowProfile.isCompactHeight || inStudySession) Modifier.verticalScroll(rememberScrollState()) else Modifier)
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (inStudySession) {
        StudySessionView(
          deckTitle = activeDeck?.title ?: "Study Session",
          queue = sessionQueue,
          currentIndex = sessionIndex,
          isFlipped = isCardFlipped,
          showHint = showHint,
          onBack = { inStudySession = false },
          onFlip = { isCardFlipped = !isCardFlipped },
          onToggleHint = { showHint = !showHint },
          onRate = { card, rating ->
            onReviewCard(card, rating)
            isCardFlipped = false
            showHint = false
            sessionIndex += 1
          },
          onRestart = {
            sessionIndex = 0
            isCardFlipped = false
            showHint = false
          },
        )
      } else {
        // Header
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Rounded.School, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
              text = "Study Flashcards",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
          }

          FilledTonalButton(
            onClick = {
              newDeckTitle = "$documentTitle Deck"
              showCreateDeckDialog = true
            },
            modifier = Modifier.testTag("study_new_deck_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(4.dp))
            Text("Deck")
          }
        }

        if (decks.isEmpty()) {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
          ) {
            Column(
              modifier = Modifier.padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                Icons.Rounded.School,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
              )
              Text(
                text = "Create your first flashcard deck",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "Practice active recall with offline SM-2 spaced repetition or auto-extract Q&A cards from your page notes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
              Button(
                onClick = {
                  onCreateDeck("$documentTitle Study Deck", documentId != null)
                },
                modifier = Modifier.testTag("study_quick_create_deck_button"),
              ) {
                Text("Create Deck for This Note")
              }
            }
          }
        } else {
          // Deck Selector Chips
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            decks.forEach { deck ->
              FilterChip(
                selected = deck.id == selectedDeckId,
                onClick = { selectedDeckId = deck.id },
                label = { Text(deck.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
              )
            }
          }

          // Active Deck Summary & Actions
          if (activeDeck != null) {
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(20.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = activeDeck.title,
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "${stats.dueCards} due • ${stats.masteredCards} mastered • ${stats.totalCards} total",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(
                    onClick = {
                      renamingDeck = activeDeck
                      renameDeckTitle = activeDeck.title
                    },
                    modifier = Modifier
                      .size(40.dp)
                      .testTag("study_rename_deck_button"),
                  ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Rename deck")
                  }
                  IconButton(
                    onClick = { onDeleteDeck(activeDeck.id) },
                    modifier = Modifier.size(40.dp),
                  ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete deck")
                  }
                }

                if (stats.totalCards > 0) {
                  val masteryRatio = stats.masteredCards.toFloat() / stats.totalCards.toFloat()
                  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Text(
                        text = "Mastery Progress",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      Text(
                        text = "${(masteryRatio * 100f).toInt()}% (${stats.masteredCards}/${stats.totalCards})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                      )
                    }
                    LinearProgressIndicator(
                      progress = { masteryRatio },
                      modifier = Modifier
                        .fillMaxWidth()
                        .testTag("study_mastery_progress"),
                    )
                  }
                }

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  val nowMs = System.currentTimeMillis()
                  val dueCards = deckCards.filter { it.nextReviewAtMs <= nowMs }
                  Button(
                    onClick = { startSession(if (dueCards.isNotEmpty()) dueCards else deckCards) },
                    enabled = deckCards.isNotEmpty(),
                    modifier = Modifier.weight(1f).testTag("study_start_session_button"),
                  ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(if (dueCards.isNotEmpty()) "Study Due (${dueCards.size})" else "Practice All")
                  }

                  FilledTonalButton(
                    onClick = {
                      editingCard = null
                      cardFront = ""
                      cardBack = ""
                      cardHint = ""
                      showCardDialog = true
                    },
                    modifier = Modifier.testTag("study_add_card_button"),
                  ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Card")
                  }
                }

                OutlinedButton(
                  onClick = { onImportFromCurrentPage(activeDeck.id) },
                  modifier = Modifier.fillMaxWidth().testTag("study_import_page_button"),
                ) {
                  Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.size(6.dp))
                  Text("Extract Cards from Current Page Notes")
                }
              }
            }

            // Cards List
            LazyColumn(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 100.dp, max = maxCardListHeight),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(deckCards, key = { it.id }) { card ->
                Surface(
                  modifier = Modifier.fillMaxWidth(),
                  shape = RoundedCornerShape(16.dp),
                  color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = card.front,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = card.back,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }

                    card.pageId?.let { pid ->
                      TextButton(onClick = { onJumpToPage(pid) }) {
                        Text("Page")
                      }
                    }
                    IconButton(
                      onClick = {
                        editingCard = card
                        cardFront = card.front
                        cardBack = card.back
                        cardHint = card.hint
                        showCardDialog = true
                      },
                      modifier = Modifier.size(40.dp),
                    ) {
                      Icon(Icons.Rounded.Edit, contentDescription = "Edit card")
                    }
                    IconButton(
                      onClick = { onDeleteCard(card.id) },
                      modifier = Modifier.size(40.dp),
                    ) {
                      Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete card")
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  if (showCreateDeckDialog) {
    AlertDialog(
      onDismissRequest = { showCreateDeckDialog = false },
      title = { Text("Create Study Deck") },
      text = {
        OutlinedTextField(
          value = newDeckTitle,
          onValueChange = { newDeckTitle = it },
          singleLine = true,
          label = { Text("Deck title") },
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            onCreateDeck(newDeckTitle, documentId != null)
            showCreateDeckDialog = false
          },
        ) { Text("Create") }
      },
      dismissButton = {
        TextButton(onClick = { showCreateDeckDialog = false }) { Text("Cancel") }
      },
    )
  }

  renamingDeck?.let { deckToRename ->
    AlertDialog(
      onDismissRequest = { renamingDeck = null },
      title = { Text("Rename Study Deck") },
      text = {
        OutlinedTextField(
          value = renameDeckTitle,
          onValueChange = { renameDeckTitle = it },
          singleLine = true,
          label = { Text("Deck title") },
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (renameDeckTitle.isNotBlank()) {
              onRenameDeck(deckToRename.id, renameDeckTitle)
              renamingDeck = null
            }
          },
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { renamingDeck = null }) { Text("Cancel") }
      },
    )
  }

  if (showCardDialog && activeDeck != null) {
    AlertDialog(
      onDismissRequest = { showCardDialog = false },
      title = { Text(if (editingCard == null) "New Flashcard" else "Edit Flashcard") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = cardFront,
            onValueChange = { cardFront = it },
            label = { Text("Front (Question / Term)") },
            minLines = 2,
          )
          OutlinedTextField(
            value = cardBack,
            onValueChange = { cardBack = it },
            label = { Text("Back (Answer / Definition)") },
            minLines = 2,
          )
          OutlinedTextField(
            value = cardHint,
            onValueChange = { cardHint = it },
            label = { Text("Optional hint") },
            singleLine = true,
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (cardFront.isNotBlank() && cardBack.isNotBlank()) {
              onUpsertCard(activeDeck.id, cardFront, cardBack, cardHint, editingCard?.id)
              showCardDialog = false
            }
          },
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { showCardDialog = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun StudySessionView(
  deckTitle: String,
  queue: List<FlashcardEntity>,
  currentIndex: Int,
  isFlipped: Boolean,
  showHint: Boolean,
  onBack: () -> Unit,
  onFlip: () -> Unit,
  onToggleHint: () -> Unit,
  onRate: (FlashcardEntity, StudyRating) -> Unit,
  onRestart: () -> Unit,
) {
  val windowProfile = LocalAdaptiveWindowProfile.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
      Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to decks")
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = deckTitle,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "${currentIndex.coerceAtMost(queue.size)} / ${queue.size} reviewed",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }

  LinearProgressIndicator(
    progress = { if (queue.isEmpty()) 1f else currentIndex.toFloat() / queue.size.toFloat() },
    modifier = Modifier.fillMaxWidth(),
  )

  val currentCard = queue.getOrNull(currentIndex)
  if (currentCard == null) {
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
    ) {
      Column(
        modifier = Modifier.padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          Icons.Rounded.CheckCircle,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(44.dp),
        )
        Text(
          text = "Session Complete!",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "Great job — SM-2 review intervals have been updated for all ${queue.size} cards.",
          style = MaterialTheme.typography.bodyMedium,
          textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedButton(onClick = onRestart) { Text("Review Again") }
          Button(onClick = onBack) { Text("Done") }
        }
      }
    }
    return
  }

  // Interactive Flip Flashcard
  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = if (windowProfile.isCompactHeight) 148.dp else 210.dp)
      .adaptiveFocusableHighlight(RoundedCornerShape(26.dp))
      .clickable { onFlip() }
      .testTag("study_flashcard_surface"),
    shape = RoundedCornerShape(26.dp),
    color = if (isFlipped) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    tonalElevation = 2.dp,
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .padding(24.dp),
      contentAlignment = Alignment.Center,
    ) {
      AnimatedContent(targetState = isFlipped, label = "card_flip") { flipped ->
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = if (flipped) "ANSWER" else "QUESTION",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = if (flipped) currentCard.back else currentCard.front,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
          )
          if (!flipped && showHint && currentCard.hint.isNotBlank()) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surface,
            ) {
              Text(
                text = "Hint: ${currentCard.hint}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              )
            }
          }
          Text(
            text = if (flipped) "Rate how well you remembered" else "Tap card to reveal answer",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }

  if (!isFlipped) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (currentCard.hint.isNotBlank()) {
        OutlinedButton(
          onClick = onToggleHint,
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.size(4.dp))
          Text(if (showHint) "Hide Hint" else "Show Hint")
        }
      }
      Button(
        onClick = onFlip,
        modifier = Modifier.weight(1.4f).testTag("study_reveal_answer_button"),
      ) {
        Text("Reveal Answer")
      }
    }
  } else {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      StudyRating.entries.forEach { rating ->
        val hint = remember(currentCard.id, rating) {
          Sm2Scheduler.formatIntervalHint(currentCard, rating)
        }
        val colors = when (rating) {
          StudyRating.AGAIN -> ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
          )
          StudyRating.HARD -> ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
          )
          StudyRating.GOOD -> ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
          )
          StudyRating.EASY -> ButtonDefaults.buttonColors()
        }
        Button(
          onClick = { onRate(currentCard, rating) },
          colors = colors,
          modifier = Modifier.weight(1f).testTag("study_rate_${rating.name.lowercase()}"),
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(rating.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Text(hint, style = MaterialTheme.typography.labelSmall)
          }
        }
      }
    }
  }
}
