package io.github.kraxen72.yominyan.lookup

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.webkit.WebView
import androidx.core.view.NestedScrollingChildHelper
import androidx.core.view.ViewCompat
import kotlin.math.abs
import kotlin.math.hypot

/**
 * A WebView inside a bottom sheet: dragging the page moves the sheet first while it can still
 * open further, and again when the page is at its top. Elsewhere, no parent takes part and it
 * scrolls like any WebView.
 *
 * A gesture keeps its first direction: one that starts sideways, such as a swipe over the
 * inflections, never moves the sheet.
 */
@SuppressLint("ViewConstructor")
class ResultsWebView(context: Context) : WebView(context) {

    private val nestedScroll = NestedScrollingChildHelper(this).apply { isNestedScrollingEnabled = true }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val maxFlingVelocity = ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat()

    private var velocity: VelocityTracker? = null
    private var startX = 0f
    private var startY = 0f
    private var lastY = 0f

    /** the gesture's first direction; null until the finger has moved far enough to be scrolling */
    private var direction: ScrollDirection? = null

    /** the sheet has taken part of this gesture */
    private var movedParent = false

    private val consumed = IntArray(2)

    @SuppressLint("ClickableViewAccessibility") // clicks still go to the page through super
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // screen coordinates, because the sheet moves this view along with the finger
        val y = event.rawY
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.rawX
                startY = y
                direction = null
                movedParent = false
                velocity = VelocityTracker.obtain()
                // the sheet would otherwise take over every drag, and the page would never scroll
                parent.requestDisallowInterceptTouchEvent(true)
                nestedScroll.startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL, ViewCompat.TYPE_TOUCH)
            }

            MotionEvent.ACTION_MOVE -> {
                if (direction == null) {
                    direction = findDirection(event.rawX - startX, y - startY)
                    lastY = y
                }
                if (direction == ScrollDirection.Vertical && event.pointerCount == 1) {
                    val distance = (lastY - y).toInt()
                    lastY -= distance
                    trackVelocity(event)
                    if (moveParent(distance)) return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                trackVelocity(event)
                val wasParentMoved = movedParent
                finishGesture()
                if (wasParentMoved) {
                    // the page must not treat a drag of the sheet as a tap or fling
                    val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                    super.onTouchEvent(cancel)
                    cancel.recycle()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun findDirection(distanceX: Float, distanceY: Float): ScrollDirection? = when {
        hypot(distanceX, distanceY) <= touchSlop -> null
        abs(distanceX) > abs(distanceY) -> ScrollDirection.Sideways
        else -> ScrollDirection.Vertical
    }

    /**
     * Offers a scroll of [distance] pixels, positive towards the end of the page, to the sheet.
     *
     * @return whether the sheet moved, so the page must stay still
     */
    private fun moveParent(distance: Int): Boolean {
        consumed.fill(0)
        nestedScroll.dispatchNestedPreScroll(0, distance, consumed, null, ViewCompat.TYPE_TOUCH)

        val remaining = distance - consumed[1]
        if (remaining < 0 && scrollY == 0) {
            consumed.fill(0)
            nestedScroll.dispatchNestedScroll(0, 0, 0, remaining, null, ViewCompat.TYPE_TOUCH, consumed)
        }
        if (consumed[1] != 0) movedParent = true
        return consumed[1] != 0
    }

    private fun trackVelocity(event: MotionEvent) {
        val onScreen = MotionEvent.obtain(event).apply { setLocation(event.rawX, event.rawY) }
        velocity?.addMovement(onScreen)
        onScreen.recycle()
    }

    /** Lets the sheet settle, with the speed the finger left it at. */
    private fun finishGesture() {
        velocity?.run {
            computeCurrentVelocity(1_000, maxFlingVelocity)
            if (movedParent) {
                val speed = -yVelocity
                if (!nestedScroll.dispatchNestedPreFling(0f, speed)) nestedScroll.dispatchNestedFling(0f, speed, false)
            }
            recycle()
        }
        velocity = null
        nestedScroll.stopNestedScroll(ViewCompat.TYPE_TOUCH)
    }

    private enum class ScrollDirection { Vertical, Sideways }
}
