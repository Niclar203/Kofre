package io.github.niclar203.kofre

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
import androidx.core.content.ContextCompat
import io.github.niclar203.kofre.core.CancelledError
import io.github.niclar203.kofre.core.Lang
import io.github.niclar203.kofre.core.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keeps the app alive while [FileTasks] copies, moves, compresses or extracts, and shows the progress. */
class FileTaskService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val awake by lazy { keepAwake() }
    private var lastStartId = 0

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.channel_files), NotificationManager.IMPORTANCE_LOW))
        goForeground()
        awake
        scope.launch {
            FileTasks.current.collect { op ->
                if (op == null) finish() else {
                    notifications.notify(PROGRESS_ID, progress(op))
                    // Android drops notifications that are updated too often.
                    delay(500)
                }
            }
        }
    }

    private fun goForeground() = ServiceCompat.startForeground(
        this, PROGRESS_ID, progress(FileTasks.current.value), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
    )

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        goForeground()
        if (intent?.action == ACTION_CANCEL) FileTasks.cancel()
        // It may have finished before getting here: without this the service would stay on.
        if (FileTasks.current.value == null) finish()
        return START_NOT_STICKY
    }

    /** Android 15+ limits how long these services may run. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        FileTasks.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        awake.release()
        super.onDestroy()
    }

    private fun finish() {
        val outcome = FileTasks.last
        // With the app visible, the screen itself already shows it.
        if (outcome != null && !AppVisibility.visible && outcome.problem !is CancelledError) {
            val text = outcome.problem?.userText(this) ?: outcome.notice?.text(this)
            val title = getString(if (outcome.problem == null) R.string.task_done else R.string.task_failed)
            notifications.notify(DONE_ID, base().setContentTitle(title).setContentText(text).setAutoCancel(true).build())
        }
        if (lastStartId != 0 && stopSelfResult(lastStartId)) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun progress(op: Operation?): Notification {
        val cancel = PendingIntent.getService(this, 3, Intent(this, FileTaskService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE)
        val percent = ((op?.progress ?: 0f) * 100).toInt()
        return base()
            .setContentTitle(getString(op?.label ?: R.string.preparing))
            .setContentText(if (percent > 0) "$percent %" else null)
            .setProgress(100, percent, percent == 0)
            .setOngoing(true)
            // Whatever finishes in a few seconds never shows the notification.
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .addAction(0, getString(R.string.cancel), cancel)
            .build()
    }

    private fun base() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setOnlyAlertOnce(true)
        .setContentIntent(PendingIntent.getActivity(this, 4, Intent(this, HomeActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

    companion object {
        private const val CHANNEL = "archivos"
        private const val PROGRESS_ID = 51
        private const val DONE_ID = 52
        private const val ACTION_CANCEL = "io.github.niclar203.kofre.CANCELAR_ARCHIVOS"

        /** If Android does not allow starting it, the operation goes on anyway, just without protection when leaving the app. */
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, FileTaskService::class.java)) }
        }
    }
}
