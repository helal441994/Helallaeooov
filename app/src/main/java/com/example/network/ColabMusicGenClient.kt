package com.example.network

import android.content.Context
import android.util.Base64
import com.example.audio.LocalMusicGenerator
import com.example.model.PresetCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class ServerHealthResult(
    val isReachable: Boolean,
    val statusArabic: String,
    val deviceInfo: String = ""
)

data class ColabGenerationOutput(
    val wavFile: File,
    val mp3File: File?,
    val midiFile: File?,
    val englishPromptUsed: String,
    val waveformPeaks: List<Float>,
    val engineLabel: String
)

object ColabMusicGenClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun normalizeBaseUrl(raw: String): String {
        return raw.trim().trimEnd('/')
    }

    suspend fun checkHealth(rawBaseUrl: String): ServerHealthResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(rawBaseUrl)
        if (baseUrl.isEmpty()) {
            return@withContext ServerHealthResult(false, "يرجى إدخال رابط سيرفر Colab أو الخادم المحلي أولاً.")
        }
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/health")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext ServerHealthResult(
                        false,
                        "استجاب السيرفر برمز خطأ (${response.code}). تأكد من تشغيل app.py مع FastAPI API."
                    )
                }
                val json = JSONObject(bodyStr)
                val device = json.optString("device", "unknown")
                val mode = json.optString("engine", "musicgen-small")
                ServerHealthResult(
                    isReachable = true,
                    statusArabic = "متصل بنجاح! المحرك جاهز للتوليد.",
                    deviceInfo = "$mode • $device"
                )
            }
        } catch (e: Exception) {
            ServerHealthResult(
                isReachable = false,
                statusArabic = "تعذر الاتصال بالرابط: ${e.localizedMessage ?: "خطأ في الشبكة"}"
            )
        }
    }

    suspend fun generateFromServer(
        context: Context,
        rawBaseUrl: String,
        trackId: String,
        arabicPrompt: String,
        englishPrompt: String,
        preset: PresetCategory,
        durationSeconds: Int
    ): Result<ColabGenerationOutput> = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(rawBaseUrl)
        if (baseUrl.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("رابط السيرفر فارغ. أضف رابط Colab أو استخدم المحرك المحلي."))
        }

        try {
            val payload = JSONObject().apply {
                put("arabic_prompt", arabicPrompt)
                put("english_prompt", englishPrompt)
                put("preset", preset.id)
                put("duration", durationSeconds)
            }.toString()

            val request = Request.Builder()
                .url("$baseUrl/api/generate")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("فشل التوليد من السيرفر (${response.code}): ${bodyStr.take(120)}")
                    )
                }

                val json = JSONObject(bodyStr)
                val tracksDir = File(context.filesDir, "tracks").apply { mkdirs() }

                val wavB64 = json.optString("wav_base64", "")
                if (wavB64.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("السيرفر لم يُرجع ملف WAV صالحاً."))
                }

                val wavFile = File(tracksDir, "${trackId}.wav")
                FileOutputStream(wavFile).use { it.write(Base64.decode(wavB64, Base64.DEFAULT)) }

                val mp3B64 = json.optString("mp3_base64", "")
                val mp3File = if (mp3B64.isNotEmpty()) {
                    File(tracksDir, "${trackId}.mp3").also { f ->
                        FileOutputStream(f).use { it.write(Base64.decode(mp3B64, Base64.DEFAULT)) }
                    }
                } else null

                val midiB64 = json.optString("midi_base64", "")
                val midiFile = if (midiB64.isNotEmpty()) {
                    File(tracksDir, "${trackId}.mid").also { f ->
                        FileOutputStream(f).use { it.write(Base64.decode(midiB64, Base64.DEFAULT)) }
                    }
                } else null

                val peaks = LocalMusicGenerator.extractWaveformPeaksFromWav(wavFile, 64)
                val usedPrompt = json.optString("english_prompt", englishPrompt)
                val engineLabel = json.optString("engine_label", "MusicGen-Small (Colab)")

                Result.success(
                    ColabGenerationOutput(
                        wavFile = wavFile,
                        mp3File = mp3File,
                        midiFile = midiFile,
                        englishPromptUsed = usedPrompt,
                        waveformPeaks = peaks,
                        engineLabel = engineLabel
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
