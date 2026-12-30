package com.example.pokemonalertsv2.nests

import android.app.Application
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pokemonalertsv2.data.PokemonAlertsRepository
import com.example.pokemonalertsv2.data.insights.NestSpecies
import com.example.pokemonalertsv2.data.insights.PlacesRange
import com.example.pokemonalertsv2.data.insights.SpawnNest
import com.example.pokemonalertsv2.data.insights.SpawnNestsResponse
import com.example.pokemonalertsv2.data.insights.SpawnPlacesResponse
import com.example.pokemonalertsv2.data.insights.placesRangeDays
import com.example.pokemonalertsv2.data.insights.rotationOfDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

enum class NestLoadError { FAILED, NOT_ON_SERVER }

/** One species over a stretch of days: its spawnpoints on the map and its count per day. */
@Immutable
data class SpeciesPlaces(
    val species: NestSpecies,
    val range: PlacesRange = PlacesRange.ROTATION,
    /** First and last day shown; set at once when picked, before the places for it have arrived. */
    val days: Pair<String, String>? = null,
    val places: SpawnPlacesResponse? = null,
    val loading: Boolean = true,
    val error: NestLoadError? = null,
    /** This species' nests in the rotation the last shown day belongs to. */
    val nests: List<SpawnNest> = emptyList()
)

@Immutable
data class NestMapUiState(
    val loading: Boolean = true,
    val error: NestLoadError? = null,
    /** The newest rotation known; it says which others there are. */
    val newest: SpawnNestsResponse? = null,
    /** The rotation on the map, the newest one unless another was picked. */
    val shown: SpawnNestsResponse? = null,
    val selected: SpawnNest? = null,
    val species: SpeciesPlaces? = null,
    val search: String = "",
    val searchResults: List<NestSpecies>? = null,
    val searchFailed: Boolean = false
)

class NestMapViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = PokemonAlertsRepository.create(application)
    private val _uiState = MutableStateFlow(NestMapUiState())
    val uiState: StateFlow<NestMapUiState> = _uiState

    private val rotations = mutableMapOf<String, SpawnNestsResponse>()
    private var nestJob: Job? = null
    private var placesJob: Job? = null
    private var searchJob: Job? = null

    init { load() }

    fun load() = loadRotation(null)

    /** Shows the nests of another rotation, by its first day; null is the newest. */
    fun loadRotation(rotation: String?) {
        nestJob?.cancel()
        _uiState.update { it.copy(loading = true, error = null, selected = null) }
        nestJob = viewModelScope.launch {
            attempt({ nestsOf(rotation) }, { error -> _uiState.update { it.copy(loading = false, error = error) } }) { nests ->
                _uiState.update { it.copy(loading = false, shown = nests, newest = if (rotation == null) nests else it.newest) }
            }
        }
    }

    fun select(nestId: String?) = _uiState.update { state ->
        state.copy(selected = nestId?.let { id -> (state.species?.nests.orEmpty() + state.shown?.nests.orEmpty()).firstOrNull { it.id == id } })
    }

    fun openSpecies(species: NestSpecies) {
        // Until the first day after a change is counted, the newest nests known are the last ones.
        val newest = _uiState.value.newest
        val range = if (newest?.rotation == newest?.current) PlacesRange.ROTATION else PlacesRange.LAST_ROTATION
        _uiState.update { it.copy(species = SpeciesPlaces(species, range), selected = null) }
        // The server keeps the days, so the first request only says where the rotation starts.
        loadPlaces(_uiState.value.newest?.rotation, null)
    }

    fun closeSpecies() {
        placesJob?.cancel()
        _uiState.update { it.copy(species = null, selected = null) }
    }

    fun setRange(range: PlacesRange) {
        val open = _uiState.value.species ?: return
        val kept = open.places?.days?.map { it.day }.orEmpty()
        val days = placesRangeDays(range, kept, _uiState.value.newest?.current) ?: return
        show(range, days)
    }

    fun setDays(first: String, last: String) = show(PlacesRange.CUSTOM, first to last)

    fun retryPlaces() {
        val open = _uiState.value.species ?: return
        loadPlaces(open.days?.first ?: _uiState.value.newest?.rotation, open.days?.second)
    }

    private fun show(range: PlacesRange, days: Pair<String, String>) {
        _uiState.update { it.copy(selected = null, species = it.species?.copy(range = range, days = days)) }
        loadPlaces(days.first, days.second)
    }

    private fun loadPlaces(from: String?, to: String?) {
        val species = _uiState.value.species?.species ?: return
        fun change(edit: (SpeciesPlaces) -> SpeciesPlaces) =
            _uiState.update { state -> state.copy(species = state.species?.takeIf { it.species == species }?.let(edit) ?: state.species) }
        placesJob?.cancel()
        change { it.copy(loading = true, error = null) }
        placesJob = viewModelScope.launch {
            attempt({
                val places = repository.fetchSpawnPlaces(species.pokemonId, from, to)
                val rotation = places.to?.let { rotationOfDay(it, _uiState.value.newest?.rotations.orEmpty()) }
                places to rotation?.let { nestsOf(it).nests }.orEmpty().filter { it.pokemonId == species.pokemonId }
            }, { error -> change { it.copy(loading = false, error = error) } }) { (places, nests) ->
                change {
                    val days = it.days ?: placesRangeDays(it.range, places.days.map { day -> day.day }, _uiState.value.newest?.current)
                    it.copy(loading = false, places = places, nests = nests, days = days)
                }
            }
        }
    }

    fun search(text: String) {
        _uiState.update { it.copy(search = text.take(50), searchFailed = false) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (text.isNotBlank()) delay(SEARCH_DEBOUNCE_MS)
            attempt({ repository.searchSpawnSpecies(days = 30, area = null, query = text.trim().ifEmpty { null }, day = null) },
                { _uiState.update { it.copy(searchFailed = true) } }) { found ->
                // Forms of one species spawn together; the most seen one stands for them.
                val species = found.species.distinctBy { it.pokemonId }.map { NestSpecies(it.pokemonId, it.name ?: "#${it.pokemonId}", it.thumbnailUrl) }
                _uiState.update { it.copy(searchResults = species) }
            }
        }
    }

    private suspend fun nestsOf(rotation: String?): SpawnNestsResponse =
        rotations[rotation] ?: repository.fetchSpawnNests(rotation).also { nests -> nests.rotation?.let { rotations[it] = nests } }

    private suspend fun <T> attempt(load: suspend () -> T, failed: (NestLoadError) -> Unit, done: (T) -> Unit) {
        runCatching { load() }.onSuccess(done).onFailure { error ->
            if (error is CancellationException) throw error
            Log.e(TAG, "Loading nests failed", error)
            // A server from before nests answers these paths with 404.
            failed(if ((error as? HttpException)?.code() == 404) NestLoadError.NOT_ON_SERVER else NestLoadError.FAILED)
        }
    }

    private companion object {
        const val TAG = "NestMapVM"
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}
