package com.yourtime.app.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/**
 * Safety net, every hour (ReviveAlarm is the quick one): runs the self-check, which restarts the switcher if it is not running.
 * Needed because Android delays restarting an app that crashed twice within about a minute (up to ~30 min);
 * a scheduled job still starts the process. Costs a few milliseconds per run; Android batches it in Doze.
 */
class WatchdogJob : JobService() {
    override fun onStartJob(p: JobParameters?): Boolean {
        SelfCheck.run(applicationContext, "watchdog")
        return false
    }

    override fun onStopJob(p: JobParameters?) = false

    companion object {
        private const val ID = 4613
        private const val PERIOD_MS = 60 * 60_000L

        /** Schedule once (kept across reboots). Safe to call any time. */
        fun schedule(c: Context) {
            val js = c.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(ID)?.intervalMillis == PERIOD_MS) return
            runCatching {
                js.schedule(JobInfo.Builder(ID, ComponentName(c, WatchdogJob::class.java))
                    .setPeriodic(PERIOD_MS)
                    .setPersisted(true)
                    .build())
            }
        }
    }
}
