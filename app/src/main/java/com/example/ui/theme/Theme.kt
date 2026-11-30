package com.example.ui.theme

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val GreatnotesLightColorScheme = lightColorScheme(
  primary = InkCobalt40,
  onPrimary = Color.White,
  primaryContainer = InkCobaltContainerLight,
  onPrimaryContainer = OnInkCobaltContainerLight,
  secondary = WarmGold40,
  onSecondary = Color.White,
  secondaryContainer = WarmGoldContainerLight,
  onSecondaryContainer = OnWarmGoldContainerLight,
  tertiary = StudioSage40,
  onTertiary = Color.White,
  tertiaryContainer = StudioSageContainerLight,
  onTertiaryContainer = OnStudioSageContainerLight,
  error = ErrorCrimsonLight,
  onError = Color.White,
  errorContainer = ErrorContainerLight,
  onErrorContainer = OnErrorContainerLight,
  background = StudioBgLight,
  onBackground = StudioOnSurfaceLight,
  surface = StudioSurfaceLight,
  onSurface = StudioOnSurfaceLight,
  surfaceVariant = StudioSurfaceHighLight,
  onSurfaceVariant = StudioOnSurfaceVariantLight,
  outline = StudioOutlineLight,
  outlineVariant = StudioOutlineVariantLight,
  surfaceContainerLowest = StudioSurfaceLowestLight,
  surfaceContainerLow = StudioSurfaceLowLight,
  surfaceContainer = StudioSurfaceContainerLight,
  surfaceContainerHigh = StudioSurfaceHighLight,
  surfaceContainerHighest = StudioSurfaceHighestLight,
)

private val GreatnotesDarkColorScheme = darkColorScheme(
  primary = InkCobalt80,
  onPrimary = OnInkCobaltContainerLight,
  primaryContainer = InkCobaltContainerDark,
  onPrimaryContainer = OnInkCobaltContainerDark,
  secondary = WarmGold80,
  onSecondary = OnWarmGoldContainerLight,
  secondaryContainer = WarmGoldContainerDark,
  onSecondaryContainer = OnWarmGoldContainerDark,
  tertiary = StudioSage80,
  onTertiary = OnStudioSageContainerLight,
  tertiaryContainer = StudioSageContainerDark,
  onTertiaryContainer = OnStudioSageContainerDark,
  error = ErrorCrimsonDark,
  onError = OnErrorContainerLight,
  errorContainer = ErrorContainerDark,
  onErrorContainer = OnErrorContainerDark,
  background = StudioBgDark,
  onBackground = StudioOnSurfaceDark,
  surface = StudioSurfaceDark,
  onSurface = StudioOnSurfaceDark,
  surfaceVariant = StudioSurfaceHighDark,
  onSurfaceVariant = StudioOnSurfaceVariantDark,
  outline = StudioOutlineDark,
  outlineVariant = StudioOutlineVariantDark,
  surfaceContainerLowest = StudioSurfaceLowestDark,
  surfaceContainerLow = StudioSurfaceLowDark,
  surfaceContainer = StudioSurfaceContainerDark,
  surfaceContainerHigh = StudioSurfaceHighDark,
  surfaceContainerHighest = StudioSurfaceHighestDark,
)

// Material 3 Expressive Shapes — bold rounded containers & soft squircles (default on Android 7+)
val GreatnotesShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp),
  small = RoundedCornerShape(14.dp),
  medium = RoundedCornerShape(20.dp),
  large = RoundedCornerShape(28.dp),
  extraLarge = RoundedCornerShape(36.dp),
)

// First Version of Material UI (Material Design 1) fallback shapes — crisp 2dp / 4dp corners
val Material1FallbackShapes = Shapes(
  extraSmall = RoundedCornerShape(2.dp),
  small = RoundedCornerShape(2.dp),
  medium = RoundedCornerShape(4.dp),
  large = RoundedCornerShape(4.dp),
  extraLarge = RoundedCornerShape(6.dp),
)

// First Version of Material UI (Material Design 1) fallback color palettes
private val Material1LightColorScheme = lightColorScheme(
  primary = Color(0xFF3F51B5),
  onPrimary = Color.White,
  primaryContainer = Color(0xFFC5CAE9),
  onPrimaryContainer = Color(0xFF1A237E),
  secondary = Color(0xFFFF9800),
  onSecondary = Color.Black,
  secondaryContainer = Color(0xFFFFE0B2),
  onSecondaryContainer = Color(0xFFE65100),
  tertiary = Color(0xFF009688),
  onTertiary = Color.White,
  tertiaryContainer = Color(0xFFB2DFDB),
  onTertiaryContainer = Color(0xFF004D40),
  error = Color(0xFFD32F2F),
  onError = Color.White,
  errorContainer = Color(0xFFFFCDD2),
  onErrorContainer = Color(0xFFB71C1C),
  background = Color(0xFFFAFAFA),
  onBackground = Color(0xFF212121),
  surface = Color(0xFFFFFFFF),
  onSurface = Color(0xFF212121),
  surfaceVariant = Color(0xFFEEEEEE),
  onSurfaceVariant = Color(0xFF616161),
  outline = Color(0xFFBDBDBD),
  outlineVariant = Color(0xFFE0E0E0),
  surfaceContainerLowest = Color(0xFFFFFFFF),
  surfaceContainerLow = Color(0xFFF5F5F5),
  surfaceContainer = Color(0xFFEEEEEE),
  surfaceContainerHigh = Color(0xFFE8E8E8),
  surfaceContainerHighest = Color(0xFFE0E0E0),
)

