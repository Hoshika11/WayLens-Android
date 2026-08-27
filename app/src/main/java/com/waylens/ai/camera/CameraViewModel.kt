package com.waylens.ai.camera

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import com.waylens.ai.data.DetectionResult
import com.waylens.ai.data.OcrResult
import com.waylens.ai.detection.ObjectDetector
import com.waylens.ai.ocr.TextRecognizer
import com.waylens.ai.tts.TextToSpeechManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Represents the current state of the camera pipeline.
 */
enum class CameraState {
    /** Camera is not running. No use cases are bound. */
    OFF,

    /** Camera binding is in progress (ProcessCameraProvider resolving). */
    STARTING,

    /** Camera is bound and streaming frames. Preview is visible. */
    ON,

    /** Camera failed to start. See [CameraUiState.errorMessage]. */
    ERROR
}

/**
 * State machine for on-device Text Recognition (OCR).
 */
sealed interface OcrState {
    /** No active OCR request or result. */
    data object Idle : OcrState

    /** Frame captured; ML Kit OCR inference in progress asynchronously. */
    data object Processing : OcrState

    /** OCR completed with parsed text blocks and consolidated full text. */
    data class Success(val results: List<OcrResult>, val fullText: String) : OcrState

    /** OCR failed with an error message. */
    data class Error(val message: String) : OcrState
}

/**
 * Full UI state for the camera screen.
 *
 * Milestone 5 includes:
 * - [cameraState]: OFF, STARTING, ON, ERROR
 * - [detections]: real ML Kit object detection results (continuous)
 * - [ocrState]: real ML Kit Text Recognition state (on-demand)
 * - [isTtsReady]: whether the Android TextToSpeech engine is initialized and ready
 * - [isSpeaking]: true when TTS audio is actively playing
 * - [lastSpokenText]: cached last utterance for replay support
 * - [frameCount]: running count of analyzed frames for diagnostics
 */
data class CameraUiState(
    val cameraState: CameraState = CameraState.OFF,
    val errorMessage: String? = null,
    val frameCount: Long = 0L,
    /** Real detections from ML Kit ObjectDetection. */
    val detections: List<DetectionResult> = emptyList(),
    /** Real on-device OCR recognition state. */
    val ocrState: OcrState = OcrState.Idle,
    /** Native TTS engine initialization readiness. */
    val isTtsReady: Boolean = false,
    /** True when Android TTS is actively synthesizing/speaking audio. */
    val isSpeaking: Boolean = false,
    /** Last spoken text for replay. */
    val lastSpokenText: String? = null,
    /** Active evaluated proximity safety alert (Milestone 9) */
    val activeSafetyAlert: com.waylens.ai.safety.SafetyAlert? = null,
    /** Milestone 11: True when hands-free speech recognition is actively listening */
    val isVoiceListening: Boolean = false,
    /** Milestone 12: Evaluated safe-path traversability assessment */
    val safePathResult: com.waylens.ai.path.SafePathResult? = null
) {
    val isRunning: Boolean get() = cameraState == CameraState.ON
    val isStarting: Boolean get() = cameraState == CameraState.STARTING
    val hasError: Boolean get() = cameraState == CameraState.ERROR
    val isOcrProcessing: Boolean get() = ocrState is OcrState.Processing
}

/**
 * CameraViewModel — lifecycle-aware coordinator of:
 * - [CameraManager]: CameraX lifecycle
 * - [ObjectDetector]: Real on-device object detection (Milestone 3)
 * - [TextRecognizer]: Real on-device OCR (Milestone 4)
 * - [TextToSpeechManager]: Real Android native Text-To-Speech (Milestone 5)
 * - [DepthEstimator]: On-device monocular relative depth estimation (Milestone 8)
 * - [SafetyAlertEngine]: Proximity & spatial safety warnings (Milestone 9)
 * - [VibrationManager]: Haptic alert pulse manager (Milestone 9)
 * - [ObjectTracker]: Persistent multi-object tracking & motion dynamics (Milestone 10)
 * - [VoiceCommandManager]: Hands-free voice commands & targeted object finder (Milestone 11)
 * - [SafePathReasoner]: Sector-based traversability reasoning & direction suggestion (Milestone 12)
 */
