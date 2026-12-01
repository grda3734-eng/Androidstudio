package com.codebloom.androidstudio.navigation

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.codebloom.androidstudio.ui.screen.dashboard.DashboardScreen
import com.codebloom.androidstudio.ui.screen.dependencies.DependenciesScreen
import com.codebloom.androidstudio.ui.screen.editor.EditorScreen
import com.codebloom.androidstudio.ui.screen.mapping.MappingViewerScreen
import com.codebloom.androidstudio.ui.screen.export.ExportProjectScreen
import com.codebloom.androidstudio.ui.screen.export.ExportProjectViewModel
import com.codebloom.androidstudio.ui.screen.export.ExportSuccessScreen
import com.codebloom.androidstudio.ui.screen.newproject.NewProjectScreen
import com.codebloom.androidstudio.ui.screen.projectsettings.ProjectSettingsScreenGuarded
import com.codebloom.androidstudio.ui.screen.settings.SettingsScreen
import com.codebloom.androidstudio.ui.screen.settings.about.AboutScreen
import com.codebloom.androidstudio.ui.screen.settings.appearance.AppearanceScreen
import com.codebloom.androidstudio.ui.screen.settings.performance.PerformanceScreen
import com.codebloom.androidstudio.ui.screen.settings.storage.StorageScreen

/**
 * FIX-BUG12: Navigation auto-decodes Uri-encoded path segments, but to be
 * safe (and to support versions that don't auto-decode), we only decode
 * when the string STILL contains "%2F" (encoded slash). This avoids
 * double-decoding paths that legitimately contain '%' (e.g. a project
 * under "/storage/foo%20bar/project").
 */
private fun decodePathSafely(raw: String): String {
    if (raw.isEmpty()) return raw
    return if (raw.contains("%2f", ignoreCase = true)) {
        try { android.net.Uri.decode(raw) } catch (_: Exception) { raw }
    } else raw
}

@Composable
fun AppNavHost() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Routes.DASHBOARD,

        // ═══ SMOOTHER_V2 — Soft slide+fade (340/270 ms) ═══
        // [UX-NAV-SLIDE] Larger offsets: it/4 (enter) and it/6 (exit).
        // it/14 (previous) was ~7% width — perceptually invisible.
        enterTransition = {
            slideInHorizontally(
                animationSpec = tween(340, easing = FastOutSlowInEasing),
                initialOffsetX = { it / 4 }
            ) + fadeIn(animationSpec = tween(300, easing = FastOutSlowInEasing))
        },
        exitTransition = {
            slideOutHorizontally(
                animationSpec = tween(270, easing = FastOutLinearInEasing),
                targetOffsetX = { -it / 6 }
            ) + fadeOut(animationSpec = tween(230, easing = FastOutLinearInEasing))
        },
        popEnterTransition = {
            slideInHorizontally(
                animationSpec = tween(340, easing = FastOutSlowInEasing),
                initialOffsetX = { -it / 4 }
            ) + fadeIn(animationSpec = tween(300, easing = FastOutSlowInEasing))
        },
        popExitTransition = {
            slideOutHorizontally(
                animationSpec = tween(270, easing = FastOutLinearInEasing),
                targetOffsetX = { it / 6 }
            ) + fadeOut(animationSpec = tween(230, easing = FastOutLinearInEasing))
        }
    ) {

        composable(Routes.DASHBOARD) {
            DashboardScreen(
                onOpenProject = { path -> navController.navigate(Routes.editor(path)) },
                onNewProject = { navController.navigate(Routes.NEW_PROJECT) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onExportProject = { path -> navController.navigate(Routes.exportProject(path)) }
            )
        }

        composable(Routes.NEW_PROJECT) {
            NewProjectScreen(
                onCreated = { path ->
                    if (path.isNotBlank()) {
                        navController.navigate(Routes.editor(path)) {
                            // FIX-NAV-STATE: popUpTo(NEW_PROJECT, inclusive) is
                            // what we actually want — remove the form from
                            // back stack so Back from Editor returns to
                            // Dashboard, not the completed form.
                            // saveState=true on Dashboard was meaningless
                            // here (Dashboard itself wasn't being popped).
                            popUpTo(Routes.NEW_PROJECT) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.EDITOR) { entry ->
            val encoded = entry.arguments?.getString("projectId") ?: ""
            val path = try {
                String(android.util.Base64.decode(
                    encoded,
                    android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
                ))
            } catch (_: Exception) { "" }
            EditorScreen(
                onOpenProjectSettings = { p ->
                    navController.navigate(Routes.projectSettings(p))
                },
                projectId = path,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.PROJECT_SETTINGS) { entry ->
            val raw = entry.arguments?.getString("projectId") ?: ""
            val path = decodePathSafely(raw)  // FIX-BUG12
            ProjectSettingsScreenGuarded(
                projectPath = path,
                onBack = { navController.popBackStack() },
                onSaved = {
                    navController.popBackStack()
                },
            )
        }

        composable(Routes.DEPENDENCIES) { entry ->
            val raw = entry.arguments?.getString("projectId") ?: ""
            val path = decodePathSafely(raw)  // FIX-BUG12
            DependenciesScreen(
                projectPath = path,
                onBack = { navController.popBackStack() }
            )
        }

        
        composable(Routes.EXPORT_PROJECT) { entry ->
            val encoded = entry.arguments?.getString("projectPath") ?: ""
            // FIX-BUG12: use safe decode — plain Uri.decode() would corrupt
            // paths that legitimately contain '%' (double-decode).
            val path = decodePathSafely(encoded)
            
            val exportViewModel: ExportProjectViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
            val state by exportViewModel.state.collectAsStateWithLifecycle()
            
            if (state.exportedFile != null) {
                ExportSuccessScreen(
                    exportedFile = state.exportedFile!!,
                    onDone = {
                        exportViewModel.reset()
                        navController.popBackStack()
                    }
                )
            } else {
                ExportProjectScreen(
                    projectPath = path,
                    onBack = { navController.popBackStack() },
                    onExportSuccess = { /* Handled by state */ },
                    viewModel = exportViewModel
                )
            }
        }

        composable(Routes.MAPPING_VIEWER) { entry ->
            val raw = entry.arguments?.getString("projectId") ?: ""
            val path = decodePathSafely(raw)  // FIX-BUG12
            MappingViewerScreen(
                projectPath = path,
                onBack = { navController.popBackStack() }
            )
        }

        // ═══ Settings Hub ═══
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenAppearance = { navController.navigate(Routes.SETTINGS_APPEARANCE) },
                onOpenPerformance = { navController.navigate(Routes.SETTINGS_PERFORMANCE) },
                onOpenStorage = { navController.navigate(Routes.SETTINGS_STORAGE) },
                onOpenAbout = { navController.navigate(Routes.SETTINGS_ABOUT) }
            )
        }

        composable(Routes.SETTINGS_APPEARANCE) {
            AppearanceScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SETTINGS_PERFORMANCE) {
            PerformanceScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SETTINGS_STORAGE) {
            StorageScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SETTINGS_ABOUT) {
            AboutScreen(onBack = { navController.popBackStack() })
        }
    }
}
