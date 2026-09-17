package de.ble1st.galerie.data

/** Zeitleisten-Sortierung: Aufnahmedatum statt Hinzufügedatum, damit kopierte oder
 * wiederhergestellte Fotos an ihrem tatsächlichen Aufnahmezeitpunkt einsortiert werden. */
object MediaSorting {

    fun timestampMillis(dateTakenMillis: Long?, dateAddedSeconds: Long): Long =
        dateTakenMillis?.takeIf { it > 0 } ?: (dateAddedSeconds * 1000)

    fun <T> newestFirst(
        items: List<T>,
        dateTakenMillis: (T) -> Long?,
        dateAddedSeconds: (T) -> Long,
        id: (T) -> Long,
    ): List<T> = items.sortedWith(
        compareByDescending<T> { timestampMillis(dateTakenMillis(it), dateAddedSeconds(it)) }
            .thenByDescending { id(it) },
    )

    fun newestFirst(items: List<MediaItem>): List<MediaItem> =
        newestFirst(items, { it.dateTakenMillis }, { it.dateAddedSeconds }, { it.id })
}
