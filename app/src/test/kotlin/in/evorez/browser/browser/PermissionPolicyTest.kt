package `in`.evorez.browser.browser

import `in`.evorez.browser.engine.WebPermission
import `in`.evorez.browser.model.PermissionDecision
import `in`.evorez.browser.model.SiteSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionPolicyTest {

    private fun decide(
        permission: WebPermission,
        site: SiteSettings? = null,
        camera: PermissionDecision = PermissionDecision.ASK,
        microphone: PermissionDecision = PermissionDecision.ASK,
        location: PermissionDecision = PermissionDecision.ASK,
    ) = permissionDecision(site, permission, camera, microphone, location)

    @Test
    fun siteDecisionWinsOverDefault() {
        val site = SiteSettings(
            host = "example.com",
            camera = PermissionDecision.ALLOW,
            location = PermissionDecision.BLOCK,
        )
        assertEquals(
            PermissionDecision.ALLOW,
            decide(WebPermission.CAMERA, site, camera = PermissionDecision.BLOCK),
        )
        assertEquals(
            PermissionDecision.BLOCK,
            decide(WebPermission.LOCATION, site, location = PermissionDecision.ALLOW),
        )
    }

    @Test
    fun defaultsApplyWithoutSiteDecision() {
        val site = SiteSettings(host = "example.com")
        assertEquals(
            PermissionDecision.BLOCK,
            decide(WebPermission.CAMERA, site, camera = PermissionDecision.BLOCK),
        )
        assertEquals(
            PermissionDecision.ALLOW,
            decide(WebPermission.MICROPHONE, site, microphone = PermissionDecision.ALLOW),
        )
        assertEquals(PermissionDecision.ASK, decide(WebPermission.LOCATION, site))
        assertEquals(
            PermissionDecision.BLOCK,
            decide(WebPermission.LOCATION, location = PermissionDecision.BLOCK),
        )
    }

    @Test
    fun protectedMediaAsksUnlessSiteDecided() {
        assertEquals(PermissionDecision.ASK, decide(WebPermission.PROTECTED_MEDIA))
        assertEquals(
            PermissionDecision.ASK,
            decide(WebPermission.PROTECTED_MEDIA, SiteSettings(host = "example.com")),
        )
        val site = SiteSettings(host = "example.com", protectedMedia = PermissionDecision.ALLOW)
        assertEquals(PermissionDecision.ALLOW, decide(WebPermission.PROTECTED_MEDIA, site))
    }

    @Test
    fun answerGrantHonoursAllowAndDeny() {
        val requested = listOf(WebPermission.CAMERA, WebPermission.MICROPHONE, WebPermission.LOCATION)
        fun grant(allow: Boolean, asking: List<WebPermission>) = answerGrant(
            requested = requested,
            asking = asking,
            allow = allow,
        ) { permission ->
            if (permission == WebPermission.LOCATION) PermissionDecision.ALLOW else PermissionDecision.ASK
        }
        // Allow: the already-allowed permission plus what was asked, each once.
        assertEquals(
            listOf(WebPermission.LOCATION, WebPermission.CAMERA),
            grant(allow = true, asking = listOf(WebPermission.CAMERA)),
        )
        // Deny: only what was already allowed passes.
        assertEquals(listOf(WebPermission.LOCATION), grant(allow = false, asking = listOf(WebPermission.CAMERA)))
        // Nothing allowed and denied: an empty grant.
        assertEquals(
            emptyList<WebPermission>(),
            answerGrant(requested, listOf(WebPermission.CAMERA), allow = false) { PermissionDecision.ASK },
        )
    }

    @Test
    fun withPermissionWritesOnlyThatAnswer() {
        val site = SiteSettings(host = "example.com", camera = PermissionDecision.BLOCK)
        val updated = site.withPermission(WebPermission.CAMERA, PermissionDecision.ALLOW)
            .withPermission(WebPermission.PROTECTED_MEDIA, PermissionDecision.BLOCK)
        assertEquals(PermissionDecision.ALLOW, updated.camera)
        assertEquals(PermissionDecision.BLOCK, updated.protectedMedia)
        assertEquals(null, updated.microphone)
        assertEquals(null, updated.location)
        assertEquals("example.com", updated.host)
    }
}
