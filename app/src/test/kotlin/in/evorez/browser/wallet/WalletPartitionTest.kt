package `in`.evorez.browser.wallet

import `in`.evorez.browser.engine.ProfileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Per-profile wallet partitions (Phase 13): the legacy Normal partition must
 * stay suffix-less so existing wallets are preserved in place, private tabs
 * get no wallet, and named profiles never collide with each other or Normal.
 */
class WalletPartitionTest {
    @Test
    fun `normal keeps the legacy empty suffix`() {
        assertEquals("", walletStorageSuffix(ProfileKind.Normal))
    }

    @Test
    fun `private gets no wallet partition`() {
        assertNull(walletStorageSuffix(ProfileKind.Private))
    }

    @Test
    fun `named profiles get sanitized hash-suffixed partitions`() {
        val work = walletStorageSuffix(ProfileKind.Named("Work"))
        assertTrue(work!!.startsWith("_named_work_"))
        assertTrue(work.all { it.isLowerCase() || it.isDigit() || it == '_' })
    }

    @Test
    fun `distinct profile ids stay distinct even when names sanitize alike`() {
        assertNotEquals(
            walletStorageSuffix(ProfileKind.Named("My Profile")),
            walletStorageSuffix(ProfileKind.Named("my_profile")),
        )
        assertNotEquals(
            walletStorageSuffix(ProfileKind.Named("a")),
            walletStorageSuffix(ProfileKind.Named("b")),
        )
        assertNotEquals("", walletStorageSuffix(ProfileKind.Named("")))
    }

    @Test
    fun `suffixes are stable across calls`() {
        assertEquals(
            walletStorageSuffix(ProfileKind.Named("ünïcödé profile")),
            walletStorageSuffix(ProfileKind.Named("ünïcödé profile")),
        )
    }
}
