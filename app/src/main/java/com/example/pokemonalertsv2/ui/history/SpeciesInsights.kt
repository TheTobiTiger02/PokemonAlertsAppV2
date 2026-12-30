package com.example.pokemonalertsv2.ui.history

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedContent
import com.example.pokemonalertsv2.ui.motion.FadeBetween
import com.example.pokemonalertsv2.ui.motion.appFadeThrough
import coil.compose.AsyncImage
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.gametext.GameNames
import com.example.pokemonalertsv2.data.insights.SMALL_SAMPLE
import com.example.pokemonalertsv2.data.insights.SpawnInsights
import com.example.pokemonalertsv2.ui.alerts.AlertDetailActivity
import com.example.pokemonalertsv2.ui.alerts.resolveAlertVisualStyle
import com.example.pokemonalertsv2.ui.components.readableWidth
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The Insights header: the species with its sprite, and the range. Both open what they show, so the
 * screen under them is only the answer. The Spawns tab is about every species and keeps the title.
 */
@Composable
fun RowScope.SpawnInsightsTitle(
    state: SpawnInsightsUiState,
    onPick: (String) -> Unit,
    onRangeChange: (InsightsRange) -> Unit,
    suggestions: List<String>
) {
    AnimatedContent(
        targetState = state,
        modifier = Modifier.weight(1f),
        transitionSpec = { appFadeThrough() },
        contentAlignment = Alignment.CenterStart,
        contentKey = { it.tab == InsightsTab.ALERTS && it.query.isNotBlank() },
        label = "insights_title"
    ) { shown ->
        if (shown.tab == InsightsTab.ALERTS && shown.query.isNotBlank()) {
            SpeciesTitle(shown, onPick, onRangeChange, suggestions)
        } else {
            Text(
                stringResource(R.string.alerts_spawn_insights),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun SpeciesTitle(
    state: SpawnInsightsUiState,
    onPick: (String) -> Unit,
    onRangeChange: (InsightsRange) -> Unit,
    suggestions: List<String>
) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier
            .weight(1f)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = stringResource(R.string.history_pick_species)) { picking = true }
            .heightIn(min = 48.dp)
            .testTag("insights_species"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Its place is kept while the answer loads, so the name does not move aside for it.
        val sprite = state.insights?.latest?.thumbnailUrl?.takeIf { it.isNotBlank() }
        if (sprite != null || state.insights == null) {
            AsyncImage(model = sprite, contentDescription = null, modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            GameNames.pokemon(state.query) ?: state.query,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    RangeMenu(state.range, onRangeChange)
    if (picking) SpeciesSheet(state.knownSpecies, suggestions, onDismiss = { picking = false }) { picking = false; onPick(it) }
}

@Composable
private fun RangeMenu(range: InsightsRange, onRangeChange: (InsightsRange) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val description = stringResource(R.string.history_range_menu, range.label)
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.testTag("insights_range").clearAndSetSemantics { contentDescription = description }) {
            Text(range.label)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            InsightsRange.entries.forEach { entry ->
                DropdownMenuItem(text = { Text(entry.label) }, onClick = { open = false; onRangeChange(entry) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeciesSheet(known: List<String>, suggestions: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        SpeciesPicker(known, suggestions, onPick, Modifier.heightIn(max = height * 0.75f))
    }
}

/** A search field over the species that had alerts; any other name can still be looked up as typed. */
@Composable
private fun SpeciesPicker(known: List<String>, suggestions: List<String>, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    var text by rememberSaveable { mutableStateOf("") }
    val query = text.trim()
    val names = remember(known) { known.associateWith { GameNames.pokemon(it) ?: it } }
    val today = remember(known, suggestions) { suggestions.filter { it in names } }
    val shown = remember(names, query) {
        names.entries.filter { (english, shown) -> english.contains(query, ignoreCase = true) || shown.contains(query, ignoreCase = true) }
            // Names that start with what was typed come first.
            .sortedBy { (english, shown) -> !(english.startsWith(query, ignoreCase = true) || shown.startsWith(query, ignoreCase = true)) }
    }
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(50) },
            placeholder = { Text(stringResource(R.string.history_search_species)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (query.isNotEmpty()) onPick(shown.firstOrNull()?.key ?: query) }),
            modifier = Modifier.fillMaxWidth().testTag("insights_species_search")
        )
        LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            if (query.isEmpty() && today.isNotEmpty()) {
                item { PickerLabel(stringResource(R.string.history_seen_today)) }
                items(today, key = { "today-$it" }) { PickerRow(names.getValue(it)) { onPick(it) } }
                item { PickerLabel(stringResource(R.string.history_species)) }
            }
            items(shown, key = { it.key }) { (english, name) -> PickerRow(name) { onPick(english) } }
            if (query.isNotEmpty() && shown.none { it.key.equals(query, true) || it.value.equals(query, true) }) {
                item { PickerRow(stringResource(R.string.history_look_at_x, query)) { onPick(query) } }
            }
        }
    }
}

@Composable
private fun PickerLabel(text: String) = Text(
    text,
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
)

@Composable
private fun PickerRow(text: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { Text(text, style = MaterialTheme.typography.bodyLarge) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private enum class InsightsView { PICKER, ERROR, LOADING, NOTHING, ANSWER }

private fun insightsView(state: SpawnInsightsUiState): InsightsView = when {
    state.query.isBlank() -> InsightsView.PICKER
    state.errorMessage != null -> InsightsView.ERROR
    state.insights == null -> InsightsView.LOADING
    state.insights.isEmpty -> InsightsView.NOTHING
    else -> InsightsView.ANSWER
}

/** One species' alert history, answered in a sentence and backed by the counts under it. */
@Composable
internal fun SpeciesInsights(
    state: SpawnInsightsUiState,
    onPick: (String) -> Unit,
    onRangeChange: (InsightsRange) -> Unit,
    suggestions: List<String>
) = FadeBetween(state, view = ::insightsView, modifier = Modifier.fillMaxSize()) { state ->
    if (state.query.isBlank()) {
        Column(Modifier.fillMaxSize().readableWidth()) {
            Text(stringResource(R.string.history_pick_species), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp))
            Text(
                stringResource(R.string.history_pick_species_body, state.range.label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp)
            )
            SpeciesPicker(state.knownSpecies, suggestions, onPick, Modifier.weight(1f))
        }
    } else Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp).readableWidth()
    ) {
        val insights = state.insights
        when {
            state.errorMessage != null -> Text(state.errorMessage, color = MaterialTheme.colorScheme.error)
            // A new range keeps the old answer on screen until the new one is ready.
            insights == null -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            insights.isEmpty -> {
                Text(stringResource(R.string.history_nothing_matching_turned_up_in_the, state.range.label), style = MaterialTheme.typography.bodyLarge)
                InsightsRange.entries.last().takeIf { it != state.range }?.let { longest ->
                    TextButton(onClick = { onRangeChange(longest) }) { Text(stringResource(R.string.history_look_at_x, longest.label)) }
                }
            }
            else -> InsightsAnswer(insights)
        }
    }
}

@Composable
private fun InsightsAnswer(insights: SpawnInsights) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val numbers = remember { NumberFormat.getIntegerInstance() }
    Text(bestOdds(insights), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("insights_answer"))
    Text(
        listOfNotNull(
            stringResource(
                R.string.history_rate_sentence,
                pluralStringResource(R.plurals.history_sightings_count, insights.totalSightings, insights.totalSightings),
                pluralStringResource(R.plurals.history_days_count, insights.daysCovered, insights.daysCovered),
                rate(insights.perDayAverage)
            ),
            if (insights.totalSightings < SMALL_SAMPLE) stringResource(R.string.history_small_sample) else null,
            if (insights.truncated) stringResource(R.string.history_capped, numbers.format(insights.totalSightings)) else null
        ).joinToString(" "),
        style = MaterialTheme.typography.bodyMedium,
        color = muted,
        modifier = Modifier.padding(top = 6.dp)
    )
    Label(stringResource(R.string.history_hour), Modifier.padding(top = 20.dp, bottom = 6.dp))
    HourStrip(insights.byHour)
    Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(Modifier.weight(1f)) {
            Label(stringResource(R.string.history_weekday), Modifier.padding(bottom = 6.dp))
            WeekdayBars(insights.byWeekday)
        }
        Column(Modifier.weight(1.15f)) {
            Label(stringResource(R.string.history_area), Modifier.padding(bottom = 6.dp))
            insights.byArea.take(5).forEach { CountRow(it.area, it.count, bold = it.area == insights.topArea?.area) }
            if (insights.byKind.isNotEmpty()) {
                Label(stringResource(R.string.history_kind), Modifier.padding(top = 14.dp, bottom = 6.dp))
                insights.byKind.take(4).forEach { CountRow(resolveAlertVisualStyle(it.type).label, it.count) }
            }
        }
    }
    LastSeen(insights)
}

/** Names only what really stands out: no weekday when every weekday is much the same. */
@Composable
private fun bestOdds(insights: SpawnInsights): String {
    val weekday = insights.peakWeekday?.let { stringArrayResource(R.array.history_weekdays_plural)[it] }
    val hour = insights.peakHour?.let { hourLabel(it) }
    val area = insights.peakArea
    return when {
        weekday != null && hour != null && area != null -> stringResource(R.string.history_best_full, weekday, hour, area)
        weekday != null && hour != null -> stringResource(R.string.history_best_no_area, weekday, hour)
        hour != null && area != null -> stringResource(R.string.history_best_hour, hour, area)
        hour != null -> stringResource(R.string.history_best_hour_only, hour)
        area != null -> stringResource(R.string.history_best_area, area)
        else -> stringResource(R.string.history_no_pattern)
    }
}

@Composable
private fun rate(perDay: Float): String {
    val everyDays = if (perDay > 0f) (1f / perDay).roundToInt() else 0
    return when {
        everyDays >= 2 -> pluralStringResource(R.plurals.history_every_x_days, everyDays, everyDays)
        perDay < 1.5f -> stringResource(R.string.history_about_one_a_day)
        else -> stringResource(R.string.history_about_x_a_day, NumberFormat.getIntegerInstance().format(perDay.roundToInt()))
    }
}

/** "6 PM" or "18 Uhr", as the phone's language and clock setting write it. */
@Composable
private fun hourLabel(hour: Int): String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val pattern = DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(context)) "H" else "h")
    return LocalTime.of(hour, 0).format(DateTimeFormatter.ofPattern(pattern, locale))
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)

