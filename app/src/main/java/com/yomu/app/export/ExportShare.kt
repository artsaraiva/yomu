package com.yomu.app.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * Writes [bytes] as [fileName] in app cache, deleting any earlier export, and returns the share sheet for it, titled
 * [title]. Nothing is sent from here: the reader picks where the file goes.
 */
fun Context.exportShareIntent(fileName: String, mimeType: String, bytes: ByteArray, title: String): Intent {
    val file = nextExportFile(File(cacheDir, "exports"), fileName)
    file.writeBytes(bytes)
    val uri = FileProvider.getUriForFile(this, "$packageName.reports", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType(mimeType)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The chooser passes the read grant on only through ClipData.
    send.clipData = ClipData.newRawUri(null, uri)
    return Intent.createChooser(send, title)
}

/** Clears [dir] of earlier exports and returns [fileName] in it, so cache holds one export at a time. */
internal fun nextExportFile(dir: File, fileName: String): File {
    dir.mkdirs()
    dir.listFiles()?.forEach { it.delete() }
    return File(dir, fileName)
}
