package vn.edu.hust.spendnote

import android.app.Application
import android.util.Patterns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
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
    val budgets: BudgetState = BudgetState.Loading,
    val historyFilter: HistoryFilter = HistoryFilter(),
    val statsMonth: YearMonth = YearMonth.now(),
    val budgetDraft: String? = null,
    val budgetMessage: Int? = null,
    val savingBudget: Boolean = false,
    val reminderEnabled: Boolean = false,
    val reminderMessage: Int? = null,
    val voice: VoiceState = VoiceState.Idle,
    val review: VoiceReview? = null,
    val rejectedGroups: List<VoiceReview> = emptyList(),
    val editor: ExpenseDraft? = null,
    val submitting: Boolean = false,
    val outstandingWrites: Int = 0,
    val failures: List<FailedExpense> = emptyList()
)

class SessionViewModel(app: Application) : AndroidViewModel(app) {
    private val auth = FirebaseApp.getApps(app)
        .find { it.name == FirebaseApp.DEFAULT_APP_NAME }?.let { FirebaseAuth.getInstance(it) }
    // Keep the browser reset flow separate from the signed-in Android session.
    private val resetAuth by lazy {
        val primary = FirebaseApp.getInstance()
        val browserKey = app.getString(R.string.firebase_browser_api_key)
        if (browserKey.isBlank()) {
            FirebaseAuth.getInstance(primary)
        } else {
            val name = "password-reset"
            val resetApp = FirebaseApp.getApps(app).find { it.name == name }
                ?: FirebaseApp.initializeApp(app, FirebaseOptions.Builder(primary.options)
                    .setApiKey(browserKey).build(), name)
            FirebaseAuth.getInstance(resetApp).apply { setLanguageCode("vi") }
        }
    }
    val configured = auth != null
    private val current = MutableStateFlow(SessionState())
    val state = current.asStateFlow()
    private val screen get() = current.value
    private var generation = 0L
    private val expenses by lazy { ExpenseRepository(FirebaseFirestore.getInstance()) }
    private var ledgerJob: Job? = null
    private var budgetJob: Job? = null
    private var pendingBudget: Pair<YearMonth, Long?>? = null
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
        budgetJob?.cancel()
        pendingBudget = null
        voiceInput?.close()
        voiceInput = null
        sessionVersion++
        generation++
        formEmail = ""
        formPassword = ""
        current.value = SessionState(uid = user?.uid, email = user?.email)
        if (user != null) {
            observeLedger(user.uid)
            observeBudgets(user.uid)
            refreshReminder()
        }
    }

    private fun observeBudgets(uid: String) {
        budgetJob = viewModelScope.launch {
            expenses.observeBudgets(uid)
                .catch {
                    if (screen.uid == uid) {
                        pendingBudget = null
                        current.value = screen.copy(budgets = BudgetState.ReadError, savingBudget = false)
                    }
                }
                .collect { snapshot ->
                    if (screen.uid == uid) {
                        val target = pendingBudget
                        val reflected = target != null && snapshot.budgets[target.first]?.limitVnd == target.second
                        if (reflected) pendingBudget = null
                        current.value = if (reflected && screen.savingBudget) {
                            screen.copy(budgets = snapshot, savingBudget = false, budgetDraft = null, budgetMessage = null)
                        } else {
                            screen.copy(budgets = snapshot)
                        }
                    }
                }
        }
    }

    private fun observeLedger(uid: String) {
        ledgerJob = viewModelScope.launch {
            expenses.observe(uid)
                .catch {
                    if (screen.uid == uid) {
                        val next = screen.copy(ledger = LedgerState.ReadError)
                        current.value = if (next.submitting) next.copy(editor = null, review = null, voice = VoiceState.Idle, submitting = false) else next
                    }
                }
                .collect { snapshot ->
                    if (screen.uid == uid) {
                        val next = screen.copy(ledger = snapshot)
                        val draft = next.editor
                        current.value = if (next.submitting && next.review?.cards?.all { it.reflectedIn(snapshot) } == true) {
                            next.copy(review = null, submitting = false, voice = VoiceState.Idle)
                        } else if (next.submitting && draft != null && (draft.reflectedIn(snapshot) ||
                            (draft.original != null && snapshot.expenses.none { it.id == draft.id }))) {
                            next.copy(editor = null, submitting = false)
                        } else next
                    }
                }
        }
    }

    fun retryLedger() {
        val uid = screen.uid ?: return
        var updated = screen
        if (updated.ledger == LedgerState.ReadError) {
            ledgerJob?.cancel()
            updated = updated.copy(ledger = LedgerState.Loading)
            current.value = updated
            observeLedger(uid)
        }
        if (updated.budgets == BudgetState.ReadError) {
            budgetJob?.cancel()
            current.value = screen.copy(budgets = BudgetState.Loading)
            observeBudgets(uid)
        }
    }

    fun setHistoryQuery(query: String) {
        if (screen.uid != null && screen.historyFilter.query != query) {
            current.value = screen.copy(historyFilter = screen.historyFilter.copy(query = query))
        }
    }

    fun setHistoryMonth(month: YearMonth?) {
        if (screen.uid != null && screen.historyFilter.month != month) {
            current.value = screen.copy(historyFilter = screen.historyFilter.copy(month = month))
        }
    }

    fun setHistoryCategory(category: ExpenseCategory?) {
        if (screen.uid != null && screen.historyFilter.category != category) {
            current.value = screen.copy(historyFilter = screen.historyFilter.copy(category = category))
        }
    }

    fun clearHistoryFilters() {
        if (screen.uid != null && screen.historyFilter.active) {
            current.value = screen.copy(historyFilter = HistoryFilter())
        }
    }

    fun shiftStatsMonth(deltaMonths: Long) {
        if (screen.uid != null && !screen.savingBudget) {
            current.value = screen.copy(
                statsMonth = screen.statsMonth.plusMonths(deltaMonths),
                budgetDraft = null,
                budgetMessage = null
            )
        }
    }

    fun setBudgetDraft(text: String) {
        if (screen.uid != null && !screen.savingBudget && screen.budgetDraft != text) {
            current.value = screen.copy(budgetDraft = text, budgetMessage = null)
        }
    }

    fun saveBudget() {
        val uid = screen.uid ?: return
        if (uid != auth?.currentUser?.uid || screen.busy || screen.savingBudget) return
        val month = screen.statsMonth
        val existing = (screen.budgets as? BudgetState.Snapshot)?.budgets?.get(month)
        val raw = screen.budgetDraft ?: existing?.limitVnd?.toString().orEmpty()
        val limit = parsePositiveVnd(raw)
        if (limit == null) {
            current.value = screen.copy(budgetMessage = R.string.invalid_amount)
            return
        }
        if (existing?.limitVnd == limit && !existing.pending) {
            current.value = screen.copy(budgetDraft = null, budgetMessage = null)
            return
        }
        val version = sessionVersion
        pendingBudget = month to limit
        current.value = screen.copy(
            savingBudget = true,
            budgetMessage = null,
            outstandingWrites = screen.outstandingWrites + 1
        )
        val task = expenses.saveBudget(uid, month, limit)
        if (screen.budgets == BudgetState.ReadError) {
            pendingBudget = null
            current.value = screen.copy(savingBudget = false)
        }
        task.addOnCompleteListener { result ->
            if (version != sessionVersion || uid != auth.currentUser?.uid) return@addOnCompleteListener
            if (pendingBudget == month to limit) pendingBudget = null
            var next = screen.copy(
                outstandingWrites = (screen.outstandingWrites - 1).coerceAtLeast(0),
                savingBudget = false
            )
            if (!result.isSuccessful) {
                if (next.busy) generation++
                next = next.copy(busy = false, message = null, budgetMessage = R.string.budget_save_error)
            }
            current.value = next
        }
    }

    fun deleteBudget() {
        val uid = screen.uid ?: return
        if (uid != auth?.currentUser?.uid || screen.busy || screen.savingBudget) return
        val month = screen.statsMonth
        val existing = (screen.budgets as? BudgetState.Snapshot)?.budgets?.get(month) ?: return
        val version = sessionVersion
        pendingBudget = month to null
        current.value = screen.copy(
            savingBudget = true,
            budgetMessage = null,
            outstandingWrites = screen.outstandingWrites + 1
        )
        val task = expenses.deleteBudget(uid, month)
        if (screen.budgets == BudgetState.ReadError) {
            pendingBudget = null
            current.value = screen.copy(savingBudget = false)
        }
        task.addOnCompleteListener { result ->
            if (version != sessionVersion || uid != auth.currentUser?.uid) return@addOnCompleteListener
            if (pendingBudget == month to null) pendingBudget = null
            var next = screen.copy(
                outstandingWrites = (screen.outstandingWrites - 1).coerceAtLeast(0),
                savingBudget = false
            )
            if (!result.isSuccessful) {
                if (next.busy) generation++
                next = next.copy(busy = false, message = null, budgetMessage = R.string.budget_save_error)
            }
            current.value = next
        }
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
            AuthForm.RESET -> resetAuth.sendPasswordResetEmail(email)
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
        if (screen.uid != null && !screen.busy && screen.editor == null && screen.review == null) {
            if (tab != screen.tab) cancelVoice()
            current.value = screen.copy(tab = tab, message = null)
            if (tab == LedgerTab.ACCOUNT) refreshReminder()
        }
    }

    fun refreshReminder() {
        val uid = screen.uid ?: return
        val version = sessionVersion
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val wasEnabled = EveningReminder.isEnabled(ctx)
            val nowEnabled = EveningReminder.reconcile(ctx)
            if (version != sessionVersion || screen.uid != uid) return@launch
            val msg = if (wasEnabled && !nowEnabled) R.string.reminder_revoked else screen.reminderMessage
            current.value = screen.copy(reminderEnabled = nowEnabled, reminderMessage = msg)
        }
    }

    fun setReminderEnabled(enabled: Boolean) {
        val uid = screen.uid ?: return
        if (screen.busy || uid != auth?.currentUser?.uid) return
        val version = sessionVersion
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            if (enabled) {
                val ok = EveningReminder.enable(ctx)
                if (version != sessionVersion || screen.uid != uid) return@launch
                current.value = screen.copy(
                    reminderEnabled = ok,
                    reminderMessage = if (ok) null else R.string.reminder_permission_denied
                )
            } else {
                EveningReminder.disable(ctx)
                if (version != sessionVersion || screen.uid != uid) return@launch
                current.value = screen.copy(reminderEnabled = false, reminderMessage = null)
            }
        }
    }

    fun notificationPermission(granted: Boolean) {
        if (screen.uid == null || screen.busy) return
        if (granted) setReminderEnabled(true)
        else current.value = screen.copy(reminderEnabled = false, reminderMessage = R.string.reminder_permission_denied)
    }

    private fun canStartVoice() = screen.uid != null && screen.uid == auth?.currentUser?.uid &&
        screen.tab == LedgerTab.HOME && screen.editor == null && screen.review == null && !screen.busy &&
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
        if (screen.uid == null || screen.uid != auth?.currentUser?.uid || screen.editor != null ||
            screen.review != null || screen.busy) return
        val ready = screen.voice == VoiceState.Idle || screen.voice is VoiceState.Text || screen.voice is VoiceState.Problem
        if (!ready) return
        if (screen.tab != LedgerTab.HOME) current.value = screen.copy(tab = LedgerTab.HOME, message = null)
        startVoice(file)
    }

    private fun startVoice(file: String?) {
        val input = voiceInput ?: VoiceInput(getApplication()) { state ->
            current.value = screen.copy(voice = state)
            if (state is VoiceState.Text) prepareReview(state)
        }.also { voiceInput = it }
        input.start(file)
    }

    private fun prepareReview(result: VoiceState.Text) {
        val reference = LocalDate.now()
        viewModelScope.launch {
            val cards = try {
                withContext(Dispatchers.Default) {
                    CategoryClassifier(getApplication<Application>().assets).use { voiceDrafts(result.transcript, reference, it) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (screen.voice === result) current.value = screen.copy(voice = VoiceState.Problem(R.string.voice_decode_error))
                return@launch
            }
            if (screen.voice === result) current.value = screen.copy(review = VoiceReview(result.transcript, cards))
        }
    }

    fun editCard(id: String) {
        val card = screen.review?.cards?.find { it.id == id } ?: return
        if (!screen.submitting) current.value = screen.copy(editor = card)
    }

    fun removeCard(id: String) {
        val review = screen.review ?: return
        if (!screen.submitting) current.value = screen.copy(review = review.copy(cards = review.cards.filterNot { it.id == id }))
    }

    fun cancelReview() {
        if (!screen.submitting) current.value = screen.copy(review = null, voice = VoiceState.Idle)
    }

    fun saveGroup() {
        val uid = screen.uid ?: return
        val review = screen.review ?: return
        if (!review.valid || screen.editor != null || screen.busy || screen.submitting || auth?.uid != uid) return
        val timestamp = review.cards.first().createdAt ?: Timestamp.now()
        val operation = review.copy(cards = review.cards.map { it.copy(createdAt = timestamp) })
        val version = sessionVersion
        current.value = screen.copy(review = operation, submitting = true, outstandingWrites = screen.outstandingWrites + 1)
        val task = expenses.writeGroup(uid, operation)
        if (screen.ledger == LedgerState.ReadError) current.value = screen.copy(review = null, submitting = false, voice = VoiceState.Idle)
        task.addOnCompleteListener {
            if (version != sessionVersion || auth.currentUser?.uid != uid) return@addOnCompleteListener
            var next = screen.copy(outstandingWrites = screen.outstandingWrites - 1)
            if (next.review === operation && next.submitting) next = next.copy(review = null, submitting = false, voice = VoiceState.Idle)
            if (!it.isSuccessful) {
                if (next.busy) generation++
                next = next.copy(busy = false, message = null, rejectedGroups = next.rejectedGroups + operation)
            }
            current.value = next
        }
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
        screen.review?.let { group ->
            if (draft.validAmount && draft.validDate) current.value = screen.copy(editor = null,
                review = group.copy(cards = group.cards.map { if (it.id == draft.id) draft else it }))
            return
        }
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
        if (screen.busy || screen.editor != null || screen.review != null) return
        if (screen.failures.isEmpty() && screen.rejectedGroups.isNotEmpty()) {
            current.value = screen.copy(review = if (reopen) screen.rejectedGroups.first() else null,
                rejectedGroups = screen.rejectedGroups.drop(1), tab = LedgerTab.HOME)
            return
        }
        val failure = screen.failures.firstOrNull() ?: return
        if (screen.busy || screen.editor != null) return
        current.value = screen.copy(failures = screen.failures.drop(1), editor = if (reopen) failure.draft else null)
    }

    fun signOut() {
        val service = auth ?: return
        val uid = screen.uid ?: return
        if (screen.busy || screen.editor != null || screen.review != null || service.currentUser?.uid != uid) return
        val request = ++generation
        current.value = screen.copy(busy = true, message = R.string.wait_for_sync)
        FirebaseFirestore.getInstance().waitForPendingWrites().addOnCompleteListener {
            if (request != generation || service.currentUser?.uid != uid) return@addOnCompleteListener
            if (it.isSuccessful) {
                viewModelScope.launch {
                    EveningReminder.disable(getApplication())
                    if (request != generation || service.currentUser?.uid != uid) return@launch
                    service.signOut()
                    syncUser(service)
                }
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
