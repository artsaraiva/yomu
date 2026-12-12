package com.yomu.dictionarybuilder

import java.io.File
import kotlin.system.exitProcess

/**
 * The build's entry point, run by :learning's tasks:
 * `download <url> <sha256> <target>` fetches and checks a release; `convert <source> <database>` writes the database.
 */
fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "download" if args.size == 4 -> VerifiedDownload().fetch(args[1], args[2], File(args[3]))
        "convert" if args.size == 3 -> JmdictConverter.convert(File(args[1]), File(args[2]))
        else -> {
            System.err.println("Usage: download <url> <sha256> <target> | convert <source> <database>")
            exitProcess(2)
        }
    }
}
