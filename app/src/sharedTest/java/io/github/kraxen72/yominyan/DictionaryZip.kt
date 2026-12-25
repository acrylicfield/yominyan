package io.github.kraxen72.yominyan

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Builds small Yomitan dictionary zips for tests. Definitions are given as JSON. */
class DictionaryZip(private val title: String, private val source: String?, private val target: String?) {

    private val terms = mutableListOf<String>()
    private val files = linkedMapOf<String, String>()
    private var format = 3
    private var revision = "1"
    private var indexUrl: String? = null

    fun term(
        expression: String,
        vararg definitions: String,
        reading: String = "",
        definitionTags: String = "",
        rules: String = "",
        sequence: Int = 0,
    ) = apply {
        terms += """["$expression","$reading","$definitionTags","$rules",0,[${definitions.joinToString(",")}],$sequence,""]"""
    }

    /** Adds an entry that says [form] is a form of [lemma]. */
    fun formOf(form: String, lemma: String, vararg rules: String) =
        term(form, """["$lemma",[${rules.joinToString(",") { "\"$it\"" }}]]""", definitionTags = "non-lemma")

    fun file(name: String, content: String) = apply { files[name] = content }

    fun format(format: Int) = apply { this.format = format }

    fun revision(revision: String) = apply { this.revision = revision }

    /** The address where a dictionary's newer versions are described. */
    fun indexUrl(url: String) = apply { this.indexUrl = url }

    fun writeTo(file: File): File {
        val languages = listOfNotNull(
            source?.let { """"sourceLanguage":"$it"""" },
            target?.let { """"targetLanguage":"$it"""" },
            indexUrl?.let { """"indexUrl":"$it"""" },
        )
        val index = listOf(""""title":"$title"""", """"revision":"$revision"""", """"format":$format""") + languages

        ZipOutputStream(file.outputStream()).use { zip ->
            // the description may come last in a zip
            if (terms.isNotEmpty()) zip.write("term_bank_1.json", terms.joinToString(",", "[", "]"))
            for ((name, content) in files) zip.write(name, content)
            zip.write("index.json", index.joinToString(",", "{", "}"))
        }
        return file
    }

    private fun ZipOutputStream.write(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.encodeToByteArray())
        closeEntry()
    }

    companion object {
        /** Structured content with one list item per sense, as wty dictionaries write it. */
        fun senses(vararg senses: String): String {
            val items = senses.joinToString(",") { """{"tag":"li","content":[{"tag":"div","content":["$it"]}]}""" }
            return """{"type":"structured-content","content":[{"tag":"ol","data":{"content":"glosses"},"content":[$items]}]}"""
        }

        /** A sense with a folded example sentence and its translation. */
        fun senseWithExample(sense: String, sourceLanguage: String, example: String, targetLanguage: String, translation: String): String {
            val sentences = """{"tag":"div","lang":"$sourceLanguage","content":"$example"},{"tag":"div","lang":"$targetLanguage","content":"$translation"}"""
            val details = """{"tag":"details","content":[{"tag":"summary","content":"1 example"},{"tag":"div","content":[$sentences]}]}"""
            return """{"type":"structured-content","content":{"tag":"li","content":["$sense",$details]}}"""
        }

        fun russianSlovak() = DictionaryZip("Test ru-sk", "ru", "sk")
            .term("книга", senses("kniha"), reading = "кни́га", definitionTags = "ж", sequence = 1)
            .term("молоко", senses("mlieko"), reading = "молоко́", sequence = 2)
            .term("ёлка", senses("jedlička, vianočný stromček"), sequence = 3)
            .term("книжный", senses("knižný", "kniha (v spojeniach)"), sequence = 4)
            .term("интересный", senseWithExample("zaujímavý", "ru", "интересная книга", "sk", "zaujímavá kniha"), sequence = 5)
            .term("в конце концов", senses("nakoniec, koniec koncov"), sequence = 6)
            .term("в", senses("v, vo"), sequence = 7)
            .file("tag_bank_1.json", """[["ж","partOfSpeech",-3,"ženský rod",0]]""")
            .file("term_meta_bank_1.json", """[["книга","freq",{"value":12,"displayValue":"12 ★"}]]""")
            .file("styles.css", "ol[data-sc-content=\"glosses\"] { color: rgb(1, 2, 3); }")

        fun russianEnglish() = DictionaryZip("Test ru-en", "ru", "en")
            .term("книга", senses("book"), reading = "кни́га")
            .term("читать", senses("to read"), reading = "чита́ть")
            .formOf("книгами", "книга", "instrumental plural")

        fun japaneseEnglish() = DictionaryZip("Test ja-en", "ja", "en")
            .term("猫", "\"cat\"", reading = "ねこ")
            .term("食べる", "\"to eat\"", reading = "たべる", rules = "v1")
            .file("term_meta_bank_1.json", """[["猫","pitch",{"reading":"ねこ","pitches":[{"position":1}]}]]""")
            .file("kanji_bank_1.json", """[["猫","ビョウ","ねこ","jouyou",["cat"],{"strokes":"11"}]]""")
            .file("kanji_meta_bank_1.json", """[["猫","freq",1702]]""")
            .file("tag_bank_1.json", """[["strokes","misc",0,"Stroke count",0]]""")

        fun koreanEnglish() = DictionaryZip("Test ko-en", "ko", "en").term("읽다", "\"to read\"", rules = "v")

        fun slovakRussian() = DictionaryZip("Test sk-ru", "sk", "ru")
            .term("kniha", senses("кни́га"), definitionTags = "ž")
    }
}
