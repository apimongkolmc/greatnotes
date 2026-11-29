package com.example.greatnotes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.greatnotes.feature.library.LibraryScreen
import com.example.greatnotes.feature.library.LibrarySection
import com.example.greatnotes.feature.library.LibraryViewModel
import com.example.greatnotes.feature.library.SearchScreen
import com.example.greatnotes.feature.settings.SettingsScreen
import com.example.greatnotes.feature.workspace.WorkspaceEditorScreen
import com.example.greatnotes.feature.workspace.WorkspaceViewModel

object GreatnotesRoutes {
  const val ROUTE_LIBRARY = "library"
  const val ROUTE_SEARCH = "search"
  const val ROUTE_SETTINGS = "settings"
  const val ROUTE_WORKSPACE = "workspace"
}

private data class TopNavItem(
  val id: String,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
)

private val compactNavItems = listOf(
  TopNavItem("documents", "Documents", Icons.Rounded.AutoStories, Icons.Outlined.AutoStories),
  TopNavItem("favorites", "Favorites", Icons.Rounded.Star, Icons.Outlined.StarBorder),
  TopNavItem("search", "Search", Icons.Rounded.Search, Icons.Outlined.Search),
  TopNavItem("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
)

private val railNavItems = listOf(
  TopNavItem("documents", "Documents", Icons.Rounded.AutoStories, Icons.Outlined.AutoStories),
  TopNavItem("favorites", "Favorites", Icons.Rounded.Star, Icons.Outlined.StarBorder),
  TopNavItem("shared", "Shared", Icons.Rounded.FolderShared, Icons.Outlined.FolderShared),
  TopNavItem("trash", "Trash", Icons.Rounded.Delete, Icons.Outlined.Delete),
  TopNavItem("search", "Search", Icons.Rounded.Search, Icons.Outlined.Search),
  TopNavItem("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
)

@Composable
fun GreatnotesApp(
  container: AppContainer,
  modifier: Modifier = Modifier,
) {
  val navController = rememberNavController()
  val libraryViewModel: LibraryViewModel = viewModel(
    factory = LibraryViewModel.factory(
      container.libraryRepository,
      container.documentFeatureRepository,
      container.settingsRepository,
    ),
  )
  val workspaceViewModel: WorkspaceViewModel = viewModel(
    factory = WorkspaceViewModel.factory(
      container.libraryRepository,
      container.documentFeatureRepository,
      container.autoSaveCoordinator,
      container.audioNotesRepository,
      container.audioNoteManager,
      container.studyRepository,
    ),
  )

  val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
  val workspaceState by workspaceViewModel.uiState.collectAsStateWithLifecycle()
  val recoveryReport by container.recoveryReport.collectAsStateWithLifecycle()

  // Flush pending autosaves cleanly when the app moves to background
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        workspaceViewModel.flushPendingSaves()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: GreatnotesRoutes.ROUTE_LIBRARY
  val isInWorkspace = currentRoute == GreatnotesRoutes.ROUTE_WORKSPACE

  val navigateToTopItem: (String) -> Unit = { itemId ->
    when (itemId) {
      "documents" -> {
        libraryViewModel.selectSection(LibrarySection.DOCUMENTS)
        navController.navigate(GreatnotesRoutes.ROUTE_LIBRARY) { launchSingleTop = true }
      }
      "favorites" -> {
        libraryViewModel.selectSection(LibrarySection.FAVORITES)
        navController.navigate(GreatnotesRoutes.ROUTE_LIBRARY) { launchSingleTop = true }
      }
      "shared" -> {
        libraryViewModel.selectSection(LibrarySection.SHARED)
        navController.navigate(GreatnotesRoutes.ROUTE_LIBRARY) { launchSingleTop = true }
      }
      "trash" -> {
        libraryViewModel.selectSection(LibrarySection.TRASH)
        navController.navigate(GreatnotesRoutes.ROUTE_LIBRARY) { launchSingleTop = true }
      }
      "search" -> navController.navigate(GreatnotesRoutes.ROUTE_SEARCH) { launchSingleTop = true }
      "settings" -> {
        libraryViewModel.refreshStorageUsage()
        navController.navigate(GreatnotesRoutes.ROUTE_SETTINGS) { launchSingleTop = true }
      }
    }
  }

  val isTopItemSelected: (String) -> Boolean = { itemId ->
    when (itemId) {
      "documents" -> currentRoute == GreatnotesRoutes.ROUTE_LIBRARY &&
        (libraryState.section == LibrarySection.DOCUMENTS || libraryState.section == LibrarySection.RECENT)
      "favorites" -> currentRoute == GreatnotesRoutes.ROUTE_LIBRARY && libraryState.section == LibrarySection.FAVORITES
      "shared" -> currentRoute == GreatnotesRoutes.ROUTE_LIBRARY && libraryState.section == LibrarySection.SHARED
      "trash" -> currentRoute == GreatnotesRoutes.ROUTE_LIBRARY && libraryState.section == LibrarySection.TRASH
      "search" -> currentRoute == GreatnotesRoutes.ROUTE_SEARCH
      "settings" -> currentRoute == GreatnotesRoutes.ROUTE_SETTINGS
      else -> false
    }
  }

  val openDocInWorkspace: (String, String?) -> Unit = { docId, pageId ->
    workspaceViewModel.openDocument(docId, pageId)
    navController.navigate(GreatnotesRoutes.ROUTE_WORKSPACE) { launchSingleTop = true }
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isExpandedLayout = maxWidth >= 640.dp

    Scaffold(
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      bottomBar = {
        if (!isExpandedLayout && !isInWorkspace) {
          NavigationBar(
            windowInsets = WindowInsets.navigationBars,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          ) {
            compactNavItems.forEach { item ->
              val selected = isTopItemSelected(item.id)
              NavigationBarItem(
                selected = selected,
                onClick = { navigateToTopItem(item.id) },
                icon = {
                  Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = item.label,
                  )
                },
                label = { Text(item.label) },
                modifier = Modifier.testTag("nav_bar_${item.id}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (isExpandedLayout && !isInWorkspace) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
              .fillMaxHeight()
              .statusBarsPadding(),
          ) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = "GN",
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(bottom = 16.dp),
            )
            railNavItems.forEach { item ->
              val selected = isTopItemSelected(item.id)
              NavigationRailItem(
                selected = selected,
                onClick = { navigateToTopItem(item.id) },
                icon = {
                  Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = item.label,
                  )
                },
                label = { Text(item.label) },
                modifier = Modifier.testTag("nav_rail_${item.id}"),
              )
            }
          }
        }

        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .then(if (isInWorkspace) Modifier else Modifier.statusBarsPadding()),
        ) {
          // Startup crash-recovery banner if any orphaned temp files or issues were detected
          if (!isInWorkspace) {
            recoveryReport?.let { report ->
              Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = if (report.corruptedPageFilesDetected.isEmpty()) {
                      "Recovered workspace cleanly (${report.orphanedTempFilesCleaned} incomplete temp file(s) cleaned)."
                    } else {
                      "Detected ${report.corruptedPageFilesDetected.size} damaged page file(s). Other pages remain safe."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                  )
                  TextButton(onClick = { container.dismissRecoveryNotice() }) {
                    Text("Dismiss")
                  }
                }
              }
            }
          }

          Box(modifier = Modifier.weight(1f)) {
            NavHost(
              navController = navController,
              startDestination = GreatnotesRoutes.ROUTE_LIBRARY,
            ) {
              composable(GreatnotesRoutes.ROUTE_LIBRARY) {
                LibraryScreen(
                  uiState = libraryState,
                  openTabCount = workspaceState.openTabs.size,
                  isExpandedWidth = isExpandedLayout,
                  viewModel = libraryViewModel,
                  onOpenDocument = { docId -> openDocInWorkspace(docId, null) },
                  onResumeWorkspace = {
                    navController.navigate(GreatnotesRoutes.ROUTE_WORKSPACE) { launchSingleTop = true }
                  },
                )
              }
              composable(GreatnotesRoutes.ROUTE_SEARCH) {
                SearchScreen(
                  uiState = libraryState,
                  onQueryChange = { libraryViewModel.updateSearchQuery(it) },
                  onOpenFolder = { folderId ->
                    libraryViewModel.openFolder(folderId)
                    navController.navigate(GreatnotesRoutes.ROUTE_LIBRARY) { launchSingleTop = true }
                  },
                  onOpenDocument = openDocInWorkspace,
                )
              }
              composable(GreatnotesRoutes.ROUTE_SETTINGS) {
                SettingsScreen(
                  settings = libraryState.settings,
                  storageUsageBytes = libraryState.storageUsageBytes,
                  settingsRepository = container.settingsRepository,
                  backupManager = container.backupManager,
                  onStorageChanged = { libraryViewModel.refreshStorageUsage() },
                )
              }
              composable(GreatnotesRoutes.ROUTE_WORKSPACE) {
                WorkspaceEditorScreen(
                  uiState = workspaceState,
                  settings = libraryState.settings,
                  settingsRepository = container.settingsRepository,
                  isExpandedWidth = isExpandedLayout,
                  viewModel = workspaceViewModel,
                  onNavigateBackToLibrary = {
                    navController.popBackStack(GreatnotesRoutes.ROUTE_LIBRARY, inclusive = false)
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
