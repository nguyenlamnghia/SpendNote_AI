package vn.edu.hust.spendnote

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/** Separate AVD-only package. Connect through adb reverse to the local emulators. */
class LocalAuthTestApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val options = FirebaseOptions.Builder()
            .setProjectId("demo-spendnote")
            .setApplicationId("1:123456789:android:123456789abcdef0")
            .setApiKey("fake-api-key")
            .build()
        FirebaseApp.initializeApp(this, options)
        FirebaseAuth.getInstance().useEmulator("127.0.0.1", 9099)
        FirebaseFirestore.getInstance().useEmulator("127.0.0.1", 8080)
    }
}
