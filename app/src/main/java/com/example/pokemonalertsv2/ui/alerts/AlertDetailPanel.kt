@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.pokemonalertsv2.ui.alerts

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.AffectedAlert
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.data.PokemonReward
import com.example.pokemonalertsv2.data.PvpRanking
import com.example.pokemonalertsv2.data.gamemaster.GameMasterRepository
import com.example.pokemonalertsv2.data.gametext.GameNames
import com.example.pokemonalertsv2.data.godex.GoDexMatchResult
import com.example.pokemonalertsv2.data.godex.GoDexMatchStatus
import com.example.pokemonalertsv2.data.godex.GoDexRepository
import com.example.pokemonalertsv2.ui.components.RollingNumberText
import com.example.pokemonalertsv2.ui.counters.CounterSprite
import com.example.pokemonalertsv2.ui.counters.RaidCountersActions
import com.example.pokemonalertsv2.ui.counters.RaidCountersTeaser
import com.example.pokemonalertsv2.ui.counters.RaidCountersUiState
import com.example.pokemonalertsv2.ui.motion.appCollapseOut
import com.example.pokemonalertsv2.ui.motion.appExpandIn
import com.example.pokemonalertsv2.ui.theme.LocalAppDarkTheme
import com.example.pokemonalertsv2.ui.theme.ShinyGold
import com.example.pokemonalertsv2.util.AppText
import com.example.pokemonalertsv2.util.TimeUtils
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Radius of the docked panel's top corners, and how far it reaches over the map to show them. */
internal val PANEL_CORNER = 22.dp

/** Height of the buttons over the map, and the room around them. */
internal val DETAIL_CONTROLS_HEIGHT = 48.dp
internal val DETAIL_CONTROLS_GAP = 8.dp

/** Draws this element [by] higher than its slot and takes that much less room, leaving no gap below. */
internal fun Modifier.overlapAbove(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val shift = by.roundToPx().coerceAtMost(placeable.height)
    layout(placeable.width, placeable.height - shift) { placeable.place(0, -shift) }
}

/** Back on the left; picture-in-picture, snooze and share together on the right. They float over the map. */
@Composable
internal fun AlertDetailControls(
    alert: PokemonAlert,
    onBack: (() -> Unit)?,
    onEnterPictureInPicture: (() -> Unit)?,
    onSnooze: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activity = LocalActivity.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = DETAIL_CONTROLS_GAP)
    ) {
        ControlSurface {
            IconButton(onClick = { onBack?.invoke() ?: activity?.finish() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        }
        Spacer(Modifier.weight(1f))
        ControlSurface {
            if (onEnterPictureInPicture != null) {
                IconButton(onClick = onEnterPictureInPicture) {
                    Icon(painterResource(R.drawable.ic_pip), contentDescription = stringResource(R.string.alerts_open_in_picture_in_picture))
                }
            }
            if (!alert.isExpiredAt(System.currentTimeMillis())) {
                IconButton(onClick = onSnooze) {
                    Icon(Icons.Filled.Notifications, contentDescription = stringResource(R.string.alerts_snooze_alert))
                }
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.alerts_share_alert))
            }
        }
    }
}

