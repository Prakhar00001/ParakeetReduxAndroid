package com.parakeetredux.asr.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.parakeetredux.asr.AppContainer
import com.parakeetredux.asr.ui.screens.HistoryScreen
import com.parakeetredux.asr.ui.screens.HomeScreen
import com.parakeetredux.asr.ui.screens.ImportScreen
import com.parakeetredux.asr.ui.screens.RecordingScreen
import com.parakeetredux.asr.ui.screens.SettingsScreen
import com.parakeetredux.asr.ui.screens.TranscriptScreen
import com.parakeetredux.asr.viewmodel.HistoryViewModel
import com.parakeetredux.asr.viewmodel.HomeViewModel
import com.parakeetredux.asr.viewmodel.ImportViewModel
import com.parakeetredux.asr.viewmodel.RecordingViewModel
import com.parakeetredux.asr.viewmodel.SettingsViewModel
import com.parakeetredux.asr.viewmodel.TranscriptViewModel

sealed class Screen(val route: String) {
    data object Home : Screen("home")
    data object Record : Screen("record")
    data object History : Screen("history")
    data object Settings : Screen("settings")
    data object Import : Screen("import")
    data object Transcript : Screen("transcript/{transcriptId}") {
        fun createRoute(id: Long): String = "transcript/$id"
    }
}

private data class BottomNavItem(
    val screen: Screen,
    val label: String,
    val icon: ImageVector
)

private val bottomNavItems = listOf(
    BottomNavItem(Screen.Home, "Home", Icons.Outlined.Home),
    BottomNavItem(Screen.Record, "Record", Icons.Outlined.Mic),
    BottomNavItem(Screen.History, "History", Icons.Outlined.History),
    BottomNavItem(Screen.Settings, "Settings", Icons.Outlined.Settings)
)

@Composable
fun AppNavigation(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val showBottomBar = bottomNavItems.any { item ->
        currentDest?.hierarchy?.any { it.route == item.screen.route } == true
    }

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    bottomNavItems.forEach { item ->
                        val selected = currentDest?.hierarchy?.any { it.route == item.screen.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTab(item.screen.route) },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Home.route) {
                val vm: HomeViewModel = viewModel(
                    factory = HomeViewModel.Factory(container.modelManager, container.transcriptDao)
                )
                HomeScreen(
                    viewModel = vm,
                    onNavigateToRecord = { navigateTab(Screen.Record.route) },
                    onNavigateToImport = { navController.navigate(Screen.Import.route) },
                    onNavigateToHistory = { navigateTab(Screen.History.route) },
                    onNavigateToSettings = { navigateTab(Screen.Settings.route) },
                    onOpenTranscript = { id -> navController.navigate(Screen.Transcript.createRoute(id)) }
                )
            }

            composable(Screen.Record.route) {
                val vm: RecordingViewModel = viewModel(
                    factory = RecordingViewModel.Factory(
                        container.audioRecorder,
                        container.modelManager,
                        container.transcriptionRepository
                    )
                )
                RecordingScreen(
                    viewModel = vm,
                    onTranscriptReady = { id ->
                        navController.navigate(Screen.Transcript.createRoute(id))
                    }
                )
            }

            composable(Screen.Import.route) {
                val vm: ImportViewModel = viewModel(
                    factory = ImportViewModel.Factory(
                        container.audioConverter,
                        container.modelManager,
                        container.transcriptionRepository
                    )
                )
                ImportScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onTranscriptReady = { id ->
                        navController.navigate(Screen.Transcript.createRoute(id)) {
                            popUpTo(Screen.Import.route) { inclusive = true }
                        }
                    }
                )
            }

            composable(Screen.History.route) {
                val vm: HistoryViewModel = viewModel(
                    factory = HistoryViewModel.Factory(container.transcriptDao)
                )
                HistoryScreen(
                    viewModel = vm,
                    onOpenTranscript = { id -> navController.navigate(Screen.Transcript.createRoute(id)) }
                )
            }

            composable(Screen.Settings.route) {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        container.settingsRepository,
                        container.modelManager,
                        container.transcriptDao,
                        container.parakeetEngine
                    )
                )
                SettingsScreen(viewModel = vm)
            }

            composable(
                route = Screen.Transcript.route,
                arguments = listOf(navArgument("transcriptId") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("transcriptId") ?: 0L
                val vm: TranscriptViewModel = viewModel(
                    key = "transcript_$id",
                    factory = TranscriptViewModel.Factory(
                        transcriptId = id,
                        transcriptDao = container.transcriptDao,
                        settingsRepository = container.settingsRepository
                    )
                )
                TranscriptScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
