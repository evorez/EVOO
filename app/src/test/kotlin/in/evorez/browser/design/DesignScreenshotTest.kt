package `in`.evorez.browser.design

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import `in`.evorez.browser.model.BrowserSettings
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pixel record of the core design-system components, rendered on the JVM by
 * Robolectric (native graphics). Goldens live in `src/test/screenshot/`; refresh
 * them with `-Proborazzi.test.record=true` on a deliberate visual change.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class DesignScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun designComponents() {
        composeRule.setContent {
            EvoTheme(BrowserSettings()) {
                Column {
                    Chip(text = "Selected", selected = true, onClick = {})
                    Chip(text = "Unselected", selected = false, onClick = {})
                    EvoButton(text = "Continue", onClick = {})
                }
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
