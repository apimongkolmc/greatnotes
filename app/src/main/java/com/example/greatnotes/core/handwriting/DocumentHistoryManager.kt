package com.example.greatnotes.core.handwriting

import com.example.greatnotes.core.model.PageContentPayload

data class PageMutationCommand(
  val pageId: String,
  val description: String,
  val before: PageContentPayload,
  val after: PageContentPayload,
)

/**
 * Document-scoped, multi-level Undo/Redo history manager.
 * Completely independent of Compose screen refreshes and reliable across complex
 * multi-object transformations, partial erasing, pasting, and layer changes.
 */
class DocumentHistoryManager(
  private val maxDepthPerDocument: Int = 100,
) {
  private class DocStacks {
    val undoStack = ArrayDeque<PageMutationCommand>()
    val redoStack = ArrayDeque<PageMutationCommand>()
  }

  private val stacksByDoc = HashMap<String, DocStacks>()

  private fun stacksFor(documentId: String): DocStacks =
    stacksByDoc.getOrPut(documentId) { DocStacks() }

  fun record(documentId: String, command: PageMutationCommand) {
    val stacks = stacksFor(documentId)
    stacks.undoStack.addLast(command)
    while (stacks.undoStack.size > maxDepthPerDocument) {
      stacks.undoStack.removeFirst()
    }
    stacks.redoStack.clear()
  }

  fun canUndo(documentId: String): Boolean =
    stacksByDoc[documentId]?.undoStack?.isNotEmpty() == true

  fun canRedo(documentId: String): Boolean =
    stacksByDoc[documentId]?.redoStack?.isNotEmpty() == true

  fun undo(documentId: String): PageMutationCommand? {
    val stacks = stacksByDoc[documentId] ?: return null
    val cmd = stacks.undoStack.removeLastOrNull() ?: return null
    stacks.redoStack.addLast(cmd)
    return cmd
  }

  fun redo(documentId: String): PageMutationCommand? {
    val stacks = stacksByDoc[documentId] ?: return null
    val cmd = stacks.redoStack.removeLastOrNull() ?: return null
    stacks.undoStack.addLast(cmd)
    return cmd
  }

  fun clearDocument(documentId: String) {
    stacksByDoc.remove(documentId)
  }
}
