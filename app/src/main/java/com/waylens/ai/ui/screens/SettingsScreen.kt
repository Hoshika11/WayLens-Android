package com.waylens.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.waylens.ai.R
import com.waylens.ai.ui.theme.*

/**
 * SettingsScreen — Accessibility and detection configuration for WayLens AI.
 *
 * Settings:
 * - TTS speech rate and pitch sliders
 * - Confidence threshold for object detection
 * - Haptic feedback toggle
 * - High contrast mode toggle
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit
) {
    var speechRate by remember { mutableFloatStateOf(1.0f) }
    var speechPitch by remember { mutableFloatStateOf(1.0f) }
    var confidenceThreshold by remember { mutableFloatStateOf(0.5f) }
    var hapticEnabled by remember { mutableStateOf(true) }
    var highContrastEnabled by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.semantics {
                            contentDescription = "Navigate back"
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            tint = TextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BackgroundMid
                )
            )
        },
        containerColor = BackgroundDeep
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // === Voice & Audio Section ===
            SettingsSectionHeader(
                title = stringResource(R.string.settings_tts_section),
                icon = Icons.AutoMirrored.Filled.VolumeUp
            )

            SettingsCard {
                SettingsSlider(
                    label = stringResource(R.string.settings_tts_speed),
                    value = speechRate,
                    valueRange = 0.5f..2.0f,
                    steps = 5,
                    onValueChange = { speechRate = it },
                    displayValue = String.format("%.1fx", speechRate)
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = OutlineColor
                )

                SettingsSlider(
                    label = stringResource(R.string.settings_tts_pitch),
                    value = speechPitch,
                    valueRange = 0.5f..2.0f,
                    steps = 5,
                    onValueChange = { speechPitch = it },
                    displayValue = String.format("%.1fx", speechPitch)
                )
            }

            // === Detection Section ===
            SettingsSectionHeader(
                title = stringResource(R.string.settings_detection_section),
                icon = Icons.Default.Speed
            )

            SettingsCard {
                SettingsSlider(
                    label = stringResource(R.string.settings_detection_confidence),
                    value = confidenceThreshold,
                    valueRange = 0.1f..0.9f,
                    steps = 7,
                    onValueChange = { confidenceThreshold = it },
                    displayValue = "${(confidenceThreshold * 100).toInt()}%"
                )
            }

            // === Accessibility Section ===
            SettingsSectionHeader(
                title = "Accessibility",
                icon = Icons.Default.Contrast
            )

            SettingsCard {
                SettingsToggle(
                    label = stringResource(R.string.settings_haptic),
                    description = "Vibrate when objects are detected",
                    icon = Icons.Default.Vibration,
                    checked = hapticEnabled,
                    onCheckedChange = { hapticEnabled = it }
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = OutlineColor
                )

                SettingsToggle(
                    label = stringResource(R.string.settings_high_contrast),
                    description = "Increase UI contrast for better visibility",
                    icon = Icons.Default.Contrast,
                    checked = highContrastEnabled,
                    onCheckedChange = { highContrastEnabled = it }
                )
            }

            // App version info
            Text(
                text = "WayLens AI v1.0.0 · Milestone 1",
                style = MaterialTheme.typography.bodySmall,
                color = TextDisabled,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun SettingsSectionHeader(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = WayLensCyan,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = WayLensCyan,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = BackgroundCard,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content
        )
    }
}

@Composable
private fun SettingsSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
    displayValue: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = displayValue,
                style = MaterialTheme.typography.bodyMedium,
                color = WayLensPurpleLight,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "$label slider, current value $displayValue" },
            colors = SliderDefaults.colors(
                thumbColor = WayLensPurple,
                activeTrackColor = WayLensPurple,
                inactiveTrackColor = OutlineColor
            )
        )
    }
}

@Composable
private fun SettingsToggle(
    label: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = WayLensPurpleLight,
                modifier = Modifier.size(24.dp)
            )
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = "$label toggle" },
            colors = SwitchDefaults.colors(
                checkedThumbColor = WayLensPurple,
                checkedTrackColor = WayLensPurple.copy(alpha = 0.5f),
                uncheckedTrackColor = OutlineColor
            )
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0A1A, widthDp = 360, heightDp = 800)
@Composable
private fun SettingsScreenPreview() {
    SettingsScreen(onNavigateBack = {})
}
