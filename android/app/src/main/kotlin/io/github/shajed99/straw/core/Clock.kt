package io.github.shajed99.straw.core

/** Time source, replaced by a fake in tests. */
fun interface Clock {
    fun nowMs(): Long

    companion object {
        val SYSTEM = Clock { System.currentTimeMillis() }
    }
}
