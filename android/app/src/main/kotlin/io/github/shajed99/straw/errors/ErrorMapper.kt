package io.github.shajed99.straw.errors

import io.github.shajed99.straw.bridge.FlutterError
import io.github.shajed99.straw.core.RAW_ERROR_MAX_BYTES
import io.github.shajed99.straw.core.cutUtf8
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Maps engine output and exceptions to user-facing codes (SDD 7.7, table in 8.6). */
object ErrorMapper {

    private class Rule(val code: ErrorCode, val matches: (String) -> Boolean)

    private fun any(vararg words: String): (String) -> Boolean = { s -> words.any { it in s } }

    /** yt-dlp's words for a connection closed early: "3911 bytes read[, 90 more expected]", "Downloaded 10 bytes, expected 90 bytes". */
    private val incompleteRead = Regex("""\b\d+ bytes read\b|\bdownloaded \d+ bytes, expected \d+ bytes""")

    /** First matching rule wins. Input is lower-cased stderr without WARNING lines. */
    private val rules = listOf(
        Rule(ErrorCode.E03, any("drm protected", "drm-protected", "protected by drm", "has drm", "with drm", "is drm", "requires drm")),
        Rule(ErrorCode.E11, any("this live event will begin", "is live", "premieres in")),
        Rule(ErrorCode.E08, any("sign in to confirm your age", "age-restricted", "inappropriate for some users")),
        Rule(ErrorCode.E02) { s ->
            any("private video", "login required", "sign in to view", "members-only", "requires authentication",
                "only works when logged-in", "only works when logged in", "http error 401: unauthorized")(s) ||
                ("this content isn't available" in s && "login" in s)
        },
        Rule(ErrorCode.E04, any("not available in your country", "made this video available in your country", "geo restricted", "geo-restricted", "blocked it in your country")),
        Rule(ErrorCode.E09, any("http error 429", "too many requests", "confirm you're not a bot")),
        Rule(ErrorCode.E06, any("no space left on device", "errno 28")),
        Rule(ErrorCode.E05) { s ->
            ("unable to download webpage" in s &&
                any("getaddrinfo", "name or service not known", "network is unreachable")(s)) ||
                any("no address associated with hostname", "[errno 7]", "connection reset", "timed out")(s) ||
                any(
                    "connection aborted", "remote end closed connection", "content too short",
                    "record layer failure", "eof occurred in violation of protocol", "unexpected_eof_while_reading",
                )(s) ||
                incompleteRead.containsMatchIn(s)
        },
        Rule(ErrorCode.E07, any("video unavailable", "video is unavailable", "has been removed", "does not exist", "http error 404", "http error 410")),
        Rule(ErrorCode.E01, any("unsupported url", "no video formats found", "no media found")),
    )

    fun fromEngine(stderr: String, exitCode: Int? = null): StrawError {
        // youtubedl-android always points yt-dlp at a missing FFmpeg; those warnings mean nothing (8.5).
        val lines = stderr.lines().filterNot { it.trimStart().startsWith("WARNING:") }
        // Sites write "you’re" with a curly apostrophe.
        val text = lines.joinToString("\n").lowercase().replace('\u2019', '\'')
        val code = rules.firstOrNull { it.matches(text) }?.code ?: ErrorCode.E99
        val message = lines.lastOrNull { it.trimStart().startsWith("ERROR:") }?.trim()
            ?: lines.firstOrNull { it.isNotBlank() }?.trim()
            ?: "yt-dlp failed${exitCode?.let { " (exit $it)" } ?: ""}"
        return StrawError(code, message, stderr.cutUtf8(RAW_ERROR_MAX_BYTES))
    }

    /** The server refused the file itself; another copy of the video may still work. */
    fun isRefusal(e: StrawError): Boolean =
        e.code in setOf(ErrorCode.E99, ErrorCode.E07) && refusal.containsMatchIn(e.raw.orEmpty())

    private val refusal = Regex("""HTTP Error (403|404|410)\b""")

    fun fromThrowable(t: Throwable): StrawError {
        if (t is StrawError) return t
        val raw = t.stackTraceToString().cutUtf8(RAW_ERROR_MAX_BYTES)
        val chain = generateSequence(t) { it.cause }.take(8).toList()
        val code = when {
            chain.any { it is UnknownHostException || it is SocketTimeoutException || it is ConnectException } -> ErrorCode.E05
            chain.any { c -> c.message?.let { "ENOSPC" in it || "No space left" in it } == true } -> ErrorCode.E06
            else -> ErrorCode.E99
        }
        return StrawError(code, t.message ?: t.javaClass.simpleName, raw)
    }

    fun toFlutterError(e: StrawError): FlutterError =
        FlutterError(e.code.name, e.message, e.raw?.cutUtf8(RAW_ERROR_MAX_BYTES))
}
