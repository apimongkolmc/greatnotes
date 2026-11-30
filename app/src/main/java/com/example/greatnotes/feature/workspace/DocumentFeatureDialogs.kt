package com.example.greatnotes.feature.workspace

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
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.example.greatnotes.core.handwriting.HandwritingRecognitionResult
import com.example.greatnotes.core.handwriting.ToolColorPresets
import com.example.greatnotes.core.model.HyperlinkObject
import com.example.greatnotes.core.model.ImageObject
import com.example.greatnotes.core.model.TextAlignMode
import com.example.greatnotes.core.model.TextBoxObject
import com.example.greatnotes.core.storage.PageEntity
import kotlin.math.roundToInt

private val textBoxBackgroundPresets = listOf<Pair<String, Long?>>(
  "None" to null,
  "Butter" to 0xFFFFF7C2L,
  "Mint" to 0xFFE3F7E9L,
  "Sky" to 0xFFE5F0FFL,
  "Blush" to 0xFFFFEAECL,
  "Paper" to 0xFFFBF9F4L,
)

private val textBoxBorderPresets = listOf<Pair<String, Long?>>(
  "None" to null,
  "Ink" to 0xFF334155L,
  "Cobalt" to 0xFF1F4DD8L,
  "Amber" to 0xFFD97706L,
  "Sage" to 0xFF15803DL,
)

private val fontFamilyOptions = listOf(
  "sans" to "Sans",
  "serif" to "Serif",
  "mono" to "Mono",
)

@Composable
fun TextBoxEditorDialog(
  initialBox: TextBoxObject,
  isExisting: Boolean,
  onDismiss: () -> Unit,
  onSave: (TextBoxObject) -> Unit,
  onDelete: (() -> Unit)? = null,
) {
  var text by remember(initialBox.id) { mutableStateOf(initialBox.text) }
  var fontFamily by remember(initialBox.id) { mutableStateOf(initialBox.fontFamily) }
  var fontSizePt by remember(initialBox.id) { mutableFloatStateOf(initialBox.fontSizePt.coerceIn(10f, 48f)) }
  var isBold by remember(initialBox.id) { mutableStateOf(initialBox.isBold) }
  var isItalic by remember(initialBox.id) { mutableStateOf(initialBox.isItalic) }
  var isUnderline by remember(initialBox.id) { mutableStateOf(initialBox.isUnderline) }
  var textAlign by remember(initialBox.id) { mutableStateOf(initialBox.textAlign) }
  var textColorArgb by remember(initialBox.id) { mutableStateOf(initialBox.textColorArgb) }
  var bgColorArgb by remember(initialBox.id) { mutableStateOf(initialBox.backgroundColorArgb) }
  var borderColorArgb by remember(initialBox.id) { mutableStateOf(initialBox.borderColorArgb) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(28.dp),
    title = { Text(if (isExisting) "Edit Text Box" else "New Text Box") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedTextField(
          value = text,
          onValueChange = { text = it },
          label = { Text("Text content") },
          minLines = 3,
          maxLines = 6,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("textbox_content_input"),
        )

        // Font Family
        Text("Font", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          fontFamilyOptions.forEach { (id, label) ->
            ExpressiveMorphingChip(
              label = label,
              selected = fontFamily == id,
              onClick = { fontFamily = id },
            )
          }
        }

        // Font Size
        Column {
          Text(
            text = "Size: ${fontSizePt.roundToInt()} pt",
            style = MaterialTheme.typography.labelLarge,
          )
          Slider(
            value = fontSizePt,
            onValueChange = { fontSizePt = it },
            valueRange = 10f..48f,
          )
        }

        // Style Toggles
        Text("Style & Alignment", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          ExpressiveMorphingChip(label = "Bold", selected = isBold, onClick = { isBold = !isBold })
          ExpressiveMorphingChip(label = "Italic", selected = isItalic, onClick = { isItalic = !isItalic })
          ExpressiveMorphingChip(label = "Underline", selected = isUnderline, onClick = { isUnderline = !isUnderline })
        }

        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          TextAlignMode.entries.forEach { mode ->
            ExpressiveMorphingChip(
              label = mode.label,
              selected = textAlign == mode,
              onClick = { textAlign = mode },
            )
          }
        }

        // Text Color
        Text("Text Color", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          ToolColorPresets.penColors.forEach { argb ->
            val selected = textColorArgb == argb
            Box(
              modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                  width = if (selected) 2.5.dp else 1.dp,
                  color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                  shape = CircleShape,
                )
                .clickable { textColorArgb = argb },
            )
          }
        }

        // Background Tint
        Text("Background", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          textBoxBackgroundPresets.forEach { (label, argb) ->
            ExpressiveMorphingChip(
              label = label,
              selected = bgColorArgb == argb,
              onClick = { bgColorArgb = argb },
            )
          }
        }

        // Border Accent
        Text("Border", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          textBoxBorderPresets.forEach { (label, argb) ->
            ExpressiveMorphingChip(
              label = label,
              selected = borderColorArgb == argb,
              onClick = { borderColorArgb = argb },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val trimmed = text.trim()
          if (trimmed.isEmpty()) {
            if (isExisting && onDelete != null) onDelete() else onDismiss()
          } else {
            val lineCount = trimmed.lines().size.coerceAtLeast(1)
            val estimatedHeight = (lineCount * fontSizePt * 1.48f + 26f).coerceAtLeast(initialBox.height)
            onSave(
              initialBox.copy(
                text = trimmed,
                fontFamily = fontFamily,
                fontSizePt = fontSizePt,
                isBold = isBold,
                isItalic = isItalic,
                isUnderline = isUnderline,
                textAlign = textAlign,
                textColorArgb = textColorArgb,
                backgroundColorArgb = bgColorArgb,
                borderColorArgb = borderColorArgb,
                height = estimatedHeight.coerceIn(44f, 480f),
              ),
            )
          }
        },
        modifier = Modifier.testTag("textbox_save_button"),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (isExisting && onDelete != null) {
          TextButton(
            onClick = onDelete,
            modifier = Modifier.testTag("textbox_delete_button"),
          ) {
            Text("Delete", color = MaterialTheme.colorScheme.error)
          }
        }
        TextButton(onClick = onDismiss) { Text("Cancel") }
      }
    },
  )
}

