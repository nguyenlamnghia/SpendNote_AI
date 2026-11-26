package vn.edu.hust.spendnote

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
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
import com.google.firebase.firestore.Source
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ManualExpenseTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()
    private val uid get() = requireNotNull(auth.currentUser).uid
    private val entries get() = db.collection("users/$uid/transactions")
    private val saved get() = context.getSharedPreferences("s24-fixture", 0)
    private val firstId get() = requireNotNull(saved.getString("id", null))
    private val firstTime get() = Timestamp(saved.getLong("seconds", 0), saved.getInt("nanos", 0))
    private val today get() = LocalDate.parse(saved.getString("date", null))
    private val password = "local-expense-123"
    private lateinit var app: ActivityScenario<MainActivity>

    @Before fun isolated() {
        assumeTrue(context.packageName.endsWith(".authtest"))
        check(auth.app.options.projectId == "demo-spendnote")
    }

    @After fun close() { if (::app.isInitialized) app.close() }
    private fun <T> Task<T>.await(): T = Tasks.await(this, 30, TimeUnit.SECONDS)

    private fun until(label: String, predicate: (MainActivity) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 20000
        do {
            var ok = false
            app.onActivity { ok = predicate(it) }
            if (ok) return
            SystemClock.sleep(80)
        } while (SystemClock.elapsedRealtime() < deadline)
        fail("Timed out: $label")
    }
    private fun text(id: Int, expected: String) = until(expected) {
        val v = it.findViewById<TextView>(id)
        v != null && v.isShown && v.text.toString() == expected
    }
    private fun click(id: Int) = until(context.resources.getResourceEntryName(id)) {
        val v = it.findViewById<View>(id)
        v != null && v.isShown && v.isEnabled && v.performClick()
    }
    private fun type(id: Int, value: String) = app.onActivity { it.findViewById<EditText>(id).setText(value) }
    private fun saveEnabled(enabled: Boolean) = until("Save enabled=$enabled") {
        it.findViewById<View>(R.id.save_expense)?.isEnabled == enabled
    }
    private fun openRow(id: String) = until("open row $id") {
        val list = it.findViewById<RecyclerView>(R.id.expenses) ?: return@until false
        val rows = (list.adapter as ExpenseAdapter).currentList
        val index = rows.indexOfFirst { row -> row is ExpenseRow.Item && row.expense.id == id }
        if (index < 0) return@until false
        val holder = list.findViewHolderForAdapterPosition(index)
        if (holder == null) list.scrollToPosition(index)
        holder?.itemView?.performClick() == true
    }
    private fun fill() {
        type(R.id.edit_amount, "45000")
        type(R.id.edit_description, "Ăn phở")
        app.onActivity { it.findViewById<Spinner>(R.id.edit_category).setSelection(ExpenseCategory.FOOD.ordinal) }
    }

    @Test fun createOffline() {
        auth.createUserWithEmailAndPassword("manual-${UUID.randomUUID()}@example.test", password).await()
        app = ActivityScenario.launch(MainActivity::class.java)
        text(R.id.ledger_status, "Sổ chưa có khoản chi.")
        db.disableNetwork().await()
        click(R.id.add_expense)
        type(R.id.edit_amount, "0")
        saveEnabled(false)
        type(R.id.edit_amount, "12.5")
        saveEnabled(false)
        type(R.id.edit_amount, "9223372036854775808")
        saveEnabled(false)
        type(R.id.edit_amount, "45000")
        type(R.id.edit_date, "2026-02-30")
        saveEnabled(false)
        click(R.id.cancel_expense)
        assertTrue(entries.get(Source.CACHE).await().isEmpty)

        click(R.id.add_expense)
        fill()
        var draftId = ""
        app.onActivity { draftId = ViewModelProvider(it)[SessionViewModel::class.java].state.value.editor!!.id }
        assertEquals(4, UUID.fromString(draftId).version())
        app.recreate()
        text(R.id.edit_description, "Ăn phở")
        app.onActivity { assertEquals(draftId, ViewModelProvider(it)[SessionViewModel::class.java].state.value.editor!!.id) }
        val capture = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        context.openFileOutput("s24-manual.png", 0).use { capture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        capture.recycle()
        app.onActivity {
            val save = it.findViewById<View>(R.id.save_expense)
            save.performClick()
            save.performClick()
        }
        text(R.id.total, "Hôm nay · 45.000 đ")
        text(R.id.ledger_status, "Dữ liệu trên máy · Chờ đồng bộ")
        val doc = entries.get(Source.CACHE).await().documents.single()
        assertEquals(draftId, doc.id)
        assertEquals("manual", doc.getString("inputSource"))
        val timestamp = requireNotNull(doc.getTimestamp("createdAt"))
        check(saved.edit().putString("id", doc.id).putLong("seconds", timestamp.seconds)
            .putInt("nanos", timestamp.nanoseconds).putString("date", doc.getString("expenseDate")).commit())
        // Explicit replay of the same confirmed creation, in addition to the double tap above.
        ExpenseRepository(db).write(uid, ExpenseDraft(id = doc.id, createdAt = timestamp, amount = "45000",
            date = today.toString(), description = "Ăn phở", category = ExpenseCategory.FOOD))
        click(R.id.add_expense)
        fill()
        click(R.id.save_expense)
        text(R.id.total, "Hôm nay · 90.000 đ")
        val docs = entries.get(Source.CACHE).await().documents
        assertEquals(2, docs.size)
        check(saved.edit().putString("other", docs.single { it.id != draftId }.id).commit())
    }

    /** New Android process; both ADB forwards are disconnected by the host. */
    @Test fun reopenEditAndDeleteOffline() {
        db.disableNetwork().await()
        app = ActivityScenario.launch(MainActivity::class.java)
        text(R.id.total, "Hôm nay · 90.000 đ")
        text(R.id.ledger_status, "Dữ liệu trên máy · Chờ đồng bộ")
        click(R.id.history)
        val other = requireNotNull(saved.getString("other", null))
        openRow(firstId)
        type(R.id.edit_amount, "99999")
        click(R.id.cancel_expense)
        assertEquals(45000L, entries.document(firstId).get(Source.CACHE).await().getLong("amountVnd"))
        openRow(firstId)
        type(R.id.edit_description, "Phở gà")
        click(R.id.save_expense)
        until("description edit keeps order") {
            val rv = it.findViewById<RecyclerView>(R.id.expenses) ?: return@until false
            val data = (rv.adapter as ExpenseAdapter).currentList.filterIsInstance<ExpenseRow.Item>()
            data.map { row -> row.expense.id } == listOf(other, firstId) && data.last().expense.description == "Phở gà"
        }
        openRow(firstId)
        type(R.id.edit_amount, "65000")
        type(R.id.edit_date, today.minusDays(1).toString())
        app.onActivity { it.findViewById<Spinner>(R.id.edit_category).setSelection(ExpenseCategory.OTHER.ordinal) }
        click(R.id.save_expense)
        until("edit moves row into yesterday's group") {
            val rv = it.findViewById<RecyclerView>(R.id.expenses) ?: return@until false
            val data = (rv.adapter as ExpenseAdapter).currentList
            data.getOrNull(2) == ExpenseRow.Day(today.minusDays(1)) &&
                (data.lastOrNull() as? ExpenseRow.Item)?.expense?.amountVnd == 65000L
        }
        openRow(other)
        click(R.id.delete_expense)
        click(R.id.cancel_expense)
        text(R.id.editor_title, "Sửa khoản chi")
        assertEquals(2, entries.get(Source.CACHE).await().size())
        click(R.id.delete_expense)
        app.recreate()
        text(R.id.editor_title, "Xóa khoản chi")
        click(R.id.save_expense)
        text(R.id.title, "Lịch sử")
        val doc = entries.get(Source.CACHE).await().documents.single()
        assertEquals(firstId, doc.id)
        assertEquals(firstTime, doc.getTimestamp("createdAt"))
        assertTrue(doc.metadata.hasPendingWrites())
    }

    @Test fun verifyServerAndConcurrentEdit() {
        db.waitForPendingWrites().await()
        val doc = entries.get(Source.SERVER).await().documents.single()
        assertEquals(firstId, doc.id)
        assertEquals(firstTime, doc.getTimestamp("createdAt"))
        assertNotNull(doc.getTimestamp("updatedAt"))
        assertEquals("manual", doc.getString("inputSource"))
        assertEquals("Phở gà", doc.getString("description"))
        assertEquals("other", doc.getString("categoryId"))
        assertEquals(65000L, doc.getLong("amountVnd"))
        assertEquals(today.minusDays(1).toString(), doc.getString("expenseDate"))
        val peerApp = FirebaseApp.initializeApp(context, auth.app.options, "peer-${UUID.randomUUID()}")
        val peer = FirebaseFirestore.getInstance(peerApp)
        try {
            val peerAuth = FirebaseAuth.getInstance(peerApp)
            peerAuth.useEmulator("127.0.0.1", 9099)
            peer.useEmulator("127.0.0.1", 8080)
            peerAuth.signInWithEmailAndPassword(requireNotNull(auth.currentUser?.email), password).await()
            app = ActivityScenario.launch(MainActivity::class.java)
            click(R.id.history)
            openRow(firstId)
            val remote = peer.document(doc.reference.path)
            remote.update(mapOf("amountVnd" to 80000, "updatedAt" to FieldValue.serverTimestamp())).await()
            type(R.id.edit_description, "Phở bò")
            click(R.id.save_expense)
            text(R.id.title, "Lịch sử")
            db.waitForPendingWrites().await()
            val edited = remote.get(Source.SERVER).await()
            assertEquals(80000L, edited.getLong("amountVnd"))
            assertEquals("Phở bò", edited.getString("description"))
            assertEquals(firstTime, edited.getTimestamp("createdAt"))
            db.disableNetwork().await()
            openRow(firstId)
            remote.delete().await()
            type(R.id.edit_description, "Phở tái")
            click(R.id.save_expense)
            text(R.id.title, "Lịch sử")
            db.enableNetwork().await()
            text(R.id.write_error, "Khoản Phở tái đã bị xóa.")
            assertFalse(remote.get(Source.SERVER).await().exists())
            click(R.id.dismiss_write)
            retryRejectedCreate(peer)
        } finally {
            db.enableNetwork().await()
            peer.terminate().await()
            peerApp.delete()
        }
    }

    private fun retryRejectedCreate(peer: FirebaseFirestore) {
        click(R.id.home)
        click(R.id.add_expense)
        fill()
        var id = ""
        app.onActivity { id = ViewModelProvider(it)[SessionViewModel::class.java].state.value.editor!!.id }
        db.disableNetwork().await()
        val remote = peer.document(entries.document(id).path)
        // Force an immutable-field conflict on the first attempt, then release this fixture's ID.
        remote.set(mapOf("amountVnd" to 1000, "description" to "Fixture", "expenseDate" to today.toString(),
            "categoryId" to "other", "inputSource" to "voice", "createdAt" to Timestamp(1, 0),
            "updatedAt" to FieldValue.serverTimestamp())).await()
        click(R.id.save_expense)
        text(R.id.total, "Hôm nay · 45.000 đ")
        val timestamp = entries.document(id).get(Source.CACHE).await().getTimestamp("createdAt")
        db.enableNetwork().await()
        text(R.id.write_error, "Chưa lưu được thay đổi cho khoản Ăn phở.")
        remote.delete().await()
        click(R.id.review_write)
        text(R.id.edit_description, "Ăn phở")
        click(R.id.save_expense)
        text(R.id.title, "Trang chủ")
        db.waitForPendingWrites().await()
        val retried = entries.get(Source.SERVER).await().documents.single()
        assertEquals(id, retried.id)
        assertEquals(timestamp, retried.getTimestamp("createdAt"))
        assertEquals(45000L, retried.getLong("amountVnd"))
        assertEquals("manual", retried.getString("inputSource"))
    }
}
