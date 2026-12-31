package io.github.shajed99.straw.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.shajed99.straw.bridge.MediaKind
import io.github.shajed99.straw.data.ConfigStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OutputFolderTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = ctx.getSharedPreferences("test-folder", 0)

    @After fun clean() { prefs.edit().clear().commit() }

    /** The browser fixes the folder when the user confirms, so a later change in Settings moves nothing. */
    @Test fun aConfirmedFolderIgnoresSettings() {
        val config = ConfigStore(prefs)
        val targets = OutputTargetFactory(ctx, config)
        val other = "content://com.android.externalstorage.documents/tree/primary%3AElsewhere"
        config.config = config.config.copy(videoTreeUri = other, audioTreeUri = other)
        assertNull(targets.treeFor(MediaKind.VIDEO, FileNamer.STANDARD_FOLDER))
        assertNull(targets.treeFor(MediaKind.AUDIO, FileNamer.STANDARD_FOLDER))
        assertNull("files have no folder setting", targets.treeFor(MediaKind.FILE, null))
        assertEquals("without a folder the setting decides", other, targets.treeFor(MediaKind.VIDEO, null))
        assertThrows(SecurityException::class.java) { targets.treeFor(MediaKind.VIDEO, "content://gone/tree/x") }
    }
}
