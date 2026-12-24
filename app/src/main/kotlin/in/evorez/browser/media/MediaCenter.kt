package `in`.evorez.browser.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.core.content.ContextCompat
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.MediaState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NowPlaying(
    val session: EngineSession,
    val title: String,
    val source: String,
    val private: Boolean,
    val playing: Boolean,
    val isVideo: Boolean,
)

/** The one media element EVO exposes to system controls: the latest to start playing. */
class MediaCenter(private val context: Context) {
    private val mutableCurrent = MutableStateFlow<NowPlaying?>(null)
    val current: StateFlow<NowPlaying?> = mutableCurrent.asStateFlow()

    val mediaSession: MediaSession by lazy {
        MediaSession(context, "EVO").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = command("play")
                override fun onPause() = command("pause")
                override fun onFastForward() = command("seek:10")
                override fun onRewind() = command("seek:-10")
            })
        }
    }

    /** Headphones unplugged or a Bluetooth device gone: pause rather than play out loud. */
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onBecomingNoisy()
        }
    }
    private var listening = false

    fun onBecomingNoisy() = command("pause")

    fun update(session: EngineSession, media: MediaState, title: String, source: String, private: Boolean) {
        val previous = mutableCurrent.value
        val next = when {
            // Muted autoplay doesn't take over the system controls.
            media.playing && (!media.muted || previous?.session === session) -> NowPlaying(
                session,
                if (private) "Private tab" else media.title.ifBlank { title },
                if (private) "EVO" else source,
                private,
                playing = true,
                isVideo = media.isVideo,
            )
            previous?.session === session -> previous.copy(playing = false)
            else -> return
        }
        mutableCurrent.value = next
        publish(next)
        listenForNoise(next.playing)
    }

    fun release(session: EngineSession) {
        if (mutableCurrent.value?.session !== session) return
        mutableCurrent.value = null
        mediaSession.isActive = false
        listenForNoise(false)
    }

    fun command(command: String) {
        mutableCurrent.value?.session?.sendMediaCommand(command)
    }

    fun toggle() = command(if (mutableCurrent.value?.playing == true) "pause" else "play")

    private fun listenForNoise(listen: Boolean) {
        if (listen == listening) return
        listening = listen
        if (listen) {
            ContextCompat.registerReceiver(context, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        } else {
            context.unregisterReceiver(noisy)
        }
    }

    private fun publish(now: NowPlaying) {
        mediaSession.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, now.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, now.source)
                .build(),
        )
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND
        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    if (now.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    1f,
                )
                .build(),
        )
        mediaSession.isActive = true
    }
}
