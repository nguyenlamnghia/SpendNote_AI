package vn.edu.hust.spendnote

import com.google.firebase.Timestamp
import java.time.LocalDate
import java.util.UUID

enum class ExpenseCategory(val id: String, val label: Int) {
    FOOD("food", R.string.category_food), TRANSPORT("transport", R.string.category_transport),
    SHOPPING("shopping", R.string.category_shopping), EDUCATION("education", R.string.category_education),
    HEALTH("health", R.string.category_health), ENTERTAINMENT("entertainment", R.string.category_entertainment),
    HOUSING("housing", R.string.category_housing), OTHER("other", R.string.category_other);

    companion object {
        fun fromId(id: String) = entries.find { it.id == id } ?: OTHER
    }
}

data class ExpenseDraft(
    val original: Expense? = null,
    val id: String = original?.id ?: UUID.randomUUID().toString(),
    val amount: String = original?.amountVnd?.toString().orEmpty(),
    val description: String = original?.description.orEmpty(),
    val date: String = (original?.date ?: LocalDate.now()).toString(),
    val category: ExpenseCategory = ExpenseCategory.fromId(original?.categoryId.orEmpty()),
    val createdAt: Timestamp? = original?.createdAt,
    val confirmDelete: Boolean = false
) {
    val validAmount get() = amount.toLongOrNull()?.let { it > 0 } == true && amount.all { it in '0'..'9' }
    val validDate get() = date.length == 10 && runCatching { LocalDate.parse(date).toString() == date }.getOrDefault(false)

    /** Compute edits against what the user opened, including when a remote edit arrived meanwhile. */
    fun fields(): Map<String, Any> = buildMap {
        val value = amount.toLong()
        if (original?.amountVnd != value) put("amountVnd", value)
        if (original?.description != description) put("description", description)
        if (original?.date?.toString() != date) put("expenseDate", date)
        if (original?.categoryId != category.id) put("categoryId", category.id)
    }

    fun reflectedIn(snapshot: LedgerState.Snapshot): Boolean {
        val row = snapshot.expenses.find { it.id == id }
        if (confirmDelete) return row == null
        if (row == null) return false
        return (original?.amountVnd == amount.toLong() || row.amountVnd == amount.toLong()) &&
            (original?.description == description || row.description == description) &&
            (original?.date?.toString() == date || row.date.toString() == date) &&
            (original?.categoryId == category.id || row.categoryId == category.id)
    }
}
