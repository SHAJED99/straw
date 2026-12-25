package io.github.shajed99.straw.update

import java.io.File
import java.security.MessageDigest

/** SHA-256 of a file as lower-case hex, read in 64 KB blocks (SDD 7.8). */
object Sha256 {
    fun ofFile(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
