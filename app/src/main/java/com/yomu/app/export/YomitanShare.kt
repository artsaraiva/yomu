package com.yomu.app.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.yomu.app.db.entities.SavedWordEntity
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val ZIP_PREFIX = "yomu-saved-words-yomitan-"
private val ZIP_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

/**
 * Writes the saved [words] as a Yomitan dictionary zip in app cache and returns the share sheet for it (#718). Nothing
 * is sent from here: the reader picks where the zip goes, such as a computer with Yomitan.
 */
fun Context.yomitanShareIntent(words: List<SavedWordEntity>, exportedAt: ZonedDateTime): Intent {
    val zip = writeYomitanZip(words, exportedAt, File(cacheDir, "exports"))
    // The app's one FileProvider; its paths file lists the exports folder beside the reports one.
    val uri = FileProvider.getUriForFile(this, "$packageName.reports", zip)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/zip")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The chooser passes the read grant on only through ClipData.
    send.clipData = ClipData.newRawUri(null, uri)
    return Intent.createChooser(send, "Export for Yomitan")
}

/**
 * Writes the Yomitan dictionary of [words] as a zip in [dir], named for [exportedAt], and returns it. An earlier
 * Yomitan zip in [dir] is deleted first, so the cache keeps one; other files there are left alone.
 */
internal fun writeYomitanZip(words: List<SavedWordEntity>, exportedAt: ZonedDateTime, dir: File): File {
    dir.mkdirs()
    dir.listFiles { file -> file.name.startsWith(ZIP_PREFIX) }?.forEach { it.delete() }
    val zip = File(dir, "$ZIP_PREFIX${exportedAt.format(ZIP_TIME)}.zip")
    ZipOutputStream(zip.outputStream()).use { out ->
        yomitanDictionaryFiles(words, exportedAt).forEach { (name, bytes) ->
            out.putNextEntry(ZipEntry(name))
            out.write(bytes)
            out.closeEntry()
        }
    }
    return zip
}
