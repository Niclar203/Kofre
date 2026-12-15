package io.github.niclar203.kofre.convert

import io.github.niclar203.kofre.keepAwake
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.github.niclar203.kofre.HomeActivity
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.Lang
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keeps Android from closing the app halfway through a conversion and shows the progress. */
class ConvertService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastStartId = 0

    /** Jobs from previous batches, so they are not counted again in the final message. */
    private val previous = ConvertManager.jobs.value.filter { !it.isActive }.map { it.id }.toSet()
    private val awake by lazy { keepAwake() }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_convert), NotificationManager.IMPORTANCE_LOW)
        )
        goForeground()
        awake
        scope.launch {
            ConvertManager.jobs.collect { jobs ->
                if (jobs.none { it.isActive }) {
                    finish(jobs)
                } else {
                    notifications.notify(PROGRESS_ID, progress(jobs))
                    // Android drops notifications that are updated too often.
                    delay(500)
                }
            }
        }
    }

    /** Android requires calling startForeground on every startForegroundService, not only when the service is created. */
    private fun goForeground() {
        val type = when {
            Build.VERSION.SDK_INT >= 35 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        ServiceCompat.startForeground(this, PROGRESS_ID, progress(ConvertManager.jobs.value), type)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        goForeground()
        if (intent?.action == ACTION_CANCEL) ConvertManager.cancelAll()
        // The queue may have emptied before getting here: without this the service would stay on.
        ConvertManager.jobs.value.let { jobs -> if (jobs.none { it.isActive }) finish(jobs) }
        return START_NOT_STICKY
    }

    /** Android 15+ limits how long these services may run. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        ConvertManager.cancelAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        awake.release()
        super.onDestroy()
    }

    private fun finish(jobs: List<ConvertJob>) {
        val batch = jobs.filter { it.id !in previous }
        val done = batch.count { it.status == JobStatus.DONE }
        val failed = batch.count { it.status == JobStatus.FAILED }
        if (done + failed > 0) {
            val text = listOfNotNull(
                if (done > 0) resources.getQuantityString(R.plurals.convert_done, done, done) else null,
                if (failed > 0) resources.getQuantityString(R.plurals.convert_failed, failed, failed) else null,
            ).joinToString(" · ")
            notifications.notify(DONE_ID, base().setContentTitle(getString(R.string.convert_finished)).setContentText(text).setAutoCancel(true).build())
        }
        // If another conversion just arrived, stopSelf(id) does not stop the service and it carries on with it.
        if (lastStartId != 0 && stopSelfResult(lastStartId)) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private fun progress(jobs: List<ConvertJob>): Notification {
        val running = jobs.firstOrNull { it.status == JobStatus.RUNNING }
        val waiting = jobs.count { it.status == JobStatus.WAITING }
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, ConvertService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE,
        )
        return base()
            .setContentTitle(getString(R.string.convert_running))
            .setContentText((running?.name ?: getString(R.string.preparing)) + if (waiting > 0) " · " + resources.getQuantityString(R.plurals.waiting, waiting, waiting) else "")
            .setProgress(100, ((running?.progress ?: 0f) * 100).toInt(), running == null || running.progress == 0f)
            .setOngoing(true)
            .addAction(0, getString(R.string.cancel), cancel)
            .build()
    }

    private fun base() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setOnlyAlertOnce(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 2, Intent(this, HomeActivity::class.java).setAction(HomeActivity.ACTION_CONVERSIONS),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        )

    companion object {
        private const val CHANNEL = "conversiones"
        private const val PROGRESS_ID = 41
        private const val DONE_ID = 42
        private const val ACTION_CANCEL = "io.github.niclar203.kofre.CANCELAR"
    }
}
