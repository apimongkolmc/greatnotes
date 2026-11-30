package com.example.greatnotes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.material3.minimumInteractiveComponentSize
import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.greatnotes.core.adaptive.NavigationLayoutType
import com.example.greatnotes.core.adaptive.ProvideAdaptiveWindowProfile
import com.example.greatnotes.core.adaptive.adaptiveFocusableHighlight
import com.example.greatnotes.core.adaptive.rememberAdaptiveWindowProfile
import com.example.greatnotes.core.display.CastOrientationTransitionEngine
import com.example.greatnotes.core.display.CastPresentationContentStage
import com.example.greatnotes.core.display.ExternalDisplayManager
import com.example.greatnotes.core.display.PendingDocumentOpen
import com.example.greatnotes.core.display.findActivity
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
  TopNavItem("documents", "Notes", Icons.Rounded.AutoStories, Icons.Outlined.AutoStories),
  TopNavItem("search", "Search", Icons.Rounded.Search, Icons.Outlined.Search),
  TopNavItem("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
)

private val railNavItems = listOf(
  TopNavItem("documents", "Notes", Icons.Rounded.AutoStories, Icons.Outlined.AutoStories),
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

  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }
  val externalDisplayManager = remember(context) { ExternalDisplayManager(context) }

  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: GreatnotesRoutes.ROUTE_LIBRARY
  val isInWorkspace = currentRoute == GreatnotesRoutes.ROUTE_WORKSPACE

  DisposableEffect(externalDisplayManager) {
    externalDisplayManager.startMonitoring(
      initialMode = libraryState.settings.externalDisplayMode,
      initialLockScreenEnabled = libraryState.settings.castViewLockScreenEnabled,
      initialHorizontalCastingEnabled = libraryState.settings.horizontalCastingEnabled,
    )
    onDispose {}
  }

  LaunchedEffect(libraryState.settings.externalDisplayMode) {
    externalDisplayManager.updateMode(libraryState.settings.externalDisplayMode)
  }

  LaunchedEffect(libraryState.settings.castViewLockScreenEnabled) {
    externalDisplayManager.updateLockScreenEnabled(libraryState.settings.castViewLockScreenEnabled)
  }

  LaunchedEffect(libraryState.settings.horizontalCastingEnabled) {
    externalDisplayManager.updateHorizontalCastingEnabled(libraryState.settings.horizontalCastingEnabled)
  }

  LaunchedEffect(isInWorkspace) {
    externalDisplayManager.onEditorVisibilityChanged(isInWorkspace)
  }

  // Flush pending autosaves and drive Cast View Lock Screen / Suspension lifecycle transitions
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, activity, externalDisplayManager) {
    val observer = LifecycleEventObserver { _, event ->
      val changingConfigs = activity?.isChangingConfigurations == true
      val finishing = activity?.isFinishing == true
      when (event) {
        Lifecycle.Event.ON_START -> {
          externalDisplayManager.onHostActivityStarted()
        }
        Lifecycle.Event.ON_RESUME -> {
          externalDisplayManager.onHostActivityForegrounded()
        }
        Lifecycle.Event.ON_PAUSE -> {
          workspaceViewModel.flushPendingSaves()
          externalDisplayManager.onHostActivityPaused(
            changingConfigurations = changingConfigs,
            finishing = finishing,
          )
        }
        Lifecycle.Event.ON_STOP -> {
          workspaceViewModel.flushPendingSaves()
          externalDisplayManager.onHostActivityStopped(
            changingConfigurations = changingConfigs,
            finishing = finishing,
          )
        }
        Lifecycle.Event.ON_DESTROY -> {
          externalDisplayManager.onHostActivityDestroyed(
            changingConfigurations = changingConfigs,
            finishing = finishing,
          )
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      if (activity?.isChangingConfigurations != true) {
        externalDisplayManager.release()
      }
    }
  }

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

  var pendingScreenShareDocumentOpen by remember { mutableStateOf<PendingDocumentOpen?>(null) }
  var documentOpenRequestCounter by remember { mutableLongStateOf(0L) }

  val openDocInWorkspace: (String, String?) -> Unit = { docId, pageId ->
    val hasSharedDisplay = externalDisplayManager.state.value.connectedDisplays.isNotEmpty()
    val requiresHorizontalFlow = CastOrientationTransitionEngine.requiresHorizontalCastingFlow(
      mode = libraryState.settings.externalDisplayMode,
      horizontalCastingEnabled = libraryState.settings.horizontalCastingEnabled,
    )
    if (hasSharedDisplay && requiresHorizontalFlow) {
      // Horizontal Casting Step 1: Defer document load & temporarily mirror phone screen
      // while rotating phone horizontally and confirming horizontal mode before Step 3!
      documentOpenRequestCounter += 1L
      externalDisplayManager.setPresentationContentStage(
        CastPresentationContentStage.MIRROR_PHONE_DURING_ROTATION,
      )
      pendingScreenShareDocumentOpen = PendingDocumentOpen(
        documentId = docId,
        initialPageId = pageId,
        requestId = documentOpenRequestCounter,
      )
      navController.navigate(GreatnotesRoutes.ROUTE_WORKSPACE) { launchSingleTop = true }
    } else {
      pendingScreenShareDocumentOpen = null
      externalDisplayManager.setPresentationContentStage(CastPresentationContentStage.LIVE_DOCUMENT)
      workspaceViewModel.openDocument(docId, pageId)
      navController.navigate(GreatnotesRoutes.ROUTE_WORKSPACE) { launchSingleTop = true }
    }
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val windowProfile = rememberAdaptiveWindowProfile(
      maxWidthDp = maxWidth.value,
      maxHeightDp = maxHeight.value,
    )
    val useSideNav = windowProfile.navigationLayout != NavigationLayoutType.BOTTOM_BAR
    val usePermanentDrawer = windowProfile.navigationLayout == NavigationLayoutType.PERMANENT_DRAWER
    val isExpandedLayout = windowProfile.isExpandedWidth || useSideNav
    val horizontalSafeInsets = WindowInsets.displayCutout
      .union(WindowInsets.navigationBars)
      .only(WindowInsetsSides.Horizontal)

    ProvideAdaptiveWindowProfile(profile = windowProfile) {
      Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
          if (!useSideNav && !isInWorkspace) {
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
                  label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  modifier = Modifier
                    .adaptiveFocusableHighlight(RoundedCornerShape(16.dp))
                    .testTag("nav_bar_${item.id}"),
                )
              }
            }
          }
        },
      ) { innerPadding ->
        Row(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .then(if (isInWorkspace) Modifier else Modifier.windowInsetsPadding(horizontalSafeInsets)),
        ) {
          if (usePermanentDrawer && !isInWorkspace) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
              modifier = Modifier
                .width(if (windowProfile.isTelevision) 244.dp else 224.dp)
                .fillMaxHeight()
                .statusBarsPadding()
                .testTag("permanent_navigation_drawer"),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxHeight()
                  .verticalScroll(rememberScrollState())
                  .padding(horizontal = 12.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                  ) {
                    Text(
                      text = "GN",
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                  }
                  Column {
                    Text(
                      text = "Greatnotes",
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                      text = windowProfile.formFactor.displayName,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                Spacer(modifier = Modifier.height(6.dp))
                railNavItems.forEach { item ->
                  val selected = isTopItemSelected(item.id)
                  Surface(
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                      .fillMaxWidth()
                      .minimumInteractiveComponentSize()
                      .clip(CircleShape)
                      .adaptiveFocusableHighlight(CircleShape)
                      .clickable { navigateToTopItem(item.id) }
                      .testTag("nav_rail_${item.id}"),
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                      Icon(
                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                        contentDescription = item.label,
                        modifier = Modifier.size(22.dp),
                      )
                      Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }
              }
            }
          } else if (useSideNav && !isInWorkspace) {
            NavigationRail(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding(),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxHeight()
                  .verticalScroll(rememberScrollState())
                  .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = "GN",
                  style = MaterialTheme.typography.titleLarge,
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.padding(bottom = if (windowProfile.isCompactHeight) 6.dp else 14.dp),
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
                    label = if (windowProfile.isCompactHeight) null else {
                      { Text(item.label, maxLines = 1) }
                    },
                    modifier = Modifier
                      .adaptiveFocusableHighlight(RoundedCornerShape(16.dp))
                      .testTag("nav_rail_${item.id}"),
                  )
                }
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
                    externalDisplayManager = externalDisplayManager,
                    pendingDocumentOpen = pendingScreenShareDocumentOpen,
                    onBeginConfirmedDocumentLoad = { req ->
                      workspaceViewModel.openDocument(req.documentId, req.initialPageId)
                    },
                    onConsumePendingDocumentOpen = { reqId ->
                      if (pendingScreenShareDocumentOpen?.requestId == reqId) {
                        pendingScreenShareDocumentOpen = null
                      }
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
}

