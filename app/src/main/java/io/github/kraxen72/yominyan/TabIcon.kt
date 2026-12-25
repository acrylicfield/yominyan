package io.github.kraxen72.yominyan

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** The width and height that the shapes below are drawn in, as in the icons themselves. */
private const val VIEWPORT = 960f

/** Material's highlight behind the icon of the selected tab. */
private val HIGHLIGHT_WIDTH = 56.dp
private val HIGHLIGHT_HEIGHT = 32.dp

/**
 * A tab's icon, which does something catlike when the user taps the tab: the magnifier finds a cat, the
 * book grows a tail, and a paw bats the gear.
 *
 * @param tapCount how often the user has tapped the tab; every change plays the animation
 */
@Composable
fun TabIcon(tab: Tab, selected: Boolean, tapCount: Int) = when (tab) {
    Tab.Search -> LensIcon(selected, tapCount)
    Tab.Dictionaries -> BookIcon(selected, tapCount)
    Tab.Settings -> GearIcon(selected, tapCount)
}

/** Runs [play] after a tap. What it animates starts over with `remember(tapCount)`, so no frame shows the old state. */
@Composable
internal fun OnTap(tapCount: Int, play: suspend CoroutineScope.() -> Unit) =
    LaunchedEffect(tapCount) { if (tapCount > 0) coroutineScope(play) }

@Composable
internal fun PlainIcon(tab: Tab, modifier: Modifier) = Icon(painterResource(tab.icon), contentDescription = null, modifier = modifier)

/** Runs [draw] in the units of [VIEWPORT]. */
internal fun DrawScope.inViewport(draw: DrawScope.() -> Unit) = scale(size.width / VIEWPORT, pivot = Offset.Zero, block = draw)

internal fun pathOf(data: String): Path = PathParser().parsePathString(data).toPath()

/** The outline of the highlight, which keeps what an icon draws beyond its own size off the label. */
internal fun CacheDrawScope.highlightClip(): Path {
    val center = Offset(size.width / 2, size.height / 2)
    val halfHighlight = Offset(HIGHLIGHT_WIDTH.toPx() / 2, HIGHLIGHT_HEIGHT.toPx() / 2)
    val highlight = Rect(center - halfHighlight, center + halfHighlight)
    return Path().apply { addRoundRect(RoundRect(highlight, CornerRadius(highlight.height / 2))) }
}

/** A book that has a tail while its tab is selected. */
@Composable
private fun BookIcon(selected: Boolean, tapCount: Int) {
    val color = LocalContentColor.current
    // before the first tap, the tail of the selected tab is there already
    val length = remember(tapCount) { Animatable(if (tapCount > 0) 0f else 1f) }
    val angle = remember(tapCount) { Animatable(0f) }

    OnTap(tapCount) {
        launch { length.animateTo(1f, tween(400, easing = EaseOut)) }
        launch {
            angle.animateTo(
                0f,
                keyframes {
                    durationMillis = 950
                    0f at 350 using EaseInOut
                    -16f at 530 using EaseInOut
                    10f at 740 using EaseInOut
                },
            )
        }
    }

    PlainIcon(
        Tab.Dictionaries,
        Modifier.drawWithContent {
            drawContent()
            if (selected) inViewport { drawTail(color, length.value, angle.value) }
        },
    )
}

private val TAIL = pathOf("M860 730C1010 760 1080 640 1040 520C1010 430 1050 360 1120 390")
private val TAIL_LENGTH = PathMeasure().apply { setPath(TAIL, forceClosed = false) }
private val TAIL_ROOT = Offset(860f, 730f)

/** @param length the share of the tail that has grown */
private fun DrawScope.drawTail(color: Color, length: Float, angle: Float) {
    val grown = Path()
    TAIL_LENGTH.getSegment(0f, TAIL_LENGTH.length * length, grown)
    rotate(angle, pivot = TAIL_ROOT) { drawPath(grown, color, style = Stroke(76f, cap = StrokeCap.Round)) }
}

/** A gear that a paw spins, swiping past it from top to bottom. */
@Composable
private fun GearIcon(selected: Boolean, tapCount: Int) {
    val furColor = MaterialTheme.colorScheme.primary
    val lineColor = MaterialTheme.colorScheme.secondaryContainer
    val arm = remember(tapCount) { Animatable(ARM_RAISED) }
    val hand = remember(tapCount) { Animatable(HAND_RAISED) }
    val gear = remember(tapCount) { Animatable(0f) }

    OnTap(tapCount) {
        launch {
            arm.animateTo(
                -ARM_RAISED,
                keyframes {
                    durationMillis = 950
                    ARM_RAISED at 0 using EaseOut
                    34f at 285 using EaseIn
                    -36f at 590 using EaseOut
                },
            )
        }
        launch { hand.animateTo(-14f, tween(durationMillis = 250, delayMillis = 320)) }
        launch {
            // starts when the paw touches it; a turn by whole teeth ends as it began
            gear.animateTo(240f, tween(durationMillis = 850, delayMillis = 420, easing = CubicBezierEasing(0.12f, 0.75f, 0.3f, 1f)))
        }
    }

    PlainIcon(
        Tab.Settings,
        Modifier.drawWithCache {
            // the paw reaches in from the edge of the highlight
            val clip = highlightClip()

            onDrawWithContent {
                rotate(gear.value) { this@onDrawWithContent.drawContent() }
                if (selected && arm.isRunning) {
                    clipPath(clip) { inViewport { drawPaw(furColor, lineColor, arm.value, hand.value) } }
                }
            }
        },
    )
}

private const val ARM_RAISED = 82f
private const val HAND_RAISED = 24f
private val SHOULDER = Offset(2000f, 480f)
private val WRIST = Offset(1090f, 440f)
private val ARM = pathOf("M3400 380L2100 350C1700 330 1300 318 1065 322L1065 560C1300 552 1700 575 2100 610L3400 640Z")
private val HAND = pathOf("M1130 320C985 312 868 372 838 478C814 566 858 652 936 652C1000 652 1030 612 1058 584C1090 554 1130 560 1160 556Z")
private val TOES = pathOf("M850 588Q884 580 896 548M912 648Q944 622 942 584M978 632Q1012 604 1046 590")

/** Draws the paw from its side; [arm] turns it around the shoulder and [hand] around the wrist, in degrees. */
private fun DrawScope.drawPaw(furColor: Color, lineColor: Color, arm: Float, hand: Float) = withTransform({ rotate(arm, SHOULDER) }) {
    drawPath(ARM, furColor)
    rotate(hand, WRIST) {
        drawPath(HAND, furColor)
        drawPath(TOES, lineColor, style = Stroke(26f, cap = StrokeCap.Round))
    }
}
