package com.locusable.ginkgo.shelf.weread

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import com.locusable.ginkgo.shelf.BookReading
import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.Executors

internal data class ReadingProbe(val book: WeReadEntry.Book, val attempts: Int, val nextCheck: Long, val failed: Boolean) {
    val eligible get() = attempts == 0 || (attempts == 1 && failed)
}

internal fun List<ReadingProbe>.nextReadingProbe(now: Long): ReadingProbe? = asSequence()
    .filter { it.eligible && it.nextCheck <= now }.minByOrNull { it.attempts }

/** One account and one sync/poll queue across both Xiaomi launcher tasks. Main-thread state. */
internal class WeReadController private constructor(private val context: Context) {
    enum class State { LOADING, IDLE, SYNCING, STARTING_LOGIN, SCAN, VERIFY, VERIFYING, SAVING }
    enum class Notice { SYNC_FAILED, LOGIN_FAILED, LOGIN_STATUS_FAILED, LOGIN_TIMEOUT, CODE_EXPIRED, BAD_CODE }

    var state = State.LOADING
        private set
    var notice: Notice? = null
        private set
    var saveFailed = false
        private set
    var forgetFailed = false
        private set
    var forgetting = false
        private set
    var snapshot = WeReadSnapshot()
        private set
    var profile: WeReadWeb.Profile? = null
        private set
    var qr: Array<BooleanArray>? = null
        private set

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val readingWorker by lazy { Executors.newSingleThreadExecutor() }
    private val profileWorker by lazy { Executors.newSingleThreadExecutor() }
    private var profileLoading = false
    private var profileRequest = 0
    private var nextProfileAttempt = 0L
    private val store = WeReadStore(context)
    private val openHistory by lazy { WeReadOpenHistory(context) }
    private val observers = linkedSetOf<() -> Unit>()
    private var started = false
    private var login: WeReadWeb.Login? = null
    private var loginUntil = 0L
    private var rejectedPolls = 0
    private var generation = 0
    private val nextPoll = Runnable { poll(null) }
    private val expireLogin = Runnable { stopLogin(Notice.LOGIN_TIMEOUT) }

    private data class CachedReading(val readAt: Long, val nextCheck: Long, val reading: BookReading?, val failed: Boolean)
    private class ReadingSubscription(
        val owner: Any, val books: List<WeReadEntry.Book>, val changed: (String, BookReading?) -> Unit,
        val attempts: MutableMap<Pair<String, Long>, Int>,
    )
    private val readingCache = LruCache<String, CachedReading>(WEREAD_READING_CACHE_LIMIT)
    private var readingAccount: String? = null
    private var readingSubscription: ReadingSubscription? = null
    private val nextReading = Runnable(::loadNextReading)
    private val writeReadings = Runnable(::flushReadings)
    private var readingsDirty = false
    private var readingInFlight: String? = null
    private var readingInvalidated = false
    private var readingRejectedSession: WeReadWeb.Session? = null

    private val loadedCallbacks = mutableListOf<() -> Unit>()

    fun observe(listener: () -> Unit) {
        if (!observers.add(listener)) return
        listener()
        whenLoaded()
    }

    fun whenLoaded(ready: (() -> Unit)? = null) {
        if (state != State.LOADING) {
            ready?.invoke()
            return
        }
        if (ready != null) loadedCallbacks.add(ready)
        if (started) return
        started = true
        runTask({
            val saved = store.load()
            Triple(saved, saved.account?.let(store::loadProfile), saved.account?.let(store::loadReadings).orEmpty())
        }) { result ->
            result.onSuccess { (saved, cachedProfile, readings) ->
                snapshot = saved
                profile = cachedProfile
                readingAccount = saved.account
                readings.forEach { (id, reading) -> readingCache.put(id, CachedReading(0L, 0L, reading, failed = false)) }
            }
            val pending = snapshot.pendingClearAccount
            if (pending == null) setState(State.IDLE) else forgetPending(pending)
            val callbacks = loadedCallbacks.toList()
            loadedCallbacks.clear()
            callbacks.forEach { it() }
        }
    }

    fun unobserve(listener: () -> Unit) {
        observers.remove(listener)
        if (observers.isEmpty() && state in LOGIN_STATES) stopLogin()
    }

