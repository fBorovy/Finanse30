package com.fborowy.finanse30.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Velocity
import kotlin.math.roundToInt

/**
 * Controls in [header] above a list in [content] that uses [listState]. Scrolling down slides the
 * header away before the list moves; any scroll up brings it back at once, wherever the list is.
 * The header only hides while the list has more to show, so on a short list it stays put. A
 * divider under the header shows while the list is scrolled, or always with [alwaysShowDivider].
 */
@Composable
fun HideOnScrollLayout(
    listState: LazyListState,
    header: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    alwaysShowDivider: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = remember { HeaderState() }
    val connection = remember(listState) {
        object : NestedScrollConnection {
            /** Whether the last scroll went up, towards the start of the list. */
            var wasScrollingUp = false

            override fun onPreScroll(available: Offset, account: NestedScrollSource): Offset {
                val delta = available.y
                if (delta != 0f) wasScrollingUp = delta > 0
                if (delta < 0 && !listState.canScrollForward) return Offset.Zero
                val before = state.offset
                state.offset = (before + delta).coerceIn(-state.height.toFloat(), 0f)
                return Offset(0f, state.offset - before)
            }

            // A header left part way settles in the direction of the last scroll, so even a short
            // scroll up shows all of it.
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val height = state.height.toFloat()
                if (state.offset < 0f && state.offset > -height) {
                    val target = if (wasScrollingUp || !listState.canScrollForward) 0f else -height
                    animate(state.offset, target) { value, _ -> state.offset = value }
                }
                return Velocity.Zero
            }
        }
    }

    Column(modifier = modifier.nestedScroll(connection)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Int.MAX_VALUE))
                    state.height = placeable.height
                    val offset = state.offset.coerceAtLeast(-placeable.height.toFloat()).roundToInt()
                    layout(placeable.width, placeable.height + offset) { placeable.place(0, offset) }
                },
            content = header,
        )
        if (alwaysShowDivider || listState.canScrollBackward) HorizontalDivider()
        content()
    }
}

private class HeaderState {
    /** How far the header is pushed up: 0 when fully shown, minus [height] when hidden. */
    var offset by mutableFloatStateOf(0f)

    /** The header's full height, written when it is measured. Only read while scrolling. */
    var height = 0
}
