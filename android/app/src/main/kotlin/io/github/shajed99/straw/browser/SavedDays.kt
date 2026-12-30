package io.github.shajed99.straw.browser

import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** Groups the history by day: Today, Yesterday, dates of the last week and Earlier. */
internal object SavedDays {
    private fun midnight(time: Long) = Calendar.getInstance().apply {
        timeInMillis = time
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    fun group(pages: List<SavedPage>, now: Long = System.currentTimeMillis()): List<Pair<String, List<SavedPage>>> {
        fun back(days: Int) = midnight(now).apply { add(Calendar.DAY_OF_YEAR, -days) }.timeInMillis
        val today = back(0)
        val yesterday = back(1)
        val week = back(6)
        return pages.groupBy { page ->
            val at = page.visitedAt
            when {
                at == null || at < week -> "Earlier"
                at >= today -> "Today"
                at >= yesterday -> "Yesterday"
                else -> DateFormat.getDateInstance(DateFormat.FULL).format(Date(at))
            }
        }.toList()
    }

    /** The hour of a visit, or its date when it stands under Earlier. */
    fun time(page: SavedPage, now: Long = System.currentTimeMillis()): String? {
        val at = page.visitedAt ?: return null
        val week = midnight(now).apply { add(Calendar.DAY_OF_YEAR, -6) }.timeInMillis
        return (if (at < week) DateFormat.getDateInstance(DateFormat.MEDIUM) else DateFormat.getTimeInstance(DateFormat.SHORT)).format(Date(at))
    }
}
