package `in`.evorez.browser.ui.browser

import androidx.compose.ui.unit.dp
import `in`.evorez.browser.model.ToolbarStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class OldToolbarTest {
    @Test
    fun thePillDropsButtonsBeforeTheAddressGetsCrowded() {
        assertEquals(OldContent.FULL, oldContentFitting(480.dp))
        assertEquals(OldContent.FULL, oldContentFitting(334.dp))
        // No room for the protection button next to a readable address any more.
        assertEquals(OldContent.COMPACT, oldContentFitting(333.dp))
        assertEquals(OldContent.COMPACT, oldContentFitting(288.dp))
        // Only the address and the menu are left.
        assertEquals(OldContent.MINIMAL, oldContentFitting(287.dp))
        assertEquals(OldContent.MINIMAL, oldContentFitting(200.dp))
    }

    @Test
    fun oldStylesReportTheirHeights() {
        assertEquals(50.dp, toolbarHeight(small = false, short = false, ToolbarStyle.FLOATING))
        assertEquals(50.dp, toolbarHeight(small = false, short = false, ToolbarStyle.DOCK))
        assertEquals(94.dp, toolbarHeight(small = false, short = false, ToolbarStyle.EXPANDED))
        assertEquals(36.dp, toolbarHeight(small = true, short = false, ToolbarStyle.FLOATING))
        assertEquals(36.dp, toolbarHeight(small = true, short = false, ToolbarStyle.DOCK))
        assertEquals(36.dp, toolbarHeight(small = true, short = false, ToolbarStyle.EXPANDED))
        // The old styles have no single-row "short screen" mode; the pill simply drops buttons.
        assertEquals(50.dp, toolbarHeight(small = false, short = true, ToolbarStyle.FLOATING))
    }

    @Test
    fun theIslandKeepsItsHeights() {
        assertEquals(116.dp, toolbarHeight(small = false, short = false, ToolbarStyle.ISLAND))
        assertEquals(48.dp, toolbarHeight(small = true, short = false, ToolbarStyle.ISLAND))
        assertEquals(48.dp, toolbarHeight(small = false, short = true, ToolbarStyle.ISLAND))
    }
}
