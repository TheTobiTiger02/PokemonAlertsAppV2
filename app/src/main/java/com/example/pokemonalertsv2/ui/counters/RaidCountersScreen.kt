package com.example.pokemonalertsv2.ui.counters

import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import com.example.pokemonalertsv2.ui.motion.AppMotion
import com.example.pokemonalertsv2.util.AppText
import com.example.pokemonalertsv2.R
import androidx.compose.ui.res.stringResource
import com.example.pokemonalertsv2.ui.components.readableHorizontalPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pokemonalertsv2.data.counters.CounterMetric
import com.example.pokemonalertsv2.data.counters.CounterSourceId
import com.example.pokemonalertsv2.data.counters.PersonalMovesMode
import com.example.pokemonalertsv2.data.counters.PersonalRanking
import com.example.pokemonalertsv2.data.counters.PokemonGoSearch
import com.example.pokemonalertsv2.data.counters.prettifyMoveName
import com.example.pokemonalertsv2.data.counters.toCounterMetric
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import com.example.pokemonalertsv2.data.counters.PokebattlerWeather
import com.example.pokemonalertsv2.data.counters.RaidCounterOptions
import com.example.pokemonalertsv2.ui.alerts.rememberCountdownClock
import com.example.pokemonalertsv2.ui.theme.typeLabel
import com.example.pokemonalertsv2.util.TimeUtils
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * The raid counters, as their own screen: the boss, whose counters to show, one line with the
 * battle setup, then the counters as plain rows. My Pokémon starts with the six to bring, which
 * the bar at the bottom copies as a Pokémon GO search.
 *
 * Every setting lives in one place, the setup sheet behind the line. The list is the screen's root
 * [LazyColumn], so rows are recycled and there is no short list to keep in sync with a long one.
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun RaidCountersScreen(
    state: RaidCountersUiState,
    actions: RaidCountersActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var setupOpen by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val copyTeam = rememberCopyTeam(state, snackbarHostState)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { CountersTopBar(state, onBack) },
        bottomBar = {
            if (state.phase == CountersPhase.PERSONAL && state.team.isNotEmpty()) {
                CopyTeamBar { copyTeam(CopyTeamFormat.EXACT) }
            }
        }
    ) { padding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("counters_list"),
                contentPadding = PaddingValues(
                    // One centred column on a tablet: a row's name, moves and number read as a line.
                    start = readableHorizontalPadding(maxWidth),
                    end = readableHorizontalPadding(maxWidth),
                    bottom = 24.dp
                )
            ) {
                item(key = "boss") { BossSummary(state) }
                item(key = "source") {
                    Column(Modifier.padding(top = 12.dp).heightIn(min = 40.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Only once the saved choice is read, so it never opens on the other half.
                        if (state.visible) SourceSelector(state, actions)
                    }
                }
                item(key = "setup") { SetupLine(state) { setupOpen = true } }
                if (state.hasScreenNotices) item(key = "notices") { ScreenNotices(state, actions) }
                countersBody(state, actions)
            }
        }
    }

    if (setupOpen) {
        ModalBottomSheet(
            onDismissRequest = { setupOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            CounterSetupPanel(
                options = state.options,
                onOptionsChanged = actions.onOptionsChanged,
                live = LiveSetup(state, actions),
                title = stringResource(R.string.counters_battle_setup),
                modifier = Modifier.testTag("counters_setup")
            ) {
                SetupSheetFooter(onSaveAsDefault = actions.onSaveAsDefault, onDone = { setupOpen = false })
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun CountersTopBar(state: RaidCountersUiState, onBack: () -> Unit) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        title = { Text(stringResource(R.string.counters_best_counters), fontWeight = FontWeight.SemiBold, maxLines = 1) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.catchroutes_back))
            }
        },
        actions = {
            // One spinner for the whole screen, in the bar.
            if (state.isLoading || state.personalLoading) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(end = 12.dp).size(16.dp))
            }
            ShareCountersButton(state)
        }
    )
}

