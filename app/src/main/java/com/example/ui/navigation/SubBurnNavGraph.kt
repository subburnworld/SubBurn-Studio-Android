package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.local.StudioPreferences
import com.example.di.AppContainer
import com.example.editor.EditorViewModel
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.HomeViewModel
import com.example.ui.screens.OverlayManagerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SubtitleManagerScreen
import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
data class EditorRoute(val projectId: String)

@Serializable
data class SubtitleManagerRoute(val projectId: String)

@Serializable
data class OverlayManagerRoute(val projectId: String)

@Serializable
data class ExportRoute(val projectId: String?)

@Serializable
object SettingsRoute

@Composable
fun SubBurnNavGraph(
    container: AppContainer,
    preferences: StudioPreferences,
) {
    val navController = rememberNavController()

    val homeViewModel: HomeViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return HomeViewModel(
                    projectRepository = container.projectRepository,
                    preferencesRepository = container.preferencesRepository,
                    videoInspector = container.videoInspector,
                ) as T
            }
        }
    )

    val editorViewModel: EditorViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return EditorViewModel(
                    projectRepository = container.projectRepository,
                    preferencesRepository = container.preferencesRepository,
                    fileStorage = container.fileStorage,
                    videoInspector = container.videoInspector,
                    waveformExtractor = container.waveformExtractor,
                    fontManager = container.fontManager,
                ) as T
            }
        }
    )

    NavHost(
        navController = navController,
        startDestination = HomeRoute,
    ) {
        composable<HomeRoute> {
            HomeScreen(
                viewModel = homeViewModel,
                onOpenProject = { projectId ->
                    editorViewModel.loadProject(projectId)
                    navController.navigate(EditorRoute(projectId))
                },
                onOpenExportHistory = {
                    navController.navigate(ExportRoute(null))
                },
                onOpenSettings = {
                    navController.navigate(SettingsRoute)
                }
            )
        }

        composable<EditorRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<EditorRoute>()
            EditorScreen(
                projectId = route.projectId,
                viewModel = editorViewModel,
                compositor = container.compositor,
                preferences = preferences,
                onBack = { navController.popBackStack() },
                onOpenSubtitles = { navController.navigate(SubtitleManagerRoute(route.projectId)) },
                onOpenOverlays = { navController.navigate(OverlayManagerRoute(route.projectId)) },
                onOpenExport = { navController.navigate(ExportRoute(route.projectId)) },
            )
        }

        composable<SubtitleManagerRoute> {
            SubtitleManagerScreen(
                viewModel = editorViewModel,
                onBack = { navController.popBackStack() },
            )
        }

        composable<OverlayManagerRoute> {
            OverlayManagerScreen(
                viewModel = editorViewModel,
                projectRepository = container.projectRepository,
                onBack = { navController.popBackStack() },
            )
        }

        composable<ExportRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ExportRoute>()
            ExportScreen(
                viewModel = if (route.projectId != null) editorViewModel else null,
                projectRepository = container.projectRepository,
                exportCoordinator = container.exportCoordinator,
                videoInspector = container.videoInspector,
                onBack = { navController.popBackStack() },
            )
        }

        composable<SettingsRoute> {
            SettingsScreen(
                preferencesRepository = container.preferencesRepository,
                fontManager = container.fontManager,
                fileStorage = container.fileStorage,
                projectRepository = container.projectRepository,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
