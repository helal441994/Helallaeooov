package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.PlaybackState
import com.example.model.EngineMode
import com.example.model.GeneratedTrack
import com.example.model.PresetCategory
import com.example.ui.StudioUiState
import com.example.ui.components.EngineModeSelector
import com.example.ui.components.LongFormDurationCard
import com.example.ui.components.StudioHeroBanner
import com.example.ui.components.TrackPlayerCard
import com.example.ui.components.VocalPresetSection

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioScreen(
    uiState: StudioUiState,
    playbackState: PlaybackState,
    onSelectPreset: (PresetCategory) -> Unit,
    onUpdateLyrics: (String) -> Unit,
    onAppendStructureTag: (String) -> Unit,
    onUpdateArabicPrompt: (String) -> Unit,
    onUpdateEnglishPrompt: (String) -> Unit,
    onUpdateDuration: (Int) -> Unit,
    onSelectEngineMode: (EngineMode) -> Unit,
    onOpenColabSetup: () -> Unit,
    onGenerateClick: () -> Unit,
    onTogglePlay: (GeneratedTrack) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onExportWav: (GeneratedTrack) -> Unit,
    onExportMidi: (GeneratedTrack) -> Unit,
    onExportMp3: (GeneratedTrack) -> Unit,
    onShareTrack: (GeneratedTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    var showEnglishEditor by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Hero Banner
            StudioHeroBanner()

            // 2. Engine Selector (ACE-Step Colab T4 vs Local Instant Synth)
            EngineModeSelector(
                selectedMode = uiState.engineMode,
                hasColabUrl = uiState.colabServerUrl.isNotBlank(),
                onSelectMode = onSelectEngineMode,
                onOpenColabSetup = onOpenColabSetup
            )

            if (uiState.engineMode == EngineMode.LOCAL_SYNTH) {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "ملاحظة: المحرك المحلي يولّد موسيقى آلية فقط (بدون غناء بشري)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "لتوليد صوت غناء بشري يغني الكلمات، اختر محرك ACE-Step (Colab T4) وأضف رابط السيرفر المجاني.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                onSelectEngineMode(EngineMode.COLAB_ACESTEP)
                                onOpenColabSetup()
                            },
                            modifier = Modifier.testTag("switch_to_colab_vocal_button")
                        ) {
                            Text("إعداد محرك الغناء المجاني (Google Colab)")
                        }
                    }
                }
            }

            // 3. Vocal & Style Presets
            VocalPresetSection(
                selectedPreset = uiState.selectedPreset,
                onSelectPreset = onSelectPreset
            )

            // 4. Dedicated Lyrics Input Card (كلمات الأغنية)
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lyrics,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.lyrics_label),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf("[Verse 1]", "[Chorus]", "[Verse 2]", "[Bridge]", "[Outro]").forEach { tag ->
                            AssistChip(
                                onClick = { onAppendStructureTag(tag) },
                                modifier = Modifier.testTag("insert_tag_${tag.trim('[', ']')}"),
                                label = { Text(tag, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = uiState.lyricsText,
                        onValueChange = onUpdateLyrics,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lyrics_input"),
                        minLines = 5,
                        maxLines = 9,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.lyrics_placeholder),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        shape = MaterialTheme.shapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    )
                }
            }

            // 5. Style & Vocal Description Card + Smart English Tag Enhancer
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.prompt_label),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "${uiState.suggestedBpm} BPM",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = uiState.arabicPrompt,
                        onValueChange = onUpdateArabicPrompt,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("arabic_prompt_input"),
                        minLines = 2,
                        maxLines = 4,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.prompt_placeholder),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        shape = MaterialTheme.shapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.enhanced_tags_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }

                        TextButton(
                            onClick = { showEnglishEditor = !showEnglishEditor },
                            modifier = Modifier.testTag("toggle_english_tags_button")
                        ) {
                            Text(if (showEnglishEditor) "إخفاء التعديل" else "تعديل الوسوم")
                        }
                    }

                    if (showEnglishEditor) {
                        OutlinedTextField(
                            value = uiState.englishPromptPreview,
                            onValueChange = onUpdateEnglishPrompt,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("english_prompt_override_input"),
                            minLines = 2,
                            maxLines = 4,
                            textStyle = MaterialTheme.typography.labelSmall,
                            shape = MaterialTheme.shapes.small
                        )
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Text(
                                text = uiState.englishPromptPreview,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 6. Long-Form Duration Presets & Slider (120s - 240s)
            LongFormDurationCard(
                durationSeconds = uiState.durationSeconds,
                onUpdateDuration = onUpdateDuration
            )

            // 7. Live Stage Progress Card during Long-Form Song Generation
            AnimatedVisibility(visible = uiState.isGenerating) {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = uiState.generationProgressLabel.ifBlank {
                                    stringResource(R.string.generating_status)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${uiState.generationProgressPercent}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (uiState.generationProgressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = MaterialTheme.colorScheme.secondary,
                            trackColor = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }

            // 8. Generate Song CTA
            Button(
                onClick = onGenerateClick,
                enabled = !uiState.isGenerating,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("generate_music_button"),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (uiState.isGenerating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.generating_status),
                        style = MaterialTheme.typography.titleMedium
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.generate_button),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            // 9. Active Track Player
            AnimatedVisibility(visible = uiState.currentTrack != null) {
                uiState.currentTrack?.let { track ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "الأغنية الكاملة جاهزة للاستماع والتنزيل",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TrackPlayerCard(
                            track = track,
                            playbackState = playbackState,
                            onTogglePlay = { onTogglePlay(track) },
                            onSeekFraction = onSeekFraction,
                            onExportWav = { onExportWav(track) },
                            onExportMidi = { onExportMidi(track) },
                            onExportMp3 = { onExportMp3(track) },
                            onShare = { onShareTrack(track) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
