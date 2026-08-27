package com.waylens.ai.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.waylens.ai.ui.screens.CameraScreen
import com.waylens.ai.ui.screens.HomeScreen
import com.waylens.ai.ui.screens.SettingsScreen

/**
 * Root NavGraph for WayLens AI.
 *
 * Defines all composable destinations and their routes.
 * The start destination is [Screen.Home].
 */
@Composable
fun WayLensNavGraph(navController: NavHostController) {
    NavHost(
        navController = navController,
        startDestination = Screen.Home.route
    ) {
        composable(Screen.Home.route) {
            HomeScreen(
                onNavigateToCamera = { navController.navigate(Screen.Camera.route) },
                onNavigateToSettings = { navController.navigate(Screen.Settings.route) }
            )
        }

        composable(Screen.Camera.route) {
            CameraScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
