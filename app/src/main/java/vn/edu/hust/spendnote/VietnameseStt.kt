package vn.edu.hust.spendnote

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal const val SPEECH_RATE = 16_000
internal const val MAX_SPEECH_SECONDS = 15

/** Used on one background thread. Each utterance has its own native stream. */
internal class VietnameseStt(assets: AssetManager) : AutoCloseable {
    private val engine: OfflineRecognizer
    init {
        val files = listOf("encoder.int8.onnx", "decoder.onnx", "joiner.int8.onnx", "tokens.txt")
        require(assets.list("zipformer-vi").orEmpty().toSet().containsAll(files))
        engine = OfflineRecognizer(assets, OfflineRecognizerConfig(modelConfig = OfflineModelConfig(
            transducer = OfflineTransducerModelConfig(encoder = "zipformer-vi/encoder.int8.onnx",
                decoder = "zipformer-vi/decoder.onnx", joiner = "zipformer-vi/joiner.int8.onnx"),
            tokens = "zipformer-vi/tokens.txt", numThreads = 2, provider = "cpu"
        )))
    }

    fun decode(samples: FloatArray): String {
        val stream = engine.createStream()
        return try {
            stream.acceptWaveform(samples, SPEECH_RATE)
            engine.decode(stream)
            engine.getResult(stream).text
        } finally {
            stream.release()
        }
    }

    override fun close() = engine.release()
}

/** Canonical 44-byte PCM16 WAV written by the S1.1 recorder and used by the sample menu. */
internal fun samplePcm(bytes: ByteArray): FloatArray {
    val wav = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    require(bytes.size >= 44 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF"
        && String(bytes, 8, 8, Charsets.US_ASCII) == "WAVEfmt "
        && wav.getInt(16) == 16 && wav.getShort(20).toInt() == 1 && wav.getShort(22).toInt() == 1
        && wav.getInt(24) == SPEECH_RATE && wav.getShort(34).toInt() == 16
        && String(bytes, 36, 4, Charsets.US_ASCII) == "data" && wav.getInt(40) == bytes.size - 44
        && bytes.size % 2 == 0) { "WAV khác định dạng S1.1." }
    wav.position(44)
    return FloatArray(wav.remaining() / 2) { wav.short / 32768f }
}
