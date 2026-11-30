package com.example.greatnotes.core.adaptive

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.view.KeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.ui.theme.ExpressiveMotion

enum class WindowWidthSizeClass {
  COMPACT,  // < 600.dp (Phones portrait, split-screen narrow pane, outer foldable display)
  MEDIUM,   // 600.dp .. < 840.dp (Small tablets, unfolded portrait foldables, large phones landscape)
  EXPANDED, // >= 840.dp (Tablets landscape, Chromebooks/Googlebooks, Android TV, External Monitors)
}

enum class WindowHeightSizeClass {
  COMPACT,  // < 480.dp (Phones landscape, vertical split-screen, half-folded tabletop)
  MEDIUM,   // 480.dp .. < 900.dp (Phones portrait, standard tablets, Chromebooks)
  EXPANDED, // >= 900.dp (Large tablets portrait, 1080p/4K desktop monitors)
}

enum class DeviceFormFactor(val displayName: String) {
  PHONE("Phone"),
  FOLDABLE("Foldable"),
  TABLET("Tablet"),
  CHROMEBOOK_DESKTOP("Chromebook / Desktop"),
  ANDROID_TV("Android TV"),
  EXTERNAL_MONITOR("External Display"),
}

enum class NavigationLayoutType {
  BOTTOM_BAR,       // Compact width & not compact height (standard portrait phone)
  NAVIGATION_RAIL,  // Medium/Expanded width OR compact height (landscape phone, tablet, foldable, TV)
  PERMANENT_DRAWER, // Ultra-wide Desktop / Chromebook / TV (> 1120.dp and !isCompactHeight)
}

enum class DensityBucket(val label: String, val scaleFactor: Float) {
  LDPI("ldpi (~120 dpi)", 0.75f),
  MDPI("mdpi (~160 dpi)", 1.0f),
  TVDPI("tvdpi (~213 dpi)", 1.33f),
  HDPI("hdpi (~240 dpi)", 1.5f),
  XHDPI("xhdpi (~320 dpi)", 2.0f),
  XXHDPI("xxhdpi (~480 dpi)", 3.0f),
  XXXHDPI("xxxhdpi (~640 dpi)", 4.0f),
  CUSTOM("Custom DPI", 1.0f),
}

@Immutable
data class AdaptiveWindowProfile(
  val widthDp: Float,
  val heightDp: Float,
  val density: Float,
  val fontScale: Float,
  val densityDpi: Int,
  val densityBucket: DensityBucket,
  val widthSizeClass: WindowWidthSizeClass,
  val heightSizeClass: WindowHeightSizeClass,
  val formFactor: DeviceFormFactor,
  val navigationLayout: NavigationLayoutType,
  val isLandscape: Boolean,
  val isTelevision: Boolean,
  val isDesktopOrChromebook: Boolean,
  val isFoldablePostureLikely: Boolean,
  val isSplitScreenOrMultiWindow: Boolean,
  val isCompactWidth: Boolean,
  val isCompactHeight: Boolean,
  val isExpandedWidth: Boolean,
  val horizontalContentPaddingDp: Dp,
  val libraryGridMinCardWidthDp: Dp,
  val sidebarWidthDp: Dp,
  val inlinePersistentSidebar: Boolean,
  val minInteractiveTargetDp: Dp,
  val focusBorderWidthDp: Dp,
  val uiTypographyScale: Float,
  val supportsKeyboardShortcuts: Boolean = true,
  val supportsPointerHover: Boolean = true,
  val prefersDpadFocus: Boolean = isTelevision,
) {
  val isTv: Boolean get() = isTelevision
  val densityScale: Float get() = density
  val typographyScaleFactor: Float get() = uiTypographyScale
  val aspectRatio: Float
    get() {
      val minDim = minOf(widthDp, heightDp)
      val maxDim = maxOf(widthDp, heightDp)
      return if (minDim > 0f) maxDim / minDim else 1f
    }
}

