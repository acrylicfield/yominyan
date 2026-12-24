package io.github.kraxen72.yominyan.lookup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking

/**
 * Maps the items on several threads at once, keeping their order, and waits for all of them.
 *
 * Lookups use it to read several dictionary files together: a first read of a file waits mostly for
 * the disk, which answers several reads at once much faster than one after another.
 */
internal fun <T, R> List<T>.mapParallel(transform: (T) -> R): List<R> {
    if (size < 2) return map(transform)
    return runBlocking(Dispatchers.IO) { map { item -> async { transform(item) } }.awaitAll() }
}
