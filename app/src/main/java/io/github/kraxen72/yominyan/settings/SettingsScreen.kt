package io.github.kraxen72.yominyan.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kraxen72.upside.compose.UpsideSettingsSection
import io.github.kraxen72.yominyan.BuildConfig
import io.github.kraxen72.yominyan.Config
import io.github.kraxen72.yominyan.R
import io.github.kraxen72.yominyan.search.ClearHistoryDialog
import io.github.kraxen72.yominyan.ui.Segment
import io.github.kraxen72.yominyan.ui.SegmentedGroup
import io.github.kraxen72.yominyan.ui.SegmentsScope
import io.github.kraxen72.yominyan.ui.segmentColors
import kotlin.math.roundToInt

/** What the settings screen can do besides changing [Settings]. */
data class SettingsActions(
    val update: ((Settings) -> Settings) -> Unit,
    val editCustomCss: () -> Unit,
    val clearHistory: () -> Unit,
    val exportSettings: () -> Unit,
    val importSettings: () -> Unit,
    val openAbout: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: Settings, actions: SettingsActions, snackbars: SnackbarHostState) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_settings)) }) },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AppearanceGroup(settings, actions)
            PopupGroup(settings, actions)
            ResultsGroup(settings, actions)
            HistoryGroup(settings, actions)
            BackupGroup(actions)
            UpdatesGroup()
            SegmentedGroup {
                action(R.string.about_title, actions.openAbout) { stringResource(R.string.about_version, BuildConfig.VERSION_NAME) }
            }
        }
    }
}

@Composable
private fun AppearanceGroup(settings: Settings, actions: SettingsActions) {
    SegmentedGroup(title = stringResource(R.string.settings_appearance)) {
        segment { shapes ->
            Segment(shapes) {
                Text(stringResource(R.string.settings_theme))
                ThemeChoice(settings.theme) { theme -> actions.update { it.copy(theme = theme) } }
            }
        }
        toggle(R.string.settings_dynamic_color, R.string.settings_dynamic_color_hint, settings.dynamicColor) { on ->
            actions.update { it.copy(dynamicColor = on) }
        }
    }
}

