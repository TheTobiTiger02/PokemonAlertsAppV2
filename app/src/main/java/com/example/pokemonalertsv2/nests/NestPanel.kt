package com.example.pokemonalertsv2.nests

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.pokemonalertsv2.ui.motion.FadeBetween
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.insights.NestSpecies
import com.example.pokemonalertsv2.data.insights.PlacesRange
import com.example.pokemonalertsv2.data.insights.SpawnNest
import com.example.pokemonalertsv2.data.insights.SpawnNestsResponse
import com.example.pokemonalertsv2.data.insights.SpawnPlacesDay
import com.example.pokemonalertsv2.data.insights.placesRangeDays
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the map shows, in words: every nest, the tapped one, or one species over time. */
@Composable
internal fun NestPanel(state: NestMapUiState, model: NestMapViewModel) = FadeBetween(
    state,
    view = { it.selected?.id ?: it.species?.let { species -> species.places == null } ?: Triple(it.error, it.shown == null, it.shown?.rotation == null) },
    modifier = Modifier.fillMaxSize()
) { state ->
    val shown = state.shown
    when {
        state.selected != null -> NestDetails(state.selected, state.species == null, model)
        state.species != null -> SpeciesPanel(state.species, state.newest?.current, model)
        state.error != null -> LoadError(state.error, model::load)
        shown == null -> Loading()
        shown.rotation == null -> Note(stringResource(R.string.nests_none_yet_title), stringResource(R.string.nests_none_yet))
        else -> NestList(shown, state.newest ?: shown, state.loading, model)
    }
}

@Composable
private fun NestList(shown: SpawnNestsResponse, newest: SpawnNestsResponse, loading: Boolean, model: NestMapViewModel) {
    LazyColumn(Modifier.fillMaxSize().testTag("nest_list"), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
        item {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.nests_likely, shown.nests.size, shown.nests.size),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                )
                if (newest.rotations.size > 1) RotationMenu(shown, newest, model::loadRotation)
            }
            Text(
                when {
                    shown.rotation == newest.current -> stringResource(R.string.nests_until, dayWithWeekday(newest.nextChange), shown.days.lastOrNull()?.let(::shortDate).orEmpty())
                    shown.rotation == newest.rotation -> stringResource(R.string.nests_changed, shortDate(newest.current))
                    else -> stringResource(R.string.nests_past)
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        items(shown.nests, key = { it.id }) { nest ->
            NestRow(nest, speciesName(nest.name, nest.pokemonId), nest.thumbnailUrl, placeOf(nest)) { model.select(nest.id) }
        }
    }
}

@Composable
private fun RotationMenu(shown: SpawnNestsResponse, newest: SpawnNestsResponse, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.testTag("nest_rotation")) {
            Text(newest.rotations.firstOrNull { it.start == shown.rotation }?.let { rotationDates(it.start, it.end) }.orEmpty())
            Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(R.string.nests_pick_rotation))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            newest.rotations.forEach { rotation ->
                DropdownMenuItem(text = { Text(rotationDates(rotation.start, rotation.end)) }, onClick = {
                    open = false
                    onPick(rotation.start.takeIf { it != newest.rotation })
                })
            }
        }
    }
}

