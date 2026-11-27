package vn.edu.hust.spendnote

import android.view.View
import android.text.InputType
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import vn.edu.hust.spendnote.databinding.ExpenseEditorBinding

class ExpenseEditor(val ui: ExpenseEditorBinding, initial: ExpenseDraft, private val session: SessionViewModel) {
    val id = initial.id
    private val context = ui.root.context

    init {
        ui.root.isSaveFromParentEnabled = false
        ViewCompat.setAccessibilityHeading(ui.editorTitle, true)
        // Numeric keyboard; keep pasted text intact so invalid amounts cannot silently change value.
        ui.editAmount.setRawInputType(InputType.TYPE_CLASS_NUMBER)
        ui.editAmount.setText(initial.amount)
        ui.editDescription.setText(initial.description)
        ui.editDate.setText(initial.date)
        val categories = ExpenseCategory.entries
        ui.editCategory.adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item,
            categories.map { context.getString(it.label) })
        ui.editCategory.setSelection(initial.category.ordinal)
        ui.editCategory.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, rowId: Long) {
                session.changeDraft(id) { it.copy(category = categories[position]) }
            }
        }
        ui.editAmount.doAfterTextChanged { text -> session.changeDraft(id) { it.copy(amount = text.toString()) } }
        ui.editDescription.doAfterTextChanged { text -> session.changeDraft(id) { it.copy(description = text.toString()) } }
        ui.editDate.doAfterTextChanged { text -> session.changeDraft(id) { it.copy(date = text.toString()) } }
        ui.saveExpense.setOnClickListener { session.submitExpense() }
        ui.cancelExpense.setOnClickListener { session.closeEditor() }
        ui.deleteExpense.setOnClickListener { session.changeDraft(id) { it.copy(confirmDelete = true) } }
    }

    fun show(draft: ExpenseDraft, submitting: Boolean) {
        val deleting = draft.confirmDelete
        ui.editorTitle.setText(when {
            deleting -> R.string.delete_expense
            draft.original != null -> R.string.edit_expense
            else -> R.string.new_expense
        })
        ui.fields.isVisible = !deleting
        listOf(ui.editAmount, ui.editDescription, ui.editDate, ui.editCategory).forEach { it.isEnabled = !submitting }
        val message = when {
            submitting -> context.getString(R.string.saving_expense)
            deleting -> requireNotNull(draft.original).let {
                context.getString(R.string.delete_question, it.description, context.vnd(it.amountVnd), it.date.toString())
            }
            draft.amount.isNotEmpty() && !draft.validAmount -> context.getString(R.string.invalid_amount)
            !draft.validDate -> context.getString(R.string.invalid_date)
            else -> null
        }
        ui.editorMessage.text = message
        ui.editorMessage.isVisible = message != null
        ui.saveExpense.setText(if (deleting) R.string.confirm_delete else R.string.save_expense)
        ui.saveExpense.isEnabled = !submitting && (deleting || draft.validAmount && draft.validDate)
        ui.deleteExpense.isVisible = draft.original != null && !deleting && !submitting
        ui.cancelExpense.setText(if (deleting) R.string.keep_expense else R.string.cancel_expense)
        ui.cancelExpense.isEnabled = !submitting
    }
}
