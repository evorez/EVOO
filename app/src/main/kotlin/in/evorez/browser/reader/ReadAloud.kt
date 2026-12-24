package `in`.evorez.browser.reader

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Paragraph-by-paragraph read aloud with the device's text-to-speech engine. */
class ReadAloud(context: Context) {
    private var engine: TextToSpeech? = null
    private var ready = false
    private var segments: List<String> = emptyList()
    private var language = ""
    private val app = context.applicationContext

    var playing by mutableStateOf(false)
        private set
    var position by mutableIntStateOf(0)
        private set
    var rate by mutableFloatStateOf(1f)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    val count: Int get() = segments.size

    fun start(article: Article) {
        stop()
        segments = listOf(article.title) + TextSegments.of(article.content)
        language = article.language
        position = 0
        play()
    }

    fun play() {
        if (segments.isEmpty()) return
        playing = true
        val current = engine
        if (current == null) {
            engine = TextToSpeech(app) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ready = true
                    configure()
                    if (playing) speak()
                } else {
                    problem = "No text-to-speech engine is available on this device"
                    playing = false
                }
            }
        } else if (ready) {
            configure()
            speak()
        }
    }

    fun pause() {
        playing = false
        engine?.stop()
    }

    fun skip(by: Int) {
        position = (position + by).coerceIn(0, (segments.size - 1).coerceAtLeast(0))
        if (playing) speak()
    }

    fun changeRate(value: Float) {
        rate = value.coerceIn(0.5f, 3f)
        engine?.setSpeechRate(rate)
        if (playing) speak()
    }

    fun stop() {
        playing = false
        engine?.stop()
        segments = emptyList()
        position = 0
    }

    fun shutdown() {
        stop()
        engine?.shutdown()
        engine = null
        ready = false
    }

    private fun configure() {
        val tts = engine ?: return
        if (language.isNotEmpty()) {
            val result = tts.setLanguage(Locale.forLanguageTag(language))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale.getDefault())
        }
        tts.setSpeechRate(rate)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                // Callbacks arrive on a binder thread.
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (!playing || utteranceId != position.toString()) return@post
                    if (position + 1 >= segments.size) {
                        playing = false
                        position = 0
                    } else {
                        position += 1
                        speak()
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    playing = false
                    problem = "Text-to-speech failed"
                }
            }
        })
    }

    private fun speak() {
        val tts = engine ?: return
        val text = segments.getOrNull(position) ?: return
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, position.toString())
    }
}
