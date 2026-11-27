package vn.edu.hust.spendnote

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.time.LocalDate

class HoldoutTest {
    @Test fun scoreUneditedCards() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val assets = inst.context.assets
        val manifest = assets.open("holdout/manifest.json").bufferedReader().use { JSONArray(it.readText()) }
        assertEquals(8, manifest.length())
        val date = LocalDate.of(2026,11,27)
        val report = JSONArray()
        var correct = 0
        VietnameseStt(inst.targetContext.assets).use { stt ->
            CategoryClassifier(inst.targetContext.assets).use { classifier ->
                fun predict(text: String) = JSONArray().apply {
                    for (card in voiceDrafts(text,date,classifier)) put(JSONObject().put("description",card.description)
                        .put("amountVnd",card.amount.toLongOrNull() ?: JSONObject.NULL).put("categoryId",card.category.id))
                }
                for (i in 0 until manifest.length()) {
                    val sample = manifest.getJSONObject(i)
                    val file = sample.getString("file")
                    val samples = assets.open("holdout/$file").use { samplePcm(it.readBytes()) }
                    val start = SystemClock.elapsedRealtime()
                    val text = stt.decode(samples).trim()
                    val decoded = SystemClock.elapsedRealtime()
                    val cards = predict(text)
                    val end = SystemClock.elapsedRealtime()
                    val expected = sample.getJSONArray("expected")
                    val ok = cards.length() == expected.length() && (0 until cards.length()).all { j ->
                        val c = cards.getJSONObject(j)
                        val e = expected.getJSONObject(j)
                        c.optLong("amountVnd",-1) == e.getLong("amountVnd") && c.getString("categoryId") == e.getString("categoryId")
                    }
                    if (ok) correct++
                    report.put(JSONObject().put("file",file).put("transcript",text).put("expected",expected)
                        .put("beforeEdit",cards).put("onReferenceTranscript",predict(sample.getString("prompt")))
                        .put("decodeMs",decoded-start).put("parseClassifyMs",end-decoded).put("correct",ok))
                }
            }
        }
        File(inst.targetContext.filesDir,"s35-holdout.json").writeText(JSONObject().put("correct",correct)
            .put("count",8).put("cases",report).toString(2))
    }
}