private val Material1DarkColorScheme = darkColorScheme(
  primary = Color(0xFF7986CB),
  onPrimary = Color(0xFF1A237E),
  primaryContainer = Color(0xFF303F9F),
  onPrimaryContainer = Color(0xFFE8EAF6),
  secondary = Color(0xFFFFB74D),
  onSecondary = Color(0xFF212121),
  secondaryContainer = Color(0xFFF57C00),
  onSecondaryContainer = Color(0xFFFFF3E0),
  tertiary = Color(0xFF4DB6AC),
  onTertiary = Color(0xFF00332C),
  tertiaryContainer = Color(0xFF00695C),
  onTertiaryContainer = Color(0xFFE0F2F1),
  error = Color(0xFFEF9A9A),
  onError = Color(0xFF7F0000),
  errorContainer = Color(0xFFC62828),
  onErrorContainer = Color(0xFFFFEBEE),
  background = Color(0xFF303030),
  onBackground = Color(0xFFFFFFFF),
  surface = Color(0xFF424242),
  onSurface = Color(0xFFFFFFFF),
  surfaceVariant = Color(0xFF4F4F4F),
  onSurfaceVariant = Color(0xFFBDBDBD),
  outline = Color(0xFF757575),
  outlineVariant = Color(0xFF616161),
  surfaceContainerLowest = Color(0xFF212121),
  surfaceContainerLow = Color(0xFF303030),
  surfaceContainer = Color(0xFF3A3A3A),
  surfaceContainerHigh = Color(0xFF424242),
  surfaceContainerHighest = Color(0xFF4F4F4F),
)

// Material 3 Expressive Spring Physics tokens (used for chrome UI, never blocking canvas ink)
object ExpressiveMotion {
  fun <T> spatialSpring(): SpringSpec<T> = spring(
    dampingRatio = 0.75f,
    stiffness = 380f,
  )

  fun <T> fastSpatialSpring(): SpringSpec<T> = spring(
    dampingRatio = 0.8f,
    stiffness = 650f,
  )

  fun <T> effectsSpring(): SpringSpec<T> = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 700f,
  )
}

enum class AppThemeMode {
  SYSTEM,
  LIGHT,
  DARK,
}

/**
 * UI Design System preference:
 * - [MATERIAL_3_EXPRESSIVE]: Default on Android 7.0+ (API 24+) with expressive shapes, tonal surfaces, and spring motion.
 * - [MATERIAL_1_FALLBACK]: Classic First Version of Material UI fallback with crisp 4dp corners and classic Material palette.
 */
enum class MaterialDesignStyle(
  val displayName: String,
  val subtitle: String,
) {
  MATERIAL_3_EXPRESSIVE(
    displayName = "Material 3 Expressive",
    subtitle = "Default expressive shapes, tonal hierarchy, and dynamic motion (Android 7+).",
  ),
  MATERIAL_1_FALLBACK(
    displayName = "Material UI v1 (Fallback)",
    subtitle = "Classic first-generation Material UI with crisp 4dp corners and high-contrast bars.",
  ),
}

object MaterialDesignStyleEngine {
  const val MIN_SUPPORTED_ANDROID_API: Int = Build.VERSION_CODES.N // Android 7.0 (API 24)

  /**
   * Resolves the effective UI design style for the given Android API level and user preference.
   * Uses Material 3 Expressive by default on Android 7+ (API 24+), falling back to Material UI v1
   * when explicitly selected or if expressive rendering is unavailable.
   */
  fun resolveEffectiveStyle(
    requestedStyle: MaterialDesignStyle = MaterialDesignStyle.MATERIAL_3_EXPRESSIVE,
    apiLevel: Int = Build.VERSION.SDK_INT,
    expressiveSupported: Boolean = apiLevel >= MIN_SUPPORTED_ANDROID_API,
  ): MaterialDesignStyle {
    if (!expressiveSupported) return MaterialDesignStyle.MATERIAL_1_FALLBACK
    return requestedStyle
  }
}

val LocalMaterialDesignStyle = androidx.compose.runtime.staticCompositionLocalOf {
  MaterialDesignStyle.MATERIAL_3_EXPRESSIVE
}

@Composable
fun GreatnotesTheme(
  themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  dynamicColor: Boolean = false,
  designStyle: MaterialDesignStyle = MaterialDesignStyle.MATERIAL_3_EXPRESSIVE,
  typographyScale: Float = 1.0f,
  content: @Composable () -> Unit,
) {
  val darkTheme = when (themeMode) {
    AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    AppThemeMode.LIGHT -> false
    AppThemeMode.DARK -> true
  }

  val context = LocalContext.current
  val configuration = androidx.compose.ui.platform.LocalConfiguration.current
  val isTvUiMode = (configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
    android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
  val effectiveScale = if (typographyScale != 1.0f) typographyScale else if (isTvUiMode) 1.14f else 1.0f

  val effectiveDesignStyle = MaterialDesignStyleEngine.resolveEffectiveStyle(
    requestedStyle = designStyle,
    apiLevel = Build.VERSION.SDK_INT,
  )

  val colorScheme = when {
    effectiveDesignStyle == MaterialDesignStyle.MATERIAL_1_FALLBACK -> {
      if (darkTheme) Material1DarkColorScheme else Material1LightColorScheme
    }
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    darkTheme -> GreatnotesDarkColorScheme
    else -> GreatnotesLightColorScheme
  }

  val shapes = when (effectiveDesignStyle) {
    MaterialDesignStyle.MATERIAL_3_EXPRESSIVE -> GreatnotesShapes
    MaterialDesignStyle.MATERIAL_1_FALLBACK -> Material1FallbackShapes
  }

  androidx.compose.runtime.CompositionLocalProvider(
    LocalMaterialDesignStyle provides effectiveDesignStyle,
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = GreatnotesTypography.scaledBy(effectiveScale),
      shapes = shapes,
      content = content,
    )
  }
}

