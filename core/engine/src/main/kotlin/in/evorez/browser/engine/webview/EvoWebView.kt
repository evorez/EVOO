package `in`.evorez.browser.engine.webview

import android.annotation.SuppressLint
import android.content.Context
import android.view.ActionMode
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.WebView
import kotlin.math.abs

/**
 * WebView with scroll reporting, an overscroll-aware pull gesture (only when the
 * root scroller itself is at the top, so inner scrollers are not hijacked) and the
 * no-personalised-learning keyboard flag for private tabs.
 */
@SuppressLint("ViewConstructor") // Only ever created in code.
internal class EvoWebView(context: Context, private val incognito: Boolean) : WebView(context) {
    init {
        // Stay visible to the platform autofill, so password managers can fill web logins.
        importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_YES
    }

    var scrollListener: ((scrollY: Int, delta: Int) -> Unit)? = null
    var pullListener: ((distance: Float, released: Boolean) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var startedAtTop = false
    private var overscrolledAtTop = false
    private var pulling = false

    /**
     * No platform selection menu: EVO draws its own capsule for text selection
     * (the page reports selections to the session). Returning null suppresses it.
     */
    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? = null

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(outAttrs)
        if (incognito) outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        return connection
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        scrollListener?.invoke(t, t - oldt)
    }

    override fun onOverScrolled(scrollX: Int, scrollY: Int, clampedX: Boolean, clampedY: Boolean) {
        super.onOverScrolled(scrollX, scrollY, clampedX, clampedY)
        if (clampedY && scrollY <= 0) overscrolledAtTop = true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val listener = pullListener
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                startedAtTop = scrollY <= 0
                overscrolledAtTop = false
                pulling = false
            }
            MotionEvent.ACTION_MOVE -> if (listener != null && startedAtTop && event.pointerCount == 1) {
                val dy = event.y - downY
                val dx = abs(event.x - downX)
                if (!pulling && overscrolledAtTop && dy > touchSlop * 2 && dy > dx * 1.5f) pulling = true
                if (pulling) listener(dy.coerceAtLeast(0f), false)
            }
            MotionEvent.ACTION_UP -> if (pulling) {
                listener?.invoke((event.y - downY).coerceAtLeast(0f), true)
                pulling = false
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> if (pulling) {
                listener?.invoke(0f, true)
                pulling = false
            }
        }
        return super.onTouchEvent(event)
    }
}
