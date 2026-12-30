package io.github.kraxen72.yominyan.lookup

import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.kraxen72.yominyan.settings.Settings
import io.github.kraxen72.yominyan.ui.theme.isDark

/** What [ResultsView] calls when the user leaves the results through a link in them. */
class ResultsActions(val openQuery: (String) -> Unit, val openDictionaries: () -> Unit)

/**
 * Shows the results for [request] in the app's one [ResultsPage]. When the popup took the page
 * from this screen, it comes back as soon as this screen is in front again.
 *
 * @param background the color of the surface behind the results
 */
@Composable
fun ResultsView(
    page: ResultsPage,
    request: LookupRequest,
    settings: Settings,
    background: Color,
    actions: ResultsActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // passes the page's nested scrolling on to a bottom sheet around it
    val container = remember(context) { FrameLayout(context).apply { isNestedScrollingEnabled = true } }
    val currentActions by rememberUpdatedState(actions)
    val host = remember {
        object : ResultsPage.Host {
            override fun onOpenQuery(query: String) = currentActions.openQuery(query)
            override fun onOpenDictionaries() = currentActions.openDictionaries()
        }
    }
    // counts how often this screen came to the front, to show its results again
    var resumed by remember { mutableIntStateOf(0) }

    LifecycleResumeEffect(page, container) {
        page.attach(container, host)
        resumed++
        onPauseOrDispose { }
    }
    DisposableEffect(page, container) {
        onDispose { page.detach(container) }
    }

    val primary = MaterialTheme.colorScheme.primary
    val appearance = ResultsPage.Appearance(settings.theme.isDark(), background.toArgb(), primary.toArgb())
    LaunchedEffect(page, request, appearance, resumed) {
        if (!page.isIn(container)) return@LaunchedEffect
        page.setAppearance(appearance)
        page.lookup(request)
    }

    Box(modifier) {
        if (!LocalInspectionMode.current) AndroidView({ container }, Modifier.fillMaxSize())
    }
}
