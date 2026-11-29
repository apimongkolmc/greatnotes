package com.example.greatnotes.feature.typedoc

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.TypedBlock
import com.example.greatnotes.core.model.TypedBlockType
import com.example.greatnotes.core.typedoc.TypedDocumentHelper
import java.util.UUID

private val highlightSwatches = listOf<Long?>(
  null,
  0x55FFF07CL,
  0x55A7F3D0L,
  0x55BFDBFEL,
  0x55FBCFE8L,
)

/**
 * Native Jetpack Compose block-based rich-text editor for [com.example.greatnotes.core.model.DocumentType.TEXT_DOC].
 * Supports headings, paragraphs, bullets, numbered lists, interactive checklists, callout quotes,
 * code blocks, dividers, inline bold/italic/highlight, block reordering, Reading Mode, and live stats.
 */
@Composable
fun TypedDocumentEditor(
  documentTitle: String,
  payload: PageContentPayload,
  paperColorArgb: Long,
  isReadOnly: Boolean,
  onBlocksChanged: (List<TypedBlock>, String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val blocks = remember(payload.typedBlocks, payload.plainTextBody, documentTitle) {
    TypedDocumentHelper.ensureBlocks(payload, documentTitle)
  }
  var selectedBlockId by remember(payload.pageId) {
    mutableStateOf(blocks.firstOrNull()?.id)
  }
  var localReadingMode by remember(payload.pageId) { mutableStateOf(false) }

  LaunchedEffect(blocks) {
    if (selectedBlockId == null || blocks.none { it.id == selectedBlockId }) {
      selectedBlockId = blocks.firstOrNull()?.id
    }
  }

  val effectiveReadOnly = isReadOnly || localReadingMode
  val selectedIndex = blocks.indexOfFirst { it.id == selectedBlockId }
  val selectedBlock = blocks.getOrNull(selectedIndex)
  val stats = remember(blocks) { TypedDocumentHelper.computeStats(blocks) }

  val paperColor = Color(paperColorArgb.toInt())
  val isDarkPaper = (paperColor.red * 0.299f + paperColor.green * 0.587f + paperColor.blue * 0.114f) < 0.42f
  val primaryInk = if (isDarkPaper) Color(0xFFF3F4F6) else Color(0xFF171A21)
  val secondaryInk = if (isDarkPaper) Color(0xFF9CA3AF) else Color(0xFF5A6170)

  fun updateBlock(blockId: String, label: String, transform: (TypedBlock) -> TypedBlock) {
    val updated = blocks.map { if (it.id == blockId) transform(it) else it }
    onBlocksChanged(updated, label)
  }

  fun insertBlockAfterSelected(type: TypedBlockType) {
    val newBlock = TypedBlock(id = UUID.randomUUID().toString(), type = type, text = "")
    val mutable = blocks.toMutableList()
    val insertAt = if (selectedIndex in blocks.indices) selectedIndex + 1 else mutable.size
    mutable.add(insertAt, newBlock)
    selectedBlockId = newBlock.id
    onBlocksChanged(mutable, "Add ${type.label}")
  }

  fun moveSelectedBlock(delta: Int) {
    val idx = selectedIndex
    val target = idx + delta
    if (idx !in blocks.indices || target !in blocks.indices) return
    val mutable = blocks.toMutableList()
    val item = mutable.removeAt(idx)
    mutable.add(target, item)
    onBlocksChanged(mutable, "Reorder block")
  }

  fun deleteSelectedBlock() {
    if (selectedIndex !in blocks.indices) return
    if (blocks.size <= 1) {
      val cleared = listOf(blocks.first().copy(text = "", isChecked = false))
      onBlocksChanged(cleared, "Clear block")
      return
    }
    val mutable = blocks.toMutableList()
    mutable.removeAt(selectedIndex)
    selectedBlockId = mutable.getOrNull((selectedIndex - 1).coerceAtLeast(0))?.id
    onBlocksChanged(mutable, "Delete block")
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.surfaceContainerLow),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Rich Formatting Toolbar
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      tonalElevation = 2.dp,
    ) {
      Row(
        modifier = Modifier
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        FilterChip(
          selected = localReadingMode,
          onClick = { localReadingMode = !localReadingMode },
          label = { Text(if (localReadingMode) "Reading" else "Editing") },
          leadingIcon = {
            Icon(Icons.Rounded.MenuBook, contentDescription = "Toggle reading mode", modifier = Modifier.size(16.dp))
          },
          modifier = Modifier.testTag("typedoc_reading_toggle"),
        )

        if (!effectiveReadOnly) {
          TypedBlockType.entries.forEach { blockType ->
            val isActive = selectedBlock?.type == blockType
            FilterChip(
              selected = isActive,
              onClick = {
                if (blockType == TypedBlockType.DIVIDER) {
                  insertBlockAfterSelected(TypedBlockType.DIVIDER)
                } else if (selectedBlock != null) {
                  updateBlock(selectedBlock.id, "Format ${blockType.label}") { it.copy(type = blockType) }
                } else {
                  insertBlockAfterSelected(blockType)
                }
              },
              label = { Text(blockType.label) },
              modifier = Modifier.testTag("typedoc_type_${blockType.name.lowercase()}"),
            )
          }

          if (selectedBlock != null && selectedBlock.type != TypedBlockType.DIVIDER) {
            FilledTonalIconButton(
              onClick = { updateBlock(selectedBlock.id, "Toggle bold") { it.copy(isBold = !it.isBold) } },
              colors = if (selectedBlock.isBold) {
                IconButtonDefaults.filledTonalIconButtonColors(
                  containerColor = MaterialTheme.colorScheme.primaryContainer,
                  contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
              } else {
                IconButtonDefaults.filledTonalIconButtonColors()
              },
              modifier = Modifier.size(40.dp).testTag("typedoc_bold_button"),
            ) {
              Icon(Icons.Rounded.FormatBold, contentDescription = "Bold")
            }

            FilledTonalIconButton(
              onClick = { updateBlock(selectedBlock.id, "Toggle italic") { it.copy(isItalic = !it.isItalic) } },
              colors = if (selectedBlock.isItalic) {
                IconButtonDefaults.filledTonalIconButtonColors(
                  containerColor = MaterialTheme.colorScheme.primaryContainer,
                  contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
              } else {
                IconButtonDefaults.filledTonalIconButtonColors()
              },
              modifier = Modifier.size(40.dp).testTag("typedoc_italic_button"),
            ) {
              Icon(Icons.Rounded.FormatItalic, contentDescription = "Italic")
            }

            FilledTonalIconButton(
              onClick = {
                val curIdx = highlightSwatches.indexOf(selectedBlock.highlightColorArgb)
                val nextColor = highlightSwatches[(curIdx + 1) % highlightSwatches.size]
                updateBlock(selectedBlock.id, "Highlight block") { it.copy(highlightColorArgb = nextColor) }
              },
              colors = if (selectedBlock.highlightColorArgb != null) {
                IconButtonDefaults.filledTonalIconButtonColors(
                  containerColor = Color(selectedBlock.highlightColorArgb.toInt()),
                  contentColor = primaryInk,
                )
              } else {
                IconButtonDefaults.filledTonalIconButtonColors()
              },
              modifier = Modifier.size(40.dp).testTag("typedoc_highlight_button"),
            ) {
              Icon(Icons.Rounded.Highlight, contentDescription = "Cycle block highlight")
            }

            IconButton(
              onClick = { moveSelectedBlock(-1) },
              enabled = selectedIndex > 0,
              modifier = Modifier.size(40.dp),
            ) {
              Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move block up")
            }
            IconButton(
              onClick = { moveSelectedBlock(1) },
              enabled = selectedIndex in 0 until blocks.lastIndex,
              modifier = Modifier.size(40.dp),
            ) {
              Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move block down")
            }
            IconButton(
              onClick = { deleteSelectedBlock() },
              modifier = Modifier.size(40.dp),
            ) {
              Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete block")
            }
          }

          FilledTonalIconButton(
            onClick = { insertBlockAfterSelected(TypedBlockType.PARAGRAPH) },
            modifier = Modifier.size(40.dp).testTag("typedoc_add_block_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add new paragraph block")
          }
        }
      }
    }

    // Document Paper Surface
    Surface(
      modifier = Modifier
        .weight(1f)
        .widthIn(max = 760.dp)
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 4.dp),
      shape = RoundedCornerShape(24.dp),
      color = paperColor,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
      shadowElevation = 2.dp,
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .testTag("typedoc_blocks_list"),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        itemsIndexed(blocks, key = { _, b -> b.id }) { idx, block ->
          val numberIndex = if (block.type == TypedBlockType.NUMBERED) {
            var count = 1
            var back = idx - 1
            while (back >= 0 && blocks[back].type == TypedBlockType.NUMBERED) {
              count++
              back--
            }
            count
          } else {
            0
          }

          TypedBlockRow(
            block = block,
            numberIndex = numberIndex,
            isSelected = !effectiveReadOnly && block.id == selectedBlockId,
            readOnly = effectiveReadOnly,
            primaryInk = primaryInk,
            secondaryInk = secondaryInk,
            onSelect = { selectedBlockId = block.id },
            onTextChange = { newText ->
              updateBlock(block.id, "Edit text") { it.copy(text = newText) }
            },
            onToggleChecked = {
              updateBlock(block.id, "Toggle checklist item") { it.copy(isChecked = !it.isChecked) }
            },
          )
        }

        if (!effectiveReadOnly) {
          item(key = "add_footer_btn") {
            Spacer(Modifier.height(10.dp))
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { insertBlockAfterSelected(TypedBlockType.PARAGRAPH) }
                .padding(horizontal = 10.dp, vertical = 12.dp)
                .testTag("typedoc_tap_to_add_block"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                Icons.Rounded.Add,
                contentDescription = "Add block",
                tint = secondaryInk,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Tap to add a new paragraph block…",
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryInk,
              )
            }
          }
        }
      }
    }

    // Bottom Word / Character / Checklist Stats Pill
    Surface(
      modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      tonalElevation = 1.dp,
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${stats.wordCount} words",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "${stats.characterCount} chars",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (stats.totalChecklistCount > 0) {
          Text(
            text = "${stats.completedChecklistCount}/${stats.totalChecklistCount} tasks done",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }
  }
}

