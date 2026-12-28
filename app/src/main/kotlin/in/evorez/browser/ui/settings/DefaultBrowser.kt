package `in`.evorez.browser.ui.settings

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.EvoPalette.Tiles
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.ui.app

/** Whether links from other apps open in EVO, and a way to choose that. */
@Composable
internal fun DefaultBrowserRow() {
    val context = LocalContext.current
    val vm = app.vm
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose {}
    }
    val isDefault = remember(resumed) { runCatching { isDefaultBrowser(context) }.getOrDefault(false) }
    var asked by remember { mutableLongStateOf(0L) }

    fun openDefaultApps() {
        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            .onFailure { vm.message = UiMessage("Open Android Settings, then Apps, Default apps") }
    }

    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        resumed++
        // Android answers at once, without asking, after "Don't ask again".
        if (result.resultCode != Activity.RESULT_OK && SystemClock.elapsedRealtime() - asked < 800) openDefaultApps()
    }

    // Once EVO is the default browser there is nothing left to choose.
    if (isDefault) return

    ListRow(
        "Default browser",
        subtitle = "Set EVO to open links from other apps",
        glyph = Glyphs.Globe,
        tile = Tiles.Sky,
        opensPage = true,
        onClick = {
            val roles = if (Build.VERSION.SDK_INT >= 29) context.getSystemService(RoleManager::class.java) else null
            if (!isDefault && Build.VERSION.SDK_INT >= 29 && roles?.isRoleAvailable(RoleManager.ROLE_BROWSER) == true) {
                asked = SystemClock.elapsedRealtime()
                request.launch(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
            } else {
                openDefaultApps()
            }
        },
    )
}

private fun isDefaultBrowser(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 29) {
        val roles = context.getSystemService(RoleManager::class.java)
        if (roles?.isRoleAvailable(RoleManager.ROLE_BROWSER) == true) return roles.isRoleHeld(RoleManager.ROLE_BROWSER)
    }
    val probe = Intent(Intent.ACTION_VIEW, "http://www.example.com".toUri())
    return context.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == context.packageName
}
