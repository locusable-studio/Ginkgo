package com.locusable.ginkgo.shelf

import com.locusable.ginkgo.shelf.cover.coverKey
import com.locusable.ginkgo.shelf.cover.readCurrentFile
import com.locusable.ginkgo.shelf.local.DuokanBookLink
import com.locusable.ginkgo.shelf.local.FolderAccess
import com.locusable.ginkgo.shelf.local.FolderContents
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalReadingTest {
    @get:Rule val temp = TemporaryFolder()
    private fun record(file: File, time: Long) = LocalOpen(CalendarBook(DuokanBookLink.idFor(file)!!, file.name, file.path, size = file.length()), time)
    private fun resolve(vararg opens: LocalOpen, complete: Boolean = true) =
        resolveLocalReading(opens.toList(), { location -> File(location.id).takeIf { it.isFile } }, DuokanBookLink::idFor) { visit ->
            FolderAccess.visitBooks(temp.root, visit) && complete
        }

    @Test fun movedBookKeepsItsDatesAndResumeTimeWithoutAnotherOpen() {
        val a = temp.newFile("A.txt").apply { writeText("original") }
        val open = record(a, 200)
        val moved = File(temp.newFolder("小说"), "新名字.txt")
        Files.move(a.toPath(), moved.toPath())
        val result = resolve(open.copy(book = open.book.copy(visible = false)))
        assertEquals(listOf(open.book.copy(path = moved.path)), result.changes)
        val (item, at) = result.verified.entries.single()
        assertEquals(moved.path, item.location.id)
        assertEquals(open.book.id, item.bookId)
        assertEquals(200L, at)
    }

    @Test fun aCopyAtAnotherRecordedPathDoesNotStealTheOriginalsReadingHistory() {
        val a = temp.newFile("A.txt").apply { writeText("first") }
        val b = temp.newFile("B.txt").apply { writeText("other") }
        val first = record(a, 200)
        val other = record(b, 100)
        a.writeText(b.readText())
        for (result in listOf(resolve(first, other), resolve(other, first))) {
            assertEquals(listOf(first.book.copy(visible = false)), result.changes)
            assertEquals(b.path, result.verified.keys.single().location.id)
            assertEquals(100L, result.verified.values.single())
        }
    }

    @Test fun multipleRecordsAtSamePathKeepTheCurrentBooksPreferredLocation() {
        val a = temp.newFile("A.txt").apply { writeText("first") }
        val b = temp.newFile("B.txt").apply { writeText("older") }
        val first = record(a, 300)
        val older = record(b, 200)
        b.writeText("third")
        val original = record(b, 100)
        a.writeText(b.readText())
        val result = resolve(first, older, original)
        assertEquals(b.path, result.verified.keys.single().location.id)
        assertEquals(setOf(first.book.id, older.book.id), result.absent)
    }

    @Test fun swappedBooksKeepTheirOwnIdentityWithoutWalkingTheLibrary() {
        val a = temp.newFile("A.txt").apply { writeText("first") }
        val b = temp.newFile("B.txt").apply { writeText("other") }
        val opens = listOf(record(a, 200), record(b, 100))
        a.writeText("other")
        b.writeText("first")
        val result = resolveLocalReading(opens, { File(it.id) }, DuokanBookLink::idFor) { error("unneeded scan") }
        assertEquals(mapOf(b.path to 200L, a.path to 100L), result.verified.entries.associate { it.key.location.id to it.value })
    }

    @Test fun replacementCannotInheritRecencyAndNextValidBookWins() {
        val a = temp.newFile("A.txt").apply { writeText("original") }
        val b = temp.newFile("B.txt").apply { writeText("older") }
        val newest = record(a, 200)
        val older = record(b, 100)
        a.writeText("unread replacement")
        val result = resolve(newest, older)
        assertEquals(listOf(newest.book.copy(visible = false)), result.changes)
        assertEquals(setOf(b.path), result.verified.keys.mapTo(HashSet()) { it.location.id })
        assertTrue(resolve(newest).verified.isEmpty())
    }

    @Test fun replacedFilesCannotPopulateThePreviousCoverOrAuthorCache() {
        val file = temp.newFile("queued.epub").apply { writeText("first") }
        val original = resolve(record(file, 200)).verified.keys.single()
        val modified = Files.getLastModifiedTime(file.toPath())
        assertEquals("first", original.readCurrentFile(file) { it.readText() })
        val interrupted = original.readCurrentFile(file) {
            val other = temp.newFile("other.epub").apply { writeText("other") }
            Files.setLastModifiedTime(other.toPath(), modified)
            Files.move(other.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            it.readText()
        }
        assertNull(interrupted)
        assertNull(original.readCurrentFile(file) { "replacement" })
        assertEquals("other", resolve(record(file, 200)).verified.keys.single().readCurrentFile(file) { it.readText() })
    }

    @Test fun replacingABookWithPreservedSizeAndDateCannotReuseItsVerifiedCover() {
        val file = temp.newFile("same.epub").apply { writeText("first") }
        val modified = Files.getLastModifiedTime(file.toPath())
        fun key() = resolve(record(file, 200)).verified.keys.single().coverKey(320)!!
        val before = key()
        file.writeText("other")
        Files.setLastModifiedTime(file.toPath(), modified)
        val after = key()
        assertNotEquals(before, after)
        assertNotEquals(before.diskKey(), after.diskKey())
        assertEquals(after.diskKey(), key().diskKey())
    }

    @Test fun unopenedReplacementInvalidatesCoverAuthorAndFolderPreviewWithoutReadingBookContents() {
        val root = temp.root.canonicalFile
        val file = File(root, "book.epub").apply { writeText("first") }
        fun item() = (FolderAccess.contents(root, null) as FolderContents.Items).entries.single()
        val before = item()
        assertNull(before.bookId)
        assertEquals(before, item())
        val replacement = File(root, "replacement").apply { writeText("other") }
        Files.setLastModifiedTime(replacement.toPath(), Files.getLastModifiedTime(file.toPath()))
        Files.move(replacement.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        val after = item()
        assertEquals(before.lastModified, after.lastModified)
        assertEquals(before.size, after.size)
        assertNotEquals(before, after)
        assertNotEquals(before.coverKey(160)!!.diskKey(), after.coverKey(160)!!.diskKey())
    }

    @Test fun incompleteInventoryCannotHideHistoryOrOfferAnUnverifiedBook() {
        val a = temp.newFile("A.txt").apply { writeText("original") }
        val open = record(a, 200)
        Files.move(a.toPath(), File(temp.newFolder(".hidden"), a.name).toPath())
        val result = resolve(open, complete = false)
        assertTrue(result.changes.isEmpty())
        assertTrue(result.verified.isEmpty())
        assertEquals(listOf(open.book.copy(visible = false)), resolve(open).changes)
    }

    @Test fun scanFingerprintsOnlyPlausibleVisibleFilesAndStopsOnMatch() {
        val file = temp.newFile("A.txt").apply { writeText("original") }
        val open = record(file, 200)
        val moved = File(temp.newFolder("new"), "A.txt")
        Files.move(file.toPath(), moved.toPath())
        temp.newFile("extra.txt").writeText("different length")
        temp.newFile(".hidden.txt").writeText("original")
        temp.newFile("extra.bin").writeText("original")
        Files.createSymbolicLink(File(temp.root, "alias.txt").toPath(), moved.toPath())
        val reads = mutableListOf<File>()
        val result = resolveLocalReading(listOf(open), { null }, { reads += it; DuokanBookLink.idFor(it) }) { visit ->
            FolderAccess.visitBooks(temp.root, visit)
        }
        assertEquals(listOf(moved), reads)
        assertEquals(moved.path, result.verified.keys.single().location.id)
    }

    @Test fun migrationKeepsOnlyUnambiguousPathTimesFromTheRecordedDay() {
        val date = java.time.LocalDate.of(2026, 12, 1)
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val exact = start + 12345
        assertEquals(exact, migratedLocalOpenTime(date.toEpochDay(), exact, true, zone))
        assertEquals(start, migratedLocalOpenTime(date.toEpochDay(), exact, false, zone))
        assertEquals(start, migratedLocalOpenTime(date.toEpochDay(), start - 1, true, zone))
        assertEquals(start, migratedLocalOpenTime(date.toEpochDay(), null, true, zone))
    }

    @Test fun verifiedPathsNeedNoRecursiveScan() {
        val a = temp.newFile("A.txt").apply { writeText("original") }
        val open = record(a, 200)
        val result = resolveLocalReading(listOf(open), { a }, DuokanBookLink::idFor) { error("unexpected scan") }
        assertEquals(open.book.id, result.verified.keys.single().bookId)
        assertTrue(result.changes.isEmpty())
    }

    @Test fun unreadableFileOnlyBlocksAbsenceForMatchingSizes() {
        val a = temp.newFile("A.txt").apply { writeText("original") }
        val b = temp.newFile("B.txt").apply { writeText("a different length") }
        val missing = record(a, 200)
        val unreadable = record(b, 100)
        assertTrue(a.delete())
        val result = resolveLocalReading(listOf(missing, unreadable), { null }, { null }) { visit ->
            FolderAccess.visitBooks(temp.root, visit)
        }
        assertEquals(setOf(missing.book.id), result.absent)
        assertEquals(listOf(missing.book.copy(visible = false)), result.changes)
    }

    @Test fun recentlyMissingIdentitySkipsTreeWalkStillAllowsKnownPathToReturn() {
        val a = temp.newFile("A.txt").apply { writeText("original") }
        val open = record(a, 200).let { it.copy(book = it.book.copy(visible = false)) }
        val skipped = setOf(open.book.id)
        val missing = resolveLocalReading(listOf(open), { null }, DuokanBookLink::idFor, skipped) { error("repeated scan") }
        assertTrue(missing.changes.isEmpty())
        val restored = resolveLocalReading(listOf(open), { a }, DuokanBookLink::idFor, skipped) { error("unexpected scan") }
        assertEquals(listOf(open.book.copy(visible = true)), restored.changes)
    }

    @Test fun aNestedDirectoryChangeInvalidatesThePreviousScan() {
        val nested = temp.newFolder("series")
        val stamps = mutableMapOf<Path, FileTime>()
        assertTrue(FolderAccess.visitBooks(temp.root, { _, _ -> true }, stamps))
        assertTrue(FolderAccess.directoriesUnchanged(stamps))
        val path = nested.toPath()
        Files.setLastModifiedTime(path, FileTime.fromMillis(stamps.getValue(path).toMillis() + 4000))
        assertFalse(FolderAccess.directoriesUnchanged(stamps))
    }

    @Test fun legacyRecencyOnlyConsumesResolvedOrDefinitelyMissingPaths() {
        val readable = temp.newFile("readable.txt").apply { writeText("original") }
        val unreadable = temp.newFile("unreadable.txt")
        val unavailable = File(temp.root, "unavailable.txt")
        val missing = File(temp.root, "missing.txt")
        val records = LocalReadingRecords(emptyList(), listOf(readable, unreadable, unavailable, missing).associate { it.path to 200L })

        val result = adoptLegacyLocalOpens(records, { File(it.id).takeIf(File::isFile) },
            { it.takeIf { file -> file != unreadable }?.let(DuokanBookLink::idFor) }, { it.id == unavailable.path })

        val expected = record(readable, 200)
        assertEquals(listOf(expected.copy(book = expected.book.copy(title = "readable"))), result.opens)
        assertEquals(setOf(readable.path, missing.path), result.processed)
    }

    @Test fun legacyPathOnlyRecencyIsBoundToExistingIdentityBeforeProjection() {
        val a = temp.newFile("A.txt").apply { writeText("original") }
        val path = a.path
        val imported = adoptLegacyLocalOpens(LocalReadingRecords(emptyList(), mapOf(path to 200L)),
            { File(it.id).takeIf(File::isFile) }, DuokanBookLink::idFor, { false }).opens.single()
        val moved = File(temp.root, "Moved.txt")
        Files.move(a.toPath(), moved.toPath())
        a.writeText("unrelated replacement")
        val result = resolve(imported)
        assertEquals(mapOf(moved.path to 200L), result.verified.mapKeys { it.key.location.id })
        assertEquals(imported.book.id, result.verified.keys.single().bookId)
    }
}
