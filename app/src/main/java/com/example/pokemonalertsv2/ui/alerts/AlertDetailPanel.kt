@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.pokemonalertsv2.ui.alerts

import android.location.Location
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.data.godex.GoDexMatchResult
import com.example.pokemonalertsv2.data.godex.GoDexMatchStatus
import com.example.pokemonalertsv2.ui.components.RollingNumberText
import com.example.pokemonalertsv2.ui.counters.RaidCountersActions
import com.example.pokemonalertsv2.ui.counters.RaidCountersTeaser
import com.example.pokemonalertsv2.ui.counters.RaidCountersUiState
import com.example.pokemonalertsv2.ui.motion.appCollapseOut
import com.example.pokemonalertsv2.ui.motion.appExpandIn
import com.example.pokemonalertsv2.ui.theme.LocalAppDarkTheme
import com.example.pokemonalertsv2.ui.theme.ShinyGold
import com.example.pokemonalertsv2.ui.theme.Spacing
import com.example.pokemonalertsv2.util.AppText
import com.example.pokemonalertsv2.util.TimeUtils
import com.example.pokemonalertsv2.util.validAlertCoordinates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Radius of the docked panel's top corners, and how far it reaches over the map to show them. */
internal val PANEL_CORNER = 20.dp

/** Draws this element [by] higher than its slot and takes that much less room, leaving no gap below. */
internal fun Modifier.overlapAbove(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val shift = by.roundToPx().coerceAtMost(placeable.height)
    layout(placeable.width, placeable.height - shift) { placeable.place(0, -shift) }
}

/** Back on the left; picture-in-picture, snooze and share on the right. */
@Composable
internal fun AlertDetailTopBar(
    alert: PokemonAlert,
    onBack: (() -> Unit)?,
    onEnterPictureInPicture: (() -> Unit)?,
    onSnooze: () -> Unit,
    onShare: () -> Unit
) {
    val activity = LocalActivity.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { onBack?.invoke() ?: activity?.finish() }) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Spacer(Modifier.weight(1f))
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

/**
 * The map (or the alert's own picture) above the panel, with the alert's place in its centre.
 * The map is drawn at one fixed height and cropped, so a panel that grows or shrinks moves the
 * crop instead of making a new map for every height on the way.
 */
@Composable
internal fun AlertDetailHero(alert: PokemonAlert, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val hasPlace = validAlertCoordinates(alert) != null
    var isMap by remember(alert.uniqueId) {
        mutableStateOf(alert.imageUrl.isNullOrBlank() && hasPlace)
    }
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    BoxWithConstraints(modifier.clipToBounds().clickable(onClickLabel = stringResource(R.string.alert_image), onClick = onExpand)) {
        AlertImage(
            alert = alert,
            rounded = false,
            darkMap = LocalAppDarkTheme.current,
            drawMapAttribution = false,
            // Without a place the picture is just the Pokémon: show it whole, not blown up.
            contentScale = if (hasPlace) ContentScale.Crop else ContentScale.Fit,
            modifier = when {
                isMap -> Modifier.requiredHeight(maxOf(maxHeight, windowHeight * 0.7f))
                hasPlace -> Modifier.fillMaxSize()
                else -> Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant).padding(top = 12.dp, bottom = PANEL_CORNER + 12.dp)
            },
            onMapFallbackChanged = { isMap = it }
        )
        if (isMap) {
            Text(
                text = "© OpenStreetMap contributors",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 8.dp, bottom = PANEL_CORNER + 6.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
    }
}

/**
 * Everything about the alert, in the order it is needed: what it is and how long it lasts, its
 * numbers, where it is, then whatever only its type has. Each fact appears once.
 */
@Composable
internal fun AlertDetailPanel(
    alert: PokemonAlert,
    goDexStatus: GoDexMatchResult,
    isGoing: Boolean,
    raidCountersState: RaidCountersUiState,
    raidCountersActions: RaidCountersActions,
    onOpenCounters: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("alert_detail_panel")
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PanelHeader(alert, goDexStatus, rememberCountdownClock())
        if (alert.isInvalidated) InvalidationBanner(alert = alert)
        PanelCollectionStatus(alert, goDexStatus)
        // A weather change compares old and new numbers, which one line cannot show.
        if (alert.isWeatherChange) {
            if (weatherTransitionLabel(alert) != null || alert.affectedAlerts.isNotEmpty()) {
                WeatherTransitionCard(alert = alert)
                alert.affectedAlerts.forEach { AffectedAlertDetailCard(alert = it) }
            }
            if (alert.formattedIv != null || alert.newIv != null || alert.displayCp != null) StatsCard(alert = alert)
        } else {
            PanelFacts(alert)
        }
        PanelPlace(alert)
        AnimatedVisibility(visible = isGoing, enter = appExpandIn(), exit = appCollapseOut()) {
            GoingMapCard(alert = alert)
        }
        if (alert.questTask != null || alert.questReward != null) QuestCard(alert = alert)
        if (alert.gruntType?.isNotBlank() == true || alert.pokemonRewards?.isNotEmpty() == true) {
            RocketCard(gruntType = alert.gruntType, pokemonRewards = alert.pokemonRewards)
        }
        // Raids only; the row hides itself otherwise.
        RaidCountersTeaser(state = raidCountersState, actions = raidCountersActions, onOpen = onOpenCounters)
        alert.moves?.let { MovesCard(moves = it) }
        alert.pvpRankings?.takeIf { it.isNotEmpty() }?.let { PvpRankingsCard(rankings = it) }
    }
}

