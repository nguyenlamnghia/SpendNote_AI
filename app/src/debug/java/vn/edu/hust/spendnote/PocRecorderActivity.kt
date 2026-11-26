package vn.edu.hust.spendnote

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/** Debug-only microphone check and PoC corpus collection on the target Android device. */
class PocRecorderActivity : Activity() {
    private val prompts = listOf(
        "Ăn phở bốn mươi lăm nghìn.",
        "Mua hai ly trà sữa bảy mươi nghìn.",
        "Đổ xăng A chín lăm sáu mươi ngàn.",
        "Hôm qua mua sách một trăm hai mươi nghìn.",
        "Sáng ăn phở bốn mươi lăm nghìn, đổ xăng sáu mươi nghìn.",
        "Hôm kia trả tiền nhà một củ."
    )
    private lateinit var selector: Spinner
    private lateinit var record: Button
    private lateinit var status: TextView
    private val recording = AtomicBoolean(false)
    private var worker: Thread? = null
    private var recordingEndedMs = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selector = Spinner(this).apply {
            adapter = ArrayAdapter(this@PocRecorderActivity, android.R.layout.simple_spinner_dropdown_item, prompts)
        }
        record = Button(this).apply {
            text = "Thu câu đã chọn (8 giây)"
            setOnClickListener {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    capture()
                } else {
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
                }
            }
        }
        status = TextView(this).apply { text = "Chọn câu, bấm thu rồi đọc khi thấy Đang thu." }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(selector)
            addView(record)
            addView(status)
            addView(Button(context).apply {
                text = "Nhận dạng offline 6 WAV"
                setOnClickListener { startActivity(Intent(context, OfflineSttActivity::class.java)) }
            })
        })
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 1) {
            status.text = if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED)
                "Đã cấp quyền micro. Bấm thu khi sẵn sàng." else "Cần quyền micro để thu mẫu."
        }
    }

    private fun capture() {
        if (worker != null) return
        val sampleNumber = selector.selectedItemPosition + 1
        val directory = getExternalFilesDir(null)?.resolve("poc_wav")
        if (directory == null) {
            status.text = "Không mở được thư mục WAV."
            return
        }
        record.isEnabled = false
        selector.isEnabled = false
        status.text = "Đang mở micro…"
        recording.set(true)
        worker = Thread {
            val result = runCatching { recordSample(directory, sampleNumber) }
            runOnUiThread {
                worker = null
                if (!isDestroyed) {
                    record.isEnabled = true
                    selector.isEnabled = true
                    result.onSuccess { file ->
                        status.text = "Đã lưu ${file.name}."
                        if (!isFinishing && recording.get()) {
                            startActivity(Intent(this, OfflineSttActivity::class.java)
                                .putExtra("wav", file.name)
                                .putExtra("recordingEndedMs", recordingEndedMs))
                        }
                    }.onFailure { status.text = it.message ?: "Không thu được âm thanh." }
                }
            }
        }.also { it.start() }
    }

    private fun recordSample(directory: File, number: Int): File {
        val rate = 16000
        val channel = AudioFormat.CHANNEL_IN_MONO
        val format = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioRecord.getMinBufferSize(rate, channel, format)
        check(minimum > 0) { "Thiết bị không hỗ trợ PCM mono 16 kHz." }
        val mic = AudioRecord(MediaRecorder.AudioSource.MIC, rate, channel, format, maxOf(minimum, 4096))
        val samples = ShortArray(rate * 8)
        try {
            check(mic.state == AudioRecord.STATE_INITIALIZED) { "Không mở được micro." }
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Micro chưa bắt đầu thu." }
            runOnUiThread { status.text = "Đang thu. Hãy đọc câu đã chọn." }
            var offset = 0
            while (offset < samples.size && recording.get()) {
                val count = mic.read(samples, offset, minOf(1024, samples.size - offset))
                check(count > 0) { "Lỗi đọc micro ($count)." }
                offset += count
            }
            check(recording.get()) { "Đã hủy bản thu khi rời màn hình." }
            recordingEndedMs = android.os.SystemClock.elapsedRealtime()
        } finally {
            mic.release()
        }
        check(samples.any { kotlin.math.abs(it.toInt()) > 64 }) { "Tín hiệu quá nhỏ. Kiểm tra Virtual microphone và thu lại." }
        check(directory.isDirectory || directory.mkdirs()) { "Không tạo được thư mục WAV." }
        val file = File(directory, "s11-${number}-${System.currentTimeMillis()}.wav")
        val pcmBytes = samples.size * 2
        val wav = ByteBuffer.allocate(44 + pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(36 + pcmBytes).put("WAVEfmt ".toByteArray())
        wav.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        wav.put("data".toByteArray()).putInt(pcmBytes)
        for (sample in samples) wav.putShort(sample)
        file.writeBytes(wav.array())
        return file
    }

    override fun onStop() {
        recording.set(false)
        super.onStop()
    }
}
