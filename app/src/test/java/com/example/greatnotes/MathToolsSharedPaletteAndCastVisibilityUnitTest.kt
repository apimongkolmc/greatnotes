package com.example.greatnotes

import com.example.greatnotes.core.display.ExternalDisplayFrameSnapshot
import com.example.greatnotes.core.handwriting.DocumentHistoryManager
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.handwriting.EraserEngine
import com.example.greatnotes.core.handwriting.EraserMode
import com.example.greatnotes.core.handwriting.LaserPointerMode
import com.example.greatnotes.core.handwriting.MathHitZone
import com.example.greatnotes.core.handwriting.MathInstrumentEngine
import com.example.greatnotes.core.handwriting.MathInstrumentOverlayState
import com.example.greatnotes.core.handwriting.MathInstrumentType
import com.example.greatnotes.core.handwriting.PageMutationCommand
import com.example.greatnotes.core.handwriting.SharedCustomColorPaletteEngine
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.ShapeType
import com.example.greatnotes.core.model.StrokeToolType
import com.example.greatnotes.core.storage.GreatnotesSettings
import com.example.greatnotes.feature.workspace.WorkspaceUiState
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM Unit Tests covering Greatnotes 2.0 Master Prompt features:
 * - Section 7: Native Mathematics Tools (Ruler, Protractor, Compass, 45° Triangle, 30°/60° Set Square)
 * - Section 8: Shared Custom Tool Color Palette & independent per-tool colors / opacities
 * - Section 13: Cast View "Show/Hide Writing Tools" setting & cast-only visibility gating
 */
class MathToolsSharedPaletteAndCastVisibilityUnitTest {

  // =========================================================================
  // SECTION 8 — SHARED CUSTOM TOOL COLOR PALETTE
  // =========================================================================

  @Test
  fun sharedCustomPalette_addDeduplicateLimitAndRemove() {
    var palette = emptyList<Long>()
    // Adding normalizes alpha to opaque 0xFFRRGGBB
    palette = SharedCustomColorPaletteEngine.addCustomColor(palette, 0x55FF3366L)
    assertEquals(listOf(0xFFFF3366L), palette)

    // Duplicate moves to front rather than duplicating
    palette = SharedCustomColorPaletteEngine.addCustomColor(palette, 0xFF00AAFFL)
    palette = SharedCustomColorPaletteEngine.addCustomColor(palette, 0xFFFF3366L)
    assertEquals(listOf(0xFFFF3366L, 0xFF00AAFFL), palette)

    // Enforces max capacity cleanly
    for (i in 0 until 35) {
      val color = 0xFF000000L or ((i * 7 + 10).toLong() shl 16) or ((i * 5 + 20).toLong() shl 8) or (i * 3 + 30).toLong()
      palette = SharedCustomColorPaletteEngine.addCustomColor(palette, color)
    }
    assertEquals(SharedCustomColorPaletteEngine.MAX_CUSTOM_COLORS, palette.size)

    // Removing deletes exact color
    val toRemove = palette.first()
    val afterRemove = SharedCustomColorPaletteEngine.removeCustomColor(palette, toRemove)
    assertEquals(palette.size - 1, afterRemove.size)
    assertFalse(toRemove in afterRemove)
  }

  @Test
  fun sharedCustomPalette_serializationAndHexParsingRoundTrip() {
    val colors = listOf(0xFF123456L, 0xFFABCDEFL, 0xFF00FF88L)
    val serialized = SharedCustomColorPaletteEngine.serializeColors(colors)
    val deserialized = SharedCustomColorPaletteEngine.deserializeColors(serialized)
    assertEquals(colors, deserialized)

    assertEquals("#123456", SharedCustomColorPaletteEngine.formatHexRgb(0xFF123456L))
    assertEquals(0xFF123456L, SharedCustomColorPaletteEngine.parseHexRgb("#123456"))
    assertEquals(0xFFABCDEFL, SharedCustomColorPaletteEngine.parseHexRgb("abcdef"))
    assertNull(SharedCustomColorPaletteEngine.parseHexRgb("not-a-hex"))
    assertNull(SharedCustomColorPaletteEngine.parseHexRgb("#12345"))
  }

