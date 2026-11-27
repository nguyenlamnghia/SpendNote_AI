package vn.edu.hust.spendnote

import android.content.res.AssetManager
import org.json.JSONObject
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.util.Locale

class CategoryClassifier(assets: AssetManager) : AutoCloseable {
    private fun AssetManager.lines(name: String) = open("classifier/$name").bufferedReader().use { it.readLines() }
    private val labels = assets.lines("labels.txt")
    private val vocab = assets.lines("vocab.txt").withIndex().associate { it.value to it.index }
    private val terms = assets.open("classifier/keywords.json").bufferedReader().use { reader ->
        val data = JSONObject(reader.readText())
        labels.map { label -> data.getJSONArray(label).let { arr -> List(arr.length()) { arr.getString(it) } } }
    }
    private val model = assets.open("classifier/category.tflite").use { stream ->
        val bytes = stream.readBytes()
        Interpreter(ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); rewind() })
    }

    fun predict(text: String): ExpenseCategory {
        val normalized = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFC)
        val words = Regex("[\\p{L}\\p{N}]+").findAll(normalized).map { it.value }.toList()
        val sentence = words.joinToString(" ", " ", " ")
        val features = FloatArray(vocab.size + labels.size)
        for (gram in words + words.zipWithNext { a,b -> "$a $b" }) vocab[gram]?.let { features[it] = 1f }
        terms.forEachIndexed { i, list -> features[vocab.size+i] = list.count { " $it " in sentence }.toFloat() }
        if (features.all { it == 0f }) return ExpenseCategory.OTHER
        val logits = arrayOf(FloatArray(labels.size))
        model.run(arrayOf(features), logits)
        return ExpenseCategory.fromId(labels[logits[0].indices.maxBy { logits[0][it] }])
    }

    override fun close() = model.close()
}
