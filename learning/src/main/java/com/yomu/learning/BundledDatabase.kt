package com.yomu.learning

import java.io.File
import java.io.InputStream

/**
 * A database shipped as an asset, copied out to [directory] as [name] because SQLite opens only real files.
 * Each release gets its own [name], so the copy of an older one is deleted rather than reused.
 */
internal class BundledDatabase(private val directory: File, private val name: String, private val open: () -> InputStream) {
    /** The copy, made from the asset first if it isn't there yet. Blocks while copying; call it off the main thread. */
    fun file(): File {
        val target = File(directory, name)
        if (target.exists()) return target
        directory.mkdirs()
        directory.listFiles().orEmpty().forEach { it.delete() }
        val partial = File(directory, "$name.part")
        open().use { input -> partial.outputStream().use { input.copyTo(it) } }
        check(partial.renameTo(target)) { "Could not move $partial to $target" }
        return target
    }
}
