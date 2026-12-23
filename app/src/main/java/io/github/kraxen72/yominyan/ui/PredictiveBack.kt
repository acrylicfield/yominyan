package io.github.kraxen72.yominyan.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

/**
 * Calls [onBack] when the user goes back. While the user drags the back gesture, the modified
 * screen shrinks to 90 %, slides away from the edge the swipe started at and follows the finger
 * up and down, as Material 3's predictive back for full screens does; a cancelled gesture
 * springs it back to full size.
 */
@Composable
fun Modifier.predictiveBack(onBack: () -> Unit, enabled: Boolean = true): Modifier {
    var progress by remember { mutableFloatStateOf(0f) }
    var swipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var startY by remember { mutableFloatStateOf(Float.NaN) }
    var touchY by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val currentOnBack by rememberUpdatedState(onBack)

    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect { event ->
                if (!dragging) startY = event.touchY
                dragging = true
                // Material's emphasized-decelerate curve: the screen moves most at the start of the drag
                progress = BACK_EASING.transform(event.progress)
                swipeEdge = event.swipeEdge
                touchY = event.touchY
            }
            dragging = false
            // the screen keeps its shrunk size while the navigation animates it out
            currentOnBack()
        } catch (cancelled: CancellationException) {
            dragging = false
            progress = 0f
            throw cancelled
        }
    }

    // follows the finger exactly while dragging, and springs back after a cancelled gesture
    val shown by animateFloatAsState(progress, animationSpec = if (dragging) snap() else spring(), label = "predictive back")
    val shownTouchY by animateFloatAsState(touchY, animationSpec = if (dragging) snap() else spring(), label = "predictive back y")

    return graphicsLayer {
        val scale = 1f - BACK_SCALE_DROP * shown
        scaleX = scale
        scaleY = scale

        val direction = if (swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
        translationX = direction * size.width * BACK_SHIFT_FRACTION * shown

        // the layer can be asked for its values before it has a size
        val maxShiftY = (size.height / 20f - 8.dp.toPx()).coerceAtLeast(0f)
        val dragY = if (startY.isNaN()) 0f else shownTouchY - startY
        translationY = dragY.coerceIn(-maxShiftY, maxShiftY) * shown

        shape = RoundedCornerShape((BACK_CORNER * shown).dp)
        clip = shown > 0f
    }
}

// how far the screen shrinks, moves (as a share of its width) and rounds its corners at the end
// of the gesture
private const val BACK_SCALE_DROP = 0.1f
private const val BACK_SHIFT_FRACTION = 0.18f
private const val BACK_CORNER = 32
private val BACK_EASING = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
