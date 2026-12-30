package com.example.pokemonalertsv2.ui.checklists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import com.example.pokemonalertsv2.ui.motion.appExpandIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.dextracker.DexTrackerDomain
import com.example.pokemonalertsv2.data.dextracker.DexTrackerRepository
import com.example.pokemonalertsv2.data.database.GoDexEntryEntity
import com.example.pokemonalertsv2.ui.checklists.dextracker.SegmentBar
import com.example.pokemonalertsv2.ui.checklists.dextracker.dexTrackerPalette
import com.example.pokemonalertsv2.ui.components.readableWidth

/** One list on the Checklists tab, whatever account or place it comes from. */
internal data class ChecklistSummary(
    val id: String,
    val title: String,
    val subtitle: String,
    val have: Int,
    /** Missing here, but a spare on another account can be traded over. */
    val byTrade: Int,
    val total: Int,
    /** What is still missing, or simply the first entries once nothing is. */
    val sprites: List<String>,
    val onOpen: () -> Unit
) {
    // An empty list has nothing to finish.
    val complete: Boolean get() = total > 0 && have >= total
}

/** How many sprites a strip can ever show; the widest tablet column fits fewer. */
private const val STRIP_SPRITES = 16

@Composable
internal fun checklistSummary(
    id: String,
    title: String,
    source: String,
    entries: List<GoDexEntryEntity>,
    badges: Boolean = false,
    onOpen: () -> Unit
): ChecklistSummary {
    val needed = remember(entries) { entries.count { it.needed } }
    val sprites = remember(entries) {
        entries.filter { it.needed || needed == 0 }.asSequence().mapNotNull { it.spriteUrl?.takeIf(String::isNotBlank) }.distinct().take(STRIP_SPRITES).toList()
    }
    return ChecklistSummary(id, title, subtitle(source, entries.size, badges), entries.size - needed, 0, entries.size, sprites, onOpen)
}

@Composable
internal fun dexTrackerSummary(list: DexTrackerList, badges: Boolean, onOpen: () -> Unit): ChecklistSummary {
    val totals = remember(list.entries) { DexTrackerDomain.totals(list.entries) }
    val sprites = remember(list.entries) {
        val open = list.entries.filter { DexTrackerDomain.progress(it).missing > 0 }
        open.ifEmpty { list.entries }.map { DexTrackerRepository.artworkUrl(it.pokemonId) }.distinct().take(STRIP_SPRITES)
    }
    return ChecklistSummary(
        list.collection.id, list.collection.title, subtitle(stringResource(R.string.dextracker_title), list.entries.size, badges),
        totals.credited, totals.tradable, totals.target, sprites, onOpen
    )
}

@Composable
private fun subtitle(source: String, entries: Int, badges: Boolean): String = listOfNotNull(
    source,
    pluralStringResource(R.plurals.checklists_entries, entries, entries),
    stringResource(R.string.checklists_badges_alerts).takeIf { badges }
).joinToString(", ")

