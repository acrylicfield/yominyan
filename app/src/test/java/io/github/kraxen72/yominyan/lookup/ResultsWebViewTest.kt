package io.github.kraxen72.yominyan.lookup

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ResultsWebViewTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sheet = Sheet(context)
    private val page = ResultsWebView(context).also(sheet::addView)

    /** Takes every scroll it is offered, like a bottom sheet between its half and full height. */
    private class Sheet(context: Context) : FrameLayout(context) {
        var moved = 0

        override fun onStartNestedScroll(child: View, target: View, axes: Int) = true

        override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray) {
            moved += dy
            consumed[1] = dy
        }
    }

    /** Puts a finger down at the first point, moves it over the others and lifts it at the last. */
    private fun drag(vararg points: Pair<Float, Float>) {
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, point: Pair<Float, Float>) {
            val event = MotionEvent.obtain(start, start, action, point.first, point.second, 0)
            page.onTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, points.first())
        points.drop(1).forEach { send(MotionEvent.ACTION_MOVE, it) }
        send(MotionEvent.ACTION_UP, points.last())
    }

    @Test
    fun aSidewaysSwipeLeavesTheSheetWhenTheFingerDrifts() {
        drag(500f to 500f, 400f to 480f, 390f to 300f, 380f to 700f)

        assertEquals(0, sheet.moved)
    }

    @Test
    fun aVerticalDragKeepsMovingTheSheetWhenTheFingerDrifts() {
        drag(500f to 500f, 480f to 400f, 200f to 350f, 100f to 300f)

        assertEquals(100, sheet.moved)
    }
}
