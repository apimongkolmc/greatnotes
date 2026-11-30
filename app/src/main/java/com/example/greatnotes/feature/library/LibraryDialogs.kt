package com.example.greatnotes.feature.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.designsystem.ExpressiveMorphingChip
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.PageOrientation
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.storage.CreateNotebookRequest
import com.example.greatnotes.core.storage.DocumentEntity
import com.example.greatnotes.core.storage.FolderEntity
import com.example.greatnotes.core.storage.GreatnotesSettings
import com.example.ui.theme.GreatnotesCoverPalette
import com.example.ui.theme.GreatnotesFolderPalette
import com.example.ui.theme.GreatnotesPaperColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CreateNotebookDialog(
  initialType: DocumentType,
  defaults: GreatnotesSettings,
  onDismiss: () -> Unit,
  onCreate: (CreateNotebookRequest) -> Unit,
) {
  var title by remember { mutableStateOf("") }
  var docType by remember { mutableStateOf(initialType) }
  var coverId by remember { mutableStateOf(GreatnotesCoverPalette.covers.first().first) }
  var templateId by remember { mutableStateOf(defaults.defaultPaperTemplateId) }
  var paperColor by remember { mutableLongStateOf(defaults.defaultPaperColorArgb) }
  var pageSize by remember { mutableStateOf(defaults.defaultPageSize) }
  var orientation by remember { mutableStateOf(defaults.defaultOrientation) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.large,
    title = {
      Text(
        text = "Create ${docType.displayName}",
        style = MaterialTheme.typography.headlineSmall,
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("Title") },
          placeholder = { Text("e.g., Physics Lecture Notes") },
          singleLine = true,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("create_notebook_title_input"),
        )

        // Document Type Picker
        Text("Type", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf(DocumentType.NOTEBOOK, DocumentType.WHITEBOARD, DocumentType.TEXT_DOC).forEach { type ->
            ExpressiveMorphingChip(
              label = type.displayName,
              selected = docType == type,
              onClick = { docType = type },
            )
          }
        }

        // Cover Accent
        Text("Cover Style", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          GreatnotesCoverPalette.covers.forEach { (id, argb) ->
            val selected = coverId == id
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                  width = if (selected) 3.dp else 1.dp,
                  color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                  shape = CircleShape,
                )
                .clickable { coverId = id },
              contentAlignment = Alignment.Center,
            ) {
              if (selected) {
                Icon(
                  imageVector = Icons.Rounded.Check,
                  contentDescription = "Selected cover $id",
                  tint = Color.White,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }

        if (docType != DocumentType.TEXT_DOC) {
          // Paper Template
          Text("Paper Template", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            PaperTemplateType.entries.forEach { tpl ->
              ExpressiveMorphingChip(
                label = tpl.displayName,
                selected = templateId == tpl.id,
                onClick = { templateId = tpl.id },
              )
            }
          }

          // Paper Color (independent of app theme)
          Text("Paper Color", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            GreatnotesPaperColors.allPresets.forEach { (name, argb) ->
              val selected = paperColor == argb
              val darkBg = argb == GreatnotesPaperColors.STUDIO_NIGHT || argb == GreatnotesPaperColors.CHALKBOARD_SLATE
              Box(
                modifier = Modifier
                  .size(40.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(Color(argb))
                  .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(12.dp),
                  )
                  .clickable { paperColor = argb },
                contentAlignment = Alignment.Center,
              ) {
                if (selected) {
                  Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = name,
                    tint = if (darkBg) Color.White else Color.Black,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }

        if (docType == DocumentType.NOTEBOOK) {
          // Page Size & Orientation
          Text("Page Size", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            PaperSize.entries.forEach { size ->
              ExpressiveMorphingChip(
                label = size.displayName,
                selected = pageSize == size,
                onClick = { pageSize = size },
              )
            }
          }

          Text("Orientation", style = MaterialTheme.typography.labelLarge)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageOrientation.entries.forEach { ori ->
              ExpressiveMorphingChip(
                label = ori.displayName,
                selected = orientation == ori,
                onClick = { orientation = ori },
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onCreate(
            CreateNotebookRequest(
              title = title,
              type = docType,
              coverId = coverId,
              templateId = templateId,
              paperColorArgb = paperColor,
              pageSize = pageSize,
              orientation = orientation,
            ),
          )
        },
        modifier = Modifier.testTag("confirm_create_notebook_button"),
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
fun CreateFolderDialog(
  onDismiss: () -> Unit,
  onCreate: (name: String, colorArgb: Long, iconName: String) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var selectedColor by remember { mutableLongStateOf(GreatnotesFolderPalette.colors.first()) }
  val iconOptions = listOf("folder", "school", "work", "science", "book", "palette")
  var selectedIcon by remember { mutableStateOf(iconOptions.first()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.large,
    title = { Text("New Folder", style = MaterialTheme.typography.headlineSmall) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Folder name") },
          placeholder = { Text("e.g., Semester 2") },
          singleLine = true,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("create_folder_name_input"),
        )
        Text("Color", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          GreatnotesFolderPalette.colors.forEach { argb ->
            val selected = argb == selectedColor
            Box(
              modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                  width = if (selected) 3.dp else 0.dp,
                  color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                  shape = CircleShape,
                )
                .clickable { selectedColor = argb },
              contentAlignment = Alignment.Center,
            ) {
              if (selected) {
                Icon(
                  imageVector = Icons.Rounded.Check,
                  contentDescription = "Selected folder color",
                  tint = Color.White,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
        Text("Category Tag", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          iconOptions.forEach { iconKey ->
            ExpressiveMorphingChip(
              label = iconKey.replaceFirstChar { it.uppercase() },
              selected = selectedIcon == iconKey,
              onClick = { selectedIcon = iconKey },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onCreate(name, selectedColor, selectedIcon) },
        modifier = Modifier.testTag("confirm_create_folder_button"),
      ) {
        Text("Create")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun RenameItemDialog(
  title: String,
  initialValue: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var value by remember { mutableStateOf(initialValue) }
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.large,
    title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
    text = {
      OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
      )
    },
    confirmButton = {
      Button(onClick = { onConfirm(value) }) { Text("Save") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun DeleteFolderConfirmDialog(
  folder: FolderEntity,
  onDismiss: () -> Unit,
  onConfirm: (trashContainedDocs: Boolean) -> Unit,
) {
  var trashDocs by remember { mutableStateOf(false) }
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.large,
    title = { Text("Move Folder to Trash?", style = MaterialTheme.typography.headlineSmall) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = "\"${folder.name}\" will be moved to Trash and can be restored anytime.",
          style = MaterialTheme.typography.bodyMedium,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable { trashDocs = !trashDocs }
            .padding(vertical = 4.dp),
        ) {
          Checkbox(checked = trashDocs, onCheckedChange = { trashDocs = it })
          Text(
            text = "Also move contained documents to Trash (otherwise they move safely to parent folder)",
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(trashDocs) },
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
      ) {
        Text("Move to Trash")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun MoveDocumentDialog(
  document: DocumentEntity,
  folders: List<FolderEntity>,
  onDismiss: () -> Unit,
  onSelectFolder: (String?) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.large,
    title = { Text("Move \"${document.title}\"", style = MaterialTheme.typography.headlineSmall) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FolderMoveOption(
          label = "Root Library",
          tint = MaterialTheme.colorScheme.primary,
          selected = document.folderId == null,
          onClick = { onSelectFolder(null) },
        )
        folders.forEach { folder ->
          FolderMoveOption(
            label = folder.name,
            tint = Color(folder.colorArgb),
            selected = document.folderId == folder.id,
            onClick = { onSelectFolder(folder.id) },
          )
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}

@Composable
private fun FolderMoveOption(
  label: String,
  tint: Color,
  selected: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .clickable(onClick = onClick),
    shape = MaterialTheme.shapes.medium,
    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(Icons.Rounded.Folder, contentDescription = null, tint = tint)
      Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
      if (selected) {
        Icon(Icons.Rounded.Check, contentDescription = "Current location", tint = MaterialTheme.colorScheme.primary)
      }
    }
  }
}

@Composable
fun DocumentInfoDialog(
  document: DocumentEntity,
  onDismiss: () -> Unit,
) {
  val dateFormat = remember { SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault()) }
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.large,
    title = { Text(document.title, style = MaterialTheme.typography.headlineSmall) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InfoRow("Type", document.documentType.displayName)
        InfoRow("Pages", "${document.pageCount}")
        InfoRow("Paper Size", "${document.paperSizeEnum.displayName} (${document.orientationEnum.displayName})")
        InfoRow("Template", PaperTemplateType.fromId(document.defaultTemplateId).displayName)
        InfoRow("Storage", "Local-first (Revision v${document.revision})")
        InfoRow("Created", dateFormat.format(Date(document.createdAt)))
        InfoRow("Last Modified", dateFormat.format(Date(document.updatedAt)))
      }
    },
    confirmButton = { Button(onClick = onDismiss) { Text("Done") } },
  )
}

@Composable
private fun InfoRow(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(modifier = Modifier.size(12.dp))
    Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
  }
}

@Composable
fun ChangeCoverDialog(
  document: DocumentEntity,
  onDismiss: () -> Unit,
  onSelectCover: (String) -> Unit,
) {
  var selectedCoverId by remember(document.id) { mutableStateOf(document.coverId) }
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.large,
    title = { Text("Change Cover", style = MaterialTheme.typography.headlineSmall) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = "Pick a notebook cover color for \"${document.title}\".",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          GreatnotesCoverPalette.covers.forEach { (id, argb) ->
            val selected = selectedCoverId == id
            Box(
              modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                  width = if (selected) 3.dp else 1.dp,
                  color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                  shape = CircleShape,
                )
                .clickable { selectedCoverId = id }
                .testTag("change_cover_swatch_$id"),
              contentAlignment = Alignment.Center,
            ) {
              if (selected) {
                Icon(
                  imageVector = Icons.Rounded.Check,
                  contentDescription = "Selected cover $id",
                  tint = Color.White,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSelectCover(selectedCoverId) },
        modifier = Modifier.testTag("confirm_change_cover_button"),
      ) {
        Text("Apply Cover")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

