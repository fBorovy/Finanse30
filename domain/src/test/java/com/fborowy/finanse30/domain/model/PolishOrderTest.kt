package com.fborowy.finanse30.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PolishOrderTest {

    @Test
    fun `polish letters come right after their plain ones, not after z`() {
        val names = listOf("Żabka", "zakupy", "Łódź", "lidl", "Ćma", "car", "Ania", "ąb", "Śląsk", "sopot", "Szczecin")

        assertEquals(
            listOf("Ania", "ąb", "car", "Ćma", "lidl", "Łódź", "sopot", "Szczecin", "Śląsk", "zakupy", "Żabka"),
            names.sortedByPolishName { it },
        )
    }

    @Test
    fun `case is ignored`() {
        assertEquals(listOf("alfa", "Beta", "gamma"), listOf("gamma", "Beta", "alfa").sortedByPolishName { it })
        assertEquals(listOf("łódź", "Mleko"), listOf("Mleko", "łódź").sortedByPolishName { it })
    }

    @Test
    fun `items are sorted by the name given`() {
        data class Item(val id: Int, val name: String)

        assertEquals(
            listOf(2, 1),
            listOf(Item(1, "Żabka"), Item(2, "Zoo")).sortedByPolishName { it.name }.map { it.id },
        )
    }
}
