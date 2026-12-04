package com.yomu.app.overlay

import android.graphics.Paint

/** Breaks [text] at spaces into lines no wider than [maxWidth] as [paint] measures them; a word wider than that keeps a line to itself. */
internal fun wrapText(text: String, maxWidth: Float, paint: Paint): List<String> {
    val words = text.split(" ")
    val lines = mutableListOf<String>()
    var currentLine = StringBuilder()

    for (word in words) {
        val testLine = if (currentLine.isEmpty()) word else "$currentLine $word"
        if (paint.measureText(testLine) <= maxWidth) {
            currentLine.append(if (currentLine.isEmpty()) "" else " ").append(word)
        } else {
            if (currentLine.isNotEmpty()) lines.add(currentLine.toString())
            currentLine = StringBuilder(word)
        }
    }
    if (currentLine.isNotEmpty()) lines.add(currentLine.toString())
    return lines
}
