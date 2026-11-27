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

    @Test fun spokenVariants() {
        val ref = LocalDate.of(2026, 3, 1)
        val cases = listOf(
            "Mua giày 550.000đ" to 550_000L,
            "Trả tiền nhà một triệu rưỡi" to 1_500_000L,
            "Đóng tiền phòng 2,5 triệu" to 2_500_000L,
            "Đổ xăng năm chục nghìn" to 50_000L,
            "Mua đồ ăn vặt hai chục k" to 20_000L,
            "Ăn trưa hết năm mươi ca" to 50_000L,
            "Gửi xe năm ca" to 5_000L,
            "Trực hai ca sáng hết 40 nghìn" to 40_000L,
            "Ăn phở bốn lăm nghìn" to 45_000L,
            "Lúc tối ăn nem hết bốn mươi nghìn" to 40_000L
        )
        for ((input, expectedAmount) in cases) {
            val rows = ExpenseParser.parse(input, ref)
            assertEquals("Expected 1 item for: $input", 1, rows.size)
            assertEquals("Amount mismatch for: $input", expectedAmount, rows.single().amount)
            assertEquals(ref, rows.single().date)
        }
    }

    @Test fun explicitCalendarDates() {
        val ref = LocalDate.of(2026, 11, 27)
        val cases = listOf(
            Triple("Ngày 12 tháng 11 ăn trưa hết 50 nghìn", 50_000L, LocalDate.of(2026, 11, 12)),
            Triple("Ngày mười hai tháng mười một ăn trưa hết năm mươi ca", 50_000L, LocalDate.of(2026, 11, 12)),
            Triple("Mùng 5 tháng 11 mua sách 120k", 120_000L, LocalDate.of(2026, 11, 5)),
            Triple("Ngày 25 tháng 12 năm 2025 mua quà 200k", 200_000L, LocalDate.of(2025, 12, 25)),
            Triple("12/11 uống cà phê 35k", 35_000L, LocalDate.of(2026, 11, 12)),
            Triple("Sáng hôm qua ăn phở hết mười bốn mươi nghìn", 40_000L, LocalDate.of(2026, 11, 26)),
            Triple("Hôm trước mua sách 80 nghìn", 80_000L, null),
            Triple("Ngày 31 tháng 2 ăn phở 45k", 45_000L, null)
        )
        for ((input, expectedAmount, expectedDate) in cases) {
            val rows = ExpenseParser.parse(input, ref)
            assertEquals("Expected 1 item for: $input", 1, rows.size)
            assertEquals("Amount mismatch for: $input", expectedAmount, rows.single().amount)
            assertEquals("Date mismatch for: $input", expectedDate, rows.single().date)
        }
    }
}
