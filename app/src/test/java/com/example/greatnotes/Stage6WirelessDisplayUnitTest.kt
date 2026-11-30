package com.example.greatnotes

import com.example.greatnotes.core.display.DisplayModeCandidate
import com.example.greatnotes.core.display.ExternalDisplayEngine
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.PaperSize
import com.example.greatnotes.core.model.ViewportState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests for Stage 6 Wireless Display & Presentation (Section 15):
 * - Preferred default 1920 x 1080 (Full HD, 16:9) resolution negotiation
 * - Graceful receiver adaptation when 1080p is unavailable
 * - Aspect-ratio preservation with zero stretching for portrait & landscape pages
 * - Presentation Mode locking external zoom to Android host controls
 * - Hide Toolbars Mode supporting independent external zoom
 */
class Stage6WirelessDisplayUnitTest {

  @Test
  fun selectPreferredDisplayMode_prefersExact1920x1080FullHdAt60Hz() {
    val candidates = listOf(
      DisplayModeCandidate(modeId = 1, widthPx = 3840, heightPx = 2160, refreshRateHz = 60f),
      DisplayModeCandidate(modeId = 2, widthPx = 1920, heightPx = 1080, refreshRateHz = 30f),
      DisplayModeCandidate(modeId = 3, widthPx = 1920, heightPx = 1080, refreshRateHz = 60f),
      DisplayModeCandidate(modeId = 4, widthPx = 1280, heightPx = 720, refreshRateHz = 60f),
    )

    val chosen = ExternalDisplayEngine.selectPreferredDisplayMode(candidates)
    assertNotNull(chosen)
    assertEquals(3, chosen?.modeId)
    assertEquals(1920, chosen?.widthPx)
    assertEquals(1080, chosen?.heightPx)
    assertTrue(ExternalDisplayEngine.isPreferredFullHd(chosen!!.widthPx, chosen.heightPx))
  }

  @Test
  fun selectPreferredDisplayMode_adaptsGracefullyWhenFullHdUnavailable() {
    // Receiver only supports 720p (16:9) and 1024x768 (4:3)
    val hdOnlyReceiver = listOf(
      DisplayModeCandidate(modeId = 10, widthPx = 1024, heightPx = 768, refreshRateHz = 60f),
      DisplayModeCandidate(modeId = 11, widthPx = 1280, heightPx = 720, refreshRateHz = 60f),
    )
    val chosenHd = ExternalDisplayEngine.selectPreferredDisplayMode(hdOnlyReceiver)
    assertEquals(11, chosenHd?.modeId)
    assertFalse(ExternalDisplayEngine.isPreferredFullHd(chosenHd!!.widthPx, chosenHd.heightPx))

    // Non-16:9 projector (4:3) picks highest available resolution without failing
    val projectorModes = listOf(
      DisplayModeCandidate(modeId = 20, widthPx = 800, heightPx = 600, refreshRateHz = 60f),
      DisplayModeCandidate(modeId = 21, widthPx = 1600, heightPx = 1200, refreshRateHz = 60f),
    )
    val chosenProjector = ExternalDisplayEngine.selectPreferredDisplayMode(projectorModes)
    assertEquals(21, chosenProjector?.modeId)
    assertEquals(1600, chosenProjector?.widthPx)
    assertEquals(1200, chosenProjector?.heightPx)
  }

  @Test
  fun computePageTransform_preservesAspectRatioForPortraitAndLandscapeOnFullHd() {
    val portraitW = PaperSize.A4.portraitWidthPt
    val portraitH = PaperSize.A4.portraitHeightPt
    val portraitResult = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = portraitW,
      pageHeightPt = portraitH,
      mode = ExternalDisplayMode.HIDE_TOOLBARS,
      hostViewport = ViewportState(scale = 1f),
      hostCanvasWidthPx = 1080f,
      hostCanvasHeightPx = 1920f,
      externalZoomScale = 1.0f,
    )
    assertTrue(portraitResult.aspectRatioPreserved)
    val renderedPortraitW = portraitW * portraitResult.scale
    val renderedPortraitH = portraitH * portraitResult.scale
    // Must fit completely within 1920x1080 with centered pillarboxing
    assertTrue(renderedPortraitH <= 1080f)
    assertTrue(renderedPortraitW < 1920f)
    assertEquals((1920f - renderedPortraitW) / 2f, portraitResult.offsetX, 0.5f)
    assertEquals((1080f - renderedPortraitH) / 2f, portraitResult.offsetY, 0.5f)

