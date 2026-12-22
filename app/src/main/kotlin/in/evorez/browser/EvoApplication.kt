package `in`.evorez.browser

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.webkit.WebView

class EvoApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
        createNotificationChannels()
        container = AppContainer(this)
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DOWNLOADS, "Downloads", NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_MEDIA, "Media playback", NotificationManager.IMPORTANCE_LOW),
        )
    }

    companion object {
        const val CHANNEL_DOWNLOADS = "downloads"
        const val CHANNEL_MEDIA = "media"
    }
}
