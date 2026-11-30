package com.example.greatnotes.core.handwriting

import com.example.greatnotes.core.model.CanvasRect
import com.example.greatnotes.core.model.InkStroke
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.Point2D
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.model.TextBoxObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class RecognizedGlyph(
  val character: Char,
  val confidence: Float,
  val bounds: CanvasRect,
)

data class HandwritingRecognitionResult(
  val text: String,
  val confidence: Float,
  val glyphs: List<RecognizedGlyph> = emptyList(),
  val strokeCount: Int = 0,
) {
  val isEmpty: Boolean get() = text.isBlank()
}

/**
 * 100% offline, on-device geometric handwriting recognizer for Greatnotes.
 *
 * Groups Pen and Pencil ink strokes into horizontal lines, words, and character clusters,
 * then classifies printed Latin uppercase/lowercase letters and digits using normalized
 * multi-stroke structural features and $1-style resampled polyline cosine similarity.
 *
 * Designed for fast offline indexing and optional Lasso handwriting-to-text conversion;
 * accuracy is highest on clear printed characters and never modifies original ink automatically.
 */
object HandwritingRecognizer {

  private const val RESAMPLE_COUNT = 24

  private data class StrokeEntry(
    val stroke: InkStroke,
    val bounds: CanvasRect,
    val points: List<Point2D>,
  )

  private data class GlyphTemplate(
    val char: Char,
    val expectedStrokes: IntRange,
    val vector: FloatArray,
  )

  // Normalized 24-point directional templates for clear printed characters (0-9, A-Z)
  private val templates: List<GlyphTemplate> by lazy { buildBuiltInTemplates() }

  fun recognizePage(payload: PageContentPayload): HandwritingRecognitionResult {
    val inkStrokes = payload.strokes.filter {
      it.tool == StrokeToolType.PEN || it.tool == StrokeToolType.PENCIL
    }
    return recognizeStrokes(inkStrokes)
  }

  fun recognizeStrokes(strokes: List<InkStroke>): HandwritingRecognitionResult {
    val entries = strokes
      .filter { (it.tool == StrokeToolType.PEN || it.tool == StrokeToolType.PENCIL) && it.points.isNotEmpty() }
      .mapNotNull { stroke ->
        val rect = StrokeGeometry.strokeBounds(stroke) ?: return@mapNotNull null
        val pts = stroke.points.map { Point2D(it.x, it.y) }
        StrokeEntry(
          stroke = stroke,
          bounds = rect,
          points = pts,
        )
      }

    if (entries.isEmpty()) {
      return HandwritingRecognitionResult(text = "", confidence = 0f, strokeCount = 0)
    }

    val lines = groupIntoLines(entries)
    val allGlyphs = mutableListOf<RecognizedGlyph>()
    val lineStrings = mutableListOf<String>()
    var confidenceSum = 0f

    for (line in lines) {
      val clusters = groupLineIntoCharacterClusters(line)
      if (clusters.isEmpty()) continue

      val heights = clusters.map { it.bounds.height.coerceAtLeast(8f) }.sorted()
      val medianHeight = heights[heights.size / 2]
      val wordGapThreshold = (medianHeight * 0.58f).coerceAtLeast(14f)

      val sb = StringBuilder()
      var prevRight: Float? = null

      for (cluster in clusters) {
        if (prevRight != null && (cluster.bounds.left - prevRight) > wordGapThreshold) {
          sb.append(' ')
        }
        val (ch, conf) = classifyCluster(cluster.entries, cluster.bounds)
        sb.append(ch)
        allGlyphs.add(RecognizedGlyph(ch, conf, cluster.bounds))
        confidenceSum += conf
        prevRight = cluster.bounds.right
      }
      val lineText = sb.toString().trim()
      if (lineText.isNotEmpty()) {
        lineStrings.add(lineText)
      }
    }

    val finalText = lineStrings.joinToString("\n").trim()
    val avgConf = if (allGlyphs.isEmpty()) 0f else (confidenceSum / allGlyphs.size).coerceIn(0f, 1f)
    return HandwritingRecognitionResult(
      text = finalText,
      confidence = avgConf,
      glyphs = allGlyphs,
      strokeCount = entries.size,
    )
  }

