package `in`.evorez.browser.downloads

import android.app.Notification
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
import dagger.hilt.android.AndroidEntryPoint
import `in`.evorez.browser.EvoApplication
import `in`.evorez.browser.MainActivity
import `in`.evorez.browser.R
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Foreground service that exists only while downloads are running. */
@AndroidEntryPoint
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null

    @Inject lateinit var controller: DownloadController

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        show(notification("Starting download", 0, true))
        if (intent?.action == ACTION_PAUSE_ALL) controller.pauseAll()
        if (watcher == null) {
            watcher = scope.launch {
                combine(controller.active, controller.progress) { active, progress -> active to progress }.collect { (active, progress) ->
                    if (active == 0) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collect
                    }
                    val known = progress.values.filter { it.total > 0 }
                    val percent = if (known.isEmpty()) 0 else (known.sumOf { it.bytes } * 100 / known.sumOf { it.total }).toInt()
                    val title = if (active == 1) "Downloading 1 file" else "Downloading $active files"
                    show(notification(title, percent, known.isEmpty()))
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15 limits data-sync services; pause cleanly so downloads can be resumed. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        controller.pauseAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(title: String, percent: Int, indeterminate: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_SHOW_DOWNLOADS),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val pause = PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_PAUSE_ALL), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, EvoApplication.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setProgress(100, percent, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Pause", pause)
            .build()
    }

    private fun show(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    companion object {
        private const val NOTIFICATION_ID = 7001
        private const val ACTION_PAUSE_ALL = "in.evorez.browser.PAUSE_DOWNLOADS"

        fun start(context: Context) {
            // Fails only if started from the background, in which case the transfer still runs.
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
        }
    }
}
