package com.example.pokemonalertsv2.ui.counters

import androidx.compose.ui.semantics.clearAndSetSemantics
import com.example.pokemonalertsv2.R
import androidx.compose.ui.res.stringResource
import com.example.pokemonalertsv2.ui.components.SegmentedChoice
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.pokemonalertsv2.ui.components.SpringSegmentedRow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import com.example.pokemonalertsv2.data.counters.CounterSourceId
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.draw.clip
import com.example.pokemonalertsv2.ui.components.rememberShimmerBrush
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import com.example.pokemonalertsv2.ui.motion.appFadeThrough
import com.example.pokemonalertsv2.util.TimeUtils
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@Composable
internal fun InlineRefreshStatus(state: RaidCountersUiState, actions: RaidCountersActions) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val statusLabel = when {
            state.rateLimited -> stringResource(R.string.counters_pok_battler_is_busy)
            state.isLoading -> stringResource(R.string.counters_refreshing_counters)
            else -> stringResource(R.string.counters_showing_cached_counters)
        }
        // The status flips between three strings in the same spot. Crossing them over
        // reads as one line changing its mind; a hard swap reads as a glitch.
        AnimatedContent(
            targetState = statusLabel,
            transitionSpec = { appFadeThrough() },
            label = "counters-refresh-status",
            modifier = Modifier.weight(1f)
        ) { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.rateLimited || state.isStale) {
            TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.events_retry)) }
        }
    }
}

@Composable
internal fun SourceSelector(
    state: RaidCountersUiState,
    actions: RaidCountersActions
) {
    val hasPersonalSource = state.hasPersonalSource
    SpringSegmentedRow(
        selectedIndex = if (state.showingPersonal) 1 else 0,
        segmentCount = 2
    ) {
        SegmentedChoice(
            label = stringResource(R.string.counters_pok_battler),
            selected = state.source == CounterSourceId.ALL_POKEMON,
            modifier = Modifier.weight(1f),
            transparent = true,
            onClick = { actions.onSourceChanged(CounterSourceId.ALL_POKEMON) }
        )
        SegmentedChoice(
            label = stringResource(R.string.counters_my_pok_mon),
            selected = state.showingPersonal,
            enabled = hasPersonalSource,
            modifier = Modifier.weight(1f),
            transparent = true,
            onClick = {
                actions.onSourceChanged(
                    if (state.pokeGenieCount > 0) CounterSourceId.POKE_GENIE
                    else CounterSourceId.POKEBATTLER_POKEBOX
                )
            }
        )
    }
    if (!hasPersonalSource) {
        // The disabled segment looked like any unselected tab and gave no reason.
        Text(
            text = com.example.pokemonalertsv2.util.AppText.get(com.example.pokemonalertsv2.R.string.i18n_counters_personal_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("personal_source_hint")
        )
    }
}

/** Which roster My Pokémon ranks, for a trainer who has both. */
@Composable
internal fun RosterSelector(state: RaidCountersUiState, actions: RaidCountersActions, modifier: Modifier = Modifier) {
    SpringSegmentedRow(
        selectedIndex = if (state.source == CounterSourceId.POKEBATTLER_POKEBOX) 1 else 0,
        segmentCount = 2,
        modifier = modifier
    ) {
        SegmentedChoice(
            label = stringResource(R.string.counters_pok_genie_csv),
            selected = state.source == CounterSourceId.POKE_GENIE,
            modifier = Modifier.weight(1f),
            transparent = true,
            onClick = { actions.onSourceChanged(CounterSourceId.POKE_GENIE) }
        )
        SegmentedChoice(
            // The account label is usually an email address, which wraps the chip onto
            // a second line and doubles the height of the selector. The local part
            // identifies the account well enough.
            label = state.pokebattlerAccountName
                ?.substringBefore('@')
                ?.takeIf { it.isNotBlank() }
                ?.let { "Pokébox · $it" }
                ?: "My Pokébox",
            selected = state.source == CounterSourceId.POKEBATTLER_POKEBOX,
            modifier = Modifier.weight(1f),
            transparent = true,
            onClick = { actions.onSourceChanged(CounterSourceId.POKEBATTLER_POKEBOX) }
        )
    }
}

internal val RaidCountersUiState.hasBothRosters: Boolean
    get() = pokeGenieCount > 0 && !pokebattlerUserId.isNullOrBlank()

/** Whether the user has any roster to rank: a Poké Genie import or a linked Pokébox. */
internal val RaidCountersUiState.hasPersonalSource: Boolean
    get() = pokeGenieCount > 0 || !pokebattlerUserId.isNullOrBlank()

// ── Footer ───────────────────────────────────────────────────────────────────

/**
 * Where the numbers came from and when.
 *
 * `fetchedAtMillis` and `pokebattlerWebUrl` were both computed on every load — including on
 * failure — and never shown. The link out matters most exactly when the card cannot help:
 * a boss it could not resolve, or a setup Pokebattler has no ranking for.
 */
@Composable
internal fun CountersFooter(state: RaidCountersUiState) {
    val context = LocalContext.current
    val fetched = state.fetchedAtMillis.takeIf { it > 0L }
    if (fetched == null && state.pokebattlerWebUrl == null) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = buildString {
                append("Pokébattler")
                fetched?.let { append(" · ").append(TimeUtils.formatTimeAgo(it)) }
                if (state.isStale) append(" · cached")
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        state.pokebattlerWebUrl?.let { url ->
            TextButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            ) { Text(stringResource(R.string.counters_open_on_pok_battler)) }
        }
    }
}

