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
}
