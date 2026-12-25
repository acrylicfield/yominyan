package io.github.kraxen72.yominyan.dictionary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.kraxen72.yominyan.R

/** Asks what an import needs to know: whether to replace a dictionary, or its languages. */
@Composable
fun ImportDialog(question: ImportQuestion, onAccept: (Languages) -> Unit, onDecline: () -> Unit) {
    var source by remember(question) { mutableStateOf((question.languages?.source ?: question.suggestion.source).orEmpty()) }
    var target by remember(question) { mutableStateOf((question.languages?.target ?: question.suggestion.target).orEmpty()) }
    val replaced = question.replaced

    AlertDialog(
        onDismissRequest = onDecline,
        // a tap beside the dialog would drop the file the user has just chosen
        properties = DialogProperties(dismissOnClickOutside = false),
        title = {
            val title = when (replaced) {
                null -> stringResource(R.string.import_languages_title)
                else -> stringResource(R.string.import_replace_title, replaced.title)
            }
            Text(title)
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (replaced != null) Text(replaceText(question.revision, replaced.revision))
                if (question.languages == null) {
                    if (replaced == null) Text(stringResource(R.string.import_languages_text, question.title))
                    LanguageChoice(stringResource(R.string.language_source), source) { source = it }
                    LanguageChoice(stringResource(R.string.language_target), target) { target = it }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAccept(Languages(source, target)) }, enabled = isLanguageCode(source) && isLanguageCode(target)) {
                Text(stringResource(if (replaced == null) R.string.import_continue else R.string.import_replace))
            }
        },
        dismissButton = { TextButton(onClick = onDecline) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun replaceText(new: String, old: String): String = when (compareRevisions(new, old)) {
    RevisionOrder.Newer -> stringResource(R.string.import_replace_newer, new, old)
    RevisionOrder.Older -> stringResource(R.string.import_replace_older, new, old)
    RevisionOrder.Same -> stringResource(R.string.import_replace_same, new)
}