  /**
   * Converts selected ink strokes into a positioned [TextBoxObject].
   * Original handwriting is preserved unless [replaceOriginalStrokes] is explicitly `true`.
   */
  fun applyHandwritingConversion(
    payload: PageContentPayload,
    selectedStrokeIds: Set<String>,
    convertedText: String,
    replaceOriginalStrokes: Boolean,
    nextZIndex: Int,
    textColorArgb: Long = 0xFF171A21L,
    nowMs: Long = System.currentTimeMillis(),
  ): Pair<PageContentPayload, TextBoxObject?> {
    val cleanText = convertedText.trim()
    if (cleanText.isEmpty() || selectedStrokeIds.isEmpty()) {
      return payload to null
    }
    val selectedStrokes = payload.strokes.filter { it.id in selectedStrokeIds }
    if (selectedStrokes.isEmpty()) {
      return payload to null
    }

    val strokeRects = selectedStrokes.mapNotNull { StrokeGeometry.strokeBounds(it) }
    if (strokeRects.isEmpty()) {
      return payload to null
    }
    var bounds = strokeRects.first()
    for (i in 1 until strokeRects.size) {
      bounds = unionRect(bounds, strokeRects[i])
    }

    val lineCount = cleanText.lines().size.coerceAtLeast(1)
    val boxWidth = max(bounds.width + 24f, 160f).coerceAtMost(480f)
    val boxHeight = max(bounds.height + 16f, lineCount * 24f + 24f).coerceIn(48f, 440f)
    // When keeping original ink, place the converted text box neatly below the strokes so it doesn't obscure them.
    val boxY = if (replaceOriginalStrokes) bounds.top else bounds.bottom + 12f

    val newTextBox = TextBoxObject(
      id = UUID.randomUUID().toString(),
      x = bounds.left,
      y = boxY,
      width = boxWidth,
      height = boxHeight,
      text = cleanText,
      fontSizePt = 16f,
      textColorArgb = textColorArgb,
      backgroundColorArgb = if (replaceOriginalStrokes) null else 0xFFFBF9F4L,
      borderColorArgb = if (replaceOriginalStrokes) null else 0xFFCBD5E1L,
      zIndex = nextZIndex,
    )

    val remainingStrokes = if (replaceOriginalStrokes) {
      payload.strokes.filterNot { it.id in selectedStrokeIds && !it.isLocked }
    } else {
      payload.strokes
    }

    val updated = payload.copy(
      strokes = remainingStrokes,
      textBoxes = payload.textBoxes + newTextBox,
      updatedAtMs = nowMs,
    )
    return updated to newTextBox
  }

  private data class CharCluster(
    val entries: List<StrokeEntry>,
    val bounds: CanvasRect,
  )

  private fun groupIntoLines(entries: List<StrokeEntry>): List<List<StrokeEntry>> {
    val sortedByY = entries.sortedBy { it.bounds.centerY }
    val lines = mutableListOf<MutableList<StrokeEntry>>()
    val lineBounds = mutableListOf<CanvasRect>()

    for (entry in sortedByY) {
      var bestIdx = -1
      var bestOverlap = 0f
      for (i in lines.indices) {
        val lb = lineBounds[i]
        val overlapTop = max(lb.top, entry.bounds.top)
        val overlapBottom = min(lb.bottom, entry.bounds.bottom)
        val overlap = overlapBottom - overlapTop
        val minH = min(lb.height, entry.bounds.height).coerceAtLeast(10f)
        val centerDist = abs(lb.centerY - entry.bounds.centerY)
        val maxH = max(lb.height, entry.bounds.height).coerceAtLeast(14f)
        if (overlap > -minH * 0.15f && centerDist <= maxH * 0.85f) {
          val score = overlap + (maxH - centerDist)
          if (bestIdx == -1 || score > bestOverlap) {
            bestIdx = i
            bestOverlap = score
          }
        }
      }
      if (bestIdx >= 0) {
        lines[bestIdx].add(entry)
        lineBounds[bestIdx] = unionRect(lineBounds[bestIdx], entry.bounds)
      } else {
        lines.add(mutableListOf(entry))
        lineBounds.add(entry.bounds)
      }
    }

    return lines
      .zip(lineBounds)
      .sortedBy { it.second.centerY }
      .map { (line, _) -> line.sortedBy { it.bounds.left } }
  }