class CameraViewModel(application: Application) : AndroidViewModel(application) {

    val cameraManager = CameraManager(application.applicationContext)

    /** Real on-device monocular relative depth estimator (MiDaS v2.1 Small) */
    val depthEstimator = com.waylens.ai.depth.DepthEstimator(application.applicationContext)

    /** Milestone 10: Real on-device multi-object tracker & motion dynamics */
    val objectTracker = com.waylens.ai.tracking.ObjectTracker()

    /** Real on-device YOLO11n object detector — continuous video inference with depth & tracking */
    val objectDetector = ObjectDetector(application.applicationContext, depthEstimator, objectTracker)

    /** Real ML Kit text recognizer — on-demand OCR inference */
    val textRecognizer = TextRecognizer()

    /** Real Android native TTS engine */
    val ttsManager = TextToSpeechManager(application.applicationContext)

    /** Milestone 9: Proximity safety alert decision engine */
    val safetyAlertEngine = com.waylens.ai.safety.SafetyAlertEngine()

    /** Milestone 9: Haptic feedback manager */
    val vibrationManager = com.waylens.ai.safety.VibrationManager(application.applicationContext)

    /** Milestone 11: Hands-free voice command recognition manager */
    val voiceCommandManager = com.waylens.ai.voice.VoiceCommandManager(application.applicationContext)

    /** Milestone 12: Safe-path traversability reasoner */
    val safePathReasoner = com.waylens.ai.path.SafePathReasoner()

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    init {
        // Initialize TTS engine on ViewModel creation
        ttsManager.initialize { ready ->
            _uiState.update { it.copy(isTtsReady = ready) }
            Log.d(TAG, "TTS initialization status: ready=$ready")
        }

        ttsManager.onSpeakingStateChanged = { speaking ->
            _uiState.update { it.copy(isSpeaking = speaking) }
        }

        ttsManager.onSpeechError = { errorMsg ->
            Log.e(TAG, "TTS speech error: $errorMsg")
        }

        // Milestone 11: Wire VoiceCommandManager callbacks
        voiceCommandManager.onListeningStateChanged = { listening ->
            _uiState.update { it.copy(isVoiceListening = listening) }
        }

        voiceCommandManager.onCommandRecognized = { command ->
            handleVoiceCommand(command)
        }

        voiceCommandManager.onError = { errorMsg ->
            Log.w(TAG, "Voice command error: $errorMsg")
        }
    }

