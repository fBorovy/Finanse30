package com.fborowy.finanse30

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule

/**
 * Waits until at least [atLeast] nodes match [matcher]. On timeout it fails with the text on the
 * screen at that moment, so a failure on CI, where nobody sees the screen, says what was there.
 */
fun ComposeTestRule.waitUntilNodes(matcher: SemanticsMatcher, atLeast: Int = 1, timeoutMillis: Long = 15_000) {
    try {
        waitUntil(timeoutMillis) { onAllNodes(matcher).fetchSemanticsNodes().size >= atLeast }
    } catch (e: ComposeTimeoutException) {
        val wanted = if (atLeast > 1) "$atLeast × ${matcher.description}" else matcher.description
        throw AssertionError("Waited ${timeoutMillis / 1000} s for $wanted. On screen:\n${screenText()}", e)
    }
}

/** Waits until no node matches [matcher], failing as [waitUntilNodes] does with the screen's text. */
fun ComposeTestRule.waitUntilNoNodes(matcher: SemanticsMatcher, timeoutMillis: Long = 15_000) {
    try {
        waitUntil(timeoutMillis) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
    } catch (e: ComposeTimeoutException) {
        throw AssertionError("Waited ${timeoutMillis / 1000} s for no ${matcher.description}. On screen:\n${screenText()}", e)
    }
}

private val hasTextOrDescription = SemanticsMatcher("has text or description") {
    SemanticsProperties.Text in it.config || SemanticsProperties.ContentDescription in it.config
}

/** One line for each node with text, as a test sees it: rows merged, popups included. */
private fun ComposeTestRule.screenText(): String =
    onAllNodes(hasTextOrDescription).fetchSemanticsNodes().joinToString("\n") { node ->
        val texts = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        val descriptions = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().map { "[$it]" }
        "  " + (texts + descriptions).joinToString(" | ")
    }.take(6_000)