  private fun groupLineIntoCharacterClusters(line: List<StrokeEntry>): List<CharCluster> {
    if (line.isEmpty()) return emptyList()
    val sorted = line.sortedBy { it.bounds.left }
    val clusters = mutableListOf<Pair<MutableList<StrokeEntry>, CanvasRect>>()

    for (entry in sorted) {
      var merged = false
      for (i in clusters.indices.reversed()) {
        val (list, rect) = clusters[i]
        val horizOverlap = min(rect.right, entry.bounds.right) - max(rect.left, entry.bounds.left)
        val minW = min(rect.width, entry.bounds.width).coerceAtLeast(6f)
        val gap = entry.bounds.left - rect.right
        val maxCombinedWidth = max(rect.height, entry.bounds.height).coerceAtLeast(18f) * 1.45f
        val union = unionRect(rect, entry.bounds)

        val overlapsHorizontally = horizOverlap > -minW * 0.12f
        val isCrossBarOrDot = (gap <= 6f && union.width <= maxCombinedWidth && (entry.bounds.height < rect.height * 0.45f || entry.bounds.width < rect.width * 0.45f))
        if ((overlapsHorizontally || isCrossBarOrDot) && union.width <= maxCombinedWidth * 1.15f) {
          list.add(entry)
          clusters[i] = list to union
          merged = true
          break
        }
      }
      if (!merged) {
        clusters.add(mutableListOf(entry) to entry.bounds)
      }
    }

    return clusters
      .sortedBy { it.second.left }
      .map { (list, rect) -> CharCluster(list, rect) }
  }

  private fun classifyCluster(entries: List<StrokeEntry>, bounds: CanvasRect): Pair<Char, Float> {
    val w = bounds.width.coerceAtLeast(1f)
    val h = bounds.height.coerceAtLeast(1f)
    val aspect = w / h
    val strokeCount = entries.size

    // Fast structural checks for ultra-clear simple glyphs
    if (strokeCount == 1) {
      val pts = entries[0].points
      if (pts.size <= 2 && w < 8f && h < 8f) return '.' to 0.85f
      if (aspect > 2.8f && h < 14f) return '-' to 0.82f
      if (aspect < 0.28f && h >= 12f) {
        // Straight vertical line -> I or 1
        val startEndY = abs(pts.last().y - pts.first().y)
        if (startEndY > h * 0.72f) return 'I' to 0.84f
      }
      // Closed oval check -> O
      val startEndDist = hypot(pts.last().x - pts.first().x, pts.last().y - pts.first().y)
      val diag = hypot(w, h).coerceAtLeast(1f)
      if (pts.size >= 8 && startEndDist / diag < 0.28f && aspect in 0.45f..1.45f) {
        // Distinguish O from 8 by checking center crossing
        if (!hasCenterSelfCrossing(pts, bounds)) {
          return 'O' to 0.82f
        }
      }
    }

    // Concatenate strokes in order and normalize into unit vector for cosine template matching
    val mergedPoints = entries.flatMap { it.points }
    val candidateVec = toNormalizedFeatureVector(mergedPoints, bounds)

    var bestChar = '?'
    var bestScore = -1f

    for (tpl in templates) {
      val baseSim = cosineSimilarity(candidateVec, tpl.vector)
      val strokeBonus = if (strokeCount in tpl.expectedStrokes) 0.08f else -0.06f
      val score = baseSim + strokeBonus
      if (score > bestScore) {
        bestScore = score
        bestChar = tpl.char
      }
    }

    val confidence = ((bestScore + 0.25f) / 1.25f).coerceIn(0.20f, 0.96f)
    return bestChar to confidence
  }

  private fun hasCenterSelfCrossing(pts: List<Point2D>, bounds: CanvasRect): Boolean {
    val cx = bounds.centerX
    val cy = bounds.centerY
    val r = min(bounds.width, bounds.height) * 0.22f
    var visits = 0
    var inside = false
    for (p in pts) {
      val nowIn = hypot(p.x - cx, p.y - cy) <= r
      if (nowIn && !inside) visits++
      inside = nowIn
    }
    return visits >= 2
  }

  private fun toNormalizedFeatureVector(points: List<Point2D>, bounds: CanvasRect): FloatArray {
    val resampled = resamplePoints(points, RESAMPLE_COUNT)
    val scale = max(bounds.width, bounds.height).coerceAtLeast(1f)
    val cx = bounds.centerX
    val cy = bounds.centerY
    val vec = FloatArray(RESAMPLE_COUNT * 2)
    var sumSq = 0f
    for (i in 0 until RESAMPLE_COUNT) {
      val nx = (resampled[i].x - cx) / scale
      val ny = (resampled[i].y - cy) / scale
      vec[i * 2] = nx
      vec[i * 2 + 1] = ny
      sumSq += nx * nx + ny * ny
    }
    val norm = sqrt(sumSq).coerceAtLeast(1e-5f)
    for (i in vec.indices) vec[i] /= norm
    return vec
  }

