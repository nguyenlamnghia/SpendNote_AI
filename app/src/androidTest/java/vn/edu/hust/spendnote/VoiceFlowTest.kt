package vn.edu.hust.spendnote

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.TextView
import android.widget.EditText
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

@RunWith(AndroidJUnit4::class)
class VoiceFlowTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var app: ActivityScenario<MainActivity>

    @Before fun isolated() {
        assumeTrue(context.packageName.endsWith(".authtest"))
        check(FirebaseAuth.getInstance().app.options.projectId == "demo-spendnote")
    }

    @After fun close() { if (::app.isInitialized) app.close() }

    @Test fun prepareSession() {
        app = ActivityScenario.launch(MainActivity::class.java)
        await("login form") { it.findViewById<View>(R.id.change_form)?.isShown == true }
        click(R.id.change_form)
        val email = "s31-${UUID.randomUUID().toString().take(8)}@example.test"
        app.onActivity {
            it.findViewById<EditText>(R.id.email).setText(email)
            it.findViewById<EditText>(R.id.password).setText("local-voice-test")
        }
        click(R.id.submit)
        await("persisted demo session") { it.findViewById<View>(R.id.mic)?.isShown == true &&
            it.findViewById<TextView>(R.id.email)?.text == email }
    }

    private fun launchOffline() {
        assertEquals(1, Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON))
        app = ActivityScenario.launch(MainActivity::class.java)
        await("signed-in home") { it.findViewById<View>(R.id.mic)?.isShown == true }
    }

    private fun await(label: String, timeout: Long = 60000, condition: (MainActivity) -> Boolean) {
        val limit = SystemClock.elapsedRealtime() + timeout
        var status = ""
        do {
            var done = false
            app.onActivity {
                status = it.findViewById<TextView>(R.id.voice_status)?.text.toString()
                done = condition(it)
            }
            if (done) return
            SystemClock.sleep(80)
        } while (SystemClock.elapsedRealtime() < limit)
        fail("Timeout waiting for $label (voice status: $status)")
    }

    private fun click(id: Int) = app.onActivity {
        val button = it.findViewById<View>(id)
        check(button.isEnabled && button.isShown)
        button.performClick()
    }

    private fun sample(name: String) {
        click(R.id.account)
        await("account sample wav") { it.findViewById<View>(R.id.sample_wav)?.isShown == true }
        click(R.id.sample_wav)
        checkNotNull(UiDevice.getInstance(instrumentation).wait(Until.findObject(By.text(name)), 10000)).click()
    }

    private fun state(a: MainActivity) = ViewModelProvider(a)[SessionViewModel::class.java].state.value.voice

    private fun result(): VoiceState.Text {
        await("transcript") { it.findViewById<View>(R.id.review_transcript)?.isShown == true || state(it) is VoiceState.Problem }
        lateinit var value: VoiceState.Text
        app.onActivity {
            val voice = state(it)
            assertTrue("Unexpected voice state: $voice", voice is VoiceState.Text)
            value = voice as VoiceState.Text
            assertEquals(value.transcript,it.findViewById<TextView>(R.id.review_transcript).text.toString())
        }
        return value
    }

    private fun evidence(name: String, value: VoiceState.Text) {
        val row = JSONObject().put("transcript", value.transcript).put("samples", value.samples)
            .put("loadMs", value.loadMs ?: JSONObject.NULL).put("decodeMs", value.decodeMs)
            .put("captureMs", value.captureMs ?: JSONObject.NULL)
            .put("stopToTextMs", value.stopToTextMs ?: JSONObject.NULL)
        File(context.filesDir, "s31-$name.json").writeText(row.toString(2))
    }

    @Test fun deniedMicManualAndWav() {
        launchOffline()
        click(R.id.mic)
        val deny = By.res(Pattern.compile(".*:id/permission_deny_button"))
        checkNotNull(UiDevice.getInstance(instrumentation).wait(Until.findObject(deny), 15000)).click()
        await("denied state") { state(it) == VoiceState.Problem(R.string.voice_permission_denied) }
        click(R.id.add_expense)
        await("manual draft") { it.findViewById<View>(R.id.edit_amount)?.isShown == true }
        click(R.id.cancel_expense)
        await("home") { it.findViewById<View>(R.id.mic)?.isShown == true }
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        sample("Phở và xăng")
        val first = result()
        assertNotNull(first.loadMs)
        assertTrue(first.transcript.contains("BỐN MƯƠI LĂM") && first.transcript.contains("SÁU MƯƠI"))
        evidence("wav", first)
        val image = instrumentation.uiAutomation.takeScreenshot()
        File(context.filesDir, "s31-transcript.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
        click(R.id.cancel_group)
        sample("Ăn phở")
        val warm = result()
        assertNull(warm.loadMs)
        assertEquals("ĂN PHỞ BỐN MƯƠI LĂM NGHÌN", warm.transcript)
        evidence("wav-warm", warm)
    }

    @Test fun microphonesAndCancellation() {
        launchOffline()
        for (pass in 1..2) {
            click(R.id.mic)
            if (pass == 1) {
                val grant = By.res(Pattern.compile(".*:id/permission_allow_foreground_only_button"))
                checkNotNull(UiDevice.getInstance(instrumentation).wait(Until.findObject(grant), 15000)).click()
            }
            await("recording $pass") { state(it) == VoiceState.Recording }
            File(context.filesDir, "s31-ready-$pass").createNewFile()
            if (pass == 1) {
                val stop = File(context.filesDir, "s31-stop")
                await("injected WAV finished", 14500) { stop.exists() }
                click(R.id.mic)
            }
            val value = result()
            evidence("mic-$pass", value)
            assertTrue("Recorded transcript: ${value.transcript}", value.transcript.contains("BỐN MƯƠI LĂM"))
            assertTrue(value.samples in 1..(SPEECH_RATE * MAX_SPEECH_SECONDS))
            if (pass == 1) assertNotNull(value.loadMs) else {
                assertNull(value.loadMs)
                assertTrue("auto-stop length: ${value.samples}", value.samples >= 14 * SPEECH_RATE)
                assertTrue("auto-stop duration: ${value.captureMs}", value.captureMs!! in 13500L..15500L)
            }
            assertNotNull(value.stopToTextMs)
            click(R.id.cancel_group)
        }
        click(R.id.mic)
        await("recording silence") { state(it) == VoiceState.Recording }
        SystemClock.sleep(300)
        click(R.id.mic)
        await("empty audio is recoverable") { state(it) == VoiceState.Problem(R.string.voice_no_speech) }
        click(R.id.mic)
        await("recording before background") { state(it) == VoiceState.Recording }
        app.moveToState(Lifecycle.State.CREATED)
        app.moveToState(Lifecycle.State.RESUMED)
        await("background stops microphone") { state(it) == VoiceState.Idle }
        click(R.id.mic)
        await("recording before switching to manual") { state(it) == VoiceState.Recording }
        click(R.id.add_expense)
        await("manual replaces mic") { it.findViewById<View>(R.id.edit_amount)?.isShown == true }
        assertNoTransactions()
        click(R.id.cancel_expense)
        await("cancelled result discarded") { state(it) == VoiceState.Idle }
    }

    private fun assertNoTransactions() {
        val uid = checkNotNull(FirebaseAuth.getInstance().uid)
        val rows = Tasks.await(FirebaseFirestore.getInstance().collection("users/$uid/transactions").get(Source.CACHE),
            10, TimeUnit.SECONDS)
        assertTrue(rows.isEmpty)
    }
}
