package com.example.greatnotes

import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.adaptive.AdaptiveWindowProfileEngine
import com.example.greatnotes.core.adaptive.DeviceFormFactor
import com.example.greatnotes.core.adaptive.EditorToolbarLayoutMode
import com.example.greatnotes.core.adaptive.ScreenWidthTier
import com.example.greatnotes.core.display.CastFreezingPhase
import com.example.greatnotes.core.display.CastLifecycleOutputState
import com.example.greatnotes.core.display.DisplayModeCandidate
import com.example.greatnotes.core.display.ExternalDisplayEngine
import com.example.greatnotes.core.display.ExternalDisplayFrameSnapshot
import com.example.greatnotes.core.model.ExternalDisplayMode
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.ViewportState
import com.example.greatnotes.feature.library.LibrarySection
import com.example.ui.theme.MaterialDesignStyle
import com.example.ui.theme.MaterialDesignStyleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive verification tests for:
 * 1. Renaming Documents to Notes.
 * 2. Responsive UI across Compact, Small, Regular, Large/XL phones, Portrait Tablets, Landscape Tablets, and font scales.
 * 3. Responsive Editor Toolbar Layouts (Phone inline left of Share, Portrait Tablet below top bar, Landscape Tablet right side of top bar).
 * 4. Pages Hamburger Menu placement right of Record and removal of duplicate Pages bar.
 * 5. Independent Landscape Casting (Editor in Portrait -> Casted output in Landscape; Editor in Landscape -> Casted output in Landscape).
 * 6. Bottom-Right 480p-readable "Freezing" indicator lifecycle (shown while freezing is in progress, removed when freezing completes, aborted on failure).
 */
class ResponsiveUiToolbarAndCastingUnitTest {

  @Test
  fun librarySection_renamesDocumentsToNotesAndPreservesAlias() {
    assertEquals("Notes", LibrarySection.DOCUMENTS.label)
    assertEquals(LibrarySection.DOCUMENTS, LibrarySection.NOTES)
    assertEquals("Notes", LibrarySection.NOTES.label)
  }

  @Test
  fun screenWidthTiers_andResponsiveLibraryGridAndSummaryCounts_adaptAcrossAllPhoneAndTabletSizes() {
    // 1. Compact phone (320dp x 640dp)
    val compactPhone = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 320f,
      heightDp = 640f,
      density = 2.0f,
      fontScale = 1.0f,
    )
    assertEquals(ScreenWidthTier.COMPACT_PHONE, compactPhone.screenWidthTier)
    assertEquals(124.dp, compactPhone.libraryGridMinCardWidthDp)
    assertEquals(10.dp, compactPhone.libraryGridSpacingDp)
    // Verify 2 columns fit cleanly on 320dp compact phone: 2 * 124 + 10 + 2 * 12 = 282dp <= 320dp
    val compactTwoColRequiredWidth = (compactPhone.libraryGridMinCardWidthDp.value * 2f) +
      compactPhone.libraryGridSpacingDp.value +
      (compactPhone.horizontalContentPaddingDp.value * 2f)
    assertTrue(compactTwoColRequiredWidth <= 320f)

