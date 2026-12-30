package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.bridge.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpaceCheckerTest {
    private fun plan(estimate: Long?) = DownloadPlan(
        listOf(PartSpec(PartRole.SINGLE, "18", "mp4", estimate)), Processing.None, "mp4", "video/mp4",
        MediaKind.VIDEO, emptyList(), estimate, false, "x",
    )

    @Test fun needsTwicePlusTenPercent() {
        assertNull(SpaceChecker.shortfall(plan(1000), 0, 2100, null))
        assertEquals(1L, SpaceChecker.shortfall(plan(1000), 0, 2099, null))
    }

    @Test fun soundFromAVideoNeedsRoomForTheVideo() {
        val sound = plan(100).copy(parts = listOf(PartSpec(PartRole.SINGLE, "18", "mp4", 1000)))
        assertNull(SpaceChecker.shortfall(sound, 0, 1110, null))
        assertEquals(1L, SpaceChecker.shortfall(sound, 0, 1109, null))
    }

    @Test fun aFinishedFileOnlyNeedsRoomForItsCopy() {
        assertNull(SpaceChecker.copyShortfall(1000, 1100))
        assertEquals(1L, SpaceChecker.copyShortfall(1000, 1099))
    }

    @Test fun filesAlreadyDownloadedCount() {
        assertNull(SpaceChecker.shortfall(plan(1000), 800, 1300, null))
    }

    @Test fun unknownEstimatePasses() {
        assertNull(SpaceChecker.shortfall(plan(null), 0, 0, 0))
    }

    @Test fun otherVolumeNeedsRoomForTheCopy() {
        assertEquals(100L, SpaceChecker.shortfall(plan(1000), 0, 10_000, 1000))
    }
}
