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
        private const val EVERY_MS = 12L * 3600_000L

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
            val nm = manager(context) ?: return
            val note = Notification.Builder(context, CHANNEL)
                .setSmallIcon(com.glasskeyboard.app.R.drawable.ic_notification)
                .setContentTitle(tr("Glass Keyboard {0} is out", version))
                .setContentText(tr("Download it now, or tap to see what's new."))
                .setContentIntent(open(context, false))
                // Starts the download right from the notification
                .addAction(Notification.Action.Builder(null, tr("Download"), PendingIntent.getBroadcast(context, 3, Intent(context, UpdateActionReceiver::class.java).setAction(ACTION_DOWNLOAD), PendingIntent.FLAG_IMMUTABLE)).build())
                .setAutoCancel(true)
                .build()
            runCatching { nm.notify(NOTE_ID, note) }
        }

        private fun manager(context: Context): NotificationManager? {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return null
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, tr("Updates"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = tr("A new version of Glass Keyboard is out")
                    }
                )
            }
            if (nm.getNotificationChannel(PROGRESS) == null) {
                nm.createNotificationChannel(NotificationChannel(PROGRESS, tr("Update downloads"), NotificationManager.IMPORTANCE_LOW).apply { description = tr("How far the download of a new version is") })
            }
            return nm
        }

        private fun open(context: Context, install: Boolean) = PendingIntent.getActivity(
            context, if (install) 4 else 2,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(EXTRA_UPDATE, true).putExtra(EXTRA_INSTALL, install),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        /** While a new version downloads: a notification with a progress bar and Cancel. */
        fun progress(context: Context, version: String, done: Long, total: Long) {
            if (!canNotify(context)) return
            val nm = manager(context) ?: return
            val pct = if (total > 0) (done * 100 / total).toInt() else 0
            val note = Notification.Builder(context, PROGRESS)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(tr("Downloading Glass Keyboard {0}", version))
                .setContentText(if (total > 0) tr("{0}% of {1} MB", pct, "%.1f".format(total / 1_048_576f)) else tr("Starting..."))
                .setProgress(100, pct, total <= 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open(context, false))
                .addAction(Notification.Action.Builder(null, tr("Cancel"), PendingIntent.getBroadcast(context, 5, Intent(context, UpdateActionReceiver::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE)).build())
                .build()
            runCatching { nm.notify(NOTE_ID, note) }
        }

        /** Downloaded: one tap opens the app and starts Android's installer. */
        fun ready(context: Context, version: String) {
            if (!canNotify(context)) return
            val nm = manager(context) ?: return
            val note = Notification.Builder(context, CHANNEL)
                .setSmallIcon(com.glasskeyboard.app.R.drawable.ic_notification)
                .setContentTitle(tr("Glass Keyboard {0} is ready", version))
                .setContentText(tr("Tap Install to update."))
                .setContentIntent(open(context, false))
                .addAction(Notification.Action.Builder(null, tr("Install"), open(context, true)).build())
                .setAutoCancel(true)
                .build()
            runCatching { nm.notify(NOTE_ID, note) }
        }

        /** Put away once the update is open in the app. */
        fun clear(context: Context) {
            runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(NOTE_ID) }
        }

        const val EXTRA_UPDATE = "update"
        const val EXTRA_INSTALL = "install"
        private const val PROGRESS = "update_progress"
        const val ACTION_DOWNLOAD = "com.glasskeyboard.app.DOWNLOAD"
        const val ACTION_CANCEL = "com.glasskeyboard.app.CANCEL"
    }
}

/** Download and Cancel on the update notifications. */
class UpdateActionReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val u = (context.applicationContext as com.glasskeyboard.app.App).updater
        when (intent.action) {
            UpdateJob.ACTION_DOWNLOAD -> u.downloadLatest()
            UpdateJob.ACTION_CANCEL -> { u.cancel(); UpdateJob.clear(context) }
        }
    }
}
