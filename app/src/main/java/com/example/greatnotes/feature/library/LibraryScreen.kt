package com.example.greatnotes.feature.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.example.greatnotes.core.adaptive.LocalAdaptiveWindowProfile
import com.example.greatnotes.core.adaptive.adaptiveFocusableHighlight
import com.example.greatnotes.core.designsystem.ExpressiveEmptyStateCard
import com.example.greatnotes.core.designsystem.ExpressiveMorphingChip
import com.example.greatnotes.core.designsystem.ExpressiveSegmentedIconPair
import com.example.greatnotes.core.designsystem.ExpressiveSplitActionButton
import com.example.greatnotes.core.model.DocumentType
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.model.SortOption
import com.example.greatnotes.core.storage.DocumentEntity
import com.example.greatnotes.core.storage.FolderEntity
import com.example.ui.theme.GreatnotesCoverPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ordered top-right action slots in the Greatnotes 2.0 Home Screen Header:
 * `[Greatnotes] ... [Search] [New] [Settings]`
 */
enum class HomeHeaderActionSlot {
  SEARCH,
  NEW,
  SETTINGS,
}

/**
 * Responsive Home Screen Header density tier adapting across phones, tablets, portrait/landscape,
 * different DPIs, and resizable multi-window layouts.
 */
enum class HomeHeaderDensity {
  COMPACT_PHONE,
  STANDARD_PHONE,
  TABLET_AND_DESKTOP,
}

object HomeHeaderLayoutEngine {
  /** Exact required left-to-right action ordering on the right side of the Home Screen Header. */
  val topRightActionOrder: List<HomeHeaderActionSlot> = listOf(
    HomeHeaderActionSlot.SEARCH,
    HomeHeaderActionSlot.NEW,
    HomeHeaderActionSlot.SETTINGS,
  )

  fun resolveHeaderDensity(
    widthDp: Float,
    heightDp: Float,
    fontScale: Float = 1f,
  ): HomeHeaderDensity {
    val safeFont = fontScale.coerceAtLeast(0.85f)
    val effectiveWidth = widthDp / safeFont
    return when {
      widthDp >= 640f && effectiveWidth >= 560f -> HomeHeaderDensity.TABLET_AND_DESKTOP
      effectiveWidth < 400f || widthDp < 390f || heightDp < 440f -> HomeHeaderDensity.COMPACT_PHONE
      else -> HomeHeaderDensity.STANDARD_PHONE
    }
  }

  fun showActionLabels(density: HomeHeaderDensity): Boolean =
    density == HomeHeaderDensity.TABLET_AND_DESKTOP

  fun newButtonLabel(density: HomeHeaderDensity): String = when (density) {
    HomeHeaderDensity.TABLET_AND_DESKTOP -> "New Notebook"
    HomeHeaderDensity.STANDARD_PHONE, HomeHeaderDensity.COMPACT_PHONE -> "New"
  }
}

