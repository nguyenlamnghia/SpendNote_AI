package vn.edu.hust.spendnote

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class StatsBudgetHistoryTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()
    private val email = "stats-${UUID.randomUUID()}@example.test"
    private val password = "local-stats-test"
    private val today = LocalDate.now()
    private val currentMonth = YearMonth.from(today)
    private val previousMonth = currentMonth.minusMonths(1)
    private lateinit var app: ActivityScenario<MainActivity>
    private lateinit var uid: String

    @Before fun account() {
        assumeTrue(context.packageName.endsWith(".authtest"))
        check(auth.app.options.projectId == "demo-spendnote")
        uid = auth.createUserWithEmailAndPassword(email, password).await().user!!.uid
    }

    @After fun close() {
        if (::app.isInitialized) app.close()
    }

    private fun <T> Task<T>.await(): T = Tasks.await(this, 30, TimeUnit.SECONDS)
    private fun txRef(id: String) = db.collection("users/$uid/transactions").document(id)
    private fun budgetRef(month: YearMonth) = db.collection("users/$uid/budgets").document(month.toString())

    private fun expense(
        text: String,
        amount: Long,
        date: LocalDate = today,
        category: String = "food",
        nanos: Int = 0
    ) = mapOf(
        "description" to text,
        "amountVnd" to amount,
        "categoryId" to category,
        "expenseDate" to date.toString(),
        "createdAt" to Timestamp(2000, nanos),
        "updatedAt" to FieldValue.serverTimestamp(),
        "inputSource" to "manual"
    )

    private fun until(label: String, ready: (MainActivity) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 20000
        do {
            var done = false
            app.onActivity { done = ready(it) }
            if (done) return
            SystemClock.sleep(80)
        } while (SystemClock.elapsedRealtime() < deadline)
        var details = ""
        app.onActivity {
            details = "status=${it.findViewById<TextView>(R.id.ledger_status)?.text}, " +
                "total=${it.findViewById<TextView>(R.id.total)?.text}, " +
                "budget=${it.findViewById<TextView>(R.id.budget_summary)?.text}"
        }
        fail("Timed out: $label ($details)")
    }

    private fun text(id: Int, expected: String) = until(expected) {
        val view = it.findViewById<TextView>(id)
        view != null && view.isShown && view.text.toString() == expected
    }

    private fun click(id: Int) = app.onActivity { it.findViewById<View>(id).performClick() }
    private fun type(id: Int, value: String) = app.onActivity { it.findViewById<EditText>(id).setText(value) }
    private fun rows(a: MainActivity) = (a.findViewById<RecyclerView>(R.id.expenses).adapter as ExpenseAdapter).currentList

    private fun capture(name: String) {
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        context.openFileOutput(name, 0).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shot.recycle()
    }

    @Test fun historySearchFilterAndClear() {
        val prevDate = previousMonth.atDay(15)
        val batch = db.batch()
        batch.set(txRef(UUID.randomUUID().toString()), expense("Ăn phở bò", 45000, today, "food", 30_000_000))
        batch.set(txRef(UUID.randomUUID().toString()), expense("Đổ xăng A95", 60000, today, "transport", 20_000_000))
        batch.set(txRef(UUID.randomUUID().toString()), expense("Mua sách Android", 120000, prevDate, "education", 10_000_000))
        batch.commit().await()

        app = ActivityScenario.launch(MainActivity::class.java)
        click(R.id.history)
        until("all 3 expenses visible") { rows(it).count { row -> row is ExpenseRow.Item } == 3 }

        // Diacritic-insensitive search ("pho" matches "Ăn phở bò")
        type(R.id.history_search, "pho")
        until("search matches pho") {
            val items = rows(it).filterIsInstance<ExpenseRow.Item>()
            items.size == 1 && items.single().expense.description == "Ăn phở bò" &&
                it.findViewById<View>(R.id.clear_filters).isShown
        }
        capture("s41-history-filter.png")

        // Non-matching search shows empty-filter message
        type(R.id.history_search, "không tồn tại")
        text(R.id.history_filter_empty, "Không có khoản chi khớp bộ lọc.")
        app.onActivity { assertFalse(it.findViewById<View>(R.id.expenses).isShown) }

        // Clear filters restores full list
        click(R.id.clear_filters)
        until("clear restores all 3 expenses") {
            rows(it).count { row -> row is ExpenseRow.Item } == 3 &&
                !it.findViewById<View>(R.id.clear_filters).isShown
        }

        // Category filter -> Di chuyển (index 2: 0=All, 1=Food, 2=Transport)
        app.onActivity { it.findViewById<Spinner>(R.id.history_category).setSelection(2) }
        until("transport category filter") {
            val items = rows(it).filterIsInstance<ExpenseRow.Item>()
            items.size == 1 && items.single().expense.description == "Đổ xăng A95"
        }

        // Clear and filter by previous month (index 2: 0=All, 1=currentMonth, 2=previousMonth)
        click(R.id.clear_filters)
        until("restored before month filter") { rows(it).count { row -> row is ExpenseRow.Item } == 3 }
        app.onActivity { it.findViewById<Spinner>(R.id.history_month).setSelection(2) }
        until("previous month filter") {
            val items = rows(it).filterIsInstance<ExpenseRow.Item>()
            items.size == 1 && items.single().expense.description == "Mua sách Android"
        }

        click(R.id.clear_filters)
        until("cleared again") { rows(it).count { row -> row is ExpenseRow.Item } == 3 }
    }

    @Test fun statsBudgetCrudMonthAndPeerSync() {
        val fuelId = UUID.randomUUID().toString()
        val extraId = UUID.randomUUID().toString()
        val batch = db.batch()
        batch.set(txRef(UUID.randomUUID().toString()), expense("Ăn phở", 45000, today, "food", 30_000_000))
        batch.set(txRef(UUID.randomUUID().toString()), expense("Cà phê", 35000, today, "food", 20_000_000))
        batch.set(txRef(fuelId), expense("Đổ xăng", 60000, today, "transport", 10_000_000))
        batch.commit().await()

        app = ActivityScenario.launch(MainActivity::class.java)
        click(R.id.stats)
        text(R.id.total, "Tháng %02d/%d · 140.000 đ".format(currentMonth.monthValue, currentMonth.year))
        text(R.id.budget_summary, "Chưa đặt ngân sách cho tháng này.")
        until("category breakdown sorted by amount") { activity ->
            val container = activity.findViewById<LinearLayout>(R.id.stats_categories)
            container.childCount == 2 &&
                container.getChildAt(0).findViewById<TextView>(R.id.category_name).text == "Ăn uống (2 khoản)" &&
                container.getChildAt(0).findViewById<TextView>(R.id.category_amount).text == "80.000 đ · 57%" &&
                container.getChildAt(1).findViewById<TextView>(R.id.category_name).text == "Di chuyển (1 khoản)" &&
                container.getChildAt(1).findViewById<TextView>(R.id.category_amount).text == "60.000 đ · 43%"
        }

        // Validation rejects zero
        type(R.id.budget_input, "0")
        click(R.id.save_budget)
        text(R.id.budget_message, "Nhập số nguyên dương theo đơn vị đồng.")

        // Offline budget save shows pending badge, then clears after reconnect
        db.disableNetwork().await()
        try {
            type(R.id.budget_input, "200000")
            click(R.id.save_budget)
            text(R.id.budget_summary, "Hạn mức: 200.000 đ\nCòn lại: 60.000 đ")
            until("budget pending badge shown offline") { it.findViewById<View>(R.id.budget_pending).isShown }
        } finally {
            db.enableNetwork().await()
        }
        until("budget synced clears pending badge") { !it.findViewById<View>(R.id.budget_pending).isShown }
        capture("s41-stats-budget.png")

        // Add expense -> over budget
        txRef(extraId).set(expense("Mua áo", 80000, today, "shopping")).await()
        text(R.id.total, "Tháng %02d/%d · 220.000 đ".format(currentMonth.monthValue, currentMonth.year))
        text(R.id.budget_summary, "Hạn mức: 200.000 đ\nVượt ngân sách: 20.000 đ")
        capture("s41-stats-over.png")

        // Edit expense -> back within budget
        txRef(fuelId).update(mapOf("amountVnd" to 30000L, "updatedAt" to FieldValue.serverTimestamp())).await()
        text(R.id.total, "Tháng %02d/%d · 190.000 đ".format(currentMonth.monthValue, currentMonth.year))
        text(R.id.budget_summary, "Hạn mức: 200.000 đ\nCòn lại: 10.000 đ")

        // Delete expense -> remaining increases
        txRef(extraId).delete().await()
        text(R.id.total, "Tháng %02d/%d · 110.000 đ".format(currentMonth.monthValue, currentMonth.year))
        text(R.id.budget_summary, "Hạn mức: 200.000 đ\nCòn lại: 90.000 đ")

        // Switch to empty previous month
        click(R.id.stats_prev_month)
        text(R.id.total, "Tháng %02d/%d · 0 đ".format(previousMonth.monthValue, previousMonth.year))
        text(R.id.stats_empty_month, "Tháng này chưa có khoản chi.")
        text(R.id.budget_summary, "Chưa đặt ngân sách cho tháng này.")
        app.onActivity { assertFalse(it.findViewById<View>(R.id.stats_categories_section).isShown) }

        // Switch back to current month
        click(R.id.stats_next_month)
        text(R.id.total, "Tháng %02d/%d · 110.000 đ".format(currentMonth.monthValue, currentMonth.year))
        text(R.id.budget_summary, "Hạn mức: 200.000 đ\nCòn lại: 90.000 đ")

        // Second device reads synced budget, updates it, then verifies deletion
        withPeer { peer ->
            val doc = peer.document(budgetRef(currentMonth).path).get().await()
            assertEquals(200000L, (doc.get("limitVnd") as Number).toLong())
            peer.document(budgetRef(currentMonth).path)
                .set(mapOf("limitVnd" to 300000L, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            text(R.id.budget_summary, "Hạn mức: 300.000 đ\nCòn lại: 190.000 đ")

            // Delete budget and verify on peer
            click(R.id.delete_budget)
            text(R.id.budget_summary, "Chưa đặt ngân sách cho tháng này.")
            val deadline = SystemClock.elapsedRealtime() + 15000
            var exists = true
            while (exists && SystemClock.elapsedRealtime() < deadline) {
                exists = peer.document(budgetRef(currentMonth).path).get().await().exists()
                if (exists) SystemClock.sleep(100)
            }
            assertFalse("Budget document should be deleted on server", exists)
        }
    }

    private fun withPeer(block: (FirebaseFirestore) -> Unit) {
        val other = FirebaseApp.initializeApp(context, auth.app.options, "peer-${UUID.randomUUID()}")
        val peer = FirebaseFirestore.getInstance(other)
        try {
            val peerAuth = FirebaseAuth.getInstance(other)
            peerAuth.useEmulator("127.0.0.1", 9099)
            peer.useEmulator("127.0.0.1", 8080)
            peerAuth.signInWithEmailAndPassword(email, password).await()
            block(peer)
        } finally {
            peer.terminate().await()
            other.delete()
        }
    }
}
