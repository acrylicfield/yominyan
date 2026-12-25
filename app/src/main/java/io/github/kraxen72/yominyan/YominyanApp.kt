package io.github.kraxen72.yominyan

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kraxen72.upside.compose.UpsideUpdateHost
import io.github.kraxen72.yominyan.about.AboutScreen
import io.github.kraxen72.yominyan.dictionary.DictionariesActions
import io.github.kraxen72.yominyan.dictionary.DictionariesScreen
import io.github.kraxen72.yominyan.dictionary.DictionaryDetailsScreen
import io.github.kraxen72.yominyan.dictionary.ImportDialog
import io.github.kraxen72.yominyan.lookup.Direction
import io.github.kraxen72.yominyan.lookup.ResultsActions
import io.github.kraxen72.yominyan.lookup.ResultsView
import io.github.kraxen72.yominyan.search.HistoryActions
import io.github.kraxen72.yominyan.search.SearchScreen
import io.github.kraxen72.yominyan.search.SentQuery
import io.github.kraxen72.yominyan.settings.CustomCssScreen
import io.github.kraxen72.yominyan.settings.Settings
import io.github.kraxen72.yominyan.settings.SettingsActions
import io.github.kraxen72.yominyan.settings.SettingsScreen
import io.github.kraxen72.yominyan.ui.EmptyState
import kotlinx.coroutines.launch

/** The app's three main screens. */
enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    Search(R.string.tab_search, R.drawable.ic_search),
    Dictionaries(R.string.tab_dictionaries, R.drawable.ic_dictionaries),
    Settings(R.string.tab_settings, R.drawable.ic_settings),
}

/** A screen that covers the tabs until the user goes back. */
private sealed interface Page {
    data class DictionaryDetails(val id: Long) : Page
    data object CustomCss : Page
    data object About : Page

    companion object {
        val saver = Saver<Page?, String>(
            save = { page ->
                when (page) {
                    null -> null
                    is DictionaryDetails -> page.id.toString()
                    CustomCss -> "css"
                    About -> "about"
                }
            },
            restore = { saved ->
                when (saved) {
                    "css" -> CustomCss
                    "about" -> About
                    else -> DictionaryDetails(saved.toLong())
                }
            },
        )
    }
}

/** The tabs, and the screens that open from them. */
@Composable
fun YominyanApp(
    app: YominyanApplication,
    settings: Settings,
    tab: Tab,
    onTabChange: (Tab) -> Unit,
    sentQuery: SentQuery?,
    snackbars: SnackbarHostState,
    historyActions: HistoryActions,
    dictionariesActions: DictionariesActions,
    settingsActions: SettingsActions,
) {
    var page by rememberSaveable(stateSaver = Page.saver) { mutableStateOf(null) }
    // what another app or the popup asks for is on a tab; a page that is only restored stays open
    val target = "${tab.name} ${sentQuery?.id}"
    var shownTarget by rememberSaveable { mutableStateOf(target) }
    LaunchedEffect(target) {
        if (target != shownTarget) page = null
        shownTarget = target
    }

    val questions by app.imports.questions.collectAsStateWithLifecycle()
    val tabStates = rememberSaveableStateHolder()
    val updateSnackbars = remember { SnackbarHostState() }

    Surface(Modifier.fillMaxSize()) {
        AnimatedContent(page, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "page") { shown ->
            when (shown) {
                null -> TabScaffold(tab, onTabChange, updateSnackbars) {
                    // keeps what the user typed and scrolled to in the other tabs
                    tabStates.SaveableStateProvider(tab) {
                        TabContent(
                            app = app,
                            settings = settings,
                            tab = tab,
                            sentQuery = sentQuery,
                            snackbars = snackbars,
                            historyActions = historyActions,
                            dictionariesActions = dictionariesActions.copy(open = { page = Page.DictionaryDetails(it) }),
                            settingsActions = settingsActions.copy(
                                editCustomCss = { page = Page.CustomCss },
                                openAbout = { page = Page.About },
                            ),
                            onOpenDictionaries = { onTabChange(Tab.Dictionaries) },
                        )
                    }
                }

                is Page.DictionaryDetails -> DictionaryDetailsPage(
                    app = app,
                    dictionaryId = shown.id,
                    onReimport = {
                        page = null
                        dictionariesActions.import()
                    },
                    onClose = { page = null },
                )

                Page.CustomCss -> CustomCssScreen(
                    css = settings.customCss,
                    onSave = { css -> settingsActions.update { it.copy(customCss = css) } },
                    onClose = { page = null },
                )

                Page.About -> AboutScreen(onClose = { page = null })
            }
        }
    }

    UpsideUpdateHost(updateSnackbars)
    questions.firstOrNull()?.let { question ->
        ImportDialog(question, onAccept = { app.imports.accept(question, it) }, onDecline = { app.imports.decline(question) })
    }
}

