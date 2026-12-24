package io.github.kraxen72.yominyan.lookup

import io.github.kraxen72.yominyan.dictionary.Dictionary
import org.junit.Assert.assertEquals
import org.junit.Test

class DirectionTest {

    private fun dictionary(source: String, target: String, enabled: Boolean = true) =
        Dictionary(0, "$source-$target", "1", source, target, enabled, termCount = 1)

    @Test
    fun `offers both ways for a Russian dictionary, whichever side Russian is on`() {
        val both = listOf(Direction.Auto, Direction.FromRussian, Direction.ToRussian)

        assertEquals(both, Direction.availableIn(listOf(dictionary("ru", "sk"))))
        assertEquals(listOf(Direction.Auto, Direction.ToRussian), Direction.availableIn(listOf(dictionary("sk", "ru"))))
    }

    @Test
    fun `offers only the languages of enabled dictionaries`() {
        val dictionaries = listOf(dictionary("ja", "en"), dictionary("yue", "en"), dictionary("ko", "en", enabled = false))

        assertEquals(listOf(Direction.Auto, Direction.FromJapanese, Direction.FromChinese), Direction.availableIn(dictionaries))
        assertEquals(listOf(Direction.Auto), Direction.availableIn(emptyList()))
    }
}