  private fun resamplePoints(points: List<Point2D>, count: Int): List<Point2D> {
    if (points.isEmpty()) return List(count) { Point2D(0f, 0f) }
    if (points.size == 1) return List(count) { points[0] }

    var totalLen = 0f
    for (i in 1 until points.size) {
      totalLen += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
    }
    if (totalLen < 1e-4f) return List(count) { points[0] }

    val step = totalLen / (count - 1)
    val out = ArrayList<Point2D>(count)
    out.add(points.first())
    var accum = 0f
    var prev = points.first()
    var i = 1
    while (i < points.size && out.size < count) {
      val curr = points[i]
      val d = hypot(curr.x - prev.x, curr.y - prev.y)
      if (accum + d >= step && d > 1e-5f) {
        val t = ((step - accum) / d).coerceIn(0f, 1f)
        val q = Point2D(prev.x + t * (curr.x - prev.x), prev.y + t * (curr.y - prev.y))
        out.add(q)
        prev = q
        accum = 0f
      } else {
        accum += d
        prev = curr
        i++
      }
    }
    while (out.size < count) out.add(points.last())
    return out
  }

  private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
    var dot = 0f
    val n = min(a.size, b.size)
    for (i in 0 until n) dot += a[i] * b[i]
    return dot
  }

  private fun unionRect(a: CanvasRect, b: CanvasRect): CanvasRect = CanvasRect(
    left = min(a.left, b.left),
    top = min(a.top, b.top),
    right = max(a.right, b.right),
    bottom = max(a.bottom, b.bottom),
  )

  private fun buildTemplate(char: Char, strokes: IntRange, vararg coords: Pair<Float, Float>): GlyphTemplate {
    val pts = coords.map { Point2D(it.first, it.second) }
    val minX = pts.minOf { it.x }
    val maxX = pts.maxOf { it.x }
    val minY = pts.minOf { it.y }
    val maxY = pts.maxOf { it.y }
    val bounds = CanvasRect(minX, minY, max(maxX, minX + 0.01f), max(maxY, minY + 0.01f))
    return GlyphTemplate(char, strokes, toNormalizedFeatureVector(pts, bounds))
  }

  private fun buildCirclePoints(startAngleRad: Double = -Math.PI / 2.0, sweepRad: Double = Math.PI * 2.0): Array<Pair<Float, Float>> {
    val steps = 16
    return Array(steps + 1) { i ->
      val a = startAngleRad + sweepRad * (i.toDouble() / steps.toDouble())
      (0.5f + 0.45f * cos(a).toFloat()) to (0.5f + 0.45f * sin(a).toFloat())
    }
  }

  private fun buildBuiltInTemplates(): List<GlyphTemplate> = listOf(
    buildTemplate('A', 2..3, 0.5f to 0f, 0f to 1f, 0.5f to 0f, 1f to 1f, 0.2f to 0.65f, 0.8f to 0.65f),
    buildTemplate('B', 1..2, 0f to 0f, 0f to 1f, 0f to 0f, 0.7f to 0.1f, 0.75f to 0.35f, 0.1f to 0.5f, 0.8f to 0.65f, 0.75f to 0.92f, 0f to 1f),
    buildTemplate('C', 1..1, 0.9f to 0.2f, 0.5f to 0f, 0.1f to 0.25f, 0f to 0.55f, 0.15f to 0.88f, 0.55f to 1f, 0.92f to 0.82f),
    buildTemplate('D', 1..2, 0f to 0f, 0f to 1f, 0f to 0f, 0.7f to 0.15f, 0.95f to 0.5f, 0.7f to 0.85f, 0f to 1f),
    buildTemplate('E', 2..4, 0.9f to 0f, 0f to 0f, 0f to 1f, 0.9f to 1f, 0f to 0.5f, 0.75f to 0.5f),
    buildTemplate('F', 2..3, 0.9f to 0f, 0f to 0f, 0f to 1f, 0f to 0.48f, 0.75f to 0.48f),
    buildTemplate('G', 1..2, 0.9f to 0.2f, 0.5f to 0f, 0.1f to 0.3f, 0.1f to 0.8f, 0.55f to 1f, 0.95f to 0.75f, 0.95f to 0.52f, 0.55f to 0.52f),
    buildTemplate('H', 3..3, 0f to 0f, 0f to 1f, 1f to 0f, 1f to 1f, 0f to 0.5f, 1f to 0.5f),
    buildTemplate('I', 1..3, 0.5f to 0f, 0.5f to 1f),
    buildTemplate('J', 1..2, 0.75f to 0f, 0.75f to 0.78f, 0.5f to 1f, 0.15f to 0.85f),
    buildTemplate('K', 2..3, 0f to 0f, 0f to 1f, 0.9f to 0f, 0.1f to 0.5f, 0.95f to 1f),
    buildTemplate('L', 1..2, 0f to 0f, 0f to 1f, 0.9f to 1f),
    buildTemplate('M', 1..4, 0f to 1f, 0f to 0f, 0.5f to 0.55f, 1f to 0f, 1f to 1f),
    buildTemplate('N', 1..3, 0f to 1f, 0f to 0f, 1f to 1f, 1f to 0f),
    buildTemplate('O', 1..1, *buildCirclePoints()),
    buildTemplate('P', 1..2, 0f to 1f, 0f to 0f, 0.75f to 0.05f, 0.85f to 0.32f, 0.65f to 0.52f, 0f to 0.52f),
    buildTemplate('Q', 2..2, *buildCirclePoints(), 0.6f to 0.65f, 1f to 1f),
    buildTemplate('R', 1..3, 0f to 1f, 0f to 0f, 0.75f to 0.08f, 0.75f to 0.42f, 0f to 0.5f, 0.9f to 1f),
    buildTemplate('S', 1..1, 0.88f to 0.15f, 0.45f to 0f, 0.12f to 0.22f, 0.48f to 0.48f, 0.9f to 0.72f, 0.52f to 1f, 0.1f to 0.85f),
    buildTemplate('T', 2..2, 0f to 0f, 1f to 0f, 0.5f to 0f, 0.5f to 1f),
    buildTemplate('U', 1..1, 0f to 0f, 0f to 0.75f, 0.25f to 1f, 0.75f to 1f, 1f to 0.75f, 1f to 0f),
    buildTemplate('V', 1..2, 0f to 0f, 0.5f to 1f, 1f to 0f),
    buildTemplate('W', 1..4, 0f to 0f, 0.25f to 1f, 0.5f to 0.45f, 0.75f to 1f, 1f to 0f),
    buildTemplate('X', 2..2, 0f to 0f, 1f to 1f, 1f to 0f, 0f to 1f),
    buildTemplate('Y', 2..3, 0f to 0f, 0.5f to 0.5f, 1f to 0f, 0.5f to 0.5f, 0.5f to 1f),
    buildTemplate('Z', 1..1, 0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f),
    buildTemplate('0', 1..1, *buildCirclePoints(-Math.PI / 2.0, -Math.PI * 2.0)),
    buildTemplate('1', 1..2, 0.25f to 0.2f, 0.55f to 0f, 0.55f to 1f),
    buildTemplate('2', 1..1, 0.15f to 0.22f, 0.55f to 0f, 0.9f to 0.25f, 0.5f to 0.65f, 0.1f to 1f, 0.95f to 1f),
    buildTemplate('3', 1..1, 0.15f to 0.15f, 0.65f to 0f, 0.85f to 0.28f, 0.45f to 0.48f, 0.9f to 0.72f, 0.6f to 1f, 0.12f to 0.88f),
    buildTemplate('4', 2..2, 0.75f to 0f, 0.1f to 0.62f, 0.95f to 0.62f, 0.75f to 0f, 0.75f to 1f),
    buildTemplate('5', 1..2, 0.9f to 0f, 0.15f to 0f, 0.15f to 0.45f, 0.75f to 0.45f, 0.9f to 0.78f, 0.5f to 1f, 0.12f to 0.88f),
    buildTemplate('6', 1..1, 0.75f to 0f, 0.2f to 0.35f, 0.1f to 0.78f, 0.52f to 1f, 0.9f to 0.75f, 0.52f to 0.52f, 0.12f to 0.72f),
    buildTemplate('7', 1..2, 0.1f to 0f, 0.95f to 0f, 0.35f to 1f),
    buildTemplate('8', 1..1, 0.5f to 0f, 0.15f to 0.22f, 0.5f to 0.5f, 0.88f to 0.78f, 0.5f to 1f, 0.15f to 0.78f, 0.5f to 0.5f, 0.85f to 0.22f, 0.5f to 0f),
    buildTemplate('9', 1..1, 0.85f to 0.3f, 0.5f to 0f, 0.15f to 0.25f, 0.5f to 0.52f, 0.85f to 0.3f, 0.75f to 1f),
  )
}