val LocalAdaptiveWindowProfile = compositionLocalOf {
  AdaptiveWindowProfileEngine.computeProfile(
    widthDp = 411f,
    heightDp = 891f,
    density = 2.625f,
    fontScale = 1.0f,
    densityDpi = 420,
    isTelevision = false,
    isChromeOsOrDesktop = false,
    hasHingeSensor = false,
  )
}

/**
 * Pure, deterministic engine that classifies any Android screen, window size, DPI bucket,
 * font scale, or form factor (Phone, Tablet, Foldable, Chromebook/Googlebook, Android TV, External Monitor)
 * into concrete adaptive layout tokens.
 */
object AdaptiveWindowProfileEngine {

  fun classifyWidth(widthDp: Float): WindowWidthSizeClass = when {
    widthDp < 600f -> WindowWidthSizeClass.COMPACT
    widthDp < 840f -> WindowWidthSizeClass.MEDIUM
    else -> WindowWidthSizeClass.EXPANDED
  }

  fun classifyHeight(heightDp: Float): WindowHeightSizeClass = when {
    heightDp < 480f -> WindowHeightSizeClass.COMPACT
    heightDp < 900f -> WindowHeightSizeClass.MEDIUM
    else -> WindowHeightSizeClass.EXPANDED
  }

  fun classifyDensityBucket(densityDpi: Int): DensityBucket = when {
    densityDpi <= 135 -> DensityBucket.LDPI
    densityDpi in 136..185 -> DensityBucket.MDPI
    densityDpi in 186..225 -> DensityBucket.TVDPI
    densityDpi in 226..280 -> DensityBucket.HDPI
    densityDpi in 281..400 -> DensityBucket.XHDPI
    densityDpi in 401..560 -> DensityBucket.XXHDPI
    densityDpi > 560 -> DensityBucket.XXXHDPI
    else -> DensityBucket.CUSTOM
  }

  fun detectFormFactor(
    widthDp: Float,
    heightDp: Float,
    isTelevision: Boolean,
    isChromeOsOrDesktop: Boolean,
    hasHingeSensor: Boolean,
    isExternalDisplay: Boolean = false,
  ): DeviceFormFactor {
    if (isTelevision) return DeviceFormFactor.ANDROID_TV
    if (isExternalDisplay) return DeviceFormFactor.EXTERNAL_MONITOR
    if (isChromeOsOrDesktop) return DeviceFormFactor.CHROMEBOOK_DESKTOP

    val minDim = minOf(widthDp, heightDp)
    val maxDim = maxOf(widthDp, heightDp)
    val aspectRatio = if (minDim > 0f) maxDim / minDim else 1.7f

    // Unfolded book-style foldables have minDim >= 520dp with a hardware hinge sensor,
    // or near-square aspect ratios (1.0 .. 1.38) with minDim in 560..840dp.
    // When folded on the narrow outer cover screen (minDim < 520dp), use the compact PHONE profile.
    if ((hasHingeSensor && minDim >= 520f) || (minDim in 560f..840f && aspectRatio <= 1.38f)) {
      return DeviceFormFactor.FOLDABLE
    }

    return if (minDim >= 600f) {
      DeviceFormFactor.TABLET
    } else {
      DeviceFormFactor.PHONE
    }
  }

