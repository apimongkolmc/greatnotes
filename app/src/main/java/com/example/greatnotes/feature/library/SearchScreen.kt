package com.example.greatnotes.feature.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.designsystem.ExpressiveEmptyStateCard

@Composable
fun SearchScreen(
  uiState: LibraryUiState,
  onQueryChange: (String) -> Unit,
  onOpenFolder: (String) -> Unit,
  onOpenDocument: (documentId: String, pageId: String?) -> Unit,
  onNavigateBack: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 20.dp, vertical = 14.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      IconButton(
        onClick = onNavigateBack,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("search_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = "Back to Home",
        )
      }
      Text(
        text = "Search Library",
        style = MaterialTheme.typography.headlineMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.height(12.dp))

    OutlinedTextField(
      value = uiState.searchQuery,
      onValueChange = onQueryChange,
      placeholder = { Text("Search titles, folders, notes, and handwriting…") },
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
      trailingIcon = {
        if (uiState.searchQuery.isNotEmpty()) {
          IconButton(onClick = { onQueryChange("") }) {
            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
          }
        }
      },
      singleLine = true,
      shape = CircleShape,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("global_search_input"),
    )

    Spacer(modifier = Modifier.height(16.dp))

    if (uiState.searchQuery.isBlank()) {
      ExpressiveEmptyStateCard(
        icon = Icons.Rounded.Search,
        title = "Instant offline search",
        subtitle = "Matches folder names, notebook titles, outline headings, typed text, and offline-indexed handwriting locally via SQLite FTS4.",
      )
    } else if (uiState.searchMatchingFolders.isEmpty() && uiState.searchMatchingDocs.isEmpty()) {
      ExpressiveEmptyStateCard(
        icon = Icons.Rounded.Search,
        title = "No results for \"${uiState.searchQuery}\"",
        subtitle = "Try a different notebook title, text keyword, or folder name.",
      )
    } else {
      LazyColumn(
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (uiState.searchMatchingFolders.isNotEmpty()) {
          item {
            Text(
              text = "Matching Folders",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          items(uiState.searchMatchingFolders, key = { "sf_${it.id}" }) { folder ->
            Surface(
              modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable { onOpenFolder(folder.id) },
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
              Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color(folder.colorArgb))
                Text(folder.name, style = MaterialTheme.typography.titleMedium)
              }
            }
          }
        }

        if (uiState.searchMatchingDocs.isNotEmpty()) {
          item {
            Text(
              text = "Matching Notes",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(top = 6.dp),
            )
          }
          items(uiState.searchMatchingDocs, key = { "sd_${it.id}" }) { doc ->
            val contentHit = uiState.searchHits.firstOrNull { hit ->
              hit.documentId == doc.id && hit.sourceType != "TITLE" && hit.content.isNotBlank()
            }
            val matchedPageId = contentHit?.pageId?.takeIf { it.isNotBlank() }

            Surface(
              modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable { onOpenDocument(doc.id, matchedPageId) },
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.surfaceContainerLowest,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
              Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Icon(
                  Icons.Rounded.AutoStories,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(24.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  val highlightBg = MaterialTheme.colorScheme.primaryContainer
                  val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
                  Text(
                    text = highlightQueryMatches(doc.title, uiState.searchQuery, highlightBg, highlightFg),
                    style = MaterialTheme.typography.titleMedium,
                  )
                  Text(
                    "${doc.documentType.displayName} • ${doc.pageCount} pages",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (contentHit != null) {
                    val snippet = contentHit.content.trim().replace(Regex("\\s+"), " ")
                    val sourceLabel = when {
                      contentHit.sourceType == "OUTLINE" -> "Outline"
                      contentHit.sourceType.startsWith("HANDWRITING_") -> "Handwriting"
                      contentHit.sourceType.startsWith("TEXTBOX_") || contentHit.sourceType == "TEXT_BOX" -> "Notes"
                      else -> "Match"
                    }
                    Text(
                      text = highlightQueryMatches("$sourceLabel: $snippet", uiState.searchQuery, highlightBg, highlightFg),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.primary,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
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

private fun highlightQueryMatches(
  text: String,
  query: String,
  highlightBg: Color,
  highlightFg: Color,
): AnnotatedString {
  val needle = query.trim()
  if (needle.isEmpty()) return AnnotatedString(text)
  return buildAnnotatedString {
    append(text)
    var searchIndex = 0
    while (searchIndex < text.length) {
      val idx = text.indexOf(needle, startIndex = searchIndex, ignoreCase = true)
      if (idx < 0) break
      addStyle(
        style = SpanStyle(
          background = highlightBg,
          color = highlightFg,
          fontWeight = FontWeight.SemiBold,
        ),
        start = idx,
        end = idx + needle.length,
      )
      searchIndex = idx + needle.length
    }
  }
}