    fun loadProfile() {
        val session = snapshot.session ?: return
        if (state == State.SAVING || profileLoading || SystemClock.elapsedRealtime() < nextProfileAttempt) return
        profileLoading = true
        val request = ++profileRequest
        profileWorker.execute {
            val loaded = try { WeReadWeb.profile(session) } catch (_: Exception) { null }
            main.post {
                if (request != profileRequest) return@post
                profileLoading = false
                if (snapshot.session?.account != session.account) return@post
                nextProfileAttempt = SystemClock.elapsedRealtime() +
                    if (loaded?.name != null && loaded.avatar != null) 900_000 else 60_000
                if (loaded == null) return@post
                val cached = profile
                val updated = WeReadWeb.Profile(loaded.name ?: cached?.name, loaded.avatar ?: cached?.avatar)
                if (updated.name == cached?.name && updated.avatar === cached?.avatar) return@post
                profile = updated
                worker.execute {
                    try { store.saveProfile(session.account, updated) } catch (_: Exception) { }
                }
                observers.toList().forEach { it() }
            }
        }
    }

    private val shelfCooldown = ShelfSyncCooldown()
    private data class SyncResult(val snapshot: WeReadSnapshot, val syncFailed: Boolean, val saveFailed: Boolean)

    fun sync(force: Boolean = false) {
        if (state != State.IDLE) return
        val before = snapshot
        val session = before.session ?: return
        if (!force && !shelfCooldown.ready(SystemClock.elapsedRealtime())) return
        setState(State.SYNCING)
        runTask({
            var active = session
            val updated = try {
                val (shelf, renewed) = try {
                    WeReadWeb.shelf(active, before.shelf)
                } catch (_: WeReadWeb.Expired) {
                    active = WeReadWeb.renew(active)
                    WeReadWeb.shelf(active, before.shelf)
                }
                before.synced(renewed, shelf)
            } catch (_: WeReadWeb.Expired) {
                WeReadSnapshot(before.account, null, before.shelf)
            } catch (failure: Exception) {
                // Renewal may have rotated the cookies even when the shelf retry failed.
                if (active !== session) {
                    val renewed = WeReadSnapshot(before.account, active, before.shelf)
                    return@runTask persist(renewed, syncFailed = true)
                }
                throw failure
            }
            persist(updated, syncFailed = false)
        }) { result ->
            val update = result.getOrNull()
            if (update != null) {
                if (update.snapshot.session == null) invalidateProfileRequest()
                snapshot = update.snapshot
                saveFailed = update.saveFailed
                if (!update.syncFailed && snapshot.session != null) readingRejectedSession = null
            }
            val failed = update == null || update.syncFailed
            shelfCooldown.completed(SystemClock.elapsedRealtime(), failed)
            setState(State.IDLE, if (failed) Notice.SYNC_FAILED else null)
        }
    }

    fun showReading(owner: Any, books: List<WeReadEntry.Book>, changed: (String, BookReading?) -> Unit) {
        val visible = books.distinctBy { it.id }
        val versions = visible.mapTo(HashSet()) { it.id to it.readAt }
        val attempts = readingSubscription?.takeIf { it.owner === owner }?.attempts.orEmpty()
            .filterKeys { it in versions }.toMutableMap()
        readingSubscription = ReadingSubscription(owner, visible, changed, attempts)
        visible.forEach { changed(it.id, readingCache.get(it.id)?.reading) }
        loadNextReading()
    }

    fun hideReading(owner: Any) {
        if (readingSubscription?.owner !== owner) return
        readingSubscription = null
        main.removeCallbacks(nextReading)
        flushReadings()
    }

    fun refreshReadingAfterOpen(bookId: String) {
        readingCache.get(bookId)?.let { readingCache.put(bookId, it.copy(nextCheck = 0)) }
        if (readingInFlight == bookId) readingInvalidated = true
    }

