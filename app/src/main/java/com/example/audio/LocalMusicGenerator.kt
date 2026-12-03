package com.example.audio

import android.content.Context
import com.example.model.PresetCategory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

data class LocalGenerationOutput(
    val wavFile: File,
    val midiFile: File,
    val waveformPeaks: List<Float>,
    val bpm: Int
)

object LocalMusicGenerator {

    private const val SAMPLE_RATE = 22050

    fun generate(
        context: Context,
        trackId: String,
        arabicPrompt: String,
        preset: PresetCategory,
        durationSeconds: Int,
        bpm: Int
    ): LocalGenerationOutput {
        val tracksDir = File(context.filesDir, "tracks").apply { mkdirs() }
        return generateToDir(
            tracksDir = tracksDir,
            trackId = trackId,
            arabicPrompt = arabicPrompt,
            preset = preset,
            durationSeconds = durationSeconds,
            bpm = bpm
        )
    }

    fun generateToDir(
        tracksDir: File,
        trackId: String,
        arabicPrompt: String,
        preset: PresetCategory,
        durationSeconds: Int,
        bpm: Int
    ): LocalGenerationOutput {
        tracksDir.mkdirs()
        val wavFile = File(tracksDir, "${trackId}.wav")
        val midiFile = File(tracksDir, "${trackId}.mid")

        val seed = (arabicPrompt + preset.id + durationSeconds).hashCode()
        val rng = Random(seed)

        val totalSamples = SAMPLE_RATE * durationSeconds
        val mixBuffer = DoubleArray(totalSamples)

        val stepDurationSec = 60.0 / bpm / 2.0 // Eighth-note grid
        val totalSteps = ((durationSeconds / stepDurationSec).toInt()).coerceAtLeast(8)

        val scale = preset.scaleIntervals
        val rootMidi = preset.rootMidiNote
        val melodyEvents = mutableListOf<MidiNoteEvent>()
        val chordEvents = mutableListOf<MidiNoteEvent>()
        val bassEvents = mutableListOf<MidiNoteEvent>()

        // Chord progression degrees (indices into scale)
        val progression = when (preset) {
            PresetCategory.ORIENTAL_OUD -> listOf(0, 1, 3, 0, 4, 3, 1, 0)
            PresetCategory.LOFI_CHILL -> listOf(0, 3, 4, 2)
            PresetCategory.EPIC_CINEMATIC -> listOf(0, 5, 3, 4)
            PresetCategory.SYNTHWAVE -> listOf(0, 5, 2, 4)
            PresetCategory.ACOUSTIC -> listOf(0, 4, 3, 0)
        }

        var currentScaleDegree = 0
        for (step in 0 until totalSteps) {
            val stepStartSec = step * stepDurationSec
            if (stepStartSec >= durationSeconds) break

            val barIndex = (step / 8) % progression.size
            val chordDegree = progression[barIndex]

            // Chords & Bass on bar/half-bar boundaries
            if (step % 4 == 0) {
                val chordRoot = rootMidi + scale[chordDegree % scale.size]
                val chordThird = rootMidi + scale[(chordDegree + 2) % scale.size] +
                    if (chordDegree + 2 >= scale.size) 12 else 0
                val chordFifth = rootMidi + scale[(chordDegree + 4) % scale.size] +
                    if (chordDegree + 4 >= scale.size) 12 else 0
                val chordDur = min(stepDurationSec * 3.8, durationSeconds - stepStartSec)

                if (chordDur > 0.05) {
                    val chordNotes = listOf(chordRoot, chordThird, chordFifth)
                    for (note in chordNotes) {
                        chordEvents.add(MidiNoteEvent(note, stepStartSec, chordDur, 68))
                        renderVoice(
                            buffer = mixBuffer,
                            freq = midiToFreq(note),
                            startSec = stepStartSec,
                            durationSec = chordDur,
                            amplitude = 0.13,
                            preset = preset,
                            isPad = true
                        )
                    }

                    val bassNote = chordRoot - 12
                    bassEvents.add(MidiNoteEvent(bassNote, stepStartSec, chordDur, 90))
                    renderBass(
                        buffer = mixBuffer,
                        freq = midiToFreq(bassNote),
                        startSec = stepStartSec,
                        durationSec = chordDur,
                        amplitude = 0.24
                    )
                }
            }

            // Melody note generation with natural rhythmic rests
            val playChance = when (preset) {
                PresetCategory.SYNTHWAVE -> 0.88
                PresetCategory.ORIENTAL_OUD -> 0.78
                PresetCategory.EPIC_CINEMATIC -> 0.70
                else -> 0.74
            }

            if (step == 0 || rng.nextDouble() < playChance) {
                val delta = listOf(-2, -1, 0, 1, 2, 1, -1).random(rng)
                currentScaleDegree = (currentScaleDegree + delta).coerceIn(0, scale.size * 2 - 2)
                val octaveOffset = (currentScaleDegree / scale.size) * 12
                val interval = scale[currentScaleDegree % scale.size]
                val melodyMidi = rootMidi + 12 + octaveOffset + interval
                val noteSteps = if (rng.nextDouble() < 0.35) 2 else 1
                val noteDur = min(stepDurationSec * noteSteps * 0.92, durationSeconds - stepStartSec)

                if (noteDur > 0.05) {
                    melodyEvents.add(MidiNoteEvent(melodyMidi, stepStartSec, noteDur, 102))
                    renderVoice(
                        buffer = mixBuffer,
                        freq = midiToFreq(melodyMidi),
                        startSec = stepStartSec,
                        durationSec = noteDur,
                        amplitude = 0.32,
                        preset = preset,
                        isPad = false
                    )
                }
            }

            // Percussion groove
            renderPercussionStep(
                buffer = mixBuffer,
                step = step,
                startSec = stepStartSec,
                preset = preset,
                rng = rng
            )
        }

        // Subtle vinyl warmth for Lo-Fi
        if (preset == PresetCategory.LOFI_CHILL) {
            for (i in mixBuffer.indices) {
                if (rng.nextDouble() < 0.0018) {
                    mixBuffer[i] += (rng.nextDouble() - 0.5) * 0.08
                }
            }
        }

        // Gentle studio delay/reverb feedback (~140ms)
        val delaySamples = (SAMPLE_RATE * 0.14).toInt()
        for (i in delaySamples until totalSamples) {
            mixBuffer[i] += mixBuffer[i - delaySamples] * 0.22
        }

        // Soft master limiter & fade-out tail
        val fadeSamples = (SAMPLE_RATE * 0.6).toInt().coerceAtMost(totalSamples / 4)
        for (i in 0 until fadeSamples) {
            val idx = totalSamples - 1 - i
            mixBuffer[idx] *= (i.toDouble() / fadeSamples)
        }

        val pcmSamples = ShortArray(totalSamples)
        for (i in 0 until totalSamples) {
            val limited = tanh(mixBuffer[i] * 1.15)
            pcmSamples[i] = (limited * 30000.0).toInt().coerceIn(-32768, 32767).toShort()
        }

        writeWavFile(wavFile, pcmSamples, SAMPLE_RATE)
        writeMidiFile(
            file = midiFile,
            bpm = bpm,
            preset = preset,
            melody = melodyEvents,
            chords = chordEvents,
            bass = bassEvents
        )

        val peaks = extractWaveformPeaks(pcmSamples, targetBars = 64)
        return LocalGenerationOutput(
            wavFile = wavFile,
            midiFile = midiFile,
            waveformPeaks = peaks,
            bpm = bpm
        )
    }