/**
 * Exports the visible ranking as an image.
 *
 * Hidden until there is something to export, so the icon never sits there doing nothing.
 * The work is a bitmap render plus sprite loads, hence the coroutine and the disabled state
 * while it runs — a double tap would otherwise queue two chooser intents.
 */
@Composable
internal fun ShareCountersButton(state: RaidCountersUiState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    val content = remember(state.counters, state.personal, state.options, state.ownedOnly) {
        CounterTeamShareCard.buildContent(state)
    } ?: return

    IconButton(
        onClick = {
            if (sharing) return@IconButton
            sharing = true
            scope.launch {
                CounterTeamShareCard.share(context, content)
                sharing = false
            }
        },
        enabled = !sharing
    ) {
        Icon(
            imageVector = Icons.Default.Share,
            contentDescription = stringResource(R.string.counters_share_these_counters),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

// ── Detail-screen teaser ─────────────────────────────────────────────────────

/** One species of the row's line-up and how many of it to bring. */
private data class TeaserPick(val id: String, val name: String, val count: Int)

/**
 * The counters on the alert detail page: the line-up as pictures, and the way to [RaidCountersScreen],
 * which has everything else. A failure is said here, because a row that silently shows nothing looks
 * like a boss without counters. [trailing] is what the page itself knows about the raid.
 */
@Composable
fun RaidCountersTeaser(
    state: RaidCountersUiState,
    actions: RaidCountersActions,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {}
) {
    if (!state.visible) return

    val picks = remember(state.counters, state.team, state.personal, state.showingPersonal) {
        when {
            !state.showingPersonal -> state.counters.map { TeaserPick(it.counter.pokemonId, it.counter.displayName, 1) }
            state.team.isNotEmpty() -> state.team.map { TeaserPick(it.counter.pokemonId, it.counter.displayName, it.count) }
            else -> state.personal?.ranked.orEmpty().map { TeaserPick(it.pokemonId, it.displayName, 1) }
        }.distinctBy { it.id }.take(TEASER_PICKS)
    }
    val failed = state.errorMessage != null && picks.isEmpty()
    val title = stringResource(if (state.showingPersonal && picks.isNotEmpty()) R.string.detail_best_team else R.string.counters_best_counters)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                enabled = !failed,
                role = Role.Button,
                onClickLabel = stringResource(R.string.counters_open_best_counters),
                onClick = onOpen
            )
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            when {
                failed -> Text(
                    text = state.errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                picks.isNotEmpty() -> Row(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .clearAndSetSemantics {
                            contentDescription = picks.joinToString(", ") { if (it.count > 1) "${it.count} ${it.name}" else it.name }
                        },
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    picks.forEach {
                        CounterPicture(state.spriteUrls[it.id].orEmpty(), state.pokemonTypes[it.id]?.firstOrNull(), it.count, size = 40.dp)
                    }
                }

                // As tall as the pictures that replace it, so the panel does not jump.
                state.isLoading || state.personalLoading -> Box(Modifier.height(46.dp), contentAlignment = Alignment.CenterStart) { TeaserSkeletonLine() }

                else -> Text(
                    text = stringResource(R.string.counters_no_counters_available),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing()
        if (failed) {
            TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.events_retry)) }
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private const val TEASER_PICKS = 4

@Composable
private fun TeaserSkeletonLine() {
    val brush = rememberShimmerBrush()
    Box(
        modifier = Modifier
            .padding(top = 4.dp)
            .fillMaxWidth(0.55f)
            .height(11.dp)
            .clip(MaterialTheme.shapes.small)
            .background(brush)
    )
}
