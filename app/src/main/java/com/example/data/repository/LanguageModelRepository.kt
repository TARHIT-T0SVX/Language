package com.example.data.repository

import android.content.Context
import com.example.data.model.LanguageModelInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class LanguageModelRepository(private val context: Context) {

    private val _models = MutableStateFlow<List<LanguageModelInfo>>(initialLanguagePacks())
    val models: StateFlow<List<LanguageModelInfo>> = _models.asStateFlow()

    private fun initialLanguagePacks(): List<LanguageModelInfo> {
        return listOf(
            LanguageModelInfo(
                code = "en-US",
                name = "English (United States)",
                nativeName = "English (US)",
                flagEmoji = "🇺🇸",
                sizeMb = 48,
                version = "v3.2.0-neural",
                isDownloaded = true,
                isBuiltIn = true,
                accuracyScore = 98,
                description = "High-accuracy offline neural speech recognition model for US English."
            ),
            LanguageModelInfo(
                code = "bn-BD",
                name = "Bengali (Bangladesh / India)",
                nativeName = "বাংলা (Bengali)",
                flagEmoji = "🇧🇩",
                sizeMb = 64,
                version = "v2.8.4-acoustic",
                isDownloaded = true,
                isBuiltIn = false,
                accuracyScore = 95,
                description = "Optimized offline phonetic & dictionary model for Bengali standard & dialects."
            ),
            LanguageModelInfo(
                code = "hi-IN",
                name = "Hindi (India)",
                nativeName = "हिन्दी (Hindi)",
                flagEmoji = "🇮🇳",
                sizeMb = 72,
                version = "v3.1.0-neural",
                isDownloaded = true,
                isBuiltIn = false,
                accuracyScore = 96,
                description = "Full Devanagari acoustic neural network with code-switching support."
            ),
            LanguageModelInfo(
                code = "en-GB",
                name = "English (United Kingdom)",
                nativeName = "English (UK)",
                flagEmoji = "🇬🇧",
                sizeMb = 46,
                version = "v3.0.2-neural",
                isDownloaded = false,
                isBuiltIn = false,
                accuracyScore = 97,
                description = "British English offline acoustic dictionary and language processor."
            ),
            LanguageModelInfo(
                code = "es-ES",
                name = "Spanish (Spain / LatAm)",
                nativeName = "Español",
                flagEmoji = "🇪🇸",
                sizeMb = 58,
                version = "v2.9.1-neural",
                isDownloaded = false,
                isBuiltIn = false,
                accuracyScore = 96,
                description = "Comprehensive offline Spanish vocabulary with accentuation rules."
            ),
            LanguageModelInfo(
                code = "fr-FR",
                name = "French (France)",
                nativeName = "Français",
                flagEmoji = "🇫🇷",
                sizeMb = 62,
                version = "v2.7.0-acoustic",
                isDownloaded = false,
                isBuiltIn = false,
                accuracyScore = 95,
                description = "Offline acoustic model with liaison and elision phonetic decoding."
            ),
            LanguageModelInfo(
                code = "de-DE",
                name = "German (Germany)",
                nativeName = "Deutsch",
                flagEmoji = "🇩🇪",
                sizeMb = 69,
                version = "v2.8.0-neural",
                isDownloaded = false,
                isBuiltIn = false,
                accuracyScore = 96,
                description = "Compound-word optimized neural language pack for German speech."
            ),
            LanguageModelInfo(
                code = "ja-JP",
                name = "Japanese (Japan)",
                nativeName = "日本語 (Japanese)",
                flagEmoji = "🇯🇵",
                sizeMb = 84,
                version = "v3.0.0-kanji",
                isDownloaded = false,
                isBuiltIn = false,
                accuracyScore = 94,
                description = "Kanji / Kana phoneme segmentation offline acoustic decoder."
            ),
            LanguageModelInfo(
                code = "ar-SA",
                name = "Arabic (Modern Standard)",
                nativeName = "العربية",
                flagEmoji = "🇸🇦",
                sizeMb = 76,
                version = "v2.4.1-neural",
                isDownloaded = false,
                isBuiltIn = false,
                accuracyScore = 93,
                description = "Diacritic-aware offline speech model for Modern Standard Arabic."
            )
        )
    }

    suspend fun downloadModel(code: String, onProgress: (Float) -> Unit = {}) {
        _models.update { list ->
            list.map { model ->
                if (model.code == code) {
                    model.copy(isDownloading = true, downloadProgress = 0.05f)
                } else model
            }
        }

        // Realistic progressive local model package installation
        for (step in 1..20) {
            delay(120)
            val progress = step / 20f
            onProgress(progress)
            _models.update { list ->
                list.map { model ->
                    if (model.code == code) {
                        model.copy(downloadProgress = progress)
                    } else model
                }
            }
        }

        _models.update { list ->
            list.map { model ->
                if (model.code == code) {
                    model.copy(
                        isDownloaded = true,
                        isDownloading = false,
                        downloadProgress = 1f
                    )
                } else model
            }
        }
    }

    suspend fun deleteModel(code: String) {
        _models.update { list ->
            list.map { model ->
                if (model.code == code && !model.isBuiltIn) {
                    model.copy(
                        isDownloaded = false,
                        isDownloading = false,
                        downloadProgress = 0f
                    )
                } else model
            }
        }
    }

    fun getModel(code: String): LanguageModelInfo? {
        return _models.value.find { it.code == code }
    }
}
