package com.example.audio

import com.example.model.PresetCategory

data class EnhancedPromptResult(
    val englishTags: String,
    val suggestedBpm: Int,
    val detectedMoodTag: String
)

object ArabicPromptEnhancer {

    private val keywordMap: List<Pair<String, String>> = listOf(
        // Vocal Styles
        "صوت رجالي" to "male lead vocal",
        "رجالي" to "male lead vocal",
        "صوت نسائي" to "female lead vocal",
        "نسائي" to "female lead vocal",
        "عاطفي" to "emotional heartfelt singing",
        "نقي" to "clear crisp vocal tone",
        "جهوري" to "powerful anthem vocals",
        "غنائي" to "melodic singing vocals",
        "كورال" to "rich backing choir harmonies",

        // Instruments
        "عود" to "authentic Arabic Oud",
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
        "إيقاع" to "modern rhythmic beat",
        "ايقاع" to "modern rhythmic beat",
        "سينث" to "analog Juno synthesizer",
        "باص" to "warm deep bassline",
        "أوركسترا" to "full symphonic orchestra",

        // Genres & Moods
        "بوب" to "modern Arabic pop",
        "هيب هوب" to "hip-hop beat 808 bass",
        "راب" to "rhythmic rap vocal flow",
        "طرب" to "traditional Arabic tarab",
        "حزين" to "melancholic minor key",
        "هادئ" to "calm peaceful ambient",
        "استرخاء" to "relaxing chillout atmosphere",
        "حماسي" to "energetic uplifting driving",
        "ملحمي" to "epic heroic dramatic",
        "رومانسي" to "romantic tender intimate",
        "ليلي" to "nocturnal midnight mood",
        "دافئ" to "warm analog saturation",
        "شرقي" to "Middle Eastern Arabic maqam",
        "حجاز" to "Hijaz maqam",
        "لو فاي" to "lo-fi hip hop chill beat",
        "سينمائي" to "cinematic film score",
        "سينثويف" to "80s retro synthwave",
        "أكوستيك" to "unplugged acoustic studio",

        // Tempos
        "بطيء" to "slow laid-back tempo",
        "بطيئة" to "slow laid-back tempo",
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
            cleaned.contains("بطي") -> (preset.defaultBpm - 14).coerceIn(60, 145)
            cleaned.contains("سريع") || cleaned.contains("حماس") ->
                (preset.defaultBpm + 14).coerceIn(65, 145)
            else -> preset.defaultBpm
        }

        val moodSummary = when {
            cleaned.contains("نسائي") -> "صوت نسائي"
            cleaned.contains("رجالي") -> "صوت رجالي"
            cleaned.contains("حزين") -> "حزين وشجي"
            cleaned.contains("حماس") || cleaned.contains("هيب هوب") -> "حماسي قوي"
            cleaned.contains("هادئ") || cleaned.contains("لو فاي") -> "هادئ ومريح"
            else -> preset.arabicTitle
        }

        val combinedEnglish = buildString {
            if (matchedTags.isNotEmpty()) {
                append(matchedTags.distinct().joinToString(", "))
                append(", ")
            }
            append(preset.englishTags)
            append(", $bpm BPM, high fidelity")
        }

        return EnhancedPromptResult(
            englishTags = combinedEnglish,
            suggestedBpm = bpm,
            detectedMoodTag = moodSummary
        )
    }
}
