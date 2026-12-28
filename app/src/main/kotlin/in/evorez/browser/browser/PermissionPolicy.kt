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

/**
 * [SiteSettings] with one permission's remembered decision applied; the other
 * three answers are left exactly as they were.
 */
internal fun SiteSettings.withPermission(permission: WebPermission, decision: PermissionDecision): SiteSettings =
    when (permission) {
        WebPermission.CAMERA -> copy(camera = decision)
        WebPermission.MICROPHONE -> copy(microphone = decision)
        WebPermission.LOCATION -> copy(location = decision)
        WebPermission.PROTECTED_MEDIA -> copy(protectedMedia = decision)
    }

/**
 * The permissions to actually grant for an answer. Permissions already allowed by
 * a stored decision or a default pass either way; honouring an "allow" also
 * grants what was just asked (each once). Denying grants nothing new.
 */
internal fun answerGrant(
    requested: List<WebPermission>,
    asking: List<WebPermission>,
    allow: Boolean,
    decision: (WebPermission) -> PermissionDecision,
): List<WebPermission> {
    val allowed = requested.filter { decision(it) == PermissionDecision.ALLOW }
    return if (allow) (allowed + asking).distinct() else allowed
}
