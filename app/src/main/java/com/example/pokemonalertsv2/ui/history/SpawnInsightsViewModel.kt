package com.example.pokemonalertsv2.ui.history

import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.util.AppText
import android.app.Application
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pokemonalertsv2.data.FilterCatalogRepository
import com.example.pokemonalertsv2.data.PokemonAlertsRepository
import com.example.pokemonalertsv2.data.insights.SpawnActivity
import com.example.pokemonalertsv2.data.insights.SpawnDayDetail
import com.example.pokemonalertsv2.data.insights.SpawnHourResponse
import com.example.pokemonalertsv2.data.insights.defaultHour
import com.example.pokemonalertsv2.data.insights.SpawnInsights
import com.example.pokemonalertsv2.data.insights.SpawnSpeciesResponse
import kotlinx.coroutines.delay
import com.example.pokemonalertsv2.data.insights.buildSpawnInsights
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** How far back to look. Kept short: these are the windows worth walking on. */
enum class InsightsRange(private val labelRes: Int, val days: Long) {
    LAST_7(R.string.history_7_days, 7),
    LAST_30(R.string.history_30_days, 30),
    LAST_90(R.string.history_90_days, 90);

    /** Read on every access, so a language switch shows at once. */
    val label: String get() = AppText.get(labelRes)
}

/** Insights has two tabs: a species' alert history, and what the live scanner saw spawn. */
enum class InsightsTab(private val labelRes: Int) {
    ALERTS(R.string.history_alerts),
    SPAWNS(R.string.history_spawns);

    /** Read on every access, so a language switch shows at once. */
    val label: String get() = AppText.get(labelRes)
}

/** Spawn-tab windows; the server keeps sightings for 30 days. */
enum class SpawnRange(private val labelRes: Int, val days: Int) {
    TODAY(R.string.alerts_today, 1),
    LAST_7(R.string.history_7_days, 7),
    LAST_14(R.string.history_14_days, 14),
    LAST_30(R.string.history_30_days, 30);

    /** Read on every access, so a language switch shows at once. */
    val label: String get() = AppText.get(labelRes)
}

@Immutable
data class SpawnActivityUiState(
    val range: SpawnRange = SpawnRange.LAST_14,
    /** Null means every area. */
    val area: String? = null,
    val isLoading: Boolean = false,
    val activity: SpawnActivity? = null,
    val errorMessage: String? = null,
    /** Species search inside the range and area; blank shows the plain ranking. */
    val search: String = "",
    /** One day of the range to list species for, or null for the whole range. */
    val day: String? = null,
    /** The species list for [search] and/or [day]; null while neither is set. */
    val searchResult: SpawnSpeciesResponse? = null,
    val isSearching: Boolean = false,
    val searchError: String? = null,
    /** The day opened under the chart, hour by hour; today until another column is tapped. */
    val detailDay: String? = null,
    val dayDetail: SpawnDayDetail? = null,
    val isDayLoading: Boolean = false,
    val dayError: String? = null,
    /** The hour opened in that day, by its start (epoch millis). */
    val hourStart: Long? = null,
    val hourDetail: SpawnHourResponse? = null,
    val isHourLoading: Boolean = false,
    val hourError: String? = null
)

@Immutable
data class SpawnInsightsUiState(
    val tab: InsightsTab = InsightsTab.ALERTS,
    val spawns: SpawnActivityUiState = SpawnActivityUiState(),
    val query: String = "",
    /** Species that had alerts inside the server's own window, by name: the picker's list. */
    val knownSpecies: List<String> = emptyList(),
    val range: InsightsRange = InsightsRange.LAST_90,
    val isLoading: Boolean = false,
    val insights: SpawnInsights? = null,
    val errorMessage: String? = null,
    val hasRun: Boolean = false
)

class SpawnInsightsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PokemonAlertsRepository.create(application)
    private val catalog = FilterCatalogRepository.getInstance(application)

    private val _uiState = MutableStateFlow(SpawnInsightsUiState())
    val uiState: StateFlow<SpawnInsightsUiState> = _uiState

    private var loadJob: Job? = null
    private var spawnJob: Job? = null
    private var searchJob: Job? = null
    private var dayJob: Job? = null
    private var hourJob: Job? = null

    init {
        catalog.cached()?.let { cached -> _uiState.update { it.copy(knownSpecies = cached.spawnSpecies.sorted()) } }
        viewModelScope.launch {
            // Best effort: without it the picker still takes any typed name.
            runCatching { catalog.refresh() }
                .onSuccess { fresh -> _uiState.update { it.copy(knownSpecies = fresh.spawnSpecies.sorted()) } }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    /** Looks one species up right away. */
    fun pick(species: String) {
        _uiState.update { it.copy(query = species.trim(), insights = null) }
        run()
    }

    fun setRange(range: InsightsRange) {
        _uiState.update { it.copy(range = range) }
        if (_uiState.value.query.isNotBlank()) run()
    }

    fun setTab(tab: InsightsTab) {
        _uiState.update { it.copy(tab = tab) }
        val spawns = _uiState.value.spawns
        if (tab == InsightsTab.SPAWNS && spawns.activity == null && !spawns.isLoading) loadSpawns()
    }

    fun setSpawnRange(range: SpawnRange) {
        // A picked day may not be in the new range; start the new range whole.
        _uiState.update { it.copy(spawns = it.spawns.copy(range = range, day = null)) }
        loadSpawns()
    }

    fun setSpawnArea(area: String?) {
        _uiState.update { it.copy(spawns = it.spawns.copy(area = area)) }
        loadSpawns()
    }

    fun setSpawnDay(day: String?) {
        _uiState.update { it.copy(spawns = it.spawns.copy(day = day, searchResult = null)) }
        runSearch(debounce = false)
    }

    fun setSpawnSearch(text: String) {
        _uiState.update { it.copy(spawns = it.spawns.copy(search = text.take(50))) }
        runSearch(debounce = true)
    }

    /** Searches answer from the server's cached counts, so typing only waits out a short debounce. */
    private fun runSearch(debounce: Boolean) {
        searchJob?.cancel()
        val spawns = _uiState.value.spawns
        val query = spawns.search.trim()
        if (query.isEmpty() && spawns.day == null) {
            _uiState.update { it.copy(spawns = it.spawns.copy(searchResult = null, isSearching = false, searchError = null)) }
            return
        }
        searchJob = viewModelScope.launch {
            if (debounce) delay(SEARCH_DEBOUNCE_MS)
            _uiState.update { it.copy(spawns = it.spawns.copy(isSearching = true, searchError = null)) }
            runCatching {
                repository.searchSpawnSpecies(
                    days = spawns.range.days,
                    area = spawns.area,
                    query = query.ifEmpty { null },
                    day = spawns.day
                )
            }
                .onSuccess { result ->
                    _uiState.update { it.copy(spawns = it.spawns.copy(isSearching = false, searchResult = result)) }
                }
                .onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                    Log.e(TAG, "Spawn species search failed", throwable)
                    _uiState.update {
                        it.copy(spawns = it.spawns.copy(isSearching = false, searchError = throwable.localizedMessage ?: "Search failed"))
                    }
                }
        }
    }

    fun loadSpawns() {
        runSearch(debounce = false)
        val spawns = _uiState.value.spawns
        spawnJob?.cancel()
        _uiState.update { it.copy(spawns = it.spawns.copy(isLoading = true, errorMessage = null)) }
        spawnJob = viewModelScope.launch {
            runCatching { repository.fetchSpawnActivity(days = spawns.range.days, area = spawns.area) }
                .onSuccess { activity ->
                    _uiState.update { it.copy(spawns = it.spawns.copy(isLoading = false, activity = activity)) }
                    // Keep the day someone was looking at while it is in range; otherwise open today.
                    val days = activity.days.days
                    val current = _uiState.value.spawns.detailDay
                    days.lastOrNull()?.let { today -> openDay(if (current != null && current in days) current else today, keepHour = true) }
                }
                .onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                    Log.e(TAG, "Spawn activity load failed", throwable)
                    _uiState.update {
                        it.copy(
                            spawns = it.spawns.copy(
                                isLoading = false,
                                errorMessage = throwable.localizedMessage ?: "Couldn't load spawn activity"
                            )
                        )
                    }
                }
        }
    }

    /** Opens one day under the chart: its hours and alerts, then the hour kept or the day's default one. */
    fun openDay(day: String, keepHour: Boolean = false) {
        val before = _uiState.value.spawns
        val area = before.area
        val sameDay = before.detailDay == day
        dayJob?.cancel()
        hourJob?.cancel()
        _uiState.update {
            it.copy(spawns = it.spawns.copy(detailDay = day, isDayLoading = true, dayError = null,
                dayDetail = if (sameDay) it.spawns.dayDetail else null,
                hourStart = if (sameDay && keepHour) it.spawns.hourStart else null,
                hourDetail = if (sameDay && keepHour) it.spawns.hourDetail else null))
        }
        dayJob = viewModelScope.launch {
            runCatching { repository.fetchSpawnDay(day = day, area = area) }
                .onSuccess { detail ->
                    val isToday = _uiState.value.spawns.activity?.days?.days?.lastOrNull() == day
                    val kept = _uiState.value.spawns.hourStart?.takeIf { start -> detail.spawns.hours.any { it.start == start } }
                    _uiState.update { it.copy(spawns = it.spawns.copy(isDayLoading = false, dayDetail = detail)) }
                    (kept ?: defaultHour(detail.spawns, isToday))?.let { openHour(it, force = true) }
                }
                .onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                    Log.e(TAG, "Spawn day load failed", throwable)
                    _uiState.update {
                        it.copy(spawns = it.spawns.copy(isDayLoading = false, dayError = throwable.localizedMessage ?: "Couldn't load this day"))
                    }
                }
        }
    }

    /** Opens one hour of the open day: its species and where its spawnpoints are. */
    fun openHour(start: Long, force: Boolean = false) {
        if (!force && _uiState.value.spawns.hourStart == start) return
        val area = _uiState.value.spawns.area
        hourJob?.cancel()
        _uiState.update { it.copy(spawns = it.spawns.copy(hourStart = start, isHourLoading = true, hourError = null)) }
        hourJob = viewModelScope.launch {
            runCatching { repository.fetchSpawnHour(start = start, area = area) }
                .onSuccess { hour ->
                    _uiState.update { it.copy(spawns = it.spawns.copy(isHourLoading = false, hourDetail = hour)) }
                }
                .onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                    Log.e(TAG, "Spawn hour load failed", throwable)
                    _uiState.update {
                        it.copy(spawns = it.spawns.copy(isHourLoading = false, hourError = throwable.localizedMessage ?: "Couldn't load this hour"))
                    }
                }
        }
    }

    /** Starts from the species the History tab was searching for, or from the picker without one. */
    fun seed(query: String) {
        if (query.isNotBlank()) pick(query) else {
            loadJob?.cancel()
            _uiState.update { it.copy(query = "", insights = null, isLoading = false, errorMessage = null) }
        }
    }

    private fun run() {
        val state = _uiState.value
        val today = LocalDate.now()
        val start = today.minusDays(state.range.days - 1)

        loadJob?.cancel()
        _uiState.update { it.copy(isLoading = true, errorMessage = null, hasRun = true) }
        loadJob = viewModelScope.launch {
            runCatching {
                val history = repository.fetchInsightsHistory(
                    startDate = start.format(DATE),
                    endDate = today.format(DATE),
                    q = state.query.trim().takeIf { it.isNotEmpty() }
                )
                // Bucketing a few thousand rows is cheap but not free, and it has
                // no business happening on the frame the user is scrolling.
                withContext(Dispatchers.Default) {
                    // The server searches inside names, so "Abra" also brings Kadabra.
                    val exact = history.alerts.filter { it.pokemon.equals(state.query.trim(), ignoreCase = true) }
                    val rows = if (exact.isEmpty()) history else history.copy(alerts = exact)
                    buildSpawnInsights(rows, windowDays = state.range.days.toInt())
                }
            }.onSuccess { insights ->
                _uiState.update { it.copy(isLoading = false, insights = insights) }
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                Log.e(TAG, "Insights load failed", throwable)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = throwable.localizedMessage ?: "Couldn't load insights"
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "SpawnInsightsVM"
        const val SEARCH_DEBOUNCE_MS = 300L
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    }
}
