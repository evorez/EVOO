package `in`.evorez.browser

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextReplacement
import org.junit.Test

/** Settings search: the header magnifier filters every setting; a result opens its page. */
class SettingsSearchTest : BrowserTest() {

    @Test
    fun searchFindsSettingAndOpensItsPage() {
        openMenu()
        tap("Settings")

        // The magnifier sits at the top-left of the Settings header.
        tapIcon("Search settings")

        compose.onNode(hasSetTextAction()).performTextReplacement("wallet")
        waitForText("Evo Wallet")

        tap("Evo Wallet")

        // The Wallet page replaced the index (no search button there), with
        // its title showing.
        waitFor("the Wallet page to open") {
            compose.onAllNodesWithContentDescription("Search settings").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Evo Wallet").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }
}
