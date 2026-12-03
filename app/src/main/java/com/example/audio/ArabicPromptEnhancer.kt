package com.example.audio

import com.example.model.PresetCategory

data class EnhancedPromptResult(
    val englishTags: String,
    val suggestedBpm: Int,
    val detectedMoodTag: String
)

object ArabicPromptEnhancer {

    private val keywordMap: List<Pair<String, String>> = listOf(
        // Instruments
        "عود" to "authentic Arabic Oud solo",
        "ناي" to "breathy Ney flute",
        "قانون" to "shimmering Qanun zither",
        "كمان" to "expressive solo violin",
        "وتريات" to "lush orchestral string section",
        "بيانو كهربائي" to "warm Rhodes electric piano",
        "بيانو" to "warm acoustic grand piano",
        "جيتار" to "fingerpicked acoustic guitar",
        "طبلة" to "darbuka hand percussion",
        "رق" to "traditional riq tambourine",
        "طبول" to "deep cinematic drums",
        "إيقاع" to "groovy rhythmic beat",
        "ايقاع" to "groovy rhythmic beat",
        "سينث" to "analog Juno synthesizer",
        "باص" to "warm deep bassline",
        "أوركسترا" to "full symphonic orchestra",
        "اوركسترا" to "full symphonic orchestra",
        "نحاسيات" to "dramatic brass horns",

        // Moods & Atmospheres
        "حزين" to "melancholic emotional minor key",
        "شجن" to "nostalgic soulful yearning",
        "هادئ" to "calm peaceful ambient",
        "مريح" to "relaxing soothing atmosphere",
        "استرخاء" to "deep relaxation chillout",
        "دراسة" to "focused study background",
        "نوم" to "gentle dreamy lullaby",
        "حماسي" to "energetic uplifting driving",
        "ملحمي" to "epic heroic dramatic",
        "سعيد" to "bright joyful uplifting",
        "مبهج" to "cheerful sunny groove",
        "رومانسي" to "romantic tender intimate",
        "غامض" to "mysterious dark atmospheric",
        "ليلي" to "nocturnal midnight mood",
        "ليلية" to "nocturnal midnight mood",
        "دافئ" to "warm analog saturation",
        "مطر" to "soft rain ambience",
        "صحراء" to "desert mirage soundscape",
        "فينيل" to "subtle lo-fi vinyl crackle",

        // Genres & Scales
        "شرقي" to "Middle Eastern Arabic maqam",
        "حجاز" to "Hijaz maqam microtonal flavor",
        "نهاوند" to "Nahawand maqam",
        "تراثي" to "traditional heritage acoustic",
        "لو فاي" to "lo-fi hip hop chill beat",
        "سينمائي" to "cinematic film score",
        "سينثويف" to "80s retro synthwave",
        "إلكتروني" to "modern electronic production",
        "الكتروني" to "modern electronic production",
        "أكوستيك" to "unplugged acoustic studio",
        "اكوستيك" to "unplugged acoustic studio",
        "جاز" to "smooth jazz chords",
        "نيون" to "retro neon night drive",

        // Tempos
        "بطيء" to "slow laid-back tempo",
        "بطيئة" to "slow laid-back tempo",
        "متوسط" to "moderate groove tempo",
        "سريع" to "fast energetic tempo",
        "سريعة" to "fast energetic tempo"
    )

    fun enhance(arabicPrompt: String, preset: PresetCategory): EnhancedPromptResult {
        val cleaned = arabicPrompt.trim()
        if (cleaned.isEmpty()) {
            return EnhancedPromptResult(
                englishTags = preset.englishTags,
                suggestedBpm = preset.defaultBpm,
                detectedMoodTag = preset.arabicTitle
            )
        }

        val matchedTags = mutableListOf<String>()
        for ((arabicKey, englishTag) in keywordMap) {
            if (cleaned.contains(arabicKey)) {
                matchedTags.add(englishTag)
            }
        }

        val bpm = when {
            cleaned.contains("بطي") -> (preset.defaultBpm - 16).coerceIn(60, 145)
            cleaned.contains("سريع") || cleaned.contains("حماس") ->
                (preset.defaultBpm + 18).coerceIn(65, 145)
            else -> preset.defaultBpm
        }

        val moodSummary = when {
            cleaned.contains("حزين") || cleaned.contains("شجن") -> "حزين وشجي"
            cleaned.contains("ملحمي") || cleaned.contains("حماس") -> "ملحمي حماسي"
            cleaned.contains("هادئ") || cleaned.contains("استرخاء") -> "هادئ ومريح"
            cleaned.contains("سعيد") || cleaned.contains("مبهج") -> "مبهج ونشيط"
            else -> preset.arabicTitle
        }

        val combinedEnglish = buildString {
            if (matchedTags.isNotEmpty()) {
                append(matchedTags.distinct().joinToString(", "))
                append(", ")
            }
            append(preset.englishTags)
            append(", $bpm BPM, high fidelity studio mix")
        }

        return EnhancedPromptResult(
            englishTags = combinedEnglish,
            suggestedBpm = bpm,
            detectedMoodTag = moodSummary
        )
    }
}
