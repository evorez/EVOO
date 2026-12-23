package `in`.evorez.browser.media

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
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
import kotlinx.coroutines.launch

/** Keeps the process alive and shows system media controls while playing in the background. */
@AndroidEntryPoint
class MediaPlaybackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null

    @Inject lateinit var media: MediaCenter

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val now = media.current.value
        if (now != null) show(notification(now)) else show(placeholder())
        if (intent?.action == ACTION_TOGGLE) media.toggle()
        if (intent?.action == ACTION_STOP) {
            media.command("pause")
            finish()
            return START_NOT_STICKY
        }
        if (watcher == null) {
            watcher = scope.launch {
                media.current.collect { if (it == null) finish() else show(notification(it)) }
            }
        }
        return START_NOT_STICKY
    }

    private fun finish() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun show(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun builder() = Notification.Builder(this, EvoApplication.CHANNEL_MEDIA)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .setOnlyAlertOnce(true)

    private fun placeholder(): Notification = builder().setContentTitle("EVO").build()

    private fun action(icon: Int, title: String, action: String): Notification.Action {
        val intent = PendingIntent.getService(
            this, action.hashCode(), Intent(this, MediaPlaybackService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Action.Builder(Icon.createWithResource(this, icon), title, intent).build()
    }

    private fun notification(now: NowPlaying): Notification = builder()
        .setContentTitle(now.title)
        .setContentText(now.source)
        .setOngoing(now.playing)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .addAction(
            if (now.playing) action(android.R.drawable.ic_media_pause, "Pause", ACTION_TOGGLE)
            else action(android.R.drawable.ic_media_play, "Play", ACTION_TOGGLE),
        )
        .addAction(action(android.R.drawable.ic_menu_close_clear_cancel, "Stop", ACTION_STOP))
        .setStyle(Notification.MediaStyle().setMediaSession(media.mediaSession.sessionToken).setShowActionsInCompactView(0))
        .build()

    companion object {
        private const val NOTIFICATION_ID = 7002
        private const val ACTION_TOGGLE = "in.evorez.browser.MEDIA_TOGGLE"
        private const val ACTION_STOP = "in.evorez.browser.MEDIA_STOP"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, MediaPlaybackService::class.java)) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MediaPlaybackService::class.java))
        }
    }
}
