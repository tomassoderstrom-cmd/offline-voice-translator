package app.voicetranslator.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Plays mono float audio as it arrives. [isPlaying] is what the microphone will watch in M5
 * to stay muted while a translation is spoken (half-duplex, PLAN.md decision 3).
 */
class AudioPlayer {
    private var track: AudioTrack? = null
    private var framesWritten = 0L
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    /**
     * Prepares a new stream at [sampleRate]. Stops anything still playing. [onAudible] is called
     * (on the main thread) when playback actually reaches the first sample, which is when
     * people start to hear it. Timing the write instead would be wrong: a blocking write of a
     * long sentence returns only when most of it has already played.
     */
    fun start(sampleRate: Int, onAudible: (() -> Unit)? = null) {
        stop()
        val minBuffer = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    // Media volume, which is the volume people expect to change for spoken output.
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(minBuffer, sampleRate * 4 / 2)) // about half a second
            .build()
            .also { track ->
                if (onAudible != null) {
                    track.setPlaybackPositionUpdateListener(
                        object : AudioTrack.OnPlaybackPositionUpdateListener {
                            override fun onMarkerReached(t: AudioTrack) = onAudible()
                            override fun onPeriodicNotification(t: AudioTrack) = Unit
                        },
                        Handler(Looper.getMainLooper()),
                    )
                    track.notificationMarkerPosition = 1
                }
                track.play()
            }
        framesWritten = 0
        _isPlaying.value = true
    }

    /** Queues samples. Blocks while the buffer is full, which paces synthesis to playback. */
    fun write(samples: FloatArray) {
        val t = track ?: return
        t.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        framesWritten += samples.size
    }

    /** Waits until everything written has been heard, then releases the stream. */
    suspend fun drain() {
        val t = track ?: return
        // playbackHeadPosition counts frames actually played.
        while (t.playState == AudioTrack.PLAYSTATE_PLAYING && t.playbackHeadPosition.toLong() < framesWritten) {
            delay(20)
        }
        stop()
    }

    fun stop() {
        track?.let {
            runCatching { it.pause(); it.flush() }
            it.release()
        }
        track = null
        _isPlaying.value = false
    }
}
