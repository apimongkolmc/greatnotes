package com.example.greatnotes.feature.workspace

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.greatnotes.core.adaptive.LocalAdaptiveWindowProfile
import com.example.greatnotes.core.adaptive.adaptiveFocusableHighlight
import com.example.greatnotes.core.designsystem.ExpressiveMorphingChip
import com.example.greatnotes.core.model.PageContentPayload
import com.example.greatnotes.core.model.PaperTemplateType
import com.example.greatnotes.core.rendering.CanvasObjectRenderer
import com.example.greatnotes.core.rendering.PageThumbnailCache
import com.example.greatnotes.core.rendering.PaperTemplateRenderer
import com.example.greatnotes.core.storage.OutlineItemEntity
import com.example.greatnotes.core.storage.PageEntity
import com.example.greatnotes.core.storage.TemplateEntity
import com.example.ui.theme.GreatnotesPaperColors
import java.io.File

private enum class SidebarTab { PAGES, OUTLINE }

/**
 * Collapsible Page & Document Outline Sidebar with live vector paper/PDF/image previews,
 * bookmark filtering, jump-to-page, page management, Document Outline navigation/editing,
 * and built-in + custom PDF/image template selection.
 */
@Composable
fun PageSidebarPanel(
  uiState: WorkspaceUiState,
  viewModel: WorkspaceViewModel,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
  onSelectPage: (Int) -> Unit = { viewModel.selectPage(it) },
) {
  val context = LocalContext.current
  var activeTab by remember { mutableStateOf(SidebarTab.PAGES) }
  var bookmarksOnly by remember { mutableStateOf(false) }
  var isMultiSelectMode by remember { mutableStateOf(false) }
  var selectedPageIds by remember { mutableStateOf<Set<String>>(emptySet()) }
  var showJumpDialog by remember { mutableStateOf(false) }
  var showPagesMenu by remember { mutableStateOf(false) }
  var templateEditPage by remember { mutableStateOf<PageEntity?>(null) }
  var showAddOutlineDialog by remember { mutableStateOf(false) }
  var renamingOutlineItem by remember { mutableStateOf<OutlineItemEntity?>(null) }

  val visiblePages = remember(uiState.pages, bookmarksOnly) {
    if (bookmarksOnly) uiState.pages.filter { it.isBookmarked } else uiState.pages
  }
  val pagesListState = rememberLazyListState()

  LaunchedEffect(uiState.activePageIndex, activeTab, bookmarksOnly, visiblePages.size) {
    if (activeTab == SidebarTab.PAGES && visiblePages.isNotEmpty()) {
      val targetListIndex = visiblePages.indexOfFirst { it.pageIndex == uiState.activePageIndex }
      if (targetListIndex >= 0) {
        val visibleRange = pagesListState.layoutInfo.visibleItemsInfo.map { it.index }
        if (visibleRange.isEmpty() || targetListIndex !in visibleRange) {
          pagesListState.animateScrollToItem(targetListIndex)
        }
      }
    }
  }

  val windowProfile = LocalAdaptiveWindowProfile.current

  Surface(
    modifier = modifier
      .width(windowProfile.sidebarWidthDp)
      .fillMaxHeight()
      .testTag("page_sidebar_panel"),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 4.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Sidebar Header with Pages / Outline switcher
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          ExpressiveMorphingChip(
            label = "Pages (${uiState.pages.size})",
            selected = activeTab == SidebarTab.PAGES,
            onClick = { activeTab = SidebarTab.PAGES },
            modifier = Modifier.testTag("sidebar_tab_pages"),
          )
          ExpressiveMorphingChip(
            label = "Outline",
            selected = activeTab == SidebarTab.OUTLINE,
            onClick = { activeTab = SidebarTab.OUTLINE },
            modifier = Modifier.testTag("sidebar_tab_outline"),
          )
        }
        IconButton(onClick = onClose, modifier = Modifier.testTag("sidebar_close_btn")) {
          Icon(Icons.Rounded.Close, contentDescription = "Close sidebar")
        }
      }

      if (activeTab == SidebarTab.PAGES) {
        // Filter & Quick Actions Row
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ExpressiveMorphingChip(
            label = "All",
            selected = !bookmarksOnly,
            onClick = { bookmarksOnly = false },
          )
          ExpressiveMorphingChip(
            label = "Bookmarks",
            selected = bookmarksOnly,
            onClick = { bookmarksOnly = true },
          )
          ExpressiveMorphingChip(
            label = "Jump…",
            selected = false,
            onClick = { showJumpDialog = true },
            modifier = Modifier.testTag("sidebar_jump_chip"),
          )
          IconButton(
            onClick = {
              isMultiSelectMode = !isMultiSelectMode
              if (!isMultiSelectMode) selectedPageIds = emptySet()
            },
            modifier = Modifier
              .size(36.dp)
              .testTag("sidebar_multiselect_btn"),
          ) {
            Icon(
              Icons.Rounded.SelectAll,
              contentDescription = "Select multiple pages",
              tint = if (isMultiSelectMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        // Batch or Add / Pages Menu Action Bar (Section 4.3)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (isMultiSelectMode && selectedPageIds.isNotEmpty()) {
            ExpressiveMorphingChip(
              label = "Delete (${selectedPageIds.size})",
              selected = true,
              onClick = {
                viewModel.deletePages(selectedPageIds)
                selectedPageIds = emptySet()
                isMultiSelectMode = false
              },
              icon = Icons.Rounded.Delete,
              modifier = Modifier.testTag("sidebar_batch_delete_btn"),
            )
          } else {
            ExpressiveMorphingChip(
              label = "+ Page",
              selected = false,
              onClick = { viewModel.addPage(insertAfterCurrent = true) },
              icon = Icons.Rounded.Add,
              modifier = Modifier.testTag("sidebar_add_page_btn"),
            )
            Box {
              ExpressiveMorphingChip(
                label = "Pages Menu",
                selected = showPagesMenu,
                onClick = { showPagesMenu = true },
                icon = Icons.Rounded.MoreVert,
                modifier = Modifier.testTag("sidebar_pages_menu_btn"),
              )
              val activePage = uiState.activePage
              DropdownMenu(
                expanded = showPagesMenu,
                onDismissRequest = { showPagesMenu = false },
              ) {
                DropdownMenuItem(
                  text = { Text("Add Page Before") },
                  leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                  onClick = {
                    showPagesMenu = false
                    viewModel.addPageBeforeCurrent()
                  },
                )
                DropdownMenuItem(
                  text = { Text("Add Page After") },
                  leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                  onClick = {
                    showPagesMenu = false
                    viewModel.addPage(insertAfterCurrent = true)
                  },
                )
                if (activePage != null) {
                  DropdownMenuItem(
                    text = { Text("Duplicate Current Page") },
                    leadingIcon = { Icon(Icons.Rounded.FileCopy, contentDescription = null) },
                    onClick = {
                      showPagesMenu = false
                      viewModel.duplicatePage(activePage.id)
                    },
                  )
                  DropdownMenuItem(
                    text = { Text("Copy Current Page") },
                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                    onClick = {
                      showPagesMenu = false
                      viewModel.copyPage(activePage)
                    },
                  )
                }
                if (uiState.copiedPage != null) {
                  DropdownMenuItem(
                    text = { Text("Paste Copied Page") },
                    leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null) },
                    onClick = {
                      showPagesMenu = false
                      viewModel.pasteCopiedPage()
                    },
                  )
                }
                if (activePage != null) {
                  DropdownMenuItem(
                    text = { Text("Rotate Current Page 90°") },
                    leadingIcon = { Icon(Icons.Rounded.RotateRight, contentDescription = null) },
                    onClick = {
                      showPagesMenu = false
                      viewModel.rotatePage(activePage.id)
                    },
                  )
                  DropdownMenuItem(
                    text = { Text("Change Current Template") },
                    leadingIcon = { Icon(Icons.Rounded.Style, contentDescription = null) },
                    onClick = {
                      showPagesMenu = false
                      templateEditPage = activePage
                    },
                  )
                  if (uiState.pages.size > 1) {
                    DropdownMenuItem(
                      text = { Text("Delete Current Page", color = MaterialTheme.colorScheme.error) },
                      leadingIcon = {
                        Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                      },
                      onClick = {
                        showPagesMenu = false
                        viewModel.deletePages(setOf(activePage.id))
                      },
                    )
                  }
                }
              }
            }
            if (uiState.copiedPage != null) {
              ExpressiveMorphingChip(
                label = "Paste",
                selected = false,
                onClick = { viewModel.pasteCopiedPage() },
                icon = Icons.Rounded.ContentPaste,
                modifier = Modifier.testTag("sidebar_paste_page_btn"),
              )
            }
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // Live Page Thumbnails List (lazily loads payloads/backgrounds only for visible cards)
        LazyColumn(
          state = pagesListState,
          modifier = Modifier.weight(1f),
          contentPadding = PaddingValues(12.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(visiblePages, key = { it.id }) { page ->
            val isActive = page.pageIndex == uiState.activePageIndex
            val isChecked = page.id in selectedPageIds
            PageThumbnailCard(
              page = page,
              payload = uiState.pageThumbnailPayloads[page.id],
              backgroundBitmap = uiState.pageThumbnailBackgrounds[page.id],
              mediaBaseDir = viewModel.mediaBaseDir,
              totalPages = uiState.pages.size,
              isActive = isActive,
              isMultiSelectMode = isMultiSelectMode,
              isChecked = isChecked,
              onRequestThumbnailData = { viewModel.ensureThumbnailDataLoaded(page) },
              onClick = {
                if (isMultiSelectMode) {
                  selectedPageIds = if (isChecked) selectedPageIds - page.id else selectedPageIds + page.id
                } else {
                  onSelectPage(page.pageIndex)
                }
              },
              onToggleBookmark = { viewModel.togglePageBookmark(page.id, !page.isBookmarked) },
              onMoveUp = { viewModel.movePage(page.pageIndex, page.pageIndex - 1) },
              onMoveDown = { viewModel.movePage(page.pageIndex, page.pageIndex + 1) },
              onDuplicate = { viewModel.duplicatePage(page.id) },
              onRotate = { viewModel.rotatePage(page.id) },
              onCopyPage = { viewModel.copyPage(page) },
              onChangeTemplate = { templateEditPage = page },
              onDelete = { viewModel.deletePages(setOf(page.id)) },
            )
          }
        }

        // Inline Sidebar Page Navigation Footer (Section 4.3)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("sidebar_page_nav_footer"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          IconButton(
            onClick = { onSelectPage(uiState.activePageIndex - 1) },
            enabled = uiState.activePageIndex > 0,
            modifier = Modifier.testTag("sidebar_prev_page_btn"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous page")
          }
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
              .clip(CircleShape)
              .clickable { showJumpDialog = true }
              .testTag("sidebar_page_indicator_pill"),
          ) {
            Text(
              text = "${if (uiState.pages.isEmpty()) 0 else uiState.activePageIndex + 1} of ${uiState.pages.size}",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
          }
          IconButton(
            onClick = { onSelectPage(uiState.activePageIndex + 1) },
            enabled = uiState.activePageIndex < uiState.pages.lastIndex,
            modifier = Modifier.testTag("sidebar_next_page_btn"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next page")
          }
        }
      } else {
        // Document Outline Panel
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ExpressiveMorphingChip(
            label = "+ Add Page ${(uiState.activePageIndex + 1)} to Outline",
            selected = false,
            icon = Icons.Rounded.Add,
            onClick = { showAddOutlineDialog = true },
            modifier = Modifier.testTag("outline_add_item_btn"),
          )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        if (uiState.outlineItems.isEmpty()) {
          Column(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Icon(
              Icons.Rounded.FormatListBulleted,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(34.dp),
            )
            Text(
              text = "No outline entries yet",
              style = MaterialTheme.typography.titleSmall,
              modifier = Modifier.padding(top = 8.dp),
            )
            Text(
              text = "Add section headings to jump quickly across long notebooks or PDFs.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(top = 4.dp),
            )
          }
        } else {
          val pageIndexById = remember(uiState.pages) {
            uiState.pages.associate { it.id to (it.pageIndex + 1) }
          }
          LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(uiState.outlineItems, key = { it.id }) { item ->
              val pageNumber = pageIndexById[item.pageId]
              val isCurrent = uiState.activePage?.id == item.pageId
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isCurrent) {
                  MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                } else {
                  MaterialTheme.colorScheme.surfaceContainerLowest
                },
                border = BorderStroke(
                  1.dp,
                  if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .adaptiveFocusableHighlight(RoundedCornerShape(16.dp))
                  .clip(RoundedCornerShape(16.dp))
                  .clickable { item.pageId?.let { viewModel.jumpToPageById(it) } }
                  .testTag("outline_row_${item.id}"),
              ) {
                Row(
                  modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = item.title,
                      style = MaterialTheme.typography.titleSmall,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (pageNumber != null) {
                      Text(
                        text = "Page $pageNumber",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                  IconButton(onClick = { renamingOutlineItem = item }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Rename outline entry", modifier = Modifier.size(16.dp))
                  }
                  IconButton(onClick = { viewModel.deleteOutlineItem(item.id) }, modifier = Modifier.size(32.dp)) {
                    Icon(
                      Icons.Rounded.DeleteOutline,
                      contentDescription = "Delete outline entry",
                      tint = MaterialTheme.colorScheme.error,
                      modifier = Modifier.size(16.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  if (showJumpDialog) {
    JumpToPageDialog(
      totalPages = uiState.pages.size,
      currentPageOneBased = uiState.activePageIndex + 1,
      onDismiss = { showJumpDialog = false },
      onJump = { target ->
        if (uiState.pages.isNotEmpty()) {
          onSelectPage((target - 1).coerceIn(0, uiState.pages.lastIndex))
        }
        showJumpDialog = false
      },
    )
  }

  if (showAddOutlineDialog) {
    OutlineTitleDialog(
      title = "Add Outline Entry",
      initialValue = "Section — Page ${uiState.activePageIndex + 1}",
      onDismiss = { showAddOutlineDialog = false },
      onConfirm = { heading ->
        viewModel.addOutlineForCurrentPage(heading)
        showAddOutlineDialog = false
      },
    )
  }

  renamingOutlineItem?.let { editingItem ->
    OutlineTitleDialog(
      title = "Rename Outline Entry",
      initialValue = editingItem.title,
      onDismiss = { renamingOutlineItem = null },
      onConfirm = { newHeading ->
        viewModel.renameOutlineItem(editingItem.id, newHeading)
        renamingOutlineItem = null
      },
    )
  }

  templateEditPage?.let { editing ->
    ChangePageTemplateDialog(
      page = editing,
      customTemplates = uiState.templates.filter { !it.isBuiltIn },
      onDismiss = { templateEditPage = null },
      onConfirm = { tplId, paperColor ->
        viewModel.changePageTemplate(editing.id, tplId, paperColor)
        templateEditPage = null
      },
      onImportCustomTemplate = { uri, name ->
        viewModel.importCustomTemplate(context, uri, name, applyToPageId = editing.id)
        templateEditPage = null
      },
      onDeleteCustomTemplate = { tpl ->
        viewModel.deleteCustomTemplate(tpl)
      },
    )
  }
}

@Composable
private fun PageThumbnailCard(
  page: PageEntity,
  payload: PageContentPayload?,
  backgroundBitmap: Bitmap?,
  mediaBaseDir: File,
  totalPages: Int,
  isActive: Boolean,
  isMultiSelectMode: Boolean,
  isChecked: Boolean,
  onRequestThumbnailData: () -> Unit,
  onClick: () -> Unit,
  onToggleBookmark: () -> Unit,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onDuplicate: () -> Unit,
  onRotate: () -> Unit,
  onCopyPage: () -> Unit,
  onChangeTemplate: () -> Unit,
  onDelete: () -> Unit,
) {
  var showMenu by remember { mutableStateOf(false) }
  val ratio = (page.widthPt / page.heightPt).coerceIn(0.55f, 1.8f)

  LaunchedEffect(page.id, page.contentVersion, page.templateId, page.rotationDeg) {
    onRequestThumbnailData()
  }

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = if (isActive) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
      MaterialTheme.colorScheme.surfaceContainerLowest
    },
    border = BorderStroke(
      width = if (isActive || isChecked) 2.dp else 1.dp,
      color = if (isActive || isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    ),
    modifier = Modifier
      .fillMaxWidth()
      .adaptiveFocusableHighlight(RoundedCornerShape(18.dp))
      .clip(RoundedCornerShape(18.dp))
      .clickable(onClick = onClick)
      .testTag("page_thumb_${page.pageIndex}"),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(ratio)
          .clip(RoundedCornerShape(10.dp))
          .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
      ) {
        val cacheKey = remember(page, payload, backgroundBitmap) {
          PageThumbnailCache.buildKey(page, payload, backgroundBitmap != null && !backgroundBitmap.isRecycled)
        }
        val cachedThumb by produceState<Bitmap?>(
          initialValue = PageThumbnailCache.get(cacheKey),
          key1 = cacheKey,
        ) {
          value = PageThumbnailCache.getOrRender(
            page = page,
            payload = payload,
            backgroundBitmap = backgroundBitmap,
            mediaBaseDir = mediaBaseDir,
          )
        }

        val thumb = cachedThumb
        if (thumb != null && !thumb.isRecycled) {
          Image(
            bitmap = thumb.asImageBitmap(),
            contentDescription = "Page ${page.pageIndex + 1} preview",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(Color(page.paperColorArgb)),
          )
        }

        if (isMultiSelectMode) {
          Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = if (isChecked) "Selected" else "Not selected",
            tint = if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier
              .align(Alignment.TopEnd)
              .padding(6.dp)
              .size(22.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Page ${page.pageIndex + 1}",
          style = MaterialTheme.typography.labelLarge,
          color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onToggleBookmark, modifier = Modifier.size(34.dp)) {
            Icon(
              imageVector = if (page.isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
              contentDescription = "Toggle page bookmark",
              tint = if (page.isBookmarked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }
          Box {
            IconButton(onClick = { showMenu = true }, modifier = Modifier.size(34.dp)) {
              Icon(Icons.Rounded.MoreVert, contentDescription = "Page actions", modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
              if (page.pageIndex > 0) {
                DropdownMenuItem(
                  text = { Text("Move Up") },
                  leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null) },
                  onClick = {
                    onMoveUp()
                    showMenu = false
                  },
                )
              }
              if (page.pageIndex < totalPages - 1) {
                DropdownMenuItem(
                  text = { Text("Move Down") },
                  leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null) },
                  onClick = {
                    onMoveDown()
                    showMenu = false
                  },
                )
              }
              DropdownMenuItem(
                text = { Text("Duplicate") },
                leadingIcon = { Icon(Icons.Rounded.FileCopy, contentDescription = null) },
                onClick = {
                  onDuplicate()
                  showMenu = false
                },
              )
              DropdownMenuItem(
                text = { Text("Rotate 90°") },
                leadingIcon = { Icon(Icons.Rounded.RotateRight, contentDescription = null) },
                onClick = {
                  onRotate()
                  showMenu = false
                },
              )
              DropdownMenuItem(
                text = { Text("Copy Page") },
                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                onClick = {
                  onCopyPage()
                  showMenu = false
                },
              )
              DropdownMenuItem(
                text = { Text("Change Template") },
                leadingIcon = { Icon(Icons.Rounded.Style, contentDescription = null) },
                onClick = {
                  onChangeTemplate()
                  showMenu = false
                },
              )
              if (totalPages > 1) {
                DropdownMenuItem(
                  text = { Text("Delete Page", color = MaterialTheme.colorScheme.error) },
                  leadingIcon = {
                    Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                  },
                  onClick = {
                    onDelete()
                    showMenu = false
                  },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OutlineTitleDialog(
  title: String,
  initialValue: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var text by remember { mutableStateOf(initialValue) }
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(26.dp),
    title = { Text(title) },
    text = {
      OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text("Heading Title") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("outline_title_input"),
      )
    },
    confirmButton = {
      Button(onClick = { onConfirm(text.trim().ifEmpty { "Section" }) }) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun JumpToPageDialog(
  totalPages: Int,
  currentPageOneBased: Int,
  onDismiss: () -> Unit,
  onJump: (Int) -> Unit,
) {
  var text by remember { mutableStateOf(currentPageOneBased.toString()) }
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(26.dp),
    title = { Text("Jump to Page") },
    text = {
      OutlinedTextField(
        value = text,
        onValueChange = { value -> text = value.filter { it.isDigit() } },
        label = { Text("Page number (1–$totalPages)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
      )
    },
    confirmButton = {
      TextButton(
        onClick = {
          val parsed = text.toIntOrNull() ?: currentPageOneBased
          onJump(parsed.coerceIn(1, totalPages.coerceAtLeast(1)))
        },
      ) { Text("Go") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun ChangePageTemplateDialog(
  page: PageEntity,
  customTemplates: List<TemplateEntity>,
  onDismiss: () -> Unit,
  onConfirm: (templateId: String, paperColorArgb: Long) -> Unit,
  onImportCustomTemplate: (Uri, String) -> Unit,
  onDeleteCustomTemplate: (TemplateEntity) -> Unit,
) {
  var selectedTemplate by remember { mutableStateOf(page.templateId) }
  var selectedColor by remember { mutableStateOf(page.paperColorArgb) }
  var customName by remember { mutableStateOf("Custom Paper") }

  val templatePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      onImportCustomTemplate(uri, customName.trim().ifEmpty { "Custom Template" })
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(28.dp),
    title = { Text("Page ${page.pageIndex + 1} Template") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Built-in Paper Style", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          PaperTemplateType.entries.forEach { tpl ->
            ExpressiveMorphingChip(
              label = tpl.displayName,
              selected = selectedTemplate == tpl.id,
              onClick = { selectedTemplate = tpl.id },
            )
          }
        }

        if (customTemplates.isNotEmpty()) {
          Text("Custom Templates", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            customTemplates.forEach { tpl ->
              Row(verticalAlignment = Alignment.CenterVertically) {
                ExpressiveMorphingChip(
                  label = tpl.name,
                  selected = selectedTemplate == tpl.id,
                  onClick = { selectedTemplate = tpl.id },
                )
                IconButton(
                  onClick = { onDeleteCustomTemplate(tpl) },
                  modifier = Modifier.size(28.dp),
                ) {
                  Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete custom template ${tpl.name}",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
            }
          }
        }

        ExpressiveMorphingChip(
          label = "Import Custom Template (PDF / Image)",
          selected = false,
          icon = Icons.Rounded.UploadFile,
          onClick = { templatePicker.launch(arrayOf("application/pdf", "image/*")) },
          modifier = Modifier.testTag("import_custom_template_btn"),
        )

        Text("Paper Color", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          GreatnotesPaperColors.allPresets.forEach { (_, argb) ->
            val selected = selectedColor == argb
            Box(
              modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                  width = if (selected) 2.5.dp else 1.dp,
                  color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                  shape = CircleShape,
                )
                .clickable { selectedColor = argb },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = { onConfirm(selectedTemplate, selectedColor) }) {
        Text("Apply")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
