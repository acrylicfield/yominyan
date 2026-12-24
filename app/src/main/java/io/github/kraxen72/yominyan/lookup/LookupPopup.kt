package io.github.kraxen72.yominyan.lookup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.kraxen72.yominyan.Config
import io.github.kraxen72.yominyan.R
import io.github.kraxen72.yominyan.settings.PopupMode
import io.github.kraxen72.yominyan.settings.Settings
import io.github.kraxen72.yominyan.ui.CAT_EARS_HEIGHT
import io.github.kraxen72.yominyan.ui.catEars

/**
 * The popup for a selection, as a bottom sheet or a floating card.
 *
 * @param onSearch gets a query the user typed into the popup
 * @param onClosed runs once the popup is off the screen
 */
@Composable
fun LookupPopup(
    selection: String,
    directions: List<Direction>,
    settings: Settings,
    page: ResultsPage,
    onSearch: (String) -> Unit,
    onOpenInApp: (String) -> Unit,
    onOpenDictionaries: () -> Unit,
    onClosed: () -> Unit,
) {
    val content = @Composable { background: Color ->
        PopupContent(selection, directions, settings, page, background, onSearch, onOpenInApp, onOpenDictionaries)
    }
    when (settings.popup) {
        PopupMode.BottomSheet -> SheetPopup(onClosed, content)
        PopupMode.FloatingCard -> CardPopup(onClosed, content)
    }
}

/** Opens at half the screen's height; the user can drag it to full height. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetPopup(onClosed: () -> Unit, content: @Composable (background: Color) -> Unit) {
    val background = BottomSheetDefaults.ContainerColor
    val state = rememberBottomSheetState(SheetValue.Hidden)
    ModalBottomSheet(
        onDismissRequest = onClosed,
        modifier = Modifier.catEars(background, top = { state.offsetOrNull() ?: size.height }),
        sheetState = state,
        containerColor = background,
        dragHandle = { CompactDragHandle() },
    ) {
        // as tall as the screen, so the sheet has a half and a full height to stop at
        Box(Modifier.fillMaxSize()) { content(background) }
    }
}

/** Material's drag handle with less space around it, to leave more room for the results. */
@Composable
private fun CompactDragHandle() {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.padding(vertical = 10.dp).size(width = 32.dp, height = 4.dp).background(color, CircleShape))
}

/** The distance from the top of the screen to the sheet; null before the first layout. */
@OptIn(ExperimentalMaterial3Api::class)
private fun SheetState.offsetOrNull(): Float? = try {
    requireOffset()
} catch (_: IllegalStateException) {
    null
}

/** A card over the top half of the screen; a tap beside it closes it. */
@Composable
private fun CardPopup(onClosed: () -> Unit, content: @Composable (background: Color) -> Unit) {
    val background = MaterialTheme.colorScheme.surfaceContainerLow
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { visible.targetState = false }
    BackHandler(onBack = close)

    // closes the activity after the card has faded out
    val closed = visible.isIdle && !visible.currentState && !visible.targetState
    LaunchedEffect(closed) { if (closed) onClosed() }

    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = SCRIM_ALPHA))
                .clickable(interactionSource = null, indication = null, onClick = close),
        )
    }
    AnimatedVisibility(
        visible,
        enter = fadeIn() + slideInVertically { -it / 8 },
        exit = fadeOut() + slideOutVertically { -it / 8 },
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(top = CAT_EARS_HEIGHT), contentAlignment = Alignment.TopCenter) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = background,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth(Config.CARD_WIDTH_FRACTION)
                    .fillMaxHeight(Config.CARD_HEIGHT_FRACTION)
                    .catEars(background)
                    .testTag(CARD_TAG),
            ) {
                Box(Modifier.padding(top = 8.dp)) { content(background) }
            }
        }
    }
}

/** The search field prefilled with the selection, and the results. */
@Composable
private fun PopupContent(
    selection: String,
    directions: List<Direction>,
    settings: Settings,
    page: ResultsPage,
    background: Color,
    onSearch: (String) -> Unit,
    onOpenInApp: (String) -> Unit,
    onOpenDictionaries: () -> Unit,
) {
    // a new selection starts over, also with automatic direction
    var text by rememberSaveable(selection, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(selection)) }
    var query by rememberSaveable(selection) { mutableStateOf(selection) }
    var direction by rememberSaveable(selection) { mutableStateOf(Direction.Auto) }

    fun search(newQuery: String) {
        text = TextFieldValue(newQuery)
        query = newQuery
        onSearch(newQuery)
    }

    Column(Modifier.fillMaxSize()) {
        // smaller than in the app, to leave more room for the results
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides COMPACT_BAR_HEIGHT) {
            LookupBar(
                text = text,
                onTextChange = { text = it },
                onSearch = { search(text.text.trim()) },
                directions = directions,
                direction = direction,
                onDirectionChange = { direction = it },
                modifier = Modifier.padding(start = 12.dp, end = 4.dp, bottom = 4.dp),
                fieldHeight = COMPACT_BAR_HEIGHT,
            ) {
                IconButton(onClick = { onOpenInApp(text.text.trim()) }) {
                    Icon(painterResource(R.drawable.ic_open_external), contentDescription = stringResource(R.string.search_open_in_app))
                }
            }
        }
        ResultsView(
            page = page,
            request = LookupRequest(query, direction),
            settings = settings,
            background = background,
            actions = ResultsActions(openQuery = ::search, openDictionaries = onOpenDictionaries),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

private val COMPACT_BAR_HEIGHT = 40.dp

/** how much the app behind the card darkens, as behind Material's bottom sheets */
private const val SCRIM_ALPHA = 0.32f

internal const val CARD_TAG = "floating-card"
