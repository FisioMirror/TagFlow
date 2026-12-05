package com.tagflow.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tagflow.ui.editor.TagEditorScreen
import com.tagflow.ui.library.LibraryScreen
import com.tagflow.ui.settings.SettingsScreen

private const val LIBRARY_ROUTE = "library"
private const val SETTINGS_ROUTE = "settings"
private const val EDITOR_ROUTE = "editor/{mediaStoreId}"

@Composable
fun TagFlowApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute == LIBRARY_ROUTE || currentRoute == SETTINGS_ROUTE
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == LIBRARY_ROUTE,
                        onClick = {
                            navController.navigate(LIBRARY_ROUTE) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                Icons.Default.List,
                                contentDescription = null
                            )
                        },
                        label = { Text("Biblioteca") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == SETTINGS_ROUTE,
                        onClick = {
                            navController.navigate(SETTINGS_ROUTE) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(Icons.Default.Settings, contentDescription = null)
                        },
                        label = { Text("Ajustes") }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = LIBRARY_ROUTE,
            modifier = Modifier.padding(padding)
        ) {
            composable(LIBRARY_ROUTE) {
                LibraryScreen(
                    onEditTrack = { track ->
                        navController.navigate("editor/${track.mediaStoreId}") {
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(SETTINGS_ROUTE) { SettingsScreen() }
            composable(
                route = EDITOR_ROUTE,
                arguments = listOf(
                    navArgument("mediaStoreId") { type = NavType.LongType }
                )
            ) {
                TagEditorScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
