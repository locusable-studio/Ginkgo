package com.locusable.ginkgo.shelf

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import com.locusable.ginkgo.settings.InkPreferences
import com.locusable.ginkgo.settings.ShelfSources
import com.locusable.ginkgo.shelf.cover.coverKey
import com.locusable.ginkgo.shelf.cover.epubAuthor
import com.locusable.ginkgo.shelf.cover.epubCover
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.locusable.ginkgo.shelf.local.FolderAccess
import com.locusable.ginkgo.shelf.local.FolderContents
import com.locusable.ginkgo.shelf.local.FolderItem
import com.locusable.ginkgo.shelf.local.FolderLocation
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import java.nio.file.Files
import java.time.LocalDate
import java.util.UUID

/** Run after installing the androidTest APK:
 * adb shell am instrument -w com.locusable.ginkgo.test/com.locusable.ginkgo.shelf.CalendarStoreSmoke
 * Uses only uniquely named test files; never opens or modifies the launcher's actual history.
 */
class CalendarStoreSmoke : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val prefix = "calendar-test-${UUID.randomUUID()}-"
        val isolated = object : ContextWrapper(targetContext) {
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(prefix + name, mode)
        }
        val name = prefix + "reading-calendar.db"
        val upgradeName = prefix + "v1.db"
        val legacyName = prefix + "legacy.db"
        val result = runCatching {
            verifyStore(isolated, name)
            verifyUpgrade(isolated, upgradeName)
            verifyLegacyRecency(isolated, legacyName)
            verifyShelfFolderPositions(isolated)
            verifyReplacedCover(isolated)
            verifyEpubMetadata(isolated)
            verifyWeReadResponses()
            verifyWeReadResetStore(isolated)
            com.locusable.ginkgo.ui.page.verifyShelfReturnState()
        }
        targetContext.deleteDatabase(name)
        targetContext.deleteDatabase(upgradeName)
        targetContext.deleteDatabase(legacyName)
        for (name in listOf("folder_open_times", "folder_recency", "weread_open_times", "ink")) targetContext.deleteSharedPreferences(prefix + name)
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply {
            putString("stream", result.exceptionOrNull()?.stackTraceToString() ?: "Calendar and shelf checks passed.\n")
        })
    }

    private fun verifyEpubMetadata(context: Context) {
        val book = Files.createTempFile(context.cacheDir.toPath(), "cover-", ".epub").toFile()
        try {
            ZipOutputStream(book.outputStream()).use { zip ->
                fun entry(path: String, text: String) {
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(text.toByteArray())
                    zip.closeEntry()
                }
                entry("META-INF/container.xml", """<container><rootfile full-path="OEBPS/book.opf"/></container>""")
                entry("OEBPS/book.opf", """<package xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <metadata><dc:creator>作者甲</dc:creator><dc:creator role="edt">编者</dc:creator></metadata>
                    <manifest><item id="cover" properties="cover-image" href="art.jpg" media-type="image/jpeg"/></manifest>
                    </package>""")
                entry("OEBPS/art.jpg", "image")
            }
            var author: String? = null
            var image: String? = null
            epubCover(book, { author = it }) { image = it.toString(Charsets.UTF_8); null }
            check(author == "作者甲" && author == epubAuthor(book) && image == "image")
        } finally {
            book.delete()
        }
    }

    private fun verifyReplacedCover(context: Context) {
        val base = context.externalCacheDir ?: context.cacheDir
        val root = Files.createTempDirectory(base.canonicalFile.toPath(), "cover-test-").toFile()
        try {
            val book = root.resolve("book.epub").apply { writeText("first") }
            fun key() = (FolderAccess.contents(root, null) as FolderContents.Items).entries.single().coverKey(320)!!
            val original = key()
            check(key() == original)
            val other = root.resolve("new").apply { writeText("other") }
            check(other.setLastModified(book.lastModified()) && other.renameTo(book))
            val replaced = key()
            check(original != replaced && original.diskKey() != replaced.diskKey())
        } finally {
            root.deleteRecursively()
        }
    }

    private fun verifyShelfFolderPositions(context: Context) {
        val prefs = InkPreferences(context)
        val folder = ShelfEntry.Local(FolderItem(FolderLocation("/Books/Sub", "Sub"), true, 0, 0))
        val group = ShelfEntry.Online(WeReadEntry.Group("shared", "分组", emptyList()))
        val book = ShelfEntry.Online(WeReadEntry.Book("shared", "书", 0, null, null))
        prefs.setShelfPosition(folder, null, ShelfPosition.PINNED)
        prefs.setShelfPosition(group, "A", ShelfPosition.SUNK)
        val reopened = InkPreferences(context)
        val positions = reopened.shelfPositions("A")
        check(positions[folder] == ShelfPosition.PINNED && positions[group] == ShelfPosition.SUNK)
        check(positions[book] == ShelfPosition.NORMAL && reopened.shelfPositions("B")[group] == ShelfPosition.NORMAL)
        check(reopened.hiddenBooks("A") == HiddenBooks(emptySet(), emptySet()))
        reopened.setShelfPosition(folder, null, ShelfPosition.SUNK)
        check(reopened.shelfPositions(null)[folder] == ShelfPosition.SUNK)
        reopened.setShelfPosition(folder, null, ShelfPosition.NORMAL)
        reopened.setShelfPosition(group, "A", ShelfPosition.NORMAL)
        check(reopened.shelfPositions("A").isDefault)
    }

    private fun verifyLegacyRecency(context: Context, name: String) {
        val today = LocalDate.of(2026, 11, 25)
        val path = "/Books/legacy.txt"
        val unavailable = "/Books/unavailable.txt"
        val at = 12345L
        check(context.getSharedPreferences("folder_open_times", Context.MODE_PRIVATE).edit()
            .putLong(path, at).putLong(unavailable, at).commit())
        CalendarDatabase(context, name).use { db ->
            val legacy = db.localReadingRecords()
            check(legacy.legacy == mapOf(path to at, unavailable to at))
            val book = CalendarBook("legacy", "Old book", path, size = 8)
            val adoption = LegacyRecencyAdoption(listOf(LocalOpen(book, at)), setOf(path))
            check(db.reconcileLocal(legacy, adoption, emptyList()))
            check(db.localOpens().single { it.book.id == book.id } == LocalOpen(book, at))
            check(db.localReadingRecords().legacy == mapOf(unavailable to at))
            check(db.counts(BookOwner.local, today).sum() == 0)

            val before = db.localReadingRecords()
            db.record(BookOwner.local, book.copy(path = "/Books/moved.txt"), today.toEpochDay(), at + 1)
            check(!db.reconcileLocal(before, LegacyRecencyAdoption(emptyList(), emptySet()), listOf(book.copy(visible = false))))
            check(db.counts(BookOwner.local, today).last() == 1)
        }
    }

    private fun verifyUpgrade(context: Context, name: String) {
        val date = LocalDate.of(2026, 12, 1)
        val day = date.toEpochDay()
        val at = date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() + 12345
        val path = "/Books/a.txt"
        check(context.getSharedPreferences("folder_recency", Context.MODE_PRIVATE).edit()
            .putBoolean("initialized", true).putLong(path, at).putLong("/Books/unread.txt", at + 1).commit())
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("""CREATE TABLE book(book_key INTEGER PRIMARY KEY, source TEXT NOT NULL, account TEXT NOT NULL,
                book_id TEXT NOT NULL, title TEXT, path TEXT, visible INTEGER NOT NULL DEFAULT 0, UNIQUE(source,account,book_id))""")
            db.execSQL("""CREATE TABLE daily_open(book_key INTEGER NOT NULL REFERENCES book(book_key) ON DELETE CASCADE,
                day INTEGER NOT NULL, title TEXT, PRIMARY KEY(book_key,day))""")
            db.execSQL("CREATE INDEX opens_by_day ON daily_open(day,book_key)")
            db.execSQL("INSERT INTO book VALUES(1,'local','','original','A',?,1)", arrayOf(path))
            db.execSQL("INSERT INTO daily_open VALUES(1,?,'A')", arrayOf(day))
            db.version = 1
        }
        CalendarDatabase(context, name).use { db ->
            val open = db.localOpens().single()
            check(open.at == at && open.book.id == "original" && open.book.path == path)
            db.updateBooks(BookOwner.local, listOf(open.book.copy(path = "/Books/sub/a.txt", size = 12)))
            check(db.localOpens().single() == open.copy(book = open.book.copy(path = "/Books/sub/a.txt", size = 12)))
            check(db.day(date, ShelfSources(true, false), null).books.single().second.path == "/Books/sub/a.txt")
            check(db.counts(BookOwner.local, date).last() == 1)
        }
    }

    private fun verifyStore(context: Context, databaseName: String) {
        val today = LocalDate.of(2026, 12, 1)
        val day = today.toEpochDay()
        val past = day - 1
        val local = BookOwner.local
        val a = BookOwner.weRead("A")
        val b = BookOwner.weRead("B")
        val both = ShelfSources(true, true)
        val localOnly = ShelfSources(true, false)
        val old = context.getSharedPreferences("folder_open_times", Context.MODE_PRIVATE)
        check(old.edit().putStringSet("read-day:$day", setOf("shared", "unknown"))
            .putStringSet("read-day:$past", setOf("shared")).putString("book-path:shared", "/Books/local.epub")
            .putString("read-title:$past:shared", "Yesterday").putString("read-title:$day:shared", "Today").commit())
        check(context.getSharedPreferences("weread_open_times", Context.MODE_PRIVATE).edit().putString("account", "A")
            .putStringSet("read-day:$day", setOf("shared")).putString("read-title:$day:shared", "WeRead").commit())
        CalendarDatabase(context, databaseName).use { db ->
            check(db.day(today, both, "A") == CalendarDay(emptyList(), 3)) // migration is not evidence of membership
            val migrated = db.books(local, past)
            check(migrated.size == 2 && migrated.single { it.id == "unknown" }.title == null)
            val original = migrated.single { it.id == "shared" }
            check(original.path == "/Books/local.epub")
            db.updateBooks(local, listOf(original.copy(visible = true)))
            check(db.day(today.minusDays(1), localOnly, null).books.single().second.title == "Yesterday")
            val cloud = db.books(a, past).single()
            db.updateBooks(a, listOf(cloud.copy(visible = true)))
            db.record(b, CalendarBook("shared", "Account B", null), day, 1234L)
            db.record(b, CalendarBook("shared", "Account B", null), day, 1234L) // same-day opens count once
            check(db.day(today, both, "A").books.map { it.second.title } == listOf("Today", "WeRead"))
            check(db.day(today, both, "B").books.map { it.second.title } == listOf("Today", "Account B"))
            db.updateBooks(local, listOf(original.copy(visible = false)))
            check(db.counts(local, today).sum() == 0 && db.counts(a, today).last() == 1 && db.counts(b, today).last() == 1)
            check(db.day(today, localOnly, null) == CalendarDay(emptyList(), 2))
        }
        // Opening the database again must not replay the preferences and overwrite the last trusted state.
        CalendarDatabase(context, databaseName).use { db ->
            check(db.counts(a, today).last() == 1 && db.counts(local, today).sum() == 0)
            val book = db.books(local, past).single { it.id == "shared" }
            db.record(local, book.copy(visible = true), day, 5678L)
            check(db.localOpens().single { it.book.id == "shared" }.at == 5678L)
            check(db.counts(local, today).takeLast(2) == listOf(1, 1))
            check(db.day(today, localOnly, null).recordedCount == 2)
            db.forgetWeRead("A")
            check(db.counts(a, today).sum() == 0 && db.counts(b, today).last() == 1)
            check(db.counts(local, today).takeLast(2) == listOf(1, 1))
            check(old.getStringSet("read-day:$day", null) == setOf("shared", "unknown"))
        }
    }
}
