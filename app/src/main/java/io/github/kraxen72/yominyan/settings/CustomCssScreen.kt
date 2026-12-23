package io.github.kraxen72.yominyan.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kraxen72.yominyan.R
import io.github.kraxen72.yominyan.ui.BackButton
import io.github.kraxen72.yominyan.ui.ConfirmDialog
import io.github.kraxen72.yominyan.ui.predictiveBack

/** Edits the CSS that is applied last to all results. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomCssScreen(css: String, onSave: (String) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(css) }
    var confirmsDiscard by rememberSaveable { mutableStateOf(false) }
    val close = { if (text == css) onClose() else confirmsDiscard = true }
    val title = stringResource(R.string.settings_custom_css)

    Scaffold(
        modifier = Modifier.predictiveBack(onBack = close),
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { BackButton(close) },
                actions = {
                    TextButton(onClick = { text = "" }, enabled = text.isNotEmpty()) { Text(stringResource(R.string.settings_custom_css_reset)) }
                    TextButton(
                        enabled = text != css,
                        onClick = {
                            onSave(text)
                            onClose()
                        },
                    ) { Text(stringResource(R.string.action_save)) }
                },
            )
        },
    ) { padding ->
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
            ),
            modifier = Modifier.fillMaxSize().padding(padding).imePadding().padding(16.dp).semantics { contentDescription = title },
        )
    }

    if (confirmsDiscard) {
        ConfirmDialog(
            title = stringResource(R.string.settings_custom_css_discard),
            confirm = stringResource(R.string.settings_custom_css_discard_action),
            onConfirm = onClose,
            onDismiss = { confirmsDiscard = false },
        )
    }
}
