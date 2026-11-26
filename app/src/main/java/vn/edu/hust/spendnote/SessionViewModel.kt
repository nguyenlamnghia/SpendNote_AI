package vn.edu.hust.spendnote

import android.app.Application
import android.util.Patterns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

enum class AuthForm(val title: Int) {
    LOGIN(R.string.login), REGISTER(R.string.register), RESET(R.string.reset_password)
}

enum class LedgerTab(val title: Int) {
    HOME(R.string.home), HISTORY(R.string.history), STATS(R.string.stats), ACCOUNT(R.string.account)
}

data class FailedExpense(val draft: ExpenseDraft, val missing: Boolean)

data class SessionState(
    val uid: String? = null,
    val email: String? = null,
    val form: AuthForm = AuthForm.LOGIN,
    val tab: LedgerTab = LedgerTab.HOME,
    val busy: Boolean = false,
    val message: Int? = null,
    val ledger: LedgerState = LedgerState.Loading,
    val voice: VoiceState = VoiceState.Idle,
    val editor: ExpenseDraft? = null,
    val submitting: Boolean = false,
    val outstandingWrites: Int = 0,
    val failures: List<FailedExpense> = emptyList()
)

class SessionViewModel(app: Application) : AndroidViewModel(app) {
    private val auth = FirebaseApp.getApps(app)
        .find { it.name == FirebaseApp.DEFAULT_APP_NAME }?.let { FirebaseAuth.getInstance(it) }
    val configured = auth != null
    private val current = MutableStateFlow(SessionState())
    val state = current.asStateFlow()
    private val screen get() = current.value
    private var generation = 0L
    private val expenses by lazy { ExpenseRepository(FirebaseFirestore.getInstance()) }
    private var ledgerJob: Job? = null
    private var sessionVersion = 0L
    private var voiceInput: VoiceInput? = null

    // Only in memory. Credentials are never written to the saved activity bundle.
    var formEmail = ""
    var formPassword = ""
    private val listener = FirebaseAuth.AuthStateListener { syncUser(it) }

    init {
        auth?.let {
            it.setLanguageCode("vi")
            syncUser(it)
            it.addAuthStateListener(listener)
        }
    }

    private fun syncUser(service: FirebaseAuth) {
        val user = service.currentUser
        if (user?.uid == screen.uid) return
        ledgerJob?.cancel()
        voiceInput?.close()
        voiceInput = null
        sessionVersion++
        generation++
        formEmail = ""
        formPassword = ""
        current.value = SessionState(uid = user?.uid, email = user?.email)
        if (user != null) observeLedger(user.uid)
    }

    private fun observeLedger(uid: String) {
        ledgerJob = viewModelScope.launch {
            expenses.observe(uid)
                .catch {
                    if (screen.uid == uid) {
                        val next = screen.copy(ledger = LedgerState.ReadError)
                        current.value = if (next.submitting) next.copy(editor = null, submitting = false) else next
                    }
                }
                .collect { snapshot ->
                    if (screen.uid == uid) {
                        val next = screen.copy(ledger = snapshot)
                        val draft = next.editor
                        current.value = if (next.submitting && draft != null && (draft.reflectedIn(snapshot) ||
                            (draft.original != null && snapshot.expenses.none { it.id == draft.id }))) {
                            next.copy(editor = null, submitting = false)
                        } else next
                    }
                }
        }
    }

    fun retryLedger() {
        val uid = screen.uid ?: return
        if (screen.ledger != LedgerState.ReadError) return
        ledgerJob?.cancel()
        current.value = screen.copy(ledger = LedgerState.Loading)
        observeLedger(uid)
    }

    fun changeForm(form: AuthForm, email: String) {
        if (screen.busy || screen.uid != null) return
        formEmail = email
        formPassword = ""
        current.value = screen.copy(form = form, message = null)
    }

