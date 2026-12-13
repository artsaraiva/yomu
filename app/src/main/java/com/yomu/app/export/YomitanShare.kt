package com.yomu.app.export

import android.content.Context
import android.content.Intent
import com.yomu.app.R
import com.yomu.app.db.entities.SavedWordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private val ZIP_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

/**
 * The share sheet for the saved [words] as a Yomitan dictionary zip (#718), named for [exportedAt] and written off the
 * main thread. Nothing is sent from here: the reader picks where the zip goes, such as a computer with Yomitan.
 */
internal suspend fun Context.yomitanShareIntent(words: List<SavedWordEntity>, exportedAt: ZonedDateTime): Intent =
    withContext(Dispatchers.IO) {
        val title = getString(R.string.settings_export_yomitan)
        exportShareIntent(yomitanZipName(exportedAt), "application/zip", yomitanZip(words, exportedAt), title)
    }

/** The zip's file name, with [exportedAt] in it, so an app still holding an earlier export's link never gets this one. */
internal fun yomitanZipName(exportedAt: ZonedDateTime): String = "yomu-saved-words-yomitan-${exportedAt.format(ZIP_TIME)}.zip"

/** The Yomitan dictionary of [words] as zip bytes: its index and its one term bank, nothing else. */
internal fun yomitanZip(words: List<SavedWordEntity>, exportedAt: ZonedDateTime): ByteArray {
    val bytes = ByteArrayOutputStream()
    ZipOutputStream(bytes).use { out ->
        yomitanDictionaryFiles(words, exportedAt).forEach { (name, content) ->
            out.putNextEntry(ZipEntry(name))
            out.write(content)
            out.closeEntry()
        }
    }
    return bytes.toByteArray()
}
