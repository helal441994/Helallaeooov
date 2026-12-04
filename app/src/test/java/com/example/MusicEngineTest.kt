package com.example

import com.example.audio.ArabicPromptEnhancer
import com.example.audio.LocalMusicGenerator
import com.example.model.PresetCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MusicEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun enhancerTranslatesArabicVocalAndOudPromptToEnglishTags() {
        val result = ArabicPromptEnhancer.enhance(
            arabicPrompt = "أغنية عود شرقي بصوت رجالي عاطفي وإيقاع بطيء",
            preset = PresetCategory.EMOTIONAL_MALE_OUD
        )
        assertTrue(result.englishTags.contains("male", ignoreCase = true))
        assertTrue(result.englishTags.contains("Arabic Oud", ignoreCase = true))
        assertTrue(result.suggestedBpm < PresetCategory.EMOTIONAL_MALE_OUD.defaultBpm)
    }

    @Test
    fun localGeneratorProducesMultiSectionLongFormWavAndMidi() {
        val outputDir = tempFolder.newFolder("tracks")
        val output = LocalMusicGenerator.generateToDir(
            tracksDir = outputDir,
            trackId = "test_long_song",
            lyrics = PresetCategory.CLEAR_FEMALE_POP.sampleLyrics,
            arabicPrompt = PresetCategory.CLEAR_FEMALE_POP.sampleArabicPrompt,
            preset = PresetCategory.CLEAR_FEMALE_POP,
            durationSeconds = 120,
            bpm = 96
        )

        assertEquals(3, output.sectionsCount)
        assertTrue(output.wavFile.exists())
        assertTrue(output.wavFile.length() > 1_000_000)
        val wavHeader = output.wavFile.readBytes().take(4).toByteArray().toString(Charsets.US_ASCII)
        assertEquals("RIFF", wavHeader)

        assertTrue(output.midiFile.exists())
        val midiHeader = output.midiFile.readBytes().take(4).toByteArray().toString(Charsets.US_ASCII)
        assertEquals("MThd", midiHeader)

        assertEquals(64, output.waveformPeaks.size)
    }
}
