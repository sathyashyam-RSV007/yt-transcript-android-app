package com.example.yttranscript

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.yttranscript.data.FetchedTranscript
import com.example.yttranscript.data.Transcript
import com.example.yttranscript.data.TranscriptList
import com.example.yttranscript.data.TranscriptsDisabled
import com.example.yttranscript.data.YouTubeTranscriptApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LanguageOption(
    val code: String,
    val label: String,
    val isGenerated: Boolean,
    val isTranslated: Boolean = false
)

data class TranscriptUiState(
    val inputUrl: String = "",
    val isLoading: Boolean = false,
    val transcriptText: String = "",
    val availableLanguages: List<LanguageOption> = emptyList(),
    val selectedLanguage: LanguageOption? = null,
    val includeTimestamps: Boolean = false,
    val errorMessage: String? = null
)

class MainViewModel : ViewModel() {

    private val api = YouTubeTranscriptApi()

    private val _uiState = MutableStateFlow(TranscriptUiState())
    val uiState: StateFlow<TranscriptUiState> = _uiState.asStateFlow()

    private var cachedTranscriptList: TranscriptList? = null
    private var cachedFetchedTranscript: FetchedTranscript? = null

    fun onUrlChanged(newUrl: String) {
        _uiState.update { it.copy(inputUrl = newUrl) }
    }

    fun onTimestampsToggled(enabled: Boolean) {
        val formatted = cachedFetchedTranscript?.let { formatTranscript(it, enabled) }
        _uiState.update { state ->
            state.copy(
                includeTimestamps = enabled,
                transcriptText = formatted ?: state.transcriptText
            )
        }
    }

    fun fetchTranscript(videoUrl: String = _uiState.value.inputUrl) {
        val input = videoUrl.trim()
        if (input.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Please enter a YouTube URL or video ID.") }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    inputUrl = input,
                    isLoading = true,
                    errorMessage = null
                )
            }

            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val list = api.list(input)
                    val tracks = list.toList()
                    if (tracks.isEmpty()) {
                        throw TranscriptsDisabled(list.videoId)
                    }

                    val options = buildLanguageOptions(tracks)
                    val defaultOption = pickDefaultOption(options)
                    val defaultTrack = resolveTrack(tracks, defaultOption)
                    val fetched = defaultTrack.fetch()

                    Triple(list, options to defaultOption, fetched)
                }
            }

            result
                .onSuccess { (list, langPair, fetched) ->
                    val (options, selected) = langPair
                    cachedTranscriptList = list
                    cachedFetchedTranscript = fetched
                    val timestamps = _uiState.value.includeTimestamps

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            availableLanguages = options,
                            selectedLanguage = selected,
                            transcriptText = formatTranscript(fetched, timestamps),
                            errorMessage = null
                        )
                    }
                }
                .onFailure { error ->
                    cachedTranscriptList = null
                    cachedFetchedTranscript = null
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            availableLanguages = emptyList(),
                            selectedLanguage = null,
                            transcriptText = "",
                            errorMessage = error.message ?: "Failed to fetch transcript."
                        )
                    }
                }
        }
    }

    fun selectLanguage(option: LanguageOption) {
        val list = cachedTranscriptList ?: return
        if (option == _uiState.value.selectedLanguage && _uiState.value.transcriptText.isNotEmpty()) {
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    selectedLanguage = option,
                    errorMessage = null
                )
            }

            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val track = resolveTrack(list.toList(), option)
                    track.fetch()
                }
            }

            result
                .onSuccess { fetched ->
                    cachedFetchedTranscript = fetched
                    val timestamps = _uiState.value.includeTimestamps
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            transcriptText = formatTranscript(fetched, timestamps),
                            errorMessage = null
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "Failed to load selected language."
                        )
                    }
                }
        }
    }

    private fun buildLanguageOptions(tracks: List<Transcript>): List<LanguageOption> {
        val options = tracks.map { track ->
            val cleanLabel = if (track.isGenerated && !track.language.contains("auto", ignoreCase = true)) {
                "${track.language} (Auto)"
            } else {
                track.language
            }

    LanguageOption(
        code = track.languageCode,
        label = cleanLabel,
        isGenerated = track.isGenerated,
        isTranslated = false
    )
    }.toMutableList()

        val hasNativeEnglish = options.any { it.code == "en" || it.code.startsWith("en-") }
        if (!hasNativeEnglish) {
            val canTranslateToEnglish = tracks.any { track ->
                track.isTranslatable && track.translationLanguages.any { it.languageCode == "en" }
            }
            if (canTranslateToEnglish) {
                options.add(
                    LanguageOption(
                        code = "en",
                        label = "English (Translated)",
                        isGenerated = true,
                        isTranslated = true
                    )
                )
            }
        }
        return options
    }

    private fun pickDefaultOption(options: List<LanguageOption>): LanguageOption {
        return options.firstOrNull { it.code == "en" && !it.isGenerated && !it.isTranslated }
            ?: options.firstOrNull { it.code.startsWith("en") && !it.isTranslated }
            ?: options.first()
    }

    private fun resolveTrack(tracks: List<Transcript>, option: LanguageOption): Transcript {
        if (option.isTranslated) {
            val translatable = tracks.firstOrNull { track ->
                track.isTranslatable && track.translationLanguages.any { it.languageCode == option.code }
            } ?: tracks.first()
            return translatable.translate(option.code)
        }
        return tracks.firstOrNull {
            it.languageCode == option.code && it.isGenerated == option.isGenerated
        } ?: tracks.first()
    }

    private fun formatTranscript(fetched: FetchedTranscript, includeTimestamps: Boolean): String {
        return if (includeTimestamps) fetched.toTimestampedText() else fetched.toPlainText()
    }
}