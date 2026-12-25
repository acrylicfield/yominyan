package io.github.kraxen72.yominyan.dictionary

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.kraxen72.yominyan.DictionaryZip
import io.github.kraxen72.yominyan.runMainThreadUntil
import io.github.kraxen72.yominyan.yominyan
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Imports files as the app does, with WorkManager running the worker. */
@RunWith(RobolectricTestRunner::class)
class ImportQueueTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val app = context.yominyan

    @Before
    fun startWorkManager() {
        val configuration = Configuration.Builder().setMinimumLoggingLevel(Log.WARN).setExecutor(SynchronousExecutor()).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration)
    }

    private fun uriOf(file: File): Uri = Uri.fromFile(file)

    private fun titles() = app.dictionaries.dictionaries.value.orEmpty().map { it.title }

    private fun add(zip: DictionaryZip) = app.imports.add(listOf(uriOf(zip.writeTo(folder.newFile()))))

    @Test
    fun `imports a file with languages without asking, and removes its copy`() {
        add(DictionaryZip.russianSlovak())

        runMainThreadUntil { titles() == listOf("Test ru-sk") }
        assertEquals(emptyList<ImportQuestion>(), app.imports.questions.value)
        runMainThreadUntil { File(context.filesDir, "imports").list()!!.isEmpty() }
    }

    @Test
    fun `asks for languages the file does not name`() {
        add(DictionaryZip("No languages", null, null).term("a", "\"b\""))
        runMainThreadUntil { app.imports.questions.value.isNotEmpty() }
        val question = app.imports.questions.value.single()

        app.imports.accept(question, Languages("ru", "en"))

        assertNull(question.languages)
        assertNull(question.replaced)
        runMainThreadUntil { titles() == listOf("No languages") }
        assertEquals("ru" to "en", app.dictionaries.dictionaries.value!!.single().run { sourceLanguage to targetLanguage })
    }

    @Test
    fun `asks before it replaces, and keeps the old dictionary when declined`() {
        add(DictionaryZip.russianSlovak())
        runMainThreadUntil { titles().isNotEmpty() }
        add(DictionaryZip("Test ru-sk", null, null).revision("2").term("a", "\"b\""))
        runMainThreadUntil { app.imports.questions.value.isNotEmpty() }
        val question = app.imports.questions.value.single()

        app.imports.decline(question)

        assertEquals("1", question.replaced?.revision)
        // the file names no languages, so the imported dictionary's are offered
        assertEquals(Languages("ru", "sk"), question.languages)
        assertEquals("1", app.dictionaries.dictionaries.value!!.single().revision)
        runMainThreadUntil { File(context.filesDir, "imports").list()!!.isEmpty() }
    }

    @Test
    fun `lists files that are no dictionaries until they are dismissed`() {
        val text = folder.newFile("notes.txt").apply { writeText("hello") }

        app.imports.add(listOf(uriOf(text), uriOf(File(folder.root, "missing.zip"))))
        runMainThreadUntil { app.imports.rejected.value.size == 2 }
        val errors = app.imports.rejected.value.map { (it.state as ImportStatus.State.Failed).error.kind }
        app.imports.rejected.value.forEach(app.imports::dismiss)

        assertEquals(listOf(ImportError.Kind.NotADictionary, ImportError.Kind.Unreadable), errors)
        assertEquals(emptyList<ImportStatus>(), app.imports.rejected.value)
    }

    @Test
    fun `reports a damaged dictionary with the broken file`() {
        add(DictionaryZip.russianSlovak().file("term_bank_2.json", "[[1]]"))

        var failed: ImportStatus? = null
        runMainThreadUntil {
            failed = runBlocking { withTimeout(1_000) { app.imports.imports.first() } }.firstOrNull { it.state is ImportStatus.State.Failed }
            failed != null
        }

        assertEquals("Test ru-sk", failed!!.title)
        assertEquals(ImportError(ImportError.Kind.Damaged, "term_bank_2.json"), (failed!!.state as ImportStatus.State.Failed).error)
        assertEquals(emptyList<String>(), titles())
    }

    @Test
    fun `dismisses one failed import and keeps the others`() {
        fun failed() = runBlocking { withTimeout(1_000) { app.imports.imports.first() } }.filter { it.state is ImportStatus.State.Failed }
        for (title in listOf("First", "Second")) add(DictionaryZip(title, "ru", "sk").file("term_bank_1.json", "[[1]]"))
        runMainThreadUntil { failed().size == 2 }

        app.imports.dismiss(failed().first { it.title == "First" })

        runMainThreadUntil { failed().map { it.title } == listOf("Second") }
        app.imports.dismiss(failed().single())
        runMainThreadUntil { failed().isEmpty() }
    }

    @Test
    fun `compares numeric revisions by number and others as text`() {
        assertEquals(RevisionOrder.Newer, compareRevisions("2026.12.13", "2026.9.30"))
        assertEquals(RevisionOrder.Older, compareRevisions("1.9", "1.10"))
        assertEquals(RevisionOrder.Newer, compareRevisions("1.0.1", "1.0"))
        assertEquals(RevisionOrder.Newer, compareRevisions("20261224043000123457", "20261224043000123456"))
        assertEquals(RevisionOrder.Same, compareRevisions("rev-b", "rev-b"))
        assertEquals(RevisionOrder.Newer, compareRevisions("rev-b", "rev-a"))
    }
}
