package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.bridge.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressParserTest {
    @Test fun fullLine() {
        assertEquals(
            PartProgress(1048576, 4194304, 524288, 6),
            ProgressParser.parse("[straw] 1048576/4194304/NA/524288.75/6"),
        )
    }

    @Test fun naValuesAndEstimate() {
        // Fragmented downloads have no exact total, only an estimate.
        assertEquals(PartProgress(2048, 900000, null, null), ProgressParser.parse("[straw] 2048/NA/900000.4/NA/NA"))
        assertEquals(PartProgress(10, null, null, null), ProgressParser.parse("[straw] 10/None/None/None/None"))
    }

    @Test fun otherLinesAreIgnored() {
        assertNull(ProgressParser.parse("[download] Destination: /data/v.mp4"))
        assertNull(ProgressParser.parse("[straw] NA/NA/NA/NA/NA"))
        assertNull(ProgressParser.parse("[straw] 1/2/3"))
    }

    private fun plan(vararg parts: PartSpec) = DownloadPlan(
        parts.toList(), Processing.None, "mp4", "video/mp4", MediaKind.VIDEO, emptyList(), null, false, "x",
    )

    @Test fun sumsPartsAndUsesEstimatesForSilentParts() {
        val v = PartSpec(PartRole.VIDEO, "299", "mp4", 1000)
        val a = PartSpec(PartRole.AUDIO, "140", "m4a", 200)
        val p = sumProgress(plan(v, a).parts, mapOf(PartRole.VIDEO to PartProgress(400, 1000, 100, 6)))
        assertEquals(400, p.downloadedBytes)
        assertEquals(1200L, p.totalBytes)      // audio has not reported yet: its estimate counts
        assertEquals(100L, p.speedBps)
        assertEquals(8L, p.etaSec)             // (1200 − 400) / 100
    }

    @Test fun totalUnknownWhenAPartHasNoSizeAtAll() {
        val v = PartSpec(PartRole.VIDEO, "1", "mp4", null)
        val a = PartSpec(PartRole.AUDIO, "2", "m4a", 200)
        val p = sumProgress(plan(v, a).parts, mapOf(PartRole.AUDIO to PartProgress(50, 200, 10, 15)))
        assertNull(p.totalBytes)
        assertNull(p.etaSec)
        assertEquals(50, p.downloadedBytes)
    }
}
