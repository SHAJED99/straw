package io.github.shajed99.straw.storage

import io.github.shajed99.straw.bridge.TaskStatus
import io.github.shajed99.straw.bridge.media
import io.github.shajed99.straw.bridge.page
import io.github.shajed99.straw.pipeline.YtEntry
import io.github.shajed99.straw.pipeline.YtInfo
import org.junit.Assert.*
import org.junit.Test

class PendingCleanupTest {
    @Test fun preservesEveryResumableOrRetryableDirectory() {
        for (status in TaskStatus.entries) {
            assertEquals(status.name, status == TaskStatus.CANCELLED || status == TaskStatus.COMPLETED,
                PendingCleanup.disposable(status))
        }
        assertTrue(PendingCleanup.disposable(null))
    }

    @Test fun inaccessibleEntriesKeepTheirPositions() {
        val page = listOf(YtEntry(url = "file:///secret"), YtEntry(url = "https://example.org", availability = "private"),
            YtEntry(url = "https://example.org/watch")).page(50)
        assertEquals(listOf(51L, 52L, 53L), page.map { it.index })
        assertEquals(listOf("E07", "E02", null), page.map { it.unavailableCode })
    }

    @Test fun drmAndLiveItemsNeverOfferFormats() {
        for (source in listOf(YtInfo(hasDrm = true), YtInfo(liveStatus = "is_upcoming"))) {
            val result = source.media("https://example.org", "token", false)
            assertTrue(result.videoOptions.isEmpty() && result.audioOptions.isEmpty())
            assertNull(result.infoToken)
        }
    }
}