    fun submit(emailInput: String, password: String) {
        val service = auth ?: return
        val atStart = screen
        if (atStart.busy || atStart.uid != null) return
        val email = emailInput.trim()
        val invalid = when {
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> R.string.invalid_email
            atStart.form != AuthForm.RESET && password.isEmpty() -> R.string.enter_password
            atStart.form == AuthForm.REGISTER && password.length < 6 -> R.string.weak_password
            else -> null
        }
        if (invalid != null) {
            current.value = atStart.copy(message = invalid)
            return
        }
        formEmail = email
        current.value = atStart.copy(busy = true, message = null)
        val request = ++generation
        val task = when (atStart.form) {
            AuthForm.LOGIN -> service.signInWithEmailAndPassword(email, password)
            AuthForm.REGISTER -> service.createUserWithEmailAndPassword(email, password)
            AuthForm.RESET -> service.sendPasswordResetEmail(email)
        }
        task.addOnCompleteListener {
            if (request != generation) return@addOnCompleteListener
            if (it.isSuccessful && atStart.form != AuthForm.RESET) {
                syncUser(service)
            } else if (atStart.form == AuthForm.RESET &&
                (it.isSuccessful || (it.exception as? FirebaseAuthException)?.errorCode == "ERROR_USER_NOT_FOUND")
            ) {
                formPassword = ""
                current.value = SessionState(message = R.string.reset_sent)
            } else {
                current.value = atStart.copy(message = authError(it.exception))
            }
        }
    }

    private fun authError(error: Exception?): Int = when (error) {
        is FirebaseNetworkException -> R.string.network_error
        is FirebaseTooManyRequestsException -> R.string.too_many_requests
        is FirebaseAuthException -> when (error.errorCode) {
            "ERROR_EMAIL_ALREADY_IN_USE" -> R.string.email_used
            "ERROR_INVALID_EMAIL" -> R.string.invalid_email
            "ERROR_WEAK_PASSWORD" -> R.string.weak_password
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND",
            "ERROR_INVALID_LOGIN_CREDENTIALS" -> R.string.invalid_login
            "ERROR_USER_DISABLED" -> R.string.disabled_account
            else -> R.string.auth_failed
        }
        else -> R.string.auth_failed
    }

    fun selectTab(tab: LedgerTab) {
        if (screen.uid != null && !screen.busy && screen.editor == null) {
            if (tab != screen.tab) cancelVoice()
            current.value = screen.copy(tab = tab, message = null)
        }
    }

    private fun canStartVoice() = screen.uid != null && screen.uid == auth?.currentUser?.uid &&
        screen.tab == LedgerTab.HOME && screen.editor == null && !screen.busy &&
        (screen.voice == VoiceState.Idle || screen.voice is VoiceState.Text || screen.voice is VoiceState.Problem)

    fun requestMic(granted: Boolean): Boolean {
        if (!canStartVoice()) return false
        if (granted) startVoice(null) else current.value = screen.copy(voice = VoiceState.Permission)
        return !granted
    }

    fun micPermission(granted: Boolean) {
        if (screen.voice != VoiceState.Permission || screen.uid != auth?.currentUser?.uid) return
        if (granted) startVoice(null)
        else current.value = screen.copy(voice = VoiceState.Problem(R.string.voice_permission_denied))
    }

    fun sampleVoice(file: String) {
        if (canStartVoice()) startVoice(file)
    }

    private fun startVoice(file: String?) {
        val input = voiceInput ?: VoiceInput(getApplication()) { state ->
            current.value = screen.copy(voice = state)
        }.also { voiceInput = it }
        input.start(file)
    }

    fun stopMic() {
        if (screen.voice == VoiceState.Recording) {
            voiceInput?.stop()
            current.value = screen.copy(voice = VoiceState.Recognizing)
        }
    }

    fun cancelVoice() {
        voiceInput?.cancel()
        if (screen.voice != VoiceState.Idle) current.value = screen.copy(voice = VoiceState.Idle)
    }

    fun leaveForeground() {
        if (screen.voice == VoiceState.Preparing || screen.voice == VoiceState.Recording ||
            screen.voice == VoiceState.Recognizing || screen.voice == VoiceState.Permission) cancelVoice()
    }

