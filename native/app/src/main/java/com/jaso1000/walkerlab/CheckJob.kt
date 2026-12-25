package com.jaso1000.walkerlab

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
import com.jaso1000.walkerlab.data.News
import com.jaso1000.walkerlab.data.checks
import com.jaso1000.walkerlab.data.news
import com.jaso1000.walkerlab.data.summary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Looks for new downloads and requests every so often, and says so. */
class CheckJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(p: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.IO).launch { runCatching { check(this@CheckJob) }; jobFinished(p, false) }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { work?.cancel(); return false }

    companion object {
        private const val ID = 7
        private const val CHANNEL = "news"

        /** Starts, changes or stops the regular look, to match what's chosen. */
        fun schedule(ctx: Context) {
            if (BuildConfig.TV) return
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            val p = (ctx.applicationContext as WalkerLabApp).state.checks
            if (p == null || !p.on) { js.cancel(ID); return }
            val every = p.intervalMinutes.coerceAtLeast(15) * 60_000L
            // Left alone when nothing changed: scheduling again would start its wait over.
            if (js.allPendingJobs.any { it.id == ID && it.intervalMillis == every }) return
            js.schedule(JobInfo.Builder(ID, ComponentName(ctx, CheckJob::class.java)).setPeriodic(every).setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())
        }

        fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        /** Looks now. Returns how much was new. */
        suspend fun check(ctx: Context): Int {
            val all = (ctx.applicationContext as WalkerLabApp).state.news()
            all.summary()?.let { show(ctx, it) }
            return all.size
        }

        private fun show(ctx: Context, n: News) {
            if (!allowed(ctx)) return
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val b = if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "New downloads and requests", NotificationManager.IMPORTANCE_DEFAULT))
                Notification.Builder(ctx, CHANNEL)
            } else @Suppress("DEPRECATION") Notification.Builder(ctx)
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            nm.notify((System.currentTimeMillis() / 1000).toInt(), b.setSmallIcon(R.drawable.notify).setContentTitle(n.title).setContentText(n.body).setStyle(Notification.BigTextStyle().bigText(n.body)).setContentIntent(open).setAutoCancel(true).build())
        }
    }
}
