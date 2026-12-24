package io.github.kraxen72.yominyan.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How far [catEars] stand above the element they belong to. */
val CAT_EARS_HEIGHT = 16.dp

/**
 * Draws two small cat ears above the top edge of a rounded element. They lie outside its bounds,
 * so leave [CAT_EARS_HEIGHT] of room above it.
 *
 * @param color the color of the element
 * @param top the element's top edge, for an element that moves inside its layout bounds
 */
fun Modifier.catEars(color: Color, top: DrawScope.() -> Float = { 0f }): Modifier = drawBehind {
    translate(top = top()) {
        drawPath(earPath { it }, color)
        drawPath(earPath { size.width - it }, color)
    }
}

/** The outline of an ear; [place] turns a distance from the element's side into an x coordinate. */
private fun DrawScope.earPath(place: (Float) -> Float) = Path().apply {
    fun x(distance: Dp) = place(distance.toPx())
    // the element covers the ear's foot, so no gap shows at its rounded corner
    val foot = 10.dp.toPx()

    moveTo(x(14.dp), foot)
    lineTo(x(23.dp), (-12).dp.toPx())
    quadraticTo(x(25.dp), -CAT_EARS_HEIGHT.toPx(), x(29.dp), (-13).dp.toPx())
    lineTo(x(58.dp), foot)
    close()
}
