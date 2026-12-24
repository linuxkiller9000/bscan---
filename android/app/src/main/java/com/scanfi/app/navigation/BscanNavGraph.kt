package com.scanfi.app.navigation

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.scanfi.app.AppContainer
import com.scanfi.app.R
import com.scanfi.app.core.ui.icons.BscanIcons
import com.scanfi.app.feature.flow.CornersStep
import com.scanfi.app.feature.flow.PageStep
import com.scanfi.app.feature.flow.ScanFlowViewModel
import com.scanfi.app.feature.camera.CameraScreen
import com.scanfi.app.feature.home.HomeScreen
import com.scanfi.app.feature.home.HomeViewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.scanfi.app.feature.editor.EditorScreen
import com.scanfi.app.feature.editor.EditorViewModel
import com.scanfi.app.feature.export.ExportScreen
import com.scanfi.app.feature.export.ExportViewModel
import com.scanfi.app.feature.ocr.OcrScreen
import com.scanfi.app.feature.ocr.OcrViewModel
import com.scanfi.app.feature.importmedia.ImportedPreviewScreen
import com.scanfi.app.feature.importmedia.ImportedPreviewViewModel
import com.scanfi.app.feature.importmedia.rememberGalleryImagePicker
import com.scanfi.app.feature.projects.ProjectsScreen
import com.scanfi.app.feature.projects.ProjectsViewModel
import com.scanfi.app.feature.settings.SettingsScreen
import com.scanfi.app.feature.settings.SettingsViewModel

object BscanRoutes {
    const val HOME = "home"
    const val PROJECTS = "projects"
    const val SETTINGS = "settings"
    const val CAMERA = "camera"
    const val CAMERA_PATTERN = "camera?projectId={projectId}&retake={retake}"
    const val PREVIEW = "preview/{projectId}"
    const val EDIT = "edit/{projectId}/{pageId}"
    const val OCR = "ocr/{projectId}/{pageId}?unread={unread}"
    const val EXPORT = "export/{projectId}"
    const val ALL_PAGES = "all"

    /** The two steps after the shot: the corners he drags, then the page he reads. */
    const val SCAN_CORNERS = "scan/corners/{projectId}?pageId={pageId}"
    const val SCAN_PAGE = "scan/page/{projectId}?pageId={pageId}"

    /**
     * [pageId] null means the newest page of the project, which is what a fresh shot is. Opening a particular
     * page - the one he tapped in a project - has to carry its id, or every page but the last is unreachable.
     */
    fun scanCorners(projectId: String, pageId: String? = null) =
        "scan/corners/${Uri.encode(projectId)}?pageId=${Uri.encode(pageId ?: ALL_PAGES)}"
    fun scanPage(projectId: String, pageId: String? = null) =
        "scan/page/${Uri.encode(projectId)}?pageId=${Uri.encode(pageId ?: ALL_PAGES)}"

    fun edit(projectId: String, pageId: String) = "edit/${Uri.encode(projectId)}/${Uri.encode(pageId)}"
    /**
     * [unreadOnly] opens the reading screen set to read only the pages that have no text yet, which is what the
     * line on a project card means: fill the holes, do not re-read the chapter.
     */
    fun ocr(projectId: String, pageId: String?, unreadOnly: Boolean = false) =
        "ocr/${Uri.encode(projectId)}/${Uri.encode(pageId ?: ALL_PAGES)}?unread=$unreadOnly"
    fun export(projectId: String) = "export/${Uri.encode(projectId)}"

    fun camera(projectId: String? = null, retakePageId: String? = null): String {
        val q = listOfNotNull(
            projectId?.let { "projectId=${Uri.encode(it)}" },
            retakePageId?.let { "retake=${Uri.encode(it)}" },
        )
        return if (q.isEmpty()) CAMERA else "$CAMERA?${q.joinToString("&")}"
    }

    fun preview(projectId: String): String = "preview/${Uri.encode(projectId)}"
}

private enum class TopLevelTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    HOME(BscanRoutes.HOME, R.string.nav_home, Icons.Outlined.Home),
    PROJECTS(BscanRoutes.PROJECTS, R.string.nav_projects, BscanIcons.Folder),
    SETTINGS(BscanRoutes.SETTINGS, R.string.nav_settings, Icons.Outlined.Settings),
}

