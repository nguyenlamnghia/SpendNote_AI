package vn.edu.hust.spendnote

import android.os.SystemClock
import android.view.View
import android.widget.EditText
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID
import java.util.concurrent.TimeUnit

class VoiceBatchTest {
    private fun <T> Task<T>.await(): T = Tasks.await(this,60,TimeUnit.SECONDS)

    @Test fun reviewRollbackRetry() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        check(ctx.packageName.endsWith(".authtest"))
        val auth = FirebaseAuth.getInstance()
        check(auth.app.options.projectId == "demo-spendnote")
        val uid = auth.createUserWithEmailAndPassword("batch-${UUID.randomUUID()}@example.test","batch-test-123").await().user!!.uid
        val db = FirebaseFirestore.getInstance()
        val entries = db.collection("users/$uid/transactions")
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            fun state(a: MainActivity) = ViewModelProvider(a)[SessionViewModel::class.java].state.value
            fun waitFor(label: String, checkState: (MainActivity) -> Boolean) {
                val end = SystemClock.elapsedRealtime() + 90000
                do {
                    var ok = false
                    app.onActivity { ok = checkState(it) }
                    if (ok) return
                    SystemClock.sleep(100)
                } while (SystemClock.elapsedRealtime() < end)
                fail(label)
            }
            fun click(id: Int) = app.onActivity { assertTrue(it.findViewById<View>(id).performClick()) }
            fun speak() {
                app.onActivity { ViewModelProvider(it)[SessionViewModel::class.java].sampleVoice("s11-5-1795692481121.wav") }
                waitFor("two cards") { state(it).review?.cards?.size == 2 && it.findViewById<View>(R.id.cards) != null }
            }
            speak()
            click(R.id.remove_card)
            waitFor("one remaining") { state(it).review?.cards?.size == 1 }
            click(R.id.cancel_group)
            assertTrue(entries.get(Source.SERVER).await().isEmpty)
            speak()
            val ids = mutableListOf<String>()
            app.onActivity { ids += state(it).review!!.cards.map { card -> card.id } }
            click(R.id.edit_card)
            app.onActivity { it.findViewById<EditText>(R.id.edit_description).setText("Phở đã duyệt") }
            click(R.id.save_expense)
            app.recreate()
            waitFor("review retained") { state(it).review?.cards?.first()?.description == "Phở đã duyệt" }
            app.onActivity { assertEquals(ids,state(it).review!!.cards.map { c -> c.id }) }
            val fixture = entries.document(ids.first())
            fixture.set(mapOf("amountVnd" to 1000,"description" to "fixture","categoryId" to "other",
                "expenseDate" to "2026-11-26","inputSource" to "manual","createdAt" to Timestamp(1,0),
                "updatedAt" to FieldValue.serverTimestamp())).await()
            db.disableNetwork().await()
            try {
                app.onActivity {
                    val save = it.findViewById<View>(R.id.save_group)
                    save.performClick()
                    save.performClick()
                }
                waitFor("locally applied") { state(it).review == null &&
                    (state(it).ledger as? LedgerState.Snapshot)?.expenses?.sumOf { c -> c.amountVnd } == 105000L }
            } finally { db.enableNetwork().await() }
            waitFor("entire batch rejected") { state(it).rejectedGroups.size == 1 }
            assertEquals(1000L,entries.get(Source.SERVER).await().documents.single().getLong("amountVnd"))
            fixture.delete().await()
            click(R.id.review_write)
            click(R.id.save_group)
            waitFor("committed") { state(it).review == null && state(it).outstandingWrites == 0 }
            val docs = entries.get(Source.SERVER).await().documents
            assertEquals(ids.toSet(),docs.map { it.id }.toSet())
            assertEquals(105000L,docs.sumOf { it.getLong("amountVnd")!! })
            assertEquals(1,docs.map { it.getTimestamp("createdAt") }.distinct().size)
            assertTrue(docs.all { it.getString("inputSource") == "voice" && it.data!!.size == 7 })
        }
    }
}
