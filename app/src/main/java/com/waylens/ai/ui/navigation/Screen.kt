package com.waylens.ai.ui.navigation

/**
 * Sealed class defining all navigation destinations in WayLens AI.
 *
 * Add new screens here as milestones progress.
 */
sealed class Screen(val route: String) {
    /** Main landing screen with app intro and quick-action buttons */
    data object Home : Screen("home")

    /** Live camera view with real-time object detection and OCR overlay */
    data object Camera : Screen("camera")

    /** Settings for TTS speed, pitch, confidence threshold, and accessibility */
    data object Settings : Screen("settings")
}
