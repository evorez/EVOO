package `in`.evorez.browser.browser

import `in`.evorez.browser.engine.WebPermission
import `in`.evorez.browser.model.PermissionDecision
import `in`.evorez.browser.model.SiteSettings

/**
 * The stored answer for a site permission request: the per-site decision when one
 * was remembered, otherwise the user's default for that permission. Protected media
 * has no default toggle, so it asks unless the site decision says otherwise.
 */
internal fun permissionDecision(
    site: SiteSettings?,
    permission: WebPermission,
    cameraDefault: PermissionDecision,
    microphoneDefault: PermissionDecision,
    locationDefault: PermissionDecision,
): PermissionDecision = when (permission) {
    WebPermission.CAMERA -> site?.camera ?: cameraDefault
    WebPermission.MICROPHONE -> site?.microphone ?: microphoneDefault
    WebPermission.LOCATION -> site?.location ?: locationDefault
    WebPermission.PROTECTED_MEDIA -> site?.protectedMedia ?: PermissionDecision.ASK
}
