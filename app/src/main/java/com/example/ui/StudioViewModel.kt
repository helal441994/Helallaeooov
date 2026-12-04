package com.example.ui

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ArabicPromptEnhancer
import com.example.audio.AudioPlayerManager
import com.example.audio.LocalMusicGenerator
import com.example.audio.PlaybackState
import com.example.audio.TrackExporter
import com.example.model.EngineMode
import com.example.model.GeneratedTrack
import com.example.model.PresetCategory
import com.example.network.ColabMusicGenClient
import com.example.network.ServerHealthResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val Context.studioDataStore by preferencesDataStore(name = "alhan_studio_prefs")

enum class StudioTab {
    STUDIO,
    HISTORY,
    COLAB
}

data class StudioUiState(
    val activeTab: StudioTab = StudioTab.STUDIO,
    val selectedPreset: PresetCategory = PresetCategory.EMOTIONAL_MALE_OUD,
    val lyricsText: String = PresetCategory.EMOTIONAL_MALE_OUD.sampleLyrics,
    val arabicPrompt: String = PresetCategory.EMOTIONAL_MALE_OUD.sampleArabicPrompt,
    val englishPromptPreview: String = PresetCategory.EMOTIONAL_MALE_OUD.englishTags,
    val detectedMoodTag: String = PresetCategory.EMOTIONAL_MALE_OUD.arabicTitle,
    val suggestedBpm: Int = PresetCategory.EMOTIONAL_MALE_OUD.defaultBpm,
    val durationSeconds: Int = 120,
    val engineMode: EngineMode = EngineMode.LOCAL_SYNTH,
    val colabServerUrl: String = "",
    val healthResult: ServerHealthResult? = null,
    val isCheckingHealth: Boolean = false,
    val isGenerating: Boolean = false,
    val generationProgressPercent: Int = 0,
    val generationProgressLabel: String = "",
    val currentTrack: GeneratedTrack? = null,
    val sessionHistory: List<GeneratedTrack> = emptyList(),
    val statusMessage: String? = null
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val colabUrlPrefKey = stringPreferencesKey("colab_server_url")
    private val playerManager = AudioPlayerManager(viewModelScope)

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()
    val playbackState: StateFlow<PlaybackState> = playerManager.playbackState

    init {
        viewModelScope.launch {
            val prefs = getApplication<Application>().studioDataStore.data.first()
            val savedUrl = prefs[colabUrlPrefKey].orEmpty()
            _uiState.update {
                it.copy(
                    colabServerUrl = savedUrl,
                    engineMode = if (savedUrl.isNotBlank()) EngineMode.COLAB_ACESTEP else EngineMode.LOCAL_SYNTH
                )
            }
        }
        recomputeEnhancedTags()
    }

    fun selectTab(tab: StudioTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectPreset(preset: PresetCategory) {
        val enhanced = ArabicPromptEnhancer.enhance(preset.sampleArabicPrompt, preset)
        _uiState.update {
            it.copy(
                selectedPreset = preset,
                lyricsText = preset.sampleLyrics,
                arabicPrompt = preset.sampleArabicPrompt,
                englishPromptPreview = enhanced.englishTags,
                detectedMoodTag = enhanced.detectedMoodTag,
                suggestedBpm = enhanced.suggestedBpm
            )
        }
    }

    fun updateLyrics(newLyrics: String) {
        _uiState.update { it.copy(lyricsText = newLyrics) }
    }

    fun appendStructureTag(tag: String) {
        val current = _uiState.value.lyricsText.trimEnd()
        val updated = if (current.isEmpty()) "$tag\n" else "$current\n$tag\n"
        _uiState.update { it.copy(lyricsText = updated) }
    }

    fun updateArabicPrompt(newPrompt: String) {
        _uiState.update { it.copy(arabicPrompt = newPrompt) }
        recomputeEnhancedTags()
    }

    fun updateEnglishPromptOverride(customEnglish: String) {
        _uiState.update { it.copy(englishPromptPreview = customEnglish) }
    }

    fun updateDuration(seconds: Int) {
        _uiState.update { it.copy(durationSeconds = seconds.coerceIn(30, 240)) }
    }

    fun selectEngineMode(mode: EngineMode) {
        _uiState.update { it.copy(engineMode = mode) }
    }

    fun updateColabUrl(url: String) {
        _uiState.update { it.copy(colabServerUrl = url, healthResult = null) }
        viewModelScope.launch {
            getApplication<Application>().studioDataStore.edit { prefs ->
                prefs[colabUrlPrefKey] = url.trim()
            }
        }
    }

    fun testColabConnection() {
        val url = _uiState.value.colabServerUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingHealth = true, healthResult = null) }
            val result = ColabMusicGenClient.checkHealth(url)
            _uiState.update {
                it.copy(
                    isCheckingHealth = false,
                    healthResult = result,
                    statusMessage = result.statusArabic
                )
            }
        }
    }

    private fun recomputeEnhancedTags() {
        val state = _uiState.value
        val enhanced = ArabicPromptEnhancer.enhance(state.arabicPrompt, state.selectedPreset)
        _uiState.update {
            it.copy(
                englishPromptPreview = enhanced.englishTags,
                detectedMoodTag = enhanced.detectedMoodTag,
                suggestedBpm = enhanced.suggestedBpm
            )
        }
    }

    fun generateMusic() {
        val state = _uiState.value
        if (state.isGenerating) return

        val lyricsToUse = state.lyricsText.ifBlank { state.selectedPreset.sampleLyrics }
        val promptToUse = state.arabicPrompt.ifBlank { state.selectedPreset.sampleArabicPrompt }
        val englishToUse = state.englishPromptPreview.ifBlank { state.selectedPreset.englishTags }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGenerating = true,
                    generationProgressPercent = 8,
                    generationProgressLabel = if (state.engineMode == EngineMode.COLAB_ACESTEP) {
                        "جارٍ الاتصال بمحرك الغناء ACE-Step..."
                    } else {
                        "جارٍ تأليف المقاطع المتعددة وتجهيز WAV و MIDI محلياً..."
                    },
                    statusMessage = null
                )
            }

            val trackId = "alhan_${UUID.randomUUID().toString().take(8)}"
            val timestamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val context = getApplication<Application>()

            val generatedTrack: GeneratedTrack? = if (state.engineMode == EngineMode.COLAB_ACESTEP) {
                val remoteResult = ColabMusicGenClient.generateSongFromServer(
                    context = context,
                    rawBaseUrl = state.colabServerUrl,
                    trackId = trackId,
                    lyrics = lyricsToUse,
                    arabicPrompt = promptToUse,
                    englishTags = englishToUse,
                    preset = state.selectedPreset,
                    durationSeconds = state.durationSeconds,
                    onStageProgress = { stageArabic, pct ->
                        _uiState.update { s ->
                            s.copy(
                                generationProgressLabel = stageArabic,
                                generationProgressPercent = pct.coerceIn(5, 99)
                            )
                        }
                    }
                )
                remoteResult.fold(
                    onSuccess = { out ->
                        GeneratedTrack(
                            id = trackId,
                            titleArabic = "${state.selectedPreset.arabicTitle} • ${state.detectedMoodTag}",
                            lyrics = lyricsToUse,
                            arabicPrompt = promptToUse,
                            englishPrompt = out.englishPromptUsed,
                            preset = state.selectedPreset,
                            durationSeconds = state.durationSeconds,
                            sectionsCount = out.sectionsGenerated,
                            bpm = state.suggestedBpm,
                            engineMode = EngineMode.COLAB_ACESTEP,
                            engineLabel = out.engineLabel,
                            wavFilePath = out.wavFile.absolutePath,
                            midiFilePath = out.midiFile?.absolutePath,
                            mp3FilePath = out.mp3File?.absolutePath,
                            waveformPeaks = out.waveformPeaks,
                            createdAtLabel = timestamp
                        )
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isGenerating = false,
                                generationProgressPercent = 0,
                                statusMessage = err.localizedMessage ?: "تعذر التوليد عبر خادم ACE-Step"
                            )
                        }
                        null
                    }
                )
            } else {
                _uiState.update {
                    it.copy(
                        generationProgressPercent = 45,
                        generationProgressLabel = "جارٍ بناء المقاطع (Verse -> Chorus -> Outro) ودمج الصوت..."
                    )
                }
                val localOut = withContext(Dispatchers.Default) {
                    LocalMusicGenerator.generate(
                        context = context,
                        trackId = trackId,
                        lyrics = lyricsToUse,
                        arabicPrompt = promptToUse,
                        preset = state.selectedPreset,
                        durationSeconds = state.durationSeconds,
                        bpm = state.suggestedBpm
                    )
                }
                GeneratedTrack(
                    id = trackId,
                    titleArabic = "${state.selectedPreset.arabicTitle} • ${state.detectedMoodTag}",
                    lyrics = lyricsToUse,
                    arabicPrompt = promptToUse,
                    englishPrompt = englishToUse,
                    preset = state.selectedPreset,
                    durationSeconds = state.durationSeconds,
                    sectionsCount = localOut.sectionsCount,
                    bpm = localOut.bpm,
                    engineMode = EngineMode.LOCAL_SYNTH,
                    engineLabel = "المحرك المحلي (${localOut.sectionsCount} مقاطع • WAV + MIDI)",
                    wavFilePath = localOut.wavFile.absolutePath,
                    midiFilePath = localOut.midiFile.absolutePath,
                    mp3FilePath = null,
                    waveformPeaks = localOut.waveformPeaks,
                    createdAtLabel = timestamp
                )
            }

            if (generatedTrack != null) {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        generationProgressPercent = 100,
                        currentTrack = generatedTrack,
                        sessionHistory = listOf(generatedTrack) + it.sessionHistory,
                        statusMessage = "تم توليد الأغنية بنجاح (${generatedTrack.durationSeconds} ثانية • ${generatedTrack.sectionsCount} مقاطع)"
                    )
                }
                playerManager.togglePlay(generatedTrack.id, generatedTrack.wavFilePath)
            }
        }
    }

    fun togglePlayTrack(track: GeneratedTrack) {
        _uiState.update { it.copy(currentTrack = track) }
        playerManager.togglePlay(track.id, track.wavFilePath)
    }

    fun seekToFraction(fraction: Float) {
        playerManager.seekToFraction(fraction)
    }

    fun exportWav(track: GeneratedTrack) {
        val result = TrackExporter.saveToDownloadsOrShare(
            context = getApplication(),
            sourcePath = track.wavFilePath,
            displayName = "${track.id}.wav",
            mimeType = "audio/wav"
        )
        _uiState.update {
            it.copy(statusMessage = result.getOrElse { err -> err.localizedMessage ?: "فشل تصدير WAV" })
        }
    }

    fun exportMp3(track: GeneratedTrack) {
        val mp3Path = track.mp3FilePath
        if (mp3Path == null) {
            _uiState.update {
                it.copy(statusMessage = "صيغة MP3 متاحة عند التوليد عبر خادم ACE-Step؛ متاح محلياً WAV و MIDI.")
            }
            return
        }
        val result = TrackExporter.saveToDownloadsOrShare(
            context = getApplication(),
            sourcePath = mp3Path,
            displayName = "${track.id}.mp3",
            mimeType = "audio/mpeg"
        )
        _uiState.update {
            it.copy(statusMessage = result.getOrElse { err -> err.localizedMessage ?: "فشل تصدير MP3" })
        }
    }

    fun exportMidi(track: GeneratedTrack) {
        val midiPath = track.midiFilePath
        if (midiPath == null) {
            _uiState.update { it.copy(statusMessage = "ملف MIDI غير متاح لهذه الأغنية.") }
            return
        }
        val result = TrackExporter.saveToDownloadsOrShare(
            context = getApplication(),
            sourcePath = midiPath,
            displayName = "${track.id}.mid",
            mimeType = "audio/midi"
        )
        _uiState.update {
            it.copy(statusMessage = result.getOrElse { err -> err.localizedMessage ?: "فشل تصدير MIDI" })
        }
    }

    fun shareTrack(track: GeneratedTrack) {
        val ok = TrackExporter.shareTrack(
            context = getApplication(),
            sourcePath = track.wavFilePath,
            mimeType = "audio/wav",
            chooserTitle = "مشاركة الأغنية"
        )
        if (!ok) {
            _uiState.update { it.copy(statusMessage = "تعذر فتح نافذة المشاركة") }
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        playerManager.releasePlayer()
    }
}
