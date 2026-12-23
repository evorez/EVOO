package `in`.evorez.browser.design

import android.os.Build
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch

/**
 * A card that floats just above the bottom edge, in its own window; the rows in it are grouped
 * like those of a [GroupedList]. On Android 12+ the window blurs everything behind it,
 * including web pages, using the system compositor (real blur; off in battery saver).
 */
@Composable
fun EvoSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable (dismiss: () -> Unit) -> Unit,
) {
    val motion = Evo.motion
    val glass = Evo.glass
    val colors = Evo.colors
    val context = LocalContext.current
    // Cross-window blur can be missing (older devices, battery saver, some GPUs).
    val blursBehind = Build.VERSION.SDK_INT >= 31 && glass.blur > 0.dp &&
        context.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled
    val corner = glass.corner(36.dp)
    val fill = if (blursBehind) glass.sheetFill else glass.sheetFill.coerceAtLeast(0.94f)
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(1f) }
    var height by remember { mutableFloatStateOf(1f) }
    val dismiss: () -> Unit = {
        scope.launch {
            offset.animateTo(1f, motion.effects())
            onDismiss()
        }
    }
    LaunchedEffect(Unit) { offset.animateTo(0f, motion.spatial(0.001f)) }
    // Read outside the dialog: inside it, the window is only as tall as the sheet.
    val windowHeight = LocalWindowInfo.current.containerSize.height

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        val density = LocalDensity.current
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            window.setGravity(Gravity.BOTTOM)
            window.setDimAmount(if (colors.isDark) 0.4f else 0.2f)
            if (Build.VERSION.SDK_INT >= 31 && blursBehind) {
                window.addFlags(LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply { blurBehindRadius = with(density) { glass.blur.roundToPx() } }
            }
        }
        val maxHeight = with(density) { (windowHeight * 0.86f).toDp() }
        val draggable = rememberDraggableState { delta ->
            scope.launch { offset.snapTo((offset.value + delta / height).coerceIn(0f, 1f)) }
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }
                    .graphicsLayer { translationY = offset.value * (size.height + 60.dp.toPx()) }
                    .clip(GlassShape(GlassCorners.ALL, corner))
                    .glassBody(glass, colors, if (colors.isDark) colors.surface else colors.background, fill, GlassCorners.ALL, corner)
                    .semantics { paneTitle = title }
                    .heightIn(max = maxHeight),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .draggable(
                            draggable,
                            Orientation.Vertical,
                            onDragStopped = { velocity ->
                                if (offset.value > 0.3f || velocity > 1400f) dismiss() else offset.animateTo(0f, motion.spatial(0.001f))
                            },
                        )
                        .padding(top = 7.dp, bottom = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.width(36.dp).height(5.dp).clip(CircleShape).background(Evo.colors.text.copy(alpha = 0.2f)))
                }
                ScaledDensity {
                    val card = if (colors.isDark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.72f)
                    CompositionLocalProvider(LocalCardColor provides card) {
                        GroupedList(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp), margin = 14.dp) {
                            content(dismiss)
                        }
                    }
                }
            }
        }
    }
}
