package com.example.pokemonalertsv2.ui.counters

import androidx.compose.ui.unit.Dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.counters.CounterMetric
import com.example.pokemonalertsv2.data.counters.CounterMetrics
import com.example.pokemonalertsv2.data.counters.DecoratedCounter
import com.example.pokemonalertsv2.data.counters.PersonalCounter
import com.example.pokemonalertsv2.data.counters.PersonalRanking
import com.example.pokemonalertsv2.data.counters.RaidCounter
import com.example.pokemonalertsv2.data.counters.isMegaOrPrimalId
import com.example.pokemonalertsv2.data.counters.prettifyMoveName
import com.example.pokemonalertsv2.data.counters.suggestTeam
import com.example.pokemonalertsv2.data.pokegenie.OwnedPokemon
import com.example.pokemonalertsv2.ui.motion.appCollapseOut
import com.example.pokemonalertsv2.ui.motion.appExpandIn
import com.example.pokemonalertsv2.ui.theme.MetricTextStyle
import com.example.pokemonalertsv2.util.AppText
import java.util.Locale

// -- Rows --------------------------------------------------------------------

/** One species with one moveset, and every copy of it the trainer has in the ranking. */
internal data class CounterGroup(val best: PersonalCounter, val copies: List<PersonalCounter>)

/**
 * The ranked Pokémon that are not in the team, copies of the same species and moves together at
 * the place of their best one, so three Electivire read as one row marked "×3".
 */
internal fun groupRemainingCounters(ranked: List<PersonalCounter>, inTeam: List<PersonalCounter>): List<CounterGroup> {
    val left = ranked.toMutableList()
    inTeam.forEach { left.remove(it) }
    return left.groupBy { listOf(it.pokemonId, it.fastMove.moveId, it.chargedMove.moveId) }
        .values.map { CounterGroup(it.first(), it) }
}

