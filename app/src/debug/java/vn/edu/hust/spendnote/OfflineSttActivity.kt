package vn.edu.hust.spendnote

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

class OfflineSttActivity : Activity() {
    private lateinit var output: TextView
    @Volatile private var closed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        output = TextView(this).apply { text = "Đang mở model tiếng Việt trên thiết bị…" }
        setContentView(ScrollView(this).apply { addView(output) })
        Thread {
            try {
                transcribe()
            } catch (e: Exception) {
                showError(e)
            } catch (e: LinkageError) {
                showError(e)
            }
        }.start()
    }

    private fun showError(error: Throwable) = runOnUiThread {
        if (!closed) output.append("\nLỗi: ${error.javaClass.simpleName} · ${error.message}")
    }

    private fun transcribe() {
        val micFile = intent.getStringExtra("wav")
        val names = if (micFile == null) {
            assets.list("").orEmpty().filter { it.matches(Regex("s11-[1-6]-[0-9]+\\.wav")) }.sorted()
                .also { require(it.size == 6) { "Cần đủ 6 WAV của S1.1 trong APK." } }
        } else {
            require(micFile.matches(Regex("s11-[1-6]-[0-9]+\\.wav")))
            listOf(micFile)
        }
        val dir = requireNotNull(getExternalFilesDir(null))
        val started = SystemClock.elapsedRealtime()
        val recognizer = VietnameseStt(assets)
        try {
            val loadMs = SystemClock.elapsedRealtime() - started
            val rows = JSONArray()
            val report = JSONObject().put("model", "zipformer-vi-30M-int8-2026-02-09")
                .put("runtime", "sherpa-onnx-1.12.35").put("loadMs", loadMs)
                .put("abi", Build.SUPPORTED_ABIS.first()).put("api", Build.VERSION.SDK_INT)
                .put("airplaneMode", Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1)
                .put("source", if (micFile == null) "wav" else "mic").put("results", rows)
            runOnUiThread { if (!closed) output.text = "Tải model: ${loadMs} ms\n" }
            val passes = if (micFile == null) 2 else 1
            for (pass in 1..passes) {
                for (name in names) {
                    if (closed) return
                    val bytes = if (micFile == null) assets.open(name).use { it.readBytes() }
                        else dir.resolve("poc_wav").resolve(name).readBytes()
                    val samples = samplePcm(bytes)
                    val start = SystemClock.elapsedRealtime()
                    val text = recognizer.decode(samples)
                    val end = SystemClock.elapsedRealtime()
                    val row = JSONObject().put("file", name).put("pass", pass)
                        .put("decodeMs", end - start).put("text", text)
                    if (micFile != null) row.put("stopToTextMs", end - intent.getLongExtra("recordingEndedMs", start))
                    rows.put(row)
                    runOnUiThread { if (!closed) output.append("\n$name · lượt $pass · ${end - start} ms\n$text\n") }
                }
            }
            val file = dir.resolve("s12-${report.getString("source")}-${System.currentTimeMillis()}.json")
            file.writeText(report.toString(2))
            runOnUiThread { if (!closed) output.append("\nĐã lưu ${file.name}") }
        } finally {
            recognizer.close()
        }
    }

    override fun onDestroy() {
        closed = true
        super.onDestroy()
    }
}