@Composable
fun ImageInspectorDialog(
  image: ImageObject,
  onDismiss: () -> Unit,
  onApply: (ImageObject) -> Unit,
  onDelete: () -> Unit,
) {
  var opacity by remember(image.id) { mutableFloatStateOf(image.opacity.coerceIn(0.15f, 1f)) }
  var cropLeft by remember(image.id) { mutableFloatStateOf(image.cropLeft.coerceIn(0f, 0.8f)) }
  var cropTop by remember(image.id) { mutableFloatStateOf(image.cropTop.coerceIn(0f, 0.8f)) }
  var cropRight by remember(image.id) { mutableFloatStateOf(image.cropRight.coerceIn(0.2f, 1f)) }
  var cropBottom by remember(image.id) { mutableFloatStateOf(image.cropBottom.coerceIn(0.2f, 1f)) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(28.dp),
    title = { Text("Image Crop & Opacity") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text("Opacity: ${(opacity * 100f).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
        Slider(
          value = opacity,
          onValueChange = { opacity = it },
          valueRange = 0.15f..1f,
          modifier = Modifier.testTag("image_opacity_slider"),
        )

        Spacer(modifier = Modifier.height(4.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Crop Edges", style = MaterialTheme.typography.labelLarge)
          TextButton(
            onClick = {
              cropLeft = 0f
              cropTop = 0f
              cropRight = 1f
              cropBottom = 1f
            },
            modifier = Modifier.testTag("image_reset_crop_button"),
          ) {
            Text("Reset Crop")
          }
        }

        Text("Left Trim: ${(cropLeft * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = cropLeft,
          onValueChange = { cropLeft = it.coerceAtMost(cropRight - 0.12f) },
          valueRange = 0f..0.75f,
        )

        Text("Right Edge: ${(cropRight * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = cropRight,
          onValueChange = { cropRight = it.coerceAtLeast(cropLeft + 0.12f) },
          valueRange = 0.25f..1f,
        )

        Text("Top Trim: ${(cropTop * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = cropTop,
          onValueChange = { cropTop = it.coerceAtMost(cropBottom - 0.12f) },
          valueRange = 0f..0.75f,
        )

        Text("Bottom Edge: ${(cropBottom * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = cropBottom,
          onValueChange = { cropBottom = it.coerceAtLeast(cropTop + 0.12f) },
          valueRange = 0.25f..1f,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onApply(
            image.copy(
              opacity = opacity,
              cropLeft = cropLeft,
              cropTop = cropTop,
              cropRight = cropRight,
              cropBottom = cropBottom,
            ),
          )
        },
        modifier = Modifier.testTag("image_apply_button"),
      ) {
        Text("Apply")
      }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TextButton(onClick = onDelete) {
          Text("Delete", color = MaterialTheme.colorScheme.error)
        }
        TextButton(onClick = onDismiss) { Text("Cancel") }
      }
    },
  )
}

