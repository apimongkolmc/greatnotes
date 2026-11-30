package com.example.greatnotes.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.adaptive.LocalAdaptiveWindowProfile
import com.example.greatnotes.core.adaptive.adaptiveFocusableHighlight
import com.example.ui.theme.ExpressiveMotion

/**
 * Material 3 Expressive Floating Pill Toolbar — elevated container that frames tools
 * cleanly without obstructing writing space.
 */
@Composable
fun ExpressiveFloatingToolbar(
  modifier: Modifier = Modifier,
  containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
  scrollable: Boolean = false,
  content: @Composable RowScope.() -> Unit,
) {
  Surface(
    modifier = modifier,
    shape = CircleShape,
    color = containerColor,
    tonalElevation = 4.dp,
    shadowElevation = 6.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
  ) {
    val rowModifier = if (scrollable) {
      Modifier
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 8.dp, vertical = 6.dp)
    } else {
      Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
    }
    Row(
      modifier = rowModifier,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.CenterVertically,
      content = content,
    )
  }
}

/**
 * Material 3 Expressive Morphing Pill Chip — corner radius and container color morph
 * dynamically with spring physics when selected.
 */
@Composable
fun ExpressiveMorphingChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
) {
  val cornerRadius by animateDpAsState(
    targetValue = if (selected) 24.dp else 12.dp,
    animationSpec = ExpressiveMotion.spatialSpring(),
    label = "chipCornerMorph",
  )
  val containerColor by animateColorAsState(
    targetValue = if (selected) {
      MaterialTheme.colorScheme.primaryContainer
    } else {
      MaterialTheme.colorScheme.surfaceContainerLow
    },
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "chipColorMorph",
  )
  val contentColor by animateColorAsState(
    targetValue = if (selected) {
      MaterialTheme.colorScheme.onPrimaryContainer
    } else {
      MaterialTheme.colorScheme.onSurfaceVariant
    },
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "chipContentMorph",
  )

  val profile = LocalAdaptiveWindowProfile.current

  Surface(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .defaultMinSize(minWidth = profile.minInteractiveTargetDp, minHeight = if (profile.isTelevision) 48.dp else 40.dp)
      .adaptiveFocusableHighlight(RoundedCornerShape(cornerRadius))
      .clip(RoundedCornerShape(cornerRadius))
      .clickable(onClick = onClick),
    shape = RoundedCornerShape(cornerRadius),
    color = containerColor,
    border = if (selected) null else BorderStroke(
      width = 1.dp,
      color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
    ),
  ) {
    Row(
      modifier = Modifier
        .defaultMinSize(minHeight = if (profile.isTelevision) 48.dp else 40.dp)
        .padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = contentColor,
          modifier = Modifier.size(18.dp),
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Material 3 Expressive Connected Split Action Button — primary creation action paired
 * with a secondary dropdown trigger for additional document/folder types.
 */
@Composable
fun ExpressiveSplitActionButton(
  primaryLabel: String,
  onPrimaryClick: () -> Unit,
  onMenuClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val profile = LocalAdaptiveWindowProfile.current
  val btnHeight = if (profile.isTelevision) 56.dp else if (profile.isCompactHeight) 44.dp else 52.dp
  val leftShape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 8.dp, bottomEnd = 8.dp)
  val rightShape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp)

  Row(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(3.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Surface(
      modifier = Modifier
        .testTag("split_primary_create_button")
        .adaptiveFocusableHighlight(leftShape, Color.White)
        .clip(leftShape)
        .clickable(onClick = onPrimaryClick),
      shape = leftShape,
      color = MaterialTheme.colorScheme.primary,
      contentColor = MaterialTheme.colorScheme.onPrimary,
      shadowElevation = 4.dp,
    ) {
      Row(
        modifier = Modifier
          .defaultMinSize(minHeight = btnHeight)
          .padding(start = 18.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = null,
          modifier = Modifier.size(22.dp),
        )
        Text(
          text = primaryLabel,
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
        )
      }
    }

    Surface(
      modifier = Modifier
        .testTag("split_menu_create_button")
        .adaptiveFocusableHighlight(rightShape, Color.White)
        .clip(rightShape)
        .clickable(onClick = onMenuClick),
      shape = rightShape,
      color = MaterialTheme.colorScheme.primary,
      contentColor = MaterialTheme.colorScheme.onPrimary,
      shadowElevation = 4.dp,
    ) {
      Box(
        modifier = Modifier.size(width = profile.minInteractiveTargetDp, height = btnHeight),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.KeyboardArrowDown,
          contentDescription = "More create options",
          modifier = Modifier.size(22.dp),
        )
      }
    }
  }
}

/**
 * Connected Expressive Segmented Pill for compact 2-3 option switches (e.g. Grid/List).
 */
@Composable
fun ExpressiveSegmentedIconPair(
  firstIcon: ImageVector,
  firstContentDescription: String,
  firstSelected: Boolean,
  onFirstClick: () -> Unit,
  secondIcon: ImageVector,
  secondContentDescription: String,
  onSecondClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
  ) {
    Row(
      modifier = Modifier.padding(3.dp),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      SegmentIconButton(
        icon = firstIcon,
        contentDescription = firstContentDescription,
        selected = firstSelected,
        onClick = onFirstClick,
        tag = "segment_first_button",
      )
      SegmentIconButton(
        icon = secondIcon,
        contentDescription = secondContentDescription,
        selected = !firstSelected,
        onClick = onSecondClick,
        tag = "segment_second_button",
      )
    }
  }
}

@Composable
private fun SegmentIconButton(
  icon: ImageVector,
  contentDescription: String,
  selected: Boolean,
  onClick: () -> Unit,
  tag: String,
) {
  val profile = LocalAdaptiveWindowProfile.current
  val bg by animateColorAsState(
    targetValue = if (selected) MaterialTheme.colorScheme.surfaceContainerLowest else Color.Transparent,
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "segmentBg",
  )
  val tint by animateColorAsState(
    targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "segmentTint",
  )
  val buttonSize = if (profile.isTelevision) 48.dp else 40.dp
  Box(
    modifier = Modifier
      .testTag(tag)
      .minimumInteractiveComponentSize()
      .size(buttonSize)
      .adaptiveFocusableHighlight(CircleShape)
      .clip(CircleShape)
      .background(bg)
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = tint,
      modifier = Modifier.size(20.dp),
    )
  }
}

@Composable
fun ExpressiveEmptyStateCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  modifier: Modifier = Modifier,
  action: (@Composable () -> Unit)? = null,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 28.dp, vertical = 36.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(64.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(30.dp),
          )
        }
      }
      Spacer(modifier = Modifier.height(16.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (action != null) {
        Spacer(modifier = Modifier.height(20.dp))
        action()
      }
    }
  }
}