    // 2. Small phone (360dp x 740dp)
    val smallPhone = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 360f,
      heightDp = 740f,
      density = 2.75f,
      fontScale = 1.0f,
    )
    assertEquals(ScreenWidthTier.SMALL_PHONE, smallPhone.screenWidthTier)
    assertEquals(136.dp, smallPhone.libraryGridMinCardWidthDp)
    val smallTwoColRequiredWidth = (smallPhone.libraryGridMinCardWidthDp.value * 2f) +
      smallPhone.libraryGridSpacingDp.value +
      (smallPhone.horizontalContentPaddingDp.value * 2f)
    assertTrue(smallTwoColRequiredWidth <= 360f)

    // 3. Regular phone (411dp x 891dp)
    val regularPhone = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 411f,
      heightDp = 891f,
      density = 2.625f,
      fontScale = 1.0f,
    )
    assertEquals(ScreenWidthTier.REGULAR_PHONE, regularPhone.screenWidthTier)
    assertEquals(152.dp, regularPhone.libraryGridMinCardWidthDp)
    val regularTwoColRequiredWidth = (regularPhone.libraryGridMinCardWidthDp.value * 2f) +
      regularPhone.libraryGridSpacingDp.value +
      (regularPhone.horizontalContentPaddingDp.value * 2f)
    assertTrue(regularTwoColRequiredWidth <= 411f)

    // 4. Large / XL phone (448dp x 998dp)
    val xlPhone = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 448f,
      heightDp = 998f,
      density = 3.0f,
      fontScale = 1.0f,
    )
    assertEquals(ScreenWidthTier.LARGE_XL_PHONE, xlPhone.screenWidthTier)
    assertEquals(164.dp, xlPhone.libraryGridMinCardWidthDp)

    // 5. Portrait Tablet (768dp x 1024dp)
    val portraitTablet = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 768f,
      heightDp = 1024f,
      density = 2.0f,
      fontScale = 1.0f,
    )
    assertEquals(ScreenWidthTier.TABLET_PORTRAIT, portraitTablet.screenWidthTier)

    // 6. Landscape Tablet (1024dp x 768dp)
    val landscapeTablet = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 1024f,
      heightDp = 768f,
      density = 2.0f,
      fontScale = 1.0f,
    )
    assertEquals(ScreenWidthTier.TABLET_LANDSCAPE_OR_LARGE, landscapeTablet.screenWidthTier)

    // 7. Concise folder & note count formatting with default and larger font scales
    val normalSummary = AdaptiveWindowProfileEngine.formatLibrarySummaryCount(
      folderCount = 1,
      noteCount = 3,
      widthDp = 411f,
      fontScale = 1.0f,
    )
    assertEquals("1 folder • 3 notes", normalSummary)

    val largeFontSummary = AdaptiveWindowProfileEngine.formatLibrarySummaryCount(
      folderCount = 2,
      noteCount = 1,
      widthDp = 360f,
      fontScale = 1.35f,
    )
    assertEquals("2F • 1N", largeFontSummary)
  }

  @Test
  fun editorToolbarLayoutMode_resolvesCorrectlyForPhonesPortraitTabletsAndLandscapeTablets() {
    // 1. Phone in portrait -> PHONE_INLINE_LEFT_OF_SHARE (Lasso, Pen & Tools, Utilities immediately left of Share)
    val phonePortrait = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 393f,
      heightDp = 851f,
      density = 2.75f,
      fontScale = 1.0f,
    )
    assertEquals(DeviceFormFactor.PHONE, phonePortrait.formFactor)
    assertEquals(
      EditorToolbarLayoutMode.PHONE_INLINE_LEFT_OF_SHARE,
      phonePortrait.editorToolbarLayoutMode,
    )

    // 2. Phone in landscape (e.g. 780dp x 360dp, short edge < 600dp) -> PHONE_INLINE_LEFT_OF_SHARE
    val phoneLandscape = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 780f,
      heightDp = 360f,
      density = 2.75f,
      fontScale = 1.0f,
    )
    assertEquals(DeviceFormFactor.PHONE, phoneLandscape.formFactor)
    assertEquals(
      EditorToolbarLayoutMode.PHONE_INLINE_LEFT_OF_SHARE,
      phoneLandscape.editorToolbarLayoutMode,
    )

    // 3. Tablet in portrait (e.g. 800dp x 1280dp) -> TABLET_PORTRAIT_BELOW_TOP_BAR
    val tabletPortrait = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 800f,
      heightDp = 1280f,
      density = 2.0f,
      fontScale = 1.0f,
    )
    assertEquals(DeviceFormFactor.TABLET, tabletPortrait.formFactor)
    assertFalse(tabletPortrait.isLandscape)
    assertEquals(
      EditorToolbarLayoutMode.TABLET_PORTRAIT_BELOW_TOP_BAR,
      tabletPortrait.editorToolbarLayoutMode,
    )

    // 4. Tablet in landscape (e.g. 1280dp x 800dp) -> TABLET_LANDSCAPE_RIGHT_SIDE_OF_TOP_BAR
    val tabletLandscape = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 1280f,
      heightDp = 800f,
      density = 2.0f,
      fontScale = 1.0f,
    )
    assertEquals(DeviceFormFactor.TABLET, tabletLandscape.formFactor)
    assertTrue(tabletLandscape.isLandscape)
    assertEquals(
      EditorToolbarLayoutMode.TABLET_LANDSCAPE_RIGHT_SIDE_OF_TOP_BAR,
      tabletLandscape.editorToolbarLayoutMode,
    )

    // Verify Tablet / High-DPI / Chromebook ("Googlebooks") Topbar + 2nd-row Tabs detection
    assertFalse(phonePortrait.useTabletTopBarAndTabs)
    assertFalse(phoneLandscape.useTabletTopBarAndTabs)
    assertTrue(tabletPortrait.useTabletTopBarAndTabs)
    assertTrue(tabletLandscape.useTabletTopBarAndTabs)
    val chromebook = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 1366f,
      heightDp = 768f,
      density = 1.5f,
      fontScale = 1.0f,
      isChromeOsOrDesktop = true,
    )
    assertTrue(chromebook.useTabletTopBarAndTabs)

    // Verify Material 3 Expressive default & Material 1 fallback support (Android 7+ / API 24+)
    assertEquals(24, MaterialDesignStyleEngine.MIN_SUPPORTED_ANDROID_API)
    assertEquals(
      MaterialDesignStyle.MATERIAL_3_EXPRESSIVE,
      MaterialDesignStyleEngine.resolveEffectiveStyle(
        requestedStyle = MaterialDesignStyle.MATERIAL_3_EXPRESSIVE,
        apiLevel = 24,
      ),
    )
    assertEquals(
      MaterialDesignStyle.MATERIAL_1_FALLBACK,
      MaterialDesignStyleEngine.resolveEffectiveStyle(
        requestedStyle = MaterialDesignStyle.MATERIAL_1_FALLBACK,
        apiLevel = 34,
      ),
    )
  }

  @Test
  fun independentLandscapeCasting_outputsLandscapeWhenEditorIsInPortraitOrLandscape() {
    // Case 1: Editor in Portrait (1080 x 2200) casting to a 1920 x 1080 external display
    val portraitEditorTo1080p = ExternalDisplayEngine.resolveLandscapeOutputViewport(
      rawSurfaceWidthPx = 1920f,
      rawSurfaceHeightPx = 1080f,
      hostCanvasWidthPx = 1080f,
      hostCanvasHeightPx = 2200f,
    )
    assertTrue(portraitEditorTo1080p.isHostEditorPortrait)
    assertTrue(portraitEditorTo1080p.isOutputLandscape)
    assertTrue(portraitEditorTo1080p.outputWidthPx >= portraitEditorTo1080p.outputHeightPx)
    assertEquals(1920f, portraitEditorTo1080p.outputWidthPx, 0.01f)
    assertEquals(1080f, portraitEditorTo1080p.outputHeightPx, 0.01f)

    // Case 2: Editor in Landscape (2200 x 1080) casting to a 1920 x 1080 external display
    val landscapeEditorTo1080p = ExternalDisplayEngine.resolveLandscapeOutputViewport(
      rawSurfaceWidthPx = 1920f,
      rawSurfaceHeightPx = 1080f,
      hostCanvasWidthPx = 2200f,
      hostCanvasHeightPx = 1080f,
    )
    assertFalse(landscapeEditorTo1080p.isHostEditorPortrait)
    assertTrue(landscapeEditorTo1080p.isOutputLandscape)
    assertTrue(landscapeEditorTo1080p.outputWidthPx >= landscapeEditorTo1080p.outputHeightPx)

    // Case 3: Editor in Portrait casting to a virtual screen-sharing surface that reports portrait dimensions (1080 x 1920)
    // Must still project a 16:9 Landscape stage inside the output without stretching or rotating the host device!
    val portraitVirtualSurface = ExternalDisplayEngine.resolveLandscapeOutputViewport(
      rawSurfaceWidthPx = 1080f,
      rawSurfaceHeightPx = 1920f,
      hostCanvasWidthPx = 1080f,
      hostCanvasHeightPx = 2200f,
    )
    assertTrue(portraitVirtualSurface.isHostEditorPortrait)
    assertTrue(portraitVirtualSurface.isOutputLandscape)
    assertTrue(portraitVirtualSurface.outputWidthPx > portraitVirtualSurface.outputHeightPx)
    assertEquals(1080f, portraitVirtualSurface.outputWidthPx, 0.01f)
    assertEquals(607.5f, portraitVirtualSurface.outputHeightPx, 0.5f)

    // Verify page transform on the landscape output preserves aspect ratio without distortion
    val pageTransform = ExternalDisplayEngine.computePageTransform(
      displayWidthPx = portraitVirtualSurface.outputWidthPx,
      displayHeightPx = portraitVirtualSurface.outputHeightPx,
      pageWidthPt = 595f,
      pageHeightPt = 842f,
      mode = ExternalDisplayMode.DEFAULT,
      hostViewport = ViewportState(scale = 1.5f, offsetX = -50f, offsetY = -80f),
      hostCanvasWidthPx = 1080f,
      hostCanvasHeightPx = 2200f,
    )
    assertTrue(pageTransform.aspectRatioPreserved)
    assertTrue(pageTransform.scale > 0f)

    // Portrait cast surface stays portrait when horizontalCastingEnabled = false (portrait OR landscape casting!)
    val naturalPortraitSurface = ExternalDisplayEngine.resolveCastOutputViewport(
      rawSurfaceWidthPx = 1080f,
      rawSurfaceHeightPx = 1920f,
      hostCanvasWidthPx = 1080f,
      hostCanvasHeightPx = 2200f,
      horizontalCastingEnabled = false,
    )
    assertFalse(naturalPortraitSurface.isOutputLandscape)
    assertEquals(1080f, naturalPortraitSurface.outputWidthPx, 0.01f)
    assertEquals(1920f, naturalPortraitSurface.outputHeightPx, 0.01f)

    // Verify display mode negotiation prefers landscape modes when Horizontal Casting is enabled
    val selectedLandscapeMode = ExternalDisplayEngine.selectPreferredDisplayMode(
      candidates = listOf(
        DisplayModeCandidate(modeId = 1, widthPx = 1080, heightPx = 1920, refreshRateHz = 60f),
        DisplayModeCandidate(modeId = 2, widthPx = 1280, heightPx = 720, refreshRateHz = 60f),
      ),
      preferLandscape = true,
    )
    assertEquals(2, selectedLandscapeMode?.modeId)
    assertTrue((selectedLandscapeMode?.widthPx ?: 0) > (selectedLandscapeMode?.heightPx ?: 0))
  }

  @Test
  fun freezingIndicator_bottomRightPlacement_480pReadability_andFullLifecycle() {
    assertEquals("Freezing", ExternalDisplayEngine.FREEZING_INDICATOR_LABEL)

    // 1. Verify 480p (854 x 480) placement and readability
    val placement480p = ExternalDisplayEngine.computeFreezingIndicatorBounds(
      displayWidthPx = 854f,
      displayHeightPx = 480f,
    )
    assertEquals(12f, placement480p.rightGapPx, 0.01f)
    assertEquals(12f, placement480p.bottomGapPx, 0.01f)
    assertEquals(854f - placement480p.rightGapPx, placement480p.rightPx, 0.01f)
    assertEquals(480f - placement480p.bottomGapPx, placement480p.bottomPx, 0.01f)
    assertEquals(14.5f, placement480p.fontSizePx, 0.01f)
    // Compact footprint: does not obscure notebook content (<18% width, <10% height at 480p)
    assertTrue(placement480p.widthPx < 854f * 0.18f)
    assertTrue(placement480p.heightPx < 480f * 0.10f)

    // 2. Verify lifecycle visibility: shown continuously while FREEZING_IN_PROGRESS and FROZEN_COMPLETED; hidden on NONE or FAILED_OR_INTERRUPTED
    assertFalse(ExternalDisplayEngine.shouldShowFreezingIndicator(CastFreezingPhase.NONE))
    assertTrue(ExternalDisplayEngine.shouldShowFreezingIndicator(CastFreezingPhase.FREEZING_IN_PROGRESS))
    assertTrue(ExternalDisplayEngine.shouldShowFreezingIndicator(CastFreezingPhase.FROZEN_COMPLETED))
    assertFalse(ExternalDisplayEngine.shouldShowFreezingIndicator(CastFreezingPhase.FAILED_OR_INTERRUPTED))

    val baseSnapshot = ExternalDisplayFrameSnapshot(
      payload = PageContentPayload(pageId = "page-1", documentId = "doc-1"),
    )
    val inProgressSnapshot = baseSnapshot.toFreezingInProgressSnapshot()
    assertEquals(CastFreezingPhase.FREEZING_IN_PROGRESS, inProgressSnapshot.freezingPhase)
    assertTrue(ExternalDisplayEngine.shouldShowFreezingIndicator(inProgressSnapshot.freezingPhase))

    val completedSnapshot = inProgressSnapshot.toFrozenLockScreenSnapshot()
    assertEquals(CastFreezingPhase.FROZEN_COMPLETED, completedSnapshot.freezingPhase)
    assertTrue(ExternalDisplayEngine.shouldShowFreezingIndicator(completedSnapshot.freezingPhase))

    // 3. Verify failed/interrupted freezing does not falsely reportFROZEN_LOCK_SCREEN
    val failedDecision = ExternalDisplayEngine.resolveLifecycleDecision(
      hasConnectedDestination = true,
      mode = ExternalDisplayMode.DEFAULT,
      lockScreenEnabled = true,
      isAppInForeground = false,
      isEditorActive = true,
      hasRenderedValidFrame = true,
      freezingPhase = CastFreezingPhase.FAILED_OR_INTERRUPTED,
    )
    assertEquals(CastLifecycleOutputState.SUSPENDED_CLEARED, failedDecision.outputState)
    assertFalse(failedDecision.showFrozenIndicatorOnRight)
  }
}