    private fun renderVoice(
        buffer: DoubleArray,
        freq: Double,
        startSec: Double,
        durationSec: Double,
        amplitude: Double,
        preset: PresetCategory,
        isPad: Boolean
    ) {
        val startSample = (startSec * SAMPLE_RATE).toInt().coerceAtLeast(0)
        val count = (durationSec * SAMPLE_RATE).toInt()
        val endSample = min(buffer.size, startSample + count)
        if (endSample <= startSample) return

        val attackSec = when {
            isPad && preset == PresetCategory.EPIC_CINEMATIC -> 0.18
            isPad -> 0.04
            preset == PresetCategory.EPIC_CINEMATIC -> 0.09
            else -> 0.008
        }

        for (i in startSample until endSample) {
            val t = (i - startSample).toDouble() / SAMPLE_RATE
            val env = if (t < attackSec) {
                t / attackSec
            } else {
                val decayRate = when (preset) {
                    PresetCategory.ORIENTAL_OUD -> if (isPad) 1.4 else 3.2
                    PresetCategory.ACOUSTIC -> if (isPad) 1.5 else 2.8
                    PresetCategory.LOFI_CHILL -> 2.1
                    PresetCategory.SYNTHWAVE -> 1.6
                    PresetCategory.EPIC_CINEMATIC -> 0.9
                }
                exp(-(t - attackSec) * decayRate)
            }

            val vibrato = if (!isPad && (preset == PresetCategory.ORIENTAL_OUD || preset == PresetCategory.EPIC_CINEMATIC)) {
                1.0 + 0.0035 * sin(2.0 * PI * 5.2 * t)
            } else {
                1.0
            }

            val f = freq * vibrato
            val wave = when (preset) {
                PresetCategory.ORIENTAL_OUD, PresetCategory.ACOUSTIC -> {
                    val h1 = sin(2.0 * PI * f * t)
                    val h2 = 0.48 * sin(2.0 * PI * f * 2.0 * t) * exp(-t * 4.5)
                    val h3 = 0.25 * sin(2.0 * PI * f * 3.0 * t) * exp(-t * 7.0)
                    (h1 + h2 + h3) * 0.65
                }
                PresetCategory.LOFI_CHILL -> {
                    val h1 = sin(2.0 * PI * f * t)
                    val bell = 0.25 * sin(2.0 * PI * f * 4.0 * t) * exp(-t * 12.0)
                    (h1 + bell) * 0.85
                }
                PresetCategory.SYNTHWAVE -> {
                    // Warm bandlimited saw-like blend
                    val h1 = sin(2.0 * PI * f * t)
                    val h2 = 0.45 * sin(2.0 * PI * f * 2.0 * t)
                    val h3 = 0.25 * sin(2.0 * PI * f * 3.0 * t)
                    val h4 = 0.14 * sin(2.0 * PI * f * 4.0 * t)
                    (h1 + h2 + h3 + h4) * 0.55
                }
                PresetCategory.EPIC_CINEMATIC -> {
                    val detuned1 = sin(2.0 * PI * f * 0.997 * t)
                    val detuned2 = sin(2.0 * PI * f * 1.003 * t)
                    val octave = 0.35 * sin(2.0 * PI * f * 2.0 * t)
                    (detuned1 + detuned2 + octave) * 0.45
                }
            }

            buffer[i] += wave * env * amplitude
        }
    }