@Composable
private fun CopyTeamBar(onCopy: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Button(
                onClick = onCopy,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) {
                Icon(painterResource(R.drawable.ic_content_copy), contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.counters_copy_team_for_go), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** What the ranking is for, in one line. Tapping it opens the setup sheet. */
@Composable
private fun SetupLine(state: RaidCountersUiState, onChange: () -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onChange)
                .testTag("counters_change"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                state.setupSummary(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                stringResource(R.string.counters_change),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** "Your levels, no weather, Mega Mewtwo X active": level and weather always, the rest once changed. */
@Composable
private fun RaidCountersUiState.setupSummary(): String {
    val defaults = remember { RaidCounterOptions() }
    val mega = activeMegaId?.takeIf { showingPersonal }?.let { id -> megaOptions.firstOrNull { it.pokemonId == id } }
    val parts = buildList {
        if (showingPersonal && hasBothRosters) {
            add(stringResource(if (source == CounterSourceId.POKE_GENIE) R.string.counters_poke_genie else R.string.counters_pokebox))
        }
        add(if (showingPersonal) stringResource(R.string.counters_at_your_levels) else stringResource(R.string.counters_level_x, options.attackerLevel))
        add(
            (if (options.weather == PokebattlerWeather.NONE) stringResource(R.string.counters_no_weather) else options.weather.tileLabel) +
                if (weatherUnconfirmed) stringResource(R.string.counters_unconfirmed) else ""
        )
        mega?.let { add(it.displayName) }
        if (options.friendship != defaults.friendship) add(options.friendship.label)
        if (options.attackStrategy != defaults.attackStrategy) add(options.attackStrategy.label)
        if (options.partyPower) add(stringResource(R.string.counters_party_power))
        if (ownedOnly && !showingPersonal) add(stringResource(R.string.counters_owned_only))
        // Three switches that only ever narrow the list: say that something is left out.
        listOf(options.includeMegas, options.includeShadow, options.includeLegendary).count { !it }
            .takeIf { it > 0 }?.let { add(pluralStringResource(R.plurals.counters_x_left_out, it, it)) }
    }
    return parts.joinToString(", ")
}

/** The counters themselves for the current phase, then where they came from. */
internal fun LazyListScope.countersBody(
    state: RaidCountersUiState,
    actions: RaidCountersActions
) {
    val metric = state.options.sort.toCounterMetric()
    when (state.phase) {
        CountersPhase.UNRESOLVED -> fadingItem("unresolved") { UnresolvedState(state, actions) }
        CountersPhase.LOADING -> fadingItem("loading") { CounterSkeletonList(stringResource(R.string.counters_loading_counters)) }
        CountersPhase.ERROR -> fadingItem("error") { ErrorState(state, actions) }
        CountersPhase.EMPTY -> fadingItem("empty") { EmptyState(state) }
        CountersPhase.PERSONAL -> personalItems(state, actions, metric)
        CountersPhase.GENERAL -> generalItems(state, metric)
    }
    fadingItem("footer") { CountersFooter(state) }
}

/**
 * Copies the suggested team as a Pokémon GO search, and offers the species-only query when the
 * exact one may no longer match.
 */
@Composable
internal fun rememberCopyTeam(
    state: RaidCountersUiState,
    snackbarHostState: SnackbarHostState
): (CopyTeamFormat) -> Unit {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    return { format ->
        val query = when (format) {
            CopyTeamFormat.EXACT -> PokemonGoSearch.teamQuery(state.team, state.dexNumbers)
            CopyTeamFormat.SPECIES -> PokemonGoSearch.speciesQuery(state.team, state.dexNumbers)
        }
        if (query.isNotBlank()) {
            clipboard.setText(AnnotatedString(query))
            scope.launch {
                // Android 13+ shows its own copy toast, so this exists mainly to carry
                // the fallback: an exact query silently matches nothing if the roster
                // has moved on since the import.
                val result = snackbarHostState.showSnackbar(
                    message = AppText.get(R.string.counters_copied_x_pok_mon, state.team.sumOf { it.count }),
                    actionLabel = if (format == CopyTeamFormat.EXACT) AppText.get(R.string.counters_species_only) else null,
                    withDismissAction = true
                )
                if (result == SnackbarResult.ActionPerformed) {
                    clipboard.setText(
                        AnnotatedString(
                            PokemonGoSearch.speciesQuery(state.team, state.dexNumbers)
                        )
                    )
                }
            }
        }
    }
}

/** Who is being fought and how long the raid stays. */
@Composable
private fun BossSummary(state: RaidCountersUiState) {
    // Pokebattler uses the literal id RANDOM when it averages over movesets.
    val moves = listOfNotNull(state.bossMove1, state.bossMove2)
        .filterNot { it.equals("RANDOM", ignoreCase = true) }
        .mapNotNull { prettifyMoveName(it) }
        .takeIf { it.isNotEmpty() }?.joinToString(" / ")
        ?: state.selectedBossMoveset?.displayName
    val types = state.pokemonTypes[state.bossPokemonId].orEmpty().mapNotNull { typeLabel(it) }.joinToString(" / ")
    Row(
        // Three lines high from the start, so the facts that load do not push the list down.
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CounterSprite(
            // The feed thumbnail is form-exact, so prefer it and keep the rebuilt URLs as
            // the fallback for alerts that arrive without one.
            urls = listOfNotNull(state.bossThumbnailUrl) + state.spriteUrls[state.bossPokemonId].orEmpty(),
            size = 56.dp,
            type = state.pokemonTypes[state.bossPokemonId]?.firstOrNull()
        )
        Column(Modifier.weight(1f)) {
            state.bossDisplayName?.let {
                Text(it, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val facts = listOfNotNull(
                state.bossCp?.takeIf { it > 0 }?.let { "CP %,d".format(it) },
                types.takeIf { it.isNotBlank() }
            )
            if (facts.isNotEmpty()) BossLine(facts.joinToString(", "))
            val fight = listOfNotNull(moves, state.bossHp?.takeIf { it > 0 }?.let { "%,d HP".format(it) })
            if (fight.isNotEmpty()) BossLine(fight.joinToString(", "))
        }
        state.raidEndTimeMillis?.let { end ->
            val now by rememberCountdownClock()
            val remaining = (end - now).coerceAtLeast(0L)
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (remaining > 0L) TimeUtils.formatDurationShort(remaining) else stringResource(R.string.counters_ended),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (remaining > 0L) BossLine(stringResource(R.string.counters_time_left))
            }
        }
    }
}

@Composable
private fun BossLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Degraded-setup and refresh notices, hidden together when there is nothing to say. */
@Composable
internal fun ScreenNotices(
    state: RaidCountersUiState,
    actions: RaidCountersActions
) {
    val showRefresh = state.hasCounters &&
        (state.isLoading || state.isStale || state.rateLimited)
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Pokébattler serves precomputed rankings only, and for a boss outside the current
        // raid rotation just one combination exists. Rather than show nothing, the repository
        // retries at that baseline — so say which settings were dropped instead of quietly
        // changing the numbers under the user.
        if (state.degradedOptions.isNotEmpty()) {
            Text(
                text = com.example.pokemonalertsv2.util.AppText.get(com.example.pokemonalertsv2.R.string.i18n_counters_degraded, state.degradedOptions.joinToString(" · ")),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (showRefresh) InlineRefreshStatus(state, actions)
    }
}

/** Rows fade in over the skeleton they replace, and out when another list takes their place. */
private fun Modifier.fadesInList(scope: LazyItemScope): Modifier = with(scope) {
    animateItem(fadeInSpec = tween(AppMotion.Quick), placementSpec = null, fadeOutSpec = tween(AppMotion.Quick))
}

private fun LazyListScope.fadingItem(key: String, content: @Composable () -> Unit) =
    item(key = key) { Box(Modifier.fadesInList(this)) { content() } }

// ── List bodies ──────────────────────────────────────────────────────────────

private fun LazyListScope.generalItems(state: RaidCountersUiState, metric: CounterMetric) {
    val all = if (state.ownedOnly) state.counters.filter { it.isOwned } else state.counters
    if (all.isEmpty()) {
        fadingItem("general_empty") {
            Text(
                text = if (state.ownedOnly) {
                    "None of your imported Pokémon appears in this ranking. " +
                        "Turn off Owned only to see all counters."
                } else {
                    "No counters available."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
        return
    }
    fadingItem("general_header") { CounterListHeader(stringResource(R.string.counters_top_counters), metric) }
    items(
        items = all,
        key = { entry -> "counter-${entry.counter.pokemonId}-${entry.counter.rank}" }
    ) { entry ->
        Box(Modifier.fadesInList(this)) { GeneralRow(entry, state.spriteUrls, state.pokemonTypes, state.moveTypes, metric) }
    }
}

private fun LazyListScope.personalItems(
    state: RaidCountersUiState,
    actions: RaidCountersActions,
    metric: CounterMetric
) {
    val personal = state.personal
    if (personal == null || personal.ranked.isEmpty()) {
        fadingItem("personal_placeholder") {
            Box(Modifier.padding(top = 16.dp)) { PersonalPlaceholder(state, actions) }
        }
        return
    }
    if (state.personalLoading || state.personalError != null) {
        fadingItem("personal_notices") { PersonalNotices(state) }
    }

    val swapIn = megaWorthActivating(personal.ranked, state.activeMegaId).takeIf { state.team.isNotEmpty() }
    if (state.team.isNotEmpty()) {
        fadingItem("team_header") { CounterListHeader(stringResource(R.string.counters_your_team), metric) }
        itemsIndexed(state.team, key = { index, slot -> "team-$index-${slot.counter.pokemonId}" }) { _, slot ->
            Box(Modifier.fadesInList(this)) { PersonalRow(CounterGroup(slot.counter, slot.copies), true, state.spriteUrls, state.pokemonTypes, state.moveTypes, metric) }
        }
        // Pokébattler's own order needs no verdict; the on-device estimate says what it is worth.
        if (!personal.serverBacked) fadingItem("team_verdict") { TeamVerdict(personal) }
        swapIn?.let { mega ->
            fadingItem("swap_in_mega") {
                SwapInMega(mega, state.spriteUrls, metric) { actions.onActiveMegaChanged(mega.pokemonId) }
            }
        }
    }

    val rest = groupRemainingCounters(personal.ranked, state.team.flatMap { it.copies } + listOfNotNull(swapIn))
    if (rest.isNotEmpty()) {
        fadingItem("rest_header") { CounterListHeader(stringResource(R.string.counters_more_of_yours)) }
        itemsIndexed(rest, key = { index, group -> "rest-$index-${group.best.pokemonId}" }) { _, group ->
            Box(Modifier.fadesInList(this)) { PersonalRow(group, false, state.spriteUrls, state.pokemonTypes, state.moveTypes, metric) }
        }
    }
    fadingItem("personal_notes") { PersonalListNotes(state, personal) }
}

/** The empty, failed and not-yet-ranked personal states, which are all a single block. */
@Composable
private fun PersonalPlaceholder(state: RaidCountersUiState, actions: RaidCountersActions) {
    val personal = state.personal
    when {
        state.personalError != null && personal == null -> Column {
            Text(
                text = state.personalError,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row {
                TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.events_retry)) }
                // A failing Pokébox should not strand the user on it when their imported
                // roster is right there and works.
                if (state.source == CounterSourceId.POKEBATTLER_POKEBOX && state.pokeGenieCount > 0) {
                    TextButton(
                        onClick = { actions.onSourceChanged(CounterSourceId.POKE_GENIE) }
                    ) { Text(stringResource(R.string.counters_use_pok_genie_csv)) }
                }
            }
        }

        // Loading is its own state, distinct from "nothing to show". Keying this on
        // `personal == null` alone made every stalled or aborted job look like progress.
        personal == null && state.personalLoading -> CounterSkeletonList(
            state.personalProgress
                ?.takeIf { it.totalLevels > 0 }
                ?.let { "Ranking your Pokémon… (${it.completedLevels}/${it.totalLevels})" }
                ?: "Ranking your Pokémon…"
        )

        personal == null -> Column {
            Text(
                text = stringResource(R.string.counters_no_ranking_yet),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.events_retry)) }
        }

        else -> Column {
            Text(
                text = if (state.source == CounterSourceId.POKEBATTLER_POKEBOX) {
                    "Your Pokébattler Pokébox is empty, or the account has no Pokémon saved."
                } else {
                    "None of your ${state.pokeGenieCount} imported Pokémon is among Pokébattler's " +
                        "top counters for this boss at level 40 or above."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.events_retry)) }
        }
    }
}

/** That a newer ranking is on its way, or why it did not come. */
@Composable
private fun PersonalNotices(state: RaidCountersUiState) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (state.personalLoading) {
            CounterNote(
                state.personalProgress
                    ?.takeIf { it.totalLevels > 0 }
                    ?.let { "Updating… Pokébattler levels ${it.completedLevels}/${it.totalLevels}" }
                    ?: "Updating your ranking…"
            )
        }
        state.personalError?.let { CounterNote(it, MaterialTheme.colorScheme.error) }
    }
}

/** What the ranking covers and what it could not, never silent about a partial result. */
@Composable
private fun PersonalListNotes(state: RaidCountersUiState, personal: PersonalRanking) {
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Say what actually happened. Pokébattler returns only its top 30 counters for the
        // boss, so this is a match count against those 30 — not "your best N out of 2405",
        // which is what the old wording implied.
        state.personalProgress?.takeIf { it.serverCandidates > 0 }?.let { progress ->
            CounterNote(
                "Matched ${personal.ranked.size} of your Pokémon to Pokébattler's top " +
                    "${progress.serverCandidates} counters for this boss · level 40+ only · " +
                    when (state.personalMovesMode) {
                        // The mode lives in the setup sheet, so a roster silently scored on
                        // ideal movesets is indistinguishable from a ranking bug. Name it.
                        PersonalMovesMode.CURRENT -> stringResource(R.string.counters_scored_on_your_current_moves)
                        PersonalMovesMode.BEST_POTENTIAL -> stringResource(R.string.counters_scored_on_best_potential_moves)
                    }
            )
        }
        // Only levels/40 is precomputed for an off-rotation boss, so the level-50 bucket
        // gets scored against the level-40 response. Understating is fine; hiding it is not.
        state.personalProgress?.substitutedLevels?.takeIf { it.isNotEmpty() }?.let { levels ->
            CounterNote(
                "Pokébattler has no level " +
                    levels.joinToString(", ") { formatLevel(it) } +
                    " ranking for this boss; those Pokémon are scored at level 40."
            )
        }
        if (personal.ranked.any { it.movesetAssumed }) {
            CounterNote(
                if (state.personalMovesMode == PersonalMovesMode.CURRENT) {
                    "Current moves excludes imports without a recorded fast and charged move."
                } else {
                    "Assumed moves are shown when Poké Genie did not record that move component."
                }
            )
        }
        val excluded = state.pokeGenieCount - personal.ranked.size
        if (state.personalMovesMode == PersonalMovesMode.CURRENT && excluded > 0) {
            CounterNote("$excluded imported Pokémon excluded from Current moves (missing moves or unmatched).")
        }
    }
}

@Composable
private fun CounterNote(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}
