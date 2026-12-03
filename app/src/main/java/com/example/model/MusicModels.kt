package com.example.model

enum class PresetCategory(
    val id: String,
    val arabicTitle: String,
    val arabicSubtitle: String,
    val sampleArabicPrompt: String,
    val englishTags: String,
    val defaultBpm: Int,
    val rootMidiNote: Int,
    val scaleIntervals: List<Int>,
    val gmProgram: Int
) {
    ORIENTAL_OUD(
        id = "oriental_oud",
        arabicTitle = "عود شرقي",
        arabicSubtitle = "مقام حجاز وأجواء أصيلة",
        sampleArabicPrompt = "موسيقى عود شرقي أصيل على مقام الحجاز مع إيقاع رق وطبلة هادئة وأجواء ليلية دافئة",
        englishTags = "Traditional Arabic Oud solo, expressive Hijaz maqam melody, warm acoustic wood resonance, soft riq and darbuka percussion, nocturnal Middle Eastern ambience, studio quality",
        defaultBpm = 84,
        rootMidiNote = 50, // D3
        scaleIntervals = listOf(0, 1, 4, 5, 7, 8, 10, 12), // Hijaz maqam
        gmProgram = 24 // Acoustic Guitar / Oud-like plucked
    ),
    LOFI_CHILL(
        id = "lofi_chill",
        arabicTitle = "لو فاي هادئ",
        arabicSubtitle = "موسيقى دراسة واسترخاء",
        sampleArabicPrompt = "موسيقى لو فاي هادئة للدراسة مع بيانو كهربائي دافئ وصوت أسطوانة فينيل ناعم وإيقاع بطيء",
        englishTags = "Chill Lo-Fi hip hop beat, warm dusty Rhodes electric piano chords, subtle vinyl crackle, mellow boom bap drums, relaxing study vibe, tape saturation",
        defaultBpm = 76,
        rootMidiNote = 60, // C4
        scaleIntervals = listOf(0, 3, 5, 7, 10, 12), // Minor pentatonic
        gmProgram = 4 // Electric Piano
    ),
    EPIC_CINEMATIC(
        id = "epic_cinematic",
        arabicTitle = "ملحمي سينمائي",
        arabicSubtitle = "أوركسترا درامية ومشاهد حماسية",
        sampleArabicPrompt = "موسيقى أوركسترالية ملحمية حماسية مع وتريات عميقة ونحاسيات قوية وطبول تايكو سينمائية",
        englishTags = "Epic cinematic orchestral soundtrack, soaring dramatic strings, deep brass horns, thundering taiko drums, heroic emotional crescendo, Hans Zimmer inspired",
        defaultBpm = 110,
        rootMidiNote = 48, // C3
        scaleIntervals = listOf(0, 2, 3, 5, 7, 8, 10, 12), // Natural Minor
        gmProgram = 48 // String Ensemble
    ),
    SYNTHWAVE(
        id = "synthwave",
        arabicTitle = "سينثويف ريترو",
        arabicSubtitle = "إيقاع ثمانينات نيون وإلكتروني",
        sampleArabicPrompt = "موسيقى سينثويف إلكترونية بطابع الثمانينات مع سينثسايزر تماثلي نابض وباص إلكتروني قوي",
        englishTags = "80s retro synthwave, analog Juno synthesizer arpeggios, driving synth bassline, gated reverb snare drums, neon night drive atmosphere, lush pads",
        defaultBpm = 118,
        rootMidiNote = 57, // A3
        scaleIntervals = listOf(0, 2, 3, 5, 7, 9, 10, 12), // Dorian
        gmProgram = 81 // Lead Sawtooth
    ),
    ACOUSTIC(
        id = "acoustic",
        arabicTitle = "أكوستيك دافئ",
        arabicSubtitle = "جيتار خشبي وهادئ",
        sampleArabicPrompt = "مقطوعة جيتار أكوستيك هادئة ودافئة مع عزف أصابع ناعم وخلفية صوتية مريحة",
        englishTags = "Warm fingerpicked acoustic guitar melody, gentle folk chords, intimate studio room reverb, soft ambient pad, peaceful morning mood",
        defaultBpm = 92,
        rootMidiNote = 55, // G3
        scaleIntervals = listOf(0, 2, 4, 7, 9, 12), // Major Pentatonic
        gmProgram = 25 // Steel Acoustic Guitar
    )
}

enum class EngineMode(val arabicLabel: String, val shortTag: String) {
    LOCAL_SYNTH(
        arabicLabel = "المحرك المحلي الفوري",
        shortTag = "تأليف فوري (WAV + MIDI)"
    ),
    COLAB_MUSICGEN(
        arabicLabel = "محرك MusicGen (Colab T4)",
        shortTag = "facebook/musicgen-small"
    )
}

data class GeneratedTrack(
    val id: String,
    val titleArabic: String,
    val arabicPrompt: String,
    val englishPrompt: String,
    val preset: PresetCategory,
    val durationSeconds: Int,
    val bpm: Int,
    val engineMode: EngineMode,
    val engineLabel: String,
    val wavFilePath: String,
    val midiFilePath: String?,
    val mp3FilePath: String?,
    val waveformPeaks: List<Float>,
    val createdAtLabel: String
)