@Composable
fun HyperlinkEditorDialog(
  initialLink: HyperlinkObject,
  isExisting: Boolean,
  pages: List<PageEntity>,
  onDismiss: () -> Unit,
  onSave: (HyperlinkObject) -> Unit,
  onDelete: (() -> Unit)? = null,
) {
  var isInternal by remember(initialLink.id) { mutableStateOf(initialLink.targetUrl.isNullOrBlank()) }
  var label by remember(initialLink.id) { mutableStateOf(initialLink.label) }
  var selectedPageId by remember(initialLink.id) {
    mutableStateOf(initialLink.targetPageId ?: pages.firstOrNull()?.id)
  }
  var url by remember(initialLink.id) { mutableStateOf(initialLink.targetUrl ?: "https://") }
  var accentColor by remember(initialLink.id) { mutableStateOf(initialLink.accentColorArgb) }
  var urlError by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(28.dp),
    title = { Text(if (isExisting) "Edit Hyperlink" else "Insert Hyperlink") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ExpressiveMorphingChip(
            label = "Page Link",
            selected = isInternal,
            onClick = {
              isInternal = true
              urlError = null
            },
            modifier = Modifier.testTag("link_mode_internal"),
          )
          ExpressiveMorphingChip(
            label = "Web URL",
            selected = !isInternal,
            onClick = { isInternal = false },
            modifier = Modifier.testTag("link_mode_external"),
          )
        }

        OutlinedTextField(
          value = label,
          onValueChange = { label = it },
          label = { Text("Link Label") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("hyperlink_label_input"),
        )

        if (isInternal) {
          Text("Target Page", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            pages.forEach { page ->
              ExpressiveMorphingChip(
                label = "Page ${page.pageIndex + 1}",
                selected = selectedPageId == page.id,
                onClick = {
                  selectedPageId = page.id
                  if (label.isBlank() || label.startsWith("Go to Page") || label == "Link") {
                    label = "Go to Page ${page.pageIndex + 1}"
                  }
                },
              )
            }
          }
        } else {
          OutlinedTextField(
            value = url,
            onValueChange = {
              url = it
              urlError = null
            },
            label = { Text("Website URL") },
            placeholder = { Text("https://example.com") },
            isError = urlError != null,
            supportingText = urlError?.let { msg -> { Text(msg) } },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("hyperlink_url_input"),
          )
        }

        Text("Badge Color", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          ToolColorPresets.penColors.forEach { argb ->
            val selected = accentColor == argb
            Box(
              modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                  width = if (selected) 2.5.dp else 1.dp,
                  color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                  shape = CircleShape,
                )
                .clickable { accentColor = argb },
            )
          }
        }

        Text(
          text = "Tip: Switch to Read-Only mode and tap a hyperlink pill to follow it, or select it with Lasso to move or edit.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (isInternal) {
            val targetId = selectedPageId ?: return@Button
            val finalLabel = label.trim().ifEmpty { "Jump to Page" }
            val dynamicWidth = (finalLabel.length * 8.5f + 42f).coerceIn(120f, 300f)
            onSave(
              initialLink.copy(
                label = finalLabel,
                width = dynamicWidth,
                targetPageId = targetId,
                targetUrl = null,
                accentColorArgb = accentColor,
              ),
            )
          } else {
            val rawUrl = url.trim()
            val normalizedUrl = if (rawUrl.startsWith("http://", ignoreCase = true) || rawUrl.startsWith("https://", ignoreCase = true)) {
              rawUrl
            } else {
              "https://$rawUrl"
            }
            if (normalizedUrl.length <= 10 || !normalizedUrl.contains(".")) {
              urlError = "Enter a valid web address (e.g. https://example.com)"
              return@Button
            }
            val finalLabel = label.trim().ifEmpty { normalizedUrl.removePrefix("https://").removePrefix("http://").take(26) }
            val dynamicWidth = (finalLabel.length * 8.5f + 42f).coerceIn(130f, 320f)
            onSave(
              initialLink.copy(
                label = finalLabel,
                width = dynamicWidth,
                targetPageId = null,
                targetUrl = normalizedUrl,
                accentColorArgb = accentColor,
              ),
            )
          }
        },
        modifier = Modifier.testTag("hyperlink_save_button"),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (isExisting && onDelete != null) {
          TextButton(onClick = onDelete) {
            Text("Delete", color = MaterialTheme.colorScheme.error)
          }
        }
        TextButton(onClick = onDismiss) { Text("Cancel") }
      }
    },
  )
}

