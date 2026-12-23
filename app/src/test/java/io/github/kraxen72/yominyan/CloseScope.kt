package io.github.kraxen72.yominyan

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking

/**
 * Cancels the scope and waits for its work. Work that outlives its test finds the test's folder
 * deleted, and the error then fails whichever test runs next.
 */
fun CoroutineScope.close() {
    val job = coroutineContext.job
    runBlocking { job.cancelAndJoin() }
}