@Composable
private fun NestRow(nest: SpawnNest, title: String, picture: String?, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).testTag("nest_row"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (picture != null) {
            AsyncImage(model = picture, contentDescription = null, modifier = Modifier.size(44.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(percent(nest), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.nests_of_spawns), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun NestDetails(nest: SpawnNest, offerSpecies: Boolean, model: NestMapViewModel) {
    val context = LocalContext.current
    val name = speciesName(nest.name, nest.pokemonId)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 12.dp).testTag("nest_details")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(model = nest.thumbnailUrl, contentDescription = null, modifier = Modifier.size(56.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(placeOf(nest), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { openInMaps(context, nest) }) {
                Icon(painterResource(R.drawable.ic_navigate), contentDescription = stringResource(R.string.nests_open_in_maps), tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { model.select(null) }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.nests_close)) }
        }
        val numbers = remember { NumberFormat.getIntegerInstance() }
        Text(
            stringResource(R.string.nests_share, numbers.format(nest.count), numbers.format(nest.total), percent(nest), numbers.format(nest.timesUsual)),
            style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp)
        )
        Before(nest, name)
        if (offerSpecies) {
            TextButton(onClick = { model.openSpecies(NestSpecies(nest.pokemonId, nest.name, nest.thumbnailUrl)) },
                contentPadding = PaddingValues(0.dp), modifier = Modifier.padding(top = 4.dp).testTag("nest_where_else")) {
                Text(stringResource(R.string.nests_where_else, name))
            }
        }
    }
}

@Composable
private fun Before(nest: SpawnNest, name: String) {
    val before = nest.before
    val text = when {
        nest.stays == true -> stringResource(R.string.nests_stays, name)
        before != null -> stringResource(R.string.nests_before, speciesName(before.name, before.pokemonId))
        nest.stays == false -> stringResource(R.string.nests_new)
        else -> return
    }
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (before != null) AsyncImage(model = before.thumbnailUrl, contentDescription = null, modifier = Modifier.padding(start = 6.dp).size(28.dp))
    }
}

@Composable
private fun SpeciesPanel(state: SpeciesPlaces, rotation: String?, model: NestMapViewModel) {
    val places = state.places
    if (places == null) {
        if (state.error != null) LoadError(state.error, model::retryPlaces) else Loading()
        return
    }
    val numbers = remember { NumberFormat.getIntegerInstance() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp).testTag("nest_species_panel")) {
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
            Text(
                when (state.nests.size) {
                    0 -> stringResource(R.string.nests_no_nest)
                    1 -> stringResource(R.string.nests_nest_at, placeOf(state.nests.single()))
                    else -> pluralStringResource(R.plurals.nests_likely, state.nests.size, state.nests.size)
                },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            val from = places.from
            val to = places.to
            if (from != null && to != null) Text(
                stringResource(R.string.nests_seen, numbers.format(places.count), numbers.format(places.spawnpoints), dateRange(from, to)),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.error != null) TextButton(onClick = model::retryPlaces, contentPadding = PaddingValues(0.dp)) {
                Text(stringResource(R.string.nests_failed), color = MaterialTheme.colorScheme.error)
            }
            DayBars(places.days, state.days, onPick = model::setDays, modifier = Modifier.padding(top = 14.dp))
        }
        val kept = remember(places.days) { places.days.map { it.day } }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(PlacesRange.ROTATION to R.string.nests_range_rotation, PlacesRange.LAST_ROTATION to R.string.nests_range_last,
                PlacesRange.WEEK to R.string.nests_range_week, PlacesRange.MONTH to R.string.nests_range_month).forEach { (range, label) ->
                if (placesRangeDays(range, kept, rotation) != null) FilterChip(
                    selected = state.range == range, onClick = { model.setRange(range) }, label = { Text(stringResource(label)) },
                    modifier = Modifier.testTag("nest_range_${range.name}")
                )
            }
        }
        if (state.nests.size > 1) Column(Modifier.padding(horizontal = 20.dp)) {
            state.nests.forEach { nest -> NestRow(nest, placeOf(nest), null, stringResource(R.string.nests_times_usual, nest.timesUsual.toString())) { model.select(nest.id) } }
        }
    }
}

