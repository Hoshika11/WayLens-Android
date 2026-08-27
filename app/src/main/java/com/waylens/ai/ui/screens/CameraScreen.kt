package com.waylens.ai.ui.screens

import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import com.waylens.ai.R
import com.waylens.ai.camera.CameraState
import com.waylens.ai.camera.CameraViewModel
import com.waylens.ai.camera.OcrState
import com.waylens.ai.data.DetectionResult
import com.waylens.ai.data.OcrResult
import com.waylens.ai.ui.theme.*

/**
 * CameraScreen — WayLens AI live camera view with complete Visual Perception & Voice Output:
 * 1. Milestone 3: Real ML Kit Object Detection (continuous video inference)
 * 2. Milestone 4: Real ML Kit Text Recognition / OCR (user-initiated on-demand inference)
 * 3. Milestone 5: Real Android Native Text-to-Speech (audio narration for OCR & perception)
 *
 * Features:
 * - Real CameraX Preview via AndroidView(PreviewView)
 * - Real ML Kit object detections from [CameraViewModel.uiState.detections]
 * - Real ML Kit OCR results from [CameraViewModel.uiState.ocrState]
 * - Real Android Text-to-Speech narration via [CameraViewModel.ttsManager]
 * - [DetectionOverlay]: Compose Canvas scaling bounding boxes from image coords → screen coords
 * - [OcrResultCard]: Dedicated OCR text display card with full text, block count, listen, dismiss & retry
 * - User-controlled "Read Text", "Describe Surroundings", "Repeat Last Result", and "Stop Speech" actions
 * - Accompanist runtime camera permission handling
 * - Zero fake/mock data — entirely driven by live ML Kit and native Android APIs
 */
