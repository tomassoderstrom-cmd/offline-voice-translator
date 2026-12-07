package app.voicetranslator.audio

import android.Manifest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

/** Thrown when the microphone cannot be opened, e.g. another app is using it. */
class MicUnavailableException(message: String) : Exception(message)

/** Records the microphone as mono float audio. */
class MicRecorder(val sampleRate: Int = 16_000, private val chunkMillis: Int = 100) {
    /**
     * Audio chunks of [chunkMillis] while collected. Recording starts when collection starts and
     * stops when it is cancelled. The caller must hold the RECORD_AUDIO permission.
     */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun frames(): Flow<FloatArray> = flow {
        val chunk = sampleRate * chunkMillis / 1000
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val record = AudioRecord(
            // Tuned by the phone maker for speech recognition: no automatic gain tricks or effects.
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
            maxOf(minBuffer, chunk * 4 * 4),
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw MicUnavailableException("the microphone could not be opened")
        }
        try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw MicUnavailableException("the microphone is in use by another app")
            }
            val context = currentCoroutineContext()
            while (context.isActive) {
                val buffer = FloatArray(chunk)
                val n = record.read(buffer, 0, chunk, AudioRecord.READ_BLOCKING)
                if (n < 0) throw MicUnavailableException("recording failed ($n)")
                if (n > 0) emit(if (n == chunk) buffer else buffer.copyOf(n))
            }
        } finally {
            record.stop()
            record.release()
        }
    }.flowOn(Dispatchers.IO)
}
