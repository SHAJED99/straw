package io.github.shajed99.straw.pipeline

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import io.github.shajed99.straw.errors.ErrorCode
import io.github.shajed99.straw.errors.ErrorMapper
import io.github.shajed99.straw.errors.StrawError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * Runs one yt-dlp process through youtubedl-android (SDD 7.5). Waits for the engine first, adds
 * the common options, the cache folder (as an option, D-10) and [extraArgs] (JsChallengeBridge).
 * Cancelling the caller kills the process. A non-zero exit becomes a StrawError via ErrorMapper.
 */
class YtDlpRunner(
    private val engineReady: Deferred<Unit>,
    private val cacheDir: File,
    private val extraArgs: () -> List<String> = { emptyList() },
) {
    private val ids = AtomicLong()
    private val processScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Returns stdout. [onLine] gets each output line as it arrives (progress). */
    suspend fun run(args: List<String>, timeoutMs: Long? = null, onLine: ((String) -> Unit)? = null): String {
        try {
            engineReady.await()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            throw StrawError(ErrorCode.E99, "The download engine failed to start", t.stackTraceToString())
        }
        val pid = "straw-${ids.incrementAndGet()}"
        val request = YoutubeDLRequest(emptyList<String>())
            .addCommands(YtDlpArgs.common + extraArgs() + args)
            .addOption("--cache-dir", cacheDir.absolutePath)
        // The blocking call runs outside the caller's scope: a timeout or cancel must kill the
        // process first, not wait for the thread stuck inside execute().
        val process = processScope.async {
            YoutubeDL.getInstance().execute(request, pid, false) { _, _, line -> onLine?.invoke(line) }
        }
        return try {
            (if (timeoutMs != null) withTimeout(timeoutMs) { process.await() } else process.await()).out
        } catch (e: TimeoutCancellationException) {
            YoutubeDL.getInstance().destroyProcessById(pid)
            throw StrawError(ErrorCode.E99, "yt-dlp did not answer within ${timeoutMs!! / 1000} s")
        } catch (e: CancellationException) {
            YoutubeDL.getInstance().destroyProcessById(pid)
            throw e
        } catch (e: YoutubeDLException) {
            throw ErrorMapper.fromEngine(e.message ?: "")
        }
    }
}