  @Test
  fun sharedCustomPalette_independentPerToolColorAndOpacity() {
    // Changing one tool's selected color never affects another tool, even when sharing a custom color
    val customViolet = 0xFF7C3AEDL
    val customTeal = 0xFF0D9488L
    val customAmber = 0xFFD97706L

    val settings = GreatnotesSettings(
      sharedCustomColors = listOf(customViolet, customTeal, customAmber),
      penColorArgb = customViolet,
      pencilColorArgb = customTeal,
      highlighterColorArgb = customAmber,
      laserColorArgb = customViolet,
      writableLaserColorArgb = customTeal,
      laserPointerMode = LaserPointerMode.POINTER,
    )

    assertEquals(customViolet, settings.activeLaserColorArgb)
    val writableSettings = settings.copy(laserPointerMode = LaserPointerMode.WRITABLE)
    assertEquals(customTeal, writableSettings.activeLaserColorArgb)

    // Tool rendering opacity remains independent per tool
    assertEquals(1f, SharedCustomColorPaletteEngine.defaultOpacityForTool(EditorTool.PEN), 0.001f)
    assertEquals(1f, SharedCustomColorPaletteEngine.defaultOpacityForTool(EditorTool.PENCIL), 0.001f)
    assertEquals(0.34f, SharedCustomColorPaletteEngine.defaultOpacityForTool(EditorTool.HIGHLIGHTER), 0.001f)
    assertEquals(1f, SharedCustomColorPaletteEngine.defaultOpacityForTool(EditorTool.LASER), 0.001f)

    // WorkspaceUiState resolves each tool's color independently
    val ui = WorkspaceUiState(
      activeTool = EditorTool.PEN,
      penColorArgb = customViolet,
      pencilColorArgb = customTeal,
      highlighterColorArgb = customAmber,
    )
    assertEquals(customViolet, ui.activeColorArgb)
    assertEquals(customTeal, ui.copy(activeTool = EditorTool.PENCIL).activeColorArgb)
    assertEquals(customAmber, ui.copy(activeTool = EditorTool.HIGHLIGHTER).activeColorArgb)
  }

  // =========================================================================
  // SECTION 7 — NATIVE MATHEMATICS TOOLS
  // =========================================================================

  @Test
  fun mathInstruments_allFiveInstrumentsCreateValidDefaultGeometry() {
    MathInstrumentType.entries.forEach { type ->
      val inst = MathInstrumentEngine.createDefault(type, pageWidthPt = 595f, pageHeightPt = 842f)
      assertEquals(type, inst.type)
      assertTrue(inst.centerXPt > 0f && inst.centerXPt < 595f)
      assertTrue(inst.centerYPt > 0f && inst.centerYPt < 842f)
      assertTrue(inst.angleSnappingEnabled)
    }
  }

  @Test
  fun mathInstruments_rulerHitTestBodyVsEdgeAndStraightLineSnapping() {
    val ruler = MathInstrumentEngine.createDefault(MathInstrumentType.RULER, 595f, 842f)

    // Touching center body moves the ruler (no accidental ink)
    assertEquals(
      MathHitZone.MOVE_BODY,
      MathInstrumentEngine.hitTest(ruler, ruler.centerXPt, ruler.centerYPt, viewportScale = 1f),
    )

    // Touching rotation handle hits ROTATE_HANDLE
    val rotHandle = MathInstrumentEngine.rotationHandlePosition(ruler)
    assertEquals(
      MathHitZone.ROTATE_HANDLE,
      MathInstrumentEngine.hitTest(ruler, rotHandle.x, rotHandle.y, viewportScale = 1f),
    )

    // Touching just outside top edge leaves hitTest == NONE so stylus draws snapped along edge 0
    val topEdgeY = ruler.centerYPt - ruler.widthPt * 0.5f
    assertEquals(
      MathHitZone.NONE,
      MathInstrumentEngine.hitTest(ruler, ruler.centerXPt - 40f, topEdgeY - 3f, viewportScale = 1f),
    )
    val snap = MathInstrumentEngine.snapDrawingPoint(
      instrument = ruler,
      pageX = ruler.centerXPt - 40f,
      pageY = topEdgeY - 5f,
      lockedEdgeId = null,
      snapTolerancePt = 18f,
    )
    assertNotNull(snap)
    assertEquals(0, snap!!.edgeId)
    assertEquals(topEdgeY, snap.snappedY, 0.05f)
  }

  @Test
  fun mathInstruments_angleSnappingSnapsTo15DegreeIncrements() {
    assertEquals(45f, MathInstrumentEngine.snapAngleDegrees(43.2f, snappingEnabled = true), 0.01f)
    assertEquals(90f, MathInstrumentEngine.snapAngleDegrees(92.1f, snappingEnabled = true), 0.01f)
    assertEquals(0f, MathInstrumentEngine.snapAngleDegrees(358.4f, snappingEnabled = true), 0.01f)
    // Outside tolerance stays free
    assertEquals(37f, MathInstrumentEngine.snapAngleDegrees(37f, snappingEnabled = true), 0.01f)
    // Snapping disabled stays exact
    assertEquals(44.2f, MathInstrumentEngine.snapAngleDegrees(44.2f, snappingEnabled = false), 0.01f)
  }

