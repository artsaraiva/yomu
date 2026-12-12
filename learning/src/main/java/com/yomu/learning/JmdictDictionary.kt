package com.yomu.learning

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.yomu.core.learning.Dictionary
import com.yomu.core.learning.DictionaryCodec
import com.yomu.core.learning.DictionaryEntry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The JMdict dictionary bundled with the app (ADR-0028), read-only. Nothing is opened until the first
 * [lookup], which copies the database out of the APK once per release and opens it on [dispatcher].
 */
class JmdictDictionary internal constructor(
    private val databaseFile: () -> File,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : Dictionary {
    constructor(context: Context) : this({
        val assets = context.applicationContext.assets
        BundledDatabase(File(context.noBackupFilesDir, "jmdict"), "jmdict-${BuildConfig.JMDICT_RELEASE}.db") { assets.open(ASSET) }.file()
    })

    private val mutex = Mutex()
    private var opened: Opened? = null

    override suspend fun lookup(form: String): List<DictionaryEntry> = withContext(dispatcher) {
        val (database, tags) = open()
        database.rawQuery(LOOKUP, arrayOf(form)).use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    add(
                        DictionaryEntry(
                            id = rows.getLong(0),
                            kanji = DictionaryCodec.decodeForms(rows.getString(2)),
                            readings = DictionaryCodec.decodeForms(rows.getString(3)),
                            common = rows.getInt(1) == 1,
                            senses = DictionaryCodec.decodeSenses(rows.getString(4), tags)
                        )
                    )
                }
            }
        }
    }

    private suspend fun open(): Opened = mutex.withLock {
        opened ?: run {
            val database = SQLiteDatabase.openDatabase(
                databaseFile().path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            )
            val tags = database.rawQuery("SELECT code, description FROM tag", null).use { rows ->
                buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getString(1)) }
            }
            Opened(database, tags).also { opened = it }
        }
    }

    private data class Opened(val database: SQLiteDatabase, val tags: Map<String, String>)

    private companion object {
        const val ASSET = "jmdict.db"
        // The form table's primary key starts with its text, so this is an index search, never a scan.
        const val LOOKUP = "SELECT e.id, e.common, e.kanji, e.kana, e.senses FROM form f JOIN entry e ON e.id = f.entry " +
            "WHERE f.text = ? ORDER BY e.common DESC, e.id"
    }
}
