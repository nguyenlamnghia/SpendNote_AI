package vn.edu.hust.spendnote

import android.Manifest
import android.app.NotificationManager
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.Switch
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class EveningReminderTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()
    private val password = "local-reminder-test"
    private lateinit var app: ActivityScenario<MainActivity>

    @Before fun guard() {
        assumeTrue(context.packageName.endsWith(".authtest"))
        check(auth.app.options.projectId == "demo-spendnote")
    }

    @After fun close() {
        if (::app.isInitialized) app.close()
    }

    private fun <T> Task<T>.await(): T = Tasks.await(this, 30, TimeUnit.SECONDS)

    private fun ensureSignedIn() {
        if (auth.currentUser == null) {
            val email = "reminder-${UUID.randomUUID()}@example.test"
            auth.createUserWithEmailAndPassword(email, password).await()
        }
    }

    private fun until(label: String, ready: (MainActivity) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 20000
        do {
            var done = false
            app.onActivity { done = ready(it) }
            if (done) return
            SystemClock.sleep(80)
        } while (SystemClock.elapsedRealtime() < deadline)
        fail("Timed out: $label")
    }

    private fun text(id: Int, expected: String) = until(expected) {
        val view = it.findViewById<TextView>(id)
        view != null && view.isShown && view.text.toString() == expected
    }

    private fun click(id: Int) = app.onActivity { it.findViewById<View>(id).performClick() }

    private fun capture(name: String) {
        val shot = instrumentation.uiAutomation.takeScreenshot()
        context.openFileOutput(name, 0).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shot.recycle()
    }

    private fun activeReminderNotification(): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.activeNotifications.any { it.id == EveningReminder.NOTIFICATION_ID }
    }

    private fun enqueuedReminderCount(): Int {
        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(EveningReminder.WORK_NAME)
            .get(15, TimeUnit.SECONDS)
        return infos.count { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
    }

    @Test fun delayCalculationAndPermissionDenial() {
        val zone = ZoneId.of("Asia/Ho_Chi_Minh")
        val before21 = ZonedDateTime.of(2026, 11, 27, 20, 0, 0, 0, zone)
        assertEquals(60L, EveningReminder.delayUntilNext21Local(before21).toMinutes())
        val at21 = ZonedDateTime.of(2026, 11, 27, 21, 0, 0, 0, zone)
        assertEquals(24L * 60L, EveningReminder.delayUntilNext21Local(at21).toMinutes())
        val after21 = ZonedDateTime.of(2026, 11, 27, 22, 30, 0, 0, zone)
        assertEquals(22L * 60L + 30L, EveningReminder.delayUntilNext21Local(after21).toMinutes())

        ensureSignedIn()
        app = ActivityScenario.launch(MainActivity::class.java)
        click(R.id.account)
        until("reminder switch off by default") {
            val sw = it.findViewById<Switch>(R.id.reminder_switch)
            sw != null && sw.isShown && !sw.isChecked
        }

        if (Build.VERSION.SDK_INT >= 33) {
            click(R.id.reminder_switch)
            val device = UiDevice.getInstance(instrumentation)
            val deny = device.wait(
                Until.findObject(By.res("com.android.permissioncontroller:id/permission_deny_button")),
                5000
            ) ?: device.wait(Until.findObject(By.textContains("Don't allow")), 3000)
                ?: device.wait(Until.findObject(By.textContains("Không cho phép")), 3000)
            assertNotNull("Expected notification permission dialog", deny)
            deny!!.click()

            text(R.id.reminder_message, "Cần quyền thông báo để bật nhắc buổi tối. Sổ vẫn hoạt động bình thường.")
            app.onActivity { assertFalse(it.findViewById<Switch>(R.id.reminder_switch).isChecked) }
            assertFalse(runBlocking { EveningReminder.isEnabled(context) })
            assertEquals(0, enqueuedReminderCount())

            // Ledger remains usable after permission denial
            click(R.id.home)
            text(R.id.title, "Trang chủ")
        }
    }

    @Test fun enableUniqueWorkOfflineTriggerAndSignOutReset() {
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        ensureSignedIn()
        app = ActivityScenario.launch(MainActivity::class.java)
        click(R.id.account)
        until("reminder switch visible and off") {
            val sw = it.findViewById<Switch>(R.id.reminder_switch)
            sw != null && sw.isShown && !sw.isChecked
        }

        click(R.id.reminder_switch)
        until("reminder switch turns on") { it.findViewById<Switch>(R.id.reminder_switch).isChecked }
        assertTrue(runBlocking { EveningReminder.isEnabled(context) })
        assertEquals(1, enqueuedReminderCount())

        // Enabling repeatedly keeps a single unique schedule
        assertTrue(runBlocking { EveningReminder.enable(context) })
        assertEquals(1, enqueuedReminderCount())
        capture("s42-reminder-on.png")

        // Trigger worker while offline -> posts reminder notification
        db.disableNetwork().await()
        try {
            val worker = TestListenableWorkerBuilder<EveningReminderWorker>(context).build()
            val result = runBlocking { worker.doWork() }
            assertEquals(ListenableWorker.Result.success(), result)
            val deadline = SystemClock.elapsedRealtime() + 5000
            while (!activeReminderNotification() && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(100)
            }
            assertTrue("Expected offline reminder notification to be posted", activeReminderNotification())
        } finally {
            db.enableNetwork().await()
        }

        // Sign out resets DataStore flag, cancels work and notification
        click(R.id.logout)
        text(R.id.title, "Đăng nhập")
        assertFalse(runBlocking { EveningReminder.isEnabled(context) })
        assertEquals(0, enqueuedReminderCount())
        assertFalse("Notification should be cancelled on sign-out", activeReminderNotification())

        // Another account sees reminder OFF
        auth.createUserWithEmailAndPassword("b-${UUID.randomUUID()}@example.test", password).await()
        text(R.id.title, "Trang chủ")
        click(R.id.account)
        until("second account sees reminder off") {
            val sw = it.findViewById<Switch>(R.id.reminder_switch)
            sw != null && sw.isShown && !sw.isChecked
        }
    }

    @Test fun enableForRevokeCheck() {
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        ensureSignedIn()
        app = ActivityScenario.launch(MainActivity::class.java)
        click(R.id.account)
        click(R.id.reminder_switch)
        until("reminder enabled before revoke") { it.findViewById<Switch>(R.id.reminder_switch).isChecked }
        assertTrue(runBlocking { EveningReminder.isEnabled(context) })
        assertEquals(1, enqueuedReminderCount())
    }

    @Test fun verifyRevokedWorkerAndReconcile() {
        // Trigger worker BEFORE reopening app: must skip silently without notification or crash
        assertTrue("Flag should still be true before app reconciles", runBlocking { EveningReminder.isEnabled(context) })
        val worker = TestListenableWorkerBuilder<EveningReminderWorker>(context).build()
        val result = runBlocking { worker.doWork() }
        assertEquals(ListenableWorker.Result.success(), result)
        assertFalse("No notification should post when permission is revoked", activeReminderNotification())

        // Reopen app -> Account screen reconciles flag to OFF and cancels schedule
        app = ActivityScenario.launch(MainActivity::class.java)
        click(R.id.account)
        text(R.id.reminder_message, "Thông báo đã bị tắt trong Cài đặt hệ thống nên lịch nhắc đã được tắt.")
        app.onActivity { assertFalse(it.findViewById<Switch>(R.id.reminder_switch).isChecked) }
        assertFalse(runBlocking { EveningReminder.isEnabled(context) })
        assertEquals(0, enqueuedReminderCount())
        capture("s42-reminder-revoked.png")
    }
}