    private fun renderBass(
        buffer: DoubleArray,
        freq: Double,
        startSec: Double,
        durationSec: Double,
        amplitude: Double
    ) {
        val startSample = (startSec * SAMPLE_RATE).toInt().coerceAtLeast(0)
        val endSample = min(buffer.size, startSample + (durationSec * SAMPLE_RATE).toInt())
        for (i in startSample until endSample) {
            val t = (i - startSample).toDouble() / SAMPLE_RATE
            val env = min(1.0, t / 0.015) * exp(-t * 1.3)
            val wave = sin(2.0 * PI * freq * t) + 0.25 * sin(2.0 * PI * freq * 2.0 * t)
            buffer[i] += wave * env * amplitude
        }
    }

    private fun renderPercussionStep(
        buffer: DoubleArray,
        step: Int,
        startSec: Double,
        preset: PresetCategory,
        rng: Random
    ) {
        val startSample = (startSec * SAMPLE_RATE).toInt().coerceAtLeast(0)
        val beatPos = step % 8

        // Kick / Dum on 0 and 4 (and syncopation on 3 for Oriental)
        val hitKick = beatPos == 0 || beatPos == 4 ||
            (preset == PresetCategory.ORIENTAL_OUD && beatPos == 3)
        if (hitKick) {
            val len = min(buffer.size - startSample, (SAMPLE_RATE * 0.18).toInt())
            for (i in 0 until len) {
                val t = i.toDouble() / SAMPLE_RATE
                val pitch = 135.0 * exp(-t * 28.0) + 46.0
                val amp = if (preset == PresetCategory.EPIC_CINEMATIC) 0.42 else 0.28
                buffer[startSample + i] += sin(2.0 * PI * pitch * t) * exp(-t * 14.0) * amp
            }
        }

        // Snare / Tek / Clap on 2 and 6
        if (beatPos == 2 || beatPos == 6) {
            val len = min(buffer.size - startSample, (SAMPLE_RATE * 0.11).toInt())
            for (i in 0 until len) {
                val t = i.toDouble() / SAMPLE_RATE
                val noise = (rng.nextDouble() * 2.0 - 1.0)
                val tone = sin(2.0 * PI * 210.0 * t)
                val amp = if (preset == PresetCategory.ACOUSTIC) 0.08 else 0.16
                buffer[startSample + i] += (noise * 0.7 + tone * 0.3) * exp(-t * 26.0) * amp
            }
        }

        // Subtle hi-hat / Riq shimmer on every step
        if (preset != PresetCategory.EPIC_CINEMATIC || step % 2 == 0) {
            val len = min(buffer.size - startSample, (SAMPLE_RATE * 0.035).toInt())
            for (i in 0 until len) {
                val t = i.toDouble() / SAMPLE_RATE
                val noise = (rng.nextDouble() * 2.0 - 1.0)
                buffer[startSample + i] += noise * exp(-t * 85.0) * 0.045
            }
        }
    }

