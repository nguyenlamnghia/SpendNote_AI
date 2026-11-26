package vn.edu.hust.spendnote

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.URL
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class AccountFlowTest {
    private lateinit var app: ActivityScenario<MainActivity>
    private val runId = InstrumentationRegistry.getArguments().getString("runId") ?: "demo"
    private val a = "a-${runId}@example.test"
    private val b = "b-${runId}@example.test"
    private val oldPassword = "local-before-123"
    private val newPassword = "local-after-456"

    @Before fun launch() {
        assumeTrue(InstrumentationRegistry.getInstrumentation().targetContext.packageName.endsWith(".authtest"))
        check(FirebaseAuth.getInstance().app.options.projectId == "demo-spendnote")
        app = ActivityScenario.launch(MainActivity::class.java)
    }

    @After fun close() {
        if (::app.isInitialized) app.close()
    }

    private fun click(id: Int) {
        app.onActivity {
            val button = it.findViewById<View>(id)
            check(button.isShown && button.isEnabled) { "Action unavailable: ${it.resources.getResourceEntryName(id)}" }
            button.performClick()
        }
    }

    private fun fill(email: String, password: String? = null) {
        app.onActivity {
            it.findViewById<EditText>(R.id.email).setText(email)
            if (password != null) it.findViewById<EditText>(R.id.password).setText(password)
        }
    }

    private fun expect(id: Int, text: String) {
        val deadline = SystemClock.elapsedRealtime() + 20000
        do {
            var matches = false
            app.onActivity {
                val view = it.findViewById<TextView>(id)
                matches = view != null && view.isShown && view.text.toString() == text
            }
            if (matches) return
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        fail("Timed out waiting for view $id to show $text")
    }

    private fun register(email: String) {
        click(R.id.change_form)
        fill(email, oldPassword)
        click(R.id.submit)
        expect(R.id.title, "Trang chủ")
        expect(R.id.email, email)
    }

    private fun logout() {
        click(R.id.account)
        click(R.id.logout)
        expect(R.id.title, "Đăng nhập")
        expect(R.id.email, "")
    }

    @Test fun registerSwitchAndReset() {
        expect(R.id.title, "Đăng nhập")
        click(R.id.submit)
        expect(R.id.message, "Nhập một địa chỉ email hợp lệ.")
        register(a)
        click(R.id.history)
        expect(R.id.title, "Lịch sử")
        click(R.id.stats)
        expect(R.id.title, "Thống kê")
        app.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        expect(R.id.title, "Trang chủ")
        cancelLogoutWithPendingWrite()
        logout()

        val leaked = AtomicBoolean(false)
        lateinit var inspect: ViewTreeObserver.OnPreDrawListener
        app.onActivity { activity ->
            val root = activity.window.decorView
            inspect = ViewTreeObserver.OnPreDrawListener {
                if (containsVisibleText(root, a)) leaked.set(true)
                true
            }
            root.viewTreeObserver.addOnPreDrawListener(inspect)
        }
        register(b)
        click(R.id.account)
        expect(R.id.email, b)
        app.onActivity { it.window.decorView.viewTreeObserver.removeOnPreDrawListener(inspect) }
        assertFalse("Previous user's email was drawn", leaked.get())
        logout()

        click(R.id.forgot)
        fill(a)
        click(R.id.submit)
        expect(R.id.title, "Đăng nhập")
        expect(R.id.message, InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.reset_sent))
        // The Auth emulator exposes the same action code a real mailbox would receive.
        val json = URL("http://127.0.0.1:9099/emulator/v1/projects/demo-spendnote/oobCodes")
            .openStream().bufferedReader().use { JSONObject(it.readText()) }
        val codes = json.getJSONArray("oobCodes")
        val code = (0 until codes.length()).map { codes.getJSONObject(it) }
            .last { it.getString("email") == a && it.getString("requestType") == "PASSWORD_RESET" }
            .getString("oobCode")
        val auth = FirebaseAuth.getInstance()
        assertEquals(a, Tasks.await(auth.verifyPasswordResetCode(code), 10, TimeUnit.SECONDS))
        Tasks.await(auth.confirmPasswordReset(code, newPassword), 10, TimeUnit.SECONDS)
    }

    private fun cancelLogoutWithPendingWrite() {
        val db = FirebaseFirestore.getInstance()
        val uid = FirebaseAuth.getInstance().currentUser!!.uid
        Tasks.await(db.disableNetwork(), 10, TimeUnit.SECONDS)
        val ref = db.document("users/$uid/transactions/${UUID.randomUUID()}")
        val write = ref.set(mapOf("amountVnd" to 1000, "description" to "test", "categoryId" to "other",
            "expenseDate" to "2026-11-26", "inputSource" to "manual", "createdAt" to Timestamp.now(),
            "updatedAt" to FieldValue.serverTimestamp()))
        try {
            assertTrue(Tasks.await(ref.get(Source.CACHE), 10, TimeUnit.SECONDS).metadata.hasPendingWrites())
            click(R.id.account)
            click(R.id.logout)
            expect(R.id.cancel, "Hủy chờ")
            app.recreate()
            expect(R.id.cancel, "Hủy chờ")
            click(R.id.cancel)
            expect(R.id.email, a)
        } finally {
            Tasks.await(db.enableNetwork(), 10, TimeUnit.SECONDS)
        }
        Tasks.await(write, 20, TimeUnit.SECONDS)
        expect(R.id.logout, "Đăng xuất")
    }

    private fun containsVisibleText(view: View, text: String): Boolean {
        if (!view.isShown) return false
        if (view is TextView && view.text.toString() == text) return true
        return view is ViewGroup && (0 until view.childCount).any { containsVisibleText(view.getChildAt(it), text) }
    }

    /** Run after clearing only the isolated test package. */
    @Test fun loginOnCleanInstall() {
        expect(R.id.title, "Đăng nhập")
        fill(a, oldPassword)
        app.recreate()
        expect(R.id.email, a)
        click(R.id.submit)
        expect(R.id.message, "Email hoặc mật khẩu chưa đúng.")
        fill(a, newPassword)
        click(R.id.submit)
        expect(R.id.title, "Trang chủ")
        expect(R.id.email, a)
    }

    /** Run in a fresh process with both ADB reverse connections removed. */
    @Test fun reopenOffline() {
        expect(R.id.title, "Trang chủ")
        click(R.id.account)
        expect(R.id.email, a)
    }
}