@Composable
fun ExportDocumentDialog(
  documentTitle: String,
  pageNumberOneBased: Int,
  totalPages: Int,
  isExporting: Boolean,
  onDismiss: () -> Unit,
  onSharePdf: () -> Unit,
  onShareCurrentPagePng: () -> Unit,
  onExportFullPdf: () -> Unit,
  onExportCurrentPagePdf: () -> Unit,
  onExportCurrentPagePng: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(28.dp),
    title = { Text("Share & Export \"$documentTitle\"") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Share via Android or save flattened PDF documents and 2x PNG images with all handwriting, shapes, text boxes, and images preserved.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        ExportOptionCard(
          icon = Icons.Rounded.Share,
          title = "Share Document (PDF)",
          subtitle = "Send all $totalPages page(s) using Android Share Sheet",
          enabled = !isExporting,
          tag = "share_full_pdf_btn",
          onClick = onSharePdf,
        )
        ExportOptionCard(
          icon = Icons.Rounded.Image,
          title = "Share Current Page (PNG Image)",
          subtitle = "Send Page $pageNumberOneBased as an image via Android Share Sheet",
          enabled = !isExporting,
          tag = "share_page_png_btn",
          onClick = onShareCurrentPagePng,
        )
        ExportOptionCard(
          icon = Icons.Rounded.PictureAsPdf,
          title = "Save Full Document (PDF)",
          subtitle = "All $totalPages page(s) saved to device storage",
          enabled = !isExporting,
          tag = "export_full_pdf_btn",
          onClick = onExportFullPdf,
        )
        ExportOptionCard(
          icon = Icons.Rounded.Description,
          title = "Current Page (PDF)",
          subtitle = "Export only Page $pageNumberOneBased as a single-page PDF",
          enabled = !isExporting,
          tag = "export_page_pdf_btn",
          onClick = onExportCurrentPagePdf,
        )
        ExportOptionCard(
          icon = Icons.Rounded.Image,
          title = "Save Current Page (PNG Image)",
          subtitle = "Save high-resolution raster image of Page $pageNumberOneBased",
          enabled = !isExporting,
          tag = "export_page_png_btn",
          onClick = onExportCurrentPagePng,
        )
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}

@Composable
fun HandwritingConversionDialog(
  recognition: HandwritingRecognitionResult,
  onDismiss: () -> Unit,
  onInsertKeepInk: (String) -> Unit,
  onReplaceInk: (String) -> Unit,
) {
  var editedText by remember(recognition) { mutableStateOf(recognition.text) }
  val confidencePct = (recognition.confidence * 100f).roundToInt().coerceIn(0, 100)

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(28.dp),
    title = { Text("Convert Handwriting to Text") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Offline on-device recognition (${recognition.strokeCount} stroke(s) • $confidencePct% match). Review or edit before inserting; original ink is never modified unless you choose Replace.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }

        OutlinedTextField(
          value = editedText,
          onValueChange = { editedText = it },
          label = { Text("Recognized text") },
          placeholder = { Text("Edit or type corrected text…") },
          minLines = 3,
          maxLines = 6,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("handwriting_convert_input"),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = { onInsertKeepInk(editedText) },
            enabled = editedText.isNotBlank(),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("handwriting_insert_keep_ink_btn"),
          ) {
            Text("Insert Text Box (Keep Ink)")
          }
          OutlinedButton(
            onClick = { onReplaceInk(editedText) },
            enabled = editedText.isNotBlank(),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("handwriting_replace_ink_btn"),
          ) {
            Text("Replace Selected Handwriting")
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun ExportOptionCard(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  subtitle: String,
  enabled: Boolean,
  tag: String,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(18.dp))
      .clickable(enabled = enabled, onClick = onClick)
      .testTag(tag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(24.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
