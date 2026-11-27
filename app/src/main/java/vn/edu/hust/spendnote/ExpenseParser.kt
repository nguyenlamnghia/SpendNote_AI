package vn.edu.hust.spendnote

import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale

data class ParsedExpense(val description: String, val amount: Long?, val date: LocalDate?)

object ExpenseParser {
    private val digits = mapOf("không" to 0, "một" to 1, "mốt" to 1, "hai" to 2, "ba" to 3,
        "bốn" to 4, "tư" to 4, "năm" to 5, "lăm" to 5, "sáu" to 6, "bảy" to 7, "bẩy" to 7,
        "tám" to 8, "chín" to 9)
    private val digit = "(?:${digits.keys.joinToString("|")})"
    private val shortTens = "(?:hai|ba|bốn|năm|sáu|bảy|bẩy|tám|chín)\\s+(?:mốt|tư|lăm)"
    private val tens = "(?:$digit\\s+(?:mươi|chục)(?:\\s+$digit)?|mười(?:\\s+$digit)?|$shortTens)"
    private val hundreds = "$digit\\s+trăm(?:\\s+(?:(?:linh|lẻ)\\s+)?(?:$tens|$digit))?"
    private val groupedInt = "[0-9]{1,3}(?:\\.[0-9]{3})+"
    private val decimalNum = "[0-9]+[.,][0-9]+"
    private val number = "(?:$groupedInt|[0-9]+|$hundreds|$tens|$digit)"
    private val smallNum = "(?:[0-9]{1,2}|$tens|$digit)"
    private val monthWord = "(?:giêng|chạp|$smallNum)"
    private val yearExpr = "(?:[0-9]{4}|hai\\s+(?:nghìn|ngàn)\\s+(?:không\\s+trăm\\s+)?(?:(?:linh|lẻ)\\s+)?(?:$tens|$digit))"
    private val thousand = "(?:nghìn|ngàn|k|ca(?!\\s+(?:trực|học|làm|sáng|chiều|tối|đêm|nước|khám|mổ)))"
    private val million = "(?:triệu|củ)"
    private val money = Regex(
        "(?<![\\p{L}\\p{N}.])(?:($decimalNum)\\s*(?:($million)|($thousand))|($number)\\s*(?:($million)(?:\\s+(rưỡi)|\\s+($number)\\s*$thousand)?|($thousand)(?:\\s+(rưỡi))?|đồng|đ)(?:\\s+đồng)?)(?![\\p{L}\\p{N}])"
    )
    private val timeOfDay = "(?:(?:lúc\\s+)?(?:sáng|trưa|chiều|tối|đêm)\\s+)"
    private val datePrefix = Regex("^(?:$timeOfDay)?(hôm nay|hôm qua|hôm kia|hôm trước|tuần trước|tuần sau|tháng trước|tháng sau|ngày mai|thứ (?:hai|ba|tư|năm|sáu|bảy)|chủ nhật)\\b\\s*")
    private val explicitDateWord = Regex("^(?:$timeOfDay)?(?:ngày\\s+|mùng\\s+|mồng\\s+)($smallNum)\\s+tháng\\s+($monthWord)(?:\\s+năm\\s+($yearExpr))?\\b\\s*")
    private val explicitDateSlash = Regex("^(?:$timeOfDay)?(?:ngày\\s+)?([0-9]{1,2})[/-]([0-9]{1,2})(?:[/-]([0-9]{4}))?\\b\\s*")
    private val missingNumber = Regex("(?<![\\p{L}\\p{N}])(?:$hundreds|$tens)$")
    private val trailingCostWord = Regex("(?:^|\\s+)hết(?:\\s+(?:mười|$digit))?$")

    private fun readMonth(raw: String): Int? = when (raw) {
        "giêng" -> 1
        "chạp" -> 12
        else -> readNumber(raw)?.toInt()
    }

    private fun readYear(raw: String): Int? {
        if (raw.isEmpty()) return null
        if (raw.first().isDigit()) return raw.toIntOrNull()
        val tail = raw.replaceFirst(Regex("^hai\\s+(?:nghìn|ngàn)\\s+(?:không\\s+trăm\\s+)?(?:(?:linh|lẻ)\\s+)?"), "")
        val offset = readNumber(tail)?.toInt() ?: return null
        return 2000 + offset
    }

    private fun resolveCalendarDate(dayRaw: String, monthRaw: String, yearRaw: String, reference: LocalDate): LocalDate? {
        val d = readNumber(dayRaw)?.toInt() ?: return null
        val m = readMonth(monthRaw) ?: return null
        val y = if (yearRaw.isEmpty()) reference.year else readYear(yearRaw) ?: return null
        return runCatching { LocalDate.of(y, m, d) }.getOrNull()
    }