@Composable
private fun ControlSurface(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(Modifier.height(DETAIL_CONTROLS_HEIGHT), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/**
 * Everything about the alert, in the order it is needed: what it is and how long it lasts, whether
 * there is time to get there, the one thing its type is about, then where it is. Each fact appears once.
 */
@Composable
internal fun AlertDetailPanel(
    alert: PokemonAlert,
    walk: AlertWalk,
    goDexStatus: GoDexMatchResult,
    isGoing: Boolean,
    raidCountersState: RaidCountersUiState,
    raidCountersActions: RaidCountersActions,
    onOpenCounters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clock = rememberCountdownClock()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("alert_detail_panel")
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 14.dp)
    ) {
        PanelHeader(alert, goDexStatus, clock)
        PanelNumbers(alert)
        if (alert.isInvalidated) InvalidationNote(alert)
        PanelArrival(alert, walk, clock)
        if (alert.isWeatherChange) PanelWeatherChange(alert)
        alert.pvpRankings.orEmpty().forEach { PanelLeague(alert, it) }
        PanelCollection(alert, goDexStatus)
        if (alert.questTask != null || alert.questReward != null) PanelQuest(alert)
        alert.pokemonRewards?.takeIf { it.isNotEmpty() }?.let { PanelRewards(it) }
        val perfectCatch = perfectCatchFacts(alert)
        if (raidCountersState.visible) {
            PanelDivider()
            RaidCountersTeaser(state = raidCountersState, actions = raidCountersActions, onOpen = onOpenCounters) {
                Column(horizontalAlignment = Alignment.End) { perfectCatch.forEach { FactText(it) } }
            }
        } else if (perfectCatch.isNotEmpty()) {
            PanelSection { FactRow(perfectCatch) }
        }
        PanelMoves(alert)
        PanelPlace(alert, walk)
        AnimatedVisibility(visible = isGoing, enter = appExpandIn(), exit = appCollapseOut()) {
            GoingMapCard(alert = alert, modifier = Modifier.padding(bottom = 12.dp))
        }
    }
}

@Composable
private fun PanelDivider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

/** One subject of the panel, set off from the one above by a line. */
@Composable
private fun PanelSection(content: @Composable ColumnScope.() -> Unit) {
    PanelDivider()
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), content = content)
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) =
    Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = color, modifier = modifier)

@Composable
private fun SectionDetail(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)

/** [resource] with its one argument in bold, wherever the language puts it. */
@Composable
private fun boldArgument(@StringRes resource: Int, argument: String, color: Color = MaterialTheme.colorScheme.onSurface): AnnotatedString {
    val text = stringResource(resource, argument)
    val start = text.indexOf(argument)
    val strong = SpanStyle(fontWeight = FontWeight.Bold, color = color)
    return buildAnnotatedString {
        append(text)
        if (start >= 0) addStyle(strong, start, start + argument.length)
    }
}

/** "Hundo, PvP" beside its colour dot, the name under it, and the time left on the right. */
@Composable
private fun PanelHeader(alert: PokemonAlert, goDexStatus: GoDexMatchResult, clock: State<Long>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val title = remember(alert, goDexStatus.status) { alertPanelTitle(alert) }
    val details = listOfNotNull(
        alert.raidLevel?.takeIf { it in 1..6 && !alert.isSpawnAlert }?.let { "$it★" },
        alert.pokedexId?.let { "#" + it.toString().padStart(4, '0') },
        alert.pokemonForm?.takeIf { it.isNotBlank() },
        alert.gender?.takeIf { it.isNotBlank() }?.lowercase(),
        alert.size?.takeIf { it.isNotBlank() }
    ).joinToString(", ")
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AlertTypeDot(alert)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) { append(alertPanelKinds(alert)) }
                        if (details.isNotEmpty()) append("  $details")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = muted
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (alert.isShiny == true) {
                    Icon(Icons.Filled.Star, contentDescription = stringResource(R.string.alerts_shiny), tint = ShinyGold, modifier = Modifier.size(22.dp))
                }
            }
        }
        PanelCountdown(alert, clock)
    }
}

