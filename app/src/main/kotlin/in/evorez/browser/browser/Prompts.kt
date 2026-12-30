package `in`.evorez.browser.browser

import android.content.Intent
import `in`.evorez.browser.engine.DownloadRequest
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.HttpAuthRequest
import `in`.evorez.browser.engine.JsDialogRequest
import `in`.evorez.browser.engine.PermissionPrompt
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.engine.WebPermission

/** A question a page or the browser needs the user to answer, shown one at a time. */
sealed interface Prompt {
    /** The tab that asked; its prompts are cancelled when it closes. */
    val session: EngineSession?

    /** Asked by a private tab, so only shown while private tabs are on screen. */
    val fromPrivateTab: Boolean get() = session?.profile == ProfileKind.Private

    /** Declines the request, releasing anything the page is waiting on. */
    fun dismiss()

    class Js(override val session: EngineSession, val request: JsDialogRequest, val offerSuppress: Boolean) : Prompt {
        override fun dismiss() = request.cancel()
    }

    class Permission(
        override val session: EngineSession,
        val request: PermissionPrompt,
        val host: String,
        /** Permissions not already decided by the user's settings. */
        val asking: List<WebPermission>,
    ) : Prompt {
        override fun dismiss() = request.deny()
    }

    class Auth(override val session: EngineSession, val request: HttpAuthRequest) : Prompt {
        override fun dismiss() = request.cancel()
    }

    class External(
        override val session: EngineSession?,
        val url: String,
        val appName: String?,
        val intent: Intent?,
        val fallbackUrl: String?,
    ) : Prompt {
        override fun dismiss() = Unit
    }

    /** EVO2-18: a login was submitted; ask before keeping it. */
    class SavePassword(
        override val session: EngineSession,
        val host: String,
        val username: String,
        val password: String,
    ) : Prompt {
        override fun dismiss() = Unit
    }

    class Download(
        override val session: EngineSession?,
        val request: DownloadRequest,
        val fileName: String,
        val dangerous: Boolean,
        val private: Boolean,
    ) : Prompt {
        override val fromPrivateTab get() = private

        override fun dismiss() = Unit
    }
}

/** A brief notice, optionally with one action such as Undo. */
class UiMessage(
    val text: String,
    val actionLabel: String? = null,
    /** Offers to undo closing tabs, so it is withdrawn once that can't be done any more. */
    val undoesClose: Boolean = false,
    val action: (() -> Unit)? = null,
)
