package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Greatnotes Material 3 Expressive Palette — Archival Studio & Cobalt Ink
val InkCobalt40 = Color(0xFF1F4DD8)
val InkCobalt80 = Color(0xFFB5C7FF)
val InkCobaltContainerLight = Color(0xFFDCE4FF)
val OnInkCobaltContainerLight = Color(0xFF001849)
val InkCobaltContainerDark = Color(0xFF003594)
val OnInkCobaltContainerDark = Color(0xFFDCE4FF)

val WarmGold40 = Color(0xFF9E5A14)
val WarmGold80 = Color(0xFFFFC17C)
val WarmGoldContainerLight = Color(0xFFFFE0BE)
val OnWarmGoldContainerLight = Color(0xFF331800)
val WarmGoldContainerDark = Color(0xFF774100)
val OnWarmGoldContainerDark = Color(0xFFFFE0BE)

val StudioSage40 = Color(0xFF1F6B5C)
val StudioSage80 = Color(0xFF8CD7C6)
val StudioSageContainerLight = Color(0xFFB7F0E2)
val OnStudioSageContainerLight = Color(0xFF00201A)
val StudioSageContainerDark = Color(0xFF005144)
val OnStudioSageContainerDark = Color(0xFFB7F0E2)

val ErrorCrimsonLight = Color(0xFFBA1A1A)
val ErrorContainerLight = Color(0xFFFFDAD6)
val OnErrorContainerLight = Color(0xFF410002)
val ErrorCrimsonDark = Color(0xFFFFB4AB)
val ErrorContainerDark = Color(0xFF93000A)
val OnErrorContainerDark = Color(0xFFFFDAD6)

// Warm Stone Light Surfaces (Tonal Elevation Ladder)
val StudioBgLight = Color(0xFFF6F5F0)
val StudioSurfaceLight = Color(0xFFF6F5F0)
val StudioSurfaceLowestLight = Color(0xFFFFFFFF)
val StudioSurfaceLowLight = Color(0xFFF2F0EA)
val StudioSurfaceContainerLight = Color(0xFFECE9E2)
val StudioSurfaceHighLight = Color(0xFFE5E2DA)
val StudioSurfaceHighestLight = Color(0xFFDDDAD1)
val StudioOnSurfaceLight = Color(0xFF171A21)
val StudioOnSurfaceVariantLight = Color(0xFF474D5C)
val StudioOutlineLight = Color(0xFF767D8E)
val StudioOutlineVariantLight = Color(0xFFC8CCD6)

// Deep Ink Slate Dark Surfaces (Tonal Elevation Ladder)
val StudioBgDark = Color(0xFF10131A)
val StudioSurfaceDark = Color(0xFF10131A)
val StudioSurfaceLowestDark = Color(0xFF0B0E14)
val StudioSurfaceLowDark = Color(0xFF161A23)
val StudioSurfaceContainerDark = Color(0xFF1C212C)
val StudioSurfaceHighDark = Color(0xFF252B38)
val StudioSurfaceHighestDark = Color(0xFF2F3646)
val StudioOnSurfaceDark = Color(0xFFE8ECF5)
val StudioOnSurfaceVariantDark = Color(0xFFB7BFCE)
val StudioOutlineDark = Color(0xFF8891A3)
val StudioOutlineVariantDark = Color(0xFF394152)

// Paper & Cover Presets (Independent of App Light/Dark Theme)
object GreatnotesPaperColors {
  const val CRISP_WHITE: Long = 0xFFFFFFFFL
  const val WARM_IVORY: Long = 0xFFFBF8F1L
  const val ARCHIVAL_CREAM: Long = 0xFFF5EEDCL
  const val SOFT_SAGE: Long = 0xFFEFF5EFL
  const val STUDIO_NIGHT: Long = 0xFF1C2029L
  const val CHALKBOARD_SLATE: Long = 0xFF202A26L

  val allPresets: List<Pair<String, Long>> = listOf(
    "Crisp White" to CRISP_WHITE,
    "Warm Ivory" to WARM_IVORY,
    "Archival Cream" to ARCHIVAL_CREAM,
    "Soft Sage" to SOFT_SAGE,
    "Studio Night" to STUDIO_NIGHT,
    "Chalkboard" to CHALKBOARD_SLATE,
  )
}

object GreatnotesCoverPalette {
  val covers: List<Pair<String, Long>> = listOf(
    "cobalt" to 0xFF1E3A8AL,
    "terracotta" to 0xFFB45309L,
    "forest" to 0xFF14532DL,
    "plum" to 0xFF581C87L,
    "crimson" to 0xFF991B1BL,
    "slate" to 0xFF1E293BL,
    "teal" to 0xFF115E59L,
    "sand" to 0xFF92400EL,
  )

  fun colorFor(coverId: String): Color {
    val argb = covers.firstOrNull { it.first == coverId }?.second ?: 0xFF1E3A8AL
    return Color(argb)
  }
}

object GreatnotesFolderPalette {
  val colors: List<Long> = listOf(
    0xFF2563EBL, // Cobalt
    0xFFD97706L, // Amber
    0xFF059669L, // Emerald
    0xFF7C3AEDL, // Violet
    0xFFDC2626L, // Rose Red
    0xFF0891B2L, // Cyan
    0xFF475569L, // Slate
    0xFFDB2777L, // Berry
  )
}
