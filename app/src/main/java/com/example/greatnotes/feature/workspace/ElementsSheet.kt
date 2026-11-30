package com.example.greatnotes.feature.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.adaptive.LocalAdaptiveWindowProfile
import com.example.greatnotes.core.adaptive.adaptiveFocusableHighlight
import com.example.greatnotes.core.designsystem.ExpressiveMorphingChip
import com.example.greatnotes.core.storage.ElementCollectionEntity
import com.example.greatnotes.core.storage.ElementItemEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ElementsSheet(
  collections: List<ElementCollectionEntity>,
  items: List<ElementItemEntity>,
  hasActiveSelection: Boolean,
  onDismiss: () -> Unit,
  onStampElement: (ElementItemEntity) -> Unit,
  onDeleteElement: (ElementItemEntity) -> Unit,
  onCreateCollection: (String) -> Unit,
  onSaveSelectionAsElement: (collectionId: String, name: String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var selectedCollectionId by remember(collections) {
    mutableStateOf(collections.firstOrNull()?.id)
  }
  var showCreateCollectionDialog by remember { mutableStateOf(false) }
  var showSaveSelectionDialog by remember { mutableStateOf(false) }

  val windowProfile = LocalAdaptiveWindowProfile.current
  val maxGridHeight = (windowProfile.heightDp * 0.48f).coerceIn(136f, 380f).dp
  val filteredItems = remember(items, selectedCollectionId) {
    if (selectedCollectionId == null) items else items.filter { it.collectionId == selectedCollectionId }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            Icons.Rounded.AutoAwesomeMosaic,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Text("Elements & Stickers", style = MaterialTheme.typography.titleLarge)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          if (hasActiveSelection && collections.isNotEmpty()) {
            ExpressiveMorphingChip(
              label = "Save Selection",
              selected = true,
              icon = Icons.Rounded.BookmarkAdd,
              onClick = { showSaveSelectionDialog = true },
              modifier = Modifier.testTag("elements_save_selection_chip"),
            )
          }
          IconButton(
            onClick = { showCreateCollectionDialog = true },
            modifier = Modifier.testTag("elements_new_collection_btn"),
          ) {
            Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New element collection")
          }
        }
      }

      // Collection Tabs
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        collections.forEach { col ->
          ExpressiveMorphingChip(
            label = col.name,
            selected = selectedCollectionId == col.id,
            onClick = { selectedCollectionId = col.id },
            modifier = Modifier.testTag("element_col_${col.id}"),
          )
        }
      }

      if (filteredItems.isEmpty()) {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text("No elements in this collection yet", style = MaterialTheme.typography.titleSmall)
            Text(
              text = "Use Lasso to select handwriting, shapes, text boxes, or images, then tap Save Selection to reuse them anytime.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        LazyVerticalGrid(
          columns = GridCells.Adaptive(minSize = 148.dp),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp, max = maxGridHeight),
          contentPadding = PaddingValues(vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(filteredItems, key = { it.id }) { item ->
            ElementItemCard(
              item = item,
              onStamp = {
                onStampElement(item)
                onDismiss()
              },
              onDelete = if (!item.isBuiltIn) {
                { onDeleteElement(item) }
              } else null,
            )
          }
        }
      }
    }
  }

  if (showCreateCollectionDialog) {
    CreateElementCollectionDialog(
      onDismiss = { showCreateCollectionDialog = false },
      onCreate = { name ->
        onCreateCollection(name)
        showCreateCollectionDialog = false
      },
    )
  }

  if (showSaveSelectionDialog && collections.isNotEmpty()) {
    SaveSelectionAsElementDialog(
      collections = collections,
      initialCollectionId = selectedCollectionId ?: collections.first().id,
      onDismiss = { showSaveSelectionDialog = false },
      onSave = { colId, name ->
        onSaveSelectionAsElement(colId, name)
        showSaveSelectionDialog = false
      },
    )
  }
}

@Composable
private fun ElementItemCard(
  item: ElementItemEntity,
  onStamp: () -> Unit,
  onDelete: (() -> Unit)?,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    modifier = Modifier
      .fillMaxWidth()
      .adaptiveFocusableHighlight(RoundedCornerShape(20.dp))
      .clip(RoundedCornerShape(20.dp))
      .clickable(onClick = onStamp)
      .testTag("element_item_${item.id}"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
        ) {
          Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              Icons.Rounded.Add,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(16.dp),
            )
          }
        }
        if (onDelete != null) {
          IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
            Icon(
              Icons.Rounded.DeleteOutline,
              contentDescription = "Remove element ${item.name}",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
      Text(
        text = item.name,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = if (item.isBuiltIn) "Built-in • Tap to insert" else "Saved • Tap to insert",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun CreateElementCollectionDialog(
  onDismiss: () -> Unit,
  onCreate: (String) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(26.dp),
    title = { Text("New Element Collection") },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Collection Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
    },
    confirmButton = {
      Button(
        onClick = { onCreate(name.trim().ifEmpty { "My Elements" }) },
      ) {
        Text("Create")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
fun SaveSelectionAsElementDialog(
  collections: List<ElementCollectionEntity>,
  initialCollectionId: String? = null,
  onDismiss: () -> Unit,
  onSave: (collectionId: String, name: String) -> Unit,
) {
  var elementName by remember { mutableStateOf("") }
  var chosenColId by remember(collections) {
    mutableStateOf(initialCollectionId ?: collections.firstOrNull()?.id.orEmpty())
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(26.dp),
    title = { Text("Save Selection as Element") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = elementName,
          onValueChange = { elementName = it },
          label = { Text("Element Name") },
          placeholder = { Text("e.g. Organic Chem Ring") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("save_element_name_input"),
        )
        Text("Collection", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          collections.forEach { col ->
            ExpressiveMorphingChip(
              label = col.name,
              selected = chosenColId == col.id,
              onClick = { chosenColId = col.id },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = chosenColId.isNotBlank(),
        onClick = {
          onSave(chosenColId, elementName.trim().ifEmpty { "Saved Element" })
        },
        modifier = Modifier.testTag("confirm_save_element_btn"),
      ) {
        Text("Save Element")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