@Composable
private fun PanelCountdown(alert: PokemonAlert, clock: State<Long>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val end = remember(alert.endTime) { TimeUtils.parseEndTimeToMillis(alert.endTime) }
    val style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
    Column(horizontalAlignment = Alignment.End, modifier = Modifier.testTag("alert_countdown")) {
        val now = clock.value
        when {
            end == null -> if (alert.endTime.isNotBlank()) Text(alert.endTime, style = MaterialTheme.typography.bodyMedium, color = muted)
            end <= now -> {
                Text(stringResource(R.string.alert_expired), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                Text(TimeUtils.formatTimeAgo(end), style = MaterialTheme.typography.bodySmall, color = muted)
            }
            else -> {
                RollingNumberText(text = TimeUtils.formatDurationShort(end - now), style = style, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    stringResource(R.string.alerts_until_x, panelEndTime(end, now)) +
                        if (alert.expiryVerified == false) stringResource(R.string.alerts_estimated) else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted
                )
            }
        }
    }
}

/** "10:19 PM", with the weekday in front when that is not today. */
private fun panelEndTime(end: Long, now: Long): String {
    val zone = ZoneId.systemDefault()
    val at = Instant.ofEpochMilli(end).atZone(zone)
    val time = at.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    return if (at.toLocalDate() == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()) time
    else at.format(DateTimeFormatter.ofPattern("EEE")) + " " + time
}

/** A value with what it counts, such as "327" and "CP". */
internal data class AlertPanelFact(val value: String, val label: String)

private fun shownLevel(level: Double): String = if (level == level.toLong().toDouble()) level.toLong().toString() else level.toString()

/** The numbers of the Pokémon itself. A weather change compares old and new instead, in its own section. */
internal fun alertPanelFacts(alert: PokemonAlert): List<AlertPanelFact> = if (alert.isWeatherChange) emptyList() else buildList {
    alert.formattedIv?.let { add(AlertPanelFact(it, AppText.get(R.string.alerts_iv))) }
    alert.cp?.let { add(AlertPanelFact(it.toString(), AppText.get(R.string.alerts_cp))) }
    alert.level?.let { add(AlertPanelFact(shownLevel(it), AppText.get(R.string.alerts_level).lowercase())) }
}

/** What a perfect catch would show where there is no catch yet: after a raid or a Max Battle. */
internal fun perfectCatchFacts(alert: PokemonAlert): List<AlertPanelFact> = if (alert.cp != null) emptyList() else listOfNotNull(
    alert.hundoCP?.level20?.takeIf { it > 0 }?.let { AlertPanelFact(it.toString(), AppText.get(R.string.alerts_hundo_cp)) },
    alert.hundoCP?.level25?.takeIf { it > 0 }?.let { AlertPanelFact(it.toString(), AppText.get(R.string.alerts_hundo_cp_boosted)) }
)

@Composable
private fun FactText(fact: AlertPanelFact, modifier: Modifier = Modifier) = Text(
    buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodyLarge.fontSize)) { append(fact.value) }
        if (fact.label.isNotEmpty()) append(" " + fact.label)
    },
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FactRow(facts: List<AlertPanelFact>, modifier: Modifier = Modifier) = FlowRow(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp)
) { facts.forEach { FactText(it) } }

/** IV, CP, level and the weather, on one line under the name. */
@Composable
private fun PanelNumbers(alert: PokemonAlert) {
    val weather = currentWeatherDisplay(alert)
    val facts = alertPanelFacts(alert) + listOfNotNull(
        when {
            weather != null -> AlertPanelFact(
                weather.labelWithGlyph,
                when {
                    alert.isWeatherBoosted == true && weather.confirmed -> stringResource(R.string.alerts_boosted_short)
                    alert.isWeatherBoosted == true -> stringResource(R.string.alerts_boosted_short) + ", " + UNCONFIRMED_WEATHER_NOTE
                    weather.confirmed -> ""
                    else -> UNCONFIRMED_WEATHER_NOTE
                }
            )
            alert.isWeatherBoosted == true -> AlertPanelFact(stringResource(R.string.alerts_weather_boosted), "")
            else -> null
        }
    )
    if (facts.isNotEmpty()) FactRow(facts, Modifier.padding(top = 4.dp).testTag("alert_panel_facts"))
}

