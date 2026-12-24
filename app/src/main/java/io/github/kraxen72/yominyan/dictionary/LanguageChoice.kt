package io.github.kraxen72.yominyan.dictionary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.kraxen72.yominyan.R

/** The languages Yominyan looks up, as in web/src/languages.js. */
private val OFFERED_LANGUAGES = listOf(
    "ru" to R.string.language_ru,
    "sk" to R.string.language_sk,
    "en" to R.string.language_en,
    "ja" to R.string.language_ja,
    "zh" to R.string.language_zh,
    "yue" to R.string.language_yue,
    "ko" to R.string.language_ko,
)

private val LANGUAGE_CODE = Regex("[a-z]{2,3}")

fun isLanguageCode(code: String): Boolean = LANGUAGE_CODE.matches(code)

/** Chooses a language from the offered ones, or by its code. [code] may be incomplete while the user types. */
@Composable
fun LanguageChoice(label: String, code: String, onChange: (String) -> Unit) {
    val isOffered = OFFERED_LANGUAGES.any { it.first == code }
    var other by rememberSaveable { mutableStateOf(code.isNotEmpty() && !isOffered) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((offered, name) in OFFERED_LANGUAGES) {
                FilterChip(
                    selected = !other && code == offered,
                    onClick = {
                        other = false
                        onChange(offered)
                    },
                    label = { Text(stringResource(name)) },
                )
            }
            FilterChip(
                selected = other,
                onClick = {
                    other = true
                    if (isOffered) onChange("")
                },
                label = { Text(stringResource(R.string.language_other)) },
            )
        }
        if (other) {
            OutlinedTextField(
                value = code,
                onValueChange = { onChange(it.trim().lowercase()) },
                singleLine = true,
                label = { Text(stringResource(R.string.language_code)) },
                supportingText = { Text(stringResource(R.string.language_code_hint)) },
                isError = code.isNotEmpty() && !isLanguageCode(code),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
