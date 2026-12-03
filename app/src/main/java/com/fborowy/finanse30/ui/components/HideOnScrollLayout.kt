package com.fborowy.finanse30.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Controls in [header] above a list in [content] that uses [listState]. Scrolling down slides the
 * header away before the list moves; any scroll up brings it back at once, wherever the list is.
 * It moves exactly as far as the list is scrolled and stays where the scroll leaves it, part way
 * too, so it never jumps on its own when the finger lifts.
 * The header only hides while the list has more to show, so on a short list it stays put. When
 * the list shows no rows, such as on another month's page with nothing matching, a hidden header
 * slides back, as there's no list left to drag it back with. A short list can still be dragged, so
 * it doesn't need this. A divider under the header shows while the list is scrolled, or always
 * with [alwaysShowDivider].
 * In a wide window the header sits in a pane [sidePaneWidth] wide beside the content instead,
 * and never hides. [sidePaneTop], such as the screen's title bar, then heads that pane, so the
 * content takes the window's full height.
 */
@Composable
fun HideOnScrollLayout(
    listState: LazyListState,
    header: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    alwaysShowDivider: Boolean = false,
    sidePaneWidth: Dp = SidePaneWidth,
    sidePaneTop: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = remember { HeaderState() }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.totalItemsCount == 0 }.collectLatest { isEmpty ->
            if (isEmpty && state.offset != 0f) {
                // A page still loading has no rows for a moment, so wait for it to stay empty.
                delay(EMPTY_LIST_WAIT_MILLIS)
                animate(initialValue = state.offset, targetValue = 0f) { value, _ -> state.offset = value }
            }
        }
    }
    val connection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta < 0 && !listState.canScrollForward) return Offset.Zero
                val before = state.offset
                state.offset = (before + delta).coerceIn(-state.height.toFloat(), 0f)
                return Offset(0f, state.offset - before)
            }
        }
    }

    // A wide window has room for the header beside the content, where it stays in view and
    // scrolls on its own when it's taller than the window, as on a phone turned sideways.
    if (LocalIsWide.current) {
        Row(modifier = modifier) {
            Column(modifier = Modifier.width(sidePaneWidth).fillMaxHeight()) {
                sidePaneTop?.invoke()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(end = 8.dp),
                    content = header,
                )
            }
            VerticalDivider()
            Column(modifier = Modifier.weight(1f).fillMaxHeight(), content = content)
        }
        return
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

/** How long a list stays without rows before a hidden header comes back for it. */
private const val EMPTY_LIST_WAIT_MILLIS = 300L

/** The header's pane in a wide window: about a phone's width, which its controls are made for. */
private val SidePaneWidth = 360.dp
