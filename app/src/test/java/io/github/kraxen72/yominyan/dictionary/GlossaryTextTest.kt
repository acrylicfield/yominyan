package io.github.kraxen72.yominyan.dictionary

import io.github.kraxen72.yominyan.DictionaryZip.Companion.senseWithExample
import io.github.kraxen72.yominyan.DictionaryZip.Companion.senses
import org.junit.Assert.assertEquals
import org.junit.Test

class GlossaryTextTest {

    /** The text with readable marks: `|` around equivalents, `/` around remarks. */
    private fun textOf(definition: String, sourceLanguage: String = "ru"): GlossaryText {
        val text = GlossaryText.of("[$definition]", sourceLanguage)
        fun mark(part: String) = part.replace(GlossaryText.BOUNDARY, "|").replace(GlossaryText.REMARK_BOUNDARY, "/")
        return GlossaryText(mark(text.leading), mark(text.others), mark(text.extras))
    }

    @Test
    fun `splits plain text at commas and semicolons`() {
        val text = textOf(""""book, volume; tome","ledger"""")

        assertEquals("| book | | volume | | tome |", text.leading)
        assertEquals("| ledger |", text.others)
    }

    @Test
    fun `keeps remarks in brackets apart from the equivalent`() {
        val text = textOf(senses("(knižka, brožúra) кни́га", "том [устар.]"))

        assertEquals("| кни́га | / knižka, brožúra / | том | / устар. /", text.leading)
    }

    @Test
    fun `reads text items and starts a new line for each`() {
        val text = textOf("""{"type":"text","text":"one"},"two",{"type":"image","path":"a.png","alt":"picture"}""")

        assertEquals("| one | | two |", text.leading)
    }

    @Test
    fun `leaves out furigana, images, tags and links back to the source`() {
        val content = """{"type":"structured-content","content":[
            {"tag":"div","data":{"content":"tags"},"content":[{"tag":"span","content":"colloquial"}]},
            {"tag":"ruby","content":["本",{"tag":"rp","content":"("},{"tag":"rt","content":"ほん"}]},
            {"tag":"img","path":"a.png","alt":"picture"},
            {"tag":"div","data":{"content":"backlink"},"content":"Wiktionary"}
        ]}"""

        assertEquals(GlossaryText("| 本 |", "", ""), textOf(content))
    }

    @Test
    fun `leaves out grammar and etymology, which quote words of other languages`() {
        val content = """{"type":"structured-content","content":[
            {"tag":"details","content":[{"tag":"summary","content":"Etymology"},{"tag":"div","data":{"content":"Etymology-content"},"content":"Compare Slovak kniha"}]},
            {"tag":"ol","content":{"tag":"li","content":["book"]}}
        ]}"""

        assertEquals(GlossaryText("| book |", "", ""), textOf(content))
    }

    @Test
    fun `puts example translations into extras without their title and original`() {
        val text = textOf(senseWithExample("zaujímavý", "ru", "интересная книга", "sk", "zaujímavá kniha"))

        assertEquals(GlossaryText("| zaujímavý |", "", "zaujímavá kniha"), text)
    }

    @Test
    fun `joins inline elements and separates blocks`() {
        val content = """{"type":"structured-content","content":[
            {"tag":"div","content":["red ",{"tag":"span","content":"house"}]},{"tag":"div","content":"blue"},"green",{"tag":"br"},"black"
        ]}"""

        assertEquals("| red house | | blue | | green |", textOf(content).leading)
        assertEquals("| black |", textOf(content).others)
    }
}
