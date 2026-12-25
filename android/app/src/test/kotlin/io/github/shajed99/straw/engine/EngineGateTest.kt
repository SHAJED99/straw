package io.github.shajed99.straw.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Collections

/** SRS-ENG-05: a swap waits for running processes, and new ones wait for the swap. */
class EngineGateTest {

    @Test fun swapWaitsForRunningProcessAndHoldsNewOnes() = runBlocking {
        val gate = EngineGate()
        val log = Collections.synchronizedList(mutableListOf<String>())
        val release = CompletableDeferred<Unit>()
        val running = async { gate.use { log += "process 1 start"; release.await(); log += "process 1 end" } }
        delay(50)
        val swap = async { gate.exclusive { log += "swap" } }
        delay(50)
        val later = async { gate.use { log += "process 2" } }
        delay(50)
        assertEquals(listOf("process 1 start"), log.toList())
        release.complete(Unit)
        withTimeout(2000) { running.await(); swap.await(); later.await() }
        assertEquals(listOf("process 1 start", "process 1 end", "swap", "process 2"), log.toList())
    }

    @Test fun failedBlockStillReleasesTheGate() = runBlocking {
        val gate = EngineGate()
        runCatching { gate.use { error("boom") } }
        runCatching { gate.exclusive { error("boom") } }
        withTimeout(1000) { gate.exclusive { } }
        assertEquals(42, withTimeout(1000) { gate.use { 42 } })
    }
}
