package vn.edu.hust.spendnote

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import vn.edu.hust.spendnote.databinding.ExpenseDayBinding
import vn.edu.hust.spendnote.databinding.ExpenseItemBinding
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface ExpenseRow {
    data class Day(val date: LocalDate) : ExpenseRow
    data class Item(val expense: Expense) : ExpenseRow
}

fun Context.vnd(value: Number): String = getString(
    R.string.currency_vnd, NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value)
)

class ExpenseAdapter(private val onOpen: (Expense) -> Unit) : ListAdapter<ExpenseRow, RecyclerView.ViewHolder>(Diff) {
    private object Diff : DiffUtil.ItemCallback<ExpenseRow>() {
        override fun areItemsTheSame(oldItem: ExpenseRow, newItem: ExpenseRow) = when {
            oldItem is ExpenseRow.Item && newItem is ExpenseRow.Item -> oldItem.expense.id == newItem.expense.id
            else -> oldItem == newItem
        }
        override fun areContentsTheSame(oldItem: ExpenseRow, newItem: ExpenseRow) = oldItem == newItem
    }

    private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private class DayHolder(val ui: ExpenseDayBinding) : RecyclerView.ViewHolder(ui.root)
    private class ItemHolder(val ui: ExpenseItemBinding) : RecyclerView.ViewHolder(ui.root)

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is ExpenseRow.Day -> R.layout.expense_day
        is ExpenseRow.Item -> R.layout.expense_item
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == R.layout.expense_day) {
            DayHolder(ExpenseDayBinding.inflate(inflater, parent, false)).also {
                ViewCompat.setAccessibilityHeading(it.itemView, true)
            }
        } else ItemHolder(ExpenseItemBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is ExpenseRow.Day -> (holder as DayHolder).ui.root.text = dayFormat.format(row.date)
            is ExpenseRow.Item -> with((holder as ItemHolder).ui) {
                val expense = row.expense
                val catText = root.context.getString(ExpenseCategory.fromId(expense.categoryId).label)
                val moneyText = root.context.vnd(expense.amountVnd)
                description.text = expense.description
                category.text = catText
                root.setOnClickListener { onOpen(expense) }
                amount.text = moneyText
                pending.isVisible = expense.pending
                root.contentDescription = root.context.getString(
                    if (expense.pending) R.string.a11y_expense_item_pending else R.string.a11y_expense_item,
                    expense.description.ifBlank { catText },
                    catText,
                    moneyText
                )
            }
        }
    }
}
