package com.locusable.ginkgo.shelf

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import com.locusable.ginkgo.settings.ShelfSources
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

internal data class BookOwner(val source: String, val account: String) {
    companion object {
        val local = BookOwner("local", "")
        fun weRead(account: String) = BookOwner("weread", account)
    }
}

internal data class CalendarBook(val id: String, val title: String?, val path: String?, val visible: Boolean = true, val size: Long? = null)
internal data class CalendarDay(val books: List<Pair<BookOwner, CalendarBook>>, val recordedCount: Int)
internal data class LegacyOpen(val book: CalendarBook, val epochDay: Long)

/** Only day sets are opens. Last-opened times and orphaned title keys are not opens. */
internal fun legacyCalendarOpens(stored: Map<String, *>, local: Boolean): Sequence<LegacyOpen> = sequence {
    for ((key, value) in stored) {
        if (!key.startsWith("read-day:")) continue
        val day = key.removePrefix("read-day:").toLongOrNull() ?: continue
        for (id in (value as? Set<*>).orEmpty().filterIsInstance<String>()) {
            val path = if (local) stored["book-path:$id"] as? String else null
            yield(LegacyOpen(CalendarBook(id, stored["read-title:$day:$id"] as? String, path, visible = false), day))
        }
    }
}.sortedBy { it.epochDay }

internal fun migratedLocalOpenTime(day: Long, pathTime: Long?, unique: Boolean, zone: ZoneId): Long {
    if (unique && pathTime != null && Instant.ofEpochMilli(pathTime).atZone(zone).toLocalDate().toEpochDay() == day) return pathTime
    return try { LocalDate.ofEpochDay(day).atStartOfDay(zone).toInstant().toEpochMilli() }
    catch (_: java.time.DateTimeException) { 0L } catch (_: ArithmeticException) { 0L }
}

