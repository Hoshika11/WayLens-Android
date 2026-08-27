package com.waylens.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import com.waylens.ai.ui.components.SafetyDisclaimerDialog
import com.waylens.ai.ui.navigation.WayLensNavGraph
import com.waylens.ai.ui.theme.BackgroundDeep
import com.waylens.ai.ui.theme.WayLensTheme

/**
 * MainActivity — Single-activity entry point for WayLens AI.
 *
 * Responsibilities:
 * - Set up edge-to-edge rendering
 * - Apply [WayLensTheme]
 * - Show [SafetyDisclaimerDialog] on first launch
 * - Host the [WayLensNavGraph] navigation graph
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            WayLensTheme {
                WayLensApp()
            }
        }
    }
}

@Composable
private fun WayLensApp() {
    // Show safety disclaimer until accepted
    var disclaimerAccepted by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = BackgroundDeep
    ) {
        if (!disclaimerAccepted) {
            // Show safety disclaimer — mandatory first-run acknowledgement
            SafetyDisclaimerDialog(
                onAccept = { disclaimerAccepted = true }
            )
        } else {
            val navController = rememberNavController()
            WayLensNavGraph(navController = navController)
        }
    }
}