    /**
     * Start the camera and initialize ML Kit detection + OCR models.
     *
     * @param lifecycleOwner Lifecycle to bind camera use cases to
     * @param previewView PreviewView surface for the camera stream
     */
    fun startCamera(
        lifecycleOwner: androidx.lifecycle.LifecycleOwner,
        previewView: androidx.camera.view.PreviewView
    ) {
        if (_uiState.value.cameraState == CameraState.ON ||
            _uiState.value.cameraState == CameraState.STARTING) {
            Log.d(TAG, "startCamera: already ${_uiState.value.cameraState}, ignoring")
            return
        }

        _uiState.update { it.copy(cameraState = CameraState.STARTING, errorMessage = null) }
        Log.d(TAG, "Camera state → STARTING")

        // Ensure TTS is initialized
        if (!ttsManager.isReady) {
            ttsManager.initialize { ready ->
                _uiState.update { it.copy(isTtsReady = ready) }
            }
        }

        // Initialize DepthEstimator, ObjectDetector, and wire callbacks
        depthEstimator.initialize()
        objectDetector.initialize()
        objectDetector.onResults = { results ->
            val alert = safetyAlertEngine.evaluateDetections(results)
            val pathResult = safePathReasoner.evaluatePath(results)
            val now = System.currentTimeMillis()
            _uiState.update { current ->
                val updatedAlert = when {
                    alert != null -> alert
                    current.activeSafetyAlert != null &&
                            (now - current.activeSafetyAlert.timestamp) > com.waylens.ai.safety.SafetyAlertEngine.ALERT_DISPLAY_DURATION_MS -> null
                    else -> current.activeSafetyAlert
                }
                current.copy(
                    detections = results,
                    activeSafetyAlert = updatedAlert,
                    safePathResult = pathResult,
                    lastSpokenText = alert?.spokenMessage ?: current.lastSpokenText
                )
            }

            if (alert != null) {
                vibrationManager.vibrateForAlert(alert.severity)
                // If not in middle of on-demand OCR processing, announce the safety warning
                if (!_uiState.value.isOcrProcessing) {
                    val interrupt = alert.severity == com.waylens.ai.safety.AlertSeverity.WARNING ||
                            alert.severity == com.waylens.ai.safety.AlertSeverity.URGENT
                    speakText(alert.spokenMessage, interrupt = interrupt)
                }
            }
        }

        // Initialize TextRecognizer and wire callbacks
        textRecognizer.initialize()
        textRecognizer.onResults = { results, fullText ->
            _uiState.update {
                it.copy(
                    ocrState = OcrState.Success(results = results, fullText = fullText),
                    lastSpokenText = if (fullText.isNotBlank()) fullText else it.lastSpokenText
                )
            }
            // Milestone 5: Speak the actual recognized OCR text
            if (fullText.isNotBlank()) {
                speakText(fullText, interrupt = true)
            } else {
                speakText("No readable text detected in current view.", interrupt = true)
            }
        }
        textRecognizer.onError = { errorMsg ->
            _uiState.update {
                it.copy(ocrState = OcrState.Error(errorMsg))
            }
        }

        cameraManager.bindCamera(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            objectDetector = objectDetector,
            textRecognizer = textRecognizer,
            onFrameCount = { count ->
                _uiState.update { it.copy(frameCount = count) }
            },
            onError = { message ->
                Log.e(TAG, "Camera error: $message")
                _uiState.update {
                    it.copy(
                        cameraState = CameraState.ERROR,
                        errorMessage = message
                    )
                }
            }
        )

        _uiState.update { it.copy(cameraState = CameraState.ON) }
        Log.d(TAG, "Camera state → ON")
    }

    /**
     * Trigger user-initiated on-demand OCR on the next camera frame.
     */
    fun readText() {
        if (!_uiState.value.isRunning || _uiState.value.isOcrProcessing) {
            Log.d(TAG, "readText ignored: camera isRunning=${_uiState.value.isRunning}, isProcessing=${_uiState.value.isOcrProcessing}")
            return
        }

        _uiState.update { it.copy(ocrState = OcrState.Processing) }
        Log.d(TAG, "OCR triggered → state set to Processing")
        cameraManager.requestOcr()
    }

