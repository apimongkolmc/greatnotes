package com.example.greatnotes.feature.workspace

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.adaptive.LocalAdaptiveWindowProfile
import com.example.greatnotes.core.adaptive.adaptiveFocusableHighlight
import com.example.greatnotes.core.audio.AudioRecorderState
import com.example.greatnotes.core.designsystem.GreatnotesIcons
import com.example.greatnotes.core.handwriting.EditorTool
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.OpenTabSession
import com.example.greatnotes.core.model.ToolbarDockPosition
import com.example.greatnotes.core.model.ToolbarSection
import com.example.ui.theme.ExpressiveMotion

/**
 * First-row Document Top Bar with responsive Phone vs Tablet/Chromebook layout:
 * - **Phone (`useTabletTopBarAndTabs == false`)**:
 *   `[Back] [Document Title] [Share] [Hamburger ☰]`
 *   (Hamburger sits right next to Share and houses Cast View, Bookmark, Lock Editing, Pages & Outline.)
 * - **Tablet & High-DPI / Chromebook (`useTabletTopBarAndTabs == true`)**:
 *   `[Back] [Document Title] [Lasso icon] [Tools icon | Utilities icon] [Record icon] [Hamburger ☰] [Share]`
 *   (Lasso, Tools, Utilities, and Record icon buttons sit on the left side of the Hamburger Bar on the
 *   first row, while the second row displays open Document Tabs.)
 */
