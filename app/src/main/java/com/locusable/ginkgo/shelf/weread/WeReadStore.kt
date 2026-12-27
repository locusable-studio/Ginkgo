package com.locusable.ginkgo.shelf.weread

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.system.Os
import android.util.AtomicFile
import android.util.Base64
import com.locusable.ginkgo.shelf.BookReading
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal const val WEREAD_READING_CACHE_LIMIT = 256

internal class WeReadSnapshot(
    val account: String? = null,
    val session: WeReadWeb.Session? = null,
    val shelf: WeReadShelf? = null,
    val pendingClearAccount: String? = null,
) {
    fun hasReadingVersion(book: WeReadEntry.Book) = shelf?.booksById?.get(book.id)?.readAt == book.readAt

    // Called on the worker: observers can compare references instead of walking two large shelves on the UI thread.
    fun synced(active: WeReadWeb.Session, updated: WeReadShelf): WeReadSnapshot {
        val sameShelf = updated == shelf
        if (sameShelf && session === active) return this
        return WeReadSnapshot(account, active, if (sameShelf) shelf else updated)
    }
}

/** One atomic, app-private, non-backup snapshot. The target reader's Keystore is not usable. */
internal class WeReadStore(context: Context) {
    private val directory = File(context.noBackupFilesDir, "weread-private")
    // Keep the old encrypted file untouched; this storage path never consults Keystore.
    private val file = AtomicFile(File(directory, "snapshot-v1"))
    private val profileFile = AtomicFile(File(directory, "profile-v1"))
    private val readingFile = AtomicFile(File(directory, "reading-v1"))

    // Accessed on the controller's serial store worker. Only remember successful reads/writes,
    // so a failed write is retried even when the next server response has identical contents.
    private var persisted: WeReadSnapshot? = null

    fun load(): WeReadSnapshot {
        persisted = null
        val json = try {
            file.openRead().use { JSONObject(it.readLimited(MAX_BYTES).toString(Charsets.UTF_8)) }
        } catch (_: FileNotFoundException) {
            return WeReadSnapshot()
        }
        json.value("pendingClearAccount", 64)?.let { account ->
            return WeReadSnapshot(pendingClearAccount = account).also { persisted = it }
        }
        val account = json.value("account", 64) ?: return WeReadSnapshot()
        val cookies = json.optJSONObject("cookies")?.let { jar ->
            jar.keys().asSequence().associateWith { jar.getString(it) }
        }
        return WeReadSnapshot(account, cookies?.let { WeReadWeb.session(account, it) },
            json.optJSONObject("shelf")?.let { WeReadShelf.parse(it) }).also { persisted = it }
    }

    fun save(snapshot: WeReadSnapshot) {
        if (snapshot === persisted) return
        val bytes = JSONObject().apply {
            put("account", snapshot.account)
            put("pendingClearAccount", snapshot.pendingClearAccount)
            snapshot.session?.let { put("cookies", JSONObject(it.cookies)) }
            snapshot.shelf?.let { put("shelf", it.toJson()) }
        }.toString().toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_BYTES) throw IOException()
        write(file, bytes)
        persisted = snapshot
    }

    fun saveSignedOut(pendingClearAccount: String?): WeReadSnapshot {
        save(WeReadSnapshot(pendingClearAccount = pendingClearAccount))
        // AtomicFile can log a failed rename without throwing; verify before crossing stores.
        return load().also {
            if (it.account != null || it.pendingClearAccount != pendingClearAccount) throw IOException()
        }
    }

    fun clearAccountCaches() {
        for (cache in listOf(profileFile, readingFile)) {
            cache.delete()
            try {
                cache.openRead().close()
                throw IOException()
            } catch (_: FileNotFoundException) {
                if (cache.baseFile.exists()) throw IOException()
            }
        }
    }

    fun loadReadings(account: String): Map<String, BookReading> = try {
        readingFile.openRead().use {
            decodeWeReadReadings(JSONObject(it.readLimited(MAX_READING_BYTES).toString(Charsets.UTF_8)), account)
        }
    } catch (_: IOException) {
        emptyMap()
    } catch (_: JSONException) {
        emptyMap()
    }

    fun saveReadings(account: String, readings: Map<String, BookReading>) {
        val bytes = encodeWeReadReadings(account, readings).toString().toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_READING_BYTES) throw IOException()
        write(readingFile, bytes)
    }

    fun clearReadings() = readingFile.delete()

    fun loadProfile(account: String): WeReadWeb.Profile? {
        val json = try {
            profileFile.openRead().use { JSONObject(it.readLimited(MAX_PROFILE_BYTES).toString(Charsets.UTF_8)) }
        } catch (_: Exception) {
            return null
        }
        if (json.value("account", 64) != account) return null
        val name = json.value("name", 128)
        val avatar = json.value("avatar", MAX_PROFILE_BYTES)?.let { encoded ->
            try {
                val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                if (options.outWidth in 1..MAX_AVATAR_EDGE && options.outHeight in 1..MAX_AVATAR_EDGE) {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                } else null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        return if (name != null || avatar != null) WeReadWeb.Profile(name, avatar) else null
    }

    fun saveProfile(account: String, profile: WeReadWeb.Profile) {
        val bytes = JSONObject().apply {
            put("account", account)
            profile.name?.let { put("name", it) }
            profile.avatar?.let { avatar ->
                if (avatar.width !in 1..MAX_AVATAR_EDGE || avatar.height !in 1..MAX_AVATAR_EDGE) throw IOException()
                val buffer = ByteArrayOutputStream()
                if (!avatar.compress(Bitmap.CompressFormat.PNG, 100, buffer)) throw IOException()
                put("avatar", Base64.encodeToString(buffer.toByteArray(), Base64.NO_WRAP))
            }
        }.toString().toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_PROFILE_BYTES) throw IOException()
        write(profileFile, bytes)
    }

    fun clearProfile() = profileFile.delete()

    private fun write(file: AtomicFile, bytes: ByteArray) {
        if (!directory.isDirectory && !directory.mkdir()) throw IOException()
        Os.chmod(directory.path, 0x1C0) // 0700
        val out = file.startWrite()
        try {
            Os.fchmod(out.fd, 0x180) // 0600
            out.write(bytes)
            out.fd.sync()
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    private companion object {
        const val MAX_BYTES = WEREAD_SHELF_LIMIT + 64 * 1024
        const val MAX_PROFILE_BYTES = 128 * 1024
        const val MAX_AVATAR_EDGE = 128
        const val MAX_READING_BYTES = 256 * 1024
    }
}

internal fun encodeWeReadReadings(account: String, readings: Map<String, BookReading>): JSONObject = JSONObject().apply {
    put("account", account)
    put("books", JSONArray().apply {
        for ((id, reading) in readings) {
            put(JSONObject().put("bookId", id).put("percent", reading.percent).put("seconds", reading.seconds))
        }
    })
}

internal fun decodeWeReadReadings(json: JSONObject, account: String): Map<String, BookReading> {
    if (json.value("account", 64) != account) return emptyMap()
    val rows = json.optJSONArray("books") ?: return emptyMap()
    return buildMap {
        for (index in maxOf(0, rows.length() - WEREAD_READING_CACHE_LIMIT) until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val id = row.value("bookId", 128) ?: continue
            val percent = row.value("percent", 3)?.toIntOrNull()?.takeIf { it in 0..100 }
            val seconds = row.value("seconds", 20)?.toLongOrNull()?.takeIf { it >= 0L }
            if (percent != null || seconds != null) put(id, BookReading(percent, seconds))
        }
    }
}
