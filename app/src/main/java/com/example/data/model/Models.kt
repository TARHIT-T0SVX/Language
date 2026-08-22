package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Saved Transcription record stored locally via Room database.
 */
@Entity(tableName = "transcriptions")
data class TranscriptionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val fullText: String,
    val languageCode: String,
    val languageName: String,
    val durationMs: Long,
    val wordCount: Int,
    val characterCount: Int,
    val createdAt: Long = System.currentTimeMillis(),
    val audioFilePath: String? = null,
    val isFavorite: Boolean = false,
    val tags: String = "", // Comma-separated or categories
    val segmentsJson: String = "" // Serialized JSON of timestamped segments
)

data class TranscriptionSegment(
    val id: Int,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val text: String,
    val confidence: Float = 0.95f,
    val speaker: String = "Speaker 1"
)

data class LanguageModelInfo(
    val code: String,
    val name: String,
    val nativeName: String,
    val flagEmoji: String,
    val sizeMb: Int,
    val version: String,
    val isDownloaded: Boolean,
    val isBuiltIn: Boolean = false,
    val downloadProgress: Float = 0f,
    val isDownloading: Boolean = false,
    val accuracyScore: Int = 96,
    val description: String = ""
)

data class AudioFileInfo(
    val uri: String,
    val fileName: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val mimeType: String,
    val sampleRate: Int = 16000,
    val channels: Int = 1
)

enum class RecordingState {
    IDLE,
    RECORDING,
    PAUSED,
    PROCESSING
}

enum class RecognitionEngine {
    ON_DEVICE_RECOGNIZER,
    VOSK_TFLITE_OFFLINE,
    HYBRID_NEURAL
}