    private fun readNumber(raw: String): Long? {
        if (raw.first().isDigit()) return raw.replace(".", "").toLongOrNull()
        val words = raw.split(Regex("\\s+"))
        if (words.size == 2 && words[0] in digits && words[1] in setOf("mốt", "tư", "lăm")) {
            return (digits.getValue(words[0]) * 10 + digits.getValue(words[1])).toLong()
        }
        var value = 0
        var unit = 0
        for (word in words) {
            when (word) {
                "trăm" -> { value += unit * 100; unit = 0 }
                "mươi", "chục" -> { value += unit * 10; unit = 0 }
                "mười" -> value += 10
                "linh", "lẻ" -> Unit
                else -> unit = digits.getValue(word)
            }
        }
        return (value + unit).toLong()
    }

    private fun amount(match: MatchResult): Long? {
        val g = match.groupValues
        if (g[1].isNotEmpty()) {
            val value = g[1].replace(',', '.').toDoubleOrNull() ?: return null
            val scale = if (g[2].isNotEmpty()) 1_000_000.0 else 1_000.0
            return Math.round(value * scale).takeIf { it > 0L }
        }
        val n = readNumber(g[4]) ?: return null
        val scale = when {
            g[5].isNotEmpty() -> 1_000_000L
            g[8].isNotEmpty() -> 1_000L
            else -> 1L
        }
        val halfBonus = when {
            g[6].isNotEmpty() -> 500_000L
            g[9].isNotEmpty() -> 500L
            else -> 0L
        }
        val rest = if (g[7].isEmpty()) 0L else readNumber(g[7]) ?: return null
        return try {
            val base = Math.addExact(Math.multiplyExact(n, scale), Math.multiplyExact(rest, 1_000L))
            Math.addExact(base, halfBonus).takeIf { it > 0L }
        } catch (_: ArithmeticException) { null }
    }

    fun parse(transcript: String, reference: LocalDate): List<ParsedExpense> {
        var day: LocalDate? = reference
        val rows = mutableListOf<ParsedExpense>()
        fun append(raw: String, value: Long?) {
            var desc = raw.trim().replaceFirst(Regex("^(?:và|rồi)\\s+"), "")
            val explicitWord = explicitDateWord.find(desc)
            val explicitSlash = if (explicitWord == null) explicitDateSlash.find(desc) else null
            val prefix = if (explicitWord == null && explicitSlash == null) datePrefix.find(desc) else null
            if (explicitWord != null) {
                day = resolveCalendarDate(
                    explicitWord.groupValues[1],
                    explicitWord.groupValues[2],
                    explicitWord.groupValues[3],
                    reference
                )
                desc = desc.substring(explicitWord.range.last + 1).trim()
            } else if (explicitSlash != null) {
                day = resolveCalendarDate(
                    explicitSlash.groupValues[1],
                    explicitSlash.groupValues[2],
                    explicitSlash.groupValues[3],
                    reference
                )
                desc = desc.substring(explicitSlash.range.last + 1).trim()
            } else if (prefix != null) {
                day = when (prefix.groupValues[1]) {
                    "hôm nay" -> reference
                    "hôm qua" -> reference.minusDays(1)
                    "hôm kia" -> reference.minusDays(2)
                    else -> null
                }
                desc = desc.substring(prefix.range.last + 1).trim()
            }
            desc = desc.removeSuffix("chưa nhớ giá").trim().replace(trailingCostWord, "").trim()
            if (value == null) desc = desc.replace(missingNumber, "").trim()
            val time = Regex("^lúc\\s+[0-9]+\\s+giờ\\s+").find(desc)
            if (time != null) desc = desc.substring(time.range.last + 1) + " " + time.value.trim()
            desc = desc.replaceFirst(Regex("^đổ\\s+(?=xăng)"), "")
            desc = desc.replaceFirst(Regex("^(?:$timeOfDay)?(?:mua|ăn|uống|trả)\\s+"), "")
            if (desc.isNotEmpty() || value != null) rows += ParsedExpense(desc, value, day)
        }
        val text = Normalizer.normalize(transcript.lowercase(Locale.ROOT), Normalizer.Form.NFC)
        for (part in text.trim().trimEnd('.', '!', '?').split(Regex("(?:(?<![0-9]),|,(?![0-9])|[;\\n])+"))) {
            var start = 0
            for (match in money.findAll(part)) {
                append(part.substring(start, match.range.first), amount(match))
                start = match.range.last + 1
            }
            val tail = part.substring(start).trim()
            if (tail.isNotEmpty()) append(tail, null)
        }
        return rows
    }
}