/** A section title with what the numbers on the right mean. */
@Composable
internal fun CounterListHeader(title: String, metric: CounterMetric? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        if (metric != null) {
            Text(
                stringResource(metric.columnLabel),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private val CounterMetric.columnLabel: Int
    get() = when (this) {
        CounterMetric.OVERALL -> R.string.counters_metric_overall
        CounterMetric.ESTIMATOR -> R.string.counters_metric_trainers
        CounterMetric.TIME -> R.string.counters_metric_time
        CounterMetric.POWER -> R.string.counters_metric_power
        CounterMetric.TDO -> R.string.counters_metric_damage
    }

/** The bare number under [CounterListHeader]'s label. */
internal fun CounterMetrics.columnValue(metric: CounterMetric): String {
    val value = valueFor(metric) ?: return "–"
    return when (metric) {
        CounterMetric.OVERALL, CounterMetric.POWER -> "%.0f%%".format(Locale.US, value)
        CounterMetric.ESTIMATOR -> "%.2f".format(Locale.US, value)
        CounterMetric.TIME -> "%.0f s".format(Locale.US, value)
        CounterMetric.TDO -> "%.0f".format(Locale.US, value)
    }
}

/** What the on-device estimate says the six do together. */
@Composable
internal fun TeamVerdict(personal: PersonalRanking) {
    val parts = buildList {
        add(
            if (personal.canSolo) "These six can take it down on their own"
            else "These six deal about ${(personal.bossFraction * 100).toInt()}% of its HP"
        )
        if (personal.teamDeaths > 0.0) add("${"%.1f".format(Locale.US, personal.teamDeaths)} faints")
        personal.teamTimeToWinSeconds?.let { add("${"%.0f".format(Locale.US, it)}s to win") }
    }
    Text(
        parts.joinToString(", "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp)
    )
}

/** The best-ranked mega that would take a team slot, while none is active. */
internal fun megaWorthActivating(ranked: List<PersonalCounter>, activeMegaId: String?): PersonalCounter? {
    if (activeMegaId != null) return null
    val mega = ranked.firstOrNull { it.pokemonId.isMegaOrPrimalId() } ?: return null
    return mega.takeIf { suggestTeam(ranked, mega.pokemonId).any { slot -> slot.counter == mega } }
}

/** The best mega the trainer could evolve, offered while none is active. */
@Composable
internal fun SwapInMega(mega: PersonalCounter, spriteUrls: Map<String, List<String>>, metric: CounterMetric, onUse: () -> Unit) {
    Surface(
        onClick = onUse,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("swap_in_mega")
    ) {
        Row(
            Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CounterSprite(spriteUrls[mega.pokemonId].orEmpty(), size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.counters_swap_in_x, mega.displayName), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.counters_swap_in_detail_x, mega.metrics.headline(metric)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                stringResource(R.string.counters_use),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/**
 * The trainer's own Pokémon: a team slot, or a group from the rest of the ranking. Several of one
 * species carry their number on the picture, and opening the row lists each of them.
 */
@Composable
internal fun PersonalRow(
    group: CounterGroup,
    inTeam: Boolean,
    spriteUrls: Map<String, List<String>>,
    types: Map<String, List<String>>,
    moveTypes: Map<String, String>,
    metric: CounterMetric
) {
    val counter = group.best
    val count = group.copies.size
    CounterRow(
        key = "${counter.pokemonId}-${counter.moveLine()}-$inTeam",
        name = counter.displayName,
        moves = counter.moveLine(),
        value = counter.metrics.columnValue(metric),
        strong = inTeam,
        sprite = { CounterPicture(spriteUrls[counter.pokemonId].orEmpty(), types[counter.pokemonId]?.firstOrNull(), count) },
        extra = {
            if (count > 1) {
                CounterFact(pluralStringResource(if (inTeam) R.plurals.counters_bring_x else R.plurals.counters_x_copies, count, count))
            }
            if (counter.movesetAssumed) RowNote(stringResource(R.string.counters_assumed_move_s), MaterialTheme.colorScheme.tertiary)
            if (counter.movesetUnlisted) RowNote(stringResource(R.string.counters_pok_battler_doesn_t_rank_your), MaterialTheme.colorScheme.tertiary)
        }
    ) {
        MoveChips(counter.moveList(), moveTypes)
        group.copies.forEach { copy ->
            Row(Modifier.fillMaxWidth()) {
                Text(copy.statLine(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                if (count > 1) Text(copy.metrics.columnValue(metric), style = MaterialTheme.typography.bodySmall)
            }
        }
        MetricGrid(counter.metrics)
    }
}

/** One of Pokébattler's own counters, marked when the trainer has it. */
@Composable
internal fun GeneralRow(
    entry: DecoratedCounter,
    spriteUrls: Map<String, List<String>>,
    types: Map<String, List<String>>,
    moveTypes: Map<String, String>,
    metric: CounterMetric
) {
    val counter = entry.counter
    CounterRow(
        key = "${counter.pokemonId}-${counter.rank}",
        name = counter.displayName,
        moves = listOfNotNull(counter.fastMove, counter.chargedMove).joinToString(", "),
        value = counter.metrics().columnValue(metric),
        strong = true,
        rank = counter.rank,
        sprite = { CounterPicture(spriteUrls[counter.pokemonId].orEmpty(), types[counter.pokemonId]?.firstOrNull(), 1) },
        extra = {
            // The app has always known when the owned copy has the wrong moves; say so.
            if (entry.isOwned) {
                val missing = entry.missingMoves.joinToString(" + ")
                CounterFact(
                    if (missing.isEmpty()) stringResource(R.string.counters_you_have_it)
                    else stringResource(R.string.counters_you_have_it_needs_x, missing)
                )
            }
        }
    ) {
        MoveChips(listOfNotNull(counter.fastMove, counter.chargedMove), moveTypes)
        MetricGrid(
            metrics = counter.metrics(),
            leading = buildList {
                counter.level?.let { add("Level" to it.toString()) }
                if (counter.atkIv != null && counter.defIv != null && counter.staIv != null) {
                    add("IV" to "${counter.atkIv}/${counter.defIv}/${counter.staIv}")
                }
                counter.cp?.let { add("CP" to it.toString()) }
            }
        )
        entry.owned?.let { mine -> CounterFact(stringResource(R.string.counters_yours_x, mine.statLine())) }
        MovesetComparison(counter.alternatives, counter.estimator, moveTypes)
    }
}

@Composable
private fun CounterFact(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Picture, name over moves, the number, and a line under it. Tapping opens [details]. */
@Composable
private fun CounterRow(
    key: String,
    name: String,
    moves: String,
    value: String,
    strong: Boolean,
    sprite: @Composable () -> Unit,
    rank: Int? = null,
    extra: @Composable () -> Unit = {},
    details: @Composable () -> Unit
) {
    var expanded by rememberSaveable(key) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { expanded = !expanded }
            .semantics { stateDescription = AppText.get(if (expanded) R.string.counters_expanded else R.string.counters_collapsed) }
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            rank?.let {
                Text(
                    it.toString(),
                    style = MetricTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 24.dp).padding(end = 8.dp)
                )
            }
            sprite()
            Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(moves, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                extra()
            }
            Text(
                value,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        AnimatedVisibility(visible = expanded, enter = appExpandIn(), exit = appCollapseOut()) {
            Column(Modifier.fillMaxWidth().padding(start = 60.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { details() }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** The picture, with how many of it there are on its corner. */
@Composable
internal fun CounterPicture(urls: List<String>, type: String?, count: Int, size: Dp = 44.dp) {
    Box(Modifier.width(size), contentAlignment = Alignment.Center) {
        CounterSprite(urls = urls, size = size, type = type)
        if (count > 1) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                border = BorderStroke(2.dp, MaterialTheme.colorScheme.background),
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 4.dp)
            ) {
                Text(
                    "×$count",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    // The row says it in words.
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp).clearAndSetSemantics {}
                )
            }
        }
    }
}

internal fun PersonalCounter.moveList(): List<String> =
    listOfNotNull(prettifyMoveName(fastMove.moveId), prettifyMoveName(chargedMove.moveId))

internal fun PersonalCounter.moveLine(): String =
    listOfNotNull(prettifyMoveName(fastMove.moveId), prettifyMoveName(chargedMove.moveId))
        .joinToString(", ")

private fun OwnedPokemon.statLine(): String = listOfNotNull(
    level?.let { "L" + formatLevel(it) },
    if (atkIv != null && defIv != null && staIv != null) "$atkIv/$defIv/$staIv" else null,
    cp?.let { "CP $it" }
).joinToString(", ")

internal fun PersonalCounter.statLine(): String = buildString {
    owned.level?.let { append("L").append(formatLevel(it)) }
    evaluatedLevel?.takeIf { owned.level == null || it != owned.level }?.let {
        if (isNotEmpty()) append(" · ")
        append("PB L").append(formatLevel(it))
    }
    if (owned.atkIv != null && owned.defIv != null && owned.staIv != null) {
        if (isNotEmpty()) append(" · ")
        append("${owned.atkIv}/${owned.defIv}/${owned.staIv}")
    }
    if (rankingIgnoresIv) {
        if (isNotEmpty()) append(" · ")
        append("IVs ignored by PB")
    }
    owned.cp?.let {
        if (isNotEmpty()) append(" · ")
        append("CP ").append(it)
    }
}

/**
 * The headline number for one counter under the currently selected sort.
 *
 * The estimator reads as how many trainers it takes, so lower is better; see
 * [CounterMetric] for the rest.
 */
internal fun headlineMetric(counter: RaidCounter, metric: CounterMetric): String =
    counter.metrics().headline(metric)

/** Which flavour of Pokémon GO query the trainer asked for. */
internal enum class CopyTeamFormat { EXACT, SPECIES }
