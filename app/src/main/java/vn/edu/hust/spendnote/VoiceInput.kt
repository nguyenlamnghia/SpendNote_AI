package vn.edu.hust.spendnote

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

sealed interface VoiceState {
    data object Idle : VoiceState
    data object Permission : VoiceState
    data object Preparing : VoiceState
    data object Recording : VoiceState
    data object Recognizing : VoiceState
    data class Text(val transcript: String, val samples: Int, val loadMs: Long?, val decodeMs: Long,
                    val captureMs: Long?, val stopToTextMs: Long?) : VoiceState
    data class Problem(val message: Int) : VoiceState
}

/** Owned by one signed-in session. Only the worker touches the microphone and native engine. */
internal class VoiceInput(private val context: Context, private val publish: (VoiceState) -> Unit) {
    private class Run {
        val stopAt = AtomicLong(0)
        var recordingSince = 0L
    }
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var active: Run? = null
    private var engine: VietnameseStt? = null

    fun start(sample: String?) {
        val run = Run()
        active = run
        publish(VoiceState.Preparing)
        worker.execute {
            if (active !== run) return@execute
            var failure = R.string.voice_model_error
            try {
                var loadMs: Long? = null
                val stt = engine ?: run {
                    val start = SystemClock.elapsedRealtime()
                    VietnameseStt(context.assets).also {
                        engine = it
                        loadMs = SystemClock.elapsedRealtime() - start
                    }
                }
                if (active !== run) return@execute
                val samples = if (sample == null) {
                    failure = R.string.voice_mic_error
                    capture(run)
                } else {
                    failure = R.string.voice_sample_error
                    context.assets.open(sample).use { samplePcm(it.readBytes()) }
                }
                if (active !== run) return@execute
                post(run) { VoiceState.Recognizing }
                if (samples.none { abs(it) > 64f / 32768f }) {
                    post(run) { VoiceState.Problem(R.string.voice_no_speech) }
                    return@execute
                }
                failure = R.string.voice_decode_error
                val start = SystemClock.elapsedRealtime()
                val text = stt.decode(samples).trim()
                val decodeMs = SystemClock.elapsedRealtime() - start
                post(run) {
                    if (text.isBlank()) VoiceState.Problem(R.string.voice_no_speech)
                    else VoiceState.Text(text, samples.size, loadMs, decodeMs,
                        if (sample == null) run.stopAt.get() - run.recordingSince else null,
                        if (sample == null) SystemClock.elapsedRealtime() - run.stopAt.get() else null)
                }
            } catch (_: SecurityException) {
                post(run) { VoiceState.Problem(R.string.voice_permission_denied) }
            } catch (_: Exception) {
                post(run) { VoiceState.Problem(failure) }
            } catch (_: LinkageError) {
                post(run) { VoiceState.Problem(R.string.voice_model_error) }
            }
        }
    }

    private fun post(run: Run, state: () -> VoiceState) {
        main.post { if (active === run) publish(state()) }
    }

    @SuppressLint("MissingPermission")
    private fun capture(run: Run): FloatArray {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException()
        }
        val channel = AudioFormat.CHANNEL_IN_MONO
        val format = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioRecord.getMinBufferSize(SPEECH_RATE, channel, format)
        check(minimum > 0)
        val buffer = ShortArray(SPEECH_RATE * MAX_SPEECH_SECONDS)
        val mic = AudioRecord(MediaRecorder.AudioSource.MIC, SPEECH_RATE, channel, format, maxOf(minimum, 4096))
        var used = 0
        try {
            check(mic.state == AudioRecord.STATE_INITIALIZED)
            if (active !== run) return FloatArray(0)
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            run.recordingSince = SystemClock.elapsedRealtime()
            val deadline = run.recordingSince + MAX_SPEECH_SECONDS * 1000
            post(run) { VoiceState.Recording }
            while (active === run && run.stopAt.get() == 0L && used < buffer.size && SystemClock.elapsedRealtime() < deadline) {
                val n = mic.read(buffer, used, minOf(1024, buffer.size - used), AudioRecord.READ_NON_BLOCKING)
                check(n >= 0)
                used += n
                if (n == 0) Thread.sleep(10)
            }
            run.stopAt.compareAndSet(0, SystemClock.elapsedRealtime())
        } finally {
            mic.release()
        }
        return FloatArray(used) { buffer[it] / 32768f }
    }

    fun stop() {
        active?.stopAt?.compareAndSet(0, SystemClock.elapsedRealtime())
    }

    fun cancel() { active = null }

    fun close() {
        cancel()
        worker.execute {
            engine?.close()
            engine = null
        }
        worker.shutdown()
    }
}
