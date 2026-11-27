package vn.edu.hust.spendnote

import android.content.res.ColorStateList
import android.os.Parcelable
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import vn.edu.hust.spendnote.databinding.LedgerShellBinding
import vn.edu.hust.spendnote.databinding.StatsCategoryRowBinding
import java.time.LocalDate
import java.time.YearMonth

/** One adapter per signed-in shell. Never reuse a previous user's diff or scroll state. */
class LedgerContent(private val ui: LedgerShellBinding, private val session: SessionViewModel) {
    private val context = ui.root.context
    private val adapter = ExpenseAdapter(session::openExpense)
    private val layout = LinearLayoutManager(context)
    private var bindingUi = false
    private var monthOptions: List<YearMonth?> = emptyList()
    private val categoryOptions: List<ExpenseCategory?> = listOf(null) + ExpenseCategory.entries
    private var renderedCategories: List<CategoryBreakdown>? = null
    var restorePosition: Parcelable? = null
    fun savePosition(): Parcelable? = layout.onSaveInstanceState()

    init {
        ui.expenses.layoutManager = layout
        ui.expenses.adapter = adapter
        ui.budgetInput.setRawInputType(InputType.TYPE_CLASS_NUMBER)

        ui.historySearch.doAfterTextChanged { text ->
            if (!bindingUi) session.setHistoryQuery(text?.toString().orEmpty())
        }
        ui.historyCategory.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            categoryOptions.map { it?.let(ExpenseCategory::label)?.let(context::getString) ?: context.getString(R.string.filter_all_categories) }
        )
        ui.historyCategory.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, rowId: Long) {
                if (!bindingUi) session.setHistoryCategory(categoryOptions.getOrNull(position))
            }
        }
        ui.historyMonth.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, rowId: Long) {
                if (!bindingUi) session.setHistoryMonth(monthOptions.getOrNull(position))
            }
        }
        ui.clearFilters.setOnClickListener { session.clearHistoryFilters() }

        ui.statsPrevMonth.setOnClickListener { session.shiftStatsMonth(-1) }
        ui.statsNextMonth.setOnClickListener { session.shiftStatsMonth(1) }
        ui.budgetInput.doAfterTextChanged { text ->
            if (!bindingUi) session.setBudgetDraft(text?.toString().orEmpty())
        }
        ui.saveBudget.setOnClickListener { session.saveBudget() }
        ui.deleteBudget.setOnClickListener { session.deleteBudget() }
    }

    fun show(state: SessionState, ledger: LedgerState) {
        val tab = state.tab
        val snapshot = ledger as? LedgerState.Snapshot
        val budgetSnapshot = state.budgets as? BudgetState.Snapshot
        val expenses = snapshot?.expenses.orEmpty()
        ui.retry.isVisible = ledger == LedgerState.ReadError ||
            (tab == LedgerTab.STATS && state.budgets == BudgetState.ReadError)

        val statusPending = (snapshot?.pending == true) || (tab == LedgerTab.STATS && budgetSnapshot?.pending == true)
        val status = when (ledger) {
            LedgerState.Loading -> R.string.ledger_loading
            LedgerState.ReadError -> R.string.ledger_error
            is LedgerState.Snapshot -> when {
                ledger.fromCache && expenses.isEmpty() -> R.string.ledger_cache_empty
                ledger.fromCache -> R.string.ledger_cached
                statusPending -> R.string.ledger_pending
                expenses.isEmpty() && tab != LedgerTab.ACCOUNT -> R.string.ledger_empty
                else -> R.string.ledger_confirmed
            }
        }
        ui.ledgerStatus.text = if (snapshot?.fromCache == true && statusPending) {
            context.getString(status) + " · " + context.getString(R.string.ledger_pending)
        } else context.getString(status)

        val today = LocalDate.now()
        val statsSummary = if (tab == LedgerTab.STATS) {
            summarizeMonth(state.statsMonth, expenses, budgetSnapshot?.budgets?.get(state.statsMonth))
        } else null

        val showTotal = when (tab) {
            LedgerTab.HOME -> expenses.any { it.date == today } || snapshot?.confirmed == true
            LedgerTab.STATS -> (statsSummary?.count ?: 0) > 0 || snapshot?.confirmed == true
            else -> false
        }
        ui.total.isVisible = showTotal
        if (showTotal) {
            if (tab == LedgerTab.HOME) {
                val amount = context.vnd(expenses.filter { it.date == today }.sumOf { it.amountVnd.toBigInteger() })
                ui.total.text = context.getString(R.string.ledger_today, amount)
            } else if (statsSummary != null) {
                val amount = context.vnd(statsSummary.totalVnd)
                ui.total.text = context.getString(
                    R.string.ledger_month,
                    statsSummary.month.monthValue,
                    statsSummary.month.year,
                    amount
                )
            }
        }

        ui.historyControls.isVisible = tab == LedgerTab.HISTORY
        ui.statsSection.isVisible = tab == LedgerTab.STATS

        if (tab == LedgerTab.HISTORY) {
            syncHistoryControls(state.historyFilter, expenses)
        }
        if (tab == LedgerTab.STATS && statsSummary != null) {
            showStats(state, snapshot, statsSummary)
        }

        val visible = when (tab) {
            LedgerTab.HOME -> expenses.take(5)
            LedgerTab.HISTORY -> state.historyFilter.apply(expenses)
            else -> emptyList()
        }
        ui.historyFilterEmpty.isVisible = tab == LedgerTab.HISTORY &&
            expenses.isNotEmpty() && visible.isEmpty() && state.historyFilter.active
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

    private fun syncHistoryControls(filter: HistoryFilter, expenses: List<Expense>) {
        bindingUi = true
        try {
            if (ui.historySearch.text.toString() != filter.query) {
                ui.historySearch.setText(filter.query)
                ui.historySearch.setSelection(filter.query.length)
            }
            val nextMonths: List<YearMonth?> = listOf(null) + availableMonths(expenses, filter.month)
            if (nextMonths != monthOptions) {
                monthOptions = nextMonths
                ui.historyMonth.adapter = ArrayAdapter(
                    context,
                    android.R.layout.simple_spinner_dropdown_item,
                    monthOptions.map { ym ->
                        ym?.let { context.getString(R.string.filter_month_option, it.monthValue, it.year) }
                            ?: context.getString(R.string.filter_all_months)
                    }
                )
            }
            val monthIndex = monthOptions.indexOf(filter.month).coerceAtLeast(0)
            if (ui.historyMonth.selectedItemPosition != monthIndex) {
                ui.historyMonth.setSelection(monthIndex, false)
            }
            val catIndex = categoryOptions.indexOf(filter.category).coerceAtLeast(0)
            if (ui.historyCategory.selectedItemPosition != catIndex) {
                ui.historyCategory.setSelection(catIndex, false)
            }
            ui.clearFilters.isVisible = filter.active
        } finally {
            bindingUi = false
        }
    }

    private fun showStats(state: SessionState, snapshot: LedgerState.Snapshot?, summary: MonthSummary) {
        ui.statsMonthLabel.text = context.getString(
            R.string.stats_month_title,
            summary.month.monthValue,
            summary.month.year
        )
        val prev = summary.month.minusMonths(1)
        val next = summary.month.plusMonths(1)
        ui.statsPrevMonth.contentDescription = context.getString(R.string.a11y_prev_month, prev.monthValue, prev.year)
        ui.statsNextMonth.contentDescription = context.getString(R.string.a11y_next_month, next.monthValue, next.year)
        ui.statsEmptyMonth.isVisible = summary.count == 0 && snapshot?.confirmed == true

        val budget = summary.budget
        ui.budgetPending.isVisible = budget?.pending == true
        val accent = context.getColor(R.color.accent)
        val ink = context.getColor(R.color.ink)
        val warning = 0xFF98392C.toInt()
        when {
            state.budgets == BudgetState.ReadError -> {
                ui.budgetSummary.setText(R.string.budget_read_error)
                ui.budgetSummary.setTextColor(warning)
                ui.budgetProgress.isVisible = false
            }
            budget == null -> {
                ui.budgetSummary.setText(R.string.budget_not_set)
                ui.budgetSummary.setTextColor(ink)
                ui.budgetProgress.isVisible = false
            }
            summary.overBudget -> {
                val overText = context.vnd(requireNotNull(summary.overByVnd))
                val limitText = context.vnd(budget.limitVnd)
                ui.budgetSummary.text = context.getString(R.string.budget_over, limitText, overText)
                ui.budgetSummary.setTextColor(warning)
                ui.budgetProgress.isVisible = true
                ui.budgetProgress.progress = 100
                ui.budgetProgress.progressTintList = ColorStateList.valueOf(warning)
                ui.budgetProgress.contentDescription = context.getString(
                    R.string.a11y_budget_progress_over,
                    overText,
                    context.vnd(summary.totalVnd),
                    limitText
                )
            }
            else -> {
                val remainText = context.vnd(requireNotNull(summary.remainingVnd))
                ui.budgetSummary.text = context.getString(
                    R.string.budget_remaining,
                    context.vnd(budget.limitVnd),
                    remainText
                )
                ui.budgetSummary.setTextColor(ink)
                ui.budgetProgress.isVisible = true
                ui.budgetProgress.progress = summary.budgetProgress
                ui.budgetProgress.progressTintList = ColorStateList.valueOf(accent)
                ui.budgetProgress.contentDescription = context.getString(
                    R.string.a11y_budget_progress_ok,
                    summary.budgetProgress,
                    remainText
                )
            }
        }

        val desiredInput = state.budgetDraft ?: budget?.limitVnd?.toString().orEmpty()
        bindingUi = true
        try {
            if (ui.budgetInput.text.toString() != desiredInput) {
                ui.budgetInput.setText(desiredInput)
                ui.budgetInput.setSelection(desiredInput.length)
            }
        } finally {
            bindingUi = false
        }
        val editable = !state.busy && !state.savingBudget
        ui.budgetInput.isEnabled = editable
        ui.saveBudget.isEnabled = editable
        ui.deleteBudget.isVisible = budget != null
        ui.deleteBudget.isEnabled = editable
        ui.statsPrevMonth.isEnabled = editable
        ui.statsNextMonth.isEnabled = editable
        ui.budgetMessage.isVisible = state.budgetMessage != null
        state.budgetMessage?.let(ui.budgetMessage::setText)

        ui.statsCategoriesSection.isVisible = summary.categories.isNotEmpty()
        summary.categories.firstOrNull()?.let { top ->
            ui.statsChartSummary.text = context.getString(
                R.string.stats_chart_summary,
                summary.count,
                summary.categories.size,
                context.getString(top.category.label),
                top.percent
            )
        }
        if (renderedCategories != summary.categories) {
            renderedCategories = summary.categories
            ui.statsCategories.removeAllViews()
            val inflater = LayoutInflater.from(context)
            for (row in summary.categories) {
                val item = StatsCategoryRowBinding.inflate(inflater, ui.statsCategories, false)
                val catLabel = context.getString(row.category.label)
                val amountText = context.vnd(row.totalVnd)
                item.categoryName.text = context.getString(R.string.stats_category_count, catLabel, row.count)
                item.categoryAmount.text = context.getString(R.string.stats_category_amount, amountText, row.percent)
                item.categoryBar.progress = row.percent
                ViewCompat.setScreenReaderFocusable(item.root, true)
                item.root.contentDescription = context.getString(
                    R.string.a11y_category_row,
                    catLabel,
                    amountText,
                    row.percent,
                    row.count
                )
                ui.statsCategories.addView(item.root)
            }
        }
    }
}