@Composable
private fun ThemeChoice(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val labels = mapOf(
        ThemeMode.System to R.string.settings_theme_system,
        ThemeMode.Light to R.string.settings_theme_light,
        ThemeMode.Dark to R.string.settings_theme_dark,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        labels.entries.forEachIndexed { index, (mode, label) ->
            SegmentedButton(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun PopupGroup(settings: Settings, actions: SettingsActions) {
    val modes = listOf(
        Triple(PopupMode.BottomSheet, R.string.settings_popup_sheet, R.string.settings_popup_sheet_hint),
        Triple(PopupMode.FloatingCard, R.string.settings_popup_card, R.string.settings_popup_card_hint),
    )
    SegmentedGroup(title = stringResource(R.string.settings_popup)) {
        for ((mode, name, hint) in modes) {
            segment { shapes ->
                SegmentedListItem(
                    selected = settings.popup == mode,
                    onClick = { actions.update { it.copy(popup = mode) } },
                    shapes = shapes,
                    colors = segmentColors(),
                    leadingContent = { RadioButton(selected = settings.popup == mode, onClick = null) },
                    supportingContent = { Text(stringResource(hint)) },
                ) { Text(stringResource(name)) }
            }
        }
    }
}

@Composable
private fun ResultsGroup(settings: Settings, actions: SettingsActions) {
    SegmentedGroup(title = stringResource(R.string.settings_results)) {
        segment { shapes ->
            Segment(shapes) { FontSizeChoice(settings.fontSize) { size -> actions.update { it.copy(fontSize = size) } } }
        }
        toggle(R.string.settings_similar_words, R.string.settings_similar_words_hint, settings.findSimilarWords) { on ->
            actions.update { it.copy(findSimilarWords = on) }
        }
        toggle(R.string.settings_inflection_rows, R.string.settings_inflection_rows_hint, settings.inflectionRows) { on ->
            actions.update { it.copy(inflectionRows = on) }
        }
        action(R.string.settings_custom_css, actions.editCustomCss) {
            val lines = settings.customCss.lines().size
            if (settings.customCss.isBlank()) stringResource(R.string.settings_custom_css_none)
            else pluralStringResource(R.plurals.settings_custom_css_lines, lines, lines)
        }
    }
}

/** A slider with a sample text in the chosen size, which is saved when the finger lifts. */
@Composable
private fun FontSizeChoice(size: Int, onChange: (Int) -> Unit) {
    val label = stringResource(R.string.settings_font_size)
    val sizes = Config.FONT_SIZES
    var chosen by remember(size) { mutableIntStateOf(size) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Text(chosen.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Slider(
        value = chosen.toFloat(),
        onValueChange = { chosen = it.roundToInt() },
        onValueChangeFinished = { onChange(chosen) },
        valueRange = sizes.first.toFloat()..sizes.last.toFloat(),
        steps = sizes.last - sizes.first - 1,
        modifier = Modifier.semantics { contentDescription = label },
    )
    Text(stringResource(R.string.settings_font_size_sample), fontSize = chosen.sp)
}

@Composable
private fun HistoryGroup(settings: Settings, actions: SettingsActions) {
    var editsLimit by rememberSaveable { mutableStateOf(false) }
    var confirmsClear by rememberSaveable { mutableStateOf(false) }

    SegmentedGroup(title = stringResource(R.string.settings_history)) {
        toggle(R.string.settings_history_enabled, hint = null, settings.historyEnabled) { on ->
            actions.update { it.copy(historyEnabled = on) }
        }
        action(R.string.settings_history_limit, { editsLimit = true }) { settings.historyLimit.toString() }
        action(R.string.history_clear, { confirmsClear = true })
    }

    if (editsLimit) {
        HistoryLimitDialog(
            limit = settings.historyLimit,
            onSave = { limit -> actions.update { it.copy(historyLimit = limit) } },
            onDismiss = { editsLimit = false },
        )
    }
    if (confirmsClear) ClearHistoryDialog(actions.clearHistory, onDismiss = { confirmsClear = false })
}

@Composable
private fun HistoryLimitDialog(limit: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(limit.toString()) }
    val newLimit = text.toIntOrNull()?.takeIf { it > 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_history_limit)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                isError = newLimit == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(
                enabled = newLimit != null,
                onClick = {
                    newLimit?.let(onSave)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun BackupGroup(actions: SettingsActions) {
    SegmentedGroup(title = stringResource(R.string.settings_backup)) {
        action(R.string.settings_export, actions.exportSettings) { stringResource(R.string.settings_export_hint) }
        action(R.string.settings_import, actions.importSettings)
    }
}

/** Upside's own settings, which bring their title. */
@Composable
private fun UpdatesGroup() {
    SegmentedGroup {
        segment { shapes ->
            Surface(shape = shapes.shape, color = MaterialTheme.colorScheme.surfaceContainer) {
                UpsideSettingsSection(Modifier.padding(bottom = 12.dp))
            }
        }
    }
}

/** Adds a row that does something on a tap, with an optional second line. */
private fun SegmentsScope.action(@StringRes name: Int, onClick: () -> Unit, details: (@Composable () -> String)? = null) {
    segment { shapes ->
        SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            colors = segmentColors(),
            supportingContent = details?.let { { Text(it()) } },
        ) { Text(stringResource(name)) }
    }
}

/** Adds a row with a switch; a tap anywhere on the row flips it. */
private fun SegmentsScope.toggle(@StringRes name: Int, @StringRes hint: Int?, checked: Boolean, onChange: (Boolean) -> Unit) {
    segment { shapes: ListItemShapes ->
        SegmentedListItem(
            checked = checked,
            onCheckedChange = onChange,
            shapes = shapes,
            colors = segmentColors(highlightSelected = false),
            supportingContent = hint?.let { { Text(stringResource(it)) } },
            trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        ) { Text(stringResource(name)) }
    }
}
