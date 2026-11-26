package vn.edu.hust.spendnote

import android.app.Application
import android.util.Patterns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestore

enum class AuthForm(val title: Int) {
    LOGIN(R.string.login), REGISTER(R.string.register), RESET(R.string.reset_password)
}

enum class LedgerTab(val title: Int) {
    HOME(R.string.home), HISTORY(R.string.history), STATS(R.string.stats), ACCOUNT(R.string.account)
}

data class SessionState(
    val uid: String? = null,
    val email: String? = null,
    val form: AuthForm = AuthForm.LOGIN,
    val tab: LedgerTab = LedgerTab.HOME,
    val busy: Boolean = false,
    val message: Int? = null
)

class SessionViewModel(app: Application) : AndroidViewModel(app) {
    private val auth = FirebaseApp.getApps(app)
        .find { it.name == FirebaseApp.DEFAULT_APP_NAME }?.let { FirebaseAuth.getInstance(it) }
    val configured = auth != null
    private val current = MutableLiveData(SessionState())
    val state: LiveData<SessionState> = current
    private val screen get() = checkNotNull(current.value)
    private var generation = 0L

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
        generation++
        formEmail = ""
        formPassword = ""
        current.value = SessionState(uid = user?.uid, email = user?.email)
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
        if (screen.uid != null && !screen.busy) current.value = screen.copy(tab = tab, message = null)
    }

    fun signOut() {
        val service = auth ?: return
        val uid = screen.uid ?: return
        if (screen.busy || service.currentUser?.uid != uid) return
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
        generation++
        auth?.removeAuthStateListener(listener)
        formPassword = ""
        super.onCleared()
    }
}
