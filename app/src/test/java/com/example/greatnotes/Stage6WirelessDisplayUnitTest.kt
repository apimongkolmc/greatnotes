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
 * Pure-JVM unit tests for Greatnotes Cast View:
 * - Preferred default 1920 x 1080 (Full HD, 16:9) resolution negotiation
 * - Graceful receiver adaptation when 1080p is unavailable
 * - Aspect-ratio preservation with zero stretching for portrait & landscape pages
 * - Mode 1 (Default): Hides toolbars, synchronizes zoom and canvas position with tablet/host device
 * - Mode 2 (Locked): Hides toolbars, locks shared-screen zoom to 100% (1.0x full-page fit)
 * - Mode 3 (Duplicate): Mirrors the entire device screen including Greatnotes toolbars
 * - App Screen Sharing destination detection and exact status name "Screen Sharing to other app"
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
      mode = ExternalDisplayMode.LOCKED,
      hostViewport = ViewportState(scale = 1f),
      hostCanvasWidthPx = 1080f,
      hostCanvasHeightPx = 1920f,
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
      mode = ExternalDisplayMode.LOCKED,
      hostViewport = ViewportState(scale = 1f),
      hostCanvasWidthPx = 1920f,
      hostCanvasHeightPx = 1080f,
    )
    val renderedLandW = landscapeW * landscapeResult.scale
    val renderedLandH = landscapeH * landscapeResult.scale
    assertTrue(renderedLandW <= 1920f)
    assertTrue(renderedLandH <= 1080f)
    // Preserved aspect ratio equals original page ratio
    assertEquals(landscapeW / landscapeH, renderedLandW / renderedLandH, 0.001f)
  }

  @Test
  fun defaultMode_synchronizesZoomAndCanvasPositionWithHostDevice() {
    val pageW = PaperSize.A4.portraitWidthPt
    val pageH = PaperSize.A4.portraitHeightPt
    val hostW = 1000f
    val hostH = 1400f
    val hostFitScale = minOf((hostW - 96f) / pageW, (hostH - 96f) / pageH)

    // User zooms in 2.25x on the tablet and pans to (25% X, 30% Y) of the page
    val zoomedHostViewport = ViewportState(
      scale = hostFitScale * 2.25f,
      offsetX = hostW * 0.5f - (pageW * 0.25f) * (hostFitScale * 2.25f),
      offsetY = hostH * 0.5f - (pageH * 0.30f) * (hostFitScale * 2.25f),
    )

    val result = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.DEFAULT,
      hostViewport = zoomedHostViewport,
      hostCanvasWidthPx = hostW,
      hostCanvasHeightPx = hostH,
    )

    assertTrue(result.isZoomSynchronizedWithHost)
    assertFalse(result.isLockedTo100Percent)
    assertEquals(2.25f, result.effectiveZoomMultiplier, 0.05f)
    assertEquals(result.baseFitScale * 2.25f, result.scale, 0.05f)

    // Focal point (25% X, 30% Y) on the tablet maps directly to the center of the 1920x1080 shared screen
    val projectedX = (pageW * 0.25f) * result.scale + result.offsetX
    val projectedY = (pageH * 0.30f) * result.scale + result.offsetY
    assertEquals(960f, projectedX, 1.5f)
    assertEquals(540f, projectedY, 1.5f)
  }

  @Test
  fun lockedMode_locksSharedScreenZoomTo100PercentEvenWhenHostZooms() {
    val pageW = PaperSize.A4.portraitWidthPt
    val pageH = PaperSize.A4.portraitHeightPt
    val hostW = 1000f
    val hostH = 1400f
    val hostFitScale = minOf((hostW - 96f) / pageW, (hostH - 96f) / pageH)

    // Even when tablet is zoomed in 3.5x and panned to a corner, Locked Mode stays locked at 100% (1.0x fit)
    val zoomedHostViewport = ViewportState(
      scale = hostFitScale * 3.5f,
      offsetX = -1200f,
      offsetY = -900f,
    )

    val locked = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = 1920f,
      displayHeightPx = 1080f,
      pageWidthPt = pageW,
      pageHeightPt = pageH,
      mode = ExternalDisplayMode.LOCKED,
      hostViewport = zoomedHostViewport,
      hostCanvasWidthPx = hostW,
      hostCanvasHeightPx = hostH,
    )

    assertTrue(locked.isLockedTo100Percent)
    assertFalse(locked.isZoomSynchronizedWithHost)
    assertEquals(1.0f, locked.effectiveZoomMultiplier, 0.001f)
    assertEquals(locked.baseFitScale, locked.scale, 0.001f)
  }

  @Test
  fun appScreenSharing_formatsExactStatusNameAndDistinguishesExternalDisplays() {
    // Sharing to another app must display exact status "Screen Sharing to other app"
    val isZoomShare = ExternalDisplayEngine.isAppScreenShareDestination("Zoom Screen Share VirtualDisplay")
    assertTrue(isZoomShare)
    assertEquals(
      "Screen Sharing to other app",
      ExternalDisplayEngine.formatDestinationDisplayName("Zoom Screen Share VirtualDisplay", isZoomShare),
    )
    assertEquals(
      "Screen Sharing to other app",
      ExternalDisplayEngine.classifyConnectionType("Zoom Screen Share VirtualDisplay", isZoomShare),
    )

    // Physical & wireless external displays keep their device name and honest technology classification
    val isHdmiAppShare = ExternalDisplayEngine.isAppScreenShareDestination("USB-C HDMI Monitor")
    assertFalse(isHdmiAppShare)
    assertEquals(
      "USB-C HDMI Monitor",
      ExternalDisplayEngine.formatDestinationDisplayName("USB-C HDMI Monitor", isHdmiAppShare),
    )
    assertTrue(ExternalDisplayEngine.classifyConnectionType("Living Room Chromecast", false).contains("Google Cast"))
    assertTrue(ExternalDisplayEngine.classifyConnectionType("Samsung Smart View Miracast", false).contains("Miracast"))
    assertTrue(ExternalDisplayEngine.classifyConnectionType("USB-C HDMI Monitor", false).contains("Wired"))
  }

  @Test
  fun externalDisplayMode_storedNameMigrationMapsLegacyAndNewModes() {
    assertEquals(ExternalDisplayMode.DEFAULT, ExternalDisplayMode.fromStoredName("DEFAULT"))
    assertEquals(ExternalDisplayMode.DEFAULT, ExternalDisplayMode.fromStoredName("PRESENTATION"))
    assertEquals(ExternalDisplayMode.LOCKED, ExternalDisplayMode.fromStoredName("LOCKED"))
    assertEquals(ExternalDisplayMode.LOCKED, ExternalDisplayMode.fromStoredName("HIDE_TOOLBARS"))
    assertEquals(ExternalDisplayMode.DUPLICATE, ExternalDisplayMode.fromStoredName("DUPLICATE"))
    assertEquals(ExternalDisplayMode.DUPLICATE, ExternalDisplayMode.fromStoredName("ENTIRE_SCREEN"))
  }
}
