package io.github.kraxen72.yominyan.dictionary

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/** An import that runs, waits or failed. */
data class ImportStatus(val id: UUID, val title: String, val state: State) {
    sealed interface State {
        data object Waiting : State
        data class Reading(val progress: Float) : State
        data object Finishing : State
        data class Failed(val error: ImportError) : State
    }
}

/** What to tell the user about a failed import; [detail] fills in the message. */
data class ImportError(val kind: Kind, val detail: String = "") {
    enum class Kind { NotADictionary, UnsupportedFormat, Damaged, Unreadable, Other }

    companion object {
        fun of(error: Exception): ImportError = when (error) {
            is ImportException.NotADictionary -> ImportError(Kind.NotADictionary)
            is ImportException.UnsupportedFormat -> ImportError(Kind.UnsupportedFormat, error.format?.toString() ?: "?")
            is ImportException.Damaged -> ImportError(Kind.Damaged, error.part)
            else -> ImportError(Kind.Other, error.message ?: error.javaClass.simpleName)
        }
    }
}

/**
 * Something to ask before an import.
 *
 * @property replaced the imported version of the same dictionary, if any
 * @property languages the languages the file or [replaced] names; null when the user must choose
 * @property suggestion what to select at first when the user must choose
 */
class ImportQuestion internal constructor(
    val title: String,
    val revision: String,
    val replaced: Dictionary?,
    val languages: Languages?,
    internal val file: File,
    val suggestion: LanguageGuess = LanguageGuess(),
)

/**
 * Takes dictionary files from other apps, asks what it must, and imports them one after another in
 * [ImportWorker]s, which go on when the app closes.
 */
class ImportQueue(private val context: Context, private val dictionaries: DictionaryRepository, private val scope: CoroutineScope) {

    private val workManager get() = WorkManager.getInstance(context)

    // the app's own copies: access to another app's file can end with the screen that got it
    private val directory = File(context.filesDir, "imports")

    private val openQuestions = MutableStateFlow<List<ImportQuestion>>(emptyList())
    private val rejectedFiles = MutableStateFlow<List<ImportStatus>>(emptyList())

    // failed imports the user removed from the list while others are still on it
    private val dismissedImports = MutableStateFlow<Set<UUID>>(emptySet())

    /** Questions the user has yet to answer, in order. */
    val questions: StateFlow<List<ImportQuestion>> = openQuestions.asStateFlow()

    /** Files that never became an import, because they are no dictionaries. */
    val rejected: StateFlow<List<ImportStatus>> = rejectedFiles.asStateFlow()

    /** The imports that run, wait or failed. */
    val imports: Flow<List<ImportStatus>> by lazy {
        workManager.getWorkInfosByTagFlow(ImportWorker.TAG).combine(dismissedImports) { works, dismissed ->
            works.mapNotNull(ImportWorker::statusOf).filterNot { it.id in dismissed }
        }
    }

    init {
        scope.launch { deleteLeftovers() }
    }

    /** Imports the files; [questions] gets those that need an answer first. */
    fun add(files: List<Uri>) {
        scope.launch {
            for (uri in files) prepare(uri)
        }
    }

    private suspend fun prepare(uri: Uri) {
        val name = withContext(Dispatchers.IO) { displayName(uri) }
        val file = try {
            withContext(Dispatchers.IO) { copy(uri) }
        } catch (error: IOException) {
            reject(name, ImportError(ImportError.Kind.Unreadable), error)
            return
        }

        val archive = DictionaryArchive(file)
        val index = try {
            withContext(Dispatchers.IO) { archive.readIndex() }.fields
        } catch (error: ImportException) {
            file.delete()
            reject(name, ImportError.of(error), error)
            return
        }

        val replaced = dictionaries.load().findOtherVersion(index)
        val source = index.sourceLanguage ?: replaced?.sourceLanguage
        val target = index.targetLanguage ?: replaced?.targetLanguage
        val languages = if (source != null && target != null) Languages(source, target) else null

        if (replaced == null && languages != null) {
            enqueue(index.title, file, languages)
            return
        }

        val guess = if (languages == null) withContext(Dispatchers.IO) { archive.guessLanguages() } else LanguageGuess()
        val suggestion = LanguageGuess(source ?: guess.source, target ?: guess.target)
        openQuestions.update { it + ImportQuestion(index.title, index.revision, replaced, languages, file, suggestion) }
    }

