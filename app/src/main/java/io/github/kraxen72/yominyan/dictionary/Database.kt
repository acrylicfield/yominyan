package io.github.kraxen72.yominyan.dictionary

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File

/**
 * Opens a database with the SQLite that ships in the APK: the phone's own may lack FTS5, which the
 * search in definitions needs.
 */
internal fun openDatabase(file: File): SQLiteConnection = BundledSQLiteDriver().open(file.path)

/** Runs [block] in a transaction, which rolls back when the block throws. */
internal inline fun <T> SQLiteConnection.transaction(block: () -> T): T {
    execSQL("BEGIN IMMEDIATE")
    val result = try {
        block()
    } catch (error: Throwable) {
        execSQL("ROLLBACK")
        throw error
    }
    execSQL("COMMIT")
    return result
}

/** Runs a query with [arguments] and maps every row. */
internal inline fun <T> SQLiteConnection.query(sql: String, vararg arguments: Any?, map: (SQLiteStatement) -> T): List<T> =
    prepare(sql).use { statement ->
        statement.bindAll(*arguments)
        buildList { while (statement.step()) add(map(statement)) }
    }

/** Runs a statement that returns nothing. */
internal fun SQLiteConnection.execute(sql: String, vararg arguments: Any?) {
    prepare(sql).use { statement ->
        statement.bindAll(*arguments)
        statement.step()
    }
}

/** Binds [arguments] to the parameters from the first on. */
internal fun SQLiteStatement.bindAll(vararg arguments: Any?) {
    arguments.forEachIndexed { index, argument ->
        when (argument) {
            null -> bindNull(index + 1)
            is String -> bindText(index + 1, argument)
            is Int -> bindLong(index + 1, argument.toLong())
            is Long -> bindLong(index + 1, argument)
            is Boolean -> bindLong(index + 1, if (argument) 1 else 0)
            else -> error("Cannot bind ${argument::class}")
        }
    }
}

internal fun SQLiteStatement.getTextOrNull(column: Int): String? = if (isNull(column)) null else getText(column)