@Composable
private fun TabContent(
    app: YominyanApplication,
    settings: Settings,
    tab: Tab,
    sentQuery: SentQuery?,
    snackbars: SnackbarHostState,
    historyActions: HistoryActions,
    dictionariesActions: DictionariesActions,
    settingsActions: SettingsActions,
    onOpenDictionaries: () -> Unit,
) {
    when (tab) {
        Tab.Search -> SearchTab(app, settings, sentQuery, historyActions, onOpenDictionaries)
        Tab.Dictionaries -> DictionariesTab(app, dictionariesActions)
        Tab.Settings -> SettingsScreen(settings, settingsActions, snackbars)
    }
}

@Composable
private fun DictionariesTab(app: YominyanApplication, actions: DictionariesActions) {
    val dictionaries by app.dictionaries.dictionaries.collectAsStateWithLifecycle()
    val imports by app.imports.imports.collectAsStateWithLifecycle(emptyList())
    val rejected by app.imports.rejected.collectAsStateWithLifecycle()

    DictionariesScreen(dictionaries, rejected + imports, actions)
}

/** The details of a dictionary; closes when the dictionary is deleted or replaced by an import. */
@Composable
private fun DictionaryDetailsPage(app: YominyanApplication, dictionaryId: Long, onReimport: () -> Unit, onClose: () -> Unit) {
    val dictionaries by app.dictionaries.dictionaries.collectAsStateWithLifecycle()
    val dictionary = dictionaries?.find { it.id == dictionaryId }
    if (dictionary == null) {
        LaunchedEffect(dictionaries) { if (dictionaries != null) onClose() }
        return
    }

    DictionaryDetailsScreen(
        dictionary = dictionary,
        onLanguagesChange = { app.scope.launch { app.dictionaries.setLanguages(dictionary.id, it) } },
        onReimport = onReimport,
        onDelete = { app.scope.launch { app.dictionaries.delete(dictionary.id) } },
        onClose = onClose,
    )
}

@Composable
private fun TabScaffold(tab: Tab, onTabChange: (Tab) -> Unit, snackbars: SnackbarHostState, content: @Composable () -> Unit) {
    var barHeight by remember { mutableIntStateOf(0) }
    val tapCounts = remember { mutableStateMapOf<Tab, Int>() }

    Column(Modifier.fillMaxSize()) {
        // the bar below covers the gesture area and a part of the keyboard's, so the screens must not leave room for them again
        Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets(bottom = barHeight))) {
            content()
            SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter))
        }
        NavigationBar(Modifier.onSizeChanged { barHeight = it.height }) {
            for (item in Tab.entries) {
                NavigationBarItem(
                    selected = item == tab,
                    onClick = {
                        tapCounts[item] = (tapCounts[item] ?: 0) + 1
                        onTabChange(item)
                    },
                    icon = { TabIcon(item, selected = item == tab, tapCount = tapCounts[item] ?: 0) },
                    label = { Text(stringResource(item.label)) },
                )
            }
        }
    }
}

@Composable
private fun SearchTab(
    app: YominyanApplication,
    settings: Settings,
    sentQuery: SentQuery?,
    historyActions: HistoryActions,
    onOpenDictionaries: () -> Unit,
) {
    val history by app.history.entries.collectAsStateWithLifecycle()
    val dictionaries by app.dictionaries.dictionaries.collectAsStateWithLifecycle()
    val directions = remember(dictionaries) { Direction.availableIn(dictionaries.orEmpty()) }

    val emptyState = @Composable {
        if (dictionaries?.isEmpty() == true) {
            EmptyState(stringResource(R.string.dictionaries_empty), hint = stringResource(R.string.dictionaries_empty_hint)) {
                FilledTonalButton(onOpenDictionaries) { Text(stringResource(R.string.tab_dictionaries)) }
            }
        } else {
            EmptyState(stringResource(R.string.history_empty))
        }
    }
    SearchScreen(directions, sentQuery, history, historyActions, emptyState) { request, openQuery ->
        ResultsView(
            page = app.resultsPage,
            request = request,
            settings = settings,
            background = MaterialTheme.colorScheme.surface,
            actions = ResultsActions(openQuery, onOpenDictionaries),
            modifier = Modifier.fillMaxSize(),
        )
    }
}