  fun computeProfile(
    widthDp: Float,
    heightDp: Float,
    density: Float = -1f,
    fontScale: Float = 1.0f,
    densityDpi: Int = 420,
    isTelevision: Boolean = false,
    isChromeOsOrDesktop: Boolean = false,
    isPcOrDesktop: Boolean = false,
    hasHingeSensor: Boolean = false,
    hasHingeFeature: Boolean = false,
    isExternalDisplay: Boolean = false,
    hasTouchscreen: Boolean = !isTelevision,
    hasHardwareKeyboard: Boolean = false,
    isInMultiWindowMode: Boolean = false,
    screenWidthDpFromConfig: Int = widthDp.toInt(),
    screenHeightDpFromConfig: Int = heightDp.toInt(),
  ): AdaptiveWindowProfile {
    val resolvedDesktop = isChromeOsOrDesktop || isPcOrDesktop
    val resolvedHinge = hasHingeSensor || hasHingeFeature
    val resolvedDensity = if (density > 0f) density else (densityDpi / 160f)
    val safeWidth = widthDp.coerceAtLeast(240f)
    val safeHeight = heightDp.coerceAtLeast(240f)
    val safeDensity = resolvedDensity.coerceIn(0.65f, 5.0f)
    val safeFontScale = fontScale.coerceIn(0.8f, 2.2f)

    val widthClass = classifyWidth(safeWidth)
    val heightClass = classifyHeight(safeHeight)
    val densityBucket = classifyDensityBucket(densityDpi)
    val formFactor = detectFormFactor(
      widthDp = safeWidth,
      heightDp = safeHeight,
      isTelevision = isTelevision,
      isChromeOsOrDesktop = resolvedDesktop,
      hasHingeSensor = resolvedHinge,
      isExternalDisplay = isExternalDisplay,
    )

    val isLandscape = safeWidth > safeHeight
    val isCompactWidth = widthClass == WindowWidthSizeClass.COMPACT
    val isCompactHeight = heightClass == WindowHeightSizeClass.COMPACT
    val isExpandedWidth = widthClass == WindowWidthSizeClass.EXPANDED ||
      (widthClass == WindowWidthSizeClass.MEDIUM && safeWidth >= 640f)

    // Use NavigationRail on Medium/Expanded width OR on Compact height (landscape phone) so bottom bar doesn't eat vertical space
    val navigationLayout = when {
      (isTelevision || resolvedDesktop) && safeWidth >= 1040f && !isCompactHeight -> NavigationLayoutType.PERMANENT_DRAWER
      isExpandedWidth || widthClass == WindowWidthSizeClass.MEDIUM || isCompactHeight || isTelevision -> NavigationLayoutType.NAVIGATION_RAIL
      else -> NavigationLayoutType.BOTTOM_BAR
    }

    val horizontalPadding = when {
      isTelevision -> 40.dp
      safeWidth >= 1200f -> 36.dp
      isExpandedWidth -> 24.dp
      isCompactWidth && safeWidth < 360f -> 10.dp
      else -> 16.dp
    }

    val gridMinCardWidth = when {
      isTelevision -> 228.dp
      safeWidth >= 1100f -> 208.dp
      isExpandedWidth -> 182.dp
      safeWidth < 360f -> 144.dp
      else -> 164.dp
    }

    val sidebarWidth = when {
      isTelevision -> 332.dp
      safeWidth >= 1100f -> 312.dp
      isExpandedWidth -> 284.dp
      else -> (safeWidth * 0.82f).coerceIn(236f, 300f).dp
    }

    val inlinePersistentSidebar = safeWidth >= 720f && !isCompactHeight

    val minInteractiveTarget = when {
      isTelevision -> 56.dp
      else -> 48.dp
    }

    val focusBorderWidth = if (isTelevision) 3.dp else 2.dp
    // 10-foot TV UI scales typography up for distance readability
    val uiTypographyScale = if (isTelevision) 1.14f else 1.0f

    val isSplitScreen = isInMultiWindowMode ||
      (kotlin.math.abs(safeWidth - screenWidthDpFromConfig) > 48f) ||
      (kotlin.math.abs(safeHeight - screenHeightDpFromConfig) > 48f) ||
      (safeWidth < 500f && safeHeight < 500f)

    return AdaptiveWindowProfile(
      widthDp = safeWidth,
      heightDp = safeHeight,
      density = safeDensity,
      fontScale = safeFontScale,
      densityDpi = densityDpi,
      densityBucket = densityBucket,
      widthSizeClass = widthClass,
      heightSizeClass = heightClass,
      formFactor = formFactor,
      navigationLayout = navigationLayout,
      isLandscape = isLandscape,
      isTelevision = isTelevision,
      isDesktopOrChromebook = resolvedDesktop,
      isFoldablePostureLikely = formFactor == DeviceFormFactor.FOLDABLE,
      isSplitScreenOrMultiWindow = isSplitScreen,
      isCompactWidth = isCompactWidth,
      isCompactHeight = isCompactHeight,
      isExpandedWidth = isExpandedWidth,
      horizontalContentPaddingDp = horizontalPadding,
      libraryGridMinCardWidthDp = gridMinCardWidth,
      sidebarWidthDp = sidebarWidth,
      inlinePersistentSidebar = inlinePersistentSidebar,
      minInteractiveTargetDp = minInteractiveTarget,
      focusBorderWidthDp = focusBorderWidth,
      uiTypographyScale = uiTypographyScale,
      supportsKeyboardShortcuts = true,
      supportsPointerHover = resolvedDesktop || hasHardwareKeyboard || !isCompactWidth,
      prefersDpadFocus = isTelevision || !hasTouchscreen,
    )
  }

