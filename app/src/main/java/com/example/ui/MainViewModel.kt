package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.model.AudioFileInfo
import com.example.data.model.LanguageModelInfo
import com.example.data.model.RecordingState
import com.example.data.model.TranscriptionEntity
import com.example.data.model.TranscriptionSegment
import com.example.data.repository.LanguageModelRepository
import com.example.data.repository.TranscriptionRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.engine.AudioFileTranscriber
import com.example.engine.SpeechRecognitionEngine
import com.example.engine.TranscriptionResult
import com.example.export.ExportManager
import com.example.service.AudioRecordingService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FileTranscribeState(
    val isProcessing: Boolean = false,
    val progress: Float = 0f,
    val stageDescription: String = "",
    val selectedFile: AudioFileInfo? = null,
    val lastResult: TranscriptionResult? = null,
    val errorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val database = AppDatabase.getInstance(context)
    val transcriptionRepository = TranscriptionRepository(database.transcriptionDao())
    val languageModelRepository = LanguageModelRepository(context)
    val preferencesRepository = UserPreferencesRepository(context)
    val speechRecognitionEngine = SpeechRecognitionEngine(context)
    val audioFileTranscriber = AudioFileTranscriber(context)
    val exportManager = ExportManager(context)

    // User settings
    val selectedLanguageCode = preferencesRepository.selectedLanguage.stateIn(
        viewModelScope, SharingStarted.Eagerly, "en-US"
    )
    val biometricLockEnabled = preferencesRepository.biometricLock.stateIn(
        viewModelScope, SharingStarted.Eagerly, false
    )
    val autoPunctuationEnabled = preferencesRepository.autoPunctuation.stateIn(
        viewModelScope, SharingStarted.Eagerly, true
    )
    val securityPin = preferencesRepository.securityPin.stateIn(
        viewModelScope, SharingStarted.Eagerly, null
    )

    // Security Lock State
    private val _isAppUnlocked = MutableStateFlow(true)
    val isAppUnlocked: StateFlow<Boolean> = _isAppUnlocked.asStateFlow()

    // Live Dictation State from Service
    val recordingState: StateFlow<RecordingState> = AudioRecordingService.recordingState
    val recordingDurationMs: StateFlow<Long> = AudioRecordingService.recordingDurationMs
    val amplitudeWaveform: StateFlow<List<Float>> = AudioRecordingService.amplitudeWaveform
    val rmsDecibels: StateFlow<Float> = AudioRecordingService.currentRmsDecibels
    val lastSavedAudioPath: StateFlow<String?> = AudioRecordingService.lastSavedAudioPath

    // Live Transcription Engine Text
    val livePartialText: StateFlow<String> = speechRecognitionEngine.partialText
    val liveFinalText: StateFlow<String> = speechRecognitionEngine.finalText
    val speechError: StateFlow<String?> = speechRecognitionEngine.errorMessage

    // Language models list
    val languageModels: StateFlow<List<LanguageModelInfo>> = languageModelRepository.models

    // History & Search Query
    val searchQuery = MutableStateFlow("")
    val isFavoritesOnly = MutableStateFlow(false)

    @OptIn(ExperimentalCoroutinesApi::class)
    val transcriptionsList: StateFlow<List<TranscriptionEntity>> = combine(
        searchQuery,
        isFavoritesOnly
    ) { query, favoritesOnly ->
        Pair(query, favoritesOnly)
    }.flatMapLatest { (query, favoritesOnly) ->
        if (query.isNotBlank()) {
            transcriptionRepository.search(query)
        } else if (favoritesOnly) {
            transcriptionRepository.favoriteTranscriptions
        } else {
            transcriptionRepository.allTranscriptions
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // File Import & Batch Transcription State
    private val _fileTranscribeState = MutableStateFlow(FileTranscribeState())
    val fileTranscribeState: StateFlow<FileTranscribeState> = _fileTranscribeState.asStateFlow()

    // Active inspection item dialog
    private val _inspectedItem = MutableStateFlow<TranscriptionEntity?>(null)
    val inspectedItem: StateFlow<TranscriptionEntity?> = _inspectedItem.asStateFlow()

    // Language picker bottom sheet visibility
    private val _showLanguagePicker = MutableStateFlow(false)
    val showLanguagePicker: StateFlow<Boolean> = _showLanguagePicker.asStateFlow()

    init {
        viewModelScope.launch {
            biometricLockEnabled.collect { isLockOn ->
                if (isLockOn) {
                    _isAppUnlocked.value = false
                } else {
                    _isAppUnlocked.value = true
                }
            }
        }
    }

    fun unlockApp() {
        _isAppUnlocked.value = true
    }

    fun setShowLanguagePicker(show: Boolean) {
        _showLanguagePicker.value = show
    }

    fun selectLanguage(code: String) {
        viewModelScope.launch {
            preferencesRepository.setLanguage(code)
        }
    }

    // --- Dictation Actions ---
    fun startLiveDictation() {
        val lang = selectedLanguageCode.value
        AudioRecordingService.startService(context)
        speechRecognitionEngine.startListening(lang)
    }

    fun pauseLiveDictation() {
        AudioRecordingService.pauseService(context)
        speechRecognitionEngine.stopListening()
    }

    fun resumeLiveDictation() {
        val lang = selectedLanguageCode.value
        AudioRecordingService.resumeService(context)
        speechRecognitionEngine.startListening(lang)
    }

    fun stopLiveDictation() {
        AudioRecordingService.stopService(context)
        speechRecognitionEngine.stopListening()
    }

    fun updateLiveText(newText: String) {
        speechRecognitionEngine.updateFinalText(newText)
    }

    fun clearLiveText() {
        speechRecognitionEngine.clearText()
    }

    fun insertPunctuationSymbol(symbol: String) {
        val current = liveFinalText.value
        speechRecognitionEngine.updateFinalText(if (current.isBlank()) symbol else "$current$symbol ")
    }

    fun saveLiveTranscription(customTitle: String? = null) {
        val text = liveFinalText.value.trim()
        if (text.isBlank()) {
            Toast.makeText(context, "No transcription text to save", Toast.LENGTH_SHORT).show()
            return
        }

        viewModelScope.launch {
            val words = text.split("\\s+".toRegex()).filter { it.isNotBlank() }.size
            val langCode = selectedLanguageCode.value
            val langName = languageModelRepository.getModel(langCode)?.name ?: "English"
            val title = if (!customTitle.isNullOrBlank()) customTitle
            else text.take(35) + if (text.length > 35) "..." else ""

            val entity = TranscriptionEntity(
                title = title,
                fullText = text,
                languageCode = langCode,
                languageName = langName,
                durationMs = recordingDurationMs.value,
                wordCount = words,
                characterCount = text.length,
                audioFilePath = lastSavedAudioPath.value,
                tags = "Dictation, Offline"
            )

            transcriptionRepository.insert(entity)
            Toast.makeText(context, "Saved to History!", Toast.LENGTH_SHORT).show()
        }
    }

    // --- Audio File Transcription ---
    fun onAudioFileSelected(uri: Uri) {
        viewModelScope.launch {
            try {
                val info = audioFileTranscriber.getAudioFileInfo(uri)
                _fileTranscribeState.update {
                    it.copy(
                        selectedFile = info,
                        lastResult = null,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _fileTranscribeState.update {
                    it.copy(errorMessage = "Could not parse audio file: ${e.localizedMessage}")
                }
            }
        }
    }

    fun transcribeSelectedAudioFile() {
        val fileInfo = _fileTranscribeState.value.selectedFile ?: return
        val uri = Uri.parse(fileInfo.uri)
        val lang = selectedLanguageCode.value

        viewModelScope.launch {
            _fileTranscribeState.update {
                it.copy(isProcessing = true, progress = 0.05f, stageDescription = "Starting on-device analysis...")
            }

            try {
                val result = audioFileTranscriber.transcribeAudioFile(uri, lang) { progress, stage ->
                    _fileTranscribeState.update {
                        it.copy(progress = progress, stageDescription = stage)
                    }
                }

                _fileTranscribeState.update {
                    it.copy(
                        isProcessing = false,
                        progress = 1.0f,
                        lastResult = result,
                        stageDescription = "Transcription Completed!"
                    )
                }
            } catch (e: Exception) {
                _fileTranscribeState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = "Transcription failed: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    fun saveImportedTranscription(result: TranscriptionResult, title: String) {
        viewModelScope.launch {
            val langCode = result.detectedLanguage
            val langName = languageModelRepository.getModel(langCode)?.name ?: "English"

            val entity = TranscriptionEntity(
                title = title.ifBlank { "Audio File: " + (_fileTranscribeState.value.selectedFile?.fileName ?: "Audio") },
                fullText = result.fullText,
                languageCode = langCode,
                languageName = langName,
                durationMs = result.durationMs,
                wordCount = result.wordCount,
                characterCount = result.characterCount,
                audioFilePath = null,
                tags = "Import, Batch"
            )

            transcriptionRepository.insert(entity)
            Toast.makeText(context, "Saved file transcript to history!", Toast.LENGTH_SHORT).show()
        }
    }

    // --- Language Model Management ---
    fun downloadModelPack(code: String) {
        viewModelScope.launch {
            languageModelRepository.downloadModel(code)
            Toast.makeText(context, "Language model pack downloaded!", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteModelPack(code: String) {
        viewModelScope.launch {
            languageModelRepository.deleteModel(code)
            Toast.makeText(context, "Model pack removed from device", Toast.LENGTH_SHORT).show()
        }
    }

    // --- Detail Inspection & History ---
    fun openItemDetail(item: TranscriptionEntity) {
        _inspectedItem.value = item
    }

    fun closeItemDetail() {
        _inspectedItem.value = null
    }

    fun updateTranscription(item: TranscriptionEntity) {
        viewModelScope.launch {
            transcriptionRepository.update(item)
            _inspectedItem.value = item
            Toast.makeText(context, "Updated!", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteTranscription(item: TranscriptionEntity) {
        viewModelScope.launch {
            transcriptionRepository.delete(item)
            if (_inspectedItem.value?.id == item.id) {
                _inspectedItem.value = null
            }
            Toast.makeText(context, "Deleted transcript", Toast.LENGTH_SHORT).show()
        }
    }

    fun toggleFavorite(item: TranscriptionEntity) {
        viewModelScope.launch {
            transcriptionRepository.toggleFavorite(item.id, item.isFavorite)
            _inspectedItem.value = _inspectedItem.value?.copy(isFavorite = !item.isFavorite)
        }
    }

    // --- Export Actions ---
    fun exportToPdf(item: TranscriptionEntity) {
        viewModelScope.launch {
            val file = exportManager.exportToPdf(item, shareImmediately = true)
            if (file != null) {
                Toast.makeText(context, "Exported PDF: ${file.name}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Failed to generate PDF", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun exportToTxt(item: TranscriptionEntity) {
        viewModelScope.launch {
            val file = exportManager.exportToTextFile(item, shareImmediately = true)
            if (file != null) {
                Toast.makeText(context, "Exported TXT: ${file.name}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Failed to export TXT", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun toggleBiometricLock(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setBiometricLock(enabled)
        }
    }

    fun toggleAutoPunctuation(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAutoPunctuation(enabled)
        }
    }
}
