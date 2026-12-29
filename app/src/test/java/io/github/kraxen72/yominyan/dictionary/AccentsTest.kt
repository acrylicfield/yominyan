package io.github.kraxen72.yominyan.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccentsTest {

    // web/test/accents.test.js has the same examples for the page's `fold`
    @Test
    fun `folds words as the results page does`() {
        val folded = mapOf(
            "ÁÄČĎÉÍĹĽŇÓÔŔŠŤÚÝŽ" to "aacdeillnoorstuyz",
            "áäčďéíĺľňóôŕšťúýž" to "aacdeillnoorstuyz",
            "Vianočný stromček" to "vianocny stromcek",
            "m\u030Cľ" to "ml",
            "Łódź, İzmir a straße" to "łodz, izmir a straße",
        )

        for ((word, expected) in folded) assertEquals(expected, fold(word))
    }

    @Test
    fun `gives a key only to Slovak headwords with accents`() {
        assertEquals("zilina", unaccentedKey("Žilina", "sk"))
        assertNull(unaccentedKey("Byt", "sk"))
        assertNull(unaccentedKey("café", "en"))
    }
}