/** The day as 24 cells, darker with more sightings; the count is in the cell while it fits. */
@Composable
private fun HourStrip(counts: List<Int>) {
    val top = counts.max().coerceAtLeast(1)
    val empty = MaterialTheme.colorScheme.surfaceContainer
    val low = MaterialTheme.colorScheme.primaryContainer
    val full = MaterialTheme.colorScheme.primary
    val spoken = counts.withIndex().filter { it.value > 0 }.map { (hour, count) -> stringResource(R.string.history_x_colon_x, hourLabel(hour), count) }.joinToString()
    Column(Modifier.clearAndSetSemantics { contentDescription = spoken }) {
        Row(Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            counts.forEach { count ->
                // The top hour alone gets the full colour; the rest stay clearly under it.
                val color = when (count) {
                    0 -> empty
                    top -> full
                    else -> lerp(low, full, 0.45f * count / top)
                }
                Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(3.dp)).background(color), contentAlignment = Alignment.Center) {
                    if (count > 0 && top < 100) {
                        Text(
                            count.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.sp),
                            fontWeight = FontWeight.Bold,
                            color = if (count == top) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            listOf(0, 6, 12, 18).forEach { hour ->
                Text(hourLabel(hour), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WeekdayBars(counts: List<Int>) {
    val top = counts.max().coerceAtLeast(1)
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    counts.forEachIndexed { index, count ->
        val best = count == top
        Row(Modifier.height(26.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                DayOfWeek.of(index + 1).getDisplayName(TextStyle.SHORT, locale),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (best) FontWeight.Bold else null,
                modifier = Modifier.width(38.dp)
            )
            // The bar's room excludes the number, so the longest one cannot push it out.
            Box(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (count > 0) {
                        Box(
                            Modifier
                                .weight(count.toFloat())
                                .height(10.dp)
                                .background(if (best) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(2.dp))
                        )
                    }
                    Text(
                        count.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (best) FontWeight.Bold else null,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.padding(start = if (count > 0) 6.dp else 0.dp)
                    )
                    if (count < top) Spacer(Modifier.weight((top - count).toFloat()))
                }
            }
        }
    }
}

@Composable
private fun CountRow(name: String, count: Int, bold: Boolean = false) {
    val weight = if (bold) FontWeight.Bold else null
    Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(count.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = weight, modifier = Modifier.padding(start = 8.dp))
    }
}

/** When and where it was last seen; opens that alert. */
@Composable
private fun LastSeen(insights: SpawnInsights) {
    val alert = insights.latest ?: return
    val millis = insights.latestMillis ?: return
    val context = LocalContext.current
    val place = alert.locationDisplay ?: alert.area
    HorizontalDivider(Modifier.padding(top = 16.dp), color = MaterialTheme.colorScheme.outline)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { context.startActivity(AlertDetailActivity.createIntent(context, alert)) }
            .heightIn(min = 52.dp)
            .testTag("insights_last_seen"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(stringResource(R.string.history_last_seen), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(listOfNotNull(momentLabel(millis), place).joinToString(", "), style = MaterialTheme.typography.bodyMedium)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun momentLabel(millis: Long): String {
    val at = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val time = at.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    return if (at.toLocalDate() == LocalDate.now()) stringResource(R.string.alerts_today) + " " + time
    else at.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) + ", " + time
}