    private fun loadNextReading() {
        main.removeCallbacks(nextReading)
        val subscription = readingSubscription ?: return
        if (readingInFlight != null || state != State.IDLE) return
        val session = snapshot.session ?: return
        if (session === readingRejectedSession) return
        val now = SystemClock.elapsedRealtime()
        val probes = subscription.books.mapNotNull { book ->
            if (!snapshot.hasReadingVersion(book)) return@mapNotNull null
            val cached = readingCache.get(book.id)?.takeIf { it.readAt == book.readAt }
            ReadingProbe(book, subscription.attempts[book.id to book.readAt] ?: 0, cached?.nextCheck ?: 0L, cached?.failed == true)
        }
        val probe = probes.nextReadingProbe(now)
        if (probe == null) {
            probes.asSequence().filter { it.eligible && it.failed && it.nextCheck > now }.minOfOrNull { it.nextCheck }
                ?.let { main.postDelayed(nextReading, it - now) }
            return
        }
        val book = probe.book
        val version = book.id to book.readAt
        subscription.attempts[version] = probe.attempts + 1
        readingInFlight = book.id
        readingInvalidated = false
        runTask({ WeReadWeb.reading(session, book.id) }, readingWorker) { result ->
            readingInFlight = null
            val current = readingSubscription
            if (snapshot.session !== session || readingInvalidated || state == State.SAVING || !snapshot.hasReadingVersion(book)) {
                current?.attempts?.remove(version)
            } else if (result.exceptionOrNull() is WeReadWeb.Expired) {
                current?.attempts?.remove(version)
                readingRejectedSession = session
            } else {
                val previous = readingCache.get(book.id)?.reading
                val value = result.getOrNull()?.withFallback(previous) ?: previous
                val next = SystemClock.elapsedRealtime() + if (result.isSuccess) 120_000L else 30_000L
                readingCache.put(book.id, CachedReading(book.readAt, next, value, result.isFailure))
                if (value != previous) {
                    if (!readingsDirty) {
                        readingsDirty = true
                        main.postDelayed(writeReadings, 1_000)
                    }
                    if (current?.books?.any { it.id == book.id && it.readAt == book.readAt } == true) current.changed(book.id, value)
                }
            }
            loadNextReading()
        }
    }

    private fun flushReadings() {
        if (!readingsDirty) return
        main.removeCallbacks(writeReadings)
        readingsDirty = false
        val account = readingAccount?.takeIf { it == snapshot.account } ?: return
        val readings = readingCache.snapshot().mapNotNull { (id, cached) -> cached.reading?.let { id to it } }.toMap()
        worker.execute {
            try { store.saveReadings(account, readings) } catch (_: Exception) { }
        }
    }

    fun beginLogin() {
        if (state != State.IDLE || snapshot.session != null || snapshot.pendingClearAccount != null || observers.isEmpty()) return
        val request = ++generation
        setState(State.STARTING_LOGIN)
        runTask({
            val challenge = WeReadWeb.begin()
            challenge to (LoginQr.encode(challenge.confirmation) ?: throw IOException())
        }) { result ->
            if (request != generation) return@runTask
            val ready = result.getOrNull()
            if (ready == null) {
                stopLogin(Notice.LOGIN_FAILED)
            } else {
                login = ready.first
                qr = ready.second
                loginUntil = SystemClock.elapsedRealtime() + 240_000
                setState(State.SCAN)
                main.postDelayed(expireLogin, 240_000)
                main.postDelayed(nextPoll, 2_000)
            }
        }
    }

    fun submitCode(code: String) {
        if (state == State.VERIFY && code.length == 4 && code.all { it in '0'..'9' }) poll(code)
    }

    fun stopLogin(message: Notice? = null) {
        if (state !in LOGIN_STATES) return
        clearLogin()
        setState(State.IDLE, message)
    }

    fun forget() {
        if (state != State.IDLE) return
        snapshot.pendingClearAccount?.let { return forgetPending(it) }
        val account = snapshot.account ?: return
        invalidateProfileRequest()
        forgetting = true
        setState(State.SAVING)
        runTask({ store.saveSignedOut(pendingClearAccount = account) }) { result ->
            val pending = result.getOrNull()
            if (pending == null) {
                finishForgetting(false)
            } else {
                snapshot = pending
                profile = null
                forgetPending(account)
            }
        }
    }

    private fun forgetPending(account: String) {
        forgetting = true
        setState(State.SAVING)
        WeReadCovers.get(context).clear { cleared ->
            if (!cleared) {
                finishForgetting(false)
                return@clear
            }
            openHistory.eraseCalendar(account) { erased ->
                main.post {
                    if (!erased) {
                        finishForgetting(false)
                        return@post
                    }
                    runTask({
                        openHistory.eraseRecency(account)
                        store.clearAccountCaches()
                        store.saveSignedOut(pendingClearAccount = null)
                    }) { result ->
                        result.getOrNull()?.let { snapshot = it }
                        finishForgetting(result.isSuccess)
                    }
                }
            }
        }
    }

    private fun finishForgetting(success: Boolean) {
        forgetting = false
        forgetFailed = !success
        if (success) saveFailed = false
        setState(State.IDLE)
    }