    private fun midiToFreq(midi: Int): Double {
        return 440.0 * 2.0.pow((midi - 69) / 12.0)
    }

    fun extractWaveformPeaksFromWav(wavFile: File, targetBars: Int = 64): List<Float> {
        return try {
            val bytes = wavFile.readBytes()
            if (bytes.size <= 44) return List(targetBars) { 0.25f }
            val sampleCount = (bytes.size - 44) / 2
            val samples = ShortArray(sampleCount)
            val bb = ByteBuffer.wrap(bytes, 44, sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until sampleCount) {
                samples[i] = bb.short
            }
            extractWaveformPeaks(samples, targetBars)
        } catch (_: Exception) {
            List(targetBars) { 0.3f }
        }
    }

    private fun extractWaveformPeaks(samples: ShortArray, targetBars: Int): List<Float> {
        if (samples.isEmpty()) return List(targetBars) { 0.2f }
        val chunkSize = max(1, samples.size / targetBars)
        val peaks = mutableListOf<Float>()
        for (b in 0 until targetBars) {
            val start = b * chunkSize
            val end = min(samples.size, start + chunkSize)
            var peak = 0
            for (i in start until end) {
                val a = abs(samples[i].toInt())
                if (a > peak) peak = a
            }
            peaks.add((peak / 32767f).coerceIn(0.12f, 1.0f))
        }
        return peaks
    }