@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(
    onNavigateBack: () -> Unit,
    viewModel: CameraViewModel = viewModel()
) {
    val cameraPermissionState = rememberPermissionState(android.Manifest.permission.CAMERA)
    val uiState by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Hold a reference to PreviewView so startCamera can pass it to ViewModel
    var previewView by remember { mutableStateOf<PreviewView?>(null) }

    // Track rendered size of PreviewView for bounding-box coordinate scaling
    var previewSize by remember { mutableStateOf(IntSize.Zero) }

    // Stop camera and TTS when leaving screen
    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopCamera()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.camera_title),
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.stopCamera()
                            onNavigateBack()
                        },
                        modifier = Modifier.semantics {
                            contentDescription = "Navigate back to home and stop camera"
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            tint = TextPrimary
                        )
                    }
                },
                actions = {
                    // Speaking Indicator Pill (interactive: tap to stop speech)
                    if (uiState.isSpeaking) {
                        SpeakingIndicatorChip(
                            onStopSpeech = { viewModel.stopSpeech() }
                        )
                    }

                    // Camera state + detection count indicator chip
                    CameraStateChip(
                        state = uiState.cameraState,
                        detectionCount = uiState.detections.size,
                        isOcrProcessing = uiState.isOcrProcessing
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BackgroundMid
                )
            )
        },
        containerColor = BackgroundDeep
    ) { paddingValues ->

        if (!cameraPermissionState.status.isGranted) {
            // ── Permission not granted ─────────────────────────────────────────
            CameraPermissionContent(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                shouldShowRationale = cameraPermissionState.status.shouldShowRationale,
                onRequestPermission = { cameraPermissionState.launchPermissionRequest() }
            )
        } else {
            // ── Permission granted — show camera UI ────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {

                // ── Camera Preview + Overlay Area ──────────────────────────────
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color.Black)
                ) {
                    // Real CameraX PreviewView
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                            }.also { pv ->
                                previewView = pv
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { coords ->
                                previewSize = coords.size
                            }
                    )

                    // ── Real Bounding-Box Overlay (Objects + OCR) ─────────────
                    if (uiState.isRunning) {
                        val ocrBlocks = (uiState.ocrState as? OcrState.Success)?.results ?: emptyList()
                        if (uiState.detections.isNotEmpty() || ocrBlocks.isNotEmpty()) {
                            DetectionOverlay(
                                detections = uiState.detections,
                                ocrBlocks = ocrBlocks,
                                previewSize = previewSize,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // Camera OFF overlay
                    if (!uiState.isRunning && !uiState.isStarting) {
                        CameraOffOverlay()
                    }

                    // Starting overlay
                    if (uiState.isStarting) {
                        CameraStartingOverlay()
                    }

                    // OCR Scanning Banner (floating at top of preview)
                    if (uiState.isOcrProcessing) {
                        OcrScanningBanner(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(16.dp)
                        )
                    }

                    // Milestone 9: Safety Alert Banner (floats at top of preview)
                    uiState.activeSafetyAlert?.let { alert ->
                        if (alert.isActionable && !uiState.isOcrProcessing) {
                            SafetyAlertBanner(
                                alert = alert,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 16.dp, start = 16.dp, end = 16.dp)
                            )
                        }
                    }

                    // Milestone 12: Safe-Path Traversability Banner
                    val pathResult = uiState.safePathResult
                    if (uiState.isRunning && pathResult != null && uiState.activeSafetyAlert == null) {
                        SafePathBanner(
                            result = pathResult,
                            onClick = { viewModel.speakPathStatus() },
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(top = 16.dp, start = 16.dp)
                        )
                    }

                    // Milestone 11: Voice Command Listening Banner
                    if (uiState.isVoiceListening) {
                        VoiceListeningBanner(
                            onCancel = { viewModel.stopVoiceListening() },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 72.dp)
                        )
                    }

                    // Milestone 11: Floating Voice Command Button (Mic)
                    if (uiState.isRunning) {
                        FloatingVoiceButton(
                            isListening = uiState.isVoiceListening,
                            onClick = {
                                if (uiState.isVoiceListening) {
                                    viewModel.stopVoiceListening()
                                } else {
                                    viewModel.startVoiceListening()
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(16.dp)
                        )
                    }

                    // Floating Speaking Notice (tap to interrupt)
                    if (uiState.isSpeaking) {
                        FloatingSpeakingBanner(
                            onStop = { viewModel.stopSpeech() },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp)
                        )
                    }

                    // Error banner — floats over preview
                    val errorMsg = uiState.errorMessage
                    if (uiState.hasError && errorMsg != null) {
                        CameraErrorBanner(
                            message = errorMsg,
                            onDismiss = { viewModel.clearError() },
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(16.dp)
                        )
                    }
                }

                // ── OCR Result Panel (when OCR has results or error) ───────────
                when (val ocr = uiState.ocrState) {
                    is OcrState.Success -> {
                        OcrResultCard(
                            fullText = ocr.fullText,
                            blocks = ocr.results,
                            isSpeaking = uiState.isSpeaking,
                            onSpeakText = { viewModel.speakText(ocr.fullText, interrupt = true) },
                            onDismiss = { viewModel.clearOcrResult() },
                            onReadAgain = { viewModel.readText() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    is OcrState.Error -> {
                        OcrErrorCard(
                            message = ocr.message,
                            onDismiss = { viewModel.clearOcrResult() },
                            onRetry = { viewModel.readText() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    else -> Unit
                }

                // ── Detection List Panel (real object results only) ─────────────
                if (uiState.isRunning && uiState.ocrState is OcrState.Idle) {
                    DetectionListPanel(
                        detections = uiState.detections,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 0.dp, max = 110.dp)
                    )
                }

                // ── Control Panel (Milestone 5 Voice Controls) ──────────────────
                CameraControlPanel(
                    isRunning = uiState.isRunning,
                    isStarting = uiState.isStarting,
                    isOcrProcessing = uiState.isOcrProcessing,
                    isSpeaking = uiState.isSpeaking,
                    hasDetections = uiState.detections.isNotEmpty(),
                    hasLastSpokenText = !uiState.lastSpokenText.isNullOrBlank(),
                    onStartWayLens = {
                        val pv = previewView
                        if (pv != null) {
                            viewModel.startCamera(lifecycleOwner, pv)
                        }
                    },
                    onStop = { viewModel.stopCamera() },
                    onDescribeSurroundings = { viewModel.describeSurroundings() },
                    onReadText = { viewModel.readText() },
                    onRepeatLast = { viewModel.repeatLastResult() },
                    onStopSpeech = { viewModel.stopSpeech() }
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Combined Bounding Box Overlay (Object Detection + OCR Text Blocks)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun DetectionOverlay(
    detections: List<DetectionResult>,
    ocrBlocks: List<OcrResult>,
    previewSize: IntSize,
    modifier: Modifier = Modifier
) {
    if (previewSize == IntSize.Zero) return

    Canvas(modifier = modifier) {
        val canvasW = size.width
        val canvasH = size.height
        if (canvasW <= 0f || canvasH <= 0f) return@Canvas

        // CameraX standard portrait sensor output is 3:4 (width / height = 0.75)
        val camAspect = 3f / 4f
        val viewAspect = canvasW / canvasH

        val (scaledW, scaledH, offsetX, offsetY) = if (viewAspect > camAspect) {
            // Canvas is wider than camera stream: fit width, center crop vertically
            val sW = canvasW
            val sH = canvasW / camAspect
            val offY = (canvasH - sH) / 2f
            listOf(sW, sH, 0f, offY)
        } else {
            // Canvas is taller than camera stream: fit height, center crop horizontally
            val sH = canvasH
            val sW = canvasH * camAspect
            val offX = (canvasW - sW) / 2f
            listOf(sW, sH, offX, 0f)
        }

        // 1. Draw Object Detection Bounding Boxes
        detections.forEachIndexed { index, detection ->
            val box = detection.boundingBox ?: return@forEachIndexed
            val color = BOX_COLORS[index % BOX_COLORS.size]

            val left   = (offsetX + box.left * scaledW).coerceIn(0f, canvasW)
            val top    = (offsetY + box.top * scaledH).coerceIn(0f, canvasH)
            val right  = (offsetX + box.right * scaledW).coerceIn(0f, canvasW)
            val bottom = (offsetY + box.bottom * scaledH).coerceIn(0f, canvasH)

            if (right <= left || bottom <= top) return@forEachIndexed

            // Draw bounding box rectangle
            drawRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                style = Stroke(width = 3f)
            )

            // Corner accents (L-brackets)
            val cornerLen = (right - left).coerceAtMost(bottom - top) * 0.18f
            val strokeW = 5f

            drawLine(color, Offset(left, top + cornerLen), Offset(left, top), strokeW)
            drawLine(color, Offset(left, top), Offset(left + cornerLen, top), strokeW)
            drawLine(color, Offset(right - cornerLen, top), Offset(right, top), strokeW)
            drawLine(color, Offset(right, top), Offset(right, top + cornerLen), strokeW)
            drawLine(color, Offset(left, bottom - cornerLen), Offset(left, bottom), strokeW)
            drawLine(color, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeW)
            drawLine(color, Offset(right - cornerLen, bottom), Offset(right, bottom), strokeW)
            drawLine(color, Offset(right, bottom), Offset(right, bottom - cornerLen), strokeW)

            // Label pill background
            val pillTop = (top - 38f).coerceAtLeast(4f)
            val pillWidth = ((right - left) * 0.9f).coerceIn(130f, 280f)
            drawRoundRect(
                color = color.copy(alpha = 0.9f),
                topLeft = Offset(left, pillTop),
                size = Size(pillWidth, 32f),
                cornerRadius = CornerRadius(6f, 6f)
            )

            // Label text inside pill
            drawContext.canvas.nativeCanvas.apply {
                val paint = android.graphics.Paint().apply {
                    this.color = android.graphics.Color.BLACK
                    this.textSize = 24f
                    this.isFakeBoldText = true
                    this.isAntiAlias = true
                }
                val idPrefix = if (detection.trackingId != null) "#${detection.trackingId} " else ""
                val motionSuffix = if (detection.motionState == com.waylens.ai.data.MotionState.APPROACHING) " ⬆" else ""
                val proxText = if (detection.proximityBand != com.waylens.ai.data.ProximityBand.UNKNOWN) " · ${detection.proximityBand.label}" else ""
                val labelText = "$idPrefix${detection.label} ${detection.confidencePercent}$proxText$motionSuffix"
                drawText(labelText, left + 8f, pillTop + 23f, paint)
            }
        }

        // 2. Draw OCR Text Block Bounding Boxes
        ocrBlocks.forEach { block ->
            val box = block.boundingBox ?: return@forEach
            val left   = (offsetX + box.left * scaledW).coerceIn(0f, canvasW)
            val top    = (offsetY + box.top * scaledH).coerceIn(0f, canvasH)
            val right  = (offsetX + box.right * scaledW).coerceIn(0f, canvasW)
            val bottom = (offsetY + box.bottom * scaledH).coerceIn(0f, canvasH)

            if (right <= left || bottom <= top) return@forEach

            val ocrColor = WayLensCyan

            // Shaded text region
            drawRect(
                color = ocrColor.copy(alpha = 0.15f),
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top)
            )

            // Border
            drawRect(
                color = ocrColor,
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                style = Stroke(width = 2.5f)
            )

            // Mini "TEXT" tag pill
            val tagTop = (top - 28f).coerceAtLeast(4f)
            drawRoundRect(
                color = ocrColor.copy(alpha = 0.9f),
                topLeft = Offset(left, tagTop),
                size = Size(60f, 24f),
                cornerRadius = CornerRadius(4f, 4f)
            )

            drawContext.canvas.nativeCanvas.apply {
                val paint = android.graphics.Paint().apply {
                    this.color = android.graphics.Color.BLACK
                    this.textSize = 18f
                    this.isFakeBoldText = true
                    this.isAntiAlias = true
                }
                drawText("TEXT", left + 8f, tagTop + 18f, paint)
            }
        }
    }
}

private val BOX_COLORS = listOf(
    Color(0xFF00E5FF), // WayLensCyan
    Color(0xFF69F0AE), // WayLensGreen
    Color(0xFFFFD54F), // WayLensGold
    Color(0xFFFF6D00), // WayLensOrange
    Color(0xFFFF5252), // WayLensRed
    Color(0xFFB47CFF), // WayLensPurpleLight
)

// ─────────────────────────────────────────────────────────────────────────────
// OCR Result & Status Cards
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun OcrResultCard(
    fullText: String,
    blocks: List<OcrResult>,
    isSpeaking: Boolean,
    onSpeakText: () -> Unit,
    onDismiss: () -> Unit,
    onReadAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = BackgroundCard,
        border = androidx.compose.foundation.BorderStroke(1.dp, WayLensCyan.copy(alpha = 0.5f)),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.TextFields,
                        contentDescription = null,
                        tint = WayLensCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.ocr_result_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = WayLensCyan,
                        fontWeight = FontWeight.Bold
                    )
                    if (blocks.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(WayLensCyan.copy(alpha = 0.2f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${blocks.size} blocks",
                                style = MaterialTheme.typography.labelSmall,
                                color = WayLensCyan,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.btn_clear_ocr),
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Text Body
            if (fullText.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp, max = 120.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(BackgroundMid)
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = fullText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Normal
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.ocr_no_text_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextDisabled,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }

            // Action row (Speak / Dismiss / Scan Again)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Speak/Listen button
                if (fullText.isNotBlank()) {
                    FilledTonalButton(
                        onClick = onSpeakText,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isSpeaking) WayLensGold.copy(alpha = 0.2f) else WayLensPurple.copy(alpha = 0.2f),
                            contentColor = if (isSpeaking) WayLensGold else WayLensPurpleLight
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(text = if (isSpeaking) "Speaking…" else "Listen", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)
                    ) {
                        Text(text = stringResource(R.string.btn_clear_ocr), style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = onReadAgain,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = WayLensCyan.copy(alpha = 0.2f),
                            contentColor = WayLensCyan
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(text = stringResource(R.string.btn_read_again), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun OcrScanningBanner(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = BackgroundMid.copy(alpha = 0.95f),
        border = androidx.compose.foundation.BorderStroke(1.dp, WayLensCyan.copy(alpha = 0.6f)),
        tonalElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                color = WayLensCyan,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.ocr_scanning),
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun FloatingSpeakingBanner(
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable { onStop() },
        shape = RoundedCornerShape(50),
        color = BackgroundCard.copy(alpha = 0.95f),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, WayLensGold.copy(alpha = 0.8f)),
        tonalElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null,
                tint = WayLensGold,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Speaking… (Tap to Stop)",
                style = MaterialTheme.typography.labelMedium,
                color = WayLensGold,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun SpeakingIndicatorChip(
    onStopSpeech: () -> Unit
) {
    Box(
        modifier = Modifier
            .padding(end = 4.dp)
            .clip(RoundedCornerShape(50))
            .background(BackgroundCard)
            .border(1.dp, WayLensGold.copy(alpha = 0.7f), RoundedCornerShape(50))
            .clickable { onStopSpeech() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics {
                contentDescription = "Text to speech is speaking. Tap to stop."
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null,
                tint = WayLensGold,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Voice ON",
                style = MaterialTheme.typography.labelSmall,
                color = WayLensGold,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun OcrErrorCard(
    message: String,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF3D0000),
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Error,
                contentDescription = null,
                tint = WayLensRed,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = WayLensRed,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRetry) {
                Text(text = "Retry", color = WayLensRed)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = WayLensRed,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Detection List Panel (Real Object Detection results)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun DetectionListPanel(
    detections: List<DetectionResult>,
    modifier: Modifier = Modifier
) {
    if (detections.isEmpty()) return

    Surface(
        modifier = modifier,
        color = BackgroundMid.copy(alpha = 0.97f),
        tonalElevation = 2.dp
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                Text(
                    text = "Detected Objects (${detections.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDisabled,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            items(detections.take(5)) { detection ->
                DetectionRow(detection)
            }
        }
    }
}

@Composable
private fun DetectionRow(detection: DetectionResult) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (detection.isHighConfidence) WayLensGreen else WayLensGold)
        )
        Text(
            text = detection.label,
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (detection.spatialPosition != com.waylens.ai.data.SpatialPosition.UNKNOWN) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(WayLensPurple.copy(alpha = 0.2f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = detection.spatialPosition.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = WayLensPurpleLight,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        if (detection.proximityBand != com.waylens.ai.data.ProximityBand.UNKNOWN) {
            val (proxBg, proxFg) = when (detection.proximityBand) {
                com.waylens.ai.data.ProximityBand.IMMEDIATE -> Pair(WayLensRed.copy(alpha = 0.2f), WayLensRed)
                com.waylens.ai.data.ProximityBand.NEAR -> Pair(WayLensGold.copy(alpha = 0.2f), WayLensGold)
                com.waylens.ai.data.ProximityBand.MEDIUM -> Pair(WayLensCyan.copy(alpha = 0.2f), WayLensCyan)
                com.waylens.ai.data.ProximityBand.FAR -> Pair(TextDisabled.copy(alpha = 0.2f), TextDisabled)
                else -> Pair(WayLensPurple.copy(alpha = 0.2f), WayLensPurpleLight)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(proxBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = detection.proximityBand.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = proxFg,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        if (detection.motionState == com.waylens.ai.data.MotionState.APPROACHING) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(WayLensRed.copy(alpha = 0.2f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "⬆ Approaching",
                    style = MaterialTheme.typography.labelSmall,
                    color = WayLensRed,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(
                    if (detection.isHighConfidence)
                        WayLensGreen.copy(alpha = 0.2f)
                    else
                        WayLensGold.copy(alpha = 0.2f)
                )
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = detection.confidencePercent,
                style = MaterialTheme.typography.labelSmall,
                color = if (detection.isHighConfidence) WayLensGreen else WayLensGold,
                fontWeight = FontWeight.Bold
            )
        }
        detection.trackingId?.let { id ->
            Text(
                text = "#$id",
                style = MaterialTheme.typography.labelSmall,
                color = TextDisabled
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Camera state chip (Top Bar)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun CameraStateChip(
    state: CameraState,
    detectionCount: Int,
    isOcrProcessing: Boolean
) {
    val (label, color) = when {
        isOcrProcessing -> Pair("OCR: Scanning…", WayLensCyan)
        state == CameraState.OFF -> Pair(stringResource(R.string.camera_state_off), TextDisabled)
        state == CameraState.STARTING -> Pair(stringResource(R.string.camera_state_starting), WayLensGold)
        state == CameraState.ON -> {
            val countSuffix = if (detectionCount > 0) " · $detectionCount obj" else ""
            Pair(stringResource(R.string.camera_state_on) + countSuffix, WayLensGreen)
        }
        state == CameraState.ERROR -> Pair("Camera: ERROR", WayLensRed)
        else -> Pair("Ready", TextDisabled)
    }

    Box(
        modifier = Modifier
            .padding(end = 8.dp)
            .clip(RoundedCornerShape(50))
            .background(BackgroundCard)
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .semantics {
                contentDescription = "Camera status"
                stateDescription = label
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = color,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Overlays & Banners
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun CameraOffOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDeep.copy(alpha = 0.92f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.CameraAlt,
                contentDescription = null,
                tint = TextDisabled,
                modifier = Modifier.size(64.dp)
            )
            Text(
                text = stringResource(R.string.label_no_detections),
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp)
            )
        }
    }
}

@Composable
private fun CameraStartingOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDeep.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressIndicator(color = WayLensPurple, strokeWidth = 3.dp)
            Text(
                text = stringResource(R.string.camera_state_starting),
                style = MaterialTheme.typography.bodyLarge,
                color = WayLensGold,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CameraErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF3D0000),
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Error,
                contentDescription = null,
                tint = WayLensRed,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = WayLensRed,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss error",
                    tint = WayLensRed,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Control Panel (Milestone 5 Voice Controls)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun CameraControlPanel(
    isRunning: Boolean,
    isStarting: Boolean,
    isOcrProcessing: Boolean,
    isSpeaking: Boolean,
    hasDetections: Boolean,
    hasLastSpokenText: Boolean,
    onStartWayLens: () -> Unit,
    onStop: () -> Unit,
    onDescribeSurroundings: () -> Unit,
    onReadText: () -> Unit,
    onRepeatLast: () -> Unit,
    onStopSpeech: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        color = BackgroundMid,
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {

            // ── START / STOP row ───────────────────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStartWayLens,
                    enabled = !isRunning && !isStarting,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .semantics {
                            contentDescription = "Start WayLens camera, object detection and voice assistance"
                            stateDescription = if (isRunning) "Camera is running" else "Camera is stopped"
                        },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WayLensPurple,
                        contentColor = Color.White,
                        disabledContainerColor = WayLensPurple.copy(alpha = 0.3f),
                        disabledContentColor = TextDisabled
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_start_waylens),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onStop,
                    enabled = isRunning || isStarting,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .semantics {
                            contentDescription = "Stop WayLens camera"
                            stateDescription = if (isRunning) "Camera is running" else "Camera is stopped"
                        },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = WayLensRed,
                        disabledContentColor = TextDisabled
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.5.dp,
                        color = if (isRunning || isStarting) WayLensRed else OutlineColor
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_stop),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // ── Primary Speech & Action Row ────────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionButton(
                    text = stringResource(R.string.btn_describe_surroundings),
                    icon = Icons.Default.Visibility,
                    enabled = isRunning && hasDetections,
                    contentDesc = stringResource(R.string.cd_describe_surroundings),
                    onClick = onDescribeSurroundings,
                    modifier = Modifier.weight(1f)
                )
                ActionButton(
                    text = if (isOcrProcessing) "Reading…" else stringResource(R.string.btn_read_text),
                    icon = Icons.Default.TextFields,
                    enabled = isRunning && !isOcrProcessing,
                    contentDesc = stringResource(R.string.cd_read_text),
                    onClick = onReadText,
                    modifier = Modifier.weight(1f)
                )
            }

            // ── Secondary Audio Controls (Repeat Last Result & Stop Speech) ────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionButton(
                    text = stringResource(R.string.btn_repeat_last),
                    icon = Icons.Default.Replay,
                    enabled = isRunning && hasLastSpokenText,
                    contentDesc = stringResource(R.string.cd_repeat_last),
                    onClick = onRepeatLast,
                    modifier = Modifier.weight(1f)
                )

                if (isSpeaking) {
                    OutlinedButton(
                        onClick = onStopSpeech,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = "Stop voice output" },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = WayLensGold,
                            disabledContentColor = TextDisabled
                        ),
                        border = androidx.compose.foundation.BorderStroke(1.dp, WayLensGold)
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.VolumeOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Stop Audio",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(
    text: String,
    icon: ImageVector,
    enabled: Boolean,
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = contentDesc },
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = WayLensCyan,
            disabledContentColor = TextDisabled
        ),
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = if (enabled) OutlineColor else OutlineColor.copy(alpha = 0.4f)
        )
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            textAlign = TextAlign.Center
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Permission Content
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun CameraPermissionContent(
    modifier: Modifier = Modifier,
    shouldShowRationale: Boolean,
    onRequestPermission: () -> Unit
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(Modifier.weight(1f))

        Icon(
            imageVector = Icons.Default.CameraAlt,
            contentDescription = null,
            tint = WayLensPurple,
            modifier = Modifier.size(72.dp)
        )
        Spacer(Modifier.height(24.dp))

        Text(
            text = stringResource(R.string.camera_permission_required),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))

        Text(
            text = if (shouldShowRationale)
                stringResource(R.string.camera_permission_rationale)
            else
                "WayLens needs camera access to detect objects and read text in your environment.",
            style = MaterialTheme.typography.bodyLarge,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.weight(1f))

        Button(
            onClick = onRequestPermission,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .semantics { contentDescription = "Grant camera permission" },
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = WayLensPurple)
        ) {
            Icon(imageVector = Icons.Default.CameraAlt, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.btn_grant_permission),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SafetyAlertBanner(
    alert: com.waylens.ai.safety.SafetyAlert,
    modifier: Modifier = Modifier
) {
    val (bgColor, contentColor, icon) = when (alert.severity) {
        com.waylens.ai.safety.AlertSeverity.URGENT -> Triple(WayLensRed, Color.White, Icons.Default.Warning)
        com.waylens.ai.safety.AlertSeverity.WARNING -> Triple(WayLensGold, Color.Black, Icons.Default.Warning)
        com.waylens.ai.safety.AlertSeverity.CAUTION -> Triple(WayLensCyan, Color.Black, Icons.Default.Info)
        com.waylens.ai.safety.AlertSeverity.NONE -> Triple(WayLensPurple, Color.White, Icons.Default.Info)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor.copy(alpha = 0.94f))
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = alert.spokenMessage,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VoiceListeningBanner(
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(WayLensPurple.copy(alpha = 0.95f))
            .clickable(onClick = onCancel)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = null,
                tint = WayLensGreen,
                modifier = Modifier.size(22.dp)
            )
            Column {
                Text(
                    text = "Listening for voice command…",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Say: Describe, Read text, Repeat, or Find [item]",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun FloatingVoiceButton(
    isListening: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingActionButton(
        onClick = onClick,
        containerColor = if (isListening) WayLensRed else WayLensPurple,
        contentColor = Color.White,
        shape = CircleShape,
        modifier = modifier
            .size(56.dp)
            .semantics {
                contentDescription = if (isListening) "Stop voice listening" else "Start voice command"
            }
    ) {
        Icon(
            imageVector = if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
            contentDescription = null,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
private fun SafePathBanner(
    result: com.waylens.ai.path.SafePathResult,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bgColor, fgColor) = when (result.status) {
        com.waylens.ai.path.PathStatus.CLEAR -> Pair(WayLensGreen, Color.Black)
        com.waylens.ai.path.PathStatus.CAUTION -> Pair(WayLensGold, Color.Black)
        com.waylens.ai.path.PathStatus.BLOCKED -> Pair(WayLensRed, Color.White)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor.copy(alpha = 0.92f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = when (result.status) {
                    com.waylens.ai.path.PathStatus.CLEAR -> Icons.Default.CheckCircle
                    com.waylens.ai.path.PathStatus.CAUTION -> Icons.Default.Warning
                    com.waylens.ai.path.PathStatus.BLOCKED -> Icons.Default.Block
                },
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = result.summary,
                style = MaterialTheme.typography.labelSmall,
                color = fgColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