    private fun poll(otp: String?) {
        val challenge = login ?: return
        if (if (otp == null) state != State.SCAN && state != State.VERIFYING else state != State.VERIFY) return
        if (SystemClock.elapsedRealtime() >= loginUntil) {
            stopLogin(Notice.LOGIN_TIMEOUT)
            return
        }
        val request = generation
        if (otp != null) setState(State.VERIFYING)
        runTask({ WeReadWeb.poll(challenge, otp) }) { result ->
            if (request != generation) return@runTask
            if (SystemClock.elapsedRealtime() >= loginUntil) {
                stopLogin(Notice.LOGIN_TIMEOUT)
                return@runTask
            }
            when (val response = result.getOrNull()) {
                is WeReadWeb.Poll.Confirmed -> completeLogin(response.session)
                is WeReadWeb.Poll.Verification -> setState(State.VERIFY, if (response.invalid) Notice.BAD_CODE else null)
                WeReadWeb.Poll.VerificationExpired -> stopLogin(Notice.CODE_EXPIRED)
                WeReadWeb.Poll.RequestRejected -> {
                    if (state == State.SCAN && rejectedPolls < 2) {
                        rejectedPolls++
                        main.postDelayed(nextPoll, 3_000)
                    } else stopLogin(Notice.LOGIN_STATUS_FAILED)
                }
                WeReadWeb.Poll.Waiting -> main.postDelayed(nextPoll, 2_000)
                null -> when (result.exceptionOrNull()) {
                    is WeReadWeb.Rejected -> stopLogin(Notice.LOGIN_STATUS_FAILED)
                    is IOException -> if (otp == null) main.postDelayed(nextPoll, 3_000) else setState(State.VERIFY, Notice.LOGIN_FAILED)
                    else -> stopLogin(Notice.LOGIN_STATUS_FAILED)
                }
            }
        }
    }

    private fun completeLogin(session: WeReadWeb.Session) {
        clearLogin()
        val changedAccount = snapshot.account != session.account
        if (changedAccount) {
            invalidateProfileRequest()
            profile = null
        }
        setState(State.SAVING)
        val after = WeReadSnapshot(session.account, session, snapshot.shelf.takeUnless { changedAccount })
        // Do not show the old account's shelf with new account credentials, even if the sync fails.
        runTask({
            if (changedAccount) {
                store.clearProfile()
                store.clearReadings()
            }
            store.save(after)
            val reopened = store.load().session
            if (reopened?.account != session.account || reopened.cookies != session.cookies) throw IOException()
        }) { result ->
            saveFailed = result.isFailure
            if (snapshot.account != null && changedAccount) {
                WeReadCovers.get(context).clear()
                openHistory.clearRecency()
            }
            forgetFailed = false
            snapshot = after
            setState(State.IDLE)
            // Successful authorization should still open the online shelf if local storage is temporarily unavailable.
            sync(force = true)
        }
    }

    private fun persist(snapshot: WeReadSnapshot, syncFailed: Boolean): SyncResult {
        // A storage problem must not take the currently loaded bookshelf away.
        val saved = try { store.save(snapshot); true } catch (_: Exception) { false }
        return SyncResult(snapshot, syncFailed, saveFailed = !saved)
    }

    private fun clearLogin() {
        generation++
        main.removeCallbacks(nextPoll)
        main.removeCallbacks(expireLogin)
        login = null
        rejectedPolls = 0
        qr = null
    }

    private fun invalidateProfileRequest() {
        profileRequest++
        profileLoading = false
        nextProfileAttempt = 0L
    }

    private fun setState(value: State, message: Notice? = null) {
        state = value
        notice = message
        if (readingAccount != snapshot.account) {
            main.removeCallbacks(writeReadings)
            readingsDirty = false
            readingSubscription?.let { hideReading(it.owner) }
            readingAccount = snapshot.account
            readingCache.evictAll()
            readingRejectedSession = null
        }
        observers.toList().forEach { it() }
        loadNextReading()
    }

    private fun <T> runTask(task: () -> T, executor: Executor = worker, completion: (Result<T>) -> Unit) {
        executor.execute {
            val result = try { Result.success(task()) } catch (e: Exception) { Result.failure(e) }
            main.post { completion(result) }
        }
    }

    companion object {
        private val LOGIN_STATES = setOf(State.STARTING_LOGIN, State.SCAN, State.VERIFY, State.VERIFYING)
        private var instance: WeReadController? = null
        fun get(context: Context): WeReadController = instance ?: WeReadController(context.applicationContext).also { instance = it }
    }
}
