package com.example.greatnotes.core.typedoc

import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.TypedBlock
import com.example.greatnotes.core.model.TypedBlockType
import java.util.UUID

data class TypedDocumentStats(
  val wordCount: Int,
  val characterCount: Int,
  val blockCount: Int,
  val completedChecklistCount: Int,
  val totalChecklistCount: Int,
)

/**
 * Pure-Kotlin helper for structured Typed Documents ([com.example.greatnotes.core.model.DocumentType.TEXT_DOC]):
 * ensures non-empty initial blocks, computes word/char/checklist stats, and mirrors text to
 * [PageContentPayload.plainTextBody] for instant SQLite FTS4 indexing.
 */
object TypedDocumentHelper {

  fun ensureBlocks(payload: PageContentPayload, documentTitle: String = ""): List<TypedBlock> {
    if (payload.typedBlocks.isNotEmpty()) return payload.typedBlocks
    if (payload.plainTextBody.isNotBlank()) {
      return payload.plainTextBody
        .lines()
        .filter { it.isNotBlank() }
        .mapIndexed { idx, line ->
          TypedBlock(
            id = UUID.randomUUID().toString(),
            type = if (idx == 0) TypedBlockType.HEADING_1 else TypedBlockType.PARAGRAPH,
            text = line,
          )
        }
        .ifEmpty { defaultInitialBlocks(documentTitle) }
    }
    return defaultInitialBlocks(documentTitle)
  }

  fun defaultInitialBlocks(documentTitle: String): List<TypedBlock> = listOf(
    TypedBlock(
      id = UUID.randomUUID().toString(),
      type = TypedBlockType.HEADING_1,
      text = documentTitle.ifBlank { "Untitled Document" },
    ),
    TypedBlock(
      id = UUID.randomUUID().toString(),
      type = TypedBlockType.PARAGRAPH,
      text = "",
    ),
  )

  fun toPlainText(blocks: List<TypedBlock>): String =
    blocks.mapNotNull { block ->
      when (block.type) {
        TypedBlockType.DIVIDER -> null
        TypedBlockType.CHECKLIST -> {
          val prefix = if (block.isChecked) "[x] " else "[ ] "
          if (block.text.isBlank()) null else "$prefix${block.text}"
        }
        TypedBlockType.BULLET -> if (block.text.isBlank()) null else "• ${block.text}"
        else -> block.text.takeIf { it.isNotBlank() }
      }
    }.joinToString("\n")

  fun computeStats(blocks: List<TypedBlock>): TypedDocumentStats {
    val allText = blocks
      .filter { it.type != TypedBlockType.DIVIDER }
      .joinToString(" ") { it.text }
    val trimmed = allText.trim()
    val words = if (trimmed.isEmpty()) 0 else trimmed.split(Regex("\\s+")).size
    val chars = blocks.sumOf { if (it.type == TypedBlockType.DIVIDER) 0 else it.text.length }
    val checklists = blocks.filter { it.type == TypedBlockType.CHECKLIST }
    return TypedDocumentStats(
      wordCount = words,
      characterCount = chars,
      blockCount = blocks.size,
      completedChecklistCount = checklists.count { it.isChecked },
      totalChecklistCount = checklists.size,
    )
  }

  fun applyBlocksToPayload(
    payload: PageContentPayload,
    blocks: List<TypedBlock>,
  ): PageContentPayload = payload.copy(
    schemaVersion = PageContentPayload.CURRENT_SCHEMA_VERSION,
    typedBlocks = blocks,
    plainTextBody = toPlainText(blocks),
    updatedAtMs = System.currentTimeMillis(),
  )
}