@Composable
fun LibraryScreen(
  uiState: LibraryUiState,
  openTabCount: Int,
  isExpandedWidth: Boolean,
  viewModel: LibraryViewModel,
  onOpenDocument: (String) -> Unit,
  onResumeWorkspace: () -> Unit,
  onOpenSearch: () -> Unit = {},
  onOpenSettings: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var showCreateMenu by remember { mutableStateOf(false) }
  var createDocType by remember { mutableStateOf<DocumentType?>(null) }
  var showCreateFolder by remember { mutableStateOf(false) }
  var showSortMenu by remember { mutableStateOf(false) }
  var showEmptyTrashConfirm by remember { mutableStateOf(false) }

  var renameFolderTarget by remember { mutableStateOf<FolderEntity?>(null) }
  var deleteFolderTarget by remember { mutableStateOf<FolderEntity?>(null) }
  var renameDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }
  var changeCoverDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }
  var moveDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }
  var infoDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }
  var permDeleteDocTarget by remember { mutableStateOf<DocumentEntity?>(null) }

  val context = LocalContext.current
  val pdfImportLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      viewModel.importPdf(context, uri) { imported ->
        onOpenDocument(imported.id)
      }
    }
  }

  LaunchedEffect(uiState.importStatusMessage) {
    if (uiState.importStatusMessage != null && !uiState.importStatusMessage.endsWith("…")) {
      delay(2800L)
      viewModel.consumeImportStatus()
    }
  }

  BackHandler(enabled = uiState.currentFolderId != null) {
    viewModel.navigateUpFolder()
  }

  val windowProfile = LocalAdaptiveWindowProfile.current
  val headerDensity = HomeHeaderLayoutEngine.resolveHeaderDensity(
    widthDp = windowProfile.widthDp,
    heightDp = windowProfile.heightDp,
    fontScale = windowProfile.fontScale,
  )
  val isCompactPhone = headerDensity == HomeHeaderDensity.COMPACT_PHONE
  val showLabeledHeaderActions = HomeHeaderLayoutEngine.showActionLabels(headerDensity)

  Box(modifier = modifier.fillMaxSize()) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = windowProfile.horizontalContentPaddingDp),
    ) {
      Spacer(modifier = Modifier.height(if (windowProfile.isCompactHeight) 6.dp else 10.dp))

      // Greatnotes 2.0 Home Screen Header:
      // LEFT: Greatnotes title  |  RIGHT (exact order): [Search] [New] [Settings]
      val brandTitleStyle = when (headerDensity) {
        HomeHeaderDensity.COMPACT_PHONE -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
        HomeHeaderDensity.STANDARD_PHONE -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
        HomeHeaderDensity.TABLET_AND_DESKTOP -> MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("home_screen_header"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Greatnotes",
          style = brandTitleStyle,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier
            .weight(1f)
            .padding(end = 8.dp)
            .testTag("home_header_title"),
        )

        // Exact left-to-right order: [Search] [New] [Settings]
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(if (showLabeledHeaderActions) 10.dp else 6.dp),
          modifier = Modifier.testTag("home_header_actions_row"),
        ) {
          // 1. Search (immediately left of New)
          if (showLabeledHeaderActions) {
            FilledTonalButton(
              onClick = onOpenSearch,
              shape = CircleShape,
              contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .adaptiveFocusableHighlight(CircleShape)
                .testTag("home_header_search_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                modifier = Modifier.size(19.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Search", maxLines = 1)
            }
          } else {
            FilledTonalIconButton(
              onClick = onOpenSearch,
              colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
              ),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .adaptiveFocusableHighlight(CircleShape)
                .testTag("home_header_search_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search library",
              )
            }
          }

          // 2. New (middle, between Search and Settings)
          Box(modifier = Modifier.testTag("home_header_new_button")) {
            ExpressiveSplitActionButton(
              primaryLabel = HomeHeaderLayoutEngine.newButtonLabel(headerDensity),
              onPrimaryClick = { createDocType = DocumentType.NOTEBOOK },
              onMenuClick = { showCreateMenu = true },
            )
            DropdownMenu(
              expanded = showCreateMenu,
              onDismissRequest = { showCreateMenu = false },
            ) {
              DropdownMenuItem(
                text = { Text("New Notebook") },
                leadingIcon = { Icon(Icons.Rounded.AutoStories, contentDescription = null) },
                onClick = {
                  showCreateMenu = false
                  createDocType = DocumentType.NOTEBOOK
                },
              )
              DropdownMenuItem(
                text = { Text("Import PDF") },
                leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null) },
                onClick = {
                  showCreateMenu = false
                  pdfImportLauncher.launch(arrayOf("application/pdf"))
                },
              )
              DropdownMenuItem(
                text = { Text("New Folder") },
                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                onClick = {
                  showCreateMenu = false
                  showCreateFolder = true
                },
              )
              DropdownMenuItem(
                text = { Text("New Whiteboard") },
                leadingIcon = { Icon(Icons.Rounded.Workspaces, contentDescription = null) },
                onClick = {
                  showCreateMenu = false
                  createDocType = DocumentType.WHITEBOARD
                },
              )
              DropdownMenuItem(
                text = { Text("New Text Document") },
                leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                onClick = {
                  showCreateMenu = false
                  createDocType = DocumentType.TEXT_DOC
                },
              )
            }
          }

          // 3. Settings (immediately right of New)
          if (showLabeledHeaderActions) {
            FilledTonalButton(
              onClick = onOpenSettings,
              shape = CircleShape,
              contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .adaptiveFocusableHighlight(CircleShape)
                .testTag("home_header_settings_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                modifier = Modifier.size(19.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Settings", maxLines = 1)
            }
          } else {
            FilledTonalIconButton(
              onClick = onOpenSettings,
              colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
              ),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .adaptiveFocusableHighlight(CircleShape)
                .testTag("home_header_settings_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Open settings",
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(if (isCompactPhone) 6.dp else 10.dp))

      // Section / Folder Context Sub-Header + Resume Open Tabs / Empty Trash Actions
      val summaryCountText = com.example.greatnotes.core.adaptive.AdaptiveWindowProfileEngine.formatLibrarySummaryCount(
        folderCount = uiState.folders.size,
        noteCount = uiState.documents.size,
        widthDp = windowProfile.widthDp,
        fontScale = windowProfile.fontScale,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
          Text(
            text = uiState.breadcrumb.lastOrNull()?.name ?: uiState.section.label,
            style = if (isCompactPhone) {
              MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            } else {
              MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = summaryCountText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (openTabCount > 0) {
            OutlinedButton(
              onClick = onResumeWorkspace,
              shape = CircleShape,
              contentPadding = PaddingValues(
                horizontal = if (isCompactPhone) 10.dp else 14.dp,
                vertical = if (isCompactPhone) 6.dp else 8.dp,
              ),
              modifier = Modifier.testTag("resume_workspace_button"),
            ) {
              Icon(Icons.Rounded.AutoStories, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(if (isCompactPhone) "$openTabCount" else "Open ($openTabCount)")
            }
          }

          if (uiState.section == LibrarySection.TRASH && (uiState.documents.isNotEmpty() || uiState.folders.isNotEmpty())) {
            Button(
              onClick = { showEmptyTrashConfirm = true },
              colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
              shape = CircleShape,
              contentPadding = PaddingValues(
                horizontal = if (isCompactPhone) 12.dp else 16.dp,
                vertical = if (isCompactPhone) 8.dp else 10.dp,
              ),
              modifier = Modifier.testTag("empty_trash_button"),
            ) {
              Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Empty Trash")
            }
          }
        }
      }

      uiState.importStatusMessage?.let { statusMsg ->
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = statusMsg,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          )
        }
      }

      // Breadcrumbs when inside a nested folder
      if (uiState.breadcrumb.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          IconButton(onClick = { viewModel.navigateUpFolder() }) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up one folder")
          }
          TextButton(onClick = { viewModel.openFolder(null) }) {
            Text("Notes")
          }
          uiState.breadcrumb.forEach { crumb ->
            Icon(
              Icons.Rounded.ChevronRight,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
            TextButton(onClick = { viewModel.openFolder(crumb.id) }) {
              Text(crumb.name)
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(if (isCompactPhone) 8.dp else 12.dp))

      // Section Quick Pills (Notes / Favorites / Recent / Shared / Trash)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isCompactPhone) 6.dp else 8.dp),
      ) {
        LibrarySection.entries.forEach { section ->
          ExpressiveMorphingChip(
            label = section.label,
            selected = uiState.section == section,
            onClick = { viewModel.selectSection(section) },
            modifier = Modifier.testTag("section_chip_${section.name.lowercase()}"),
          )
        }
      }

      Spacer(modifier = Modifier.height(if (isCompactPhone) 8.dp else 10.dp))

      // Responsive Filter, Sort & View Mode Controls:
      // On phones (<600dp), filter chips and Sort + Grid/List controls sit in a clean stacked layout
      // so filter chips and Sort/Grid-List never collide or clip.
      val stackFilterAndSortControls = windowProfile.widthDp < 560f ||
        (windowProfile.widthDp / windowProfile.fontScale) < 520f

      val filterChipsRow: @Composable (Modifier) -> Unit = { rowMod ->
        Row(
          modifier = rowMod.horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(if (isCompactPhone) 6.dp else 8.dp),
        ) {
          ExpressiveMorphingChip(
            label = "All",
            selected = uiState.typeFilter == null,
            onClick = { viewModel.setTypeFilter(null) },
          )
          DocumentType.entries.forEach { type ->
            ExpressiveMorphingChip(
              label = type.displayName,
              selected = uiState.typeFilter == type,
              onClick = { viewModel.setTypeFilter(type) },
            )
          }
        }
      }

      val sortAndViewControlsRow: @Composable () -> Unit = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box {
            OutlinedButton(
              onClick = { showSortMenu = true },
              shape = CircleShape,
              contentPadding = PaddingValues(
                horizontal = if (isCompactPhone) 10.dp else 12.dp,
                vertical = if (isCompactPhone) 6.dp else 8.dp,
              ),
              modifier = Modifier.testTag("sort_menu_button"),
            ) {
              Icon(
                Icons.AutoMirrored.Rounded.Sort,
                contentDescription = "Sort",
                modifier = Modifier.size(if (isCompactPhone) 16.dp else 18.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = uiState.sortOption.displayName,
                style = if (isCompactPhone) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            DropdownMenu(
              expanded = showSortMenu,
              onDismissRequest = { showSortMenu = false },
            ) {
              SortOption.entries.forEach { opt ->
                DropdownMenuItem(
                  text = { Text(opt.displayName) },
                  onClick = {
                    viewModel.setSortOption(opt)
                    showSortMenu = false
                  },
                )
              }
            }
          }

          ExpressiveSegmentedIconPair(
            firstIcon = Icons.Rounded.GridView,
            firstContentDescription = "Grid view",
            firstSelected = uiState.isGridView,
            onFirstClick = { viewModel.setGridView(true) },
            secondIcon = Icons.AutoMirrored.Rounded.FormatListBulleted,
            secondContentDescription = "List view",
            onSecondClick = { viewModel.setGridView(false) },
          )
        }
      }

      if (stackFilterAndSortControls) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          filterChipsRow(Modifier.fillMaxWidth())
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
          ) {
            sortAndViewControlsRow()
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          filterChipsRow(Modifier.weight(1f))
          Spacer(modifier = Modifier.width(8.dp))
          sortAndViewControlsRow()
        }
      }

      Spacer(modifier = Modifier.height(if (isCompactPhone) 10.dp else 14.dp))

      // Library Content
      val isEmpty = uiState.folders.isEmpty() && uiState.documents.isEmpty()
      if (isEmpty) {
        val (icon, title, subtitle) = when (uiState.section) {
          LibrarySection.TRASH -> Triple(
            Icons.Rounded.Delete,
            "Trash is empty",
            "Deleted folders and notes appear here so you can restore them safely before permanent removal.",
          )
          LibrarySection.SHARED -> Triple(
            Icons.Rounded.FolderShared,
            "No shared notes yet",
            "Export or share any notebook as PDF or PNG from its top bar to see it listed here.",
          )
          LibrarySection.FAVORITES -> Triple(
            Icons.Rounded.Star,
            "No favorites pinned",
            "Star important notes or folders to keep them within one tap.",
          )
          else -> Triple(
            Icons.Rounded.Draw,
            "Your studio desk is ready",
            "Create a notebook, folder, whiteboard, or text document. All notes save locally and automatically.",
          )
        }
        ExpressiveEmptyStateCard(
          icon = icon,
          title = title,
          subtitle = subtitle,
          action = if (uiState.section == LibrarySection.DOCUMENTS || uiState.section == LibrarySection.RECENT) {
            {
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
              ) {
                Button(
                  onClick = { createDocType = DocumentType.NOTEBOOK },
                  shape = CircleShape,
                  modifier = Modifier.testTag("empty_create_notebook_button"),
                ) {
                  Text("Create Notebook")
                }
                OutlinedButton(
                  onClick = { pdfImportLauncher.launch(arrayOf("application/pdf")) },
                  shape = CircleShape,
                  modifier = Modifier.testTag("empty_import_pdf_button"),
                ) {
                  Text("Import PDF")
                }
                OutlinedButton(
                  onClick = { showCreateFolder = true },
                  shape = CircleShape,
                  modifier = Modifier.testTag("empty_create_folder_button"),
                ) {
                  Text("New Folder")
                }
              }
            }
          } else {
            null
          },
        )
      } else if (uiState.isGridView) {
        val gridSpacing = windowProfile.libraryGridSpacingDp
        LazyVerticalGrid(
          columns = GridCells.Adaptive(minSize = windowProfile.libraryGridMinCardWidthDp),
          contentPadding = PaddingValues(bottom = 104.dp),
          horizontalArrangement = Arrangement.spacedBy(gridSpacing),
          verticalArrangement = Arrangement.spacedBy(gridSpacing),
          modifier = Modifier.fillMaxSize(),
        ) {
          if (uiState.folders.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
              Text(
                text = "Folders",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            items(uiState.folders, key = { "folder_${it.id}" }) { folder ->
              FolderGridCard(
                folder = folder,
                isTrashMode = uiState.section == LibrarySection.TRASH,
                onClick = {
                  if (uiState.section != LibrarySection.TRASH) viewModel.openFolder(folder.id)
                },
                onRename = { renameFolderTarget = folder },
                onToggleFavorite = { viewModel.toggleFolderFavorite(folder.id) },
                onDelete = {
                  if (uiState.section == LibrarySection.TRASH) {
                    viewModel.deleteFolderPermanently(folder.id)
                  } else {
                    deleteFolderTarget = folder
                  }
                },
                onRestore = { viewModel.restoreFolder(folder.id) },
              )
            }
          }

          if (uiState.documents.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
              Text(
                text = "Notes",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = if (uiState.folders.isNotEmpty()) 6.dp else 0.dp),
              )
            }
            items(uiState.documents, key = { "doc_${it.id}" }) { doc ->
              DocumentGridCard(
                document = doc,
                isTrashMode = uiState.section == LibrarySection.TRASH,
                onClick = {
                  if (uiState.section != LibrarySection.TRASH) onOpenDocument(doc.id)
                },
                onRename = { renameDocTarget = doc },
                onChangeCover = { changeCoverDocTarget = doc },
                onDuplicate = { viewModel.duplicateDocument(doc.id) },
                onMove = { moveDocTarget = doc },
                onToggleFavorite = { viewModel.toggleDocumentFavorite(doc.id) },
                onInfo = { infoDocTarget = doc },
                onTrash = { viewModel.trashDocument(doc.id) },
                onRestore = { viewModel.restoreDocument(doc.id) },
                onDeletePermanently = { permDeleteDocTarget = doc },
              )
            }
          }
        }
      } else {
        LazyColumn(
          contentPadding = PaddingValues(bottom = 104.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          items(uiState.folders, key = { "folder_list_${it.id}" }) { folder ->
            FolderListRow(
              folder = folder,
              isTrashMode = uiState.section == LibrarySection.TRASH,
              onClick = {
                if (uiState.section != LibrarySection.TRASH) viewModel.openFolder(folder.id)
              },
              onRename = { renameFolderTarget = folder },
              onToggleFavorite = { viewModel.toggleFolderFavorite(folder.id) },
              onDelete = {
                if (uiState.section == LibrarySection.TRASH) {
                  viewModel.deleteFolderPermanently(folder.id)
                } else {
                  deleteFolderTarget = folder
                }
              },
              onRestore = { viewModel.restoreFolder(folder.id) },
            )
          }
          items(uiState.documents, key = { "doc_list_${it.id}" }) { doc ->
            DocumentListRow(
              document = doc,
              isTrashMode = uiState.section == LibrarySection.TRASH,
              onClick = {
                if (uiState.section != LibrarySection.TRASH) onOpenDocument(doc.id)
              },
              onRename = { renameDocTarget = doc },
              onChangeCover = { changeCoverDocTarget = doc },
              onDuplicate = { viewModel.duplicateDocument(doc.id) },
              onMove = { moveDocTarget = doc },
              onToggleFavorite = { viewModel.toggleDocumentFavorite(doc.id) },
              onInfo = { infoDocTarget = doc },
              onTrash = { viewModel.trashDocument(doc.id) },
              onRestore = { viewModel.restoreDocument(doc.id) },
              onDeletePermanently = { permDeleteDocTarget = doc },
            )
          }
        }
      }
    }
  }

  // Dialogs
  createDocType?.let { type ->
    CreateNotebookDialog(
      initialType = type,
      defaults = uiState.settings,
      onDismiss = { createDocType = null },
      onCreate = { req ->
        createDocType = null
        viewModel.createDocument(req) { created ->
          onOpenDocument(created.id)
        }
      },
    )
  }

  if (showCreateFolder) {
    CreateFolderDialog(
      onDismiss = { showCreateFolder = false },
      onCreate = { name, color, icon ->
        showCreateFolder = false
        viewModel.createFolder(name, color, icon)
      },
    )
  }

  renameFolderTarget?.let { target ->
    RenameItemDialog(
      title = "Rename Folder",
      initialValue = target.name,
      onDismiss = { renameFolderTarget = null },
      onConfirm = { newName ->
        viewModel.renameFolder(target.id, newName)
        renameFolderTarget = null
      },
    )
  }

  deleteFolderTarget?.let { target ->
    DeleteFolderConfirmDialog(
      folder = target,
      onDismiss = { deleteFolderTarget = null },
      onConfirm = { trashDocs ->
        viewModel.trashFolder(target.id, trashDocs)
        deleteFolderTarget = null
      },
    )
  }

  renameDocTarget?.let { target ->
    RenameItemDialog(
      title = "Rename Note",
      initialValue = target.title,
      onDismiss = { renameDocTarget = null },
      onConfirm = { newTitle ->
        viewModel.renameDocument(target.id, newTitle)
        renameDocTarget = null
      },
    )
  }

  changeCoverDocTarget?.let { target ->
    ChangeCoverDialog(
      document = target,
      onDismiss = { changeCoverDocTarget = null },
      onSelectCover = { newCoverId ->
        viewModel.updateDocumentCover(target.id, newCoverId)
        changeCoverDocTarget = null
      },
    )
  }

  moveDocTarget?.let { target ->
    MoveDocumentDialog(
      document = target,
      folders = uiState.allFolders,
      onDismiss = { moveDocTarget = null },
      onSelectFolder = { folderId ->
        viewModel.moveDocument(target.id, folderId)
        moveDocTarget = null
      },
    )
  }

  infoDocTarget?.let { target ->
    DocumentInfoDialog(document = target, onDismiss = { infoDocTarget = null })
  }

  permDeleteDocTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { permDeleteDocTarget = null },
      shape = MaterialTheme.shapes.large,
      title = { Text("Delete Permanently?") },
      text = { Text("\"${target.title}\" and all its pages will be permanently erased from local storage. This cannot be undone.") },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteDocumentPermanently(target.id)
            permDeleteDocTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) {
          Text("Delete Forever")
        }
      },
      dismissButton = { TextButton(onClick = { permDeleteDocTarget = null }) { Text("Cancel") } },
    )
  }

  if (showEmptyTrashConfirm) {
    AlertDialog(
      onDismissRequest = { showEmptyTrashConfirm = false },
      shape = MaterialTheme.shapes.large,
      title = { Text("Empty Trash Permanently?") },
      text = { Text("All folders and notes currently in Trash will be permanently deleted and cannot be recovered.") },
      confirmButton = {
        Button(
          onClick = {
            viewModel.emptyTrash()
            showEmptyTrashConfirm = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) {
          Text("Empty Trash")
        }
      },
      dismissButton = { TextButton(onClick = { showEmptyTrashConfirm = false }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun FolderGridCard(
  folder: FolderEntity,
  isTrashMode: Boolean,
  onClick: () -> Unit,
  onRename: () -> Unit,
  onToggleFavorite: () -> Unit,
  onDelete: () -> Unit,
  onRestore: () -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val folderColor = Color(folder.colorArgb)
  val windowProfile = LocalAdaptiveWindowProfile.current
  val isNarrowCard = windowProfile.widthDp < 390f

  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .adaptiveFocusableHighlight(MaterialTheme.shapes.large)
      .clip(MaterialTheme.shapes.large)
      .clickable(onClick = onClick)
      .testTag("folder_card_${folder.id}"),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
  ) {
    Row(
      modifier = Modifier.padding(if (isNarrowCard) 10.dp else 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(if (isNarrowCard) 8.dp else 12.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(if (isNarrowCard) 13.dp else 16.dp),
        color = folderColor.copy(alpha = 0.16f),
        modifier = Modifier.size(if (isNarrowCard) 40.dp else 46.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Rounded.Folder,
            contentDescription = null,
            tint = folderColor,
            modifier = Modifier.size(if (isNarrowCard) 22.dp else 26.dp),
          )
        }
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = folder.name,
          style = if (isNarrowCard) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = folder.iconName.replaceFirstChar { it.uppercase() },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Box {
        IconButton(
          onClick = { menuExpanded = true },
          modifier = Modifier.size(if (isNarrowCard) 32.dp else 40.dp),
        ) {
          Icon(Icons.Rounded.MoreVert, contentDescription = "Folder actions")
        }
        FolderActionMenu(
          expanded = menuExpanded,
          isFavorite = folder.isFavorite,
          isTrashMode = isTrashMode,
          onDismiss = { menuExpanded = false },
          onRename = { menuExpanded = false; onRename() },
          onToggleFavorite = { menuExpanded = false; onToggleFavorite() },
          onDelete = { menuExpanded = false; onDelete() },
          onRestore = { menuExpanded = false; onRestore() },
        )
      }
    }
  }
}

@Composable
private fun DocumentGridCard(
  document: DocumentEntity,
  isTrashMode: Boolean,
  onClick: () -> Unit,
  onRename: () -> Unit,
  onChangeCover: () -> Unit,
  onDuplicate: () -> Unit,
  onMove: () -> Unit,
  onToggleFavorite: () -> Unit,
  onInfo: () -> Unit,
  onTrash: () -> Unit,
  onRestore: () -> Unit,
  onDeletePermanently: () -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val coverColor = GreatnotesCoverPalette.colorFor(document.coverId)
  val dateFmt = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }
  val windowProfile = LocalAdaptiveWindowProfile.current
  val isNarrowCard = windowProfile.widthDp < 390f

  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .adaptiveFocusableHighlight(MaterialTheme.shapes.large)
      .clip(MaterialTheme.shapes.large)
      .clickable(onClick = onClick)
      .testTag("document_card_${document.id}"),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    tonalElevation = 1.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
  ) {
    Column(modifier = Modifier.padding(if (isNarrowCard) 9.dp else 12.dp)) {
      // Expressive Tactile Notebook Cover Preview
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(0.78f)
          .clip(RoundedCornerShape(if (isNarrowCard) 14.dp else 18.dp))
          .background(
            Brush.linearGradient(
              colors = listOf(coverColor, coverColor.copy(alpha = 0.82f)),
            ),
          ),
      ) {
        // Left spine binding strip
        Box(
          modifier = Modifier
            .fillMaxHeight()
            .width(if (isNarrowCard) 9.dp else 12.dp)
            .background(Color.Black.copy(alpha = 0.22f)),
        )
        // Paper label inset on cover
        Surface(
          shape = RoundedCornerShape(if (isNarrowCard) 10.dp else 12.dp),
          color = Color(document.defaultPaperColorArgb).copy(alpha = 0.94f),
          modifier = Modifier
            .align(Alignment.Center)
            .padding(horizontal = if (isNarrowCard) 14.dp else 22.dp)
            .fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(if (isNarrowCard) 7.dp else 10.dp)) {
            Text(
              text = document.title,
              style = if (isNarrowCard) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
              color = if (document.defaultPaperColorArgb == 0xFF1C2029L || document.defaultPaperColorArgb == 0xFF202A26L) {
                Color.White
              } else {
                Color(0xFF171A21)
              },
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
              text = PaperTemplateType.fromId(document.defaultTemplateId).displayName,
              style = MaterialTheme.typography.labelSmall,
              color = Color(0xFF5A6375),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        // Page count badge
        Surface(
          shape = CircleShape,
          color = Color.Black.copy(alpha = 0.45f),
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(if (isNarrowCard) 6.dp else 8.dp),
        ) {
          Text(
            text = "${document.pageCount}p",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = if (isNarrowCard) 6.dp else 8.dp, vertical = 2.dp),
          )
        }
        if (document.isFavorite) {
          Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = "Favorite",
            tint = Color(0xFFFFD54F),
            modifier = Modifier
              .align(Alignment.TopEnd)
              .padding(if (isNarrowCard) 6.dp else 8.dp)
              .size(if (isNarrowCard) 18.dp else 20.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(if (isNarrowCard) 8.dp else 10.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = document.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${document.documentType.displayName} • ${dateFmt.format(Date(document.updatedAt))}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Box {
          IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.size(if (isNarrowCard) 32.dp else 36.dp),
          ) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Note actions", modifier = Modifier.size(20.dp))
          }
          DocumentActionMenu(
            expanded = menuExpanded,
            isFavorite = document.isFavorite,
            isTrashMode = isTrashMode,
            onDismiss = { menuExpanded = false },
            onRename = { menuExpanded = false; onRename() },
            onChangeCover = { menuExpanded = false; onChangeCover() },
            onDuplicate = { menuExpanded = false; onDuplicate() },
            onMove = { menuExpanded = false; onMove() },
            onToggleFavorite = { menuExpanded = false; onToggleFavorite() },
            onInfo = { menuExpanded = false; onInfo() },
            onTrash = { menuExpanded = false; onTrash() },
            onRestore = { menuExpanded = false; onRestore() },
            onDeletePermanently = { menuExpanded = false; onDeletePermanently() },
          )
        }
      }
    }
  }
}

@Composable
private fun FolderListRow(
  folder: FolderEntity,
  isTrashMode: Boolean,
  onClick: () -> Unit,
  onRename: () -> Unit,
  onToggleFavorite: () -> Unit,
  onDelete: () -> Unit,
  onRestore: () -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .adaptiveFocusableHighlight(MaterialTheme.shapes.medium)
      .clip(MaterialTheme.shapes.medium)
      .clickable(onClick = onClick),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color(folder.colorArgb), modifier = Modifier.size(28.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(folder.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Folder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      Box {
        IconButton(onClick = { menuExpanded = true }) {
          Icon(Icons.Rounded.MoreVert, contentDescription = "Folder actions")
        }
        FolderActionMenu(
          expanded = menuExpanded,
          isFavorite = folder.isFavorite,
          isTrashMode = isTrashMode,
          onDismiss = { menuExpanded = false },
          onRename = { menuExpanded = false; onRename() },
          onToggleFavorite = { menuExpanded = false; onToggleFavorite() },
          onDelete = { menuExpanded = false; onDelete() },
          onRestore = { menuExpanded = false; onRestore() },
        )
      }
    }
  }
}

@Composable
private fun DocumentListRow(
  document: DocumentEntity,
  isTrashMode: Boolean,
  onClick: () -> Unit,
  onRename: () -> Unit,
  onChangeCover: () -> Unit,
  onDuplicate: () -> Unit,
  onMove: () -> Unit,
  onToggleFavorite: () -> Unit,
  onInfo: () -> Unit,
  onTrash: () -> Unit,
  onRestore: () -> Unit,
  onDeletePermanently: () -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val dateFmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .adaptiveFocusableHighlight(MaterialTheme.shapes.medium)
      .clip(MaterialTheme.shapes.medium)
      .clickable(onClick = onClick),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier = Modifier
          .size(width = 36.dp, height = 46.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(GreatnotesCoverPalette.colorFor(document.coverId)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(document.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          text = "${document.documentType.displayName} • ${document.pageCount} pages • ${dateFmt.format(Date(document.updatedAt))}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Box {
        IconButton(onClick = { menuExpanded = true }) {
          Icon(Icons.Rounded.MoreVert, contentDescription = "Note actions")
        }
        DocumentActionMenu(
          expanded = menuExpanded,
          isFavorite = document.isFavorite,
          isTrashMode = isTrashMode,
          onDismiss = { menuExpanded = false },
          onRename = { menuExpanded = false; onRename() },
          onChangeCover = { menuExpanded = false; onChangeCover() },
          onDuplicate = { menuExpanded = false; onDuplicate() },
          onMove = { menuExpanded = false; onMove() },
          onToggleFavorite = { menuExpanded = false; onToggleFavorite() },
          onInfo = { menuExpanded = false; onInfo() },
          onTrash = { menuExpanded = false; onTrash() },
          onRestore = { menuExpanded = false; onRestore() },
          onDeletePermanently = { menuExpanded = false; onDeletePermanently() },
        )
      }
    }
  }
}

@Composable
private fun FolderActionMenu(
  expanded: Boolean,
  isFavorite: Boolean,
  isTrashMode: Boolean,
  onDismiss: () -> Unit,
  onRename: () -> Unit,
  onToggleFavorite: () -> Unit,
  onDelete: () -> Unit,
  onRestore: () -> Unit,
) {
  DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
    if (isTrashMode) {
      DropdownMenuItem(
        text = { Text("Restore Folder") },
        leadingIcon = { Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null) },
        onClick = onRestore,
      )
      DropdownMenuItem(
        text = { Text("Delete Forever", color = MaterialTheme.colorScheme.error) },
        leadingIcon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        onClick = onDelete,
      )
    } else {
      DropdownMenuItem(
        text = { Text("Rename") },
        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
        onClick = onRename,
      )
      DropdownMenuItem(
        text = { Text(if (isFavorite) "Remove Favorite" else "Add to Favorites") },
        leadingIcon = { Icon(if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, contentDescription = null) },
        onClick = onToggleFavorite,
      )
      DropdownMenuItem(
        text = { Text("Move to Trash", color = MaterialTheme.colorScheme.error) },
        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        onClick = onDelete,
      )
    }
  }
}

@Composable
private fun DocumentActionMenu(
  expanded: Boolean,
  isFavorite: Boolean,
  isTrashMode: Boolean,
  onDismiss: () -> Unit,
  onRename: () -> Unit,
  onChangeCover: () -> Unit,
  onDuplicate: () -> Unit,
  onMove: () -> Unit,
  onToggleFavorite: () -> Unit,
  onInfo: () -> Unit,
  onTrash: () -> Unit,
  onRestore: () -> Unit,
  onDeletePermanently: () -> Unit,
) {
  DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
    if (isTrashMode) {
      DropdownMenuItem(
        text = { Text("Restore Note") },
        leadingIcon = { Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null) },
        onClick = onRestore,
      )
      DropdownMenuItem(
        text = { Text("Delete Forever", color = MaterialTheme.colorScheme.error) },
        leadingIcon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        onClick = onDeletePermanently,
      )
    } else {
      DropdownMenuItem(
        text = { Text("Rename") },
        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
        onClick = onRename,
      )
      DropdownMenuItem(
        text = { Text("Change Cover") },
        leadingIcon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
        onClick = onChangeCover,
      )
      DropdownMenuItem(
        text = { Text("Duplicate") },
        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
        onClick = onDuplicate,
      )
      DropdownMenuItem(
        text = { Text("Move to Folder") },
        leadingIcon = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null) },
        onClick = onMove,
      )
      DropdownMenuItem(
        text = { Text(if (isFavorite) "Remove Favorite" else "Add to Favorites") },
        leadingIcon = { Icon(if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, contentDescription = null) },
        onClick = onToggleFavorite,
      )
      DropdownMenuItem(
        text = { Text("Note Info") },
        leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
        onClick = onInfo,
      )
      DropdownMenuItem(
        text = { Text("Move to Trash", color = MaterialTheme.colorScheme.error) },
        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        onClick = onTrash,
      )
    }
  }
}