  fun detectSystemCapabilities(context: Context, configuration: Configuration): SystemHardwareCapabilities {
    val pm = context.packageManager
    val uiModeType = configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
    val isTv = uiModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
      pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
      pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION)

    val isChromeOsOrDesktop = (uiModeType == Configuration.UI_MODE_TYPE_DESK) ||
      pm.hasSystemFeature("org.chromium.arc") ||
      pm.hasSystemFeature("org.chromium.arc.device_management") ||
      (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && pm.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT))

    val hasHingeSensor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
      pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)

    val hasTouchscreen = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    val hasHardwareKeyboard = configuration.keyboard == Configuration.KEYBOARD_QWERTY &&
      configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO

    return SystemHardwareCapabilities(
      isTelevision = isTv,
      isChromeOsOrDesktop = isChromeOsOrDesktop,
      hasHingeSensor = hasHingeSensor,
      hasTouchscreen = hasTouchscreen,
      hasHardwareKeyboard = hasHardwareKeyboard,
    )
  }
}

data class SystemHardwareCapabilities(
  val isTelevision: Boolean,
  val isChromeOsOrDesktop: Boolean,
  val hasHingeSensor: Boolean,
  val hasTouchscreen: Boolean,
  val hasHardwareKeyboard: Boolean,
)

@Composable
fun rememberAdaptiveWindowProfile(
  maxWidthDp: Float,
  maxHeightDp: Float,
): AdaptiveWindowProfile {
  val context = LocalContext.current
  val configuration = LocalConfiguration.current
  val density = LocalDensity.current

  val capabilities = remember(context, configuration.uiMode, configuration.keyboard, configuration.hardKeyboardHidden) {
    AdaptiveWindowProfileEngine.detectSystemCapabilities(context, configuration)
  }

  return remember(
    maxWidthDp,
    maxHeightDp,
    density.density,
    density.fontScale,
    configuration.densityDpi,
    configuration.screenWidthDp,
    configuration.screenHeightDp,
    capabilities,
  ) {
    AdaptiveWindowProfileEngine.computeProfile(
      widthDp = maxWidthDp,
      heightDp = maxHeightDp,
      density = density.density,
      fontScale = density.fontScale,
      densityDpi = configuration.densityDpi,
      isTelevision = capabilities.isTelevision,
      isChromeOsOrDesktop = capabilities.isChromeOsOrDesktop,
      hasHingeSensor = capabilities.hasHingeSensor,
      screenWidthDpFromConfig = configuration.screenWidthDp,
      screenHeightDpFromConfig = configuration.screenHeightDp,
    )
  }
}

@Composable
fun ProvideAdaptiveWindowProfile(
  profile: AdaptiveWindowProfile,
  content: @Composable () -> Unit,
) {
  CompositionLocalProvider(LocalAdaptiveWindowProfile provides profile, content = content)
}

/**
 * Adds visible focus outline ring for D-pad / TV remote / Chromebook Tab navigation
 * without altering standard touch behavior.
 */
