package com.example.network

import android.content.Context
import android.util.Base64
import com.example.audio.LocalMusicGenerator
import com.example.model.PresetCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    val engineLabel: String,
    val sectionsGenerated: Int
)

object ColabMusicGenClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(600, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun normalizeBaseUrl(raw: String): String = raw.trim().trimEnd('/')

    suspend fun checkHealth(rawBaseUrl: String): ServerHealthResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(rawBaseUrl)
        if (baseUrl.isEmpty()) {
            return@withContext ServerHealthResult(false, "يرجى إدخال رابط سيرفر ACE-Step / Colab أولاً.")
        }
        try {
            val request = Request.Builder()
                .url("$baseUrl/health")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext ServerHealthResult(
                        false,
                        "استجاب السيرفر برمز خطأ (${response.code}). تأكد من تشغيل app.py على المنفذ الصحيح."
                    )
                }
                val json = JSONObject(bodyStr)
                val device = json.optString("device", "unknown")
                val engine = json.optString("engine", "ACE-Step-v1-3.5B")
                val modelStatus = json.optString("model_status", "not_loaded")
                val vramTotal = json.optDouble("vram_total_gb", 0.0)

                val statusMsg = when (modelStatus) {
                    "loaded" -> "متصل بنجاح! محرك الغناء ACE-Step محمّل وجاهز."
                    "loading" -> "متصل! يجري الآن تحميل أوزان ACE-Step في الذاكرة..."
                    "cpu_fallback" -> "متصل (وضع المعالج CPU): سيعمل بالمحرك البديل الخفيف لعدم توفر GPU."
                    "error" -> "متصل، لكن حدث خطأ في تحميل ACE-Step — سيعمل الوضع البديل."
                    else -> "متصل بنجاح! سيتم تحميل ACE-Step تلقائياً عند أول أغنية."
                }
                val vramLabel = if (vramTotal > 0.0) " • ${vramTotal}GB VRAM" else ""
                ServerHealthResult(
                    isReachable = true,
                    statusArabic = statusMsg,
                    deviceInfo = "$engine • $device$vramLabel"
                )
            }
        } catch (e: Exception) {
            ServerHealthResult(
                isReachable = false,
                statusArabic = "تعذر الاتصال بالرابط: ${e.localizedMessage ?: "خطأ في الشبكة"}"
            )
        }
    }

    suspend fun generateSongFromServer(
        context: Context,
        rawBaseUrl: String,
        trackId: String,
        lyrics: String,
        arabicPrompt: String,
        englishTags: String,
        preset: PresetCategory,
        durationSeconds: Int,
        onStageProgress: (stageArabic: String, progressPercent: Int) -> Unit
    ): Result<ColabGenerationOutput> = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(rawBaseUrl)
        if (baseUrl.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("رابط السيرفر فارغ. أضف رابط Colab من تبويب محرك Colab."))
        }

        try {
            val payload = JSONObject().apply {
                put("lyrics", lyrics)
                put("tags", englishTags)
                put("arabic_prompt", arabicPrompt)
                put("english_prompt", englishTags)
                put("preset", preset.id)
                put("duration", durationSeconds)
            }.toString()

            onStageProgress("جارٍ إرسال الكلمات واللحن إلى خادم ACE-Step...", 5)

            val startReq = Request.Builder()
                .url("$baseUrl/generate-song/start")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            var jobId = ""
            client.newCall(startReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val startJson = JSONObject(resp.body?.string().orEmpty())
                    jobId = startJson.optString("job_id", "")
                }
            }

            if (jobId.isNotEmpty()) {
                // Poll progress safely for long-form 2-4 minute songs without tunnel timeouts
                val maxAttempts = 450 // Up to 15 minutes
                for (attempt in 0 until maxAttempts) {
                    delay(2000L)
                    val statusReq = Request.Builder()
                        .url("$baseUrl/generate-song/status/$jobId")
                        .get()
                        .build()

                    var statusValue = "running"
                    client.newCall(statusReq).execute().use { sResp ->
                        if (sResp.isSuccessful) {
                            val sJson = JSONObject(sResp.body?.string().orEmpty())
                            statusValue = sJson.optString("status", "running")
                            val stageAr = sJson.optString("stage_arabic", "جارٍ توليد مقاطع الأغنية...")
                            val pct = sJson.optInt("progress_percent", 15)
                            onStageProgress(stageAr, pct)
                            if (statusValue == "failed") {
                                val err = sJson.optString("error", "فشل توليد الأغنية على الخادم")
                                return@withContext Result.failure(IllegalStateException(err))
                            }
                        }
                    }

                    if (statusValue == "completed") {
                        onStageProgress("جارٍ تنزيل الأغنية النهائية إلى جهازك...", 97)
                        val resultReq = Request.Builder()
                            .url("$baseUrl/generate-song/result/$jobId")
                            .get()
                            .build()
                        client.newCall(resultReq).execute().use { rResp ->
                            val rBody = rResp.body?.string().orEmpty()
                            if (!rResp.isSuccessful) {
                                return@withContext Result.failure(
                                    IllegalStateException("فشل استلام النتيجة (${rResp.code})")
                                )
                            }
                            return@withContext parseSongPayload(
                                context = context,
                                baseUrl = baseUrl,
                                trackId = trackId,
                                json = JSONObject(rBody),
                                fallbackEnglish = englishTags
                            )
                        }
                    }
                }
                return@withContext Result.failure(IllegalStateException("انتهت مهلة الانتظار لتوليد الأغنية الطويلة."))
            }

            // Fallback to direct synchronous /generate-song if /start is unavailable
            onStageProgress("جارٍ توليد الأغنية عبر الاتصال المباشر...", 30)
            val syncReq = Request.Builder()
                .url("$baseUrl/generate-song")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(syncReq).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("فشل التوليد من السيرفر (${response.code}): ${bodyStr.take(120)}")
                    )
                }
                return@withContext parseSongPayload(
                    context = context,
                    baseUrl = baseUrl,
                    trackId = trackId,
                    json = JSONObject(bodyStr),
                    fallbackEnglish = englishTags
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseSongPayload(
        context: Context,
        baseUrl: String,
        trackId: String,
        json: JSONObject,
        fallbackEnglish: String
    ): Result<ColabGenerationOutput> {
        val tracksDir = File(context.filesDir, "tracks").apply { mkdirs() }
        val wavFile = File(tracksDir, "${trackId}.wav")

        val wavB64 = json.optString("wav_base64", "")
        if (wavB64.isNotEmpty()) {
            FileOutputStream(wavFile).use { it.write(Base64.decode(wavB64, Base64.DEFAULT)) }
        } else {
            val wavUrl = json.optString("download_wav_url", "")
            if (wavUrl.isEmpty()) {
                return Result.failure(IllegalStateException("السيرفر لم يُرجع ملف WAV صالحاً."))
            }
            downloadBinaryToFile("$baseUrl$wavUrl", wavFile)
        }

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
        val usedPrompt = json.optString("english_prompt", fallbackEnglish)
        val engineLabel = json.optString("engine_label", "ACE-Step v1-3.5B (Colab)")
        val sectionsCount = json.optInt("sections_generated", 1)

        return Result.success(
            ColabGenerationOutput(
                wavFile = wavFile,
                mp3File = mp3File,
                midiFile = midiFile,
                englishPromptUsed = usedPrompt,
                waveformPeaks = peaks,
                engineLabel = engineLabel,
                sectionsGenerated = sectionsCount
            )
        )
    }

    private fun downloadBinaryToFile(url: String, dest: File) {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("فشل تنزيل الصوت (${resp.code})")
            resp.body?.byteStream()?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
        }
    }
}