    /**
     * Speak the provided text using the native TTS engine.
     */
    fun speakText(text: String, interrupt: Boolean = true) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        _uiState.update { it.copy(lastSpokenText = trimmed) }
        ttsManager.speak(trimmed, interrupt = interrupt)
    }

    /**
     * Speak a synthesized natural description of the currently detected objects with spatial awareness.
     */
    /**
     * Speak a synthesized natural description of the currently detected objects with spatial awareness and path guidance.
     */
    fun describeSurroundings() {
        val detections = _uiState.value.detections
        val pathResult = _uiState.value.safePathResult
        val description = com.waylens.ai.intelligence.SceneIntelligenceEngine.generateSceneDescription(detections, pathResult)
        speakText(description, interrupt = true)
    }

    /**
     * Repeat the last spoken result aloud.
     */
    fun repeatLastResult() {
        val last = _uiState.value.lastSpokenText
        if (!last.isNullOrBlank()) {
            speakText(last, interrupt = true)
        }
    }

    /**
     * Stop active speech playback.
     */
    fun stopSpeech() {
        ttsManager.stop()
    }

    /**
     * Start listening for hands-free voice commands.
     */
    fun startVoiceListening() {
        if (!_uiState.value.isRunning) {
            speakText("Please start WayLens camera first.", interrupt = true)
            return
        }
        voiceCommandManager.startListening()
    }

    /**
     * Stop listening for voice commands.
     */
    fun stopVoiceListening() {
        voiceCommandManager.stopListening()
    }

    /**
     * Executes a recognized voice command.
     */
    fun handleVoiceCommand(command: com.waylens.ai.voice.VoiceCommand) {
        when (command) {
            is com.waylens.ai.voice.VoiceCommand.DescribeScene -> describeSurroundings()
            is com.waylens.ai.voice.VoiceCommand.ReadText -> readText()
            is com.waylens.ai.voice.VoiceCommand.CheckPath -> speakPathStatus()
            is com.waylens.ai.voice.VoiceCommand.RepeatLast -> repeatLastResult()
            is com.waylens.ai.voice.VoiceCommand.StopAudio -> stopSpeech()
            is com.waylens.ai.voice.VoiceCommand.FindObject -> findSpecificObject(command.targetLabel)
            is com.waylens.ai.voice.VoiceCommand.Unknown -> {
                if (command.rawUtterance.isNotBlank()) {
                    speakText("Command not recognized. You can say: describe, read text, path status, repeat, or find object.", interrupt = true)
                }
            }
        }
    }

    /**
     * Speaks the current safe path status and recommended direction.
     */
    fun speakPathStatus() {
        val result = _uiState.value.safePathResult ?: safePathReasoner.evaluatePath(_uiState.value.detections)
        speakText(result.spokenSummary, interrupt = true)
    }

    /**
     * Searches current visual detections for a target object and speaks guided positioning.
     */
    fun findSpecificObject(target: String) {
        val cleanTarget = target.lowercase().trim()
        val detections = _uiState.value.detections

        val matched = detections.filter {
            it.label.lowercase().contains(cleanTarget) || cleanTarget.contains(it.label.lowercase())
        }

        if (matched.isEmpty()) {
            speakText("No $cleanTarget detected in the current camera view.", interrupt = true)
        } else {
            val best = matched.maxByOrNull { it.confidence } ?: matched.first()
            val spatial = if (best.spatialPosition != com.waylens.ai.data.SpatialPosition.UNKNOWN) {
                best.spatialPosition.spokenPhrase
            } else "in view"
            val proximity = if (best.proximityBand != com.waylens.ai.data.ProximityBand.UNKNOWN) {
                "${best.proximityBand.spokenPhrase} "
            } else ""

            speakText("Found ${best.label} $proximity$spatial.", interrupt = true)
        }
    }

    /**
     * Clear active OCR results and return to idle state.
     */
    fun clearOcrResult() {
        _uiState.update { it.copy(ocrState = OcrState.Idle) }
    }

    /**
     * Stop the camera and clear detections, OCR, and speech.
     */
    fun stopCamera() {
        if (_uiState.value.cameraState == CameraState.OFF) {
            Log.d(TAG, "stopCamera: already OFF, ignoring")
            return
        }
        ttsManager.stop()
        vibrationManager.cancel()
        voiceCommandManager.stopListening()
        safetyAlertEngine.reset()
        objectTracker.reset()
        cameraManager.stopCamera()
        _uiState.update {
            it.copy(
                cameraState = CameraState.OFF,
                errorMessage = null,
                frameCount = 0L,
                detections = emptyList(),
                activeSafetyAlert = null,
                safePathResult = null,
                isVoiceListening = false,
                ocrState = OcrState.Idle,
                isSpeaking = false
            )
        }
        Log.d(TAG, "Camera state → OFF")
    }

    /** Clear a displayed error and return to OFF state. */
    fun clearError() {
        _uiState.update {
            it.copy(
                cameraState = CameraState.OFF,
                errorMessage = null,
                detections = emptyList(),
                activeSafetyAlert = null,
                safePathResult = null,
                isVoiceListening = false,
                ocrState = OcrState.Idle
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        cameraManager.shutdown()
        objectDetector.close()
        depthEstimator.close()
        textRecognizer.close()
        ttsManager.shutdown()
        vibrationManager.cancel()
        voiceCommandManager.shutdown()
        safetyAlertEngine.reset()
        objectTracker.reset()
        Log.d(TAG, "CameraViewModel cleared — CameraManager, ObjectDetector, DepthEstimator, SafetyAlertEngine, ObjectTracker, VoiceCommandManager, TextRecognizer, and TTS shut down")
    }

    companion object {
        private const val TAG = "WayLens_CameraVM"
    }
}
