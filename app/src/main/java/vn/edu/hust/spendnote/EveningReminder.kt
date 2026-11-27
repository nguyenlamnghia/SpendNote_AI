package vn.edu.hust.spendnote

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

private val Context.reminderDataStore: DataStore<Preferences> by preferencesDataStore(name = "evening_reminder")

object EveningReminder {
    const val WORK_NAME = "spendnote_evening_reminder"
    const val CHANNEL_ID = "evening_reminder"
    const val NOTIFICATION_ID = 4201
    private val KEY_ENABLED = booleanPreferencesKey("evening_reminder_enabled")

    fun delayUntilNext21Local(now: ZonedDateTime = ZonedDateTime.now()): Duration {
        val today21 = now.withHour(21).withMinute(0).withSecond(0).withNano(0)
        val target = if (now.isBefore(today21)) today21 else today21.plusDays(1)
        return Duration.between(now, target)
    }

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.reminder_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return false
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = manager.getNotificationChannel(CHANNEL_ID)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
            return false
        }
        return true
    }

    suspend fun isEnabled(context: Context): Boolean =
        context.applicationContext.reminderDataStore.data.first()[KEY_ENABLED] == true

    suspend fun enable(context: Context): Boolean {
        val app = context.applicationContext
        ensureChannel(app)
        if (!canPost(app)) {
            disable(app)
            return false
        }
        app.reminderDataStore.edit { it[KEY_ENABLED] = true }
        val delayMs = delayUntilNext21Local().toMillis().coerceAtLeast(0L)
        val request = PeriodicWorkRequestBuilder<EveningReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .addTag(WORK_NAME)
            .build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
        return true
    }

    suspend fun disable(context: Context) {
        val app = context.applicationContext
        app.reminderDataStore.edit { it[KEY_ENABLED] = false }
        WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME)
        NotificationManagerCompat.from(app).cancel(NOTIFICATION_ID)
    }

    /** Reconciles persisted flag against current OS permission, app notification setting, and channel state. */
    suspend fun reconcile(context: Context): Boolean {
        val app = context.applicationContext
        if (!isEnabled(app)) return false
        ensureChannel(app)
        if (!canPost(app)) {
            disable(app)
            return false
        }
        return true
    }
}

class EveningReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        if (!EveningReminder.isEnabled(app)) return Result.success()
        val signedIn = FirebaseApp.getApps(app)
            .find { it.name == FirebaseApp.DEFAULT_APP_NAME }
            ?.let { FirebaseAuth.getInstance(it).currentUser != null } == true
        if (!signedIn) return Result.success()
        EveningReminder.ensureChannel(app)
        if (!EveningReminder.canPost(app)) return Result.success()

        val launch = Intent(app, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            app,
            0,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(app, EveningReminder.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_home)
            .setContentTitle(app.getString(R.string.reminder_notif_title))
            .setContentText(app.getString(R.string.reminder_notif_body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        try {
            NotificationManagerCompat.from(app).notify(EveningReminder.NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            return Result.success()
        }
        return Result.success()
    }
}