internal class CalendarDatabase(
    private val context: Context,
    databaseName: String = "reading-calendar.db",
) : SQLiteOpenHelper(context, databaseName, null, 3) {
    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE book (book_key INTEGER PRIMARY KEY, source TEXT NOT NULL, account TEXT NOT NULL,
            book_id TEXT NOT NULL, title TEXT, path TEXT, visible INTEGER NOT NULL DEFAULT 0,
            UNIQUE(source,account,book_id))""")
        db.execSQL("""CREATE TABLE daily_open (book_key INTEGER NOT NULL REFERENCES book(book_key) ON DELETE CASCADE,
            day INTEGER NOT NULL, title TEXT, PRIMARY KEY(book_key,day))""")
        db.execSQL("CREATE INDEX opens_by_day ON daily_open(day,book_key)")
        val local = context.getSharedPreferences("folder_open_times", Context.MODE_PRIVATE).all
        val online = context.getSharedPreferences("weread_open_times", Context.MODE_PRIVATE).all
        // SQLiteOpenHelper wraps creation, migration and the version bump in a single transaction.
        fun migrate(owner: BookOwner, stored: Map<String, *>) {
            for ((book, day) in legacyCalendarOpens(stored, owner == BookOwner.local)) writeOpen(db, owner, book, day)
        }
        migrate(BookOwner.local, local)
        (online["account"] as? String)?.takeIf { it.isNotEmpty() }?.let { migrate(BookOwner.weRead(it), online) }
        addLocalRecency(db)
        addLegacyRecencyImport(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        check(oldVersion in 1..2 && newVersion == 3)
        if (oldVersion == 1) addLocalRecency(db)
        addLegacyRecencyImport(db)
    }

    private fun addLegacyRecencyImport(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE local_recency_import(path TEXT PRIMARY KEY NOT NULL, opened_at INTEGER NOT NULL)")
        val legacy = context.getSharedPreferences("folder_open_times", Context.MODE_PRIVATE).all
        val claimed = legacyCalendarOpens(legacy, local = true).mapNotNull { it.book.path }.toHashSet()
        db.rawQuery("SELECT path FROM book WHERE source='local' AND account='' AND path IS NOT NULL", null).use { rows ->
            while (rows.moveToNext()) claimed += rows.getString(0)
        }
        for ((path, at) in legacy) {
            if (at is Long && at > 0 && path.startsWith('/') && path !in claimed) {
                db.execSQL("INSERT INTO local_recency_import VALUES(?,?)", arrayOf(path, at))
            }
        }
    }

    private fun addLocalRecency(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE book ADD COLUMN last_local_open INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE book ADD COLUMN byte_size INTEGER")
        val recent = context.getSharedPreferences("folder_recency", Context.MODE_PRIVATE)
        val times = (if (recent.contains("initialized")) recent else context.getSharedPreferences("folder_open_times", Context.MODE_PRIVATE)).all
        val zone = ZoneId.systemDefault()
        val rows = db.rawQuery("""SELECT book_key,path,(SELECT MAX(day) FROM daily_open d WHERE d.book_key=b.book_key)
            FROM book b WHERE source='local' AND account=''""", null).use { c ->
            buildList { while (c.moveToNext()) if (!c.isNull(2)) add(Triple(c.getLong(0), c.getString(1), c.getLong(2))) }
        }
        val owners = rows.groupingBy { it.second to it.third }.eachCount()
        for ((key, path, day) in rows) {
            // A shared path cannot establish the order of two identities opened on the same day.
            val at = migratedLocalOpenTime(day, times[path] as? Long, owners[path to day] == 1, zone)
            db.execSQL("UPDATE book SET last_local_open=? WHERE book_key=?", arrayOf(at, key))
        }
    }

    fun localOpens(): List<LocalOpen> = readableDatabase.rawQuery("""SELECT book_id,title,path,visible,last_local_open,byte_size
        FROM book WHERE source='local' AND account='' ORDER BY book_key""", null).use { c ->
        buildList {
            while (c.moveToNext()) {
                val size = if (c.isNull(5)) null else c.getLong(5)
                add(LocalOpen(CalendarBook(c.getString(0), c.getString(1), c.getString(2), c.getInt(3) != 0, size), c.getLong(4)))
            }
        }
    }

    fun localReadingRecords() = LocalReadingRecords(localOpens(), readableDatabase.rawQuery(
        "SELECT path,opened_at FROM local_recency_import", null,
    ).use { rows -> buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getLong(1)) } })

    fun reconcileLocal(expected: LocalReadingRecords, adopted: LegacyRecencyAdoption, changed: List<CalendarBook>): Boolean {
        // An open recorded while the files were being checked must take precedence over that scan.
        if (expected != localReadingRecords()) return false
        if (adopted.processed.isEmpty() && changed.isEmpty()) return true
        writableDatabase.transaction {
            for ((book, at) in adopted.opens) execSQL("""INSERT OR IGNORE INTO book
                (source,account,book_id,title,path,visible,last_local_open,byte_size) VALUES('local','',?,?,?,?,?,?)""",
                arrayOf<Any?>(book.id, book.title, book.path, if (book.visible) 1 else 0, at, book.size))
            writeChangedBooks(this, BookOwner.local, changed)
            for (path in adopted.processed) delete("local_recency_import", "path=?", arrayOf(path))
        }
        return true
    }

    private fun writeOpen(db: SQLiteDatabase, owner: BookOwner, book: CalendarBook, day: Long) {
        val (source, account) = owner
        db.execSQL("INSERT OR IGNORE INTO book(source,account,book_id) VALUES (?,?,?)", arrayOf(source, account, book.id))
        db.execSQL("UPDATE book SET title=COALESCE(?,title),path=COALESCE(?,path),visible=? WHERE source=? AND account=? AND book_id=?",
            arrayOf<Any?>(book.title, book.path, if (book.visible) 1 else 0, source, account, book.id))
        db.execSQL("INSERT OR REPLACE INTO daily_open(book_key,day,title) SELECT book_key,?,? FROM book WHERE source=? AND account=? AND book_id=?",
            arrayOf<Any?>(day, book.title, source, account, book.id))
    }

    fun record(owner: BookOwner, book: CalendarBook, day: Long, at: Long) = writableDatabase.transaction {
        writeOpen(this, owner, book, day)
        if (owner == BookOwner.local) {
            execSQL("UPDATE book SET last_local_open=?,byte_size=COALESCE(?,byte_size) WHERE source=? AND account=? AND book_id=?",
                arrayOf<Any?>(at, book.size, owner.source, owner.account, book.id))
            book.path?.let { delete("local_recency_import", "path=?", arrayOf(it)) }
        }
    }

    /** Include invisible identities: a book that returns to the shelf restores its old dates. */
    fun books(owner: BookOwner, firstDay: Long): List<CalendarBook> = readableDatabase.rawQuery("""
        SELECT book_id,title,path,visible FROM book b WHERE source=? AND account=? AND EXISTS
        (SELECT 1 FROM daily_open d WHERE d.book_key=b.book_key AND day>=?)""", arrayOf(owner.source, owner.account, firstDay.toString())).use { rows ->
        buildList { while (rows.moveToNext()) add(CalendarBook(rows.getString(0), rows.getString(1), rows.getString(2), rows.getInt(3) != 0)) }
    }

    fun updateBooks(owner: BookOwner, changed: List<CalendarBook>) {
        if (changed.isNotEmpty()) writableDatabase.transaction { writeChangedBooks(this, owner, changed) }
    }

    private fun writeChangedBooks(db: SQLiteDatabase, owner: BookOwner, changed: List<CalendarBook>) {
        for (book in changed) db.execSQL("UPDATE book SET visible=?,title=?,path=?,byte_size=COALESCE(?,byte_size) WHERE source=? AND account=? AND book_id=?",
            arrayOf<Any?>(if (book.visible) 1 else 0, book.title, book.path, book.size, owner.source, owner.account, book.id))
    }

    /** Only the user's explicit account cache reset erases opens; shelf reconciliation never does. */
    fun forgetWeRead(account: String) {
        val owner = BookOwner.weRead(account)
        writableDatabase.delete("book", "source=? AND account=?", arrayOf(owner.source, owner.account))
    }

    fun counts(owner: BookOwner, today: LocalDate): List<Int> {
        val first = today.readingWindowStart().toEpochDay()
        val counts = MutableList(today.readingWindowDays()) { 0 }
        readableDatabase.rawQuery("""SELECT day, COUNT(*) FROM daily_open JOIN book USING(book_key)
            WHERE visible=1 AND source=? AND account=? AND day BETWEEN ? AND ? GROUP BY day""",
            arrayOf(owner.source, owner.account, first.toString(), today.toEpochDay().toString())).use { rows ->
            while (rows.moveToNext()) counts[(rows.getLong(0) - first).toInt()] = rows.getInt(1)
        }
        return counts
    }

    fun day(date: LocalDate, sources: ShelfSources, account: String?): CalendarDay {
        val list = mutableListOf<Pair<BookOwner, CalendarBook>>()
        var recorded = 0
        fun read(owner: BookOwner) {
            readableDatabase.rawQuery("""SELECT book_id,COALESCE(d.title,b.title),path,visible FROM daily_open d JOIN book b USING(book_key)
                WHERE day=? AND source=? AND account=?""", arrayOf(date.toEpochDay().toString(), owner.source, owner.account)).use { rows ->
                while (rows.moveToNext()) {
                    recorded++
                    if (rows.getInt(3) != 0) list += owner to CalendarBook(rows.getString(0), rows.getString(1), rows.getString(2))
                }
            }
        }
        if (sources.local) read(BookOwner.local)
        if (sources.weRead && account != null) read(BookOwner.weRead(account))
        return CalendarDay(list, recorded)
    }
}

private inline fun SQLiteDatabase.transaction(block: SQLiteDatabase.() -> Unit) {
    beginTransaction()
    try { block(); setTransactionSuccessful() } finally { endTransaction() }
}

/** Both launcher tasks enqueue opens, shelf reconciliation and queries on the same FIFO worker. */
internal class ReadingHistory private constructor(context: Context) {
    private val db = CalendarDatabase(context)
    private val worker = Executors.newSingleThreadExecutor()

    fun submit(onFailure: () -> Unit = {}, task: (CalendarDatabase) -> Unit) = worker.submit {
        try { task(db) } catch (failure: android.database.SQLException) {
            Log.w("ReadingHistory", "Calendar storage unavailable", failure)
            onFailure()
        }
    }

    fun record(owner: BookOwner, id: String, title: String, path: String?, at: Long, size: Long? = null) {
        val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        submit { it.record(owner, CalendarBook(id, title, path, size = size), day, at) }
    }

    companion object {
        @Volatile private var instance: ReadingHistory? = null
        fun get(context: Context): ReadingHistory = instance ?: synchronized(this) {
            instance ?: ReadingHistory(context.applicationContext).also { instance = it }
        }
    }
}
