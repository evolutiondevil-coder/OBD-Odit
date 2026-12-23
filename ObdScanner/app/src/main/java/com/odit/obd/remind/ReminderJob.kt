package com.odit.obd.remind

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
import com.odit.obd.MainActivity
import com.odit.obd.R
import com.odit.obd.garage.Garage
import com.odit.obd.ui.serviceLine
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import kotlin.concurrent.thread

/** Runs a few times a day, also after a restart of the phone, and shows the notifications that are due. */
class ReminderJob : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        thread {
            runCatching { check(this) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        const val PREF_ON = "reminders"
        private const val PREF_SENT = "remindersSent"
        private const val CHANNEL = "deadlines"
        private const val JOB_ID = 31
        private const val DAY = 24L * 3600 * 1000

        /** Switches the regular check on or off. Safe to call again and again. */
        fun schedule(context: Context, on: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java) ?: return
            if (!on) {
                jobs.cancel(JOB_ID)
                return
            }
            if (jobs.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, ReminderJob::class.java))
                // Phones like to run such jobs at night, when nothing is shown: several runs a day make sure
                // that one falls in the daytime.
                .setPeriodic(DAY / 4)
                .setPersisted(true)
                .build()
            runCatching { jobs.schedule(job) }
        }

        /** Shows what is due and remembers it, so that the same thing is not repeated every day. */
        internal fun check(context: Context, now: Long = System.currentTimeMillis()): List<Reminder> {
            val prefs = context.getSharedPreferences("odit", Context.MODE_PRIVATE)
            if (!prefs.getBoolean(PREF_ON, true)) return emptyList()
            // Not in the middle of the night: the next run comes in a few hours.
            val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
            if (hour !in 8..21) return emptyList()
            val manager = context.getSystemService(NotificationManager::class.java) ?: return emptyList()
            // Without permission nothing would show: do not mark it as told.
            if (!manager.areNotificationsEnabled()) return emptyList()
            val cars = Garage(File(context.filesDir, "garage")).all()
            val sent = prefs.getString(PREF_SENT, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?.let { o -> o.keys().asSequence().associateWith { k -> o.getString(k) } }.orEmpty()
            val all = Reminders.all(
                cars, now,
                nameOf = { c ->
                    c.title ?: listOfNotNull(c.user.make ?: c.online?.make, c.user.model ?: c.online?.model).joinToString(" ").ifBlank { c.name ?: c.vin ?: "Автомобил" }
                },
                serviceText = { serviceLine(it.service.status(now)).replaceFirstChar { ch -> ch.lowercase() } },
            )
            val due = Reminders.due(all, sent)
            if (due.isNotEmpty()) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Срокове и обслужване", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "Технически преглед, застраховки, винетка и обслужване"
                    },
                )
                for (r in due) manager.notify(r.key.hashCode(), notification(context, r))
            }
            // Only what still matters is kept.
            prefs.edit().putString(PREF_SENT, JSONObject(all.associate { it.key to it.stage }).toString()).apply()
            return due
        }

        private fun notification(context: Context, r: Reminder) = android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(r.title)
            .setContentText(r.text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(r.text))
            .setColor(0xFF2B9B50.toInt())
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0,
                    Intent(context, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_GARAGE, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
    }
}