    private fun writeWavFile(file: File, samples: ShortArray, sampleRate: Int) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // Byte rate
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        val pcmBuffer = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) {
            pcmBuffer.putShort(s)
        }

        FileOutputStream(file).use { out ->
            out.write(header)
            out.write(pcmBuffer.array())
        }
    }

    private data class MidiNoteEvent(
        val note: Int,
        val startSec: Double,
        val durationSec: Double,
        val velocity: Int
    )

    private fun writeMidiFile(
        file: File,
        bpm: Int,
        preset: PresetCategory,
        melody: List<MidiNoteEvent>,
        chords: List<MidiNoteEvent>,
        bass: List<MidiNoteEvent>
    ) {
        val ticksPerQuarter = 480
        val tracks = listOf(
            buildTempoTrack(bpm),
            buildNoteTrack(channel = 0, program = preset.gmProgram, events = melody, bpm = bpm, tpq = ticksPerQuarter),
            buildNoteTrack(channel = 1, program = 89, events = chords, bpm = bpm, tpq = ticksPerQuarter),
            buildNoteTrack(channel = 2, program = 33, events = bass, bpm = bpm, tpq = ticksPerQuarter)
        )

        val out = ByteArrayOutputStream()
        // Header MThd
        out.write("MThd".toByteArray(Charsets.US_ASCII))
        out.write(intToBytes(6))
        out.write(shortToBytes(1)) // Format 1
        out.write(shortToBytes(tracks.size))
        out.write(shortToBytes(ticksPerQuarter))

        for (trackBytes in tracks) {
            out.write("MTrk".toByteArray(Charsets.US_ASCII))
            out.write(intToBytes(trackBytes.size))
            out.write(trackBytes)
        }

        FileOutputStream(file).use { it.write(out.toByteArray()) }
    }

    private fun buildTempoTrack(bpm: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val microSecondsPerQuarter = (60_000_000 / bpm.coerceIn(40, 220))
        // Delta 0, Meta Tempo FF 51 03
        out.write(0x00)
        out.write(0xFF)
        out.write(0x51)
        out.write(0x03)
        out.write((microSecondsPerQuarter shr 16) and 0xFF)
        out.write((microSecondsPerQuarter shr 8) and 0xFF)
        out.write(microSecondsPerQuarter and 0xFF)
        // End of track
        out.write(0x00)
        out.write(0xFF)
        out.write(0x2F)
        out.write(0x00)
        return out.toByteArray()
    }

    private fun buildNoteTrack(
        channel: Int,
        program: Int,
        events: List<MidiNoteEvent>,
        bpm: Int,
        tpq: Int
    ): ByteArray {
        data class RawMidiMsg(val tick: Int, val status: Int, val data1: Int, val data2: Int?)

        val ticksPerSecond = (bpm / 60.0) * tpq
        val msgs = mutableListOf<RawMidiMsg>()
        msgs.add(RawMidiMsg(0, 0xC0 or channel, program and 0x7F, null))

        for (e in events) {
            val startTick = (e.startSec * ticksPerSecond).toInt().coerceAtLeast(0)
            val endTick = ((e.startSec + e.durationSec) * ticksPerSecond).toInt().coerceAtLeast(startTick + 10)
            msgs.add(RawMidiMsg(startTick, 0x90 or channel, e.note.coerceIn(24, 108), e.velocity.coerceIn(1, 127)))
            msgs.add(RawMidiMsg(endTick, 0x80 or channel, e.note.coerceIn(24, 108), 0))
        }

        msgs.sortBy { it.tick }
        val out = ByteArrayOutputStream()
        var lastTick = 0
        for (m in msgs) {
            val delta = (m.tick - lastTick).coerceAtLeast(0)
            lastTick = m.tick
            writeVarLen(out, delta)
            out.write(m.status)
            out.write(m.data1)
            if (m.data2 != null) out.write(m.data2)
        }
        // End of track
        out.write(0x00)
        out.write(0xFF)
        out.write(0x2F)
        out.write(0x00)
        return out.toByteArray()
    }

    private fun writeVarLen(out: ByteArrayOutputStream, value: Int) {
        var v = value
        val buffer = mutableListOf<Int>()
        buffer.add(v and 0x7F)
        while ((v shr 7) > 0) {
            v = v shr 7
            buffer.add((v and 0x7F) or 0x80)
        }
        for (i in buffer.indices.reversed()) {
            out.write(buffer[i])
        }
    }

    private fun intToBytes(v: Int): ByteArray =
        byteArrayOf(((v shr 24) and 0xFF).toByte(), ((v shr 16) and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte(), (v and 0xFF).toByte())

    private fun shortToBytes(v: Int): ByteArray =
        byteArrayOf(((v shr 8) and 0xFF).toByte(), (v and 0xFF).toByte())
}
