package io.github.kraxen72.yominyan.dictionary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.kraxen72.yominyan.R
import io.github.kraxen72.yominyan.ui.BackButton
import io.github.kraxen72.yominyan.ui.ConfirmDialog
import io.github.kraxen72.yominyan.ui.Segment
import io.github.kraxen72.yominyan.ui.SegmentedGroup
import io.github.kraxen72.yominyan.ui.predictiveBack
import io.github.kraxen72.yominyan.ui.segmentColors
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.text.NumberFormat

/** What a dictionary says about itself, its languages, and importing it again or deleting it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionaryDetailsScreen(
    dictionary: Dictionary,
    onLanguagesChange: (Languages) -> Unit,
    onReimport: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    var confirmsDelete by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.predictiveBack(onBack = onClose),
        topBar = { TopAppBar(title = { Text(dictionary.title) }, navigationIcon = { BackButton(onClose) }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LanguagesGroup(Languages(dictionary.sourceLanguage, dictionary.targetLanguage), onLanguagesChange)
            InformationGroup(dictionary)
            SegmentedGroup {
                segment { shapes ->
                    SegmentedListItem(
                        onClick = onReimport,
                        shapes = shapes,
                        colors = segmentColors(),
                        supportingContent = { Text(stringResource(R.string.dictionary_reimport_hint)) },
                    ) { Text(stringResource(R.string.dictionary_reimport)) }
                }
                segment { shapes ->
                    SegmentedListItem(onClick = { confirmsDelete = true }, shapes = shapes, colors = segmentColors()) {
                        Text(stringResource(R.string.dictionary_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (confirmsDelete) {
        ConfirmDialog(
            title = stringResource(R.string.dictionary_delete_question, dictionary.title),
            text = stringResource(R.string.dictionary_delete_hint),
            confirm = stringResource(R.string.dictionary_delete),
            onConfirm = onDelete,
            onDismiss = { confirmsDelete = false },
        )
    }
}

/** Edits the languages; each change is saved once its code is complete. */
@Composable
private fun LanguagesGroup(languages: Languages, onChange: (Languages) -> Unit) {
    var source by rememberSaveable { mutableStateOf(languages.source) }
    var target by rememberSaveable { mutableStateOf(languages.target) }

    fun save() {
        val edited = Languages(source, target)
        if (isLanguageCode(source) && isLanguageCode(target) && edited != languages) onChange(edited)
    }

    SegmentedGroup {
        segment { shapes ->
            Segment(shapes) {
                LanguageChoice(stringResource(R.string.language_source), source) {
                    source = it
                    save()
                }
            }
        }
        segment { shapes ->
            Segment(shapes) {
                LanguageChoice(stringResource(R.string.language_target), target) {
                    target = it
                    save()
                }
            }
        }
    }
}

@Composable
private fun InformationGroup(dictionary: Dictionary) {
    val index = remember(dictionary.indexJson) { dictionaryJson.parseToJsonElement(dictionary.indexJson).jsonObject }
    fun fromIndex(key: String) = (index[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    val facts = listOf(
        R.string.dictionary_term_count to NumberFormat.getIntegerInstance().format(dictionary.termCount),
        R.string.dictionary_revision to dictionary.revision,
        R.string.dictionary_author to fromIndex("author"),
        R.string.dictionary_description to fromIndex("description"),
    )
    SegmentedGroup {
        for ((label, value) in facts.filter { it.second.isNotBlank() }) {
            segment { shapes ->
                SegmentedListItem(shapes = shapes, colors = segmentColors(), supportingContent = { Text(value) }) {
                    Text(stringResource(label))
                }
            }
        }
    }
}
