package `in`.evorez.browser.browser

import `in`.evorez.browser.engine.ProfileKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilePolicyTest {

    @Test
    fun nameIsTrimmedAndCollapsed() {
        assertEquals("Work", cleanProfileName("  Work  "))
        assertEquals("My Stuff", cleanProfileName("My\t \n Stuff"))
        assertEquals("", cleanProfileName("   "))
        assertEquals("Plain", cleanProfileName("Plain"))
    }

    @Test
    fun nameIsCappedAt40() {
        val long = "a".repeat(50)
        assertEquals("a".repeat(40), cleanProfileName(long))
    }

    @Test
    fun kindMapping() {
        // Private always wins, even where named profiles are unsupported.
        assertEquals(ProfileKind.Private, profileKindForTab("p1", isPrivate = true, profilesSupported = false))
        assertEquals(ProfileKind.Private, profileKindForTab("", isPrivate = true, profilesSupported = true))
        assertEquals(ProfileKind.Normal, profileKindForTab("p1", isPrivate = false, profilesSupported = false))
        assertEquals(ProfileKind.Normal, profileKindForTab("", isPrivate = false, profilesSupported = true))
        assertEquals(ProfileKind.Named("p1"), profileKindForTab("p1", isPrivate = false, profilesSupported = true))
    }
}
