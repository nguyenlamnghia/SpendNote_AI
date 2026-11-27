package vn.edu.hust.spendnote

import java.math.BigInteger
import java.text.Normalizer
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

data class HistoryFilter(
    val query: String = "",
    val month: YearMonth? = null,
    val category: ExpenseCategory? = null
) {
    val active: Boolean get() = query.isNotBlank() || month != null || category != null

    fun apply(expenses: List<Expense>): List<Expense> {
        val trimmed = query.trim()
        val lowerQuery = trimmed.lowercase(Locale.ROOT)
        val foldedQuery = foldVietnamese(trimmed)
        val matchFolded = trimmed.isNotEmpty() && foldedQuery == lowerQuery
        return expenses.filter { expense ->
            if (month != null && YearMonth.from(expense.date) != month) return@filter false
            if (category != null && expense.categoryId != category.id) return@filter false
            if (trimmed.isEmpty()) return@filter true
            if (matchFolded) {
                foldVietnamese(expense.description).contains(foldedQuery)
            } else {
                expense.description.lowercase(Locale.ROOT).contains(lowerQuery)
            }
        }
    }
}

data class CategoryBreakdown(
    val category: ExpenseCategory,
    val totalVnd: BigInteger,
    val count: Int,
    val percent: Int
)

data class MonthSummary(
    val month: YearMonth,
    val totalVnd: BigInteger,
    val count: Int,
    val categories: List<CategoryBreakdown>,
    val budget: Budget?
) {
    val remainingVnd: BigInteger? get() = budget?.let { it.limitVnd.toBigInteger() - totalVnd }
    val overBudget: Boolean get() = remainingVnd?.let { it < BigInteger.ZERO } == true
    val overByVnd: BigInteger? get() = if (overBudget) remainingVnd?.abs() else null
    val budgetProgress: Int
        get() {
            val limit = budget?.limitVnd ?: return 0
            if (limit <= 0L || totalVnd <= BigInteger.ZERO) return 0
            return ((totalVnd * BigInteger.valueOf(100)) / limit.toBigInteger())
                .toInt()
                .coerceIn(1, 100)
        }
}

fun availableMonths(
    expenses: List<Expense>,
    selected: YearMonth? = null,
    today: LocalDate = LocalDate.now()
): List<YearMonth> = buildSet {
    add(YearMonth.from(today))
    if (selected != null) add(selected)
    for (expense in expenses) add(YearMonth.from(expense.date))
}.sortedDescending()

fun summarizeMonth(
    month: YearMonth,
    expenses: List<Expense>,
    budget: Budget?
): MonthSummary {
    val inMonth = expenses.filter { YearMonth.from(it.date) == month }
    val total = inMonth.fold(BigInteger.ZERO) { acc, item -> acc + item.amountVnd.toBigInteger() }
    val grouped = inMonth.groupBy { ExpenseCategory.fromId(it.categoryId) }
    val half = total / BigInteger.TWO
    val breakdown = grouped.map { (category, items) ->
        val catTotal = items.fold(BigInteger.ZERO) { acc, item -> acc + item.amountVnd.toBigInteger() }
        val pct = if (total > BigInteger.ZERO) {
            ((catTotal * BigInteger.valueOf(100) + half) / total).toInt().coerceIn(1, 100)
        } else 0
        CategoryBreakdown(category = category, totalVnd = catTotal, count = items.size, percent = pct)
    }.sortedWith(compareByDescending<CategoryBreakdown> { it.totalVnd }.thenBy { it.category.ordinal })
    return MonthSummary(
        month = month,
        totalVnd = total,
        count = inMonth.size,
        categories = breakdown,
        budget = budget
    )
}

fun parsePositiveVnd(input: String): Long? {
    val trimmed = input.trim()
    if (trimmed.isEmpty() || !trimmed.all { it in '0'..'9' }) return null
    return trimmed.toLongOrNull()?.takeIf { it > 0L }
}

private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")

internal fun foldVietnamese(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(combiningMarks, "")
        .replace('đ', 'd')