/** Blue for the walk, the alert's colour for what is left of it on arrival. */
@Composable
private fun PanelArrival(alert: PokemonAlert, walk: AlertWalk, clock: State<Long>) {
    val seconds = walk.distance?.walkingDurationSeconds
    val meters = walk.distance?.distanceText
    val end = remember(alert.endTime) { TimeUtils.parseEndTimeToMillis(alert.endTime) }
    val outlook = if (walk.from != null && seconds != null && end != null && end > clock.value) arrivalOutlook(seconds, end - clock.value) else null
    if (walk.from == null || seconds == null) {
        Spacer(Modifier.height(12.dp))
        return
    }
    val rough = if (walk.distance.routedWalkingDistanceMeters == null) "~" else ""
    val late = MaterialTheme.colorScheme.error
    Column(Modifier.padding(top = 12.dp, bottom = 12.dp).testTag("alert_arrival")) {
        if (outlook != null) {
            val rest = if (outlook.late) late else Color(resolveAlertVisualStyle(alert).category.accentArgb)
            Row(Modifier.fillMaxWidth().height(8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.weight(outlook.walkShare).height(8.dp).clip(BAR_START).background(MaterialTheme.colorScheme.primary))
                Box(Modifier.weight(1f - outlook.walkShare).height(8.dp).clip(BAR_END).background(rest))
            }
            Spacer(Modifier.height(6.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                buildAnnotatedString {
                    append(boldArgument(R.string.detail_walk_x, rough + shownMinutes(((seconds + 59) / 60).toInt().coerceAtLeast(1))))
                    // Its own "~" would say the same thing twice.
                    meters?.let { append(", " + it.removePrefix("~")) }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (outlook != null) {
                Text(
                    if (outlook.late) boldArgument(R.string.detail_too_late_x, rough + shownMinutes(outlook.minutes), late)
                    else boldArgument(R.string.detail_left_on_arrival_x, rough + shownMinutes(outlook.minutes)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (outlook.late) late else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private val BAR_START = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 1.dp, bottomEnd = 1.dp)
private val BAR_END = RoundedCornerShape(topStart = 1.dp, bottomStart = 1.dp, topEnd = 4.dp, bottomEnd = 4.dp)

@Composable
private fun shownMinutes(minutes: Int): String = when {
    minutes < 1 -> stringResource(R.string.detail_under_a_minute)
    minutes < 60 -> stringResource(R.string.detail_minutes, minutes)
    else -> stringResource(R.string.detail_hours_minutes, minutes / 60, minutes % 60)
}

/** Why the alert no longer holds. */
@Composable
private fun InvalidationNote(alert: PokemonAlert) {
    val details = listOfNotNull(
        alert.invalidationReason?.takeIf { it.isNotBlank() && it != "WeatherChange" },
        alert.invalidatedAt?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.alerts_removed) + " " + panelTimestamp(it) },
        alert.invalidatedByAlertId?.let { stringResource(R.string.alerts_weather_alert) + " #$it" }
    ).joinToString(", ")
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(20.dp))
            Column {
                Text(stringResource(R.string.alerts_invalidated_by_weather), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** What the weather did to the Pokémon, old numbers struck through beside the new, and what it replaced. */
@Composable
private fun PanelWeatherChange(alert: PokemonAlert) {
    val oldIv = if (alert.isSpeciesReplacement) alert.oldIv else alert.formattedIv
    val oldCp = if (alert.isSpeciesReplacement) alert.oldCp else alert.cp
    if (oldIv != null || alert.newIv != null || alert.displayCp != null) PanelSection {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                val lost = !alert.isSpeciesReplacement && oldIv == PERFECT_IV && alert.newIv != null && alert.newIv != PERFECT_IV
                SectionTitle(
                    when {
                        alert.isSpeciesReplacement -> stringResource(R.string.alerts_replacing_x, GameNames.pokemon(alert.oldSpecies) ?: alert.oldSpecies.orEmpty())
                        lost -> stringResource(R.string.detail_no_longer_hundo)
                        alert.newIv == PERFECT_IV -> stringResource(if (oldIv == PERFECT_IV) R.string.detail_still_hundo else R.string.detail_now_hundo)
                        else -> stringResource(R.string.detail_stats_changed)
                    },
                    color = if (lost) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                // Without a Pokémon of its own the alert is already titled with this.
                weatherTransitionLabel(alert)?.takeIf { it != alertPanelTitle(alert) }?.let { SectionDetail(it) }
            }
            Column(horizontalAlignment = Alignment.End) {
                ChangedFact(oldIv, alert.newIv, stringResource(R.string.alerts_iv))
                ChangedFact(oldCp?.toString(), alert.newCp?.toString(), stringResource(R.string.alerts_cp))
                if (alert.isSpeciesReplacement) alert.level?.let { SectionDetail(stringResource(R.string.detail_level_x, shownLevel(it))) }
            }
        }
    }
    if (alert.affectedAlerts.isNotEmpty()) PanelSection {
        SectionTitle(stringResource(R.string.detail_replaced_alerts))
        alert.affectedAlerts.forEach { SectionDetail(affectedAlertDetail(it), Modifier.padding(top = 2.dp)) }
    }
}

private const val PERFECT_IV = "15/15/15"

/** "Larvitar, CP 412, Hundo, Darmstadt-City, until 5:40 PM, #47300". */
private fun affectedAlertDetail(affected: AffectedAlert): String = listOfNotNull(
    affectedAlertSummary(affected).replace(" • ", ", "),
    affected.area?.takeIf { it.isNotBlank() },
    affected.endTime?.takeIf { it.isNotBlank() }?.let { AppText.get(R.string.alerts_until_x, panelTimestamp(it)) },
    affected.id?.let { "#$it" }
).joinToString(", ")

@Composable
private fun ChangedFact(old: String?, new: String?, label: String) {
    val shown = new ?: old ?: return
    val before = old?.takeIf { new != null && it != new }
    Text(
        buildAnnotatedString {
            before?.let {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(it) }
                append("  ")
            }
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodyLarge.fontSize)) { append(shown) }
            append(" $label")
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        // A line through a number is not read out.
        modifier = Modifier.semantics { contentDescription = listOfNotNull(before, shown).joinToString(" → ") + " $label" }
    )
}

/** "#3 Great League", as which Pokémon when it has to evolve first, and what it reaches there. */
@Composable
private fun PanelLeague(alert: PokemonAlert, ranking: PvpRanking) = PanelSection {
    val accent = Color(AlertCategory.PVP.accentArgb)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(buildAnnotatedString {
                ranking.rank?.let {
                    withStyle(SpanStyle(
                        fontWeight = FontWeight.Bold,
                        fontSize = MaterialTheme.typography.headlineSmall.fontSize,
                        // The accent alone is too light for text on white.
                        color = if (LocalAppDarkTheme.current) lerp(accent, Color.White, 0.25f) else lerp(accent, Color.Black, 0.3f)
                    )) { append("#$it") }
                    append(" ")
                }
                append(ranking.league.orEmpty())
            }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            ranking.pokemon?.takeIf { it.isNotBlank() && !it.equals(alert.pokemon, ignoreCase = true) }?.let {
                SectionDetail(GameNames.pokemon(it) ?: it)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            ranking.cp?.let { FactText(AlertPanelFact(it.toString(), stringResource(R.string.alerts_cp))) }
            listOfNotNull(
                ranking.level?.let { stringResource(R.string.detail_level_x, shownLevel(it)) },
                ranking.percentage?.let { String.format(Locale.getDefault(), "%.1f%%", it) }
            ).takeIf { it.isNotEmpty() }?.let { SectionDetail(it.joinToString(", ")) }
        }
    }
}

/** What the lists still want from this Pokémon, and the button that ticks it off; nothing when no list is set up. */
@Composable
private fun PanelCollection(alert: PokemonAlert, goDexStatus: GoDexMatchResult) {
    val badges = checklistBadgeLine(rememberChecklistBadges(alert))
    if (goDexStatus.status == GoDexMatchStatus.NOT_CONFIGURED && badges == null) return
    val context = LocalContext.current
    val entries by remember(context) { GoDexRepository.getInstance(context).entries }.collectAsState()
    val control = GoDexCaughtControl(alert, goDexStatus)
    val evolutions = goDexStatus.evolutionTargets.size
    val names = goDexStatus.evolutionTargets.map { it.displayName } + goDexStatus.formChangeTargets.map { it.displayName }
    val wanted = remember(goDexStatus, entries) {
        val keys = goDexStatus.evolutionTargets.map { it.entryKey } + goDexStatus.formChangeTargets.map { it.entryKey }
        keys.mapNotNull { key -> entries.firstOrNull { it.entryKey == key }?.spriteUrl }
    }
    val title = when (goDexStatus.status) {
        GoDexMatchStatus.NEEDED -> stringResource(R.string.alerts_needed_in_godex)
        GoDexMatchStatus.COLLECTED -> stringResource(R.string.alerts_already_collected)
        GoDexMatchStatus.UNKNOWN -> stringResource(R.string.alerts_godex_form_unknown)
        GoDexMatchStatus.NOT_CONFIGURED -> null
        else -> when {
            names.size > 2 -> stringResource(R.string.detail_need_these_x, names.size)
            names.size == 2 -> stringResource(R.string.detail_need_both)
            else -> stringResource(if (evolutions > 0) R.string.detail_need_evolution else R.string.detail_need_form)
        }
    }
    PanelSection {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (wanted.isNotEmpty()) Row { wanted.take(2).forEach { CounterSprite(listOf(it), size = 40.dp) } }
            Column(Modifier.weight(1f)) {
                title?.let { SectionTitle(it) }
                if (names.isNotEmpty()) SectionDetail(names.joinToString(", "))
                badges?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
                if (control?.isPending == true) SectionDetail(control.label)
            }
            if (control != null) CaughtButton(control)
        }
    }
}

@Composable
private fun CaughtButton(control: GoDexCaughtState) {
    FilledTonalButton(
        onClick = control.onClick,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = control.contentDescription }
    ) {
        if (control.isPending) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else if (!control.isCaught) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        if (!control.isPending) {
            if (!control.isCaught) Spacer(Modifier.width(6.dp))
            Text(stringResource(if (control.isCaught) R.string.alerts_mark_needed else R.string.hunt_caught), maxLines = 1)
        }
    }
}

@Composable
private fun PanelQuest(alert: PokemonAlert) {
    val quest = remember(alert) { questAlertPresentation(alert) } ?: return
    PanelSection {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                quest.task?.let { SectionTitle(stringResource(R.string.alerts_task_x, it)) }
                quest.reward?.let { SectionDetail(stringResource(R.string.alerts_reward_x, it)) }
            }
            if (quest.requiresAr) {
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                    Text(stringResource(R.string.alerts_ar), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
        }
    }
}

/** What beating the grunt may give, two side by side, each with its odds. */
@Composable
private fun PanelRewards(rewards: List<PokemonReward>) = PanelSection {
    val context = LocalContext.current
    val sprites by produceState(emptyMap<String, List<String>>(), rewards) {
        value = runCatching { GameMasterRepository.getInstance(context).spriteUrls(rewards.mapNotNull { it.pokemon?.uppercase(Locale.ROOT) }) }.getOrDefault(emptyMap())
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rewards.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { reward ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CounterSprite(sprites[reward.pokemon?.uppercase(Locale.ROOT)].orEmpty(), size = 44.dp)
                        Column {
                            FactText(AlertPanelFact(reward.percentage?.let { "$it%" }.orEmpty(), reward.rarity.orEmpty()))
                            SectionDetail(GameNames.pokemon(reward.pokemon) ?: reward.pokemon.orEmpty())
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PanelMoves(alert: PokemonAlert) {
    val moves = listOfNotNull(
        alert.moves?.fast?.let { AlertPanelFact(GameNames.move(it) ?: it, stringResource(R.string.detail_move_fast)) },
        alert.moves?.charged?.let { AlertPanelFact(GameNames.move(it) ?: it, stringResource(R.string.detail_move_charged)) }
    )
    if (moves.isNotEmpty()) PanelSection { FactRow(moves) }
}

/** Where it is, when it was posted, and a button that copies the coordinates. */
@Composable
private fun PanelPlace(alert: PokemonAlert, walk: AlertWalk) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val (place, detail) = remember(alert) { alertPanelPlace(alert) }
    // With a walk to show, its line above has the distance.
    val away = walk.distance?.distanceText?.takeIf { walk.from == null }?.let { stringResource(R.string.alerts_x_away, it) }
    val posted = TimeUtils.formatPostedTime(alert.createdAt)
    val second = listOfNotNull(detail, away, posted).mapIndexed { index, part -> if (index == 0) part else part.replaceFirstChar(Char::lowercase) }.joinToString(", ")
    if (place == null && second.isEmpty() && alert.latitude == null) return
    PanelSection {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                place?.let { SectionTitle(it) }
                if (second.isNotEmpty()) SectionDetail(second)
            }
            // Coordinates are for pasting elsewhere, not for reading.
            if (alert.latitude != null && alert.longitude != null) {
                IconButton(onClick = {
                    clipboard.setText(AnnotatedString(String.format(Locale.ROOT, "%.6f, %.6f", alert.latitude, alert.longitude)))
                    Toast.makeText(context, AppText.get(R.string.i18n_coordinates_copied), Toast.LENGTH_SHORT).show()
                }) {
                    Icon(
                        painterResource(R.drawable.ic_content_copy),
                        contentDescription = stringResource(R.string.alerts_copy_coordinates),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/** Only the time for today, with its date otherwise. */
private fun panelTimestamp(raw: String): String {
    val millis = TimeUtils.parseEndTimeToMillis(raw) ?: return raw
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate() == Instant.now().atZone(zone).toLocalDate()
    return if (today) panelEndTime(millis, millis) else TimeUtils.formatTimestamp(raw) ?: raw
}

/** The stop or gym first when there is one, then the street; the area only when neither says it. */
internal fun alertPanelPlace(alert: PokemonAlert): Pair<String?, String?> {
    val address = alert.pokemonLocation?.trim()?.takeIf { it.isNotEmpty() }
    val venue = alert.venueName?.trim()
    val area = alert.area?.trim()?.takeIf { it.isNotEmpty() }
    val first = venue ?: address ?: area
    // "Darmstadt-City" adds nothing under an address in Darmstadt that already takes the second line.
    val known = venue != null && area != null && address?.contains(area.substringBefore('-')) == true
    val rest = listOfNotNull(address, area.takeUnless { known }).filter { it != first && first?.contains(it) != true }.distinct()
    return first to rest.joinToString(", ").takeIf { it.isNotEmpty() }
}

/** The dot's label says "Hundo" or "Raid"; other types it also has follow. */
internal fun alertPanelKinds(alert: PokemonAlert): String {
    val main = resolveAlertVisualStyle(alert)
    val others = alert.type.orEmpty().map(::resolveAlertVisualStyle).filter { it.category !in GENERIC_KINDS }.map { it.label }
    return (listOf(main.label) + others).distinct().joinToString(", ")
}

private val GENERIC_KINDS = setOf(AlertCategory.SPAWN, AlertCategory.GENERIC)

/**
 * The Pokémon alone where the line above already says "Hundo", "Raid" or "Weather"; every other alert
 * keeps its full title.
 */
internal fun alertPanelTitle(alert: PokemonAlert): String {
    val changed = alert.isWeatherChange && alert.pokedexId != null && !alert.isSpeciesReplacement
    val bare = alert.isSpawnAlert || changed || alert.isMaxBattle || alert.hasTypeContaining("raid")
    if (!bare || alert.pokemon.isNullOrBlank()) return formatAlertTitle(alert)
    val species = GameNames.pokemon(alert.pokemon, alert.pokedexId) ?: alert.cleanPokemonName
    if (!alert.isMaxBattle) return species
    return AppText.get(if (alert.isGigantamax) R.string.max_battle_gigantamax_x else R.string.max_battle_dynamax_x, species)
}
