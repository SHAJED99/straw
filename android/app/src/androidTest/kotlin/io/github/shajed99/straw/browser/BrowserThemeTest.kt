package io.github.shajed99.straw.browser

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.ViewGroup
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.MethodChannel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** SRS-UI-01. Builds the browser window without showing it. */
@RunWith(AndroidJUnit4::class)
class BrowserThemeTest {
    private val runner = InstrumentationRegistry.getInstrumentation()

    private class Host(base: Context) : Activity() {
        init { attachBaseContext(base) }
        override fun getSystemService(name: String): Any? = baseContext.getSystemService(name)
    }

    private fun assertTheme(dialog: Dialog, dark: Boolean, background: Boolean) {
        val value = TypedValue()
        assertTrue(dialog.context.theme.resolveAttribute(android.R.attr.isLightTheme, value, true))
        assertEquals(dark, value.data == 0)
        if (!background) return
        val root = dialog.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        assertEquals(dark, Color.luminance((root.background as ColorDrawable).color) < .5f)
        val window = dialog.window!!
        assertEquals(!dark, WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars)
    }

    @Test fun browserFollowsAThemeChangeBothWays() = runner.runOnMainSync {
        for (first in listOf(false, true)) {
            var dark = first
            val browser = StrawBrowser(Host(runner.targetContext), { dark })
            assertTheme(browser, first, true)
            dark = !first
            browser.restyle()
            assertTheme(browser, !first, true)
            dark = first
            browser.restyle()
            assertTheme(browser, first, true)
            browser.dispose()
        }
    }

    @Test fun saveSheetUsesTheBrowserTheme() = runner.runOnMainSync {
        val quiet = object : BinaryMessenger {
            override fun send(channel: String, message: java.nio.ByteBuffer?) = Unit
            override fun send(channel: String, message: java.nio.ByteBuffer?, callback: BinaryMessenger.BinaryReply?) = Unit
            override fun setMessageHandler(channel: String, handler: BinaryMessenger.BinaryMessageHandler?) = Unit
        }
        for (dark in listOf(false, true)) {
            val host = Host(runner.targetContext)
            // Capture is blocked for a private tab unless the user allows it.
            for (block in listOf(true, false)) {
                val sheet = BrowserSheet(host, BrowserColors(host, dark), MethodChannel(quiet, "test"), true, block, "", {}, {}, {})
                assertTheme(sheet, dark, false)
                val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
                assertEquals(block, sheet.window!!.attributes.flags and secure != 0)
            }
        }
    }
}
