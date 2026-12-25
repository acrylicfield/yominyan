package io.github.kraxen72.yominyan.dictionary

import androidx.annotation.PluralsRes
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.kraxen72.yominyan.Config
import io.github.kraxen72.yominyan.R
import io.github.kraxen72.yominyan.ui.EmptyState
import io.github.kraxen72.yominyan.ui.Segment
import io.github.kraxen72.yominyan.ui.SegmentedGroup
import io.github.kraxen72.yominyan.ui.segmentColors
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.text.NumberFormat

/** What the user can do in the list of dictionaries. */
data class DictionariesActions(
    val import: () -> Unit,
    val open: (id: Long) -> Unit,
    val setEnabled: (id: Long, enabled: Boolean) -> Unit,
    val reorder: (ids: List<Long>) -> Unit,
    val dismissImport: (ImportStatus) -> Unit,
)

/**
 * The imported dictionaries in priority order, with running and failed imports above them.
 *
 * @param dictionaries null while they load
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionariesScreen(dictionaries: List<Dictionary>?, imports: List<ImportStatus>, actions: DictionariesActions) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_dictionaries)) }) },
        floatingActionButton = {
            val label = stringResource(R.string.dictionaries_import)
            ExtendedFloatingActionButton(
                onClick = actions.import,
                // screen readers get the label from the icon; the button hides its text from them
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = label) },
                text = { Text(label) },
            )
        },
    ) { padding ->
        if (dictionaries == null) return@Scaffold

        if (dictionaries.isEmpty() && imports.isEmpty()) {
            val browser = LocalUriHandler.current
            EmptyState(stringResource(R.string.dictionaries_empty), Modifier.padding(padding), stringResource(R.string.dictionaries_empty_hint)) {
                FilledTonalButton(onClick = { browser.openUri(Config.DICTIONARIES_URL) }) { Text(stringResource(R.string.dictionaries_find)) }
            }
        } else {
            DictionaryList(dictionaries, imports, actions, Modifier.padding(padding))
        }
    }
}

@Composable
private fun DictionaryList(dictionaries: List<Dictionary>, imports: List<ImportStatus>, actions: DictionariesActions, modifier: Modifier) {
    // the order on screen while the user drags; the database follows when the finger lifts
    var shown by remember { mutableStateOf(dictionaries) }
    LaunchedEffect(dictionaries) { shown = dictionaries }

    fun move(id: Long, places: Int): Boolean {
        val from = shown.indexOfFirst { it.id == id }
        val to = from + places
        if (to !in shown.indices) return false
        shown = shown.toMutableList().apply { add(to, removeAt(from)) }
        return true
    }

    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromIndex = shown.indexOfFirst { it.id == from.key }
        val toIndex = shown.indexOfFirst { it.id == to.key }
        if (fromIndex >= 0 && toIndex >= 0) move(shown[fromIndex].id, toIndex - fromIndex)
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        // room to scroll the last item above the import button
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        if (imports.isNotEmpty()) {
            item(key = "imports") { ImportGroup(imports, actions.dismissImport, Modifier.padding(bottom = 16.dp)) }
        }
        itemsIndexed(shown, key = { _, dictionary -> dictionary.id }) { index, dictionary ->
            ReorderableItem(reorderState, key = dictionary.id) {
                val save = { actions.reorder(shown.map { it.id }) }
                DictionaryRow(
                    dictionary = dictionary,
                    index = index,
                    count = shown.size,
                    actions = actions,
                    handle = Modifier.draggableHandle(onDragStopped = save),
                    onMove = { places -> move(dictionary.id, places).also { moved -> if (moved) save() } },
                )
            }
        }
    }
}

@Composable
private fun DictionaryRow(
    dictionary: Dictionary,
    index: Int,
    count: Int,
    actions: DictionariesActions,
    handle: Modifier,
    onMove: (places: Int) -> Boolean,
) {
    val reorderLabel = stringResource(R.string.dictionary_reorder, dictionary.title)
    val enabledLabel = stringResource(R.string.dictionary_enabled, dictionary.title)
    val moveUp = stringResource(R.string.dictionary_move_up)
    val moveDown = stringResource(R.string.dictionary_move_down)

    SegmentedListItem(
        onClick = { actions.open(dictionary.id) },
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = segmentColors(),
        leadingContent = {
            Icon(
                painterResource(R.drawable.ic_drag),
                contentDescription = reorderLabel,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                // dragging is not possible with a screen reader, so the handle also has actions
                modifier = handle.semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(moveUp) { onMove(-1) },
                        CustomAccessibilityAction(moveDown) { onMove(1) },
                    )
                },
            )
        },
        supportingContent = { Text(dictionarySummary(dictionary)) },
        trailingContent = {
            Switch(
                checked = dictionary.enabled,
                onCheckedChange = { actions.setEnabled(dictionary.id, it) },
                modifier = Modifier.semantics { contentDescription = enabledLabel },
            )
        },
    ) {
        Text(dictionary.title)
    }
}

/** "ru → sk · 64,960 terms · 2026.12.13" */
@Composable
private fun dictionarySummary(dictionary: Dictionary): String {
    val languages = stringResource(R.string.dictionary_languages, dictionary.sourceLanguage, dictionary.targetLanguage)
    return listOf(languages, dictionarySize(dictionary), dictionary.revision).filter { it.isNotEmpty() }.joinToString(" · ")
}

