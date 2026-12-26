package `in`.evorez.browser.engine.webview

import android.annotation.SuppressLint
import android.content.Context
import android.view.ActionMode
import android.view.Menu
import android.view.MenuInflater
import android.view.View
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.WebView
import java.lang.reflect.Proxy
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
     * (the page reports selections to the session). A harmless stand-in mode is
     * returned instead of null — WebView's selection internals dereference the
     * returned mode, and a null one crashes the moment a selection starts.
     */
    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode =
        NoOpActionMode(context)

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

/** A selection action mode that does nothing and owns no floating toolbar. */
private class NoOpActionMode(context: Context) : ActionMode() {
    private val inflater = object : MenuInflater(context) {
        override fun inflate(resource: Int, menu: Menu?) {}
    }

    override fun getMenu(): Menu = NoOpMenu
    override fun getMenuInflater(): MenuInflater = inflater
    override fun getTitle(): CharSequence = ""
    override fun setTitle(title: CharSequence?) {}
    override fun setTitle(titleRes: Int) {}
    override fun getSubtitle(): CharSequence = ""
    override fun setSubtitle(subtitle: CharSequence?) {}
    override fun setSubtitle(subtitleRes: Int) {}
    override fun getCustomView(): View? = null
    override fun setCustomView(view: View?) {}
    override fun invalidate() {}
    override fun finish() {}
    override fun setTitleOptionalHint(titleOptional: Boolean) {}
    override fun getTitleOptionalHint(): Boolean = false
}

/** An empty menu that answers every call with a harmless default. */
private val NoOpMenu: Menu = Proxy.newProxyInstance(
    Menu::class.java.classLoader,
    arrayOf(Menu::class.java),
) { proxy, method, args ->
    when (method.name) {
        "toString" -> "NoOpMenu"
        "hashCode" -> System.identityHashCode(proxy)
        "equals" -> proxy === args?.getOrNull(0)
        else -> when (method.returnType) {
            java.lang.Boolean.TYPE -> false
            java.lang.Integer.TYPE -> 0
            java.lang.Long.TYPE -> 0L
            java.lang.Float.TYPE -> 0f
            java.lang.Double.TYPE -> 0.0
            java.lang.Character.TYPE -> '\u0000'
            CharSequence::class.java -> ""
            else -> null
        }
    }
} as Menu
