package com.example.pokemonalertsv2.data

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.example.pokemonalertsv2.data.database.AlertDao
import com.example.pokemonalertsv2.data.database.AppDatabase
import com.example.pokemonalertsv2.data.database.HistoryAlertDao
import com.example.pokemonalertsv2.data.database.toDomain
import com.example.pokemonalertsv2.data.database.toEntity
import com.example.pokemonalertsv2.data.database.toHistoryEntity
import com.example.pokemonalertsv2.util.TimeUtils
import com.example.pokemonalertsv2.data.insights.InsightsHistory
import com.example.pokemonalertsv2.data.insights.SpawnActivity
import com.example.pokemonalertsv2.data.insights.SpawnDayDetail
import com.example.pokemonalertsv2.data.insights.SpawnHourResponse
import com.example.pokemonalertsv2.data.insights.SpawnNestsResponse
import com.example.pokemonalertsv2.data.insights.SpawnPlacesResponse
import com.example.pokemonalertsv2.data.insights.SpawnSpeciesResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

class PokemonAlertsRepository @VisibleForTesting internal constructor(
    private val service: PokemonAlertsService,
    private val preferences: AlertPreferencesStore,
    private val alertDao: AlertDao,
    private val historyAlertDao: HistoryAlertDao,
    private val clock: () -> Long = System::currentTimeMillis
) {
    
    // Expose preferences for notification settings and other UI needs
    val alertPreferences: AlertPreferencesStore get() = preferences

    val alerts: Flow<List<PokemonAlert>> = alertDao.observeAllAlerts().map { entities ->
        entities.map { it.toDomain() }.filterNot { it.isInvalidated }
    }.flowOn(Dispatchers.Default)

    /**
     * Returns the current list of alerts from the local database without triggering a network call.
     */
    suspend fun getLocalAlerts(): List<PokemonAlert> {
        return alertDao.getAllAlerts().map { it.toDomain() }.filterNot { it.isInvalidated }
    }

    /**
     * Fetches alerts from the API and updates the local database.
     * Returns the fresh list for callers who need it immediately (like WorkManager),
     * but UI should generally observe [alerts].
     */
    suspend fun fetchAlerts(): List<PokemonAlert> {
        if (!fetchMutex.tryLock()) {
            return getLocalAlerts()
        }

        return try {
            val cursor = preferences.getAlertSyncCursor()
            // Cursor 0 on a first run: the server answers with everything, and
            // [firstSync] below makes that a replace rather than an upsert, so
            // a cache of unknown provenance cannot survive.
            val response = service.getPokemonAlerts(
                since = cursor.revision ?: 0L,
                etag = cursor.etag
            )

            if (response.code() == NOT_MODIFIED) {
                // Nothing changed server-side: no body to parse and no cache to
                // rewrite. This is what a scheduled poll almost always gets.
                // The local expiry sweep still runs — it guards against clock
                // skew between this device and the server's own timers, which a
                // 304 says nothing about.
                clearExpiredAlertsLocked()
                return getLocalAlerts()
            }

            val body = response.body()
            if (!response.isSuccessful || body == null) {
                throw IllegalStateException("Alert sync failed with HTTP ${response.code()}")
            }

            val firstSync = cursor.revision == null
            val upserts = body.alerts.filterNot { it.isInvalidated }
            if (body.full || firstSync) {
                alertDao.replaceAll(upserts.map { it.toEntity() })
            } else {
                if (upserts.isNotEmpty()) alertDao.insertAlerts(upserts.map { it.toEntity() })
                // Invalidated alerts arrive as upserts, not removals: the server
                // still holds them, it has just marked them dead.
                val goneUniqueIds = body.removed.map { it.uniqueId } +
                    body.alerts.filter { it.isInvalidated }.map { it.uniqueId }
                if (goneUniqueIds.isNotEmpty()) alertDao.deleteByUniqueIds(goneUniqueIds.distinct())
            }

            clearExpiredAlertsLocked()
            // A fresh install's first sync returns everything already live. Those alerts
            // were there before the user arrived, so they are the baseline rather than news:
            // without this the first poll posted a notification for every one of them.
            // Only when nothing was ever seen, so a cursor reset on a used install still
            // notifies what it genuinely missed.
            if (firstSync && preferences.getSeenAlerts().isEmpty()) {
                markAlertsAsSeen(upserts.filterNot { it.isLiveSighting })
            }
            // Written only after the cache has actually been updated: a crash
            // between the two would otherwise advance the cursor past changes
            // that were never applied.
            preferences.updateAlertSyncCursor(
                AlertSyncCursor(revision = body.revision, etag = response.headers()[ETAG_HEADER])
            )
            getLocalAlerts()
        } finally {
            fetchMutex.unlock()
        }
    }

    /** Reads durable weather for [area], including the server freshness flag. */
    suspend fun getCurrentWeather(area: String): CurrentWeatherResponse {
        val normalizedArea = area.trim()
        require(normalizedArea.isNotEmpty()) { "Area must not be blank" }
        return service.getCurrentWeather(normalizedArea)
    }

    /**
     * Stores a pushed alert. Weather changes remove their affected active alerts
     * in the same Room transaction as the weather alert upsert.
     *
     * Serialized with [fetchAlerts] on [fetchMutex]: a sync's read-then-replaceAll
     * must never run between this method's read of the cache and its write, or the
     * freshly pushed alert would be wiped.
     *
     * @return unique IDs removed from the active cache.
     */
    suspend fun processIncomingAlert(alert: PokemonAlert): Set<String> = fetchMutex.withLock {
        processIncomingAlertLocked(alert)
    }

    private suspend fun processIncomingAlertLocked(alert: PokemonAlert): Set<String> {
        if (alert.isInvalidated) {
            alertDao.deleteAlert(alert.uniqueId, alert.id)
            return emptySet()
        }

        // A full alert that superseded a live sighting takes its place at once; a poll would
        // otherwise show both until the next delta carries the removal.
        alert.replacesAlertId?.takeIf { it != alert.id }?.let { replacedId ->
            alertDao.deleteAlert("server-$replacedId", replacedId)
        }

        if (!alert.isWeatherChange || alert.affectedAlerts.isEmpty()) {
            alertDao.insertAlerts(listOf(alert.toEntity()))
            return emptySet()
        }

        val affectedUniqueIds = alertDao.replaceAffectedWithWeather(
            weatherAlert = alert.toEntity(),
            affectedAlerts = alert.affectedAlerts
        )
        return affectedUniqueIds.toSet()
    }

    // ── History (offline-first with pagination + server-side filtering) ──

    /** Observe the locally-cached history alerts (Room). */
    val historyAlerts: Flow<List<PokemonAlert>> =
        historyAlertDao.observeAll().map { entities -> entities.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    /**
     * Replaces the local history cache with the first page from the API.
     * Supports server-side date filtering via the [date] param (YYYY-MM-DD).
     */
    suspend fun refreshHistory(
        pageSize: Int,
        date: String? = null,
        type: String? = null,
        q: String? = null,
        area: String? = null
    ): HistoryResponse {
        val response = service.getHistoryPaged(
            limit = pageSize,
            offset = 0,
            date = date,
            type = type,
            q = normalizedHistoryQuery(q),
            area = area
        )
        historyAlertDao.replaceAll(response.data.map { it.toHistoryEntity() })
        return response
    }

    /**
     * Fetches the next page of history and appends it to the local cache.
     * Returns the raw [HistoryResponse] for pagination bookkeeping.
     */
    suspend fun fetchHistoryPage(
        limit: Int,
        offset: Int,
        date: String? = null,
        type: String? = null,
        q: String? = null,
        area: String? = null
    ): HistoryResponse {
        val response = service.getHistoryPaged(
            limit = limit,
            offset = offset,
            date = date,
            type = type,
            q = normalizedHistoryQuery(q),
            area = area
        )
        historyAlertDao.insertAll(response.data.map { it.toHistoryEntity() })
        return response
    }

    /**
     * Reads a date range of history for aggregation, in memory only.
     *
     * Deliberately does **not** touch [historyAlertDao]: that table is the History
     * tab's list, and [refreshHistory] replaces it wholesale, so caching an
     * insights query here would silently rewrite what the user is looking at.
     *
     * Paged rather than hitting `api/history/all` because the answer is unbounded
     * — a month of quests is tens of thousands of rows — and a cap the caller can
     * see beats an unbounded response it cannot.
     */
    /** The Spawns insights tab: daily active spawnpoints and species counts, fetched in parallel. */
    suspend fun fetchSpawnActivity(days: Int, area: String?): SpawnActivity = coroutineScope {
        val activity = async { service.getSpawnActivityDays(days = days, area = area) }
        val species = async { service.getSpawnSpecies(days = days, area = area) }
        SpawnActivity(days = activity.await(), species = species.await())
    }

    /** Species for one day and/or matching a search; either may be null, not both. */
    suspend fun searchSpawnSpecies(days: Int, area: String?, query: String?, day: String?): SpawnSpeciesResponse =
        service.getSpawnSpecies(days = days, area = area, q = query, day = day)

    /** A day opened on the Spawns tab: its hours and its alerts in parallel. Alerts failing leaves the hours. */
    suspend fun fetchSpawnDay(day: String, area: String?): SpawnDayDetail = coroutineScope {
        val spawns = async { service.getSpawnDay(day = day, area = area) }
        val alerts = async {
            try { service.getAlertHours(day) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        }
        SpawnDayDetail(spawns = spawns.await(), alerts = alerts.await())
    }

    suspend fun fetchSpawnHour(start: Long, area: String?): SpawnHourResponse = service.getSpawnHour(start = start, area = area)

    suspend fun fetchSpawnNests(rotation: String?): SpawnNestsResponse = service.getSpawnNests(rotation)

    suspend fun fetchSpawnPlaces(pokemonId: Int, from: String?, to: String?): SpawnPlacesResponse =
        service.getSpawnPlaces(pokemonId = pokemonId, from = from, to = to)

    suspend fun fetchInsightsHistory(
        startDate: String,
        endDate: String,
        type: String? = null,
        q: String? = null,
        maxRows: Int = INSIGHTS_MAX_ROWS,
        pageSize: Int = INSIGHTS_PAGE_SIZE
    ): InsightsHistory {
        val rows = mutableListOf<PokemonAlert>()
        var offset = 0
        var total = Int.MAX_VALUE
        while (rows.size < maxRows && offset < total) {
            val response = service.getHistoryPaged(
                limit = minOf(pageSize, maxRows - rows.size),
                offset = offset,
                type = type,
                startDate = startDate,
                endDate = endDate,
                q = normalizedHistoryQuery(q)
            )
            if (response.data.isEmpty()) break
            rows += response.data
            total = response.total ?: rows.size
            offset = (response.offset ?: offset) + response.data.size
        }
        return InsightsHistory(
            alerts = rows,
            hitCap = rows.size >= maxRows && rows.size < total
        )
    }

    /**
     * Every history row matching the History tab's filters, paged 500 at a time, for export.
     * Stops at [maxRows]; [ExportedHistory.hitCap] says whether there was more.
     */
    suspend fun fetchHistoryForExport(
        date: String?,
        type: String?,
        q: String?,
        area: String?,
        maxRows: Int = EXPORT_MAX_ROWS
    ): ExportedHistory {
        val rows = mutableListOf<PokemonAlert>()
        var offset = 0
        var total = Int.MAX_VALUE
        while (rows.size < maxRows && offset < total) {
            val response = service.getHistoryPaged(
                limit = minOf(INSIGHTS_PAGE_SIZE, maxRows - rows.size),
                offset = offset,
                type = type,
                date = date,
                q = normalizedHistoryQuery(q),
                area = area
            )
            if (response.data.isEmpty()) break
            rows += response.data
            total = response.total ?: rows.size
            offset = (response.offset ?: offset) + response.data.size
        }
        return ExportedHistory(rows, hitCap = rows.size >= maxRows && rows.size < total)
    }

    data class ExportedHistory(val alerts: List<PokemonAlert>, val hitCap: Boolean)

    private fun normalizedHistoryQuery(q: String?): String? = q?.trim()?.takeIf { it.isNotEmpty() }

    /** Wipes the local history cache (e.g. on logout / data-reset). */
    suspend fun clearHistoryCache() {
        historyAlertDao.clearAll()
    }

    // ── Server statistics ────────────────────────────────────────────────

    /** Fetches all-time stats, or stats scoped to [date] when provided. */
    suspend fun getTotalStats(date: String? = null): TotalStatsResponse {
        return service.getTotalStats(date = date)
    }
    
    /**
     * Clears expired alerts from the database. Serialized on [fetchMutex] so a
     * concurrent push or sync cannot be wiped by the read-then-replace below.
     */
    suspend fun clearExpiredAlerts(nowMillis: Long = System.currentTimeMillis()) {
        fetchMutex.withLock { clearExpiredAlertsLocked(nowMillis) }
    }

    /**
     * [clearExpiredAlerts] for paths that run per push or per widget redraw. The sweep decodes the
     * whole table, and an expired row is harmless for a minute: every reader checks the end time.
     * The window is process-wide because repositories are created per call.
     */
    suspend fun clearExpiredAlertsThrottled(nowMillis: Long = System.currentTimeMillis()) {
        val last = lastExpirySweepMillis.get()
        if (!isExpirySweepDue(last, nowMillis) || !lastExpirySweepMillis.compareAndSet(last, nowMillis)) return
        clearExpiredAlerts(nowMillis)
    }

    /** Marks every cached alert seen, so a later background sync does not notify them. */
    suspend fun markCachedAlertsAsSeen() {
        markAlertsAsSeen(getLocalAlerts().filterNot { it.isLiveSighting })
    }

    private suspend fun clearExpiredAlertsLocked(nowMillis: Long = System.currentTimeMillis()) {
        val cachedAlerts = alertDao.getAllAlerts()
        val activeAlerts = cachedAlerts.filter { entity ->
            val endMillis = TimeUtils.parseEndTimeToMillis(entity.endTime)
            // The columns behind isInvalidated: toDomain() would JSON-decode every row for them.
            val invalidated = entity.invalidatedAt != null ||
                entity.invalidationReason != null ||
                entity.invalidatedByAlertId != null
            !invalidated && (endMillis == null || endMillis > nowMillis)
        }
        if (activeAlerts.size != cachedAlerts.size) {
            alertDao.replaceAll(activeAlerts)
        }
    }

    /**
     * Returns alerts not yet marked as seen. Guarded by [seenMutex] together with
     * [markAlertsAsSeen]: both are read-modify-write cycles over the same DataStore
     * set, and the FCM path and poll worker can run concurrently on different
     * repository instances.
     */
    suspend fun detectNewAlerts(alerts: List<PokemonAlert>): List<PokemonAlert> {
        if (alerts.isEmpty()) return emptyList()
        return seenMutex.withLock {
            val seen = preferences.getSeenAlerts()
            alerts.filter { alert -> alert.seenKeys().none { it in seen } }
        }
    }

    /**
     * Remembers [alerts] until each one ends. Pruning by expiry, never by count:
     * a count cap forgot all-day quests once enough newer alerts arrived, and the
     * next sync, which checks every cached alert, notified them again.
     */
    suspend fun markAlertsAsSeen(alerts: Collection<PokemonAlert>) {
        if (alerts.isEmpty()) return
        seenMutex.withLock {
            val now = clock()
            val updated = preferences.getSeenAlerts().filterTo(LinkedHashMap()) { (_, expiry) -> expiry > now }
            alerts.forEach { alert ->
                val expiry = seenExpiry(alert, now)
                alert.seenKeys().forEach { key -> updated[key] = maxOf(expiry, updated[key] ?: 0L) }
            }
            preferences.updateSeenAlerts(updated)
        }
    }

    private fun seenExpiry(alert: PokemonAlert, now: Long): Long {
        val end = TimeUtils.parseEndTimeToMillis(alert.endTime) ?: return now + UNKNOWN_END_SEEN_MILLIS
        // The margin covers clock skew and a late duplicate push for an alert that just ended.
        return maxOf(end, now) + SEEN_EXPIRY_MARGIN_MILLIS
    }

    fun observeFavorites(): Flow<Set<String>> = preferences.favoriteAlertIds

    suspend fun toggleFavorite(alertId: String) {
        val current = preferences.getFavoriteAlertIds()
        val updated = if (current.contains(alertId)) {
            current - alertId
        } else {
            current + alertId
        }
        preferences.updateFavoriteAlertIds(updated)
    }

    fun observeThemeMode(): Flow<Int> = preferences.themeMode
    suspend fun setThemeMode(mode: Int) = preferences.updateThemeMode(mode)

    fun observeUseImperialUnits(): Flow<Boolean> = preferences.useImperialUnits
    suspend fun setUseImperialUnits(useImperial: Boolean) = preferences.updateUseImperialUnits(useImperial)

    fun observeOnboardingCompleted(): Flow<Boolean> = preferences.onboardingCompleted
    suspend fun setOnboardingCompleted(completed: Boolean) = preferences.setOnboardingCompleted(completed)

    companion object {
        private const val NOT_MODIFIED = 304

        /**
         * Enough rows for a month of a single species without letting a broad
         * query (every quest, all areas) turn into an unbounded download.
         */
        const val INSIGHTS_MAX_ROWS = 3_000
        const val INSIGHTS_PAGE_SIZE = 500
        const val EXPORT_MAX_ROWS = 5_000
        private const val ETAG_HEADER = "ETag"
        private const val SEEN_EXPIRY_MARGIN_MILLIS = 60 * 60 * 1000L
        private const val UNKNOWN_END_SEEN_MILLIS = 24 * 60 * 60 * 1000L

        private const val EXPIRY_SWEEP_MIN_GAP_MILLIS = 60_000L

        private val fetchMutex = Mutex()
        private val lastExpirySweepMillis = AtomicLong(0L)

        @VisibleForTesting
        internal fun isExpirySweepDue(lastSweepMillis: Long, nowMillis: Long): Boolean =
            nowMillis - lastSweepMillis >= EXPIRY_SWEEP_MIN_GAP_MILLIS

        // Serializes seen-set read-modify-write across repository instances
        // (FCM worker, poll worker, and UI each build their own instance).
        private val seenMutex = Mutex()

        internal fun PokemonAlert.seenKeys(): Set<String> {
            return buildSet {
                id?.let { add("server:$it") }
                add(uniqueId)
            }
        }

        @Volatile
        private var shared: PokemonAlertsRepository? = null

        /** The process-wide repository. It is stateless apart from the shared mutexes above. */
        fun create(context: Context): PokemonAlertsRepository =
            shared ?: synchronized(this) {
                shared ?: run {
                    val appContext = context.applicationContext
                    val database = AppDatabase.getDatabase(appContext)
                    PokemonAlertsRepository(
                        service = PokemonAlertsApi.service,
                        preferences = AlertPreferences(appContext.alertPreferencesDataStore),
                        alertDao = database.alertDao(),
                        historyAlertDao = database.historyAlertDao()
                    ).also { shared = it }
                }
            }
    }
}
