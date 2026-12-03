package com.locusable.ginkgo.shelf

import com.locusable.ginkgo.shelf.local.DuokanBookLink
import com.locusable.ginkgo.shelf.local.FolderAccess
import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalReadingTest {
    @get:Rule val temp = TemporaryFolder()
    private fun record(file: File, time: Long) = LocalOpen(CalendarBook(DuokanBookLink.idFor(file)!!, file.name, file.path, size = file.length()), time)
    private fun resolve(vararg opens: LocalOpen, complete: Boolean = true, hidden: Set<String> = emptySet()) =
        resolveLocalReading(opens.toList(), hidden, { location -> File(location.id).takeIf { it.isFile } }, DuokanBookLink::idFor) { visit ->
            FolderAccess.visitBooks(temp.root, visit) && complete
        }

    @Test fun movedBookKeepsItsDatesAndResumeTimeWithoutAnotherOpen() {
        val a = temp.newFile("A.txt").apply { writeText("original") }
        val open = record(a, 200)
        val moved = File(temp.newFolder("小说"), "新名字.txt")
        Files.move(a.toPath(), moved.toPath())
        val result = resolve(open.copy(book = open.book.copy(visible = false)))
        assertEquals(listOf(open.book.copy(path = moved.path)), result.changes)
        assertEquals(moved.path, result.recent?.first?.location?.id)
        assertEquals(open.book.id, result.recent?.first?.bookId)
        assertEquals(200L, result.recent?.second)
        assertNull(resolve(open, hidden = setOf(moved.path)).recent)
    }

    @Test fun replacementCannotInheritRecencyAndNextValidBookWins() {
        val a = temp.newFile("A.txt").apply { writeText("original") }
        val b = temp.newFile("B.txt").apply { writeText("older") }
        val newest = record(a, 200)
        val older = record(b, 100)
        a.writeText("unread replacement")
        val result = resolve(newest, older)
        assertEquals(listOf(newest.book.copy(visible = false)), result.changes)
        assertEquals(b.path, result.recent?.first?.location?.id)
        assertNull(resolve(newest).recent)
    }

    @Test fun incompleteInventoryCannotHideHistoryOrOfferAnUnverifiedBook() {
        val a = temp.newFile("A.txt").apply { writeText("original") }
        val open = record(a, 200)
        Files.move(a.toPath(), File(temp.newFolder(".hidden"), a.name).toPath())
        val result = resolve(open, complete = false)
        assertTrue(result.changes.isEmpty())
        assertNull(result.recent)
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
        val result = resolveLocalReading(listOf(open), emptySet(), { null }, { reads += it; DuokanBookLink.idFor(it) }) { visit ->
            FolderAccess.visitBooks(temp.root, visit)
        }
        assertEquals(listOf(moved), reads)
        assertEquals(moved.path, result.recent?.first?.location?.id)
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
        val result = resolveLocalReading(listOf(open), emptySet(), { a }, DuokanBookLink::idFor) { error("unexpected scan") }
        assertEquals(open.book.id, result.recent?.first?.bookId)
        assertTrue(result.changes.isEmpty())
    }
}
