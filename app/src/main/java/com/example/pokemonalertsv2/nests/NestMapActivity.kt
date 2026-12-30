package com.example.pokemonalertsv2.nests

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.gametext.GameNames
import com.example.pokemonalertsv2.data.insights.NestSpecies
import com.example.pokemonalertsv2.data.insights.SpawnNest
import com.example.pokemonalertsv2.ui.theme.PokemonAlertsV2Theme

/** Likely nests on a map, and where one species spawned over a stretch of days, from every wild spawn. */
class NestMapActivity : ComponentActivity() {
    private val viewModel: NestMapViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PokemonAlertsV2Theme(darkTheme = com.example.pokemonalertsv2.ui.theme.rememberAppDarkTheme()) {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                NestMapScreen(state, viewModel, onBack = ::finish)
            }
        }
    }
}

@Composable
private fun NestMapScreen(state: NestMapUiState, model: NestMapViewModel, onBack: () -> Unit) {
    val species = state.species
    val back = {
        when {
            state.selected != null -> model.select(null)
            species != null -> model.closeSpecies()
            else -> onBack()
        }
    }
    BackHandler(enabled = state.selected != null || species != null) { back() }
    var picking by rememberSaveable { mutableStateOf(false) }
    val map: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier) {
            NestMap(state, onNest = { model.select(it) }, Modifier.fillMaxSize())
            // Without anything to show yet the map would open on the whole world.
            if (state.shown?.nests.isNullOrEmpty() && species?.places == null) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer).pointerInput(Unit) { detectTapGestures { } })
            }
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MapPill { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.catchroutes_back)) } }
                SpeciesPill(species?.species, onPick = { picking = true }, onClear = model::closeSpecies)
            }
        }
    }
    val panel: @Composable (Modifier) -> Unit = { modifier ->
        Surface(modifier, color = MaterialTheme.colorScheme.surface) { NestPanel(state, model) }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val panelHeight = maxHeight * 0.42f
        if (maxWidth > maxHeight) {
            Row { map(Modifier.weight(1f).fillMaxHeight()); panel(Modifier.width(380.dp).fillMaxHeight()) }
        } else {
            // One height for every state, so opening a nest does not resize the map under the finger.
            Column { map(Modifier.weight(1f).fillMaxWidth()); panel(Modifier.fillMaxWidth().height(panelHeight)) }
        }
    }
    if (picking) {
        SpeciesSheet(state, onSearch = model::search, onDismiss = { picking = false }) { picking = false; model.openSpecies(it) }
    }
}

@Composable
private fun NestMap(state: NestMapUiState, onNest: (String?) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val look = NestMapLook(colors.background.luminance() < 0.5f, colors.primary.toArgb(), colors.surface.toArgb(), colors.onSurface.toArgb())
    val scope = rememberCoroutineScope()
    val content = remember(state.shown, state.selected, state.species) { mapContent(state) }
    var unavailable by remember { mutableStateOf(false) }
    if (unavailable) {
        Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(R.string.catchroutes_map_unavailable_check_connection)) }
        return
    }
    AndroidView(
        factory = { context -> NestMapView(context, scope, look).also { unavailable = it.unavailable } },
        update = { it.onNest = onNest; it.show(content) },
        onRelease = { it.destroy() },
        modifier = modifier.testTag("nest_map")
    )
}

private fun mapContent(state: NestMapUiState): NestMapContent {
    val selected = state.selected
    val species = state.species
    val points = species?.places?.points ?: selected?.points.orEmpty()
    val nests = if (species != null) species.nests else state.shown?.nests.orEmpty()
    val frame = when {
        selected != null -> selected.id to around(selected)
        species != null -> "species ${species.species.pokemonId}" to
            (if (points.isEmpty()) emptyList() else middleOf(points) + nests.map { listOf(it.latitude, it.longitude) })
        else -> "nests ${state.shown?.rotation}" to nests.map { listOf(it.latitude, it.longitude) }
    }
    return NestMapContent(nests, selected?.id, browsing = species == null && selected == null, points, frame.first, frame.second)
}

/** The nest with some of its surroundings. */
private fun around(nest: SpawnNest): List<List<Double>> {
    val reach = nest.radiusMeters * 1.6 / 111_320
    return listOf(listOf(nest.latitude - reach, nest.longitude - reach), listOf(nest.latitude + reach, nest.longitude + reach))
}

/** Corners around most of the spawnpoints; a few far ones would push the rest into a corner of the map. */
internal fun middleOf(points: List<List<Double>>): List<List<Double>> {
    if (points.isEmpty()) return emptyList()
    fun at(axis: Int, part: Double) = points.map { it[axis] }.sorted().let { it[(it.lastIndex * part).toInt()] }
    return listOf(listOf(at(0, 0.03), at(1, 0.03)), listOf(at(0, 0.97), at(1, 0.97)))
}

@Composable
private fun MapPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp, content = content)

@Composable
private fun SpeciesPill(species: NestSpecies?, onPick: () -> Unit, onClear: () -> Unit) = MapPill {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clickable(onClickLabel = stringResource(R.string.history_pick_species), onClick = onPick)
                .heightIn(min = 48.dp).padding(start = 16.dp, end = if (species == null) 12.dp else 4.dp).testTag("nest_species"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (species != null) {
                AsyncImage(model = species.thumbnailUrl, contentDescription = null, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                species?.let { speciesName(it.name, it.pokemonId) } ?: stringResource(R.string.nests_all_species),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        if (species != null) IconButton(onClick = onClear, modifier = Modifier.testTag("nest_species_clear")) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.nests_show_all_species))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeciesSheet(state: NestMapUiState, onSearch: (String) -> Unit, onDismiss: () -> Unit, onPick: (NestSpecies) -> Unit) {
    LaunchedEffect(Unit) { onSearch("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.8f).padding(horizontal = 20.dp)) {
            OutlinedTextField(
                value = state.search,
                onValueChange = onSearch,
                placeholder = { Text(stringResource(R.string.history_search_species)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().testTag("nest_species_search")
            )
            val results = state.searchResults
            when {
                state.searchFailed -> Text(stringResource(R.string.nests_failed), Modifier.padding(top = 20.dp), color = MaterialTheme.colorScheme.error)
                results == null -> Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                results.isEmpty() -> Text(stringResource(R.string.nests_no_species, state.search.trim()), Modifier.padding(top = 20.dp))
                else -> LazyColumn(Modifier.padding(top = 8.dp)) {
                    if (state.search.isBlank()) item {
                        Text(stringResource(R.string.nests_most_seen), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                    }
                    items(results, key = { it.pokemonId }) { found ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(found) }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(model = found.thumbnailUrl, contentDescription = null, modifier = Modifier.size(40.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(speciesName(found.name, found.pokemonId), style = MaterialTheme.typography.bodyLarge)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

internal fun speciesName(name: String, pokemonId: Int): String = GameNames.pokemon(name, pokemonId) ?: name

internal fun openInMaps(context: Context, nest: SpawnNest) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.google.com/maps/search/?api=1&query=${nest.latitude},${nest.longitude}".toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.no_maps_app), Toast.LENGTH_SHORT).show()
    }
}
