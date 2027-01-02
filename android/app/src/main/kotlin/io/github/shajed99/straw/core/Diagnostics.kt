package io.github.shajed99.straw.core

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.MethodChannel
import java.time.Instant

/** Private, bounded history. Never store exception messages or task URLs here. */
object Diagnostics {
    private var prefs: SharedPreferences? = null

    fun init(app: Application) {
        prefs = app.getSharedPreferences("straw_diagnostics", Context.MODE_PRIVATE)
        val previous = Thread.getDefaultUncaughtExceptionHandler() ?: return
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val frames = error.stackTrace.filter { it.className.startsWith("io.github.shajed99.straw.") }
                    .take(4).joinToString(" ") { "${it.className.substringAfterLast('.') }.${it.methodName}:${it.lineNumber}" }
                record("Android ${error.javaClass.simpleName} $frames", fatal = true)
            } finally {
                previous.uncaughtException(thread, error)
            }
        }
    }

    private fun history() = prefs?.getString("events", "").orEmpty()

    @Synchronized
    fun record(event: String, fatal: Boolean = false) {
        runCatching {
            val entry = "${Instant.now()} ${event.take(320)}"
            val value = (listOf(entry) + history().lines().filter(String::isNotBlank)).take(20)
            val editor = prefs?.edit()?.putString("events", value.joinToString("\n")) ?: return
            if (fatal) editor.commit() else editor.apply()
        }
    }

    /** Failed lookups and actions are not recorded while the user is [inPrivateTab] (SRS-BRW-06). */
    fun bind(context: Context, messenger: BinaryMessenger, inPrivateTab: () -> Boolean = { false }) =
        MethodChannel(messenger, "straw/diagnostics").apply {
            setMethodCallHandler { call, result ->
                try {
                    when (call.method) {
                        "record" -> (call.arguments as String).let {
                            if (!inPrivateTab() || !it.startsWith("Lookup ") && !it.startsWith("App ")) record(it)
                        }
                        "read" -> return@setMethodCallHandler result.success(history())
                        "clear" -> prefs?.edit()?.clear()?.apply()
                        "origin" -> return@setMethodCallHandler result.success(OfficialCopy.origin(context)?.name?.lowercase().orEmpty())
                        "share", "shareApp", "shareIdea" -> {
                            val title = when (call.method) {
                                "shareApp" -> "Share Straw"
                                "shareIdea" -> "Share your idea"
                                else -> "Share Straw report"
                            }
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, call.arguments as String)
                            context.startActivity(Intent.createChooser(send, title))
                        }
                        else -> return@setMethodCallHandler result.notImplemented()
                    }
                    result.success(null)
                } catch (e: Exception) {
                    result.error("diagnostics", "Could not complete this action.", null)
                }
            }
        }
}