  @Test
  fun mathInstruments_triangleRulersSupportAllThreeEdgesAndFlip() {
    val tri45 = MathInstrumentEngine.createDefault(MathInstrumentType.TRIANGLE_45, 595f, 842f)
    val (v0, v1, v2) = MathInstrumentEngine.triangleVertices(tri45)
    val legHoriz = hypot(v1.x - v0.x, v1.y - v0.y)
    val legVert = hypot(v2.x - v0.x, v2.y - v0.y)
    // 45° triangle has equal legs
    assertEquals(legHoriz, legVert, 0.1f)

    // 30°/60° set square has leg ratio sqrt(3)
    val tri3060 = MathInstrumentEngine.createDefault(MathInstrumentType.TRIANGLE_30_60, 595f, 842f)
    val (a0, a1, a2) = MathInstrumentEngine.triangleVertices(tri3060)
    val ratio = hypot(a1.x - a0.x, a1.y - a0.y) / hypot(a2.x - a0.x, a2.y - a0.y)
    assertEquals(1.732f, ratio, 0.01f)

    // Flipping mirrors horizontal leg to the opposite side
    val flipped = tri45.copy(isFlipped = true)
    val (fv0, fv1, _) = MathInstrumentEngine.triangleVertices(flipped)
    assertTrue(fv1.x < fv0.x)

    // Drawing near hypotenuse snaps cleanly to edge 2
    val midHypX = (v1.x + v2.x) * 0.5f + 4f
    val midHypY = (v1.y + v2.y) * 0.5f - 4f
    val snap = MathInstrumentEngine.snapDrawingPoint(tri45, midHypX, midHypY, snapTolerancePt = 18f)
    assertNotNull(snap)
    assertEquals(2, snap!!.edgeId)
  }

  @Test
  fun mathInstruments_compassBuildsExactFullCircleShapeAndPartialArcWithUndoRedo() {
    val compass = MathInstrumentEngine.createDefault(MathInstrumentType.COMPASS, 595f, 842f)

    // Hit-test center pivot, radius knob, and sweep handle
    assertEquals(
      MathHitZone.COMPASS_CENTER_HANDLE,
      MathInstrumentEngine.hitTest(compass, compass.centerXPt, compass.centerYPt, 1f),
    )
    val radPos = MathInstrumentEngine.compassRadiusHandlePosition(compass)
    assertEquals(
      MathHitZone.COMPASS_RADIUS_HANDLE,
      MathInstrumentEngine.hitTest(compass, radPos.x, radPos.y, 1f),
    )
    val sweepPos = MathInstrumentEngine.compassSweepHandlePosition(compass)
    assertEquals(
      MathHitZone.COMPASS_SWEEP_HANDLE,
      MathInstrumentEngine.hitTest(compass, sweepPos.x, sweepPos.y, 1f),
    )

    // Full 360° sweep commits an editable ShapeObject(CIRCLE)
    val fullCircle = MathInstrumentEngine.buildCompassCommittedGeometry(
      centerXPt = 300f,
      centerYPt = 400f,
      radiusPt = 100f,
      startAngleDeg = 0f,
      sweepAngleDeg = 360f,
      tool = StrokeToolType.PEN,
      colorArgb = 0xFF1F4DD8L,
      strokeWidthPt = 2.5f,
      zIndex = 1,
    )
    assertNotNull(fullCircle.fullCircleShape)
    assertNull(fullCircle.arcStroke)
    val shape = fullCircle.fullCircleShape!!
    assertEquals(ShapeType.CIRCLE, shape.type)
    assertEquals(200f, shape.startX, 0.01f)
    assertEquals(400f, shape.endX, 0.01f)
    assertEquals(300f, shape.startY, 0.01f)
    assertEquals(500f, shape.endY, 0.01f)

    // Partial 120° sweep commits a smooth InkStroke arc with every point on radius = 100f
    val arcResult = MathInstrumentEngine.buildCompassCommittedGeometry(
      centerXPt = 300f,
      centerYPt = 400f,
      radiusPt = 100f,
      startAngleDeg = 0f,
      sweepAngleDeg = 120f,
      tool = StrokeToolType.HIGHLIGHTER,
      colorArgb = 0xFFFFD60AL,
      strokeWidthPt = 12f,
      zIndex = 2,
    )
    assertNull(arcResult.fullCircleShape)
    assertNotNull(arcResult.arcStroke)
    val arcStroke = arcResult.arcStroke!!
    assertEquals(0.34f, arcStroke.alpha, 0.01f)
    assertTrue(arcStroke.isShapeSegment)
    arcStroke.points.forEach { pt ->
      assertEquals(100f, hypot(pt.x - 300f, pt.y - 400f), 0.1f)
    }

    // Undo / Redo + Partial Eraser compatibility on committed compass circle
    val history = DocumentHistoryManager()
    val emptyPage = PageContentPayload(pageId = "p1", documentId = "d1")
    val withCircle = emptyPage.copy(shapes = listOf(shape))
    history.record("d1", PageMutationCommand("p1", "Compass circle", emptyPage, withCircle))
    assertTrue(history.canUndo("d1"))
    assertEquals(0, history.undo("d1")!!.before.shapes.size)
    assertEquals(1, history.redo("d1")!!.after.shapes.size)

    // Partial erasing removes a portion of the committed compass circle cleanly
    val erased = EraserEngine.applyEraser(
      payload = withCircle,
      eraserX = 400f,
      eraserY = 400f,
      eraserRadiusPt = 18f,
      mode = EraserMode.PARTIAL,
    )
    assertTrue(erased.changed)
    assertEquals(0, erased.payload.shapes.size)
    assertTrue(erased.payload.strokes.isNotEmpty())
  }

