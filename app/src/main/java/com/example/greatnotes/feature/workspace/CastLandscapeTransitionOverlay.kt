package com.example.greatnotes.feature.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.display.CastOrientationTransitionEngine

/**
 * Full-screen device loading overlay displayed during the 4-step **Horizontal Casting** sequence:
 *
 * - **Steps 1–2 (`isDocumentLoadingStage = false`)**: Visible while the phone rotates to horizontal
 *   and confirms horizontal orientation (retrying every 0.25s up to 8 times). Rotates `"Loading"`
 *   by **-90°** when entering from vertical/portrait mode while the casted display mirrors the phone.
 * - **Step 3 (`isDocumentLoadingStage = true`)**: Document Loading Screen shown on BOTH device and
 *   shared display while notes load and device orientation unlocks after 1 second back to portrait.
 */
@Composable
fun CastLandscapeTransitionLoadingOverlay(
  modifier: Modifier = Modifier,
  rotationDegrees: Float = CastOrientationTransitionEngine.LOADING_TEXT_ROTATION_DEGREES,
  isDocumentLoadingStage: Boolean = false,
) {
  val subtitle = if (isDocumentLoadingStage) {
    CastOrientationTransitionEngine.STEP_3_LOADING_DOCUMENT_SUBTITLE
  } else {
    CastOrientationTransitionEngine.STEP_1_2_ROTATING_SUBTITLE
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.inverseSurface)
      .clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = {},
      )
      .semantics {
        contentDescription = subtitle
      }
      .testTag("cast_landscape_loading_overlay"),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
      modifier = Modifier
        .padding(horizontal = 32.dp)
        .graphicsLayer {
          rotationZ = rotationDegrees
        },
    ) {
      CircularProgressIndicator(
        modifier = Modifier.size(36.dp),
        color = MaterialTheme.colorScheme.inversePrimary,
        strokeWidth = 3.dp,
      )
      Text(
        text = CastOrientationTransitionEngine.LOADING_TEXT_LABEL,
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.inverseOnSurface,
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag("cast_landscape_loading_text"),
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.78f),
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag("cast_landscape_loading_subtitle"),
      )
    }
  }
}