@Composable
fun BscanRootApp(
    container: AppContainer,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val topLevelRoutes = TopLevelTab.entries.map { it.route }.toSet()
    val showBottomBar = currentDestination?.route in topLevelRoutes

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    TopLevelTab.entries.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == tab.route
                        } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = stringResource(tab.labelRes),
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(tab.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BscanRoutes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable(BscanRoutes.HOME) {
                val vm: HomeViewModel = viewModel(
                    factory = HomeViewModel.factory(container.projectRepository),
                )
                HomeScreen(
                    viewModel = vm,
                    bitmapLoader = container.bitmapLoader,
                    onScanDocumentClick = { navController.navigate(BscanRoutes.CAMERA) },
                    onOpenProject = { projectId ->
                        navController.navigate(BscanRoutes.preview(projectId))
                    },
                    onReadProject = { projectId ->
                        navController.navigate(BscanRoutes.ocr(projectId, null, unreadOnly = true))
                    },
                    onSettingsClick = { navController.navigate(BscanRoutes.SETTINGS) },
                    onViewAllProjects = {
                        navController.navigate(BscanRoutes.PROJECTS) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }

            composable(BscanRoutes.PROJECTS) {
                val vm: ProjectsViewModel = viewModel(
                    factory = ProjectsViewModel.factory(container.projectRepository),
                )
                ProjectsScreen(
                    viewModel = vm,
                    bitmapLoader = container.bitmapLoader,
                    onOpenProject = { projectId ->
                        navController.navigate(BscanRoutes.preview(projectId))
                    },
                    onOpenPage = { projectId, pageId ->
                        navController.navigate(BscanRoutes.edit(projectId, pageId))
                    },
                    onReadProject = { projectId ->
                        navController.navigate(BscanRoutes.ocr(projectId, null, unreadOnly = true))
                    },
                )
            }

            composable(BscanRoutes.SETTINGS) {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.factory(
                        repository = container.projectRepository,
                        preferencesStore = container.preferencesStore,
                        bitmapLoader = container.bitmapLoader,
                    ),
                )
                SettingsScreen(viewModel = vm)
            }

            composable(
                route = BscanRoutes.CAMERA_PATTERN,
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("retake") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) { entry ->
                val targetProjectId = entry.arguments?.getString("projectId")
                val retakePageId = entry.arguments?.getString("retake")
                val homeVm: HomeViewModel = viewModel(
                    factory = HomeViewModel.factory(container.projectRepository),
                )
                val scope = rememberCoroutineScope()
                val fallbackErr = stringResource(R.string.preview_import_error)
                val context = LocalContext.current
                val launchGallery = rememberGalleryImagePicker(
                    onImagesPicked = { uris ->
                        if (targetProjectId != null) {
                            scope.launch {
                                val added = container.projectRepository.addImagesToProject(targetProjectId, uris)
                                added.onFailure {
                                    Toast.makeText(context, R.string.preview_import_error, Toast.LENGTH_LONG).show()
                                }
                                added.getOrNull()?.takeIf { it.skipped > 0 }?.let { summary ->
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.import_skipped_images, summary.skipped),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                                navController.popBackStack()
                            }
                        } else {
                            homeVm.importImages(
                                uris = uris,
                                fallbackErrorMessage = fallbackErr,
                                onProjectCreated = { projectId ->
                                    navController.navigate(BscanRoutes.preview(projectId)) {
                                        popUpTo(BscanRoutes.CAMERA_PATTERN) { inclusive = true }
                                    }
                                },
                            )
                        }
                    },
                )
                CameraScreen(
                    captureSaver = container.captureSaver,
                    preferencesStore = container.preferencesStore,
                    boundary = container.boundaryRouter,
                    projectId = targetProjectId,
                    retakePageId = retakePageId,
                    onBack = { navController.popBackStack() },
                    onFinished = { projectId ->
                        if (targetProjectId != null) {
                            navController.popBackStack()
                        } else {
                            // A fresh shot goes straight to the corners step: shot, corners, page.
                            navController.navigate(BscanRoutes.scanCorners(projectId)) {
                                popUpTo(BscanRoutes.CAMERA_PATTERN) { inclusive = true }
                            }
                        }
                    },
                    onImportFromGallery = { launchGallery() },
                )
            }

            composable(
                route = BscanRoutes.PREVIEW,
                arguments = listOf(navArgument("projectId") { type = NavType.StringType }),
            ) { entry ->
                val projectId = entry.arguments?.getString("projectId").orEmpty()
                val vm: ImportedPreviewViewModel = viewModel(
                    factory = ImportedPreviewViewModel.factory(
                        projectId = projectId,
                        repository = container.projectRepository,
                        preferencesStore = container.preferencesStore,
                    ),
                )
                ImportedPreviewScreen(
                    viewModel = vm,
                    bitmapLoader = container.bitmapLoader,
                    renderer = container.pageRenderer,
                    onBack = { navController.popBackStack() },
                    onScanMore = { navController.navigate(BscanRoutes.camera(projectId = projectId)) },
                    onRetake = { pid -> navController.navigate(BscanRoutes.camera(projectId = projectId, retakePageId = pid)) },
                    onEditPage = { pid -> navController.navigate(BscanRoutes.scanCorners(projectId, pid)) },
                    onOcr = { pid -> navController.navigate(BscanRoutes.scanPage(projectId, pid)) },
                    onExport = { navController.navigate(BscanRoutes.export(projectId)) },
                )
            }

            composable(
                route = BscanRoutes.EDIT,
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType },
                    navArgument("pageId") { type = NavType.StringType },
                ),
            ) { entry ->
                val pr = entry.arguments?.getString("projectId").orEmpty()
                val pg = entry.arguments?.getString("pageId").orEmpty()
                val vm: EditorViewModel = viewModel(factory = viewModelFactory { initializer { EditorViewModel(pr, pg, container) } })
                EditorScreen(
                    viewModel = vm,
                    // Leaving keeps the work. The crop he dragged is the shape the reading uses, and a Back that
                    // dropped it is how a page ends up read from the whole photo it was cut out of.
                    onBack = { vm.save { navController.popBackStack() } },
                    onOpenPage = { nextPageId ->
                        // Replace this page in the back stack: walking a chapter must not build a stack of sixty
                        // editors, and Back should still return to the project.
                        navController.navigate(BscanRoutes.edit(pr, nextPageId)) {
                            popUpTo(BscanRoutes.edit(pr, pg ?: nextPageId)) { inclusive = true }
                        }
                    },
                )
            }

            composable(
                route = BscanRoutes.SCAN_CORNERS,
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType },
                    navArgument("pageId") { type = NavType.StringType; defaultValue = BscanRoutes.ALL_PAGES },
                ),
            ) { entry ->
                val projectId = entry.arguments?.getString("projectId").orEmpty()
                val pageId = entry.arguments?.getString("pageId")?.takeUnless { it == BscanRoutes.ALL_PAGES }
                val vm: ScanFlowViewModel = viewModel(
                    factory = ScanFlowViewModel.factory(projectId, pageId, container),
                )
                LaunchedEffect(projectId, pageId) { vm.load() }
                val s by vm.state.collectAsStateWithLifecycle()
                CornersStep(
                    image = s.image,
                    corners = s.corners,
                    onCornersChange = vm::setCorners,
                    onNext = {
                        vm.saveCorners()
                        navController.navigate(BscanRoutes.scanPage(projectId, pageId))
                    },
                    onBack = { navController.popBackStack() },
                )
            }

            composable(
                route = BscanRoutes.SCAN_PAGE,
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType },
                    navArgument("pageId") { type = NavType.StringType; defaultValue = BscanRoutes.ALL_PAGES },
                ),
            ) { entry ->
                val projectId = entry.arguments?.getString("projectId").orEmpty()
                val pageId = entry.arguments?.getString("pageId")?.takeUnless { it == BscanRoutes.ALL_PAGES }
                val vm: ScanFlowViewModel = viewModel(
                    factory = ScanFlowViewModel.factory(projectId, pageId, container),
                )
                LaunchedEffect(projectId, pageId) {
                    vm.load()
                    vm.readIfNeeded()
                }
                val s by vm.state.collectAsStateWithLifecycle()
                val context = LocalContext.current
                val copied = stringResource(R.string.settings_diagnostics_copied)
                PageStep(
                    pageNumber = s.pageNumber,
                    pageCount = s.pageCount,
                    text = if (s.reading) stringResource(R.string.scanfi_reading) else s.text,
                    confidence = s.confidence,
                    onCopy = {
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.setPrimaryClip(android.content.ClipData.newPlainText("ScanFi", s.text))
                    },
                    onAgain = vm::readAgain,
                    onDone = {
                        vm.keep()
                        navController.popBackStack(BscanRoutes.HOME, inclusive = false)
                    },
                    onBack = { navController.popBackStack() },
                )
            }

            composable(
                route = BscanRoutes.OCR,
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType },
                    navArgument("pageId") { type = NavType.StringType },
                    navArgument("unread") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                val pr = entry.arguments?.getString("projectId").orEmpty()
                val pg = entry.arguments?.getString("pageId")?.takeIf { it != BscanRoutes.ALL_PAGES }
                val unreadOnly = entry.arguments?.getBoolean("unread") ?: false
                val vm: OcrViewModel = viewModel(
                    factory = viewModelFactory { initializer { OcrViewModel(pr, pg, container, unreadOnly) } },
                )
                OcrScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenPage = { pageId -> navController.navigate(BscanRoutes.edit(pr, pageId)) },
                    bitmapLoader = container.bitmapLoader,
                )
            }

            composable(
                route = BscanRoutes.EXPORT,
                arguments = listOf(navArgument("projectId") { type = NavType.StringType }),
            ) { entry ->
                val pr = entry.arguments?.getString("projectId").orEmpty()
                val vm: ExportViewModel = viewModel(factory = viewModelFactory { initializer { ExportViewModel(pr, container) } })
                ExportScreen(viewModel = vm, onBack = { navController.popBackStack() })
            }
        }
    }
}
