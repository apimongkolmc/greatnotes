package com.example.greatnotes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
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
import com.example.greatnotes.core.adaptive.ProvideAdaptiveWindowProfile
import com.example.greatnotes.core.adaptive.rememberAdaptiveWindowProfile
import com.example.greatnotes.core.display.CastOrientationTransitionEngine
import com.example.greatnotes.core.display.CastPresentationContentStage
import com.example.greatnotes.core.display.ExternalDisplayManager
import com.example.greatnotes.core.display.PendingDocumentOpen
import com.example.greatnotes.core.display.findActivity
import com.example.greatnotes.feature.library.LibraryScreen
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
      initialPrivacyModeEnabled = libraryState.settings.castPrivacyModeEnabled,
      initialPrivacyBackgroundPreset = libraryState.settings.castPrivacyBackgroundPreset,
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

  LaunchedEffect(libraryState.settings.castPrivacyModeEnabled) {
    externalDisplayManager.updatePrivacyModeEnabled(libraryState.settings.castPrivacyModeEnabled)
  }

  LaunchedEffect(libraryState.settings.castPrivacyBackgroundPreset) {
    externalDisplayManager.updatePrivacyBackgroundPreset(libraryState.settings.castPrivacyBackgroundPreset)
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

  val navigateBackToLibrary: () -> Unit = {
    if (!navController.popBackStack(GreatnotesRoutes.ROUTE_LIBRARY, inclusive = false)) {
      navController.navigate(GreatnotesRoutes.ROUTE_LIBRARY) { launchSingleTop = true }
    }
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val windowProfile = rememberAdaptiveWindowProfile(
      maxWidthDp = maxWidth.value,
      maxHeightDp = maxHeight.value,
    )
    val isExpandedLayout = windowProfile.isExpandedWidth || windowProfile.widthDp >= 600f
    val horizontalSafeInsets = WindowInsets.displayCutout
      .union(WindowInsets.navigationBars)
      .only(WindowInsetsSides.Horizontal)

    ProvideAdaptiveWindowProfile(profile = windowProfile) {
      // Greatnotes 2.0: Bottom navigation completely removed — full screen space belongs to the library.
      Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
      ) { innerPadding ->
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .then(
              if (isInWorkspace) {
                Modifier
              } else {
                Modifier
                  .windowInsetsPadding(horizontalSafeInsets)
                  .statusBarsPadding()
              },
            ),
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
                  onOpenSearch = {
                    navController.navigate(GreatnotesRoutes.ROUTE_SEARCH) { launchSingleTop = true }
                  },
                  onOpenSettings = {
                    libraryViewModel.refreshStorageUsage()
                    navController.navigate(GreatnotesRoutes.ROUTE_SETTINGS) { launchSingleTop = true }
                  },
                )
              }
              composable(GreatnotesRoutes.ROUTE_SEARCH) {
                SearchScreen(
                  uiState = libraryState,
                  onQueryChange = { libraryViewModel.updateSearchQuery(it) },
                  onOpenFolder = { folderId ->
                    libraryViewModel.openFolder(folderId)
                    navigateBackToLibrary()
                  },
                  onOpenDocument = openDocInWorkspace,
                  onNavigateBack = navigateBackToLibrary,
                )
              }
              composable(GreatnotesRoutes.ROUTE_SETTINGS) {
                SettingsScreen(
                  settings = libraryState.settings,
                  storageUsageBytes = libraryState.storageUsageBytes,
                  settingsRepository = container.settingsRepository,
                  backupManager = container.backupManager,
                  onStorageChanged = { libraryViewModel.refreshStorageUsage() },
                  onNavigateBack = navigateBackToLibrary,
                )
              }
              composable(GreatnotesRoutes.ROUTE_WORKSPACE) {
                WorkspaceEditorScreen(
                  uiState = workspaceState,
                  settings = libraryState.settings,
                  settingsRepository = container.settingsRepository,
                  isExpandedWidth = isExpandedLayout,
                  viewModel = workspaceViewModel,
                  onNavigateBackToLibrary = navigateBackToLibrary,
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

