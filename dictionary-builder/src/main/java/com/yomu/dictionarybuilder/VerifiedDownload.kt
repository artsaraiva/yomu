package com.yomu.dictionarybuilder

import java.io.File
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest

/** Fetches a file and keeps it only when its SHA-256 matches the pinned one, so a changed release fails the build. */
class VerifiedDownload(private val open: (String) -> InputStream = { URI(it).toURL().openStream() }) {
    /**
     * Makes [target] hold the file at [url] whose SHA-256 is [sha256] (lowercase hex). A file already at [target]
     * with that checksum is kept without fetching. Throws [IllegalStateException] naming the checksum it got when
     * the download doesn't match, leaving nothing at [target].
     */
    fun fetch(url: String, sha256: String, target: File) {
        if (target.exists() && sha256(target) == sha256) return
        val partial = File(target.parentFile, "${target.name}.part")
        partial.parentFile?.mkdirs()
        open(url).use { input -> partial.outputStream().use { input.copyTo(it) } }
        val actual = sha256(partial)
        if (actual != sha256) {
            partial.delete()
            target.delete()
            error("$url has SHA-256 $actual, but $sha256 is pinned")
        }
        check(partial.renameTo(target) || (target.delete() && partial.renameTo(target))) { "Could not move $partial to $target" }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val BUFFER = 64 * 1024
    }
}