@Composable
fun WorkspaceTopBar(
  documentTitle: String,
  isShareEnabled: Boolean,
  onBackToHome: () -> Unit,
  onShareClick: () -> Unit,
  modifier: Modifier = Modifier,
  useTabletTopBarAndTabs: Boolean = false,
  activeSection: ToolbarSection = ToolbarSection.PEN_AND_TOOLS,
  isLassoSelected: Boolean = false,
  isReadOnly: Boolean = false,
  recorderState: AudioRecorderState = AudioRecorderState(),
  showSectionSelectors: Boolean = true,
  onLassoClick: () -> Unit = {},
  onSelectSection: (ToolbarSection) -> Unit = {},
  onRecordClick: () -> Unit = {},
  showPageSidebar: Boolean = false,
  isWhiteboard: Boolean = false,
  isTextDoc: Boolean = false,
  currentPageOneBased: Int = 1,
  totalPages: Int = 1,
  isBookmarked: Boolean = false,
  isExternalDisplayPresenting: Boolean = false,
  hasExternalDisplayConnected: Boolean = false,
  onToggleSidebar: () -> Unit = {},
  onPrevPage: () -> Unit = {},
  onNextPage: () -> Unit = {},
  onAddPageAfterCurrent: () -> Unit = {},
  onOpenExternalDisplay: () -> Unit = {},
  onToggleReadOnly: () -> Unit = {},
  onToggleBookmark: () -> Unit = {},
  onAddWhiteboardSticky: () -> Unit = {},
  onFitWhiteboardContent: () -> Unit = {},
  onCenterWhiteboardOrigin: () -> Unit = {},
) {
  val windowProfile = LocalAdaptiveWindowProfile.current
  val topBarInsets = WindowInsets.statusBars
    .union(WindowInsets.displayCutout)
    .union(WindowInsets.captionBar)

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 2.dp,
    modifier = modifier
      .fillMaxWidth()
      .testTag("workspace_top_bar"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .windowInsetsPadding(topBarInsets),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = if (windowProfile.isCompactHeight) 48.dp else 52.dp)
          .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBackToHome,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .adaptiveFocusableHighlight(CircleShape)
            .testTag("workspace_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back to Home",
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }

        Text(
          text = documentTitle.ifBlank { "Untitled Note" },
          style = if (useTabletTopBarAndTabs) {
            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
          } else {
            MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
          },
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Start,
          modifier = Modifier
            .weight(1f)
            .widthIn(min = 64.dp)
            .padding(horizontal = 6.dp)
            .testTag("workspace_document_title"),
        )

        if (useTabletTopBarAndTabs) {
          // Tablet & High-DPI / Chromebook: Lasso, Tools, Utilities, and Record icon buttons on the LEFT of Hamburger Bar
          Row(
            modifier = Modifier
              .padding(end = 4.dp)
              .testTag("tablet_top_bar_icon_controls"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            IconOnlyLassoButton(
              selected = isLassoSelected && !isReadOnly,
              enabled = !isReadOnly && !isTextDoc,
              onClick = onLassoClick,
            )
            if (showSectionSelectors) {
              IconOnlySectionTogglePill(
                activeSection = activeSection,
                onSelectSection = onSelectSection,
              )
            }
            IconOnlyRecordButton(
              isRecording = recorderState.isRecording,
              onClick = onRecordClick,
            )
          }

          WorkspaceHamburgerMenuButton(
            showPageSidebar = showPageSidebar,
            isWhiteboard = isWhiteboard,
            isTextDoc = isTextDoc,
            isReadOnly = isReadOnly,
            currentPageOneBased = currentPageOneBased,
            totalPages = totalPages,
            isBookmarked = isBookmarked,
            isExternalDisplayPresenting = isExternalDisplayPresenting,
            hasExternalDisplayConnected = hasExternalDisplayConnected,
            onToggleSidebar = onToggleSidebar,
            onPrevPage = onPrevPage,
            onNextPage = onNextPage,
            onAddPageAfterCurrent = onAddPageAfterCurrent,
            onOpenExternalDisplay = onOpenExternalDisplay,
            onToggleReadOnly = onToggleReadOnly,
            onToggleBookmark = onToggleBookmark,
            onAddWhiteboardSticky = onAddWhiteboardSticky,
            onFitWhiteboardContent = onFitWhiteboardContent,
            onCenterWhiteboardOrigin = onCenterWhiteboardOrigin,
          )

          IconButton(
            onClick = onShareClick,
            enabled = isShareEnabled,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .adaptiveFocusableHighlight(CircleShape)
              .testTag("workspace_export_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Share,
              contentDescription = "Share and export note",
              tint = if (isShareEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } else {
          // Phone UI: Share and Hamburger Bar side-by-side at the right of Row 1
          IconButton(
            onClick = onShareClick,
            enabled = isShareEnabled,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .adaptiveFocusableHighlight(CircleShape)
              .testTag("workspace_export_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Share,
              contentDescription = "Share and export note",
              tint = if (isShareEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          WorkspaceHamburgerMenuButton(
            showPageSidebar = showPageSidebar,
            isWhiteboard = isWhiteboard,
            isTextDoc = isTextDoc,
            isReadOnly = isReadOnly,
            currentPageOneBased = currentPageOneBased,
            totalPages = totalPages,
            isBookmarked = isBookmarked,
            isExternalDisplayPresenting = isExternalDisplayPresenting,
            hasExternalDisplayConnected = hasExternalDisplayConnected,
            onToggleSidebar = onToggleSidebar,
            onPrevPage = onPrevPage,
            onNextPage = onNextPage,
            onAddPageAfterCurrent = onAddPageAfterCurrent,
            onOpenExternalDisplay = onOpenExternalDisplay,
            onToggleReadOnly = onToggleReadOnly,
            onToggleBookmark = onToggleBookmark,
            onAddWhiteboardSticky = onAddWhiteboardSticky,
            onFitWhiteboardContent = onFitWhiteboardContent,
            onCenterWhiteboardOrigin = onCenterWhiteboardOrigin,
          )
        }
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }
  }
}

/**
 * Hamburger Menu button housing Casting, Bookmark, Lock Editing, Page Switching,
 * Pages & Outline sidebar toggle, Add Page, and Whiteboard actions.
 */
@Composable
private fun WorkspaceHamburgerMenuButton(
  showPageSidebar: Boolean,
  isWhiteboard: Boolean,
  isTextDoc: Boolean,
  isReadOnly: Boolean,
  currentPageOneBased: Int,
  totalPages: Int,
  isBookmarked: Boolean,
  isExternalDisplayPresenting: Boolean,
  hasExternalDisplayConnected: Boolean,
  onToggleSidebar: () -> Unit,
  onPrevPage: () -> Unit,
  onNextPage: () -> Unit,
  onAddPageAfterCurrent: () -> Unit,
  onOpenExternalDisplay: () -> Unit,
  onToggleReadOnly: () -> Unit,
  onToggleBookmark: () -> Unit,
  onAddWhiteboardSticky: () -> Unit,
  onFitWhiteboardContent: () -> Unit,
  onCenterWhiteboardOrigin: () -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }

  Box {
    IconButton(
      onClick = { expanded = true },
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .adaptiveFocusableHighlight(CircleShape)
        .testTag("top_toolbar_hamburger_menu_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Menu,
        contentDescription = "Document options menu",
        tint = if (showPageSidebar || expanded || isExternalDisplayPresenting || isReadOnly) {
          MaterialTheme.colorScheme.primary
        } else {
          MaterialTheme.colorScheme.onSurface
        },
      )
    }

    DropdownMenu(
      expanded = expanded,
      onDismissRequest = { expanded = false },
      modifier = Modifier.testTag("pages_hamburger_dropdown_menu"),
    ) {
      // Casting (External Display / Cast View)
      if (!isTextDoc) {
        DropdownMenuItem(
          text = {
            Text(
              text = when {
                isExternalDisplayPresenting -> "Cast View (Active)"
                hasExternalDisplayConnected -> "Cast View (Display Connected)"
                else -> "Cast View"
              },
              fontWeight = if (isExternalDisplayPresenting) FontWeight.SemiBold else FontWeight.Normal,
            )
          },
          leadingIcon = {
            Icon(
              imageVector = if (isExternalDisplayPresenting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
              contentDescription = null,
              tint = when {
                isExternalDisplayPresenting -> MaterialTheme.colorScheme.primary
                hasExternalDisplayConnected -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
              },
            )
          },
          onClick = {
            expanded = false
            onOpenExternalDisplay()
          },
          modifier = Modifier.testTag("external_display_button"),
        )
      }

      // Bookmark current page
      if (!isTextDoc && !isWhiteboard) {
        DropdownMenuItem(
          text = {
            Text(if (isBookmarked) "Remove Bookmark" else "Bookmark Page")
          },
          leadingIcon = {
            Icon(
              imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
              contentDescription = null,
              tint = if (isBookmarked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          },
          onClick = {
            expanded = false
            onToggleBookmark()
          },
          modifier = Modifier.testTag("bookmark_page_button"),
        )
      }

      // Lock Editing (Read-Only Mode)
      DropdownMenuItem(
        text = {
          Text(if (isReadOnly) "Unlock Editing" else "Lock Editing")
        },
        leadingIcon = {
          Icon(
            imageVector = if (isReadOnly) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
            contentDescription = null,
            tint = if (isReadOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        },
        onClick = {
          expanded = false
          onToggleReadOnly()
        },
        modifier = Modifier.testTag("tool_readonly_button"),
      )

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

      // Page Navigation & Outline
      if (!isWhiteboard && !isTextDoc) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          IconButton(
            onClick = onPrevPage,
            enabled = currentPageOneBased > 1,
            modifier = Modifier.testTag("header_prev_page_button"),
          ) {
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous page")
          }

          Text(
            text = if (totalPages <= 0) "Page 0 of 0" else "Page $currentPageOneBased of $totalPages",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
              .clip(RoundedCornerShape(8.dp))
              .clickable {
                expanded = false
                onToggleSidebar()
              }
              .padding(horizontal = 8.dp, vertical = 6.dp)
              .testTag("page_counter_button"),
          )

          IconButton(
            onClick = onNextPage,
            enabled = currentPageOneBased < totalPages,
            modifier = Modifier.testTag("header_next_page_button"),
          ) {
            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next page")
          }
        }
      }

      DropdownMenuItem(
        text = {
          Text(if (showPageSidebar) "Hide Pages & Outline" else "Pages & Outline")
        },
        leadingIcon = {
          Icon(Icons.Rounded.ViewSidebar, contentDescription = null)
        },
        onClick = {
          expanded = false
          onToggleSidebar()
        },
        modifier = Modifier.testTag("toggle_page_sidebar_button"),
      )

      if (!isWhiteboard && !isTextDoc && !isReadOnly) {
        DropdownMenuItem(
          text = { Text("Add Page After Current") },
          leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
          onClick = {
            expanded = false
            onAddPageAfterCurrent()
          },
          modifier = Modifier.testTag("hamburger_add_page_button"),
        )
      }

      if (isWhiteboard) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        DropdownMenuItem(
          text = { Text("Add Sticky Note") },
          leadingIcon = { Icon(Icons.Rounded.StickyNote2, contentDescription = null) },
          enabled = !isReadOnly,
          onClick = {
            expanded = false
            onAddWhiteboardSticky()
          },
          modifier = Modifier.testTag("whiteboard_sticky_note_button"),
        )
        DropdownMenuItem(
          text = { Text("Fit Whiteboard Content") },
          leadingIcon = { Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null) },
          onClick = {
            expanded = false
            onFitWhiteboardContent()
          },
        )
        DropdownMenuItem(
          text = { Text("Center on Origin") },
          leadingIcon = { Icon(Icons.Rounded.MyLocation, contentDescription = null) },
          onClick = {
            expanded = false
            onCenterWhiteboardOrigin()
          },
        )
      }
    }
  }
}

/**
 * Icon-only Lasso selector button (no text label).
 */
@Composable
private fun IconOnlyLassoButton(
  selected: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bg by animateColorAsState(
    targetValue = if (selected) {
      MaterialTheme.colorScheme.primaryContainer
    } else {
      MaterialTheme.colorScheme.surfaceContainerHigh
    },
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "lassoIconBg",
  )
  val fg by animateColorAsState(
    targetValue = if (selected) {
      MaterialTheme.colorScheme.onPrimaryContainer
    } else {
      MaterialTheme.colorScheme.onSurface
    },
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "lassoIconFg",
  )

  Surface(
    shape = CircleShape,
    color = bg,
    contentColor = fg,
    border = BorderStroke(
      width = if (selected) 1.5.dp else 1.dp,
      color = if (selected) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
      },
    ),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .adaptiveFocusableHighlight(CircleShape)
      .clip(CircleShape)
      .clickable(enabled = enabled, onClick = onClick)
      .testTag("section_bar_lasso_button"),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.size(40.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.Gesture,
        contentDescription = "Lasso selection tool",
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

/**
 * Icon-only segmented `[Tools | Utilities]` category selector pill (no text labels).
 */
@Composable
private fun IconOnlySectionTogglePill(
  activeSection: ToolbarSection,
  onSelectSection: (ToolbarSection) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    modifier = modifier.testTag("section_selector_group"),
  ) {
    Row(
      modifier = Modifier.padding(2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      ToolbarSection.entries.forEach { section ->
        val selected = activeSection == section
        val segBg by animateColorAsState(
          targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
          animationSpec = ExpressiveMotion.effectsSpring(),
          label = "secIconBg_${section.name}",
        )
        val segFg by animateColorAsState(
          targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
          animationSpec = ExpressiveMotion.effectsSpring(),
          label = "secIconFg_${section.name}",
        )
        val icon = when (section) {
          ToolbarSection.PEN_AND_TOOLS -> Icons.Rounded.Create
          ToolbarSection.UTILITIES -> Icons.Rounded.Widgets
        }
        val desc = when (section) {
          ToolbarSection.PEN_AND_TOOLS -> "Tools"
          ToolbarSection.UTILITIES -> "Utilities"
        }

        Surface(
          shape = CircleShape,
          color = segBg,
          contentColor = segFg,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .adaptiveFocusableHighlight(CircleShape)
            .clip(CircleShape)
            .clickable { onSelectSection(section) }
            .testTag("section_tab_${section.name.lowercase()}"),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .width(44.dp)
              .height(36.dp),
          ) {
            Icon(
              imageVector = icon,
              contentDescription = desc,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
  }
}

/**
 * Icon-only Record button (no text label).
 */
@Composable
private fun IconOnlyRecordButton(
  isRecording: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val recBg by animateColorAsState(
    targetValue = if (isRecording) {
      MaterialTheme.colorScheme.errorContainer
    } else {
      MaterialTheme.colorScheme.surfaceContainerHigh
    },
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "recordIconBg",
  )
  val recFg by animateColorAsState(
    targetValue = if (isRecording) {
      MaterialTheme.colorScheme.error
    } else {
      MaterialTheme.colorScheme.onSurface
    },
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "recordIconFg",
  )

  Surface(
    shape = CircleShape,
    color = recBg,
    contentColor = recFg,
    border = BorderStroke(
      width = if (isRecording) 1.5.dp else 1.dp,
      color = if (isRecording) {
        MaterialTheme.colorScheme.error
      } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
      },
    ),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .adaptiveFocusableHighlight(CircleShape)
      .clip(CircleShape)
      .clickable(onClick = onClick)
      .testTag("section_bar_record_button"),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.size(40.dp),
    ) {
      Icon(
        imageVector = if (isRecording) Icons.Rounded.FiberManualRecord else Icons.Rounded.Mic,
        contentDescription = if (isRecording) "Recording audio" else "Record audio note",
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

/**
 * Phone 2nd-row Secondary Top Bar:
 * - **Left**: `[Lasso]` icon button
 * - **Middle**: `[Tools | Utilities]` icon-only segmented pill
 * - **Right**: `[Record]` icon button
 * - Pages switching and sidebar button are removed from this row (moved into Hamburger Menu).
 */
@Composable
fun WorkspaceSectionBar(
  activeSection: ToolbarSection,
  isLassoSelected: Boolean,
  isReadOnly: Boolean,
  recorderState: AudioRecorderState,
  showSectionSelectors: Boolean,
  onLassoClick: () -> Unit,
  onSelectSection: (ToolbarSection) -> Unit,
  onRecordClick: () -> Unit,
  modifier: Modifier = Modifier,
  isTextDoc: Boolean = false,
) {
  val windowProfile = LocalAdaptiveWindowProfile.current

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    tonalElevation = 1.dp,
    modifier = modifier
      .fillMaxWidth()
      .testTag("workspace_section_bar"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = if (windowProfile.isCompactHeight) 44.dp else 48.dp)
          .padding(horizontal = 10.dp, vertical = 2.dp),
      ) {
        // Left: Lasso icon
        IconOnlyLassoButton(
          selected = isLassoSelected && !isReadOnly,
          enabled = !isReadOnly && !isTextDoc,
          onClick = onLassoClick,
          modifier = Modifier.align(Alignment.CenterStart),
        )

        // Middle: Tools & Utilities icons
        if (showSectionSelectors) {
          IconOnlySectionTogglePill(
            activeSection = activeSection,
            onSelectSection = onSelectSection,
            modifier = Modifier.align(Alignment.Center),
          )
        }

        // Right: Record icon
        IconOnlyRecordButton(
          isRecording = recorderState.isRecording,
          onClick = onRecordClick,
          modifier = Modifier.align(Alignment.CenterEnd),
        )
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
  }
}

/**
 * Tablet & High-DPI / Chromebook ("Googlebooks") 2nd-row Document Tabs Bar:
 * Replaces the phone category-selection row with open document tabs so users can switch
 * effortlessly between multiple open notebooks, PDFs, whiteboards, and documents.
 */
@Composable
fun WorkspaceTabletTabsBar(
  openTabs: List<OpenTabSession>,
  activeDocumentId: String?,
  onSelectTab: (String) -> Unit,
  onCloseTab: (String) -> Unit,
  onOpenNewTabFromLibrary: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    tonalElevation = 1.dp,
    modifier = modifier
      .fillMaxWidth()
      .testTag("workspace_tablet_tabs_bar"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        openTabs.forEach { tab ->
          val isActive = tab.documentId == activeDocumentId
          val tabBg by animateColorAsState(
            targetValue = if (isActive) {
              MaterialTheme.colorScheme.primaryContainer
            } else {
              MaterialTheme.colorScheme.surfaceContainerHigh
            },
            animationSpec = ExpressiveMotion.effectsSpring(),
            label = "tabletTabBg_${tab.documentId}",
          )
          val tabFg by animateColorAsState(
            targetValue = if (isActive) {
              MaterialTheme.colorScheme.onPrimaryContainer
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
            animationSpec = ExpressiveMotion.effectsSpring(),
            label = "tabletTabFg_${tab.documentId}",
          )
          val tabIcon = when (tab.documentType) {
            DocumentType.NOTEBOOK -> Icons.Rounded.MenuBook
            DocumentType.PDF -> Icons.Rounded.PictureAsPdf
            DocumentType.WHITEBOARD -> Icons.Rounded.Draw
            DocumentType.TEXT_DOC -> Icons.Rounded.Description
          }

          Surface(
            shape = RoundedCornerShape(14.dp),
            color = tabBg,
            contentColor = tabFg,
            border = BorderStroke(
              width = if (isActive) 1.5.dp else 1.dp,
              color = if (isActive) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
              },
            ),
            modifier = Modifier
              .heightIn(min = 38.dp)
              .widthIn(min = 112.dp, max = 230.dp)
              .adaptiveFocusableHighlight(RoundedCornerShape(14.dp))
              .clip(RoundedCornerShape(14.dp))
              .clickable { onSelectTab(tab.documentId) }
              .testTag("tablet_tab_${tab.documentId}"),
          ) {
            Row(
              modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = tabIcon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = tab.title.ifBlank { "Untitled" },
                style = MaterialTheme.typography.labelLarge.copy(
                  fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
              )
              if (openTabs.size > 1) {
                IconButton(
                  onClick = { onCloseTab(tab.documentId) },
                  modifier = Modifier
                    .size(30.dp)
                    .testTag("tablet_tab_close_${tab.documentId}"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close ${tab.title}",
                    modifier = Modifier.size(15.dp),
                  )
                }
              } else {
                Spacer(modifier = Modifier.width(6.dp))
              }
            }
          }
        }

        // Open another document in a new tab
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .adaptiveFocusableHighlight(CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onOpenNewTabFromLibrary)
            .testTag("tablet_tabs_add_button"),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(36.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = "Open another note in a tab",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
  }
}

/**
 * Section 3.3 Repositionable & Collapsible Floating Tools Toolbar.
 * Supports Top, Bottom, Left Corner, and Right Corner dock positions; collapses cleanly while
 * preserving the selected tool and section.
 *
 * Note: The Pen Settings button has been removed from this floating dock — tapping an already
 * selected tool opens its inline properties panel cleanly.
 */
@Composable
fun RepositionableToolsToolbar(
  activeSection: ToolbarSection,
  activeTool: EditorTool,
  dockPosition: ToolbarDockPosition,
  isCollapsed: Boolean,
  isReadOnly: Boolean,
  penColorArgb: Long,
  pencilColorArgb: Long,
  highlighterColorArgb: Long,
  shapeColorArgb: Long,
  tapeColorArgb: Long,
  laserColorArgb: Long,
  showElementsSheet: Boolean,
  showStudySheet: Boolean,
  onSelectTool: (EditorTool) -> Unit,
  onImportPhoto: () -> Unit,
  onSelectTextTool: () -> Unit,
  onInsertHyperlink: () -> Unit,
  onOpenStickers: () -> Unit,
  onOpenFlashcards: () -> Unit,
  onChangeDockPosition: (ToolbarDockPosition) -> Unit,
  onToggleCollapsed: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val windowProfile = LocalAdaptiveWindowProfile.current
  val isVerticalDock = dockPosition == ToolbarDockPosition.LEFT_CORNER ||
    dockPosition == ToolbarDockPosition.RIGHT_CORNER
  var showDockMenu by remember { mutableStateOf(false) }

  val maxDockHeight = (windowProfile.heightDp * 0.72f).coerceAtLeast(168f).dp
  val maxDockWidth = (windowProfile.widthDp - 20f).coerceAtLeast(180f).dp

  Surface(
    shape = RoundedCornerShape(26.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
    tonalElevation = 6.dp,
    shadowElevation = 6.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    modifier = modifier
      .then(
        if (isVerticalDock) {
          Modifier.heightIn(max = maxDockHeight)
        } else {
          Modifier.widthIn(max = maxDockWidth)
        },
      )
      .testTag("workspace_tool_dock"),
  ) {
    if (isCollapsed) {
      Row(
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        IconButton(
          onClick = onToggleCollapsed,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("toolbar_expand_button"),
        ) {
          Icon(
            imageVector = activeToolIcon(activeTool),
            contentDescription = "Expand toolbar (active: ${activeTool.label})",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onToggleCollapsed,
          modifier = Modifier.size(32.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.UnfoldMore,
            contentDescription = "Expand tools toolbar",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    } else {
      val toolButtons: @Composable () -> Unit = {
        when (activeSection) {
          ToolbarSection.PEN_AND_TOOLS -> {
            ToolbarToolButton(
              icon = Icons.Rounded.Create,
              label = "Pen",
              selected = !isReadOnly && activeTool == EditorTool.PEN,
              accentDotColor = Color(penColorArgb),
              tag = "tool_pen_button",
              onClick = { onSelectTool(EditorTool.PEN) },
            )
            ToolbarToolButton(
              icon = GreatnotesIcons.Pencil,
              label = "Pencil",
              selected = !isReadOnly && activeTool == EditorTool.PENCIL,
              accentDotColor = Color(pencilColorArgb),
              tag = "tool_pencil_button",
              onClick = { onSelectTool(EditorTool.PENCIL) },
            )
            ToolbarToolButton(
              icon = Icons.Rounded.Brush,
              label = "Highlighter",
              selected = !isReadOnly && activeTool == EditorTool.HIGHLIGHTER,
              accentDotColor = Color(highlighterColorArgb),
              tag = "tool_highlighter_button",
              onClick = { onSelectTool(EditorTool.HIGHLIGHTER) },
            )
            ToolbarToolButton(
              icon = GreatnotesIcons.Eraser,
              label = "Eraser",
              selected = !isReadOnly && activeTool == EditorTool.ERASER,
              tag = "tool_eraser_button",
              onClick = { onSelectTool(EditorTool.ERASER) },
            )
            ToolbarToolButton(
              icon = Icons.Rounded.Category,
              label = "Shape Builder",
              selected = !isReadOnly && activeTool == EditorTool.SHAPE,
              accentDotColor = Color(shapeColorArgb),
              tag = "tool_shape_button",
              onClick = { onSelectTool(EditorTool.SHAPE) },
            )
            ToolbarToolButton(
              icon = Icons.Rounded.VisibilityOff,
              label = "Tape",
              selected = !isReadOnly && activeTool == EditorTool.TAPE,
              accentDotColor = Color(tapeColorArgb),
              tag = "tool_tape_button",
              onClick = { onSelectTool(EditorTool.TAPE) },
            )
            ToolbarToolButton(
              icon = GreatnotesIcons.LaserPointer,
              label = "Laser Pointer",
              selected = activeTool == EditorTool.LASER,
              accentDotColor = Color(laserColorArgb),
              tag = "tool_laser_button",
              onClick = { onSelectTool(EditorTool.LASER) },
            )
          }

          ToolbarSection.UTILITIES -> {
            ToolbarToolButton(
              icon = Icons.Rounded.Image,
              label = "Photo Import",
              selected = false,
              tag = "tool_insert_image_button",
              onClick = onImportPhoto,
            )
            ToolbarToolButton(
              icon = Icons.Rounded.TextFields,
              label = "Text",
              selected = !isReadOnly && activeTool == EditorTool.TEXT,
              tag = "tool_text_button",
              onClick = onSelectTextTool,
            )
            ToolbarToolButton(
              icon = Icons.Rounded.AddLink,
              label = "Hyperlink",
              selected = false,
              tag = "tool_insert_link_button",
              onClick = onInsertHyperlink,
            )
            ToolbarToolButton(
              icon = Icons.Rounded.AutoAwesomeMosaic,
              label = "Stickers",
              selected = showElementsSheet,
              tag = "tool_elements_button",
              onClick = onOpenStickers,
            )
            ToolbarToolButton(
              icon = Icons.Rounded.School,
              label = "Flashcards",
              selected = showStudySheet,
              tag = "tool_flashcards_button",
              onClick = onOpenFlashcards,
            )
          }
        }

        // Toolbar Chrome Actions: Reposition Dock & Collapse (Pen Settings button removed)
        Box {
          ToolbarToolButton(
            icon = Icons.Rounded.Dock,
            label = "Move toolbar position",
            selected = showDockMenu,
            tag = "toolbar_reposition_button",
            onClick = { showDockMenu = true },
          )
          DropdownMenu(
            expanded = showDockMenu,
            onDismissRequest = { showDockMenu = false },
          ) {
            ToolbarDockPosition.entries.forEach { pos ->
              DropdownMenuItem(
                text = {
                  Text(
                    text = if (pos == dockPosition) "✓ ${pos.displayName}" else pos.displayName,
                    fontWeight = if (pos == dockPosition) FontWeight.SemiBold else FontWeight.Normal,
                  )
                },
                onClick = {
                  showDockMenu = false
                  onChangeDockPosition(pos)
                },
                modifier = Modifier.testTag("dock_pos_${pos.name.lowercase()}"),
              )
            }
          }
        }

        ToolbarToolButton(
          icon = if (isVerticalDock) {
            Icons.Rounded.UnfoldLess
          } else if (dockPosition == ToolbarDockPosition.TOP) {
            Icons.Rounded.KeyboardArrowUp
          } else {
            Icons.Rounded.KeyboardArrowDown
          },
          label = "Collapse toolbar",
          selected = false,
          tag = "toolbar_collapse_button",
          onClick = onToggleCollapsed,
        )
      }

      if (isVerticalDock) {
        Column(
          modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 6.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          toolButtons()
        }
      } else {
        Row(
          modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          toolButtons()
        }
      }
    }
  }
}

@Composable
private fun ToolbarToolButton(
  icon: ImageVector,
  label: String,
  selected: Boolean,
  tag: String,
  accentDotColor: Color? = null,
  onClick: () -> Unit,
) {
  val windowProfile = LocalAdaptiveWindowProfile.current
  val targetSize = if (windowProfile.isTv) 52.dp else 48.dp
  val iconSize = if (windowProfile.isTv) 23.dp else 21.dp
  val bg by animateColorAsState(
    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "toolBtnBg_$tag",
  )
  val fg by animateColorAsState(
    targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    animationSpec = ExpressiveMotion.effectsSpring(),
    label = "toolBtnFg_$tag",
  )

  Surface(
    shape = CircleShape,
    color = bg,
    contentColor = fg,
    modifier = Modifier
      .size(targetSize)
      .adaptiveFocusableHighlight(CircleShape)
      .clip(CircleShape)
      .clickable(onClick = onClick)
      .testTag(tag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        modifier = Modifier.size(iconSize),
      )
      if (accentDotColor != null) {
        Box(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 6.dp)
            .size(width = 14.dp, height = 3.5.dp)
            .clip(CircleShape)
            .background(accentDotColor)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
      }
    }
  }
}

private fun activeToolIcon(tool: EditorTool): ImageVector = when (tool) {
  EditorTool.PEN -> Icons.Rounded.Create
  EditorTool.PENCIL -> GreatnotesIcons.Pencil
  EditorTool.HIGHLIGHTER -> Icons.Rounded.Brush
  EditorTool.ERASER -> GreatnotesIcons.Eraser
  EditorTool.SHAPE -> Icons.Rounded.Category
  EditorTool.TEXT -> Icons.Rounded.TextFields
  EditorTool.TAPE -> Icons.Rounded.VisibilityOff
  EditorTool.LASSO -> Icons.Rounded.Gesture
  EditorTool.LASER -> GreatnotesIcons.LaserPointer
}
