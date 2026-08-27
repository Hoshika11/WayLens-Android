package com.waylens.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.util.Locale

/**
 * VoiceCommandManager — manages hands-free voice command recognition via Android SpeechRecognizer.
 *
 * Milestone 11: Hands-Free Voice Commands & Targeted Query Assistant.
 */
class VoiceCommandManager(private val context: Context) {

    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    var isListening: Boolean = false
        private set

    var onListeningStateChanged: ((Boolean) -> Unit)? = null
    var onCommandRecognized: ((VoiceCommand) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    companion object {
        private const val TAG = "WayLens_Voice"
    }

    /**
     * Checks if speech recognition is supported on this device.
     */
    fun isRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(context)
    }

    /**
     * Starts listening for a hands-free voice command.
     */
    fun startListening() {
        mainHandler.post {
            if (isListening) {
                Log.d(TAG, "Already listening for voice command")
                return@post
            }

            if (!isRecognitionAvailable()) {
                Log.w(TAG, "SpeechRecognizer not available on this device")
                onError?.invoke("Voice commands not supported on this device.")
                return@post
            }

            try {
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                        setRecognitionListener(createListener())
                    }
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                }

                speechRecognizer?.startListening(intent)
                isListening = true
                onListeningStateChanged?.invoke(true)
                Log.i(TAG, "SpeechRecognizer started listening")
            } catch (e: Exception) {
                Log.e(TAG, "Error starting SpeechRecognizer", e)
                isListening = false
                onListeningStateChanged?.invoke(false)
                onError?.invoke("Could not start voice recognition.")
            }
        }
    }

    /**
     * Stops listening for voice input.
     */
    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping SpeechRecognizer", e)
            } finally {
                isListening = false
                onListeningStateChanged?.invoke(false)
            }
        }
    }

    /**
     * Cancels any active recognition session.
     */
    fun cancel() {
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
            } catch (e: Exception) {
                Log.e(TAG, "Error cancelling SpeechRecognizer", e)
            } finally {
                isListening = false
                onListeningStateChanged?.invoke(false)
            }
        }
    }

    /**
     * Releases speech recognition resources.
     */
    fun shutdown() {
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (e: Exception) {
                Log.e(TAG, "Error destroying SpeechRecognizer", e)
            } finally {
                isListening = false
                onListeningStateChanged?.invoke(false)
            }
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            Log.d(TAG, "onReadyForSpeech")
        }

        override fun onBeginningOfSpeech() {
            Log.d(TAG, "onBeginningOfSpeech")
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Can be used for audio waveform animation if needed
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            Log.d(TAG, "onEndOfSpeech")
            isListening = false
            onListeningStateChanged?.invoke(false)
        }

        override fun onError(error: Int) {
            isListening = false
            onListeningStateChanged?.invoke(false)
            val message = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> "No command detected."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out."
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                else -> "Voice recognition error ($error)."
            }
            Log.w(TAG, "SpeechRecognizer error: $message (code $error)")
            if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                onError?.invoke(message)
            }
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            onListeningStateChanged?.invoke(false)
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (!matches.isNullOrEmpty()) {
                val spokenText = matches[0]
                Log.i(TAG, "Voice command received: '$spokenText'")
                val parsedCommand = VoiceCommandParser.parse(spokenText)
                onCommandRecognized?.invoke(parsedCommand)
            } else {
                onCommandRecognized?.invoke(VoiceCommand.Unknown(""))
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {}

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
