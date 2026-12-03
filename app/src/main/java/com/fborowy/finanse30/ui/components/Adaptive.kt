package com.fborowy.finanse30.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Layouts follow the room the app has, not the phone's orientation, so a phone turned sideways, an
 * opened foldable, a tablet and a split screen each get the layout that fits. Wide is Material's
 * "medium" width and up.
 */
val WideLayoutMinWidth = 600.dp

/** Whether the app is at least [WideLayoutMinWidth] wide, set once at the top of the app. */
val LocalIsWide = compositionLocalOf { false }

/**
 * Forms and short lists read best at a phone's width. On a wide screen this keeps them to
 * [ReadableMaxWidth], centred, while on a phone they fill the width as before.
 */
fun Modifier.readableWidth(): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = ReadableMaxWidth)

val ReadableMaxWidth = 600.dp

/**
 * The side pane of filters or forms in a wide window, such as on the Transactions, Charts and Accounts tabs:
 * narrower than other side panes, as its controls stack one per row, so the content gets the rest.
 */
val FilterPaneWidth = 240.dp
