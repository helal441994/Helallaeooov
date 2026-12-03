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
    fun enhancerTranslatesArabicOudPromptToEnglishTags() {
        val result = ArabicPromptEnhancer.enhance(
            arabicPrompt = "موسيقى عود شرقي حزينة مع طبلة وإيقاع بطيء",
            preset = PresetCategory.ORIENTAL_OUD
        )
        assertTrue(result.englishTags.contains("Arabic Oud", ignoreCase = true))
        assertTrue(result.englishTags.contains("melancholic", ignoreCase = true))
        assertTrue(result.suggestedBpm < PresetCategory.ORIENTAL_OUD.defaultBpm)
    }

    @Test
    fun localGeneratorProducesValidWavAndMidiFiles() {
        val outputDir = tempFolder.newFolder("tracks")
        val output = LocalMusicGenerator.generateToDir(
            tracksDir = outputDir,
            trackId = "test_track_1",
            arabicPrompt = PresetCategory.LOFI_CHILL.sampleArabicPrompt,
            preset = PresetCategory.LOFI_CHILL,
            durationSeconds = 5,
            bpm = 76
        )

        assertTrue(output.wavFile.exists())
        assertTrue(output.wavFile.length() > 44)
        val wavHeader = output.wavFile.readBytes().take(4).toByteArray().toString(Charsets.US_ASCII)
        assertEquals("RIFF", wavHeader)

        assertTrue(output.midiFile.exists())
        assertTrue(output.midiFile.length() > 14)
        val midiHeader = output.midiFile.readBytes().take(4).toByteArray().toString(Charsets.US_ASCII)
        assertEquals("MThd", midiHeader)

        assertEquals(64, output.waveformPeaks.size)
    }
}
