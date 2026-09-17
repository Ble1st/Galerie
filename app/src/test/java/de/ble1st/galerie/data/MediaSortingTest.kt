package de.ble1st.galerie.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaSortingTest {

    private data class Entry(val id: Long, val takenMillis: Long?, val addedSeconds: Long)

    private fun sort(vararg entries: Entry) =
        MediaSorting.newestFirst(entries.toList(), { it.takenMillis }, { it.addedSeconds }, { it.id }).map { it.id }

    @Test
    fun `Aufnahmedatum hat Vorrang vor Hinzufuegedatum`() {
        // Foto 1 wurde früher aufgenommen, aber später kopiert (neueres DATE_ADDED).
        val result = sort(
            Entry(id = 1, takenMillis = 1_000_000L, addedSeconds = 9_000),
            Entry(id = 2, takenMillis = 5_000_000L, addedSeconds = 2_000),
        )
        assertEquals(listOf(2L, 1L), result)
    }

    @Test
    fun `ohne Aufnahmedatum wird das Hinzufuegedatum in Millisekunden verwendet`() {
        val result = sort(
            Entry(id = 1, takenMillis = null, addedSeconds = 3_000),
            Entry(id = 2, takenMillis = 2_000_000L, addedSeconds = 1),
        )
        assertEquals(listOf(1L, 2L), result)
    }

    @Test
    fun `Aufnahmedatum null oder kleiner gleich null gilt als fehlend`() {
        assertEquals(4_000L, MediaSorting.timestampMillis(0L, 4))
        assertEquals(4_000L, MediaSorting.timestampMillis(-5L, 4))
        assertEquals(4_000L, MediaSorting.timestampMillis(null, 4))
        assertEquals(123L, MediaSorting.timestampMillis(123L, 4))
    }

    @Test
    fun `gleicher Zeitpunkt wird stabil nach absteigender ID sortiert`() {
        val result = sort(
            Entry(id = 5, takenMillis = 1_000L, addedSeconds = 0),
            Entry(id = 9, takenMillis = 1_000L, addedSeconds = 0),
            Entry(id = 7, takenMillis = 1_000L, addedSeconds = 0),
        )
        assertEquals(listOf(9L, 7L, 5L), result)
    }
}