    // Landscape A4
    val landscapeW = PaperSize.A4.portraitHeightPt
    val landscapeH = PaperSize.A4.portraitWidthPt
    val landscapeResult = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = landscapeW,
      pageHeightPt = landscapeH,
      mode = ExternalDisplayMode.HIDE_TOOLBARS,
      hostViewport = ViewportState(scale = 1f),
      hostCanvasWidthPx = 1920f,
      hostCanvasHeightPx = 1080f,
      externalZoomScale = 1.0f,
    )
    val renderedLandW = landscapeW * landscapeResult.scale
    val renderedLandH = landscapeH * landscapeResult.scale
    assertTrue(renderedLandW <= 1920f)
    assertTrue(renderedLandH <= 1080f)
    // Preserved aspect ratio equals original page ratio
    assertEquals(landscapeW / landscapeH, renderedLandW / renderedLandH, 0.001f)
  }

  @Test
  fun presentationMode_locksExternalZoomAndFollowsHostDeviceZoomAndPan() {
    val pageW = PaperSize.A4.portraitWidthPt
    val pageH = PaperSize.A4.portraitHeightPt
    val hostW = 1000f
    val hostH = 1400f
    val hostFitScale = minOf((hostW - 96f) / pageW, (hostH - 96f) / pageH)

    // Presenter zooms in 2x on their Android device, even if externalZoomScale was set to 3.0f
    val zoomedHostViewport = ViewportState(
      scale = hostFitScale * 2.0f,
      offsetX = hostW * 0.5f - (pageW * 0.25f) * (hostFitScale * 2.0f),
      offsetY = hostH * 0.5f - (pageH * 0.25f) * (hostFitScale * 2.0f),
    )

    val result = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.PRESENTATION,
      hostViewport = zoomedHostViewport,
      hostCanvasWidthPx = hostW,
      hostCanvasHeightPx = hostH,
      externalZoomScale = 3.0f, // Must be ignored in Presentation Mode!
    )

    assertTrue(result.isZoomLockedToHost)
    assertEquals(2.0f, result.effectiveZoomMultiplier, 0.05f)
    assertEquals(result.baseFitScale * 2.0f, result.scale, 0.05f)
    // Verify focal point (25% across page) projects to the center of the 1920x1080 external display
    val projectedX = (pageW * 0.25f) * result.scale + result.offsetX
    val projectedY = (pageH * 0.25f) * result.scale + result.offsetY
    assertEquals(960f, projectedX, 1.5f)
    assertEquals(540f, projectedY, 1.5f)
  }

  @Test
  fun hideToolbarsMode_supportsIndependentExternalZoomWithinBounds() {
    val pageW = PaperSize.A4.portraitWidthPt
    val pageH = PaperSize.A4.portraitHeightPt

    val zoomed = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.HIDE_TOOLBARS,
      hostViewport = ViewportState(scale = 1.0f),
      hostCanvasWidthPx = 1000f,
      hostCanvasHeightPx = 1400f,
      externalZoomScale = 1.75f,
    )
    assertFalse(zoomed.isZoomLockedToHost)
    assertEquals(1.75f, zoomed.effectiveZoomMultiplier, 0.001f)
    assertEquals(zoomed.baseFitScale * 1.75f, zoomed.scale, 0.01f)

    // Extreme values clamp cleanly to [MIN_EXTERNAL_ZOOM, MAX_EXTERNAL_ZOOM]
    val clampedMax = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.HIDE_TOOLBARS,
      hostViewport = ViewportState(scale = 1.0f),
      hostCanvasWidthPx = 1000f,
      hostCanvasHeightPx = 1400f,
      externalZoomScale = 9.0f,
    )
    assertEquals(ExternalDisplayEngine.MAX_EXTERNAL_ZOOM, clampedMax.effectiveZoomMultiplier, 0.001f)
  }

  @Test
  fun classifyConnectionType_distinguishesDisplayTechnologiesHonestly() {
    assertTrue(ExternalDisplayEngine.classifyConnectionType("Living Room Chromecast", true).contains("Google Cast"))
    assertTrue(ExternalDisplayEngine.classifyConnectionType("Samsung Smart View Miracast", true).contains("Miracast"))
    assertTrue(ExternalDisplayEngine.classifyConnectionType("USB-C HDMI Monitor", false).contains("Wired"))
    assertTrue(ExternalDisplayEngine.classifyConnectionType("Android Virtual Display", true).contains("Screen Sharing"))
  }
}
