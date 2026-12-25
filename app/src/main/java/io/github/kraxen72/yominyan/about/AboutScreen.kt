package io.github.kraxen72.yominyan.about

import android.content.res.AssetManager
import android.content.res.Resources
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kraxen72.yominyan.BuildConfig
import io.github.kraxen72.yominyan.Config
import io.github.kraxen72.yominyan.R
import io.github.kraxen72.yominyan.ui.BackButton
import io.github.kraxen72.yominyan.ui.Segment
import io.github.kraxen72.yominyan.ui.SegmentedGroup
import io.github.kraxen72.yominyan.ui.predictiveBack
import io.github.kraxen72.yominyan.ui.segmentColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A library Yominyan includes, from the list the aboutLibraries Gradle plugin generates.
 *
 * @property licenseFile the license text in the APK's `licenses/` assets; null when Yominyan bundles
 *   no text for the license.
 */
class IncludedLibrary(val name: String, val version: String, val licenseName: String, val licenseFile: String?)

private const val LICENSES_DIR = "licenses"

/** Yominyan's own license, GPL-3.0; its text also covers Yomitan. */
private const val OWN_LICENSE_FILE = "LICENSE"

/**
 * The license texts in `licenses/` by SPDX id. The build's strict license check fails when a
 * library brings a license missing here. BSD is allowed only for DataStore's copy of protobuf, so
 * its text is that project's license file.
 */
private val LICENSE_FILES = mapOf(
    "Apache-2.0" to "Apache-2.0.txt",
    "GPL-3.0-or-later" to OWN_LICENSE_FILE,
    "BSD-3-Clause" to "BSD-3-Clause-protobuf.txt",
    "ISC" to "ISC-lucide.txt",
    // the notices of the libraries from web/package.json
    "MIT" to "MIT-web-libraries.txt",
)

/** The parts of the aboutLibraries plugin's `aboutlibraries.json` that About shows. */
@Serializable
private class GeneratedLibraries(val libraries: List<LibraryEntry>, val licenses: Map<String, LicenseEntry>)

@Serializable
private class LibraryEntry(val name: String, val artifactVersion: String = "", val licenses: List<String> = emptyList())

@Serializable
private class LicenseEntry(val name: String, val spdxId: String? = null)

private val libraryJson = Json { ignoreUnknownKeys = true }

/** Reads the libraries the build listed, sorted by name. */
fun readLibraries(resources: Resources): List<IncludedLibrary> {
    val text = resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() }
    val list = libraryJson.decodeFromString<GeneratedLibraries>(text)

    return list.libraries.sortedBy { it.name.lowercase() }.map { library ->
        val license = library.licenses.firstOrNull()?.let(list.licenses::get)
        IncludedLibrary(
            name = library.name,
            version = library.artifactVersion,
            licenseName = license?.name.orEmpty(),
            licenseFile = license?.spdxId?.let(LICENSE_FILES::get),
        )
    }
}

/** Reads one license text from the APK's `licenses/` assets. */
fun readLicense(assets: AssetManager, fileName: String): String =
    assets.open("$LICENSES_DIR/$fileName").bufferedReader().use { it.readText() }.trimEnd()

/** A license text to show, and the title of its screen. */
private data class OpenLicense(val title: String, val fileName: String)

/**
 * Yominyan's version, license and source, then the libraries it includes. Tapping one opens its
 * license text; going back from the text returns to the list.
 */
@Composable
fun AboutScreen(onClose: () -> Unit) {
    var open by rememberSaveable(stateSaver = openLicenseSaver) { mutableStateOf<OpenLicense?>(null) }
    // kept here, so the list keeps its scroll position while a license is open
    val listState = rememberLazyListState()

    AnimatedContent(open, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "about") { shown ->
        if (shown == null) {
            LibraryList(listState, onOpen = { open = it }, onClose = onClose)
        } else {
            LicenseScreen(shown.title, shown.fileName, onClose = { open = null })
        }
    }
}

