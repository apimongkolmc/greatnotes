package com.example.greatnotes

import android.view.KeyEvent
import com.example.greatnotes.core.adaptive.AdaptiveWindowProfileEngine
import com.example.greatnotes.core.adaptive.DensityBucket
import com.example.greatnotes.core.adaptive.DeviceFormFactor
import com.example.greatnotes.core.adaptive.NavigationLayoutType
import com.example.greatnotes.core.adaptive.WindowHeightSizeClass
import com.example.greatnotes.core.adaptive.WindowWidthSizeClass
import com.example.greatnotes.core.adaptive.WorkspaceKeyShortcutResolver
import com.example.greatnotes.core.adaptive.WorkspaceShortcutAction
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.model.ViewportState
import com.example.greatnotes.core.rendering.PageNavigationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalDeviceAndDisplayUnitTest {

  @Test
  fun phonePortraitAndLandscape_adaptsNavigationAndCompactHeightWithoutOverflow() {
    // 1. Phone Portrait (390 x 844 dp, 480 dpi xxhdpi)
    val portrait = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 390f,
      heightDp = 844f,
      densityDpi = 480,
      fontScale = 1.0f,
    )
    assertEquals(WindowWidthSizeClass.COMPACT, portrait.widthSizeClass)
    assertEquals(WindowHeightSizeClass.MEDIUM, portrait.heightSizeClass)
    assertEquals(DeviceFormFactor.PHONE, portrait.formFactor)
    assertEquals(NavigationLayoutType.BOTTOM_BAR, portrait.navigationLayout)
    assertFalse(portrait.inlinePersistentSidebar)
    assertTrue(portrait.sidebarWidthDp.value <= 390f * 0.82f + 1f)

    // 2. Phone Landscape (844 x 390 dp) -> switches to NavigationRail to preserve vertical canvas height
    val landscape = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 844f,
      heightDp = 390f,
      densityDpi = 480,
      fontScale = 1.0f,
    )
    assertEquals(WindowWidthSizeClass.EXPANDED, landscape.widthSizeClass)
    assertEquals(WindowHeightSizeClass.COMPACT, landscape.heightSizeClass)
    assertEquals(DeviceFormFactor.PHONE, landscape.formFactor)
    assertEquals(NavigationLayoutType.NAVIGATION_RAIL, landscape.navigationLayout)
    assertTrue(landscape.isCompactHeight)
    assertFalse("Compact-height phone landscape should keep slide-over sidebar so canvas isn't cramped", landscape.inlinePersistentSidebar)
  }

  @Test
  fun tabletPortraitAndLandscape_enablesNavigationRailAndInlineSidebar() {
    // Tablet Portrait (800 x 1280 dp, 320 dpi xhdpi)
    val tabletPortrait = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 800f,
      heightDp = 1280f,
      densityDpi = 320,
      fontScale = 1.0f,
    )
    assertEquals(WindowWidthSizeClass.MEDIUM, tabletPortrait.widthSizeClass)
    assertEquals(WindowHeightSizeClass.EXPANDED, tabletPortrait.heightSizeClass)
    assertEquals(DeviceFormFactor.TABLET, tabletPortrait.formFactor)
    assertEquals(NavigationLayoutType.NAVIGATION_RAIL, tabletPortrait.navigationLayout)
    assertTrue(tabletPortrait.inlinePersistentSidebar)

    // Tablet Landscape (1280 x 800 dp)
    val tabletLandscape = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 1280f,
      heightDp = 800f,
      densityDpi = 320,
      fontScale = 1.0f,
    )
    assertEquals(WindowWidthSizeClass.EXPANDED, tabletLandscape.widthSizeClass)
    assertEquals(WindowHeightSizeClass.MEDIUM, tabletLandscape.heightSizeClass)
    assertEquals(DeviceFormFactor.TABLET, tabletLandscape.formFactor)
    assertTrue(tabletLandscape.inlinePersistentSidebar)
  }

  @Test
  fun foldableFoldedToUnfolded_adaptsLayoutAndPreservesDocumentViewportState() {
    // Cover display folded (374 x 832 dp)
    val folded = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 374f,
      heightDp = 832f,
      densityDpi = 420,
      fontScale = 1.0f,
      hasHingeFeature = true,
    )
    assertEquals(DeviceFormFactor.PHONE, folded.formFactor)
    assertEquals(NavigationLayoutType.BOTTOM_BAR, folded.navigationLayout)

    // Unfolded inner display (748 x 832 dp, near-square 0.90 aspect ratio)
    val unfolded = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 748f,
      heightDp = 832f,
      densityDpi = 420,
      fontScale = 1.0f,
      hasHingeFeature = true,
    )
    assertEquals(DeviceFormFactor.FOLDABLE, unfolded.formFactor)
    assertEquals(NavigationLayoutType.NAVIGATION_RAIL, unfolded.navigationLayout)
    assertTrue(unfolded.inlinePersistentSidebar)

    // Verify document zoom level is preserved when unfolding from 1080x2200 px to 2000x2200 px
    val activeViewport = ViewportState(scale = 2.15f, offsetX = -180f, offsetY = -310f)
    val settledAfterUnfold = PageNavigationEngine.settleViewportToPageBounds(
      currentViewport = activeViewport,
      viewWidthPx = 2000f,
      viewHeightPx = 2200f,
      pageWidthPt = 595f,
      pageHeightPt = 842f,
      isInfiniteCanvas = false,
    )
    assertEquals(2.15f, settledAfterUnfold.scale, 0.001f)
  }

  @Test
  fun chromebookAndDesktopWindows_supportsPermanentDrawerAndResizableSplitScreen() {
    // Full Chromebook / Googlebook desktop window (1366 x 768 dp, PC hardware feature)
    val chromebookFull = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 1366f,
      heightDp = 768f,
      densityDpi = 160,
      fontScale = 1.0f,
      isPcOrDesktop = true,
      hasHardwareKeyboard = true,
    )
    assertEquals(DeviceFormFactor.CHROMEBOOK_DESKTOP, chromebookFull.formFactor)
    assertEquals(NavigationLayoutType.PERMANENT_DRAWER, chromebookFull.navigationLayout)
    assertTrue(chromebookFull.inlinePersistentSidebar)
    assertTrue(chromebookFull.supportsKeyboardShortcuts)
    assertTrue(chromebookFull.supportsPointerHover)

    // Resized narrow multi-window on Chromebook (480 x 768 dp) -> gracefully collapses to compact bottom bar
    val chromebookSplit = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 480f,
      heightDp = 768f,
      densityDpi = 160,
      fontScale = 1.0f,
      isPcOrDesktop = true,
      isInMultiWindowMode = true,
    )
    assertEquals(WindowWidthSizeClass.COMPACT, chromebookSplit.widthSizeClass)
    assertEquals(NavigationLayoutType.BOTTOM_BAR, chromebookSplit.navigationLayout)
    assertFalse(chromebookSplit.inlinePersistentSidebar)
  }

  @Test
  fun androidTv_enables10FootTypographyScaleLargeFocusRingsAndDpadTargets() {
    val tvProfile = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 960f,
      heightDp = 540f,
      densityDpi = 320,
      fontScale = 1.0f,
      isTelevision = true,
      hasTouchscreen = false,
    )
    assertEquals(DeviceFormFactor.ANDROID_TV, tvProfile.formFactor)
    assertTrue(tvProfile.isTv)
    assertTrue(tvProfile.prefersDpadFocus)
    assertEquals(1.14f, tvProfile.typographyScaleFactor, 0.01f)
    assertEquals(56f, tvProfile.minInteractiveTargetDp.value, 0.1f)
    assertEquals(3f, tvProfile.focusBorderWidthDp.value, 0.1f)
  }

  @Test
  fun densityBucketsAndAccessibilityFontScales_classifyAllStandardAndCustomDpis() {
    assertEquals(DensityBucket.LDPI, AdaptiveWindowProfileEngine.classifyDensityBucket(120))
    assertEquals(DensityBucket.MDPI, AdaptiveWindowProfileEngine.classifyDensityBucket(160))
    assertEquals(DensityBucket.TVDPI, AdaptiveWindowProfileEngine.classifyDensityBucket(213))
    assertEquals(DensityBucket.HDPI, AdaptiveWindowProfileEngine.classifyDensityBucket(240))
    assertEquals(DensityBucket.XHDPI, AdaptiveWindowProfileEngine.classifyDensityBucket(320))
    assertEquals(DensityBucket.XXHDPI, AdaptiveWindowProfileEngine.classifyDensityBucket(480))
    assertEquals(DensityBucket.XXXHDPI, AdaptiveWindowProfileEngine.classifyDensityBucket(640))

    // Custom DPIs (e.g., 420 dpi foldable, 280 dpi tablet, 560 dpi phone)
    val custom420 = AdaptiveWindowProfileEngine.computeProfile(
      widthDp = 411f,
      heightDp = 891f,
      densityDpi = 420,
      fontScale = 1.45f,
    )
    assertEquals(420 / 160f, custom420.densityScale, 0.01f)
    assertEquals(1.45f, custom420.fontScale, 0.01f)
  }

  @Test
  fun keyboardAndDpadShortcuts_resolveUndoRedoZoomToolsAndPageNavigation() {
    // Ctrl+Z -> Undo, Ctrl+Shift+Z and Ctrl+Y -> Redo
    assertEquals(
      WorkspaceShortcutAction.Undo,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_Z, isCtrlOrMetaPressed = true, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.Redo,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_Z, isCtrlOrMetaPressed = true, isShiftPressed = true),
    )
    assertEquals(
      WorkspaceShortcutAction.Redo,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_Y, isCtrlOrMetaPressed = true, isShiftPressed = false),
    )

    // Ctrl++ / Ctrl+- / Ctrl+0 -> Zoom In / Out / Reset 100%
    assertEquals(
      WorkspaceShortcutAction.ZoomIn,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_EQUALS, isCtrlOrMetaPressed = true, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.ZoomOut,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_MINUS, isCtrlOrMetaPressed = true, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.ZoomReset100,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_0, isCtrlOrMetaPressed = true, isShiftPressed = false),
    )

    // PageUp / PageDown & TV Remote Channel Up / Down -> Previous / Next Page
    assertEquals(
      WorkspaceShortcutAction.NextPage,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_PAGE_DOWN, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.PreviousPage,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_PAGE_UP, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.NextPage,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_CHANNEL_DOWN, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.PreviousPage,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_CHANNEL_UP, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )

    // D-Pad directional panning & Shift+D-Pad page navigation
    val dpadRight = WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(
      KeyEvent.KEYCODE_DPAD_RIGHT,
      isCtrlOrMetaPressed = false,
      isShiftPressed = false,
    )
    assertTrue(dpadRight is WorkspaceShortcutAction.PanCanvas)
    assertEquals(
      WorkspaceShortcutAction.NextPage,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, isCtrlOrMetaPressed = false, isShiftPressed = true),
    )

    // Tool hotkeys 1..7 and L (Lasso), F (Fit)
    assertEquals(
      WorkspaceShortcutAction.SelectTool(EditorTool.PEN),
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_1, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.SelectTool(EditorTool.PENCIL),
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_2, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.SelectTool(EditorTool.HIGHLIGHTER),
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_3, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.SelectTool(EditorTool.ERASER),
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_4, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.SelectTool(EditorTool.SHAPE),
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_5, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.SelectTool(EditorTool.TAPE),
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_6, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.SelectTool(EditorTool.LASER),
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_7, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.SelectTool(EditorTool.LASSO),
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_L, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.ZoomFitPage,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_F, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
    assertEquals(
      WorkspaceShortcutAction.ClearSelectionOrDismiss,
      WorkspaceKeyShortcutResolver.resolveAndroidKeyDown(KeyEvent.KEYCODE_ESCAPE, isCtrlOrMetaPressed = false, isShiftPressed = false),
    )
  }
}
