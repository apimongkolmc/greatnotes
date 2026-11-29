package com.example.greatnotes.core.storage

import com.example.greatnotes.core.model.ElementSnapshot
import com.example.greatnotes.core.model.PageContentPayload
import com.squareup.moshi.Moshi
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RecoveryReport(
  val orphanedTempFilesCleaned: Int = 0,
  val corruptedPageFilesDetected: List<String> = emptyList(),
)

/**
 * Crash-safe local file storage for document page payloads, PDF sources, media assets,
 * reusable Elements snapshots, and custom templates.
 * Uses write-to-temp -> fsync -> atomic rename so existing page data is never truncated on crash.
 */
class AtomicFileStore(
  private val rootDir: File,
  moshi: Moshi = Moshi.Builder().build(),
) {
  private val pageAdapter = moshi.adapter(PageContentPayload::class.java)
  private val elementAdapter = moshi.adapter(ElementSnapshot::class.java)

  val baseDir: File
    get() = File(rootDir, "greatnotes").apply { mkdirs() }

  val docsDir: File
    get() = File(baseDir, "docs").apply { mkdirs() }

  val templatesDir: File
    get() = File(baseDir, "templates").apply { mkdirs() }

  val elementsDir: File
    get() = File(baseDir, "elements").apply { mkdirs() }

  fun documentDir(documentId: String): File =
    File(docsDir, documentId).apply { mkdirs() }

  fun pagesDir(documentId: String): File =
    File(documentDir(documentId), "pages").apply { mkdirs() }

  fun mediaDir(documentId: String): File =
    File(documentDir(documentId), "media").apply { mkdirs() }

  fun audioDir(documentId: String): File =
    File(documentDir(documentId), "audio").apply { mkdirs() }

  fun relativePagePath(documentId: String, pageId: String): String =
    "docs/$documentId/pages/$pageId.gnp"

  fun relativePdfPath(documentId: String): String =
    "docs/$documentId/source.pdf"

  fun relativeMediaPath(documentId: String, fileName: String): String =
    "docs/$documentId/media/$fileName"

  fun relativeAudioPath(documentId: String, recordingId: String): String =
    "docs/$documentId/audio/$recordingId.m4a"

  fun relativeTemplatePath(templateId: String, extension: String): String =
    "templates/$templateId.$extension"

  fun relativeElementPath(elementId: String): String =
    "elements/$elementId.gne"

  fun resolveRelative(relativePath: String): File = File(baseDir, relativePath)

  suspend fun writePageContent(
    relativePath: String,
    payload: PageContentPayload,
  ): Result<Long> = withContext(Dispatchers.IO) {
    runCatching {
      val jsonBytes = pageAdapter.toJson(payload).toByteArray(Charsets.UTF_8)
      if (jsonBytes.isEmpty()) {
        throw IOException("Serialized page payload was empty for ${payload.pageId}")
      }
      writeAtomicBytes(relativePath, jsonBytes)
      System.currentTimeMillis()
    }
  }

  suspend fun readPageContent(
    relativePath: String,
    documentId: String,
    pageId: String,
  ): Result<PageContentPayload> = withContext(Dispatchers.IO) {
    runCatching {
      val file = resolveRelative(relativePath)
      if (!file.exists()) {
        return@runCatching PageContentPayload(
          pageId = pageId,
          documentId = documentId,
        )
      }
      val json = file.readText(Charsets.UTF_8)
      pageAdapter.fromJson(json)
        ?: throw IOException("Page payload deserialized to null: $relativePath")
    }
  }

  suspend fun writeElementSnapshot(
    relativePath: String,
    snapshot: ElementSnapshot,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val bytes = elementAdapter.toJson(snapshot).toByteArray(Charsets.UTF_8)
      writeAtomicBytes(relativePath, bytes)
      Unit
    }
  }

  suspend fun readElementSnapshot(relativePath: String): Result<ElementSnapshot> = withContext(Dispatchers.IO) {
    runCatching {
      val file = resolveRelative(relativePath)
      if (!file.exists()) throw IOException("Element snapshot missing: $relativePath")
      elementAdapter.fromJson(file.readText(Charsets.UTF_8))
        ?: throw IOException("Element snapshot corrupt: $relativePath")
    }
  }

  suspend fun writeStreamAtomically(
    relativePath: String,
    inputStream: InputStream,
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      val targetFile = resolveRelative(relativePath)
      targetFile.parentFile?.mkdirs()
      val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
      FileOutputStream(tempFile).use { fos ->
        inputStream.copyTo(fos)
        fos.flush()
        runCatching { fos.fd.sync() }
      }
      if (!tempFile.renameTo(targetFile)) {
        tempFile.copyTo(targetFile, overwrite = true)
        tempFile.delete()
      }
      targetFile
    }
  }

  suspend fun writeBytesAtomically(
    relativePath: String,
    bytes: ByteArray,
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      writeAtomicBytes(relativePath, bytes)
      resolveRelative(relativePath)
    }
  }

  private fun writeAtomicBytes(relativePath: String, bytes: ByteArray) {
    val targetFile = resolveRelative(relativePath)
    targetFile.parentFile?.mkdirs()
    val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
    FileOutputStream(tempFile).use { fos ->
      fos.write(bytes)
      fos.flush()
      runCatching { fos.fd.sync() }
    }
    if (!tempFile.renameTo(targetFile)) {
      tempFile.copyTo(targetFile, overwrite = true)
      tempFile.delete()
    }
  }

  suspend fun copyFileRelative(sourceRelative: String, destRelative: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val src = resolveRelative(sourceRelative)
        val dst = resolveRelative(destRelative)
        if (src.exists()) {
          dst.parentFile?.mkdirs()
          src.copyTo(dst, overwrite = true)
        }
        Unit
      }
    }

  suspend fun copyPageFile(
    sourceRelativePath: String,
    destRelativePath: String,
    newDocumentId: String,
    newPageId: String,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val existing = readPageContent(sourceRelativePath, newDocumentId, newPageId).getOrThrow()
      val cloned = existing.copy(
        pageId = newPageId,
        documentId = newDocumentId,
        updatedAtMs = System.currentTimeMillis(),
      )
      writePageContent(destRelativePath, cloned).getOrThrow()
      Unit
    }
  }

  suspend fun deleteDocumentDirectory(documentId: String) = withContext(Dispatchers.IO) {
    val dir = File(docsDir, documentId)
    if (dir.exists()) {
      dir.deleteRecursively()
    }
  }

  suspend fun deleteRelativeFile(relativePath: String) = withContext(Dispatchers.IO) {
    val file = resolveRelative(relativePath)
    if (file.exists()) file.delete()
  }

  suspend fun deletePageFile(relativePath: String) = deleteRelativeFile(relativePath)

  suspend fun computeStorageUsageBytes(): Long = withContext(Dispatchers.IO) {
    baseDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
  }

  suspend fun runStartupRecovery(): RecoveryReport = withContext(Dispatchers.IO) {
    var cleaned = 0
    val corrupted = mutableListOf<String>()

    docsDir.walkTopDown().forEach { file ->
      if (file.isFile && file.name.endsWith(".tmp")) {
        if (file.delete()) cleaned++
      } else if (file.isFile && file.name.endsWith(".gnp")) {
        val valid = runCatching {
          val text = file.readText(Charsets.UTF_8)
          pageAdapter.fromJson(text) != null
        }.getOrDefault(false)
        if (!valid) {
          corrupted.add(file.relativeTo(baseDir).path)
        }
      }
    }

    RecoveryReport(
      orphanedTempFilesCleaned = cleaned,
      corruptedPageFilesDetected = corrupted,
    )
  }
}