private val openLicenseSaver = Saver<OpenLicense?, List<String>>(
    save = { license -> license?.let { listOf(it.title, it.fileName) } },
    restore = { saved -> OpenLicense(saved[0], saved[1]) },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryList(listState: LazyListState, onOpen: (OpenLicense) -> Unit, onClose: () -> Unit) {
    val resources = LocalResources.current
    val libraries by produceState<List<IncludedLibrary>>(emptyList(), resources) {
        value = withContext(Dispatchers.IO) { readLibraries(resources) }
    }

    Scaffold(
        modifier = Modifier.predictiveBack(onBack = onClose),
        topBar = { TopAppBar(title = { Text(stringResource(R.string.about_title)) }, navigationIcon = { BackButton(onClose) }) },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
        ) {
            item(key = "logo") {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(R.drawable.ic_cat),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(96.dp),
                    )
                }
            }
            item(key = "yominyan") { OwnGroup(onOpen) }

            if (libraries.isNotEmpty()) {
                item(key = "libraries-title") {
                    Text(
                        text = stringResource(R.string.about_libraries),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
                    )
                }
            }
            itemsIndexed(libraries, key = { index, library -> "library:$index:${library.name}" }) { index, library ->
                LibraryRow(library, ListItemDefaults.segmentedShapes(index, libraries.size), onOpen)
            }
        }
    }
}

@Composable
private fun OwnGroup(onOpen: (OpenLicense) -> Unit) {
    val browser = LocalUriHandler.current
    val licenseTitle = stringResource(R.string.about_license)

    SegmentedGroup {
        segment { shapes ->
            Segment(shapes) {
                Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = stringResource(R.string.about_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        segment { shapes ->
            SegmentedListItem(
                onClick = { browser.openUri(Config.REPOSITORY_URL) },
                shapes = shapes,
                colors = segmentColors(),
                supportingContent = { Text(Config.REPOSITORY_URL.removePrefix("https://")) },
            ) { Text(stringResource(R.string.about_repository)) }
        }
        segment { shapes ->
            SegmentedListItem(
                onClick = { onOpen(OpenLicense(licenseTitle, OWN_LICENSE_FILE)) },
                shapes = shapes,
                colors = segmentColors(),
                supportingContent = { Text(stringResource(R.string.about_license_name)) },
            ) { Text(licenseTitle) }
        }
        segment { shapes ->
            SegmentedListItem(
                onClick = { browser.openUri(Config.YOMITAN_URL) },
                shapes = shapes,
                colors = segmentColors(),
                supportingContent = { Text(stringResource(R.string.about_yomitan_hint)) },
            ) { Text(stringResource(R.string.about_yomitan)) }
        }
    }
}

@Composable
private fun LibraryRow(library: IncludedLibrary, shapes: ListItemShapes, onOpen: (OpenLicense) -> Unit) {
    val details = listOf(library.version, library.licenseName).filter { it.isNotEmpty() }.joinToString(" · ")
    val file = library.licenseFile

    SegmentedListItem(
        onClick = { if (file != null) onOpen(OpenLicense(library.name, file)) },
        enabled = file != null,
        shapes = shapes,
        colors = segmentColors(),
        // the segmented gap, as SegmentedGroup leaves between its segments
        modifier = Modifier.padding(bottom = ListItemDefaults.SegmentedGap),
        supportingContent = { Text(details) },
    ) { Text(library.name) }
}

/**
 * A license text in a small monospace font, so its lines (at most 80 characters) fit across the
 * screen as the license wrote them. With a larger font setting, the text scrolls sideways.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LicenseScreen(title: String, fileName: String, onClose: () -> Unit) {
    val assets = LocalContext.current.assets
    val text by produceState("", assets, fileName) {
        value = withContext(Dispatchers.IO) { readLicense(assets, fileName) }
    }

    Scaffold(
        modifier = Modifier.predictiveBack(onBack = onClose),
        topBar = { TopAppBar(title = { Text(title) }, navigationIcon = { BackButton(onClose) }) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SelectionContainer(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp)) {
                Text(text, fontFamily = FontFamily.Monospace, fontSize = 8.sp, lineHeight = 12.sp, softWrap = false)
            }
        }
    }
}