    /** Imports the file the question is about. */
    fun accept(question: ImportQuestion, languages: Languages) {
        openQuestions.update { it - question }
        enqueue(question.title, question.file, languages)
    }

    /** Drops the file the question is about. */
    fun decline(question: ImportQuestion) {
        openQuestions.update { it - question }
        scope.launch(Dispatchers.IO) { question.file.delete() }
    }

    /** Stops an import, or removes a failed one from the list. */
    fun dismiss(status: ImportStatus) {
        rejectedFiles.update { it - status }
        if (status.state !is ImportStatus.State.Failed) {
            workManager.cancelWorkById(status.id)
            return
        }

        dismissedImports.update { it + status.id }
        scope.launch {
            // WorkManager can only forget all finished imports at once
            val hasOtherFailures = imports.first().any { it.state is ImportStatus.State.Failed }
            if (!hasOtherFailures) workManager.pruneWork()
        }
    }

    private fun enqueue(title: String, file: File, languages: Languages) {
        val request = OneTimeWorkRequestBuilder<ImportWorker>()
            .addTag(ImportWorker.TAG)
            // tells the title before the worker runs, and which file is still needed
            .addTag(ImportWorker.TITLE_TAG + title)
            .addTag(ImportWorker.FILE_TAG + file.name)
            .setInputData(
                workDataOf(
                    ImportWorker.FILE to file.path,
                    ImportWorker.SOURCE_LANGUAGE to languages.source,
                    ImportWorker.TARGET_LANGUAGE to languages.target,
                ),
            )
            .build()
        workManager.enqueueUniqueWork(file.name, ExistingWorkPolicy.KEEP, request)
    }

    private fun reject(name: String, error: ImportError, cause: Exception) {
        Log.w("ImportQueue", "Cannot import $name", cause)
        rejectedFiles.update { it + ImportStatus(UUID.randomUUID(), name, ImportStatus.State.Failed(error)) }
    }

    private fun copy(uri: Uri): File {
        directory.mkdirs()
        val file = File(directory, "${UUID.randomUUID()}.zip")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No content at $uri")
            input.use { from -> file.outputStream().use(from::copyTo) }
        } catch (error: Exception) {
            file.delete()
            // the other app's file provider can fail in any way
            throw error as? IOException ?: IOException(error)
        }
        return file
    }

    private fun displayName(uri: Uri): String {
        val columns = arrayOf(android.provider.OpenableColumns.DISPLAY_NAME)
        val name = try {
            context.contentResolver.query(uri, columns, null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: RuntimeException) {
            null
        }
        return name ?: uri.lastPathSegment ?: uri.toString()
    }

    /** Deletes copies whose import was cancelled before it started, or whose question was never answered. */
    private suspend fun deleteLeftovers() {
        val files = withContext(Dispatchers.IO) { directory.listFiles() }.orEmpty()
        if (files.isEmpty()) return

        val unfinished = workManager.getWorkInfosByTagFlow(ImportWorker.TAG).first().filterNot { it.state.isFinished }
        val needed = unfinished.flatMap(WorkInfo::tags).toSet()
        withContext(Dispatchers.IO) { files.filterNot { ImportWorker.FILE_TAG + it.name in needed }.forEach(File::delete) }
    }
}

/** Whether a file is newer than what it would replace. */
enum class RevisionOrder { Newer, Same, Older }

private val NUMERIC_REVISION = Regex("""\d+(\.\d+)*""")

/** Compares revisions as Yomitan does: number by number when both are like `2026.12.13`, else as text. */
fun compareRevisions(new: String, old: String): RevisionOrder {
    val difference = if (NUMERIC_REVISION.matches(new) && NUMERIC_REVISION.matches(old)) {
        val pairs = new.split('.').map(String::toBigInteger) to old.split('.').map(String::toBigInteger)
        pairs.first.zip(pairs.second).map { (a, b) -> a.compareTo(b) }.firstOrNull { it != 0 }
            ?: pairs.first.size.compareTo(pairs.second.size)
    } else {
        new.compareTo(old)
    }
    return when {
        difference > 0 -> RevisionOrder.Newer
        difference < 0 -> RevisionOrder.Older
        else -> RevisionOrder.Same
    }
}
