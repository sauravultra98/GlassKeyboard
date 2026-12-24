package com.glasskeyboard.app.core

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.glasskeyboard.app.BuildConfig
import com.glasskeyboard.app.ui.MainActivity

/**
 * Looks for a new version a few times a day in the background and puts up a notification when one is
 * out, once per version. Android runs it only with a network and batches it with other apps' work, so it
 * wakes nothing by itself. Off when "Check for updates" is off in the settings.
 */
class UpdateJob : JobService() {
    @Volatile private var worker: Thread? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (!enabled(this)) return false
        worker = Thread {
            val r = runCatching { Updater.fetchLatest() }.getOrNull()
            if (r != null && Updater.isNewer(r.version, BuildConfig.VERSION_NAME)) notifyOnce(this, r.version)
            jobFinished(params, false)
        }.apply { start() }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        worker?.interrupt()
        return true
    }

    companion object {
        private const val JOB_ID = 7101
        private const val CHANNEL = "updates"
        private const val NOTE_ID = 7102
        private const val EVERY_MS = 6L * 3600_000L

        private fun enabled(context: Context) =
            context.getSharedPreferences("glass", Context.MODE_PRIVATE).getBoolean("auto_update", true)

        /** Sets the job up, or takes it away when the check is turned off. Keeps a job already waiting. */
        fun schedule(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (!enabled(context)) { js.cancel(JOB_ID); return }
            if (js.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, UpdateJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(EVERY_MS)
                .build()
            runCatching { js.schedule(job) }
        }

        fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        private fun notifyOnce(context: Context, version: String) {
            val prefs = context.getSharedPreferences(Updater.PREFS, Context.MODE_PRIVATE)
            if (prefs.getString("notified", null) == version) return
            // The app looks again on its next opening, so the update banner is there when it is tapped
            prefs.edit().putString("notified", version).putLong("last_check", 0L).apply()
            if (!canNotify(context)) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, tr("Updates"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = tr("A new version of Glass Keyboard is out")
                    }
                )
            }
            val open = PendingIntent.getActivity(
                context, 2,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(EXTRA_UPDATE, true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val note = Notification.Builder(context, CHANNEL)
                .setSmallIcon(com.glasskeyboard.app.R.drawable.ic_notification)
                .setContentTitle(tr("Glass Keyboard {0} is out", version))
                .setContentText(tr("Tap to see what's new and update."))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            runCatching { nm.notify(NOTE_ID, note) }
        }

        /** Put away once the update is open in the app. */
        fun clear(context: Context) {
            runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(NOTE_ID) }
        }

        const val EXTRA_UPDATE = "update"
    }
}
