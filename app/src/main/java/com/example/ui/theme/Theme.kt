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

// Material 3 Expressive Shapes — bold rounded containers & soft squircles
val GreatnotesShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp),
  small = RoundedCornerShape(14.dp),
  medium = RoundedCornerShape(20.dp),
  large = RoundedCornerShape(28.dp),
  extraLarge = RoundedCornerShape(36.dp),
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

@Composable
fun GreatnotesTheme(
  themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  dynamicColor: Boolean = false,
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

  val colorScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    darkTheme -> GreatnotesDarkColorScheme
    else -> GreatnotesLightColorScheme
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = GreatnotesTypography.scaledBy(effectiveScale),
    shapes = GreatnotesShapes,
    content = content,
  )
}

