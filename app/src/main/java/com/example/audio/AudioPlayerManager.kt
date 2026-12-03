package com.example.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlaybackState(
    val activeTrackId: String? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Int = 0,
    val durationMs: Int = 0
)

class AudioPlayerManager(private val scope: CoroutineScope) {

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    fun togglePlay(trackId: String, filePath: String) {
        val current = _playbackState.value
        if (current.activeTrackId == trackId && mediaPlayer != null) {
            if (current.isPlaying) {
                pause()
            } else {
                resume()
            }
            return
        }
        playNewTrack(trackId, filePath)
    }

    private fun playNewTrack(trackId: String, filePath: String) {
        releasePlayer()
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(filePath)
                prepare()
                setOnCompletionListener {
                    _playbackState.update {
                        it.copy(isPlaying = false, currentPositionMs = 0)
                    }
                    seekTo(0)
                    stopProgressPolling()
                }
                start()
            }
            mediaPlayer = mp
            _playbackState.value = PlaybackState(
                activeTrackId = trackId,
                isPlaying = true,
                currentPositionMs = 0,
                durationMs = mp.duration.coerceAtLeast(1)
            )
            startProgressPolling()
        } catch (_: Exception) {
            _playbackState.value = PlaybackState()
        }
    }

    fun pause() {
        mediaPlayer?.let {
            if (it.isPlaying) {
                it.pause()
                _playbackState.update { s -> s.copy(isPlaying = false) }
                stopProgressPolling()
            }
        }
    }

    private fun resume() {
        mediaPlayer?.let {
            it.start()
            _playbackState.update { s -> s.copy(isPlaying = true) }
            startProgressPolling()
        }
    }

    fun seekToFraction(fraction: Float) {
        val mp = mediaPlayer ?: return
        val dur = mp.duration.coerceAtLeast(1)
        val target = (dur * fraction.coerceIn(0f, 1f)).toInt()
        mp.seekTo(target)
        _playbackState.update { it.copy(currentPositionMs = target) }
    }

    private fun startProgressPolling() {
        stopProgressPolling()
        progressJob = scope.launch(Dispatchers.Main) {
            while (true) {
                val mp = mediaPlayer ?: break
                if (mp.isPlaying) {
                    _playbackState.update {
                        it.copy(
                            currentPositionMs = mp.currentPosition,
                            durationMs = mp.duration.coerceAtLeast(1)
                        )
                    }
                }
                delay(80L)
            }
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    fun releasePlayer() {
        stopProgressPolling()
        mediaPlayer?.run {
            try {
                if (isPlaying) stop()
                release()
            } catch (_: Exception) {
            }
        }
        mediaPlayer = null
        _playbackState.value = PlaybackState()
    }
}
