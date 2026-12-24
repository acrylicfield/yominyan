package io.github.kraxen72.yominyan.lookup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.kraxen72.yominyan.R

/**
 * The search field with the direction chip, for the app and the popup.
 *
 * @param directions the directions the chip steps through; without a choice there is no chip
 * @param onSearch runs when the user presses Search on the keyboard
 * @param trailing buttons after the chip
 * @param fieldHeight the least height of the search field
 */
@Composable
fun LookupBar(
    text: TextFieldValue,
    onTextChange: (TextFieldValue) -> Unit,
    onSearch: () -> Unit,
    directions: List<Direction>,
    direction: Direction,
    onDirectionChange: (Direction) -> Unit,
    modifier: Modifier = Modifier,
    fieldColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    fieldHeight: Dp = 48.dp,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchField(text, onTextChange, onSearch, fieldColor, fieldHeight, Modifier.weight(1f))
        if (directions.size > 1) DirectionChip(directions, direction, onDirectionChange)
        trailing()
    }
}

@Composable
private fun SearchField(
    text: TextFieldValue,
    onTextChange: (TextFieldValue) -> Unit,
    onSearch: () -> Unit,
    color: Color,
    height: Dp,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val hint = stringResource(R.string.search_hint)

    Surface(shape = CircleShape, color = color, modifier = modifier) {
        Row(Modifier.heightIn(min = height).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focus.clearFocus()
                        onSearch()
                    },
                ),
                modifier = Modifier.weight(1f).padding(vertical = 8.dp).semantics { contentDescription = hint },
                decorationBox = { field ->
                    Box {
                        if (text.text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                        field()
                    }
                },
            )
            if (text.text.isNotEmpty()) {
                IconButton(onClick = { onTextChange(TextFieldValue()) }) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.search_clear),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/** Shows the direction and steps to the next one on a tap; highlighted while the user overrides it. */
@Composable
private fun DirectionChip(directions: List<Direction>, direction: Direction, onChange: (Direction) -> Unit) {
    // starts over after the last direction, or when the current one lost its dictionaries
    val next = directions.getOrElse(directions.indexOf(direction) + 1) { directions.first() }
    val label = stringResource(direction.label)
    val description = stringResource(R.string.direction_description, label)
    FilterChip(
        selected = direction != Direction.Auto,
        onClick = { onChange(next) },
        label = { Text(label) },
        modifier = Modifier.semantics { contentDescription = description },
    )
}