/** One bar per kept day. Drag across them, or drag an end, to pick days; a tap picks one. */
@Composable
private fun DayBars(days: List<SpawnPlacesDay>, picked: Pair<String, String>?, onPick: (String, String) -> Unit, modifier: Modifier = Modifier) {
    if (days.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    var dragged by remember(days, picked) { mutableStateOf<IntRange?>(null) }
    val stored = picked?.let { (first, last) -> days.indexOfFirst { it.day >= first }..days.indexOfLast { it.day <= last } }?.takeIf { it.first >= 0 && !it.isEmpty() }
    val selection = dragged ?: stored
    val current by rememberUpdatedState(stored)
    val pick by rememberUpdatedState(onPick)
    val most = days.maxOf { it.count }.coerceAtLeast(1)
    val spoken = selection?.let { stringResource(R.string.nests_chart, dateRange(days[it.first].day, days[it.last].day), days.slice(it).sumOf { day -> day.count }.toString()) }.orEmpty()
    Column(modifier) {
        Canvas(
            Modifier.fillMaxWidth().height(64.dp).testTag("nest_days").semantics { contentDescription = spoken }.pointerInput(days) {
                fun index(x: Float) = (x / size.width * days.size).toInt().coerceIn(0, days.lastIndex)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val start = index(down.position.x)
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (drag == null) {
                        // Lifted without moving is a tap; a vertical move belongs to the scrolling panel.
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        if (up != null && !up.pressed && !up.isConsumed) pick(days[start].day, days[start].day)
                        return@awaitEachGesture
                    }
                    val held = current
                    val anchor = when {
                        held == null -> start
                        held.first < held.last && abs(start - held.first) <= 1 -> held.last
                        held.first < held.last && abs(start - held.last) <= 1 -> held.first
                        else -> start
                    }
                    fun follow(x: Float) { val at = index(x); dragged = minOf(anchor, at)..maxOf(anchor, at) }
                    follow(drag.position.x)
                    val finished = horizontalDrag(drag.id) { change -> follow(change.position.x); change.consume() }
                    val chosen = dragged
                    if (finished && chosen != null) pick(days[chosen.first].day, days[chosen.last].day) else dragged = null
                }
            }
        ) {
            val slot = size.width / days.size
            val bar = slot * 0.72f
            selection?.let {
                drawRoundRect(colors.primary.copy(alpha = 0.12f), Offset(it.first * slot, 0f), Size((it.last - it.first + 1) * slot, size.height), CornerRadius(6.dp.toPx()))
            }
            days.forEachIndexed { index, day ->
                val height = (day.count.toFloat() / most * (size.height - 8.dp.toPx())).coerceAtLeast(2.dp.toPx())
                drawRoundRect(
                    if (selection != null && index in selection) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.35f),
                    Offset(index * slot + (slot - bar) / 2, size.height - height), Size(bar, height), CornerRadius(2.dp.toPx())
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(days.first().day, days.last().day).forEach {
                Text(shortDate(it), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Loading() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

@Composable
private fun LoadError(error: NestLoadError, onRetry: () -> Unit) = when (error) {
    NestLoadError.NOT_ON_SERVER -> Note(stringResource(R.string.nests_not_ready_title), stringResource(R.string.nests_not_ready))
    NestLoadError.FAILED -> Note(stringResource(R.string.nests_failed_title), stringResource(R.string.nests_failed), onRetry)
}

@Composable
private fun Note(title: String, body: String, onRetry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize().padding(20.dp).testTag("nest_note")) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        if (onRetry != null) TextButton(onClick = onRetry, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.nests_retry)) }
    }
}

@Composable
private fun placeOf(nest: SpawnNest): String =
    nest.place ?: String.format(Locale.US, "%.4f, %.4f", nest.latitude, nest.longitude)

private fun percent(nest: SpawnNest): String = NumberFormat.getPercentInstance().format((nest.share * 100).roundToInt() / 100.0)

private fun format(day: String, skeleton: String): String = runCatching {
    LocalDate.parse(day).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton), Locale.getDefault()))
}.getOrDefault(day)

private fun shortDate(day: String) = format(day, "dMMM")
private fun dayWithWeekday(day: String) = format(day, "EEEdMMM")

/** A rotation ends on the day before the next one starts. */
@Composable
private fun rotationDates(start: String, end: String) =
    dateRange(start, runCatching { LocalDate.parse(end).minusDays(1).toString() }.getOrDefault(end))

@Composable
private fun dateRange(first: String, last: String) =
    if (first == last) shortDate(first) else stringResource(R.string.nests_dates, shortDate(first), shortDate(last))
