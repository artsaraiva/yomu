package com.yomu.app.service

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * Downloads one model file so a pause, a lost connection, a failure or an app restart costs only the bytes still to come
 * (#664). Bytes go to the file's [partialOf] file, which takes the final name only once its SHA-256 matches, so nothing
 * counts a partial file as finished. A later fetch asks for the rest with a Range, and with If-Range naming the
 * validator the first response gave, kept in [validatorOf], so a file changed on the server comes whole instead of
 * spliced. The checksum stays the final guard. Nothing here deletes a file on cancellation.
 */
internal class ResumableDownload(
    private val client: OkHttpClient,
    private val checksumOf: (File) -> String = ::sha256,
    /** Hears each resumed request and how the server answered it. */
    private val log: (String) -> Unit = {}
) {
    private enum class Outcome { Written, RangeNotSatisfiable, Failed }

    /**
     * Fetches [url] into [file], resuming its partial file, and returns whether [file] is now complete and matches
     * [checksum] (an empty one is not checked). [onDisk] hears the bytes of this file on disk, first those a partial
     * already holds. A finished file is checked before it is trusted; a mismatch deletes it, and the partial with it.
     * A failed request keeps the partial; an IOException is rethrown, the partial kept.
     */
    suspend fun fetch(url: String, file: File, checksum: String, onDisk: suspend (Long) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            if (file.exists()) {
                if (matches(file, checksum)) {
                    validatorOf(file).delete()
                    onDisk(file.length())
                    return@withContext true
                }
                file.delete()
            }
            val partial = partialOf(file)
            if (!partial.exists()) validatorOf(file).delete()
            onDisk(partial.length())
            when (request(url, file, onDisk)) {
                Outcome.Written -> finish(file, checksum)
                Outcome.Failed -> false
                // The partial may be the whole file already; if it isn't, it can only be started over.
                Outcome.RangeNotSatisfiable -> finish(file, checksum) ||
                    request(url, file, onDisk) == Outcome.Written && finish(file, checksum)
            }
        }

    /** Renames a partial that matches [checksum] to [file]; deletes one that doesn't. */
    private fun finish(file: File, checksum: String): Boolean {
        val partial = partialOf(file)
        // No cancellation check between the checksum and the rename: a verified file is kept whatever comes after it.
        if (!partial.exists() || !matches(partial, checksum) || !synced(partial) || !partial.renameTo(file)) {
            leftovers(file).forEach(File::delete)
            return false
        }
        validatorOf(file).delete()
        return true
    }

    /** Flushes [partial] to disk before a rename makes it the finished file, or a power cut could leave it short. */
    private fun synced(partial: File): Boolean {
        FileOutputStream(partial, true).use { it.fd.sync() }
        return true
    }

    private fun matches(file: File, checksum: String): Boolean = checksum.isEmpty() || checksumOf(file) == checksum

    private suspend fun request(url: String, file: File, onDisk: suspend (Long) -> Unit): Outcome =
        withContext(Dispatchers.IO) {
            val partial = partialOf(file)
            val validator = validatorOf(file)
            val offset = partial.length()
            val request = Request.Builder().url(url).apply {
                if (offset > 0) {
                    header("Range", "bytes=$offset-")
                    val saved = runCatching { validator.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
                    // A validator no header can carry would fail every retry; without it the checksum still guards.
                    if (saved != null && runCatching { header("If-Range", saved) }.isFailure) validator.delete()
                }
            }.build()
            val call = client.newCall(request)
            // execute() and read() block past cancellation; cancelling the call unblocks them instead of the read timeout.
            // Undispatched, so its finally is in place even if the job is cancelled before IO would have run it.
            val cancelOnCancel = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                call.execute().use { response ->
                    if (offset > 0) log("${file.name}: Range bytes=$offset- answered ${response.code}")
                    val append = when (response.code) {
                        HTTP_OK -> false
                        HTTP_PARTIAL -> response.header("Content-Range")?.startsWith("bytes $offset-") == true
                        HTTP_RANGE_NOT_SATISFIABLE -> if (offset > 0) return@withContext Outcome.RangeNotSatisfiable else null
                        else -> null
                    }
                    if (append == null) return@withContext Outcome.Failed
                    if (response.code == HTTP_PARTIAL && !append) {
                        // Bytes from somewhere other than the partial's end: the next try starts over.
                        leftovers(file).forEach(File::delete)
                        return@withContext Outcome.Failed
                    }
                    if (!append) {
                        // A whole file, either first or because If-Range no longer matched: it replaces the partial.
                        // The old validator goes and the partial empties before the new one is written, so a kill in
                        // between never pairs old bytes with the new file's validator.
                        validator.delete()
                        FileOutputStream(partial).close()
                        validatorFrom(response)?.let(validator::writeText)
                    }
                    write(response, partial, append, if (append) offset else 0L, onDisk)
                }
            } catch (e: IOException) {
                // A read the cancel broke ends as the cancellation it is, not as a failed download.
                ensureActive()
                throw e
            } finally {
                cancelOnCancel.cancel()
            }
            Outcome.Written
        }

    private suspend fun write(response: Response, partial: File, append: Boolean, start: Long, onDisk: suspend (Long) -> Unit) =
        withContext(Dispatchers.IO) {
            response.body?.byteStream()?.use { input ->
                FileOutputStream(partial, append).use { output ->
                    if (!append) onDisk(0L)
                    var written = start
                    val buffer = ByteArray(BUFFER_BYTES)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        ensureActive()
                        output.write(buffer, 0, bytesRead)
                        written += bytesRead
                        onDisk(written)
                    }
                }
            }
        }

    companion object {
        private const val HTTP_OK = 200
        private const val HTTP_PARTIAL = 206
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
        private const val BUFFER_BYTES = 8192

        /** Where [file]'s bytes go until they pass the checksum. */
        fun partialOf(file: File): File = File(file.path + ".part")

        /** The ETag or Last-Modified of the response [partialOf] began from, which a resume sends as If-Range. */
        fun validatorOf(file: File): File = File(file.path + ".part.validator")

        /** What an unfinished download of [file] leaves on disk. */
        fun leftovers(file: File): List<File> = listOf(partialOf(file), validatorOf(file))

        /** The bytes of [file] on disk: the whole file once finished, otherwise what its partial holds. */
        fun bytesOnDisk(file: File): Long = if (file.exists()) file.length() else partialOf(file).length()

        /** A strong ETag, else Last-Modified: If-Range takes no weak ETag. */
        private fun validatorFrom(response: Response): String? =
            response.header("ETag")?.takeUnless { it.startsWith("W/") } ?: response.header("Last-Modified")

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(BUFFER_BYTES)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
