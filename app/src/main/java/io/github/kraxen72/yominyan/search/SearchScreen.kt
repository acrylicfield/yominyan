package io.github.kraxen72.yominyan.search

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kraxen72.yominyan.Config
import io.github.kraxen72.yominyan.R
import io.github.kraxen72.yominyan.history.HistoryEntry
import io.github.kraxen72.yominyan.lookup.Direction
import io.github.kraxen72.yominyan.lookup.LookupBar
import io.github.kraxen72.yominyan.lookup.LookupRequest
import io.github.kraxen72.yominyan.ui.ConfirmDialog
import io.github.kraxen72.yominyan.ui.EmptyState
import io.github.kraxen72.yominyan.ui.segmentColors
import kotlinx.coroutines.delay

/** What the search screen does with the history. */
data class HistoryActions(val add: (String) -> Unit, val delete: (String) -> Unit, val clear: () -> Unit)

/** A query another screen or the popup sent to the search screen; [id] tells equal queries apart. */
data class SentQuery(val text: String, val id: Int)

/**
 * The search field with the results below it, or the history while the field is empty.
 *
 * @param directions the directions the user can choose from
 * @param sentQuery replaces the text in the field when it changes
 * @param emptyState what an empty field shows while there is no history
 * @param results shows the results of a lookup; its second argument runs a new one
 */
@Composable
fun SearchScreen(
    directions: List<Direction>,
    sentQuery: SentQuery?,
    history: List<HistoryEntry>?,
    historyActions: HistoryActions,
    emptyState: @Composable () -> Unit = { EmptyState(stringResource(R.string.history_empty)) },
    results: @Composable (request: LookupRequest, openQuery: (String) -> Unit) -> Unit,
) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    // the text that is looked up; follows the field with a delay
    var query by rememberSaveable { mutableStateOf("") }
    var direction by rememberSaveable { mutableStateOf(Direction.Auto) }
    var shownQueryId by rememberSaveable { mutableStateOf<Int?>(null) }

    fun search(newQuery: String) {
        text = TextFieldValue(newQuery, TextRange(newQuery.length))
        query = newQuery.trim()
        historyActions.add(query)
    }

    LaunchedEffect(sentQuery) {
        if (sentQuery == null || sentQuery.id == shownQueryId) return@LaunchedEffect
        shownQueryId = sentQuery.id
        direction = Direction.Auto
        search(sentQuery.text)
    }
    LaunchedEffect(text.text) {
        val typed = text.text.trim()
        if (typed == query) return@LaunchedEffect
        // an emptied field shows the history at once
        if (typed.isNotEmpty()) delay(Config.SEARCH_DEBOUNCE_MS)
        query = typed
        // half-typed words stay out of the history
        delay(Config.HISTORY_DELAY_MS)
        historyActions.add(typed)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        LookupBar(
            text = text,
            onTextChange = { text = it },
            onSearch = { search(text.text) },
            directions = directions,
            direction = direction,
            onDirectionChange = { direction = it },
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
        ) {
            HistoryMenu(enabled = !history.isNullOrEmpty(), onClear = historyActions.clear)
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                query.isNotEmpty() -> results(LookupRequest(query, direction), ::search)
                history == null -> Unit
                history.isEmpty() -> emptyState()
                else -> HistoryList(history, onOpen = ::search, onDelete = historyActions.delete)
            }
        }
    }
}

@Composable
private fun HistoryMenu(enabled: Boolean, onClear: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var confirmsClear by rememberSaveable { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(painterResource(R.drawable.ic_more), contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.history_clear)) },
                enabled = enabled,
                onClick = {
                    expanded = false
                    confirmsClear = true
                },
            )
        }
    }
    if (confirmsClear) ClearHistoryDialog(onClear, onDismiss = { confirmsClear = false })
}

@Composable
fun ClearHistoryDialog(onClear: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.history_clear_question),
        confirm = stringResource(R.string.history_clear),
        onConfirm = onClear,
        onDismiss = onDismiss,
    )
}

@Composable
private fun HistoryList(history: List<HistoryEntry>, onOpen: (String) -> Unit, onDelete: (String) -> Unit) {
    val focus = LocalFocusManager.current
    LazyColumn(
        // the results need no room for the keyboard, because a touch on them closes it
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        // a deleted word that is looked up again is a new row, or it would still count as swiped away
        itemsIndexed(history, key = { _, entry -> "${entry.query} ${entry.lastUsedAt.toEpochMilli()}" }) { index, entry ->
            HistoryRow(
                entry = entry,
                shapes = ListItemDefaults.segmentedShapes(index, history.size),
                onOpen = {
                    focus.clearFocus()
                    onOpen(entry.query)
                },
                onDelete = { onDelete(entry.query) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

/** A looked-up word; swiping it to either side deletes it. */
@Composable
private fun HistoryRow(entry: HistoryEntry, shapes: ListItemShapes, onOpen: () -> Unit, onDelete: () -> Unit, modifier: Modifier) {
    val deleteLabel = stringResource(R.string.history_delete)
    val state = rememberSwipeToDismissBoxState()

    SwipeToDismissBox(
        state = state,
        onDismiss = { onDelete() },
        backgroundContent = { DeleteBackground(state.dismissDirection, shapes) },
        modifier = modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(deleteLabel) {
                    onDelete()
                    true
                },
            )
        },
    ) {
        SegmentedListItem(
            onClick = onOpen,
            shapes = shapes,
            colors = segmentColors(),
            trailingContent = { Text(relativeTime(entry)) },
        ) {
            Text(entry.query.replace('\n', ' '), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DeleteBackground(direction: SwipeToDismissBoxValue, shapes: ListItemShapes) {
    if (direction == SwipeToDismissBoxValue.Settled) return

    val colors = MaterialTheme.colorScheme
    val side = if (direction == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
    Box(Modifier.fillMaxSize().background(colors.errorContainer, shapes.shape).padding(horizontal = 20.dp), contentAlignment = side) {
        Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = colors.onErrorContainer)
    }
}

private fun relativeTime(entry: HistoryEntry): String = DateUtils.getRelativeTimeSpanString(
    entry.lastUsedAt.toEpochMilli(),
    System.currentTimeMillis(),
    DateUtils.MINUTE_IN_MILLIS,
    DateUtils.FORMAT_ABBREV_ALL,
).toString()