/** The Checklists tab: the lists first, then the accounts and places they come from. */
@Composable
internal fun ChecklistList(
    lists: List<ChecklistSummary>,
    scroll: ScrollState,
    goDexConnected: Boolean,
    goDexLists: Int,
    dexTracker: DexTrackerSource?,
    busy: Boolean,
    onAddGoDex: () -> Unit,
    /** Signed in to goDex: lists the account's collections to add. */
    onAccountCollections: (() -> Unit)?,
    onNewChecklist: () -> Unit,
    onOpenGoDexSettings: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
            .readableWidth()
    ) {
        ListHeader(busy, onNewChecklist, onAddGoDex, onAccountCollections, onOpenSettings)
        Text(
            when {
                // Counting before every list is read would claim something that is not true.
                dexTracker?.loading == true -> stringResource(R.string.dextracker_loading)
                lists.isEmpty() -> stringResource(R.string.checklists_empty_title)
                lists.size == 1 && lists[0].complete -> stringResource(R.string.checklists_one_complete)
                lists.all { it.complete } -> stringResource(R.string.checklists_all_complete)
                else -> pluralStringResource(R.plurals.checklists_some_complete, lists.size, lists.count { it.complete }, lists.size)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        // Lists read before the tab opened are simply there; one that arrives later makes its room.
        var opened by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { opened = true }
        lists.forEach { list ->
            key(list.id) {
                val arrival = remember { MutableTransitionState(!opened).apply { targetState = true } }
                AnimatedVisibility(arrival, enter = appExpandIn()) {
                    Column {
                        ListRow(list)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
        Text(
            stringResource(R.string.checklists_sources),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 28.dp, bottom = 8.dp)
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        if (dexTracker != null) DexTrackerSourceRow(dexTracker)
        SourceRow(
            title = stringResource(R.string.checklists_source_godex),
            body = if (goDexConnected || goDexLists > 0) {
                pluralStringResource(R.plurals.checklists_connected, goDexLists, goDexLists)
            } else stringResource(R.string.checklists_godex_off),
            action = stringResource(if (goDexConnected) R.string.checklists_manage else R.string.checklists_connect),
            onAction = onOpenGoDexSettings
        )
        SourceRow(
            title = stringResource(R.string.checklists_this_phone),
            body = stringResource(R.string.checklists_this_phone_body),
            action = stringResource(R.string.checklists_new_list),
            enabled = !busy,
            onAction = onNewChecklist
        )
    }
}

@Composable
private fun ListHeader(
    busy: Boolean,
    onNewChecklist: () -> Unit,
    onAddGoDex: () -> Unit,
    onAccountCollections: (() -> Unit)?,
    onOpenSettings: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.navigation_checklists),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        Box {
            TextButton(onClick = { menuOpen = true }, enabled = !busy, modifier = Modifier.testTag("checklists_add_menu")) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.checklists_add))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                fun choose(action: () -> Unit): () -> Unit = { menuOpen = false; action() }
                DropdownMenuItem(text = { Text(stringResource(R.string.checklists_new)) }, onClick = choose(onNewChecklist))
                if (onAccountCollections != null) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.checklists_from_account)) }, onClick = choose(onAccountCollections))
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.checklists_add_godex)) }, onClick = choose(onAddGoDex))
            }
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.events_settings))
        }
    }
}

@Composable
private fun ListRow(list: ChecklistSummary) {
    val palette = dexTrackerPalette()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.checklists_open), onClick = list.onOpen)
            .testTag("checklist_${list.id}")
            .padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(list.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(list.subtitle, style = MaterialTheme.typography.bodyMedium, color = muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.checklists_x_of_x, list.have, list.total), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                when {
                    list.complete -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = palette.done, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.checklists_complete), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = palette.done)
                    }
                    list.byTrade > 0 -> Text(stringResource(R.string.checklists_x_to_go_trade, list.total - list.have, list.byTrade), style = MaterialTheme.typography.bodyMedium, color = muted)
                    list.total > 0 -> Text(stringResource(R.string.checklists_x_to_go, list.total - list.have), style = MaterialTheme.typography.bodyMedium, color = muted)
                }
            }
        }
        if (!list.complete && list.total > 0) SegmentBar(list.have, list.byTrade, list.total, palette, height = 6.dp)
        if (list.sprites.isNotEmpty()) SpriteStrip(list.sprites)
    }
}

/** As many whole sprites as fit: one cut in half at the edge reads as a mistake. */
@Composable
private fun SpriteStrip(sprites: List<String>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val slot = 48.dp
        val fitting = (maxWidth / slot).toInt()
        Row {
            sprites.take(fitting).forEach { url ->
                AsyncImage(model = url, contentDescription = null, modifier = Modifier.size(slot))
            }
        }
    }
}

@Composable
private fun DexTrackerSourceRow(source: DexTrackerSource) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        SourceRow(
            title = stringResource(R.string.dextracker_title),
            body = when {
                source.loading -> stringResource(R.string.dextracker_loading)
                source.connected -> pluralStringResource(R.plurals.checklists_connected, source.lists.size, source.lists.size)
                else -> stringResource(R.string.dextracker_off)
            },
            action = stringResource(if (source.connected) R.string.checklists_manage else R.string.checklists_connect),
            enabled = !source.busy,
            onAction = { if (source.connected) menuOpen = true else source.connect() }
        )
        Box(Modifier.align(Alignment.BottomEnd)) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.dextracker_sign_out)) },
                    onClick = { menuOpen = false; source.disconnect() }
                )
            }
        }
    }
}

@Composable
private fun SourceRow(title: String, body: String, action: String, onAction: () -> Unit, enabled: Boolean = true) {
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onAction, enabled = enabled) { Text(action) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
