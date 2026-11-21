package com.fborowy.finanse30.domain.model

import java.text.Collator
import java.util.Locale

/**
 * Sorts by [name] the way a Polish reader expects, ignoring case: "ą" right after "a", "ł" after
 * "l", "ż" after "z". The database can't do this, because its case-insensitive order only knows
 * English letters and puts every Polish one after "z".
 */
fun <T> List<T>.sortedByPolishName(name: (T) -> String): List<T> {
    // A new collator each time, because collators aren't safe to share between threads.
    val collator = Collator.getInstance(POLISH).apply { strength = Collator.SECONDARY }
    return sortedWith { a, b -> collator.compare(name(a), name(b)) }
}

private val POLISH: Locale = Locale.forLanguageTag("pl-PL")