/** Counts the entries, or the frequencies in a dictionary that has nothing else. */
@Composable
internal fun dictionarySize(dictionary: Dictionary): String {
    val characters = pluralCount(R.plurals.dictionary_characters, dictionary.kanjiCount)
    val frequencies = dictionary.frequencyCount + dictionary.kanjiFrequencyCount
    return when {
        dictionary.termCount > 0 && dictionary.kanjiCount > 0 -> "${pluralCount(R.plurals.dictionary_terms, dictionary.termCount)} · $characters"
        dictionary.kanjiCount > 0 -> characters
        dictionary.termCount == 0L && frequencies > 0 -> pluralCount(R.plurals.dictionary_frequencies, frequencies)
        else -> pluralCount(R.plurals.dictionary_terms, dictionary.termCount)
    }
}

@Composable
private fun pluralCount(@PluralsRes text: Int, count: Long): String {
    val quantity = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return pluralStringResource(text, quantity, NumberFormat.getIntegerInstance().format(count))
}

@Composable
private fun ImportGroup(imports: List<ImportStatus>, onDismiss: (ImportStatus) -> Unit, modifier: Modifier) {
    SegmentedGroup(modifier) {
        for (status in imports) {
            segment(key = status.id) { shapes ->
                Segment(shapes) { ImportProgress(status, onDismiss = { onDismiss(status) }) }
            }
        }
    }
}

@Composable
private fun ImportProgress(status: ImportStatus, onDismiss: () -> Unit) {
    val state = status.state
    val failed = state is ImportStatus.State.Failed

    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!failed) ReadingCat(isReading = state != ImportStatus.State.Waiting, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(status.title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = importStateText(state),
                style = MaterialTheme.typography.bodyMedium,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDismiss) {
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = stringResource(if (failed) R.string.import_dismiss else R.string.action_cancel),
            )
        }
    }
    when (state) {
        is ImportStatus.State.Reading -> LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
        ImportStatus.State.Finishing -> LinearProgressIndicator(Modifier.fillMaxWidth())
        ImportStatus.State.Waiting, is ImportStatus.State.Failed -> Unit
    }
}

/** The cat with its dictionary, nodding along while it reads. */
@Composable
private fun ReadingCat(isReading: Boolean, modifier: Modifier) {
    val nod = if (isReading) {
        rememberInfiniteTransition(label = "reading").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1_200, easing = EaseInOut), RepeatMode.Reverse),
            label = "nod",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    Icon(
        painterResource(R.drawable.ic_cat),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier.size(40.dp).graphicsLayer {
            transformOrigin = TransformOrigin(0.5f, 0.9f)
            rotationZ = -4f * nod.value
            translationY = 1.5.dp.toPx() * nod.value
        },
    )
}

@Composable
private fun importStateText(state: ImportStatus.State): String = when (state) {
    ImportStatus.State.Waiting -> stringResource(R.string.import_waiting)
    is ImportStatus.State.Reading -> stringResource(R.string.import_reading, (state.progress * 100).toInt())
    ImportStatus.State.Finishing -> stringResource(R.string.import_finishing)
    is ImportStatus.State.Failed -> when (state.error.kind) {
        ImportError.Kind.NotADictionary -> stringResource(R.string.import_error_not_a_dictionary)
        ImportError.Kind.UnsupportedFormat -> stringResource(R.string.import_error_format, state.error.detail)
        ImportError.Kind.Damaged -> stringResource(R.string.import_error_damaged, state.error.detail)
        ImportError.Kind.Unreadable -> stringResource(R.string.import_error_unreadable)
        ImportError.Kind.Other -> stringResource(R.string.import_error_other, state.error.detail)
    }
}
