package io.github.kraxen72.yominyan

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** How long the animation takes, in milliseconds. */
private const val DURATION = 1_970f

/** When the glass has left the cat, and the icon starts to fade in where the cat fades out. */
private const val FADE_START = 1_720f

/** When the glass is over the middle of the cat. */
private const val MIDDLE = 1_030f

/**
 * A magnifier. On a tap it makes room for a small cat and passes over it, which makes its face bulge.
 * Then the cat turns back into the magnifier.
 */
@Composable
internal fun LensIcon(selected: Boolean, tapCount: Int) {
    val glassColor = LocalContentColor.current
    val catColor = MaterialTheme.colorScheme.primary
    val highlightColor = MaterialTheme.colorScheme.secondaryContainer
    val time = remember(tapCount) { Animatable(if (tapCount > 0) 0f else DURATION) }

    OnTap(tapCount) { time.animateTo(DURATION, tween(DURATION.toInt(), easing = LinearEasing)) }

    PlainIcon(
        Tab.Search,
        Modifier.drawWithCache {
            val clip = highlightClip()
            val face = Path()
            val iconLayer = Paint()

            onDrawWithContent {
                if (!selected || time.value >= DURATION) {
                    drawContent()
                    return@onDrawWithContent
                }
                if (time.value >= FADE_START) {
                    val fade = share(time.value, FADE_START, DURATION)
                    inViewport { drawPath(face.apply { setFace(1f, glass = null) }, catColor, alpha = 1 - fade) }
                    iconLayer.alpha = fade
                    drawContext.canvas.withSaveLayer(size.toRect(), iconLayer) { drawContent() }
                    return@onDrawWithContent
                }
                val glass = glassAt(time.value)
                val catSize = catSizeAt(time.value)
                clipPath(clip) {
                    inViewport {
                        if (catSize > 0f) {
                            drawCircle(glassColor, glass.radius, glass.center, alpha = 0.14f)
                            drawPath(face.apply { setFace(catSize, glass) }, catColor)
                            // a gap around the glass, or it would blend into the cat
                            drawGlass(glass, highlightColor, gap = 44f)
                        }
                        drawGlass(glass, glassColor)
                    }
                }
            }
        },
    )
}

/**
 * The magnifying glass at one moment.
 *
 * @property radius the radius of the lens inside its rim
 * @property tilt how far the handle is turned around the lens, in degrees
 */
private class Glass(val center: Offset, val radius: Float, val rim: Float, val handle: Float, val tilt: Float)

private val CAT_CENTER = Offset(480f, 500f)

/** The glass as the plain icon has it. */
private val RESTING = Glass(Offset(380f, 380f), radius = 180f, rim = 80f, handle = 356f, tilt = 0f)

/** The glass while it passes the cat, at [progress] from -1 to 1. The path is a diagonal with the slight arc of a wrist. */
private fun passingGlass(progress: Float): Glass {
    val arc = 130f * sin(PI.toFloat() * progress)
    val center = CAT_CENTER + Offset(progress * 880f - arc, progress * 1080f + arc * 0.6f)
    return Glass(center, radius = 325f, rim = 54f, handle = 330f, tilt = progress * 16f)
}

private fun lerp(start: Glass, stop: Glass, fraction: Float) = Glass(
    center = lerp(start.center, stop.center, fraction),
    radius = lerp(start.radius, stop.radius, fraction),
    rim = lerp(start.rim, stop.rim, fraction),
    handle = lerp(start.handle, stop.handle, fraction),
    tilt = lerp(start.tilt, stop.tilt, fraction),
)

private fun glassAt(time: Float): Glass {
    if (time < 220f) return lerp(RESTING, passingGlass(-1f), share(time, 0f, 170f).pow(2))

    // comes in calmly, stays on the face and leaves quickly
    val isComing = time < MIDDLE
    val way = if (isComing) (time - MIDDLE) / (MIDDLE - 220f) else (time - MIDDLE) / (FADE_START - MIDDLE)
    return passingGlass(if (isComing) 0.12f * way + 0.88f * way.pow(5) else 0.1f * way + 0.9f * way.pow(7))
}

/** The size of the cat, which pops up while the glass moves out of the way. */
private fun catSizeAt(time: Float): Float {
    if (time <= 90f) return 0f
    val rest = share(time, 90f, 300f) - 1
    return 1 + 2.2f * rest.pow(3) + 1.2f * rest.pow(2)
}

/** How much of the time from [start] to [end] has passed, from 0 to 1. */
private fun share(time: Float, start: Float, end: Float): Float = ((time - start) / (end - start)).coerceIn(0f, 1f)

/** Draws the glass, with [gap] more around it on the outside. */
private fun DrawScope.drawGlass(glass: Glass, color: Color, gap: Float = 0f) {
    drawCircle(color, glass.radius + (glass.rim + gap) / 2, glass.center, style = Stroke(glass.rim + gap))
    rotate(45f + glass.tilt, glass.center) {
        val start = glass.center + Offset(glass.radius + glass.rim * 0.6f, 0f)
        drawLine(color, start, start + Offset(glass.handle + 57f + gap * 0.7f, 0f), strokeWidth = 80f + gap * 1.6f)
    }
}

/** The head of the cat in ic_cat.xml, closed at the chin, with its eyes and a nose. */
private val HEAD = listOf(
    "M36,50.6V31.5C36,28.9 38.8,27.8 40.6,29.4L47,35.2C51.6,34.2 56.4,34.2 61,35.2L67.4,29.4C69.2,27.8 72,28.9 72,31.5V46C72,54 65,57 54,57C43,57 36,54 36,46Z",
    "M44.8,41V45A2.2,2.2 0,0 0,49.2 45V41A2.2,2.2 0,0 0,44.8 41Z",
    "M58.8,41V45A2.2,2.2 0,0 0,63.2 45V41A2.2,2.2 0,0 0,58.8 41Z",
    "M52,48.6H56L54,51.2Z",
)
private val HEAD_CENTER = Offset(54f, 43f)
private const val HEAD_SCALE = 15.5f
private const val POINTS_PER_OUTLINE = 120

/** The outlines of the head as points around its center, so that the lens can bend them. */
private val outlines: List<List<Offset>> by lazy {
    HEAD.map { data ->
        val measure = PathMeasure().apply { setPath(pathOf(data), forceClosed = true) }
        List(POINTS_PER_OUTLINE) { i -> (measure.getPosition(measure.length * i / POINTS_PER_OUTLINE) - HEAD_CENTER) * HEAD_SCALE }
    }
}

/** Replaces the path with the cat's face, as it looks with the glass over it if there is one. */
private fun Path.setFace(size: Float, glass: Glass?) {
    rewind()
    // cuts the eyes and the nose out of the head
    fillType = PathFillType.EvenOdd
    for (outline in outlines) {
        outline.forEachIndexed { i, point ->
            val place = CAT_CENTER + point * size
            val (x, y) = if (glass == null) place else magnify(place, glass)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

/** How much the lens enlarges its middle, besides showing it. */
private const val LENS_STRENGTH = 1.88f

/** Moves a point to where a round lens shows it: the middle grows, and what is at the rim or outside stays. */
private fun magnify(point: Offset, glass: Glass): Offset {
    val fromCenter = point - glass.center
    val distance = fromCenter.getDistance() / glass.radius
    if (distance >= 1f) return point
    return glass.center + fromCenter * ((1 + LENS_STRENGTH) / (1 + LENS_STRENGTH * distance))
}
