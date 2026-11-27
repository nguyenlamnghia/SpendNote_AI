package vn.edu.hust.spendnote

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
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
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class AccessibilityAuditTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()
    private val email = "a11y-${UUID.randomUUID()}@example.test"
    private val password = "local-a11y-test"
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

    private fun until(label: String, timeoutMs: Long = 30000, ready: (MainActivity) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        do {
            var done = false
            app.onActivity { done = ready(it) }
            if (done) return
            SystemClock.sleep(80)
        } while (SystemClock.elapsedRealtime() < deadline)
        fail("Timed out: $label")
    }

    private fun a11yClick(id: Int) = app.onActivity { activity ->
        val view = activity.findViewById<View>(id)
        assertNotNull("Expected view for accessibility click", view)
        assertTrue("View should accept TalkBack ACTION_CLICK", view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null))
    }

    private fun auditVisibleTree(screenName: String, root: View) {
        val minPx = (48f * root.resources.displayMetrics.density).roundToInt() - 1
        val issues = mutableListOf<String>()

        fun walk(v: View) {
            if (!v.isShown) return
            val interactive = v.isClickable || v is Button || v is EditText || v is Spinner || v is CompoundButton
            if (interactive && v.importantForAccessibility != View.IMPORTANT_FOR_ACCESSIBILITY_NO) {
                val idName = runCatching { root.resources.getResourceEntryName(v.id) }.getOrDefault("no-id")
                if (v.width < minPx || v.height < minPx) {
                    issues += "$screenName/$idName touch target too small: ${v.width}x${v.height}px (min ${minPx}px)"
                }
                val parent = v.parent as? ViewGroup
                val labeledBySibling = v.id != View.NO_ID && (0 until (parent?.childCount ?: 0)).any { idx ->
                    parent?.getChildAt(idx)?.labelFor == v.id
                }
                val hasLabel = !v.contentDescription.isNullOrBlank() ||
                    (v is TextView && (!v.text.isNullOrBlank() || !v.hint.isNullOrBlank())) ||
                    labeledBySibling
                if (!hasLabel) {
                    issues += "$screenName/$idName missing speakable label"
                }
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
        assertTrue("Accessibility audit issues on $screenName:\n${issues.joinToString("\n")}", issues.isEmpty())
    }

    @Test fun auditAllScreensAndTalkBackVoiceSaveFlow() {
        val month = YearMonth.from(today)
        val batch = db.batch()
        fun tx(desc: String, amount: Long, cat: String, nanos: Int) = mapOf(
            "description" to desc, "amountVnd" to amount, "categoryId" to cat,
            "expenseDate" to today.toString(), "createdAt" to Timestamp(3000, nanos),
            "updatedAt" to FieldValue.serverTimestamp(), "inputSource" to "manual"
        )
        batch.set(db.collection("users/$uid/transactions").document(UUID.randomUUID().toString()), tx("Ăn phở", 45000, "food", 30))
        batch.set(db.collection("users/$uid/transactions").document(UUID.randomUUID().toString()), tx("Cà phê", 35000, "food", 20))
        batch.set(db.collection("users/$uid/transactions").document(UUID.randomUUID().toString()), tx("Đổ xăng", 60000, "transport", 10))
        batch.set(db.collection("users/$uid/budgets").document(month.toString()), mapOf("limitVnd" to 200000L, "updatedAt" to FieldValue.serverTimestamp()))
        batch.commit().await()

        app = ActivityScenario.launch(MainActivity::class.java)
        until("home loaded with 140.000 đ") {
            it.findViewById<TextView>(R.id.total)?.text?.toString() == "Hôm nay · 140.000 đ"
        }

        // 1. Audit Home screen + mic label + heading (sample_wav hidden on Home)
        app.onActivity { activity ->
            auditVisibleTree("Home", activity.window.decorView.findViewById(android.R.id.content))
            assertTrue(ViewCompat.isAccessibilityHeading(activity.findViewById(R.id.title)))
            assertEquals("Ghi khoản chi bằng giọng nói, tối đa 15 giây", activity.findViewById<View>(R.id.mic).contentDescription)
            assertFalse("Sample WAV button should not appear on Home", activity.findViewById<View>(R.id.sample_wav).isShown)
        }

        // 2. Audit History screen
        a11yClick(R.id.history)
        until("history visible") { it.findViewById<View>(R.id.history_controls)?.isShown == true }
        app.onActivity { activity ->
            auditVisibleTree("History", activity.window.decorView.findViewById(android.R.id.content))
        }

        // 3. Audit Stats screen + spoken chart/budget descriptions
        a11yClick(R.id.stats)
        until("stats categories & budget loaded") { activity ->
            val cats = activity.findViewById<LinearLayout>(R.id.stats_categories)
            cats != null && cats.childCount == 2 && activity.findViewById<View>(R.id.budget_progress)?.isShown == true
        }
        app.onActivity { activity ->
            auditVisibleTree("Stats", activity.window.decorView.findViewById(android.R.id.content))
            assertEquals(
                "Tổng 3 khoản thuộc 2 danh mục; chi nhiều nhất là Ăn uống (57%).",
                activity.findViewById<TextView>(R.id.stats_chart_summary).text.toString()
            )
            val firstRow = activity.findViewById<LinearLayout>(R.id.stats_categories).getChildAt(0)
            assertEquals(
                "Danh mục Ăn uống: 80.000 đ, chiếm 57% tổng chi tháng, gồm 2 khoản",
                firstRow.contentDescription.toString()
            )
            assertEquals(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO,
                firstRow.findViewById<View>(R.id.category_bar).importantForAccessibility
            )
            assertEquals(
                "Đã chi 70% ngân sách tháng, còn lại 60.000 đ",
                activity.findViewById<View>(R.id.budget_progress).contentDescription.toString()
            )
        }
        val shot = instrumentation.uiAutomation.takeScreenshot()
        context.openFileOutput("s43-stats-a11y.png", 0).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shot.recycle()

        // 4. Audit Account screen (demo sample WAV lives here)
        a11yClick(R.id.account)
        until("account visible") { it.findViewById<View>(R.id.reminder_switch)?.isShown == true }
        app.onActivity { activity ->
            auditVisibleTree("Account", activity.window.decorView.findViewById(android.R.id.content))
            assertTrue(activity.findViewById<View>(R.id.sample_wav).isShown)
            assertEquals("Chọn bản ghi âm mẫu để nhận dạng", activity.findViewById<View>(R.id.sample_wav).contentDescription)
        }

        // 5. Audit Manual Editor screen
        a11yClick(R.id.home)
        until("home visible again") { it.findViewById<View>(R.id.add_expense)?.isShown == true }
        a11yClick(R.id.add_expense)
        until("editor visible") { it.findViewById<View>(R.id.edit_amount)?.isShown == true }
        app.onActivity { activity ->
            auditVisibleTree("Editor", activity.window.decorView.findViewById(android.R.id.content))
            assertTrue(ViewCompat.isAccessibilityHeading(activity.findViewById(R.id.editor_title)))
        }
        a11yClick(R.id.cancel_expense)
        until("back on home") { it.findViewById<View>(R.id.mic)?.isShown == true }

        // 6. TalkBack end-to-end voice flow: trigger sample WAV -> inspect cards -> save via ACTION_CLICK
        val sampleFile = context.assets.list("").orEmpty().first { it.startsWith("s11-5-") && it.endsWith(".wav") }
        app.onActivity { activity ->
            val vm = androidx.lifecycle.ViewModelProvider(activity)[SessionViewModel::class.java]
            vm.sampleVoice(sampleFile)
        }
        until("voice review cards rendered", timeoutMs = 45000) { activity ->
            val cards = activity.findViewById<LinearLayout>(R.id.cards)
            cards != null && cards.isShown && cards.childCount == 2
        }
        app.onActivity { activity ->
            auditVisibleTree("VoiceReview", activity.window.decorView.findViewById(android.R.id.content))
            val cards = activity.findViewById<LinearLayout>(R.id.cards)
            val edit1 = cards.getChildAt(0).findViewById<View>(R.id.edit_card).contentDescription.toString()
            val edit2 = cards.getChildAt(1).findViewById<View>(R.id.edit_card).contentDescription.toString()
            assertTrue("First card edit label should identify card 1: $edit1", edit1.startsWith("Sửa khoản 1:"))
            assertTrue("Second card edit label should identify card 2: $edit2", edit2.startsWith("Sửa khoản 2:"))
            assertNotEquals(edit1, edit2)
        }
        a11yClick(R.id.save_group)
        until("saved voice batch updates total to 245.000 đ") {
            it.findViewById<TextView>(R.id.total)?.text?.toString() == "Hôm nay · 245.000 đ"
        }
    }
}
