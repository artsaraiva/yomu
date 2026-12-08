package com.yomu.core

import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

fun <T> Flow<T>.handleErrors(onError: (Throwable) -> Unit): Flow<T> {
    return this.catch { e ->
        onError(e)
    }
}

/**
 * A byte count as Yomu shows it (#631): gigabytes to one decimal, megabytes and kilobytes whole, and bytes as they are.
 * A count that rounds up to the next unit is written in that unit, so it reads "1.0 GB", never "1024 MB".
 */
fun Long.toFileSizeString(): String {
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        this >= gb - mb / 2 -> String.format(Locale.US, "%.1f GB", this / gb)
        this >= mb - kb / 2 -> String.format(Locale.US, "%.0f MB", this / mb)
        this >= kb -> String.format(Locale.US, "%.0f KB", this / kb)
        else -> "$this B"
    }
}
