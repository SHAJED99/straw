package io.github.shajed99.straw.browser

import java.util.Calendar
import org.junit.Assert.*
import org.junit.Test

class SavedDaysTest {
    private val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 30, 0, 20, 0) }.timeInMillis
    private fun page(minutesAgo: Long?) = SavedPage("https://site.example.org/$minutesAgo", null, minutesAgo?.let { now - it * 60_000 })

    @Test fun pagesAreGroupedByTheDayOfTheVisit() {
        val groups = SavedDays.group(listOf(page(5), page(30), page(60 * 24 + 30), page(60 * 24 * 10), page(null)), now)
        assertEquals(listOf("Today", "Yesterday"), groups.take(2).map { it.first })
        assertEquals("Earlier", groups.last().first)
        assertEquals(4, groups.size)
        assertEquals(2, groups.last().second.size)
        assertNull(SavedDays.time(page(null), now))
        assertNotEquals(SavedDays.time(page(5), now), SavedDays.time(page(60 * 24 * 10), now))
    }
}
