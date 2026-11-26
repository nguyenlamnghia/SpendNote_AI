package vn.edu.hust.spendnote

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.SystemClock
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class LedgerFlowTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()
    private val email = "ledger-${UUID.randomUUID()}@example.test"
    private val password = "local-ledger-test"
    private val today = LocalDate.now()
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
    private fun ref(id: String) = db.collection("users/$uid/transactions").document(id)
    private fun expense(text: String, amount: Long, date: LocalDate = today, nanos: Int = 0, category: String = "food") = mapOf(
        "description" to text, "amountVnd" to amount, "categoryId" to category,
        "expenseDate" to date.toString(), "createdAt" to Timestamp(1000, nanos),
        "updatedAt" to FieldValue.serverTimestamp(), "inputSource" to "manual"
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
            val rv = it.findViewById<RecyclerView>(R.id.expenses)
            val adapter = rv?.adapter as? ExpenseAdapter
            details = "rows=${adapter?.itemCount}, first=${adapter?.currentList?.take(4)}, " +
                "position=${(rv?.layoutManager as? LinearLayoutManager)?.findFirstVisibleItemPosition()}"
        }
        fail("Timed out: $label ($details)")
    }

    private fun text(id: Int, expected: String) = until(expected) {
        val view = it.findViewById<TextView>(id)
        view != null && view.isShown && view.text.toString() == expected
    }
    private fun click(id: Int) = app.onActivity { it.findViewById<android.view.View>(id).performClick() }
    private fun list(a: MainActivity) = a.findViewById<RecyclerView>(R.id.expenses)
    private fun rows(a: MainActivity) = (list(a).adapter as ExpenseAdapter).currentList

    @Test fun cachedEmptyPendingAckAndRollback() {
        db.disableNetwork().await()
        app = ActivityScenario.launch(MainActivity::class.java)
        try {
            text(R.id.ledger_status, "Chưa có dữ liệu trên máy")
            app.onActivity { assertFalse(it.findViewById<TextView>(R.id.total).isShown) }
        } finally {
            db.enableNetwork().await()
        }
        text(R.id.ledger_status, "Sổ chưa có khoản chi.")
        text(R.id.total, "Hôm nay · 0 đ")
        val first = ref(UUID.randomUUID().toString())
        first.set(expense("Cơm trưa", 45000)).await()
        text(R.id.total, "Hôm nay · 45.000 đ")
        db.disableNetwork().await()
        val write: Task<Void>
        try {
            text(R.id.ledger_status, "Dữ liệu trên máy")
            write = ref(UUID.randomUUID().toString()).set(expense("Trà chiều", 12000, nanos = 10_000_000))
            text(R.id.ledger_status, "Dữ liệu trên máy · Chờ đồng bộ")
            text(R.id.total, "Hôm nay · 57.000 đ")
            until("pending badge on the new row only") { activity ->
                val rv = list(activity)
                val newRow = rv.findViewHolderForAdapterPosition(1)?.itemView
                val oldRow = rv.findViewHolderForAdapterPosition(2)?.itemView
                newRow?.findViewById<TextView>(R.id.description)?.text == "Trà chiều" &&
                    newRow.findViewById<TextView>(R.id.pending).isShown &&
                    oldRow?.findViewById<TextView>(R.id.pending)?.isShown == false
            }
        } finally {
            db.enableNetwork().await()
        }
        write.await()
        text(R.id.ledger_status, "Đã đồng bộ")
        until("metadata-only ack removes pending badge") {
            list(it).findViewHolderForAdapterPosition(1)?.itemView?.findViewById<TextView>(R.id.pending)?.isShown == false
        }
        click(R.id.stats)
        text(R.id.total, "Tháng %02d/%d · 57.000 đ".format(today.monthValue, today.year))
        db.disableNetwork().await()
        val invalid: Task<Void>
        try {
            invalid = first.update(mapOf("amountVnd" to 90000, "inputSource" to "ocr", "updatedAt" to FieldValue.serverTimestamp()))
            text(R.id.total, "Tháng %02d/%d · 102.000 đ".format(today.monthValue, today.year))
        } finally {
            db.enableNetwork().await()
        }
        val failure = assertThrows(ExecutionException::class.java) { invalid.await() }
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, (failure.cause as FirebaseFirestoreException).code)
        text(R.id.total, "Tháng %02d/%d · 57.000 đ".format(today.monthValue, today.year))
        click(R.id.home)
        text(R.id.total, "Hôm nay · 57.000 đ")
    }

    @Test fun orderedHistoryRotationRemoteChangesAndAccountSwitch() {
        val first = ref("00000000-0000-4000-8000-000000000001")
        val second = ref("00000000-0000-4000-8000-000000000002")
        val newest = ref(UUID.randomUUID().toString())
        val seed = db.batch()
        seed.set(second, expense("Đổ xăng", 60000, category = "transport"))
        seed.set(first, expense("Phở", 45000))
        seed.set(newest, expense("Cà phê", 35000, nanos = 10_000_000))
        repeat(24) {
            val date = today.minusDays(it + 1L)
            val meal = if (it % 2 == 0) expense("Bánh mì trứng", 20000, date) else expense("Cơm trưa", 40000, date)
            seed.set(ref(UUID.randomUUID().toString()), meal)
        }
        seed.commit().await()
        app = ActivityScenario.launch(MainActivity::class.java)
        click(R.id.history)
        until("day groups and stable ordering") {
            val items = rows(it)
            items.size == 52 && items.first() == ExpenseRow.Day(today) &&
                items.subList(1, 4).map { row -> (row as ExpenseRow.Item).expense.id } == listOf(newest.id, first.id, second.id) &&
                items[4] == ExpenseRow.Day(today.minusDays(1))
        }
        text(R.id.ledger_status, "Đã đồng bộ")
        until("transport label on fuel expense") {
            list(it).findViewHolderForAdapterPosition(3)?.itemView?.findViewById<TextView>(R.id.category)?.text == "Di chuyển"
        }
        val capture = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        context.openFileOutput("s23-history.png", 0).use { capture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        capture.recycle()
        app.onActivity { (list(it).layoutManager as LinearLayoutManager).scrollToPositionWithOffset(12, 0) }
        until("scrolled to row 12") { (list(it).layoutManager as LinearLayoutManager).findFirstVisibleItemPosition() == 12 }
        app.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        until("landscape keeps History and scroll anchor") {
            it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                it.findViewById<TextView>(R.id.title).text == "Lịch sử" &&
                (list(it).layoutManager as LinearLayoutManager).findFirstVisibleItemPosition() == 12
        }
        app.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        until("portrait restored") { it.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
        remoteEdit(first)
        until("same row receives server edit") {
            (rows(it).getOrNull(2) as? ExpenseRow.Item)?.expense?.description == "Phở gà"
        }
        click(R.id.home)
        text(R.id.total, "Hôm nay · 150.000 đ")
        click(R.id.account)
        click(R.id.logout)
        text(R.id.title, "Đăng nhập")
        auth.createUserWithEmailAndPassword("b-$email", password).await()
        text(R.id.ledger_status, "Sổ chưa có khoản chi.")
        text(R.id.total, "Hôm nay · 0 đ")
        click(R.id.history)
        app.onActivity { assertTrue(rows(it).isEmpty()) }
    }

    private fun remoteEdit(ref: DocumentReference) {
        val other = FirebaseApp.initializeApp(context, auth.app.options, "peer-${UUID.randomUUID()}")
        val peer = FirebaseFirestore.getInstance(other)
        try {
            val peerAuth = FirebaseAuth.getInstance(other)
            peerAuth.useEmulator("127.0.0.1", 9099)
            peer.useEmulator("127.0.0.1", 8080)
            peerAuth.signInWithEmailAndPassword(email, password).await()
            peer.document(ref.path).update(mapOf("description" to "Phở gà", "amountVnd" to 55000,
                "updatedAt" to FieldValue.serverTimestamp())).await()
        } finally {
            peer.terminate().await()
            other.delete()
        }
    }
}
