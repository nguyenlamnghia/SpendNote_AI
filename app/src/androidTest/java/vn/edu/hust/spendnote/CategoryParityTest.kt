package vn.edu.hust.spendnote

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryParityTest {
    @Test fun matchesPython() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val cases = inst.context.assets.open("category-parity.json").bufferedReader().use { JSONArray(it.readText()) }
        assertEquals(10, cases.length())
        CategoryClassifier(inst.targetContext.assets).use { model ->
            for (i in 0 until cases.length()) {
                val row = cases.getJSONObject(i)
                assertEquals(row.getString("text"), row.getString("label"), model.predict(row.getString("text")).id)
            }
        }
    }
}
