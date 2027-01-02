package io.github.shajed99.straw.core

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import io.github.shajed99.straw.BuildConfig
import java.security.MessageDigest

/**
 * Tells whether the Straw project signed this copy (SRS-ABT-04). Nobody else can make that
 * signature, but a changed copy can leave this check out, so the download page explains it too.
 */
object OfficialCopy {
    /** The public SHA-256 fingerprint of the release certificate, also on the download page. */
    const val FINGERPRINT = "5bd0e642fafe37b1dfccfe12e5ec57ddabc4e11d2235fa64dedef149f5871802"
    const val PAGE = "https://shajed99.github.io/straw/"

    enum class Origin { OFFICIAL, TEST, OTHER }

    private var known: Origin? = null

    /** Null when Android does not tell; that is no reason for a warning. */
    fun origin(context: Context): Origin? =
        known ?: runCatching { judge(signers(context), BuildConfig.DEBUG) }.getOrNull().also { known = it }

    internal fun judge(signers: List<ByteArray>, debug: Boolean): Origin? = when {
        signers.isEmpty() -> null
        signers.size == 1 && sha256(signers[0]) == FINGERPRINT -> Origin.OFFICIAL
        debug -> Origin.TEST
        else -> Origin.OTHER
    }

    private fun signers(context: Context): List<ByteArray> {
        val manager = context.packageManager
        val found: Array<Signature>? = if (Build.VERSION.SDK_INT >= 28) {
            manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION", "PackageManagerGetSignatures")
            manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
        }
        return found.orEmpty().map { it.toByteArray() }
    }

    internal fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
