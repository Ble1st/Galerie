package de.ble1st.galerie.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import de.ble1st.galerie.ui.edit.EditScreen
import de.ble1st.galerie.ui.edit.EditViewModel
import de.ble1st.galerie.ui.gallery.GalleryScreen
import de.ble1st.galerie.ui.gallery.GalleryViewModel
import de.ble1st.galerie.ui.remote.RemoteScreen
import de.ble1st.galerie.ui.remote.RemoteViewModel
import de.ble1st.galerie.ui.settings.WebDavSettingsScreen
import de.ble1st.galerie.ui.settings.WebDavSettingsViewModel
import de.ble1st.galerie.ui.viewer.MediaViewerScreen

private object Routes {
    const val GALLERY = "gallery"
    const val SETTINGS = "settings"
    const val REMOTE = "remote"
    const val VIEWER = "viewer/{id}"
    const val EDIT = "edit/{id}"
}

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    // Eine gemeinsame GalleryViewModel-Instanz für "gallery" und "viewer" (statt pro Route neu
    // erzeugt), damit der Betrachter beim Öffnen nicht erneut den ganzen MediaStore abfragen muss
    // und stattdessen direkt in der bereits geladenen Liste blättern kann.
    val galleryViewModel: GalleryViewModel = viewModel()

    NavHost(navController = navController, startDestination = Routes.GALLERY) {
        composable(Routes.GALLERY) {
            GalleryScreen(
                viewModel = galleryViewModel,
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenRemote = { navController.navigate(Routes.REMOTE) },
                onOpenViewer = { item -> navController.navigate("viewer/${item.id}") },
            )
        }
        composable(
            route = Routes.VIEWER,
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { entry ->
            val id = entry.arguments?.getLong("id") ?: 0L
            val galleryState by galleryViewModel.uiState.collectAsState()
            MediaViewerScreen(
                items = galleryState.items,
                startId = id,
                onBack = { navController.popBackStack() },
                onEdit = { item -> navController.navigate("edit/${item.id}") },
            )
        }
        composable(
            route = Routes.EDIT,
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { entry ->
            val id = entry.arguments?.getLong("id") ?: 0L
            val galleryState by galleryViewModel.uiState.collectAsState()
            val item = galleryState.items.firstOrNull { it.id == id }
            val editViewModel: EditViewModel = viewModel()
            if (item != null) {
                EditScreen(viewModel = editViewModel, item = item, onBack = { navController.popBackStack() })
            }
        }
        composable(Routes.SETTINGS) {
            val viewModel: WebDavSettingsViewModel = viewModel()
            WebDavSettingsScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
        }
        composable(Routes.REMOTE) {
            val viewModel: RemoteViewModel = viewModel()
            RemoteScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
            )
        }
    }
}
