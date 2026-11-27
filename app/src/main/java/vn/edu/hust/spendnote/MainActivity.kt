package vn.edu.hust.spendnote

import android.os.Build
import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.view.View
import android.widget.PopupMenu
import android.os.Parcelable
import androidx.core.os.BundleCompat
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import vn.edu.hust.spendnote.databinding.AuthFormBinding
import vn.edu.hust.spendnote.databinding.ExpenseEditorBinding
import vn.edu.hust.spendnote.databinding.LedgerShellBinding
import vn.edu.hust.spendnote.databinding.VoiceReviewBinding

class MainActivity : ComponentActivity() {
    private val session: SessionViewModel by viewModels()
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        session.micPermission(it)
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        session.notificationPermission(it)
    }
    private var form: AuthFormBinding? = null
    private var shell: LedgerShellBinding? = null
    private var visibleUid: String? = null
    private var visibleForm: AuthForm? = null
    private var ledgerContent: LedgerContent? = null
    private var editor: ExpenseEditor? = null
    private var reviewScreen: ReviewScreen? = null
    private var historyOwner: String? = null
    private var historyPosition: Parcelable? = null

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            val state = session.state.value
            when {
                state.editor != null -> if (!state.submitting) session.closeEditor()
                state.review != null -> session.cancelReview()
                state.voice != VoiceState.Idle -> session.cancelVoice()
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
                    back.isEnabled = state.review != null || state.editor != null || state.voice != VoiceState.Idle || state.busy ||
                        state.form != AuthForm.LOGIN || state.tab != LedgerTab.HOME
                    if (state.uid == null) showAuth(state) else showLedger(state)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        session.refreshReminder()
    }

    override fun onStop() {
        if (!isChangingConfigurations) session.leaveForeground()
        super.onStop()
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
            reviewScreen = null
            editor = null
            shell = null
            ledgerContent = null
            historyOwner = null
            historyPosition = null
            visibleUid = null
            visibleForm = state.form
            form = AuthFormBinding.inflate(layoutInflater).also { ui ->
                ui.root.isSaveFromParentEnabled = false
                ViewCompat.setAccessibilityHeading(ui.title, true)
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
            reviewScreen = null
            editor = null
            form = null
            visibleForm = null
            visibleUid = state.uid
            shell = LedgerShellBinding.inflate(layoutInflater).also { ui ->
                ui.root.isSaveFromParentEnabled = false
                ViewCompat.setAccessibilityHeading(ui.title, true)
                ViewCompat.setAccessibilityHeading(ui.statsCategoriesTitle, true)
                ui.sampleWav.contentDescription = getString(R.string.a11y_sample_wav)
                ui.cancelVoice.contentDescription = getString(R.string.a11y_cancel_voice)
                setContentView(ui.root)
                ui.home.setOnClickListener { session.selectTab(LedgerTab.HOME) }
                ui.history.setOnClickListener { session.selectTab(LedgerTab.HISTORY) }
                ui.stats.setOnClickListener { session.selectTab(LedgerTab.STATS) }
                ui.account.setOnClickListener { session.selectTab(LedgerTab.ACCOUNT) }
                ui.logout.setOnClickListener { session.signOut() }
                ui.cancel.setOnClickListener { session.cancelSignOut() }
                ui.reminderSwitch.setOnClickListener {
                    if (!ui.reminderSwitch.isChecked) {
                        session.setReminderEnabled(false)
                    } else if (Build.VERSION.SDK_INT >= 33 &&
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        ui.reminderSwitch.isChecked = false
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        session.setReminderEnabled(true)
                    }
                }
                ui.retry.setOnClickListener { session.retryLedger() }
                ui.addExpense.setOnClickListener { session.openExpense() }
                fun showSampleMenu(anchor: View) {
                    val titles = resources.getStringArray(R.array.voice_sample_titles)
                    val popup = PopupMenu(this, anchor)
                    val files = assets.list("").orEmpty().filter { it.matches(Regex("s11-[1-6]-[0-9]+\\.wav")) }.sorted()
                    for ((i, file) in files.withIndex()) {
                        val number = file.substringAfter("s11-").substringBefore('-').toInt()
                        popup.menu.add(0, i, i, titles[number - 1])
                    }
                    popup.setOnMenuItemClickListener { item ->
                        if (session.state.value.uid == state.uid) session.sampleVoice(files[item.itemId])
                        true
                    }
                    popup.show()
                }
                ui.mic.setOnClickListener {
                    if (session.state.value.voice == VoiceState.Recording) session.stopMic()
                    else if (session.requestMic(checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)) {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                ui.mic.setOnLongClickListener {
                    val v = session.state.value.voice
                    if (v == VoiceState.Idle || v is VoiceState.Text || v is VoiceState.Problem) {
                        showSampleMenu(ui.mic)
                        true
                    } else false
                }
                ui.cancelVoice.setOnClickListener { session.cancelVoice() }
                ui.sampleWav.setOnClickListener { showSampleMenu(ui.sampleWav) }
                ui.reviewWrite.setOnClickListener { session.resolveFailure(true) }
                ui.dismissWrite.setOnClickListener { session.resolveFailure(false) }
                ledgerContent = LedgerContent(ui, session).also {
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
            if (state.review != null) {
                activeEditor.ui.editorTitle.setText(R.string.review_card_title)
                activeEditor.ui.saveExpense.setText(R.string.review_apply)
            }
            return
        }
        val review = state.review
        if (review != null) {
            val page = reviewScreen ?: ReviewScreen(VoiceReviewBinding.inflate(layoutInflater), session).also { reviewScreen = it }
            if (page.ui.root.parent == null) setContentView(page.ui.root)
            editor = null
            page.show(review, state.submitting)
            return
        }
        if (editor != null || reviewScreen != null) {
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(editor?.ui?.root?.windowToken, 0)
            editor = null
            reviewScreen = null
            setContentView(ui.root)
        }
        ui.addExpense.isVisible = state.tab == LedgerTab.HOME && !state.busy
        ui.voiceControls.isVisible = ui.addExpense.isVisible
        val voice = state.voice
        val ready = voice == VoiceState.Idle || voice is VoiceState.Text || voice is VoiceState.Problem
        ui.mic.isEnabled = ready || voice == VoiceState.Recording
        ui.mic.setText(if (voice == VoiceState.Recording) R.string.voice_stop else R.string.voice_mic)
        ui.mic.backgroundTintList = ColorStateList.valueOf(
            if (voice == VoiceState.Recording) 0xFF98392C.toInt() else getColor(R.color.accent)
        )
        ui.mic.contentDescription = getString(
            when (voice) {
                VoiceState.Recording -> R.string.a11y_mic_recording
                VoiceState.Preparing, VoiceState.Recognizing -> R.string.a11y_mic_busy
                else -> R.string.a11y_mic_ready
            }
        )
        ui.sampleWav.isEnabled = ready && !state.busy
        ui.cancelVoice.isVisible = !ready && voice != VoiceState.Permission
        ui.voiceStatus.text = when (voice) {
            VoiceState.Idle, VoiceState.Permission -> null
            VoiceState.Preparing -> getString(R.string.voice_preparing)
            VoiceState.Recording -> getString(R.string.voice_recording)
            VoiceState.Recognizing -> getString(R.string.voice_recognizing)
            is VoiceState.Text -> getString(R.string.voice_transcript, voice.transcript)
            is VoiceState.Problem -> getString(voice.message)
        }
        ui.voiceStatus.isVisible = !ui.voiceStatus.text.isNullOrEmpty()
        val failure = state.failures.firstOrNull()
        val snapshot = state.ledger as? LedgerState.Snapshot
        val missing = failure?.let { it.missing || (it.draft.original != null && snapshot?.confirmed == true &&
            snapshot.expenses.none { row -> row.id == it.draft.id }) } == true
        val hasFailure = failure != null || state.rejectedGroups.isNotEmpty()
        ui.writeError.isVisible = hasFailure
        ui.reviewWrite.isVisible = hasFailure && !missing && !state.busy
        ui.dismissWrite.isVisible = hasFailure && !state.busy
        if (failure == null && hasFailure) ui.writeError.setText(R.string.review_failed)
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
        ui.reminderSection.isVisible = account
        ui.reminderSwitch.isChecked = state.reminderEnabled
        ui.reminderSwitch.isEnabled = !state.busy
        ui.reminderMessage.isVisible = account && state.reminderMessage != null
        state.reminderMessage?.let(ui.reminderMessage::setText)
        ui.logout.isVisible = account && !state.busy
        ui.cancel.isVisible = account && state.busy
        ui.sampleWav.isVisible = account && !state.busy
        ui.message.isVisible = state.message != null
        state.message?.let(ui.message::setText)
        // A locally deleted document no longer has a row on which to display pending metadata.
        val ledger = if (state.outstandingWrites > 0 && snapshot != null) snapshot.copy(pending = true) else state.ledger
        ledgerContent?.show(state, ledger)
    }
}