@Composable
private fun TypedBlockRow(
  block: TypedBlock,
  numberIndex: Int,
  isSelected: Boolean,
  readOnly: Boolean,
  primaryInk: Color,
  secondaryInk: Color,
  onSelect: () -> Unit,
  onTextChange: (String) -> Unit,
  onToggleChecked: () -> Unit,
) {
  if (block.type == TypedBlockType.DIVIDER) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent)
        .clickable(enabled = !readOnly) { onSelect() }
        .padding(vertical = 10.dp),
    ) {
      HorizontalDivider(color = secondaryInk.copy(alpha = 0.35f), thickness = 1.5.dp)
    }
    return
  }

  val blockContainerColor = when {
    block.highlightColorArgb != null -> Color(block.highlightColorArgb.toInt())
    block.type == TypedBlockType.CODE -> Color(0xFF1E2430).copy(alpha = 0.08f)
    block.type == TypedBlockType.QUOTE -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
    isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
    else -> Color.Transparent
  }

  val fontSize = when (block.type) {
    TypedBlockType.HEADING_1 -> 24.sp
    TypedBlockType.HEADING_2 -> 19.sp
    TypedBlockType.CODE -> 13.5.sp
    else -> 15.5.sp
  }
  val fontWeight = when {
    block.isBold || block.type == TypedBlockType.HEADING_1 || block.type == TypedBlockType.HEADING_2 -> FontWeight.Bold
    else -> FontWeight.Normal
  }
  val fontStyle = if (block.isItalic || block.type == TypedBlockType.QUOTE) FontStyle.Italic else FontStyle.Normal
  val fontFamily = if (block.type == TypedBlockType.CODE) FontFamily.Monospace else FontFamily.Default
  val textColor = when {
    block.type == TypedBlockType.CHECKLIST && block.isChecked -> secondaryInk
    else -> primaryInk
  }
  val decoration = if (block.type == TypedBlockType.CHECKLIST && block.isChecked) {
    TextDecoration.LineThrough
  } else {
    TextDecoration.None
  }

  val textStyle = TextStyle(
    color = textColor,
    fontSize = fontSize,
    lineHeight = fontSize * 1.42f,
    fontWeight = fontWeight,
    fontStyle = fontStyle,
    fontFamily = fontFamily,
    textDecoration = decoration,
  )

  val placeholder = when (block.type) {
    TypedBlockType.HEADING_1 -> "Heading 1"
    TypedBlockType.HEADING_2 -> "Heading 2"
    TypedBlockType.BULLET -> "List item"
    TypedBlockType.NUMBERED -> "Numbered item"
    TypedBlockType.CHECKLIST -> "Checklist task"
    TypedBlockType.QUOTE -> "Callout or quote…"
    TypedBlockType.CODE -> "Code snippet…"
    else -> "Write something…"
  }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(blockContainerColor)
      .clickable(enabled = !readOnly) { onSelect() }
      .padding(horizontal = 10.dp, vertical = if (block.type == TypedBlockType.CODE || block.type == TypedBlockType.QUOTE) 10.dp else 6.dp),
    verticalAlignment = Alignment.Top,
  ) {
    when (block.type) {
      TypedBlockType.QUOTE -> {
        Box(
          modifier = Modifier
            .padding(end = 10.dp, top = 2.dp)
            .width(4.dp)
            .height(24.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
        )
      }
      TypedBlockType.BULLET -> {
        Text(
          text = "•",
          style = textStyle.copy(fontWeight = FontWeight.Bold),
          modifier = Modifier.padding(end = 10.dp),
        )
      }
      TypedBlockType.NUMBERED -> {
        Text(
          text = "$numberIndex.",
          style = textStyle.copy(fontWeight = FontWeight.SemiBold, color = secondaryInk),
          modifier = Modifier.padding(end = 8.dp),
        )
      }
      TypedBlockType.CHECKLIST -> {
        IconButton(
          onClick = onToggleChecked,
          modifier = Modifier.size(28.dp).padding(end = 4.dp),
        ) {
          Icon(
            imageVector = if (block.isChecked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
            contentDescription = if (block.isChecked) "Uncheck task" else "Check task",
            tint = if (block.isChecked) MaterialTheme.colorScheme.primary else secondaryInk,
            modifier = Modifier.size(20.dp),
          )
        }
      }
      else -> Unit
    }

    Box(modifier = Modifier.weight(1f)) {
      if (readOnly) {
        Text(
          text = block.text.ifBlank { "" },
          style = textStyle,
          modifier = Modifier.fillMaxWidth(),
        )
      } else {
        BasicTextField(
          value = block.text,
          onValueChange = onTextChange,
          textStyle = textStyle,
          cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
          modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onSelect() },
          decorationBox = { innerTextField ->
            Box(modifier = Modifier.fillMaxWidth()) {
              if (block.text.isEmpty()) {
                Text(
                  text = placeholder,
                  style = textStyle.copy(color = secondaryInk.copy(alpha = 0.55f)),
                )
              }
              innerTextField()
            }
          },
        )
      }
    }
  }
}