  @Test
  fun mathInstruments_protractorConstructsExactAngleAndSnapsRim() {
    val protractor = MathInstrumentEngine.createDefault(MathInstrumentType.PROTRACTOR, 595f, 842f)
      .copy(armAngleDeg = 60f)

    val armTip = MathInstrumentEngine.protractorArmTipPosition(protractor)
    assertEquals(
      MathHitZone.PROTRACTOR_ARM_HANDLE,
      MathInstrumentEngine.hitTest(protractor, armTip.x, armTip.y, 1f),
    )

    // Constructing the 60° angle produces 3 permanent InkStrokes (base ray, 60° ray, angle arc)
    val strokes = MathInstrumentEngine.buildProtractorAngleConstruction(
      instrument = protractor,
      tool = StrokeToolType.PEN,
      colorArgb = 0xFF171A21L,
      strokeWidthPt = 2.4f,
      baseZIndex = 1,
    )
    assertEquals(3, strokes.size)
    assertTrue(strokes.all { it.isShapeSegment && it.points.size >= 8 })

    // Drawing near curved upper rim snaps to edge 0 at radiusPt
    val rimProbeX = protractor.centerXPt
    val rimProbeY = protractor.centerYPt - protractor.radiusPt - 4f
    val snap = MathInstrumentEngine.snapDrawingPoint(protractor, rimProbeX, rimProbeY, snapTolerancePt = 18f)
    assertNotNull(snap)
    assertEquals(0, snap!!.edgeId)
    assertEquals(90f, snap.angleDeg, 0.5f)
    assertTrue(abs(hypot(snap.snappedX - protractor.centerXPt, snap.snappedY - protractor.centerYPt) - protractor.radiusPt) < 0.2f)
  }

  // =========================================================================
  // SECTION 13 — CAST VIEW: SHOW/HIDE WRITING TOOLS
  // =========================================================================

  @Test
  fun castViewShowHideWritingTools_controlsCastVisibilityOnlyAndPreservesTabletTool() {
    // Default Settings value is true (visible on cast until user hides it in Settings)
    val defaultSettings = GreatnotesSettings()
    assertTrue(defaultSettings.castShowWritingTools)

    val activeRuler = MathInstrumentEngine.createDefault(MathInstrumentType.RULER, 595f, 842f)
    val overlay = MathInstrumentOverlayState(activeInstrument = activeRuler)

    // When ON in Settings -> rendered on Cast View
    val visibleOnCast = ExternalDisplayFrameSnapshot(
      mathInstrumentOverlay = overlay,
      showWritingToolsOnCast = true,
    )
    assertTrue(visibleOnCast.shouldRenderWritingToolsOnCast)

    // When OFF in Settings -> hidden on Cast View, while overlay.isActive remains true for tablet!
    val hiddenOnCast = ExternalDisplayFrameSnapshot(
      mathInstrumentOverlay = overlay,
      showWritingToolsOnCast = false,
    )
    assertFalse(hiddenOnCast.shouldRenderWritingToolsOnCast)
    assertTrue(hiddenOnCast.mathInstrumentOverlay.isActive)

    // Privacy Mode overrides Cast View visibility even if Show/Hide Writing Tools is ON
    val privacyActive = visibleOnCast.copy(isPrivacyModeActive = true)
    assertFalse(privacyActive.shouldRenderWritingToolsOnCast)

    // Lock Screen frozen snapshot strips live mathematical instruments cleanly
    val frozen = visibleOnCast.toFrozenLockScreenSnapshot()
    assertFalse(frozen.shouldRenderWritingToolsOnCast)
    assertFalse(frozen.mathInstrumentOverlay.isActive)
  }
}