    fun openExpense(original: Expense? = null) {
        if (screen.uid == null || screen.uid != auth?.currentUser?.uid || screen.busy || screen.editor != null) return
        val latest = original?.let { selected ->
            (screen.ledger as? LedgerState.Snapshot)?.expenses?.find { it.id == selected.id } ?: return
        }
        cancelVoice()
        current.value = screen.copy(editor = ExpenseDraft(latest), message = null)
    }

    fun changeDraft(id: String, edit: (ExpenseDraft) -> ExpenseDraft) {
        val draft = screen.editor ?: return
        if (id == draft.id && !screen.submitting) current.value = screen.copy(editor = edit(draft))
    }

    fun closeEditor() {
        val draft = screen.editor ?: return
        current.value = if (draft.confirmDelete && !screen.submitting) {
            screen.copy(editor = draft.copy(confirmDelete = false))
        } else screen.copy(editor = null, submitting = false)
    }

    fun submitExpense() {
        val uid = screen.uid ?: return
        val draft = screen.editor ?: return
        if (uid != auth?.currentUser?.uid || screen.busy || screen.submitting) return
        if (!draft.confirmDelete) {
            if (!draft.validAmount || !draft.validDate) return
            if (draft.original != null && draft.fields().isEmpty()) {
                closeEditor()
                return
            }
        }
        val operation = if (draft.createdAt == null) draft.copy(createdAt = Timestamp.now()) else draft
        val version = sessionVersion
        current.value = screen.copy(editor = operation, submitting = true, outstandingWrites = screen.outstandingWrites + 1)
        // The snapshot normally closes the form locally; the write task reports the later server result.
        val write = expenses.write(uid, operation)
        val local = screen.ledger as? LedgerState.Snapshot
        if (screen.ledger == LedgerState.ReadError ||
            (draft.original != null && local != null && local.expenses.none { it.id == draft.id })) closeEditor()
        write.addOnCompleteListener { result ->
            if (version != sessionVersion || uid != auth.currentUser?.uid) return@addOnCompleteListener
            val state = screen.copy(outstandingWrites = screen.outstandingWrites - 1)
            val next = if (state.submitting && state.editor === operation) {
                state.copy(editor = null, submitting = false)
            } else state
            if (result.isSuccessful) {
                current.value = next
            } else {
                val code = (result.exception as? FirebaseFirestoreException)?.code
                val failure = FailedExpense(operation, code == FirebaseFirestoreException.Code.NOT_FOUND)
                if (next.busy) generation++ // Report the rejected write before switching accounts.
                current.value = next.copy(busy = false, message = null, failures = next.failures + failure)
            }
        }
    }

    fun resolveFailure(reopen: Boolean) {
        val failure = screen.failures.firstOrNull() ?: return
        if (screen.busy || screen.editor != null) return
        current.value = screen.copy(failures = screen.failures.drop(1), editor = if (reopen) failure.draft else null)
    }

    fun signOut() {
        val service = auth ?: return
        val uid = screen.uid ?: return
        if (screen.busy || screen.editor != null || service.currentUser?.uid != uid) return
        val request = ++generation
        current.value = screen.copy(busy = true, message = R.string.wait_for_sync)
        FirebaseFirestore.getInstance().waitForPendingWrites().addOnCompleteListener {
            if (request != generation || service.currentUser?.uid != uid) return@addOnCompleteListener
            if (it.isSuccessful) {
                service.signOut()
                syncUser(service)
            } else {
                current.value = screen.copy(busy = false, message = R.string.sync_failed)
            }
        }
    }

    fun cancelSignOut() {
        if (screen.uid != null && screen.busy) {
            generation++
            current.value = screen.copy(busy = false, message = null)
        }
    }

    override fun onCleared() {
        voiceInput?.close()
        generation++
        sessionVersion++
        auth?.removeAuthStateListener(listener)
        formPassword = ""
        super.onCleared()
    }
}
