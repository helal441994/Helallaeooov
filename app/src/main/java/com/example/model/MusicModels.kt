package com.example.model

enum class PresetCategory(
    val id: String,
    val arabicTitle: String,
    val arabicSubtitle: String,
    val sampleArabicPrompt: String,
    val sampleLyrics: String,
    val englishTags: String,
    val defaultBpm: Int,
    val rootMidiNote: Int,
    val scaleIntervals: List<Int>,
    val gmProgram: Int
) {
    EMOTIONAL_MALE_OUD(
        id = "emotional_male_oud",
        arabicTitle = "صوت رجالي عاطفي",
        arabicSubtitle = "غناء دافئ مع عود ووتريات",
        sampleArabicPrompt = "أغنية عربية عاطفية بصوت غنائي رجالي دافئ مع عود شرقي ووتريات هادئة وإيقاع عصري",
        sampleLyrics = "[Verse 1]\nفي سكون الليل ناديت القمر\nعن حكايات الهوى وطول السهر\n[Chorus]\nيا نغم عمري ويا لحن الحنين\nفي عيونك تبتدي كل السنين\n[Verse 2]\nكل نجمة في سماك تروي الغرام\nوالأماني في لقانا ما تنام\n[Outro]\nدمت لي لحناً يضيء كل الدروب",
        englishTags = "emotional male vocal, warm expressive Arabic singing, authentic Oud and modern pop percussion, lush cinematic strings, studio master",
        defaultBpm = 86,
        rootMidiNote = 50,
        scaleIntervals = listOf(0, 1, 4, 5, 7, 8, 10, 12),
        gmProgram = 24
    ),
    CLEAR_FEMALE_POP(
        id = "clear_female_pop",
        arabicTitle = "صوت نسائي نقي",
        arabicSubtitle = "بوب عربي حديث وبيانو",
        sampleArabicPrompt = "أغنية بوب حديث بصوت غنائي نسائي نقي وحساس مع بيانو وإيقاع ناعم",
        sampleLyrics = "[Verse 1]\nأشرقت شمس الصباح على المدى\nوالأمل في صوتنا صار الصدى\n[Chorus]\nغنِّ معي للفرح طول الطريق\nكل حلمٍ بالوفا يلقى بريق\n[Bridge]\nنحلق في سماء من نور ونغم\nنرسم البسمة على وجه الحلم",
        englishTags = "clear female vocal, soulful melodic singing, Arabic pop ballad, warm grand piano, soft electronic beat, crisp studio mix",
        defaultBpm = 96,
        rootMidiNote = 57,
        scaleIntervals = listOf(0, 2, 3, 5, 7, 8, 10, 12),
        gmProgram = 0
    ),
    OUD_MODERN_GROOVE(
        id = "oud_modern_groove",
        arabicTitle = "عود وإيقاع حديث",
        arabicSubtitle = "طرب عصري وإيقاع شرقي",
        sampleArabicPrompt = "أغنية طرب عصري بعود شرقي وإيقاع حديث مع غناء متناغم وباص عميق",
        sampleLyrics = "[Verse 1]\nعلى أوتار العود سافرنا سوا\nنرسم الأنغام في قلب الهوا\n[Chorus]\nدقّ الإيقاع وعلّى الصوت\nأجمل لحظة عمر ما تفوت\n[Verse 2]\nليلة تجمعنا على لحن الأصيل\nوالفرح يملى المكان بكل جيل",
        englishTags = "modern Arabic tarab fusion, expressive vocals, virtuoso Oud riff, modern deep bass, crisp darbuka and electronic groove, high fidelity",
        defaultBpm = 104,
        rootMidiNote = 52,
        scaleIntervals = listOf(0, 1, 4, 5, 7, 8, 10, 12),
        gmProgram = 25
    ),
    LOFI_CHILL_VOCAL(
        id = "lofi_chill_vocal",
        arabicTitle = "هادئ / Lo-Fi",
        arabicSubtitle = "غناء ناعم وبيانو كهربائي",
        sampleArabicPrompt = "أغنية لو فاي هادئة للدراسة والاسترخاء بصوت ناعم وبيانو كهربائي دافئ",
        sampleLyrics = "[Verse 1]\nقطرات المطر على زجاج المساء\nوهدوء يملأ الكون والفضاء\n[Chorus]\nنغمٌ بطيء يريح البال\nفي ليالي الصمت والخيال",
        englishTags = "chill lo-fi hip hop song, soft dreamy vocal, warm dusty Rhodes electric piano, subtle vinyl crackle, mellow boom bap drums",
        defaultBpm = 76,
        rootMidiNote = 60,
        scaleIntervals = listOf(0, 3, 5, 7, 10, 12),
        gmProgram = 4
    ),
    ENERGETIC_ANTHEM(
        id = "energetic_anthem",
        arabicTitle = "حماسي / هيب هوب",
        arabicSubtitle = "إيقاع قوي ووتريات ملحمية",
        sampleArabicPrompt = "أغنية حماسية قوية بصوت جهوري وإيقاع هيب هوب ووتريات ملحمية سريعة",
        sampleLyrics = "[Verse 1]\nخطوة للأمام ما نعرف التراجع\nكل صعب قدامنا اليوم يتواضع\n[Chorus]\nارفع الراية وكمّل المسير\nفي سماء المجد حلمنا كبير\n[Bridge]\nعزم وإرادة ما تلين أبداً\nنكتب النجاح في كل مدى",
        englishTags = "energetic anthem, powerful vocal performance, driving hip-hop drums, cinematic orchestral strings, deep 808 bass",
        defaultBpm = 122,
        rootMidiNote = 48,
        scaleIntervals = listOf(0, 2, 3, 5, 7, 8, 10, 12),
        gmProgram = 81
    )
}

enum class EngineMode(val arabicLabel: String, val shortTag: String) {
    LOCAL_SYNTH(
        arabicLabel = "المحرك المحلي الفوري",
        shortTag = "لحن + صوت تشكيلي + MIDI"
    ),
    COLAB_ACESTEP(
        arabicLabel = "محرك ACE-Step (Colab T4)",
        shortTag = "غناء كامل + كلمات (2–4 دقائق)"
    )
}

data class GeneratedTrack(
    val id: String,
    val titleArabic: String,
    val lyrics: String,
    val arabicPrompt: String,
    val englishPrompt: String,
    val preset: PresetCategory,
    val durationSeconds: Int,
    val sectionsCount: Int,
    val bpm: Int,
    val engineMode: EngineMode,
    val engineLabel: String,
    val wavFilePath: String,
    val midiFilePath: String?,
    val mp3FilePath: String?,
    val waveformPeaks: List<Float>,
    val createdAtLabel: String
)
