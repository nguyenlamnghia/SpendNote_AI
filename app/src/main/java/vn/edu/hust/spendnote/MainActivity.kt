package vn.edu.hust.spendnote

import android.os.Bundle
import android.os.Parcelable
import androidx.core.os.BundleCompat
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import vn.edu.hust.spendnote.databinding.AuthFormBinding
import vn.edu.hust.spendnote.databinding.ExpenseEditorBinding
import vn.edu.hust.spendnote.databinding.LedgerShellBinding

class MainActivity : ComponentActivity() {
    private val session: SessionViewModel by viewModels()
    private var form: AuthFormBinding? = null
    private var shell: LedgerShellBinding? = null
    private var visibleUid: String? = null
    private var visibleForm: AuthForm? = null
    private var ledgerContent: LedgerContent? = null
    private var editor: ExpenseEditor? = null
    private var historyOwner: String? = null
    private var historyPosition: Parcelable? = null

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            val state = session.state.value
            when {
                state.editor != null -> if (!state.submitting) session.closeEditor()
                state.busy -> session.cancelSignOut()
                state.uid != null -> session.selectTab(LedgerTab.HOME)
                else -> session.changeForm(AuthForm.LOGIN, form?.email?.text.toString())
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let {
            historyOwner = it.getString("history.uid")
            historyPosition = BundleCompat.getParcelable(it, "history.scroll", Parcelable::class.java)
        }
        onBackPressedDispatcher.addCallback(this, back)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                session.state.collect { state ->
                    back.isEnabled = state.editor != null || state.busy || state.form != AuthForm.LOGIN || state.tab != LedgerTab.HOME
                    if (state.uid == null) showAuth(state) else showLedger(state)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (session.state.value.tab == LedgerTab.HISTORY && visibleUid != null) {
            outState.putString("history.uid", visibleUid)
            outState.putParcelable("history.scroll", ledgerContent?.savePosition())
        }
        form?.let {
            session.formEmail = it.email.text.toString()
            session.formPassword = it.password.text.toString()
        }
        super.onSaveInstanceState(outState)
    }

    private fun showAuth(state: SessionState) {
        val rebuild = form == null || visibleForm != state.form
        if (rebuild) {
            editor = null
            shell = null
            ledgerContent = null
            historyOwner = null
            historyPosition = null
            visibleUid = null
            visibleForm = state.form
            form = AuthFormBinding.inflate(layoutInflater).also { ui ->
                ui.root.isSaveFromParentEnabled = false
                setContentView(ui.root)
                ui.email.setText(session.formEmail)
                ui.password.setText(session.formPassword)
                ui.submit.setOnClickListener {
                    getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(ui.root.windowToken, 0)
                    session.submit(ui.email.text.toString(), ui.password.text.toString())
                }
                ui.password.setOnEditorActionListener { _, action, _ ->
                    action == EditorInfo.IME_ACTION_DONE && ui.submit.performClick()
                }
                ui.changeForm.setOnClickListener {
                    val next = if (state.form == AuthForm.LOGIN) AuthForm.REGISTER else AuthForm.LOGIN
                    session.changeForm(next, ui.email.text.toString())
                }
                ui.forgot.setOnClickListener { session.changeForm(AuthForm.RESET, ui.email.text.toString()) }
            }
        }
        val ui = checkNotNull(form)
        val reset = state.form == AuthForm.RESET
        val login = state.form == AuthForm.LOGIN
        ui.title.setText(state.form.title)
        ui.hint.isVisible = !login
        if (!login) ui.hint.setText(if (reset) R.string.reset_hint else R.string.register_hint)
        ui.password.isVisible = !reset
        ui.passwordLabel.isVisible = !reset
        ui.submit.setText(if (reset) R.string.send_reset else state.form.title)
        ui.changeForm.setText(if (login) R.string.register else R.string.back_to_login)
        ui.forgot.isVisible = login
        ui.progress.isVisible = state.busy
        listOf(ui.email, ui.password, ui.submit, ui.changeForm, ui.forgot).forEach {
            it.isEnabled = session.configured && !state.busy
        }
        val message = if (session.configured) state.message else R.string.not_configured
        ui.message.isVisible = message != null
        if (message != null) ui.message.setText(message)
    }

    private fun showLedger(state: SessionState) {
        if (shell == null || state.uid != visibleUid) {
            editor = null
            form = null
            visibleForm = null
            visibleUid = state.uid
            shell = LedgerShellBinding.inflate(layoutInflater).also { ui ->
                ui.root.isSaveFromParentEnabled = false
                setContentView(ui.root)
                ui.home.setOnClickListener { session.selectTab(LedgerTab.HOME) }
                ui.history.setOnClickListener { session.selectTab(LedgerTab.HISTORY) }
                ui.stats.setOnClickListener { session.selectTab(LedgerTab.STATS) }
                ui.account.setOnClickListener { session.selectTab(LedgerTab.ACCOUNT) }
                ui.logout.setOnClickListener { session.signOut() }
                ui.cancel.setOnClickListener { session.cancelSignOut() }
                ui.retry.setOnClickListener { session.retryLedger() }
                ui.addExpense.setOnClickListener { session.openExpense() }
                ui.reviewWrite.setOnClickListener { session.resolveFailure(true) }
                ui.dismissWrite.setOnClickListener { session.resolveFailure(false) }
                ledgerContent = LedgerContent(ui, session::openExpense).also {
                    if (historyOwner == state.uid && state.tab == LedgerTab.HISTORY) it.restorePosition = historyPosition
                }
                historyOwner = null
                historyPosition = null
            }
        }
        val ui = checkNotNull(shell)
        val draft = state.editor
        if (draft != null) {
            val activeEditor = editor?.takeIf { it.id == draft.id } ?: ExpenseEditor(
                ExpenseEditorBinding.inflate(layoutInflater), draft, session
            ).also {
                editor = it
                setContentView(it.ui.root)
            }
            activeEditor.show(draft, state.submitting)
            return
        }
        if (editor != null) {
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(editor?.ui?.root?.windowToken, 0)
            editor = null
            setContentView(ui.root)
        }
        ui.addExpense.isVisible = state.tab == LedgerTab.HOME && !state.busy
        val failure = state.failures.firstOrNull()
        val snapshot = state.ledger as? LedgerState.Snapshot
        val missing = failure?.let { it.missing || (it.draft.original != null && snapshot?.confirmed == true &&
            snapshot.expenses.none { row -> row.id == it.draft.id }) } == true
        ui.writeError.isVisible = failure != null
        ui.reviewWrite.isVisible = failure != null && !missing && !state.busy
        ui.dismissWrite.isVisible = failure != null && !state.busy
        if (failure != null) ui.writeError.text = getString(
            if (missing) R.string.expense_missing else R.string.write_error,
            failure.draft.description.ifBlank { getString(failure.draft.category.label) })
        ui.title.setText(state.tab.title)
        val active = when (state.tab) {
            LedgerTab.HOME -> ui.home
            LedgerTab.HISTORY -> ui.history
            LedgerTab.STATS -> ui.stats
            LedgerTab.ACCOUNT -> ui.account
        }
        ui.tabs.check(active.id)
        listOf(ui.home, ui.history, ui.stats, ui.account).forEach { it.isEnabled = !state.busy }
        val account = state.tab == LedgerTab.ACCOUNT
        ui.emailLabel.isVisible = account
        ui.email.isVisible = account || state.tab == LedgerTab.HOME
        ui.email.text = state.email
        ui.logout.isVisible = account && !state.busy
        ui.cancel.isVisible = account && state.busy
        ui.message.isVisible = state.message != null
        state.message?.let(ui.message::setText)
        // A locally deleted document no longer has a row on which to display pending metadata.
        val ledger = if (state.outstandingWrites > 0 && snapshot != null) snapshot.copy(pending = true) else state.ledger
        ledgerContent?.show(state.tab, ledger)
    }
}