fun Modifier.adaptiveFocusableHighlight(
  shape: Shape = RoundedCornerShape(16.dp),
  focusColor: Color? = null,
): Modifier = composed {
  val profile = LocalAdaptiveWindowProfile.current
  var isFocused by remember { mutableStateOf(false) }
  val resolvedColor = focusColor ?: MaterialTheme.colorScheme.primary
  val borderColor by animateColorAsState(
    targetValue = if (isFocused) resolvedColor else Color.Transparent,
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "focusRingColor",
  )

  this
    .onFocusChanged { state -> isFocused = state.isFocused }
    .then(
      if (isFocused) {
        Modifier.border(
          width = profile.focusBorderWidthDp,
          color = borderColor,
          shape = shape,
        )
      } else {
        Modifier
      },
    )
}

/**
 * Universal Keyboard & D-Pad Shortcut Action model for Chromebooks, physical keyboards, and Android TV remotes.
 */
sealed interface WorkspaceShortcutAction {
  data object Undo : WorkspaceShortcutAction
  data object Redo : WorkspaceShortcutAction
  data object NextPage : WorkspaceShortcutAction
  data object PreviousPage : WorkspaceShortcutAction
  data class PanCanvas(val dxDp: Float, val dyDp: Float) : WorkspaceShortcutAction
  data object ZoomIn : WorkspaceShortcutAction
  data object ZoomOut : WorkspaceShortcutAction
  data object ZoomReset100 : WorkspaceShortcutAction
  data object ZoomFitPage : WorkspaceShortcutAction
  data class SelectTool(val tool: EditorTool) : WorkspaceShortcutAction
  data object TogglePageSidebar : WorkspaceShortcutAction
  data object ToggleReadOnly : WorkspaceShortcutAction
  data object OpenExportShare : WorkspaceShortcutAction
  data object OpenAudioRecording : WorkspaceShortcutAction
  data object OpenFlashcards : WorkspaceShortcutAction
  data object ClearSelectionOrDismiss : WorkspaceShortcutAction
}

object WorkspaceKeyShortcutResolver {

  fun resolveAndroidKeyDown(
    keyCode: Int,
    isCtrlOrMetaPressed: Boolean,
    isShiftPressed: Boolean,
    isAltPressed: Boolean = false,
    isEditingTextField: Boolean = false,
  ): WorkspaceShortcutAction? = resolveAndroidKeyDown(
    keyCode = keyCode,
    isCtrlPressed = isCtrlOrMetaPressed,
    isMetaPressed = false,
    isShiftPressed = isShiftPressed,
    isAltPressed = isAltPressed,
    isEditingTextField = isEditingTextField,
  )