/** "Hundo, PvP" beside its colour dot, the name under it, and the time left on the right. */
@Composable
private fun PanelHeader(alert: PokemonAlert, goDexStatus: GoDexMatchResult, clock: State<Long>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val title = remember(alert, goDexStatus.status) { alertPanelTitle(alert) }
    val details = listOfNotNull(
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

/** goDex and checklist badges with the caught action; nothing when no list is set up. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PanelCollectionStatus(alert: PokemonAlert, goDexStatus: GoDexMatchResult) {
    val badges = rememberChecklistBadges(alert)
    val configured = goDexStatus.status != GoDexMatchStatus.NOT_CONFIGURED
    if (!configured && badges.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (configured) GoDexStatusPill(goDexStatus)
            ChecklistBadgePills(badges)
        }
        // The badge names the first target; the lines are for when there are more.
        val targets = goDexStatus.evolutionTargets.size + goDexStatus.formChangeTargets.size
        if (targets > 1) goDexStatus.evolutionTargets.forEach {
            Text(stringResource(R.string.alerts_evolution_needed_x, it.displayName), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        if (targets > 1) goDexStatus.formChangeTargets.forEach {
            Text(stringResource(R.string.alerts_form_change_needed_x, it.displayName), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        GoDexCaughtAction(alert = alert, matchResult = goDexStatus, presentation = GoDexCaughtActionPresentation.LABELED)
    }
}

/** A value with what it counts, such as "327" and "CP". */
internal data class AlertPanelFact(val value: String, val label: String)

/** The alert's own numbers; a raid has no catch yet, so it shows what a perfect one would be. */
internal fun alertPanelFacts(alert: PokemonAlert): List<AlertPanelFact> = buildList {
    alert.formattedIv?.let { add(AlertPanelFact(it, AppText.get(R.string.alerts_iv))) }
    alert.cp?.let { add(AlertPanelFact(it.toString(), AppText.get(R.string.alerts_cp))) }
    alert.level?.let { level ->
        val shown = if (level == level.toLong().toDouble()) level.toLong().toString() else level.toString()
        add(AlertPanelFact(shown, AppText.get(R.string.alerts_level).lowercase()))
    }
    if (alert.cp == null) {
        alert.hundoCP?.level20?.takeIf { it > 0 }?.let { add(AlertPanelFact(it.toString(), AppText.get(R.string.alerts_hundo_cp))) }
        alert.hundoCP?.level25?.takeIf { it > 0 }?.let { add(AlertPanelFact(it.toString(), AppText.get(R.string.alerts_hundo_cp_boosted))) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PanelFacts(alert: PokemonAlert) {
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
    if (facts.isEmpty()) return
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("alert_panel_facts"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            facts.forEach { fact ->
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.titleMedium.fontSize)) { append(fact.value) }
                        if (fact.label.isNotEmpty()) append(" " + fact.label)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    }
}

/** Where it is, how far that is, when it was posted, and a button that copies the coordinates. */
@Composable
private fun PanelPlace(alert: PokemonAlert) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val location by produceState<Location?>(null, context) { value = withContext(Dispatchers.IO) { getLastKnownLocation(context) } }
    val distance = remember(alert, location) { resolveMapAlertDistanceInfo(location, alert)?.distanceText }
    val (place, detail) = remember(alert) { alertPanelPlace(alert) }
    val second = listOfNotNull(detail, distance?.let { stringResource(R.string.alerts_x_away, it) }).joinToString(", ")
    val posted = TimeUtils.formatPostedTime(alert.createdAt)
    if (place == null && second.isEmpty() && posted == null && alert.latitude == null) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            place?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium) }
            if (second.isNotEmpty()) Text(second, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            posted?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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

/** The stop or gym first when there is one, then the street; the area only when neither says it. */
internal fun alertPanelPlace(alert: PokemonAlert): Pair<String?, String?> {
    val address = alert.pokemonLocation?.trim()?.takeIf { it.isNotEmpty() }
    val venue = alert.venueName?.trim()
    val area = alert.area?.trim()?.takeIf { it.isNotEmpty() }
    val first = venue ?: address ?: area
    val rest = listOfNotNull(address, area).filter { it != first && first?.contains(it) != true }.distinct()
    return first to rest.joinToString(", ").takeIf { it.isNotEmpty() }
}

/** The dot's label says "Hundo" or "Raid"; other types it also has follow. */
internal fun alertPanelKinds(alert: PokemonAlert): String {
    val main = resolveAlertVisualStyle(alert)
    val others = alert.type.orEmpty().map(::resolveAlertVisualStyle).filter { it.category !in GENERIC_KINDS }.map { it.label }
    return (listOf(main.label) + others).distinct().joinToString(", ")
}

private val GENERIC_KINDS = setOf(AlertCategory.SPAWN, AlertCategory.GENERIC)

/** The species for a catch, whose IV and type are shown beside it; every other alert keeps its full title. */
internal fun alertPanelTitle(alert: PokemonAlert): String =
    if (alert.isSpawnAlert && !alert.pokemon.isNullOrBlank()) {
        com.example.pokemonalertsv2.data.gametext.GameNames.pokemon(alert.pokemon, alert.pokedexId) ?: alert.cleanPokemonName
    } else {
        formatAlertTitle(alert)
    }
