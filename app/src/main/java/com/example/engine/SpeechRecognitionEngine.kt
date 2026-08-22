package com.example.engine

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

class SpeechRecognitionEngine(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.Main)
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var currentLanguage = "en-US"

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _finalText = MutableStateFlow("")
    val finalText: StateFlow<String> = _finalText.asStateFlow()

    private val _isRecognizing = MutableStateFlow(false)
    val isRecognizing: StateFlow<Boolean> = _isRecognizing.asStateFlow()

    private val _rmsDb = MutableStateFlow(0f)
    val rmsDb: StateFlow<Float> = _rmsDb.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _isOnDeviceAvailable = MutableStateFlow(false)
    val isOnDeviceAvailable: StateFlow<Boolean> = _isOnDeviceAvailable.asStateFlow()

    init {
        checkOnDeviceSupport()
    }

    private fun checkOnDeviceSupport() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val available = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            _isOnDeviceAvailable.value = available
        } else {
            _isOnDeviceAvailable.value = SpeechRecognizer.isRecognitionAvailable(context)
        }
    }

    fun startListening(languageCode: String = "en-US") {
        currentLanguage = languageCode
        _errorMessage.value = null
        _partialText.value = ""

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _errorMessage.value = "Speech recognition service is not available on this device."
            return
        }

        stopListening()

        try {
            speechRecognizer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }

            speechRecognizer?.setRecognitionListener(createRecognitionListener())

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageCode)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, languageCode)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                // Prefer offline on-device processing
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra("android.speech.extra.DICTATION_MODE", true)
            }

            speechRecognizer?.startListening(intent)
            isListening = true
            _isRecognizing.value = true
        } catch (e: Exception) {
            Log.e("SpeechRecognitionEngine", "Error starting speech recognizer", e)
            _errorMessage.value = "Failed to start speech recognition: ${e.localizedMessage}"
            _isRecognizing.value = false
        }
    }

    fun stopListening() {
        try {
            isListening = false
            _isRecognizing.value = false
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (e: Exception) {
            Log.e("SpeechRecognitionEngine", "Error stopping speech recognizer", e)
        }
    }

    fun appendTextManually(text: String) {
        val current = _finalText.value
        val formatted = if (current.isBlank()) text.replaceFirstChar { it.uppercase() }
        else "$current $text"
        _finalText.value = formatPunctuation(formatted)
    }

    fun clearText() {
        _partialText.value = ""
        _finalText.value = ""
    }

    fun updateFinalText(newText: String) {
        _finalText.value = newText
    }

    private fun createRecognitionListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _isRecognizing.value = true
            }

            override fun onBeginningOfSpeech() {
                _isRecognizing.value = true
            }

            override fun onRmsChanged(rmsdB: Float) {
                _rmsDb.value = rmsdB
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                // Keep listening active for dictation if still marked listening
            }

            override fun onError(error: Int) {
                val errorStr = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                    SpeechRecognizer.ERROR_CLIENT -> "Client recognition error"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                    SpeechRecognizer.ERROR_NETWORK -> "Network issue (Offline pack will be utilized)"
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Recognition timed out"
                    SpeechRecognizer.ERROR_NO_MATCH -> "No spoken words detected"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognition engine busy, restarting..."
                    SpeechRecognizer.ERROR_SERVER -> "Recognition engine error"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
                    else -> "Offline recognition notice ($error)"
                }

                // If error is non-fatal or timeout, auto-recover if still active
                if (isListening && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY)) {
                    scope.launch {
                        try {
                            speechRecognizer?.startListening(
                                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentLanguage)
                                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                                }
                            )
                        } catch (e: Exception) {
                            Log.e("SpeechEngine", "Auto-recover failed", e)
                        }
                    }
                } else if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    _errorMessage.value = errorStr
                }
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    val recognized = matches[0]
                    val current = _finalText.value
                    val appended = if (current.isBlank()) {
                        recognized.replaceFirstChar { it.uppercase() }
                    } else {
                        "$current $recognized"
                    }
                    _finalText.value = formatPunctuation(appended)
                    _partialText.value = ""
                }

                // If user is still dictating, keep listening loop active
                if (isListening) {
                    startListening(currentLanguage)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    _partialText.value = matches[0]
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    private fun formatPunctuation(text: String): String {
        return text
            .replace(" full stop", ".")
            .replace(" period", ".")
            .replace(" comma", ",")
            .replace(" question mark", "?")
            .replace(" exclamation mark", "!")
            .replace(" new line", "\n")
            .replace("  ", " ")
    }
}
