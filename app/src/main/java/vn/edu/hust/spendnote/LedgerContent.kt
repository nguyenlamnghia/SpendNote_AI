package vn.edu.hust.spendnote

import android.os.Parcelable
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import vn.edu.hust.spendnote.databinding.LedgerShellBinding
import java.time.LocalDate
import java.time.YearMonth

/** One adapter per signed-in shell. Never reuse a previous user's diff or scroll state. */
class LedgerContent(private val ui: LedgerShellBinding, onOpen: (Expense) -> Unit) {
    private val context = ui.root.context
    private val adapter = ExpenseAdapter(onOpen)
    private val layout = LinearLayoutManager(context)
    var restorePosition: Parcelable? = null
    fun savePosition(): Parcelable? = layout.onSaveInstanceState()

    init {
        ui.expenses.layoutManager = layout
        ui.expenses.adapter = adapter
    }

    fun show(tab: LedgerTab, state: LedgerState) {
        val snapshot = state as? LedgerState.Snapshot
        val expenses = snapshot?.expenses.orEmpty()
        ui.retry.isVisible = state == LedgerState.ReadError
        val status = when (state) {
            LedgerState.Loading -> R.string.ledger_loading
            LedgerState.ReadError -> R.string.ledger_error
            is LedgerState.Snapshot -> when {
                state.fromCache && expenses.isEmpty() -> R.string.ledger_cache_empty
                state.fromCache -> R.string.ledger_cached
                state.pending -> R.string.ledger_pending
                expenses.isEmpty() && tab != LedgerTab.ACCOUNT -> R.string.ledger_empty
                else -> R.string.ledger_confirmed
            }
        }
        ui.ledgerStatus.text = if (snapshot?.fromCache == true && snapshot.pending) {
            context.getString(status) + " · " + context.getString(R.string.ledger_pending)
        } else context.getString(status)

        val today = LocalDate.now()
        val period = when (tab) {
            LedgerTab.HOME -> expenses.filter { it.date == today }
            LedgerTab.STATS -> expenses.filter { YearMonth.from(it.date) == YearMonth.from(today) }
            else -> null
        }
        ui.total.isVisible = period != null && (period.isNotEmpty() || snapshot?.confirmed == true)
        if (period != null && ui.total.isVisible) {
            val amount = context.vnd(period.sumOf { it.amountVnd.toBigInteger() })
            ui.total.text = if (tab == LedgerTab.HOME) context.getString(R.string.ledger_today, amount)
                else context.getString(R.string.ledger_month, today.monthValue, today.year, amount)
        }

        val visible = when (tab) {
            LedgerTab.HOME -> expenses.take(5)
            LedgerTab.HISTORY -> expenses
            else -> emptyList()
        }
        ui.expenses.isVisible = visible.isNotEmpty()
        val rows = buildList {
            var lastDay: LocalDate? = null
            for (expense in visible) {
                if (expense.date != lastDay) add(ExpenseRow.Day(expense.date))
                add(ExpenseRow.Item(expense))
                lastDay = expense.date
            }
        }
        adapter.submitList(rows) {
            if (rows.isNotEmpty() && tab == LedgerTab.HISTORY) {
                restorePosition?.let { layout.onRestoreInstanceState(it) }
                restorePosition = null
            }
        }
    }
}
