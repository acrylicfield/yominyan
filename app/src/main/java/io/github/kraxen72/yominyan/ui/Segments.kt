package io.github.kraxen72.yominyan.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Collects the segments of a [SegmentedGroup], in order. */
class SegmentsScope internal constructor() {
    internal val segments = mutableListOf<Pair<Any?, @Composable (ListItemShapes) -> Unit>>()

    /**
     * Adds a segment. [content] gets the shapes for the segment's place in the group: the first and
     * last segments round their outer corners. Give a [key] to segments that come and go, such as
     * list entries, so each keeps its state and only new ones animate in.
     */
    fun segment(key: Any? = null, content: @Composable (ListItemShapes) -> Unit) {
        segments += key to content
    }
}

/**
 * A Material 3 Expressive segmented group: related items as segments of one rounded block, with
 * small gaps and small inner corners between them. Segments added after the group first appears
 * fade in. The group never animates its size, so content that loads late does not make it grow.
 * Use [SegmentedListItem][androidx.compose.material3.SegmentedListItem] with [segmentColors] for
 * list rows, and [Segment] for other content.
 */
@Composable
fun SegmentedGroup(modifier: Modifier = Modifier, title: String? = null, build: SegmentsScope.() -> Unit) {
    val segments = SegmentsScope().apply(build).segments
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { settled = true }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            segments.forEachIndexed { index, (segmentKey, content) ->
                key(segmentKey ?: index) {
                    // segments present on the first frame show at once; later ones animate in
                    val visible = remember { MutableTransitionState(!settled).apply { targetState = true } }
                    AnimatedVisibility(visible, enter = fadeIn()) {
                        content(ListItemDefaults.segmentedShapes(index, segments.size))
                    }
                }
            }
        }
    }
}

/**
 * Colors for a segmented list row: surfaceContainer on the screen's surface, and secondaryContainer
 * for the selected row of a single choice. Rows that hold a switch keep their color when checked.
 * A disabled row keeps its container, so its segment stays visible; its content fades to
 * Material's disabled color (onSurface at 38 %).
 */
@Composable
fun segmentColors(highlightSelected: Boolean = true): ListItemColors {
    val colors = MaterialTheme.colorScheme
    val container = colors.surfaceContainer
    return ListItemDefaults.segmentedColors(
        containerColor = container,
        disabledContainerColor = container,
        selectedContainerColor = if (highlightSelected) colors.secondaryContainer else container,
        selectedContentColor = if (highlightSelected) colors.onSecondaryContainer else colors.onSurface,
    )
}

/** A segment with free-form content, padded like a card. */
@Composable
fun Segment(shapes: ListItemShapes, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = shapes.shape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}
