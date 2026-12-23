package io.github.kraxen72.yominyan.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * A rounded rectangle with two small cat ears on its top edge. The ears take up the first
 * [EAR_HEIGHT] of the height, so content has to start below them.
 */
class CatEarsShape(private val topCorner: Dp, private val bottomCorner: Dp) : Shape {

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val body = Path().apply {
            val top = CornerRadius(topCorner.toPx())
            val bottom = CornerRadius(bottomCorner.toPx())
            addRoundRect(RoundRect(0f, EAR_HEIGHT.toPx(), size.width, size.height, top, top, bottom, bottom))
        }
        val leftEar = earPath { it }
        val rightEar = earPath { size.width - it }

        val withLeftEar = Path.combine(PathOperation.Union, body, leftEar)
        Outline.Generic(Path.combine(PathOperation.Union, withLeftEar, rightEar))
    }

    /** Draws an ear; [place] turns a distance from the shape's side into an x coordinate. */
    private fun Density.earPath(place: (Float) -> Float) = Path().apply {
        fun x(distance: Dp) = place(distance.toPx())
        // the ear's foot reaches into the body, where the union hides it
        val foot = (EAR_HEIGHT + 10.dp).toPx()

        moveTo(x(14.dp), foot)
        lineTo(x(23.dp), 4.dp.toPx())
        quadraticTo(x(25.dp), 0f, x(29.dp), 3.dp.toPx())
        lineTo(x(58.dp), foot)
        close()
    }

    companion object {
        val EAR_HEIGHT = 16.dp
    }
}
