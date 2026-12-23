package io.github.kraxen72.yominyan

import org.robolectric.shadows.ShadowLooper

/**
 * Runs the main thread until [condition] holds. The app's stores work on other threads and report
 * back to the main thread, which Robolectric only runs on request.
 */
fun runMainThreadUntil(condition: () -> Boolean) {
    repeat(500) {
        ShadowLooper.idleMainLooper()
        if (condition()) return
        Thread.sleep(10)
    }
    error("Timed out")
}
