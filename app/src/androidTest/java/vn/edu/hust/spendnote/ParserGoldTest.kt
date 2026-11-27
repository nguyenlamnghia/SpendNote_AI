package vn.edu.hust.spendnote

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ParserGoldTest {
    @Test fun gold() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val gold = assets.open("parser_gold.json").bufferedReader().use { JSONObject(it.readText()) }
        val date = LocalDate.parse(gold.getString("referenceDate"))
        val cases = gold.getJSONArray("cases")
        val failures = mutableListOf<String>()
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val rows = ExpenseParser.parse(case.getString("input"), date)
            val expected = case.getJSONArray("expected")
            val ok = rows.size == expected.length() && rows.withIndex().all { (j,row) ->
                val e = expected.getJSONObject(j)
                row.description.equals(e.getString("description"),ignoreCase=true) &&
                    row.amount == (if (e.isNull("amountVnd")) null else e.getLong("amountVnd")) &&
                    row.date?.toString() == (if (e.isNull("expenseDate")) null else e.getString("expenseDate"))
            }
            if (!ok) failures.add(case.getString("id") + ": " + rows)
        }
        assertEquals(25,cases.length())
        assertEquals(failures.toString(),emptyList<String>(),failures)
    }
}
