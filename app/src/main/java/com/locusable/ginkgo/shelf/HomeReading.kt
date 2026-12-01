package com.locusable.ginkgo.shelf

import android.os.Handler
import android.os.Looper
import com.locusable.ginkgo.settings.InkPreferences
import com.locusable.ginkgo.settings.ShelfSources
import com.locusable.ginkgo.shelf.local.FolderAccess
import com.locusable.ginkgo.shelf.local.FolderItem
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import com.locusable.ginkgo.shelf.weread.WeReadOpenHistory
import com.locusable.ginkgo.shelf.weread.WeReadSnapshot
import java.time.LocalDate
import java.util.concurrent.Executor

internal data class HomeReadingModel(val featured: ShelfEntry?, val calendar: ReadingCalendar)

internal data class HomeReadingSource<T>(
    val books: List<T>,
    val opened: Map<String, Long>,
    val dailyCounts: List<Int>?,
)

internal fun homeReadingModel(
    today: LocalDate,
    sources: ShelfSources,
    hidden: HiddenBooks,
    local: () -> HomeReadingSource<FolderItem>,
    weRead: () -> HomeReadingSource<WeReadEntry.Book>,
): HomeReadingModel {
    val duokan = if (sources.local) local() else null
    val online = if (sources.weRead) weRead() else null
    val featured = recentShelfBooks(duokan?.books.orEmpty(), online?.books.orEmpty(),
        duokan?.opened.orEmpty(), online?.opened.orEmpty(), hidden, limit = 1).firstOrNull()
    val counts = List(today.readingWindowDays()) { day ->
        (duokan?.dailyCounts?.getOrNull(day) ?: 0) + (online?.dailyCounts?.getOrNull(day) ?: 0)
    }
    return HomeReadingModel(featured, ReadingCalendar(today, counts))
}

/** Activity-scoped Home data. Read preferences on the UI thread; check local files on the folder worker. */
internal class HomeReading(
    private val prefs: InkPreferences,
    private val history: WeReadOpenHistory,
    private val folderWorker: Executor,
) {
    private val main = Handler(Looper.getMainLooper())
    private var localBooks = emptyList<FolderItem>()
    private var generation = 0

    fun model(snapshot: WeReadSnapshot, canReadLocal: Boolean): HomeReadingModel {
        val today = LocalDate.now()
        val account = snapshot.account
        return homeReadingModel(today, prefs.shelfSources, prefs.hiddenBooks(account),
            local = {
                HomeReadingSource(if (canReadLocal) localBooks else emptyList(),
                    if (canReadLocal) prefs.folderOpenTimes() else emptyMap(), prefs.dailyBookCounts(today))
            },
            weRead = {
                HomeReadingSource(snapshot.shelf?.books.orEmpty(), history.times(account),
                    history.dailyBookCounts(account, today))
            },
        )
    }

    fun reloadLocal(canReadLocal: Boolean, changed: () -> Unit) {
        val request = ++generation
        if (!prefs.shelfSources.local || !canReadLocal) {
            localBooks = emptyList()
            return
        }
        val opened = prefs.folderOpenTimes() - prefs.hiddenBooks(null).local
        folderWorker.execute {
            val books = FolderAccess.recentBooks(opened, limit = 1)
            main.post {
                if (request == generation && prefs.shelfSources.local && books != localBooks) {
                    localBooks = books
                    changed()
                }
            }
        }
    }

    fun cancelLoad() {
        generation++
        main.removeCallbacksAndMessages(null)
    }
}