  /**
   * Resolves an Android native [KeyEvent] (for [android.view.View.onKeyDown] or Compose key handler)
   * into a deterministic [WorkspaceShortcutAction].
   */
  fun resolveAndroidKeyDown(
    keyCode: Int,
    isCtrlPressed: Boolean,
    isMetaPressed: Boolean,
    isShiftPressed: Boolean,
    isAltPressed: Boolean = false,
    isEditingTextField: Boolean = false,
  ): WorkspaceShortcutAction? {
    if (isEditingTextField && !isCtrlPressed && !isMetaPressed) {
      return null
    }
    val mod = isCtrlPressed || isMetaPressed

    // Ctrl / Cmd shortcuts (Chromebook, Desktop, External Keyboard)
    if (mod) {
      return when (keyCode) {
        KeyEvent.KEYCODE_Z -> if (isShiftPressed) WorkspaceShortcutAction.Redo else WorkspaceShortcutAction.Undo
        KeyEvent.KEYCODE_Y -> WorkspaceShortcutAction.Redo
        KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> WorkspaceShortcutAction.ZoomIn
        KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> WorkspaceShortcutAction.ZoomOut
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> {
          if (isShiftPressed) WorkspaceShortcutAction.ZoomFitPage else WorkspaceShortcutAction.ZoomReset100
        }
        KeyEvent.KEYCODE_B -> WorkspaceShortcutAction.TogglePageSidebar
        KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_E -> WorkspaceShortcutAction.OpenExportShare
        KeyEvent.KEYCODE_R -> WorkspaceShortcutAction.OpenAudioRecording
        else -> null
      }
    }

    // Non-modifier keys (Chromebook, Keyboard, D-Pad, Android TV Remote)
    return when (keyCode) {
      KeyEvent.KEYCODE_PAGE_DOWN,
      KeyEvent.KEYCODE_MEDIA_NEXT,
      KeyEvent.KEYCODE_CHANNEL_DOWN -> WorkspaceShortcutAction.NextPage

      KeyEvent.KEYCODE_PAGE_UP,
      KeyEvent.KEYCODE_MEDIA_PREVIOUS,
      KeyEvent.KEYCODE_CHANNEL_UP -> WorkspaceShortcutAction.PreviousPage

      KeyEvent.KEYCODE_DPAD_RIGHT -> {
        if (isShiftPressed || isAltPressed) WorkspaceShortcutAction.NextPage
        else WorkspaceShortcutAction.PanCanvas(dxDp = -64f, dyDp = 0f)
      }
      KeyEvent.KEYCODE_DPAD_LEFT -> {
        if (isShiftPressed || isAltPressed) WorkspaceShortcutAction.PreviousPage
        else WorkspaceShortcutAction.PanCanvas(dxDp = 64f, dyDp = 0f)
      }
      KeyEvent.KEYCODE_DPAD_DOWN -> {
        if (isShiftPressed || isAltPressed) WorkspaceShortcutAction.NextPage
        else WorkspaceShortcutAction.PanCanvas(dxDp = 0f, dyDp = -64f)
      }
      KeyEvent.KEYCODE_DPAD_UP -> {
        if (isShiftPressed || isAltPressed) WorkspaceShortcutAction.PreviousPage
        else WorkspaceShortcutAction.PanCanvas(dxDp = 0f, dyDp = 64f)
      }

      KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_P -> WorkspaceShortcutAction.SelectTool(EditorTool.PEN)
      KeyEvent.KEYCODE_2 -> WorkspaceShortcutAction.SelectTool(EditorTool.PENCIL)
      KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_H -> WorkspaceShortcutAction.SelectTool(EditorTool.HIGHLIGHTER)
      KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_E -> WorkspaceShortcutAction.SelectTool(EditorTool.ERASER)
      KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_S -> WorkspaceShortcutAction.SelectTool(EditorTool.SHAPE)
      KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_T -> WorkspaceShortcutAction.SelectTool(EditorTool.TAPE)
      KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_K -> WorkspaceShortcutAction.SelectTool(EditorTool.LASER)
      KeyEvent.KEYCODE_L -> WorkspaceShortcutAction.SelectTool(EditorTool.LASSO)
      KeyEvent.KEYCODE_X -> WorkspaceShortcutAction.SelectTool(EditorTool.TEXT)
      KeyEvent.KEYCODE_F -> WorkspaceShortcutAction.ZoomFitPage
      KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_ZOOM_IN -> WorkspaceShortcutAction.ZoomIn
      KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_ZOOM_OUT -> WorkspaceShortcutAction.ZoomOut
      KeyEvent.KEYCODE_ESCAPE -> WorkspaceShortcutAction.ClearSelectionOrDismiss
      else -> null
    }
  }

  fun resolveComposeKeyEvent(
    event: androidx.compose.ui.input.key.KeyEvent,
    isEditingTextField: Boolean = false,
  ): WorkspaceShortcutAction? {
    if (event.type != KeyEventType.KeyDown) return null
    return resolveAndroidKeyDown(
      keyCode = event.nativeKeyEvent.keyCode,
      isCtrlPressed = event.isCtrlPressed,
      isMetaPressed = event.isMetaPressed,
      isShiftPressed = event.isShiftPressed,
      isAltPressed = event.nativeKeyEvent.isAltPressed,
      isEditingTextField = isEditingTextField,
    )
  }
}
