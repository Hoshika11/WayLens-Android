package com.waylens.ai.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID

/**
 * TextToSpeechManager — manages Android's native [TextToSpeech] engine for WayLens AI.
 *
 * Milestone 5: REAL on-device Text-to-Speech integration.
 *
 * Responsibilities:
 * - Initializes and lifecycle-manages the native Android TTS engine.
 * - Dispatches spoken audio for recognized OCR text and object perception summaries.
 * - Tracks utterance progress via [UtteranceProgressListener] to notify UI of speaking state.
 * - Supports interruption ([QUEUE_FLUSH]), queuing ([QUEUE_ADD]), cancellation ([stop]), and replay ([repeatLast]).
 * - Manages speech rate and pitch settings.
 * - Operates safely across binder threads without blocking camera or ML inference.
 */
class TextToSpeechManager(private val context: Context) {

    private var tts: TextToSpeech? = null

    @Volatile
    private var _isReady = false
    val isReady: Boolean get() = _isReady

    @Volatile
    private var _isSpeaking = false
    val isSpeaking: Boolean get() = _isSpeaking

    var lastSpokenText: String? = null
        private set

    /** Callback invoked on speech state changes (isSpeaking: Boolean) */
    var onSpeakingStateChanged: ((Boolean) -> Unit)? = null

    /** Callback invoked on TTS errors with error code and description */
    var onSpeechError: ((String) -> Unit)? = null

    var speechRate: Float = 1.0f
        set(value) {
            field = value.coerceIn(0.5f, 2.0f)
            tts?.setSpeechRate(field)
        }

    var speechPitch: Float = 1.0f
        set(value) {
            field = value.coerceIn(0.5f, 2.0f)
            tts?.setPitch(field)
        }

    /**
     * Initialise the Android TTS engine and set up the [UtteranceProgressListener].
     *
     * @param onReady Callback invoked when initialization completes with success status.
     */
    fun initialize(onReady: (Boolean) -> Unit = {}) {
        if (_isReady && tts != null) {
            onReady(true)
            return
        }

        try {
            tts = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val currentTts = tts
                    if (currentTts != null) {
                        val result = currentTts.setLanguage(Locale.getDefault())
                        _isReady = result != TextToSpeech.LANG_MISSING_DATA &&
                                result != TextToSpeech.LANG_NOT_SUPPORTED

                        if (_isReady) {
                            currentTts.setSpeechRate(speechRate)
                            currentTts.setPitch(speechPitch)
                            setupUtteranceListener(currentTts)
                            Log.d(TAG, "TTS successfully initialized with locale ${Locale.getDefault()}")
                        } else {
                            Log.w(TAG, "Default locale not fully supported by TTS engine ($result), trying US English")
                            val fallbackResult = currentTts.setLanguage(Locale.US)
                            _isReady = fallbackResult != TextToSpeech.LANG_MISSING_DATA &&
                                    fallbackResult != TextToSpeech.LANG_NOT_SUPPORTED
                            if (_isReady) {
                                currentTts.setSpeechRate(speechRate)
                                currentTts.setPitch(speechPitch)
                                setupUtteranceListener(currentTts)
                                Log.d(TAG, "TTS initialized with US English fallback")
                            }
                        }
                    }
                    onReady(_isReady)
                } else {
                    Log.e(TAG, "TTS initialization failed with status: $status")
                    _isReady = false
                    onReady(false)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception initializing TextToSpeech", e)
            _isReady = false
            onReady(false)
        }
    }

    private fun setupUtteranceListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking = true
                Log.d(TAG, "TTS started utterance: $utteranceId")
                onSpeakingStateChanged?.invoke(true)
            }

            override fun onDone(utteranceId: String?) {
                _isSpeaking = false
                Log.d(TAG, "TTS completed utterance: $utteranceId")
                onSpeakingStateChanged?.invoke(false)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _isSpeaking = false
                Log.e(TAG, "TTS error on utterance: $utteranceId")
                onSpeakingStateChanged?.invoke(false)
                onSpeechError?.invoke("Speech playback encountered an error")
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _isSpeaking = false
                val errorDesc = when (errorCode) {
                    TextToSpeech.ERROR_SYNTHESIS -> "Synthesis error"
                    TextToSpeech.ERROR_SERVICE -> "TTS service error"
                    TextToSpeech.ERROR_OUTPUT -> "Audio output error"
                    TextToSpeech.ERROR_NETWORK -> "Network error during TTS"
                    TextToSpeech.ERROR_NOT_INSTALLED_YET -> "Voice data not installed"
                    else -> "TTS error ($errorCode)"
                }
                Log.e(TAG, "TTS error on utterance $utteranceId: $errorDesc")
                onSpeakingStateChanged?.invoke(false)
                onSpeechError?.invoke(errorDesc)
            }
        })
    }

    /**
     * Speak the provided text via the TTS engine.
     *
     * @param text The actual text to synthesize.
     * @param interrupt If true, interrupts any active speech immediately (QUEUE_FLUSH).
     * @param utteranceId Optional unique identifier for tracking this utterance.
     */
    fun speak(
        text: String,
        interrupt: Boolean = true,
        utteranceId: String = UUID.randomUUID().toString()
    ) {
        val trimmed = text.trim()
        if (!_isReady || trimmed.isEmpty()) {
            Log.d(TAG, "speak() skipped: isReady=$_isReady, textBlank=${trimmed.isEmpty()}")
            return
        }

        lastSpokenText = trimmed
        val queueMode = if (interrupt) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val params = Bundle()

        tts?.speak(trimmed, queueMode, params, utteranceId)
        Log.d(TAG, "speak() dispatched utterance $utteranceId (len=${trimmed.length}, interrupt=$interrupt)")
    }

    /**
     * Re-speaks the most recently spoken text.
     */
    fun repeatLast(): Boolean {
        val last = lastSpokenText
        if (!last.isNullOrBlank()) {
            speak(last, interrupt = true)
            return true
        }
        return false
    }

    /**
     * Immediately stop any current speech output.
     */
    fun stop() {
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping TTS", e)
        } finally {
            _isSpeaking = false
            onSpeakingStateChanged?.invoke(false)
            Log.d(TAG, "TTS speech stopped")
        }
    }

    /**
     * Release all TTS engine resources. Call from ViewModel's onCleared().
     */
    fun shutdown() {
        try {
            stop()
            tts?.shutdown()
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down TextToSpeech", e)
        } finally {
            tts = null
            _isReady = false
            _isSpeaking = false
            onSpeakingStateChanged = null
            onSpeechError = null
            Log.d(TAG, "TextToSpeechManager shut down")
        }
    }

    companion object {
        private const val TAG = "WayLens_TTS"
    }
}
