package com.locusable.ginkgo.shelf.local

import android.os.Environment
import java.io.File
import java.io.IOException
import java.text.Collator
import java.util.Locale
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime

internal data class FolderLocation(val id: String, val name: String)

internal enum class CoverFormat { EPUB, PDF }

internal data class FolderItem(
    val location: FolderLocation,
    val isDirectory: Boolean,
    val lastModified: Long,
    val size: Long,
    val bookId: String? = null,
) {
    val extension = bookExtension(location.name)
    val coverFormat get() = if (isDirectory) null else when (extension) {
        "epub" -> CoverFormat.EPUB
        "pdf" -> CoverFormat.PDF
        else -> null
    }
}

private fun bookExtension(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

internal sealed interface FolderContents {
    data object Loading : FolderContents
    data object PermissionRequired : FolderContents
    data object Unsupported : FolderContents
    data object Missing : FolderContents
    data object Unavailable : FolderContents
    data class Items(val entries: List<FolderItem>) : FolderContents
}

/** The Xiaomi Duokan scanner indexes Books in primary shared storage. Never follow aliases out of it. */
internal object FolderAccess {
    const val DIRECTORY = "Books"

    // Matches ReaderUtils.checkSupportFormat in the EPD106 firmware.
    private val bookTypes = setOf(
        "epub", "pdf", "txt", "doc", "docx", "ppt", "pptx", "xls", "xlsx",
        "wps", "csv", "et", "dps", "html", "mht",
    )

    @Suppress("DEPRECATION")
    private fun root() = File(Environment.getExternalStorageDirectory().canonicalFile, DIRECTORY)

    private fun File.isShelfPath(root: File) =
        (this == root || path.startsWith(root.path + File.separator)) && canonicalFile == this

    fun contents(location: FolderLocation?): FolderContents = try {
        val root = root()
        val directory = location?.let { File(it.id) } ?: root
        when {
            !directory.isShelfPath(root) -> FolderContents.Unavailable
            location == null && !directory.exists() -> FolderContents.Missing
            else -> {
                val children = directory.listFiles()?.mapNotNull { file ->
                    if (file.isHidden || file.name.startsWith('.') || !file.isShelfPath(root) || !file.canRead()) {
                        return@mapNotNull null
                    }
                    val isDirectory = file.isDirectory
                    if (!isDirectory && (!file.isFile || bookExtension(file.name) !in bookTypes)) return@mapNotNull null
                    FolderItem(FolderLocation(file.path, file.name), isDirectory, file.lastModified(),
                        if (isDirectory) 0L else file.length())
                }
                val byName = compareBy<FolderItem, String>(Collator.getInstance()) { it.location.name }
                    .thenBy { it.location.name }
                if (children == null) FolderContents.Unavailable else FolderContents.Items(children.sortedWith(byName))
            }
        }
    } catch (_: IOException) {
        FolderContents.Unavailable
    } catch (_: SecurityException) {
        FolderContents.Unavailable
    }

    fun visitBooks(visit: (File, Long) -> Boolean, directories: MutableMap<Path, FileTime>): Boolean =
        shelfRoot()?.let { visitBooks(it, visit, directories) } ?: false

    fun directoriesUnchanged(directories: Map<Path, FileTime>): Boolean = directories.isNotEmpty() && directories.all { (dir, modified) ->
        try {
            val attrs = Files.readAttributes(dir, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            attrs.isDirectory && attrs.lastModifiedTime() == modified
        } catch (_: IOException) { false } catch (_: SecurityException) { false }
    }

    /** A false result means absence is unproven. Never follow symbolic links into other directories. */
    internal fun visitBooks(root: File, visit: (File, Long) -> Boolean, directories: MutableMap<Path, FileTime>? = null): Boolean {
        var complete = true
        val start = root.toPath()
        return try {
            if (Files.notExists(start)) return true
            Files.walkFileTree(start, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes) = when {
                    Thread.currentThread().isInterrupted -> FileVisitResult.TERMINATE
                    dir != start && dir.fileName.toString().startsWith('.') -> FileVisitResult.SKIP_SUBTREE
                    else -> {
                        directories?.put(dir, attrs.lastModifiedTime())
                        FileVisitResult.CONTINUE
                    }
                }
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (Thread.currentThread().isInterrupted) return FileVisitResult.TERMINATE
                    val name = file.fileName.toString()
                    if (attrs.isRegularFile && !name.startsWith('.') && bookExtension(name) in bookTypes && !visit(file.toFile(), attrs.size()))
                        return FileVisitResult.TERMINATE
                    return FileVisitResult.CONTINUE
                }
                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    complete = false
                    return FileVisitResult.CONTINUE
                }
                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    if (exc != null) complete = false
                    return FileVisitResult.CONTINUE
                }
            })
            complete && !Thread.currentThread().isInterrupted
        } catch (_: IOException) { false } catch (_: SecurityException) { false }
    }

    fun directoryOpenTimes(opened: Map<String, Long>): Map<String, Long> {
        if (opened.isEmpty()) return emptyMap()
        val root = shelfRoot() ?: return emptyMap()
        val prefix = root.path + File.separator
        return buildMap {
            for ((path, time) in opened) {
                if (Thread.currentThread().isInterrupted) break
                if (time <= 0 || !path.startsWith(prefix)) continue
                var parent = File(path).parentFile
                while (parent != null && parent != root) {
                    val id = parent.path
                    if (time > (get(id) ?: 0L)) put(id, time)
                    parent = parent.parentFile
                }
            }
        }
    }

    fun book(location: FolderLocation): File? = shelfRoot()?.let { shelfBook(location.id, it) }

    fun retryLegacyBook(location: FolderLocation): Boolean = try {
        val root = root()
        val file = File(location.id)
        val path = file.toPath()
        file.isShelfBookPath(root) && !Files.notExists(path, NOFOLLOW_LINKS) &&
            Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS).isRegularFile
    } catch (_: IOException) { true } catch (_: SecurityException) { true }

    private fun shelfRoot(): File? = try {
        root()
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    private fun File.isShelfBookPath(root: File) =
        this != root && bookExtension(name) in bookTypes && isShelfPath(root) &&
            root.toPath().relativize(toPath()).none { it.toString().startsWith('.') }

    private fun shelfBook(path: String, root: File): File? = try {
        File(path).takeIf { it.isShelfBookPath(root) && it.isFile && it.canRead() }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
